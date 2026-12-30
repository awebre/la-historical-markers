using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Azure.Storage.Blobs;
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
            INSERT dbo.Marker (Name, Description, Location, ImageFileName, IsApproved, CreatedTimestamp, Type, SubmittedByUserId)
            VALUES ('Approved', '', geography::Point(30,-91,4326), @shared + '.png', 1, SYSUTCDATETIME(), 'Historical', @id);
            DECLARE @approved int = SCOPE_IDENTITY();
            INSERT dbo.Marker (Name, Description, Location, ImageFileName, IsApproved, CreatedTimestamp, Type, SubmittedByUserId)
            VALUES ('Pending', '', geography::Point(30,-91,4326), @shared, 0, SYSUTCDATETIME(), 'Historical', @id);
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
            var (_, token) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Admin", "Admin");
            using var summary = await SendAsync(HttpMethod.Get, token, "/deletion-summary");
            Assert.True((await summary.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("isSoleActiveAdmin").GetBoolean());
            using var blocked = await SendAsync(HttpMethod.Delete, token);
            Assert.Equal(HttpStatusCode.Conflict, blocked.StatusCode);
            Assert.Equal("You are the only active administrator. Promote another admin before deleting your account.",
                (await blocked.Content.ReadFromJsonAsync<JsonElement>()).GetProperty("message").GetString());
            var (second, _) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Second", "Admin");
            using var deleted = await SendAsync(HttpMethod.Delete, token);
            Assert.Equal(HttpStatusCode.OK, deleted.StatusCode);
            cmd.CommandText = "DELETE dbo.Users WHERE Id = @second";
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
}
