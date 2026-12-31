using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Azure.Storage.Blobs;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.AspNetCore.Identity;
using LaHistoricalMarkers.Core.Features.Authentication;
using Microsoft.Data.SqlClient;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class AccountDeletionTests(AspireTestFixture fixture)
{
    private async Task<HttpResponseMessage> SendAsync(HttpMethod method, string token, string suffix = "")
    {
        using var request = fixture.AuthedRequest(method, "/api/auth/me" + suffix, token);
        return await fixture.ApiClient.SendAsync(request);
    }

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task Delete_RemovesCredentialsAndAnonymizesRetainedSubmissions(bool remove)
    {
        var (id, token) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Explorer");
        var refresh = Guid.NewGuid().ToString("N");
        var container = new BlobContainerClient(fixture.BlobConnectionString, "marker-photos");
        var shared = Guid.NewGuid();
        var attached = Guid.NewGuid();
        var standalone = Guid.NewGuid();
        BlobClient Blob(Guid guid) => container.GetBlobClient($"{guid:D}.png");
        foreach (var guid in new[] { shared, attached, standalone })
            await Blob(guid).UploadAsync(BinaryData.FromString("test"));

        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        using var cmd = db.CreateCommand();
        cmd.Parameters.AddWithValue("@id", id);
        cmd.Parameters.AddWithValue("@hash", SessionService.ComputeSha256Hex(refresh));
        cmd.Parameters.AddWithValue("@shared", shared.ToString("D"));
        cmd.Parameters.AddWithValue("@attached", attached.ToString("N"));
        cmd.Parameters.AddWithValue("@standalone", standalone.ToString("D"));
        cmd.CommandText = """
            INSERT dbo.UserPasskeys (CredentialId, UserId, PublicKey, AttestationObject, ClientDataJson)
            VALUES (CAST(@id AS binary(16)), @id, 0x01, 0x01, 0x01);
            INSERT dbo.UserSessions (Id, FamilyId, UserId, RefreshTokenHash, ExpiresAt, AbsoluteExpiresAt)
            VALUES (NEWID(), NEWID(), @id, @hash, DATEADD(day,1,SYSUTCDATETIME()), DATEADD(day,2,SYSUTCDATETIME()));
            INSERT dbo.DevicePushTokens (Token, UserId, Platform) VALUES (CONVERT(nvarchar(36), @id), @id, 'ios');
            INSERT dbo.SubmissionOutcomes (UserId, OriginalMarkerId, MarkerName, Outcome) VALUES (@id, 1, 'Old', 'removed');
            INSERT dbo.Marker (Name, Description, Location, ImageFileName, IsApproved, ModerationStatus, CreatedTimestamp, Type, SubmittedByUserId)
            VALUES ('Approved', '', geography::Point(30,-91,4326), @shared + '.png', 1, 'Approved', SYSUTCDATETIME(), 'Historical', @id);
            DECLARE @approved int = SCOPE_IDENTITY();
            INSERT dbo.Marker (Name, Description, Location, ImageFileName, IsApproved, ModerationStatus, CreatedTimestamp, Type, SubmittedByUserId)
            VALUES ('Pending', '', geography::Point(30,-91,4326), @shared, 0, 'Pending', SYSUTCDATETIME(), 'Historical', @id);
            DECLARE @pending int = SCOPE_IDENTITY();
            INSERT dbo.MarkerPhotos (MarkerId, FileGuid, IsApproved, SubmittedByUserId) VALUES
                (@approved, @shared, 1, @id), (@approved, @standalone, 0, @id), (@pending, @attached, 0, @id);
            SELECT @approved, @pending;
            """;
        int approvedId, pendingId;
        await using (var reader = await cmd.ExecuteReaderAsync())
        {
            Assert.True(await reader.ReadAsync());
            approvedId = reader.GetInt32(0);
            pendingId = reader.GetInt32(1);
        }
        cmd.Parameters.AddWithValue("@approvedId", approvedId);
        cmd.Parameters.AddWithValue("@pendingId", pendingId);

        using var summary = await SendAsync(HttpMethod.Get, token, "/deletion-summary");
        summary.EnsureSuccessStatusCode();
        var s = await summary.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal("Explorer", s.GetProperty("displayName").GetString());
        Assert.False(s.GetProperty("isSoleActiveAdmin").GetBoolean());
        foreach (var name in new[] { "pendingMarkersCount", "pendingPhotosCount", "approvedMarkersCount", "approvedPhotosCount" })
            Assert.Equal(1, s.GetProperty(name).GetInt32());

        using var deleted = await SendAsync(HttpMethod.Delete, token, "?deletePendingSubmissions=" + (remove ? "true" : "false"));
        deleted.EnsureSuccessStatusCode();
        var result = await deleted.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal(remove ? 1 : 0, result.GetProperty("deletedPendingMarkersCount").GetInt32());
        Assert.Equal(remove ? 1 : 0, result.GetProperty("deletedPendingPhotosCount").GetInt32());
        Assert.Equal(1, result.GetProperty("anonymizedApprovedMarkersCount").GetInt32());
        Assert.Equal(1, result.GetProperty("anonymizedApprovedPhotosCount").GetInt32());
        cmd.CommandText = """
            SELECT COUNT(*) FROM (
                SELECT Id FROM dbo.Users WHERE Id = @id
                UNION ALL SELECT UserId FROM dbo.UserPasskeys WHERE UserId = @id
                UNION ALL SELECT UserId FROM dbo.UserSessions WHERE UserId = @id
                UNION ALL SELECT UserId FROM dbo.DevicePushTokens WHERE UserId = @id
                UNION ALL SELECT UserId FROM dbo.SubmissionOutcomes WHERE UserId = @id
            ) remaining
            """;
        Assert.Equal(0, (int)(await cmd.ExecuteScalarAsync())!);
        cmd.CommandText = """
            SELECT m.IsApproved, p.IsApproved, m.SubmittedByUserId, p.SubmittedByUserId
            FROM dbo.Marker m LEFT JOIN dbo.MarkerPhotos p ON p.MarkerId = m.Id
            WHERE m.Id IN (@approvedId, @pendingId)
            """;
        await using (var reader = await cmd.ExecuteReaderAsync())
        {
            var rows = new List<(bool Marker, bool Photo)>();
            while (await reader.ReadAsync())
            {
                Assert.True(reader.IsDBNull(2));
                Assert.True(reader.IsDBNull(3));
                rows.Add((reader.GetBoolean(0), reader.GetBoolean(1)));
            }
            Assert.Contains((true, true), rows);
            Assert.Equal(remove ? 1 : 3, rows.Count);
            if (!remove)
            {
                Assert.Contains((true, false), rows);
                Assert.Contains((false, false), rows);
            }
        }
        Assert.True((await Blob(shared).ExistsAsync()).Value);
        Assert.Equal(!remove, (await Blob(attached).ExistsAsync()).Value);
        Assert.Equal(!remove, (await Blob(standalone).ExistsAsync()).Value);
        using var me = await SendAsync(HttpMethod.Get, token);
        Assert.Equal(HttpStatusCode.Unauthorized, me.StatusCode);
        using var rotated = await fixture.ApiClient.PostAsJsonAsync("/api/auth/sessions/refresh", new { refreshToken = refresh });
        Assert.Equal(HttpStatusCode.Unauthorized, rotated.StatusCode);
        cmd.CommandText = """
            DELETE dbo.MarkerPhotos WHERE MarkerId IN (@approvedId,@pendingId);
            DELETE dbo.Marker WHERE Id IN (@approvedId,@pendingId);
            """;
        await cmd.ExecuteNonQueryAsync();
    }

    [Fact]
    public async Task SoleAdmin_BlockedUntilAnotherActiveAdminExists()
    {
        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        // Other tests share this isolated database. Restore their active admins after the scenario.
        using var cmd = db.CreateCommand();
        cmd.CommandText = """
            UPDATE dbo.Users SET IsActive = 0 OUTPUT inserted.Id
            WHERE IsActive = 1 AND Id IN (SELECT UserId FROM dbo.UserRoles WHERE Role = 'Admin')
            """;
        var admins = new List<Guid>();
        await using (var reader = await cmd.ExecuteReaderAsync())
            while (await reader.ReadAsync()) admins.Add(reader.GetGuid(0));
        try
        {
            var (first, token) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Admin", "Admin");
            using var summary = await SendAsync(HttpMethod.Get, token, "/deletion-summary");
            Assert.True((await summary.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("isSoleActiveAdmin").GetBoolean());
            using var blocked = await SendAsync(HttpMethod.Delete, token);
            Assert.Equal(HttpStatusCode.Conflict, blocked.StatusCode);
            Assert.Equal("You are the only active administrator. Promote another admin before deleting your account.",
                (await blocked.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("message").GetString());
            var (second, secondToken) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Second", "Admin");
            var results = await Task.WhenAll(SendAsync(HttpMethod.Delete, token), SendAsync(HttpMethod.Delete, secondToken));
            Assert.Equal(new[] { HttpStatusCode.OK, HttpStatusCode.Conflict }, results.Select(r => r.StatusCode).Order());
            cmd.CommandText = """
                SELECT COUNT(u.Id) FROM dbo.Users u JOIN dbo.UserRoles r ON r.UserId = u.Id
                WHERE u.IsActive = 1 AND r.Role = 'Admin'
                """;
            Assert.Equal(1, (int)(await cmd.ExecuteScalarAsync())!);
            cmd.CommandText = "DELETE dbo.Users WHERE Id IN (@first, @second)";
            cmd.Parameters.AddWithValue("@first", first);
            cmd.Parameters.AddWithValue("@second", second);
            await cmd.ExecuteNonQueryAsync();
        }
        finally
        {
            cmd.CommandText = "UPDATE dbo.Users SET IsActive = 1 WHERE Id = @id";
            foreach (var id in admins)
            {
                cmd.Parameters.Clear();
                cmd.Parameters.AddWithValue("@id", id);
                await cmd.ExecuteNonQueryAsync();
            }
        }
    }

    [Fact]
    public async Task Page_IsAnonymousSelfContainedAndUncached()
    {
        using var response = await fixture.ApiClient.GetAsync("/delete-account");
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.Equal("text/html", response.Content.Headers.ContentType?.MediaType);
        Assert.True(response.Headers.CacheControl?.NoStore);
        Assert.Equal("no-referrer", response.Headers.GetValues("Referrer-Policy").Single());
        Assert.Equal("default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'",
            response.Headers.GetValues("Content-Security-Policy").Single());
        var html = await response.Content.ReadAsStringAsync();
        Assert.DoesNotMatch(@"(?i)<script\b[^>]*\bsrc\s*=", html);
        Assert.Contains("navigator.credentials.get", html);
    }

    [Fact]
    public async Task DeletedPendingMarker_ApprovalMessageIsSkipped()
    {
        var (_, token) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Explorer");
        using var submit = fixture.AuthedRequest(HttpMethod.Post, "/api/markers", token, new
        {
            name = "Pending deletion", description = "Queued approval", latitude = 30.45, longitude = -91.18,
            type = 0, imageGuids = Array.Empty<Guid>(), deepLinkBaseUrl = "lahm:///admin/marker/"
        });
        using var created = await fixture.ApiClient.SendAsync(submit);
        created.EnsureSuccessStatusCode();
        var marker = (await created.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("id").GetInt32();
        using var deleted = await SendAsync(HttpMethod.Delete, token, "?deletePendingSubmissions=true");
        deleted.EnsureSuccessStatusCode();
        Assert.Equal(1, (await deleted.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("deletedPendingMarkersCount").GetInt32());

        // Replay the message deterministically even if the live worker processed it before deletion.
        var provider = new SqlConnectionStringProvider(fixture.SqlConnectionString);
        var moderation = new ModerationService(new NotificationSettings(), new NullEmailService(),
            new OtpAuthService(provider), provider);
        Assert.Equal(ApprovalEmailResult.NoLongerPending,
            await moderation.SendApprovalEmail(new PendingSubmissionDto { Id = marker }));
    }

    [Fact]
    public async Task ConcurrentExplorerDeletes_AllSucceed()
    {
        var users = await Task.WhenAll(Enumerable.Range(0, 4).Select(_ =>
            fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Explorer")));
        var results = await Task.WhenAll(users.Select(u => SendAsync(HttpMethod.Delete, u.AccessToken)));
        Assert.All(results, response => Assert.Equal(HttpStatusCode.OK, response.StatusCode));
    }

    [Fact]
    public async Task RedeemedInvite_DisappearsAfterModeratorDeletion()
    {
        var (_, admin) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Admin", "Admin");
        var email = $"{Guid.NewGuid():N}@example.com";
        using var create = fixture.AuthedRequest(HttpMethod.Post, "/api/auth/invites", admin, new { email, role = "Moderator" });
        using var created = await fixture.ApiClient.SendAsync(create);
        created.EnsureSuccessStatusCode();
        var inviteId = (await created.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("id").GetGuid();
        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        using var cmd = db.CreateCommand();
        cmd.Parameters.AddWithValue("@invite", inviteId);
        // Simulate delivery, then exercise the registration transaction with a synthetic passkey.
        cmd.CommandText = "UPDATE dbo.Invites SET ExpiresAt = DATEADD(day,1,SYSUTCDATETIME()) WHERE Id = @invite";
        await cmd.ExecuteNonQueryAsync();
        using var store = new DapperUserStore(new SqlConnectionStringProvider(fixture.SqlConnectionString));
        var registration = await store.CompletePasskeyRegistrationAsync(
            new AuthChallengeRecord { InviteId = inviteId, UserName = Guid.NewGuid().ToString("N") },
            new UserPasskeyInfo(Guid.NewGuid().ToByteArray(), [1], DateTimeOffset.UtcNow, 0, [], true, false, false, [1], [1]));
        Assert.True(registration.Success, registration.Error);
        Assert.Contains("Moderator", registration.Roles);
        var jwt = new JwtTokenService(new JwtSettings { SigningKey = "local-dev-only-la-historical-markers-jwt-key-48b!" });
        var (token, _) = jwt.CreateAccessToken(registration.User!, registration.Roles, passkeyVerifiedAt: DateTimeOffset.UtcNow);
        async Task<string> ListAsync()
        {
            using var request = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/invites", admin);
            using var response = await fixture.ApiClient.SendAsync(request);
            response.EnsureSuccessStatusCode();
            return await response.Content.ReadAsStringAsync();
        }
        Assert.Contains(email, await ListAsync());
        using var deleted = await SendAsync(HttpMethod.Delete, token);
        deleted.EnsureSuccessStatusCode();
        Assert.DoesNotContain(email, await ListAsync());
        cmd.CommandText = "SELECT COUNT(*) FROM dbo.Invites WHERE Email = @email";
        cmd.Parameters.AddWithValue("@email", email);
        Assert.Equal(0, (int)(await cmd.ExecuteScalarAsync())!);
    }

    [Fact]
    public async Task InitialPhoto_IsAttributedAndDemotedModeratorLosesSubmitterAccess()
    {
        var (id, token) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Explorer");
        var (modId, mod) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Reviewer", "Moderator");
        var body = new
        {
            name = "Initial photo", description = "Attribution test", latitude = 30.45, longitude = -91.18,
            type = 0, imageGuids = new[] { Guid.NewGuid() }, deepLinkBaseUrl = "lahm:///admin/marker/"
        };
        using var submit = fixture.AuthedRequest(HttpMethod.Post, "/api/markers", token, body);
        using var created = await fixture.ApiClient.SendAsync(submit);
        created.EnsureSuccessStatusCode();
        var marker = (await created.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("id").GetInt32();
        using var approve = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{marker}/approval/true", mod);
        using var approved = await fixture.ApiClient.SendAsync(approve);
        approved.EnsureSuccessStatusCode();
        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        using var cmd = db.CreateCommand();
        cmd.Parameters.AddWithValue("@marker", marker);
        cmd.Parameters.AddWithValue("@mod", modId);
        cmd.CommandText = "SELECT SubmittedByUserId FROM dbo.MarkerPhotos WHERE MarkerId = @marker";
        Assert.Equal(id, await cmd.ExecuteScalarAsync());
        using var summary = await SendAsync(HttpMethod.Get, token, "/deletion-summary");
        Assert.Equal(1, (await summary.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("approvedPhotosCount").GetInt32());
        cmd.CommandText = "DELETE dbo.UserRoles WHERE UserId = @mod";
        await cmd.ExecuteNonQueryAsync();
        using var read = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{marker}", mod);
        using var detail = await fixture.ApiClient.SendAsync(read);
        Assert.False((await detail.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("hasSubmitter").GetBoolean());

        using var deleted = await SendAsync(HttpMethod.Delete, token);
        deleted.EnsureSuccessStatusCode();
        foreach (var path in new[] { "auth/me", "auth/sessions", "auth/passkeys", "auth/submissions", "moderation/push-tokens" })
        {
            var push = path.StartsWith("moderation");
            using var request = fixture.AuthedRequest(push ? HttpMethod.Put : HttpMethod.Get, "/api/" + path, token,
                push ? new { token = "test", platform = "ios" } : null);
            using var response = await fixture.ApiClient.SendAsync(request);
            Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
        }
        var photo = Guid.NewGuid();
        var container = new BlobContainerClient(fixture.BlobConnectionString, "marker-photos");
        await container.GetBlobClient($"{photo:D}.png").UploadAsync(BinaryData.FromString("test"));
        foreach (var path in new[] { "/api/markers", $"/api/markers/{marker}/photos" })
        {
            using var request = fixture.AuthedRequest(HttpMethod.Post, path, token, path.EndsWith("photos")
                ? new { photoGuids = new[] { photo } } : body with { imageGuids = Array.Empty<Guid>() });
            using var response = await fixture.ApiClient.SendAsync(request);
            Assert.True(response.IsSuccessStatusCode || response.StatusCode == HttpStatusCode.Unauthorized, response.StatusCode.ToString());
        }
    }
}
