using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Azure.Storage.Blobs;
using Microsoft.Data.SqlClient;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class MarkerRejectionTests(AspireTestFixture fixture)
{
    private async Task<string> UserAsync(params string[] roles)
    {
        var (_, token) = await fixture.CreateTestUserAsync(Guid.NewGuid().ToString("N"), "Explorer", roles);
        return token;
    }

    private async Task<JsonElement> Send(HttpMethod method, string path, string token, object? body = null,
        HttpStatusCode status = HttpStatusCode.OK)
    {
        using var request = fixture.AuthedRequest(method, "/api/" + path, token, body);
        using var response = await fixture.ApiClient.SendAsync(request);
        Assert.Equal(status, response.StatusCode);
        return status == HttpStatusCode.OK ? await response.Content.ReadFromJsonAsync<JsonElement>() : default;
    }

    private async Task<int> Submit(string token, string name, double lat = 30, params Guid[] photos) =>
        (await Send(HttpMethod.Post, "markers", token, new
        {
            name, description = "Original", latitude = lat, longitude = -91, type = 0, imageGuids = photos
        })).GetProperty("id").GetInt32();

    private Task<JsonElement> Reject(int id, string mod, HttpStatusCode status = HttpStatusCode.OK) =>
        Send(HttpMethod.Post, $"moderation/markers/{id}/reject", mod, new { moderatorNote = "  Check date  " }, status);

    [Fact]
    public async Task GetMarkerByIdRequiresMatchingOtpAndLeavesItUsableForEdit()
    {
        var owner = await UserAsync();
        var id = await Submit(owner, "OTP test");
        var other = await Submit(owner, "Other marker");
        var otp = Guid.NewGuid().ToString("N");
        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        using var cmd = db.CreateCommand();
        cmd.CommandText = """
            INSERT dbo.OneTimePassword ([Value]) VALUES (@otp);
            INSERT dbo.MarkerAccess (MarkerId, OtpId) VALUES (@id, SCOPE_IDENTITY());
            """;
        cmd.Parameters.AddWithValue("@otp", otp);
        cmd.Parameters.AddWithValue("@id", id);
        await cmd.ExecuteNonQueryAsync();

        var path = $"/api/markers/{id}";
        var link = $"{path}?otp={otp}";
        Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.GetAsync(path)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.GetAsync($"{path}?otp=wrong")).StatusCode);
        var wrongMarker = $"/api/markers/{other}?otp={otp}";
        Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.GetAsync(wrongMarker)).StatusCode);
        await Reject(other, await UserAsync("Moderator"));
        Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.GetAsync(wrongMarker)).StatusCode);
        Assert.Equal(id, (await fixture.ApiClient.GetFromJsonAsync<JsonElement>(link)).GetProperty("id").GetInt32());
        using var edit = await fixture.ApiClient.PutAsJsonAsync(link, new
        {
            name = "Edited", description = "Updated", latitude = 30, longitude = -91, type = 0, isApproved = true
        });
        Assert.Equal(HttpStatusCode.OK, edit.StatusCode);
    }

    private async Task AssertRejectionDismissed(int id, string owner)
    {
        var submissions = await Send(HttpMethod.Get, "auth/submissions", owner);
        Assert.DoesNotContain(submissions.GetProperty("outcomes").EnumerateArray(),
            row => row.GetProperty("outcome").GetString() == "rejected");
        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        using var cmd = db.CreateCommand();
        cmd.CommandText = """
            SELECT COUNT(*) FROM dbo.SubmissionOutcomes
            WHERE OriginalMarkerId = @id AND Outcome = 'rejected' AND DismissedAt IS NOT NULL
            """;
        cmd.Parameters.AddWithValue("@id", id);
        Assert.Equal(1, (int)(await cmd.ExecuteScalarAsync())!);
    }

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task UnapprovedModeratorEditPreservesRejection(bool includePhotos)
    {
        var mod = await UserAsync("Moderator");
        var id = await Submit(await UserAsync(), "Rejected edit");
        await Reject(id, mod);
        using var request = fixture.AuthedRequest(HttpMethod.Put, $"/api/markers/{id}", mod, new
        {
            name = "Edited", description = "Updated", latitude = 30, longitude = -91, type = 0,
            isApproved = false, photoGuids = includePhotos ? Array.Empty<string>() : null
        });
        using var response = await fixture.ApiClient.SendAsync(request);
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        var rejected = await Send(HttpMethod.Get, "moderation/rejected", mod);
        var marker = Assert.Single(rejected.EnumerateArray(), row => row.GetProperty("id").GetInt32() == id);
        Assert.Equal("Check date", marker.GetProperty("rejectionReason").GetString());
    }

    [Fact]
    public async Task DirectApprovalDismissesRejection()
    {
        var owner = await UserAsync();
        var mod = await UserAsync("Moderator");
        var id = await Submit(owner, "Direct approval");
        await Reject(id, mod);
        using var request = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{id}/approval/true", mod);
        using var response = await fixture.ApiClient.SendAsync(request);
        response.EnsureSuccessStatusCode();
        await AssertRejectionDismissed(id, owner);

        using var delete = fixture.AuthedRequest(HttpMethod.Delete, $"/api/moderation/markers/{id}", mod);
        using var forbidden = await fixture.ApiClient.SendAsync(delete);
        Assert.Equal(HttpStatusCode.Forbidden, forbidden.StatusCode);
        var error = await forbidden.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal("Only admins can delete approved markers.", error.GetProperty("message").GetString());
    }

    [Fact]
    public async Task PermanentDeletionDismissesRejection()
    {
        var owner = await UserAsync();
        var mod = await UserAsync("Moderator");
        var id = await Submit(owner, "Permanent deletion");
        await Reject(id, mod);
        await Send(HttpMethod.Delete, $"moderation/markers/{id}", mod, status: HttpStatusCode.NoContent);
        await AssertRejectionDismissed(id, owner);
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task MergeDismissesRejection(bool isApproved)
    {
        var owner = await UserAsync();
        var mod = await UserAsync("Moderator");
        var id = await Submit(owner, "Merge source");
        var targetOwner = await UserAsync();
        var target = await Submit(targetOwner, "Merge target");
        await Reject(target, mod);
        await Reject(id, mod);
        await Send(HttpMethod.Post, $"moderation/markers/{target}/merge", mod, new
        {
            sourceMarkerId = id, name = "Merged", description = "Combined", latitude = 30,
            longitude = -91, type = 0, isApproved, keepPhotoGuids = Array.Empty<string>()
        });
        await AssertRejectionDismissed(id, owner);
        await AssertRejectionDismissed(target, targetOwner);
        var submissions = await Send(HttpMethod.Get, "auth/submissions", owner);
        Assert.Equal("merged", submissions.GetProperty("outcomes")[0].GetProperty("outcome").GetString());
    }

    [Fact]
    public async Task ConcurrentResubmitsReturnOneSuccessAndOneConflict()
    {
        var owner = await UserAsync();
        var id = await Submit(owner, "Concurrent edit");
        await Reject(id, await UserAsync("Moderator"));
        async Task<HttpStatusCode> Resubmit()
        {
            using var request = fixture.AuthedRequest(HttpMethod.Put, $"/api/auth/submissions/{id}", owner, new
            {
                name = "Edited", description = "Updated", latitude = 30, longitude = -91,
                type = 0, photoGuids = Array.Empty<string>()
            });
            using var response = await fixture.ApiClient.SendAsync(request);
            if (response.StatusCode == HttpStatusCode.Conflict)
                Assert.Contains("Only rejected markers can be resubmitted.", await response.Content.ReadAsStringAsync());
            return response.StatusCode;
        }
        var results = await Task.WhenAll(Resubmit(), Resubmit());
        Assert.Equal(new[] { HttpStatusCode.OK, HttpStatusCode.Conflict }, results.Order());
    }

    [Fact]
    public async Task LegacyApprovalRemovesPendingMarkerFromQueue()
    {
        var mod = await UserAsync("Moderator");
        var id = await Submit(await UserAsync(), "Legacy approval");
        bool HasId(JsonElement row) => row.GetProperty("id").GetInt32() == id;
        Assert.Contains((await Send(HttpMethod.Get, "moderation/pending", mod)).EnumerateArray(), HasId);

        await using var db = new SqlConnection(fixture.SqlConnectionString);
        await db.OpenAsync();
        using var cmd = db.CreateCommand();
        cmd.CommandText = "UPDATE dbo.Marker SET IsApproved = 1 WHERE Id = @id AND ModerationStatus = 'Pending'";
        cmd.Parameters.AddWithValue("@id", id);
        Assert.Equal(1, await cmd.ExecuteNonQueryAsync());
        Assert.DoesNotContain((await Send(HttpMethod.Get, "moderation/pending", mod)).EnumerateArray(), HasId);
    }

    [Fact]
    public async Task RejectResubmitAndApproveProtectsVisibilityAndHistory()
    {
        var owner = await UserAsync();
        var other = await UserAsync();
        var mod = await UserAsync("Moderator");
        var device = $"mock-rejection-{Guid.NewGuid():N}";
        using var register = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", owner,
            new { token = device, platform = "ios", notifySubmissionUpdates = true });
        using var registered = await fixture.ApiClient.SendAsync(register);
        registered.EnsureSuccessStatusCode();
        var name = $"Bayou Station {Guid.NewGuid():N}";
        var count = await fixture.ApiClient.GetFromJsonAsync<int>("/api/markers/count");
        var id = await Submit(owner, name);
        bool HasId(JsonElement row) => row.GetProperty("id").GetInt32() == id;
        var rejected = await Reject(id, mod);
        Assert.Equal("Rejected", rejected.GetProperty("moderationStatus").GetString());
        Assert.Equal("Check date", rejected.GetProperty("rejectionReason").GetString());
        await Reject(id, mod, HttpStatusCode.Conflict);
        Assert.DoesNotContain((await Send(HttpMethod.Get, "moderation/pending", mod)).EnumerateArray(), HasId);
        Assert.Contains((await Send(HttpMethod.Get, "moderation/rejected", mod)).EnumerateArray(), HasId);
        Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.GetAsync($"/api/markers/{id}")).StatusCode);
        await Send(HttpMethod.Get, $"markers/{id}", other, status: HttpStatusCode.NotFound);
        Assert.Equal("Rejected", (await Send(HttpMethod.Get, $"markers/{id}", owner)).GetProperty("moderationStatus").GetString());
        Assert.Equal(count, await fixture.ApiClient.GetFromJsonAsync<int>("/api/markers/count"));
        var region = JsonSerializer.Serialize(new { latitude = 30, longitude = -91, latitudeDelta = 1, longitudeDelta = 1 });
        foreach (var path in new[] { $"search?search={Uri.EscapeDataString(name)}",
            $"region?region={Uri.EscapeDataString(region)}" })
            Assert.DoesNotContain((await fixture.ApiClient.GetFromJsonAsync<JsonElement>("/api/markers/" + path)).EnumerateArray(), HasId);

        var authored = await Send(HttpMethod.Get, "auth/submissions", owner);
        Assert.Equal("Rejected", authored.GetProperty("markers")[0].GetProperty("moderationStatus").GetString());
        Assert.Equal("rejected", authored.GetProperty("outcomes")[0].GetProperty("outcome").GetString());

        foreach (var (lat, reason) in new[] { (30.001, "Nearby & similar title"), (32.0, "Similar title") })
        {
            var next = await Submit(other, name, lat);
            var matches = await Send(HttpMethod.Get, $"moderation/markers/{next}/prior-rejections", mod);
            var match = Assert.Single(matches.EnumerateArray(), HasId);
            Assert.Equal(reason, match.GetProperty("matchReason").GetString());
            Assert.Equal("Check date", match.GetProperty("rejectionReason").GetString());
        }

        CapturedFcmPush? push = null;
        for (var i = 0; i < 40 && push is null; i++)
        {
            push = fixture.MockFcm.CapturedPushes.FirstOrDefault(p =>
                p.DeviceToken == device && p.Data.GetValueOrDefault("type") == "submission_rejected");
            if (push is null) await Task.Delay(250);
        }
        Assert.NotNull(push);
        Assert.Equal(id.ToString(), push.Data["markerId"]);
        Assert.Contains(name, push.Body);
        Assert.Contains("Check date", push.Body);

        var pathToEdit = $"auth/submissions/{id}";
        var edit = new { name, description = "Fixed date", latitude = 30.01, longitude = -91, type = 1 };
        await Send(HttpMethod.Put, pathToEdit, other, edit, HttpStatusCode.Forbidden);
        var updated = await Send(HttpMethod.Put, pathToEdit, owner, edit);
        Assert.Equal("Pending", updated.GetProperty("moderationStatus").GetString());
        Assert.Equal("Fixed date", updated.GetProperty("description").GetString());
        await Send(HttpMethod.Put, pathToEdit, owner, edit, HttpStatusCode.Conflict);
        var pending = Assert.Single((await Send(HttpMethod.Get, "moderation/pending", mod)).EnumerateArray(), HasId);
        Assert.Equal("Check date", pending.GetProperty("rejectionReason").GetString());
        Assert.NotNull(pending.GetProperty("resubmittedAt").GetString());
        Assert.Empty((await Send(HttpMethod.Get, "auth/submissions", owner)).GetProperty("outcomes").EnumerateArray());

        using var approve = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{id}/approval/true", mod);
        using var response = await fixture.ApiClient.SendAsync(approve);
        response.EnsureSuccessStatusCode();
        await Reject(id, mod, HttpStatusCode.Conflict);
        await Send(HttpMethod.Put, pathToEdit, owner, edit, HttpStatusCode.Conflict);
        var approved = await fixture.ApiClient.GetFromJsonAsync<JsonElement>($"/api/markers/{id}");
        Assert.True(approved.GetProperty("isApproved").GetBoolean());
        Assert.Equal("Approved", approved.GetProperty("moderationStatus").GetString());
        Assert.True(!approved.TryGetProperty("rejectionReason", out var note) || note.ValueKind == JsonValueKind.Null);
    }

    [Fact]
    public async Task ReplacingPhotosThenDeletingRejectionCleansBlobsAndOutcomes()
    {
        var owner = await UserAsync();
        var mod = await UserAsync("Moderator");
        var container = new BlobContainerClient(fixture.BlobConnectionString, "marker-photos");
        var first = Guid.NewGuid();
        var second = Guid.NewGuid();
        BlobClient Blob(Guid guid) => container.GetBlobClient($"{guid:D}.png");
        foreach (var guid in new[] { first, second }) await Blob(guid).UploadAsync(BinaryData.FromString("test"));
        var id = await Submit(owner, "Photo cleanup", 31, first);
        await Reject(id, mod);
        var edit = new { name = "Photo cleanup", description = "Fixed", latitude = 31, longitude = -91,
            type = 0, photoGuids = new[] { second.ToString() } };
        await Send(HttpMethod.Put, $"auth/submissions/{id}", owner, edit with { photoGuids = new[] { Guid.NewGuid().ToString() } }, HttpStatusCode.BadRequest);
        var updated = await Send(HttpMethod.Put, $"auth/submissions/{id}", owner, edit);
        Assert.Equal($"{second:D}.png", updated.GetProperty("imageFileName").GetString());
        Assert.False((await Blob(first).ExistsAsync()).Value);
        await Reject(id, mod);
        await Send(HttpMethod.Delete, $"moderation/markers/{id}", mod, status: HttpStatusCode.NoContent);
        await Send(HttpMethod.Get, $"markers/{id}", mod, status: HttpStatusCode.NotFound);
        Assert.False((await Blob(second).ExistsAsync()).Value);
        Assert.Empty((await Send(HttpMethod.Get, "auth/submissions", owner)).GetProperty("outcomes").EnumerateArray());
    }
}
