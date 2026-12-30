using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class PhotoSubmissionsAndModerationTests(AspireTestFixture fixture)
{
    // Minimal valid 1x1 PNG bytes
    private static readonly byte[] TinyPngBytes = Convert.FromBase64String(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private async Task<string> UploadTinyPhotoAsync()
    {
        using var form = new MultipartFormDataContent();
        var fileContent = new ByteArrayContent(TinyPngBytes);
        fileContent.Headers.ContentType = new MediaTypeHeaderValue("image/png");
        form.Add(fileContent, "file", "test.png");

        using var resp = await fixture.ApiClient.PostAsync("/api/marker-photos", form);
        Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
        using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
        var guid = doc.RootElement.GetProperty("photoGuid").GetString();
        Assert.False(string.IsNullOrWhiteSpace(guid));
        return guid!;
    }

    private async Task<int> CreateApprovedMarkerAsync(string modToken, string name, double lat, double lng)
    {
        using var createReq = fixture.AuthedRequest(HttpMethod.Post, "/api/markers", modToken, new
        {
            name,
            description = $"Description for {name}",
            latitude = lat,
            longitude = lng,
            type = 0,
            imageGuids = Array.Empty<string>(),
            deepLinkBaseUrl = "lahm:///admin/marker/",
        });
        using var createResp = await fixture.ApiClient.SendAsync(createReq);
        Assert.Equal(HttpStatusCode.OK, createResp.StatusCode);
        using var doc = JsonDocument.Parse(await createResp.Content.ReadAsStringAsync());
        var id = doc.RootElement.GetProperty("id").GetInt32();

        using var approveReq = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{id}/approval/true", modToken);
        using var approveResp = await fixture.ApiClient.SendAsync(approveReq);
        Assert.Equal(HttpStatusCode.OK, approveResp.StatusCode);
        return id;
    }

    [Fact]
    public async Task CommunityPhotoSubmission_HiddenUntilApproved_DeliversModeratorAndUploaderPushes()
    {
        var (_, uploaderToken) = await fixture.CreateTestUserAsync(
            $"photo-up-{Guid.NewGuid():N}"[..20],
            "Bayou Photographer");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"photo-mod-{Guid.NewGuid():N}"[..20],
            "Photo Mod",
            "Moderator");

        var modDevice = $"mock-mod-photo-{Guid.NewGuid():N}";
        var uploaderDevice = $"mock-up-photo-{Guid.NewGuid():N}";

        using (var r1 = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", modToken, new
        {
            token = modDevice,
            platform = "ios",
            notifyPendingMarkers = true,
            notifySubmissionUpdates = false,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(r1)).StatusCode);
        }

        using (var r2 = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", uploaderToken, new
        {
            token = uploaderDevice,
            platform = "ios",
            notifySubmissionUpdates = true,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(r2)).StatusCode);
        }

        var markerId = await CreateApprovedMarkerAsync(modToken, "Photo Contribution Marker", 30.6100, -91.3100);
        var photoGuid = await UploadTinyPhotoAsync();

        // 1. Regular signed-in user submits photo -> pending, not approved immediately
        using (var addReq = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{markerId}/photos", uploaderToken, new
        {
            photoGuids = new[] { photoGuid },
        }))
        {
            using var addResp = await fixture.ApiClient.SendAsync(addReq);
            Assert.Equal(HttpStatusCode.OK, addResp.StatusCode);
            using var addDoc = JsonDocument.Parse(await addResp.Content.ReadAsStringAsync());
            Assert.False(addDoc.RootElement.GetProperty("approvedImmediately").GetBoolean());
            Assert.Equal(1, addDoc.RootElement.GetProperty("addedCount").GetInt32());
        }

        // 2. Public GET /api/markers/{id} MUST NOT expose the unapproved photo
        using (var pubGet = await fixture.ApiClient.GetAsync($"/api/markers/{markerId}"))
        {
            Assert.Equal(HttpStatusCode.OK, pubGet.StatusCode);
            using var pubDoc = JsonDocument.Parse(await pubGet.Content.ReadAsStringAsync());
            Assert.Equal(0, pubDoc.RootElement.GetProperty("photos").GetArrayLength());
        }

        // 3. Moderator sees it in GET /api/moderation/photos/pending?markerId=...
        int pendingPhotoId;
        using (var pendReq = fixture.AuthedRequest(HttpMethod.Get, $"/api/moderation/photos/pending?markerId={markerId}", modToken))
        {
            using var pendResp = await fixture.ApiClient.SendAsync(pendReq);
            Assert.Equal(HttpStatusCode.OK, pendResp.StatusCode);
            using var pendDoc = JsonDocument.Parse(await pendResp.Content.ReadAsStringAsync());
            Assert.Equal(1, pendDoc.RootElement.GetArrayLength());
            var item = pendDoc.RootElement[0];
            pendingPhotoId = item.GetProperty("id").GetInt32();
            Assert.True(item.GetProperty("hasSubmitter").GetBoolean());
            Assert.Equal("Bayou Photographer", item.GetProperty("submittedByDisplayName").GetString());
        }

        // 4. Verify moderator received pending_photo push
        CapturedFcmPush? modPush = null;
        for (var i = 0; i < 40; i++)
        {
            modPush = fixture.MockFcm.CapturedPushes.FirstOrDefault(p =>
                p.DeviceToken == modDevice &&
                p.Data.TryGetValue("type", out var t) && t == "pending_photo");
            if (modPush is not null) break;
            await Task.Delay(250);
        }
        Assert.NotNull(modPush);
        Assert.Equal("pending", modPush!.Data["tab"]);

        // 5. Moderator approves photo -> becomes visible & sets cover photo
        using (var approveReq = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/photos/{pendingPhotoId}/approve", modToken))
        {
            Assert.Equal(HttpStatusCode.NoContent, (await fixture.ApiClient.SendAsync(approveReq)).StatusCode);
        }

        using (var pubGet2 = await fixture.ApiClient.GetAsync($"/api/markers/{markerId}"))
        {
            Assert.Equal(HttpStatusCode.OK, pubGet2.StatusCode);
            using var pubDoc2 = JsonDocument.Parse(await pubGet2.Content.ReadAsStringAsync());
            Assert.Equal(1, pubDoc2.RootElement.GetProperty("photos").GetArrayLength());
            Assert.Contains(photoGuid, pubDoc2.RootElement.GetProperty("imageFileName").GetString(), StringComparison.OrdinalIgnoreCase);
        }

        // 6. Uploader receives photo_approved outcome + push
        using (var subReq = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/submissions", uploaderToken))
        {
            using var subResp = await fixture.ApiClient.SendAsync(subReq);
            Assert.Equal(HttpStatusCode.OK, subResp.StatusCode);
            using var subDoc = JsonDocument.Parse(await subResp.Content.ReadAsStringAsync());
            var outcomes = subDoc.RootElement.GetProperty("outcomes");
            Assert.Contains(outcomes.EnumerateArray(), o =>
                o.GetProperty("outcome").GetString() == "photo_approved" &&
                o.GetProperty("targetMarkerId").GetInt32() == markerId);
        }

        CapturedFcmPush? upPush = null;
        for (var i = 0; i < 40; i++)
        {
            upPush = fixture.MockFcm.CapturedPushes.FirstOrDefault(p =>
                p.DeviceToken == uploaderDevice &&
                p.Data.TryGetValue("type", out var t) && t == "photo_approved");
            if (upPush is not null) break;
            await Task.Delay(250);
        }
        Assert.NotNull(upPush);
        Assert.Equal(markerId.ToString(), upPush!.Data["markerId"]);
    }

    [Fact]
    public async Task RejectPendingPhoto_RecordsReasonOutcomeAndNotifiesUploader()
    {
        var (_, uploaderToken) = await fixture.CreateTestUserAsync(
            $"photo-rej-{Guid.NewGuid():N}"[..20],
            "Reject Submitter");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"photo-rmod-{Guid.NewGuid():N}"[..20],
            "Reject Mod",
            "Moderator");

        var uploaderDevice = $"mock-up-rej-{Guid.NewGuid():N}";
        using (var r = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", uploaderToken, new
        {
            token = uploaderDevice,
            platform = "ios",
            notifySubmissionUpdates = true,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(r)).StatusCode);
        }

        var markerId = await CreateApprovedMarkerAsync(modToken, "Photo Reject Marker", 30.6200, -91.3200);
        var photoGuid = await UploadTinyPhotoAsync();

        using (var addReq = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{markerId}/photos", uploaderToken, new
        {
            photoGuids = new[] { photoGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addReq)).StatusCode);
        }

        int pendingPhotoId;
        using (var pendReq = fixture.AuthedRequest(HttpMethod.Get, $"/api/moderation/photos/pending?markerId={markerId}", modToken))
        {
            using var pendDoc = JsonDocument.Parse(await (await fixture.ApiClient.SendAsync(pendReq)).Content.ReadAsStringAsync());
            pendingPhotoId = pendDoc.RootElement[0].GetProperty("id").GetInt32();
        }

        using (var rejReq = fixture.AuthedRequest(
            HttpMethod.Delete,
            $"/api/moderation/photos/{pendingPhotoId}?reason={Uri.EscapeDataString("Photo is blurry")}",
            modToken))
        {
            Assert.Equal(HttpStatusCode.NoContent, (await fixture.ApiClient.SendAsync(rejReq)).StatusCode);
        }

        // Outcome recorded with moderatorNote
        using (var subReq = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/submissions", uploaderToken))
        {
            using var subDoc = JsonDocument.Parse(await (await fixture.ApiClient.SendAsync(subReq)).Content.ReadAsStringAsync());
            var outcomes = subDoc.RootElement.GetProperty("outcomes");
            Assert.Contains(outcomes.EnumerateArray(), o =>
                o.GetProperty("outcome").GetString() == "photo_rejected" &&
                o.GetProperty("moderatorNote").GetString() == "Photo is blurry");
        }

        CapturedFcmPush? rejPush = null;
        for (var i = 0; i < 40; i++)
        {
            rejPush = fixture.MockFcm.CapturedPushes.FirstOrDefault(p =>
                p.DeviceToken == uploaderDevice &&
                p.Data.TryGetValue("type", out var t) && t == "photo_rejected");
            if (rejPush is not null) break;
            await Task.Delay(250);
        }
        Assert.NotNull(rejPush);
        Assert.Contains("Photo is blurry", rejPush!.Body);
    }

    [Fact]
    public async Task ModeratorDirectPhotoUpload_AndEditMarkerPhotoSync_WorkAndRejectForeignPhotos()
    {
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"mod-editp-{Guid.NewGuid():N}"[..20],
            "Edit Photo Mod",
            "Moderator");

        var markerA = await CreateApprovedMarkerAsync(modToken, "Mod Photo Marker A", 30.6300, -91.3300);
        var markerB = await CreateApprovedMarkerAsync(modToken, "Mod Photo Marker B", 30.6310, -91.3310);

        var photo1 = await UploadTinyPhotoAsync();
        var photo2 = await UploadTinyPhotoAsync();
        var foreignPhoto = await UploadTinyPhotoAsync();

        // Moderator adds photo1 directly to markerA -> approved immediately
        using (var addA = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{markerA}/photos", modToken, new
        {
            photoGuids = new[] { photo1 },
        }))
        {
            using var resp = await fixture.ApiClient.SendAsync(addA);
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
            Assert.True(doc.RootElement.GetProperty("approvedImmediately").GetBoolean());
        }

        // Attach foreignPhoto to markerB
        using (var addB = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{markerB}/photos", modToken, new
        {
            photoGuids = new[] { foreignPhoto },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addB)).StatusCode);
        }

        // Trying to hijack foreignPhoto onto markerA via PUT /api/markers/{markerA} returns 400
        using (var badEdit = fixture.AuthedRequest(HttpMethod.Put, $"/api/markers/{markerA}", modToken, new
        {
            name = "Mod Photo Marker A",
            description = "Desc",
            latitude = 30.6300,
            longitude = -91.3300,
            isApproved = true,
            type = 0,
            photoGuids = new[] { photo1, foreignPhoto },
        }))
        {
            Assert.Equal(HttpStatusCode.BadRequest, (await fixture.ApiClient.SendAsync(badEdit)).StatusCode);
        }

        // Valid moderator edit adds photo2 and sets photo2 as primary cover
        using (var okEdit = fixture.AuthedRequest(HttpMethod.Put, $"/api/markers/{markerA}", modToken, new
        {
            name = "Mod Photo Marker A",
            description = "Desc",
            latitude = 30.6300,
            longitude = -91.3300,
            isApproved = true,
            type = 0,
            photoGuids = new[] { photo1, photo2 },
            primaryPhotoGuid = photo2,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(okEdit)).StatusCode);
        }

        using (var getA = await fixture.ApiClient.GetAsync($"/api/markers/{markerA}"))
        {
            using var doc = JsonDocument.Parse(await getA.Content.ReadAsStringAsync());
            var photos = doc.RootElement.GetProperty("photos");
            Assert.Equal(2, photos.GetArrayLength());
            Assert.Equal(photo2, photos[0].GetProperty("fileGuid").GetString(), ignoreCase: true);
            Assert.Contains(photo2, doc.RootElement.GetProperty("imageFileName").GetString(), StringComparison.OrdinalIgnoreCase);
        }
    }

    [Fact]
    public async Task PhotoModerationAuth_TenPhotoCap_AndEditPreservesPendingPhotos()
    {
        var (_, explorerToken) = await fixture.CreateTestUserAsync(
            $"photo-exp-{Guid.NewGuid():N}"[..20],
            "Explorer User");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"photo-capm-{Guid.NewGuid():N}"[..20],
            "Cap Mod",
            "Moderator");

        // 1. Auth enforcement on moderation photo endpoints (401 anonymous, 403 Explorer)
        using (var anonGet = await fixture.ApiClient.GetAsync("/api/moderation/photos/pending"))
        {
            Assert.Equal(HttpStatusCode.Unauthorized, anonGet.StatusCode);
        }
        using (var expGet = fixture.AuthedRequest(HttpMethod.Get, "/api/moderation/photos/pending", explorerToken))
        {
            Assert.Equal(HttpStatusCode.Forbidden, (await fixture.ApiClient.SendAsync(expGet)).StatusCode);
        }
        using (var expApprove = fixture.AuthedRequest(HttpMethod.Post, "/api/moderation/photos/999999/approve", explorerToken))
        {
            Assert.Equal(HttpStatusCode.Forbidden, (await fixture.ApiClient.SendAsync(expApprove)).StatusCode);
        }
        using (var expReject = fixture.AuthedRequest(HttpMethod.Delete, "/api/moderation/photos/999999", explorerToken))
        {
            Assert.Equal(HttpStatusCode.Forbidden, (await fixture.ApiClient.SendAsync(expReject)).StatusCode);
        }

        // 2. Non-moderator cannot attach community photo to an unapproved marker (404)
        int unapprovedMarkerId;
        using (var createReq = fixture.AuthedRequest(HttpMethod.Post, "/api/markers", explorerToken, new
        {
            name = "Unapproved Marker Photo Guard",
            description = "Pending marker",
            latitude = 30.6400,
            longitude = -91.3400,
            type = 0,
            imageGuids = Array.Empty<string>(),
            deepLinkBaseUrl = "lahm:///admin/marker/",
        }))
        {
            using var resp = await fixture.ApiClient.SendAsync(createReq);
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
            unapprovedMarkerId = doc.RootElement.GetProperty("id").GetInt32();
        }
        var orphanGuid = await UploadTinyPhotoAsync();
        using (var unapprovedAdd = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{unapprovedMarkerId}/photos", explorerToken, new
        {
            photoGuids = new[] { orphanGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.SendAsync(unapprovedAdd)).StatusCode);
        }

        // 3. 10-photo cap enforcement
        var markerId = await CreateApprovedMarkerAsync(modToken, "Ten Photo Cap Marker", 30.6410, -91.3410);
        var tenGuids = new List<string>();
        for (var i = 0; i < 10; i++)
        {
            tenGuids.Add(await UploadTinyPhotoAsync());
        }
        using (var add10 = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{markerId}/photos", modToken, new
        {
            photoGuids = tenGuids,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(add10)).StatusCode);
        }
        var eleventhGuid = await UploadTinyPhotoAsync();
        using (var add11 = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{markerId}/photos", explorerToken, new
        {
            photoGuids = new[] { eleventhGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.BadRequest, (await fixture.ApiClient.SendAsync(add11)).StatusCode);
        }

        // 4. Moderator edit with photoGuids preserves pending community photos & clears cover when empty
        var editMarkerId = await CreateApprovedMarkerAsync(modToken, "Preserve Pending Photo Marker", 30.6420, -91.3420);
        var approvedGuid = await UploadTinyPhotoAsync();
        var pendingGuid = await UploadTinyPhotoAsync();

        using (var addApp = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{editMarkerId}/photos", modToken, new
        {
            photoGuids = new[] { approvedGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addApp)).StatusCode);
        }
        using (var addPend = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{editMarkerId}/photos", explorerToken, new
        {
            photoGuids = new[] { pendingGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addPend)).StatusCode);
        }

        // Legacy edit (photoGuids omitted/null) leaves approved photos untouched
        using (var legacyEdit = fixture.AuthedRequest(HttpMethod.Put, $"/api/markers/{editMarkerId}", modToken, new
        {
            name = "Preserve Pending Photo Marker",
            description = "Legacy edit",
            latitude = 30.6420,
            longitude = -91.3420,
            isApproved = true,
            type = 0,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(legacyEdit)).StatusCode);
        }
        using (var checkLegacy = await fixture.ApiClient.GetAsync($"/api/markers/{editMarkerId}"))
        {
            using var doc = JsonDocument.Parse(await checkLegacy.Content.ReadAsStringAsync());
            Assert.Equal(1, doc.RootElement.GetProperty("photos").GetArrayLength());
        }

        // Moderator removes all approved photos (photoGuids = []) -> cover becomes null, pending community photo STILL exists
        using (var clearPhotos = fixture.AuthedRequest(HttpMethod.Put, $"/api/markers/{editMarkerId}", modToken, new
        {
            name = "Preserve Pending Photo Marker",
            description = "Cleared photos",
            latitude = 30.6420,
            longitude = -91.3420,
            isApproved = true,
            type = 0,
            photoGuids = Array.Empty<string>(),
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(clearPhotos)).StatusCode);
        }
        using (var checkCleared = await fixture.ApiClient.GetAsync($"/api/markers/{editMarkerId}"))
        {
            using var doc = JsonDocument.Parse(await checkCleared.Content.ReadAsStringAsync());
            Assert.Equal(0, doc.RootElement.GetProperty("photos").GetArrayLength());
            Assert.Equal(JsonValueKind.Null, doc.RootElement.GetProperty("imageFileName").ValueKind);
        }
        using (var checkPending = fixture.AuthedRequest(HttpMethod.Get, $"/api/moderation/photos/pending?markerId={editMarkerId}", modToken))
        {
            using var resp = await fixture.ApiClient.SendAsync(checkPending);
            Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
            using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
            Assert.Equal(1, doc.RootElement.GetArrayLength());
            Assert.Equal(pendingGuid, doc.RootElement[0].GetProperty("fileGuid").GetString(), ignoreCase: true);
        }
    }

    [Fact]
    public async Task ApproveEnforcesTenPhotoCap_RejectsMissingBlobs_AndMergeRepointsPhotoApprovedOutcome()
    {
        var (_, explorerToken) = await fixture.CreateTestUserAsync(
            $"photo-tr3-{Guid.NewGuid():N}"[..20],
            "Track3 Explorer");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"photo-tr3m-{Guid.NewGuid():N}"[..20],
            "Track3 Mod",
            "Moderator");

        var capMarkerId = await CreateApprovedMarkerAsync(modToken, "Nine Plus Two Pending Cap", 30.6500, -91.3500);

        // 1. Fake/nonexistent blob GUID must be rejected with 400
        var fakeGuid = Guid.NewGuid().ToString("D");
        using (var fakeReq = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{capMarkerId}/photos", explorerToken, new
        {
            photoGuids = new[] { fakeGuid },
        }))
        {
            Assert.Equal(HttpStatusCode.BadRequest, (await fixture.ApiClient.SendAsync(fakeReq)).StatusCode);
        }

        // 2. Attach 9 approved photos + 2 separate pending community photos
        var nineGuids = new List<string>();
        for (var i = 0; i < 9; i++) nineGuids.Add(await UploadTinyPhotoAsync());
        using (var add9 = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{capMarkerId}/photos", modToken, new
        {
            photoGuids = nineGuids,
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(add9)).StatusCode);
        }

        var pendGuid1 = await UploadTinyPhotoAsync();
        var pendGuid2 = await UploadTinyPhotoAsync();
        using (var addP1 = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{capMarkerId}/photos", explorerToken, new
        {
            photoGuids = new[] { pendGuid1 },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addP1)).StatusCode);
        }
        using (var addP2 = fixture.AuthedRequest(HttpMethod.Post, $"/api/markers/{capMarkerId}/photos", explorerToken, new
        {
            photoGuids = new[] { pendGuid2 },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(addP2)).StatusCode);
        }

        int[] pendingIds;
        using (var listPend = fixture.AuthedRequest(HttpMethod.Get, $"/api/moderation/photos/pending?markerId={capMarkerId}", modToken))
        {
            using var doc = JsonDocument.Parse(await (await fixture.ApiClient.SendAsync(listPend)).Content.ReadAsStringAsync());
            Assert.Equal(2, doc.RootElement.GetArrayLength());
            pendingIds = doc.RootElement.EnumerateArray().Select(e => e.GetProperty("id").GetInt32()).ToArray();
        }

        // First approval takes marker from 9 -> 10 (204)
        using (var app1 = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/photos/{pendingIds[0]}/approve", modToken))
        {
            Assert.Equal(HttpStatusCode.NoContent, (await fixture.ApiClient.SendAsync(app1)).StatusCode);
        }
        // Second approval MUST fail with 400 (already at 10-photo cap!)
        using (var app2 = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/photos/{pendingIds[1]}/approve", modToken))
        {
            Assert.Equal(HttpStatusCode.BadRequest, (await fixture.ApiClient.SendAsync(app2)).StatusCode);
        }
        using (var getCap = await fixture.ApiClient.GetAsync($"/api/markers/{capMarkerId}"))
        {
            using var doc = JsonDocument.Parse(await getCap.Content.ReadAsStringAsync());
            Assert.Equal(10, doc.RootElement.GetProperty("photos").GetArrayLength());
        }

        // 3. Merge capMarkerId -> survivorMarkerId and confirm explorer's photo_approved outcome repoints to survivor!
        var survivorId = await CreateApprovedMarkerAsync(modToken, "Photo Outcome Survivor", 30.6501, -91.3501);
        using (var mergeReq = fixture.AuthedRequest(HttpMethod.Post, $"/api/moderation/markers/{survivorId}/merge", modToken, new
        {
            sourceMarkerId = capMarkerId,
            name = "Photo Outcome Survivor",
            description = "Merged",
            latitude = 30.6501,
            longitude = -91.3501,
            type = 0,
            isApproved = true,
            keepPhotoGuids = new[] { pendGuid1 },
        }))
        {
            Assert.Equal(HttpStatusCode.OK, (await fixture.ApiClient.SendAsync(mergeReq)).StatusCode);
        }

        using (var subReq = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/submissions", explorerToken))
        {
            using var doc = JsonDocument.Parse(await (await fixture.ApiClient.SendAsync(subReq)).Content.ReadAsStringAsync());
            var outcomes = doc.RootElement.GetProperty("outcomes");
            Assert.Contains(outcomes.EnumerateArray(), o =>
                o.GetProperty("outcome").GetString() == "photo_approved" &&
                o.GetProperty("targetMarkerId").GetInt32() == survivorId &&
                o.GetProperty("targetMarkerName").GetString() == "Photo Outcome Survivor");
        }
    }
}
