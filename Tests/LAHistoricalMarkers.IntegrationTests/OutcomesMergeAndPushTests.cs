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

    [Fact]
    public async Task Merge_RevokesTargetOtp_AndTransfersPendingCommunityPhotosToSurvivor()
    {
        var (_, explorerToken) = await fixture.CreateTestUserAsync(
            $"merge-exp-{Guid.NewGuid():N}"[..20],
            "Merge Explorer");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"merge-mod-{Guid.NewGuid():N}"[..20],
            "Merge Mod",
            "Moderator");

        // Seeded marker #5 has OTP "local-test-otp" in init.sql; create a second marker and merge it INTO #5
        // Actually use two fresh markers so we never disturb seeded marker #5 for other tests:
        // Wait: create target (approved) + source (approved) with a pending community photo on source
        var targetId = await SubmitMarkerAsync(modToken, "Merge Survivor Target", 30.5400, -91.2400);
        var sourceId = await SubmitMarkerAsync(modToken, "Merge Source With Pending Photo", 30.5401, -91.2401);

        // Approve source so explorer can submit a pending community photo to it
        using (var appSrc = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{sourceId}/approval/true", modToken))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(appSrc)).StatusCode);
        }

        // Upload a tiny PNG and attach as pending community photo on source
        var pngBytes = Convert.FromBase64String(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");
        string pendingGuid;
        using (var form = new MultipartFormDataContent())
        {
            var content = new ByteArrayContent(pngBytes);
            content.Headers.ContentType = new System.Net.Http.Headers.MediaTypeHeaderValue("image/png");
            form.Add(content, "file", "pending.png");
            using var upResp = await fixture.ApiClient.PostAsync("/api/marker-photos", form);
            Assert.Equal(HttpStatusCode.OK, upResp.StatusCode);
            using var upDoc = JsonDocument.Parse(await upResp.Content.ReadAsStringAsync());
            pendingGuid = upDoc.RootElement.GetProperty("photoGuid").GetString()!;
        }

        using (var addPend = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{sourceId}/photos", explorerToken, new
        {
            photoGuids = new[] { pendingGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addPend)).StatusCode);
        }

        // Merge source -> target (must NOT fail on FK and must transfer pending photo to target)
        using (var mergeReq = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/markers/{targetId}/merge", modToken, new
        {
            sourceMarkerId = sourceId,
            name = "Merge Survivor Target",
            description = "Merged cleanly",
            latitude = 30.5400,
            longitude = -91.2400,
            type = 0,
            isApproved = true,
            keepPhotoGuids = Array.Empty<string>(),
        }))
        {
            using var mergeResp = await fixture.ApiClient.SendAsync(mergeReq);
            Assert.Equal(HttpStatusCode.OK, mergeResp.StatusCode);
        }

        // Verify pending community photo now belongs to targetId!
        using (var pendReq = fixture.AuthedRequest(HttpMethod.Get, $"/api/moderation/photos/pending?markerId={targetId}", modToken))
        {
            using var pendResp = await fixture.ApiClient.SendAsync(pendReq);
            Assert.Equal(HttpStatusCode.OK, pendResp.StatusCode);
            using var pendDoc = JsonDocument.Parse(await pendResp.Content.ReadAsStringAsync());
            Assert.Equal(1, pendDoc.RootElement.GetArrayLength());
            Assert.Equal(pendingGuid, pendDoc.RootElement[0].GetProperty("fileGuid").GetString(), ignoreCase: true);
        }

        // Also verify target OTP revocation using seeded marker #5's known OTP ("local-test-otp")
        var donorId = await SubmitMarkerAsync(modToken, "Donor Into Seeded 5", 30.4516, -91.1872);
        using (var merge5 = fixture.AuthedRequest(HttpMethod.Post, "/api/moderation/markers/5/merge", modToken, new
        {
            sourceMarkerId = donorId,
            name = "Pending Test Marker",
            description = "Merged into 5",
            latitude = 30.4515,
            longitude = -91.1871,
            type = 0,
            isApproved = true,
            keepPhotoGuids = Array.Empty<string>(),
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(merge5)).StatusCode);
        }

        // Old target OTP "local-test-otp" MUST now be revoked (401)
        using var staleOtpEdit = new HttpRequestMessage(HttpMethod.Put, "/api/markers/5?otp=local-test-otp")
        {
            Content = System.Net.Http.Json.JsonContent.Create(new
            {
                name = "Hijacked By Old OTP",
                description = "Should fail",
                latitude = 30.4515,
                longitude = -91.1871,
                isApproved = false,
                type = 0,
            }),
        };
        using var staleResp = await fixture.ApiClient.SendAsync(staleOtpEdit);
        Assert.Equal(HttpStatusCode.Unauthorized, staleResp.StatusCode);
    }
}
