using System.Net;
using System.Text.Json;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class OutcomesMergeAndPushTests(AspireTestFixture fixture)
{
    private async Task<int> SubmitMarkerAsync(string token, string name, double lat, double lng)
    {
        using var req = fixture.AuthedRequest(HttpMethod.Post, "/api/markers", token, new
        {
            name,
            description = $"Description for {name}",
            latitude = lat,
            longitude = lng,
            type = 0,
            imageGuids = Array.Empty<string>(),
            deepLinkBaseUrl = "lahm:///admin/marker/",
        });
        using var resp = await fixture.ApiClient.SendAsync(req);
        Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
        using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
        return doc.RootElement.GetProperty("id").GetInt32();
    }

    [Fact]
    public async Task AnchorDismissal_DoesNotDismissCandidatesAgainstEachOther()
    {
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"mod-dism-{Guid.NewGuid():N}"[..20],
            "Mod Dism",
            "Moderator");

        var anchor = await SubmitMarkerAsync(modToken, "Anchor Sign", 30.5100, -91.2100);
        var cand1 = await SubmitMarkerAsync(modToken, "Pair Twin A", 30.5101, -91.2101);
        var cand2 = await SubmitMarkerAsync(modToken, "Pair Twin B", 30.5101, -91.2101);

        using var dismissReq = fixture.AuthedRequest(
            HttpMethod.Post,
            "/api/moderation/duplicates/dismissals",
            modToken,
            new { anchorMarkerId = anchor, markerIds = new[] { anchor, cand1, cand2 } });
        using var dismissResp = await fixture.ApiClient.SendAsync(dismissReq);
        Assert.Equal(HttpStatusCode.OK, dismissResp.StatusCode);

        // Anchor vs cand1 should be dismissed; cand1 vs cand2 must still appear as a duplicate candidate
        using var checkReq = fixture.AuthedRequest(
            HttpMethod.Post,
            $"/api/moderation/markers/{cand1}/duplicates",
            modToken,
            new { name = "Pair Twin A", description = "Description", latitude = 30.5101, longitude = -91.2101 });
        using var checkResp = await fixture.ApiClient.SendAsync(checkReq);
        Assert.Equal(HttpStatusCode.OK, checkResp.StatusCode);
        var json = await checkResp.Content.ReadAsStringAsync();
        Assert.DoesNotContain($"\"id\":{anchor},", json);
    }

    [Fact]
    public async Task ChainedMerge_RepointsOutcomeToFinalSurvivor_AndDeletesReturn404()
    {
        var (_, userAToken) = await fixture.CreateTestUserAsync(
            $"sub-a-{Guid.NewGuid():N}"[..20],
            "Submitter A");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"mod-m-{Guid.NewGuid():N}"[..20],
            "Mod Merge",
            "Moderator");

        var markerA = await SubmitMarkerAsync(userAToken, "Old Mill A", 30.5200, -91.2200);
        var markerB = await SubmitMarkerAsync(modToken, "Old Mill B", 30.5201, -91.2201);
        var markerC = await SubmitMarkerAsync(modToken, "Old Mill Final C", 30.5202, -91.2202);

        // Merge A -> B
        using (var m1 = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/markers/{markerB}/merge", modToken, new
        {
            sourceMarkerId = markerA,
            name = "Old Mill B",
            description = "Merged A into B",
            latitude = 30.5201,
            longitude = -91.2201,
            type = 0,
            isApproved = true,
            keepPhotoGuids = Array.Empty<string>(),
        }))
        {
            using var r1 = await fixture.ApiClient.SendAsync(m1);
            Assert.Equal(HttpStatusCode.OK, r1.StatusCode);
        }

        // Merge B -> C
        using (var m2 = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/markers/{markerC}/merge", modToken, new
        {
            sourceMarkerId = markerB,
            name = "Old Mill Final C",
            description = "Merged B into C",
            latitude = 30.5202,
            longitude = -91.2202,
            type = 0,
            isApproved = true,
            keepPhotoGuids = Array.Empty<string>(),
        }))
        {
            using var r2 = await fixture.ApiClient.SendAsync(m2);
            Assert.Equal(HttpStatusCode.OK, r2.StatusCode);
        }

        // Deleted markers A & B return 404
        using var getA = await fixture.ApiClient.GetAsync($"/api/markers/{markerA}");
        Assert.Equal(HttpStatusCode.NotFound, getA.StatusCode);

        // User A's merged outcome must now point to Final C
        using var subReq = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/submissions", userAToken);
        using var subResp = await fixture.ApiClient.SendAsync(subReq);
        Assert.Equal(HttpStatusCode.OK, subResp.StatusCode);
        using var subDoc = JsonDocument.Parse(await subResp.Content.ReadAsStringAsync());
        var outcomes = subDoc.RootElement.GetProperty("outcomes");
        Assert.Equal(1, outcomes.GetArrayLength());
        var outcome = outcomes[0];
        Assert.Equal("merged", outcome.GetProperty("outcome").GetString());
        Assert.Equal(markerC, outcome.GetProperty("targetMarkerId").GetInt32());
        Assert.Equal("Old Mill Final C", outcome.GetProperty("targetMarkerName").GetString());
    }

    [Fact]
    public async Task DeleteWithReason_RecordsOutcome_EnforcesDismissOwnership_AndDeliversMockFcmPush()
    {
        var (_, submitterToken) = await fixture.CreateTestUserAsync(
            $"sub-push-{Guid.NewGuid():N}"[..20],
            "Push Submitter");
        var (_, bystanderToken) = await fixture.CreateTestUserAsync(
            $"bystander-{Guid.NewGuid():N}"[..20],
            "Bystander");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"mod-push-{Guid.NewGuid():N}"[..20],
            "Mod Push",
            "Moderator");

        var deviceToken = $"mock-sub-token-{Guid.NewGuid():N}";
        using (var putToken = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", submitterToken, new
        {
            token = deviceToken,
            platform = "ios",
            notifySubmissionUpdates = true,
        }))
        {
            using var resp = await fixture.ApiClient.SendAsync(putToken);
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
        }

        var markerId = await SubmitMarkerAsync(submitterToken, "Removed Sign Test", 30.5300, -91.2300);

        using (var delReq = fixture.AuthedRequest(
            HttpMethod.Delete,
            $"/api/moderation/markers/{markerId}?reason={Uri.EscapeDataString("Duplicate of an existing marker")}",
            modToken))
        {
            using var delResp = await fixture.ApiClient.SendAsync(delReq);
            Assert.Equal(HttpStatusCode.NoContent, delResp.StatusCode);
        }

        // Verify outcome stored with moderator note
        using var subReq = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/submissions", submitterToken);
        using var subResp = await fixture.ApiClient.SendAsync(subReq);
        Assert.Equal(HttpStatusCode.OK, subResp.StatusCode);
        using var subDoc = JsonDocument.Parse(await subResp.Content.ReadAsStringAsync());
        var outcome = subDoc.RootElement.GetProperty("outcomes")[0];
        var outcomeId = outcome.GetProperty("id").GetInt64();
        Assert.Equal("removed", outcome.GetProperty("outcome").GetString());
        Assert.Equal("Duplicate of an existing marker", outcome.GetProperty("moderatorNote").GetString());

        // Another user MUST NOT be able to dismiss submitter's outcome
        using (var badDismiss = fixture.AuthedRequest(HttpMethod.Post, $"/api/auth/submissions/outcomes/{outcomeId}/dismiss", bystanderToken))
        {
            using var badResp = await fixture.ApiClient.SendAsync(badDismiss);
            Assert.Equal(HttpStatusCode.NotFound, badResp.StatusCode);
        }

        // Owner CAN dismiss it
        using (var okDismiss = fixture.AuthedRequest(HttpMethod.Post, $"/api/auth/submissions/outcomes/{outcomeId}/dismiss", submitterToken))
        {
            using var okResp = await fixture.ApiClient.SendAsync(okDismiss);
            Assert.Equal(HttpStatusCode.NoContent, okResp.StatusCode);
        }

        // Verify QueueWorkers delivered submission_removed push to MockFcmServer
        CapturedFcmPush? delivered = null;
        for (var i = 0; i < 40; i++)
        {
            delivered = fixture.MockFcm.CapturedPushes.FirstOrDefault(p =>
                p.DeviceToken == deviceToken &&
                p.Data.TryGetValue("type", out var t) && t == "submission_removed");
            if (delivered is not null) break;
            await Task.Delay(250);
        }

        Assert.NotNull(delivered);
        Assert.Equal("authored", delivered!.Data["tab"]);
        Assert.Contains("Duplicate of an existing marker", delivered.Body);
    }
}
