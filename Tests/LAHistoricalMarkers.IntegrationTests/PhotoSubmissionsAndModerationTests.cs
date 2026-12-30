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
}
