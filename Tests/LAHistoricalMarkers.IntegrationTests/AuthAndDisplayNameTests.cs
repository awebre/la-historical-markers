using System.Net;
using System.Text.Json;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class AuthAndDisplayNameTests(AspireTestFixture fixture)
{
    [Fact]
    public async Task PatchMe_AllowsSettingClearingAndRejectsOver128Chars()
    {
        var (_, token) = await fixture.CreateTestUserAsync(
            $"dn-user-{Guid.NewGuid():N}"[..20],
            "Initial Name");

        // Update to valid display name
        using var setReq = fixture.AuthedRequest(HttpMethod.Patch, "/api/auth/me", token, new { displayName = "  Bayou Explorer  " });
        using var setResp = await fixture.ApiClient.SendAsync(setReq);
        Assert.Equal(HttpStatusCode.OK, setResp.StatusCode);
        using (var doc = JsonDocument.Parse(await setResp.Content.ReadAsStringAsync()))
        {
            Assert.Equal("Bayou Explorer", doc.RootElement.GetProperty("displayName").GetString());
        }

        // Clear with empty, whitespace, null, and omitted field — all must succeed (200) and return ""
        object[] clearPayloads =
        [
            new { displayName = "" },
            new { displayName = "   " },
            new { displayName = (string?)null },
            new { },
        ];
        foreach (var payload in clearPayloads)
        {
            using var clearReq = fixture.AuthedRequest(HttpMethod.Patch, "/api/auth/me", token, payload);
            using var clearResp = await fixture.ApiClient.SendAsync(clearReq);
            Assert.Equal(HttpStatusCode.OK, clearResp.StatusCode);
            using var doc = JsonDocument.Parse(await clearResp.Content.ReadAsStringAsync());
            Assert.Equal(string.Empty, doc.RootElement.GetProperty("displayName").GetString());
        }

        // Subsequent authenticated read must still succeed cleanly
        using var meReq = fixture.AuthedRequest(HttpMethod.Get, "/api/auth/me", token);
        using var meResp = await fixture.ApiClient.SendAsync(meReq);
        Assert.Equal(HttpStatusCode.OK, meResp.StatusCode);

        // 128 chars allowed, 129 chars rejected with 400
        using var ok128Req = fixture.AuthedRequest(HttpMethod.Patch, "/api/auth/me", token, new { displayName = new string('a', 128) });
        using var ok128Resp = await fixture.ApiClient.SendAsync(ok128Req);
        Assert.Equal(HttpStatusCode.OK, ok128Resp.StatusCode);

        using var bad129Req = fixture.AuthedRequest(HttpMethod.Patch, "/api/auth/me", token, new { displayName = new string('a', 129) });
        using var bad129Resp = await fixture.ApiClient.SendAsync(bad129Req);
        Assert.Equal(HttpStatusCode.BadRequest, bad129Resp.StatusCode);
    }

    [Fact]
    public async Task AnonymousPasskeyOptions_UsesFriendlyPromptLabel_WhenDisplayNameBlank_AndRejectsOver128()
    {
        using var req = new HttpRequestMessage(HttpMethod.Post, "/api/auth/passkeys/register/anonymous/options")
        {
            Content = System.Net.Http.Json.JsonContent.Create(new { displayName = "" }),
        };
        using var resp = await fixture.ApiClient.SendAsync(req);
        Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
        using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
        var optionsJson = doc.RootElement.GetProperty("optionsJson").GetString()!;
        Assert.Contains("LAHM Explorer", optionsJson);

        using var badReq = new HttpRequestMessage(HttpMethod.Post, "/api/auth/passkeys/register/anonymous/options")
        {
            Content = System.Net.Http.Json.JsonContent.Create(new { displayName = new string('z', 129) }),
        };
        using var badResp = await fixture.ApiClient.SendAsync(badReq);
        Assert.Equal(HttpStatusCode.BadRequest, badResp.StatusCode);
    }

    [Fact]
    public async Task PushTokenEndpoints_ClampModeratorFlagsForRegularUsers_AndSupport512CharAsciiTokens()
    {
        var (_, userToken) = await fixture.CreateTestUserAsync(
            $"push-u-{Guid.NewGuid():N}"[..20],
            "Regular User");

        var longToken = "fcm-" + new string('x', 508); // 512 ASCII chars
        Assert.Equal(512, longToken.Length);

        using var putReq = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", userToken, new
        {
            token = longToken,
            platform = "ios",
            notifyPendingMarkers = true,
            notifyReports = true,
            notifyFeedback = true,
            notifySubmissionUpdates = true,
        });
        using var putResp = await fixture.ApiClient.SendAsync(putReq);
        Assert.Equal(HttpStatusCode.OK, putResp.StatusCode);

        // Status endpoint must work on Native AOT (regression check for private PushTokenRow DAP017 bug)
        using var statusReq = fixture.AuthedRequest(
            HttpMethod.Get,
            $"/api/push-tokens/status?token={Uri.EscapeDataString(longToken)}",
            userToken);
        using var statusResp = await fixture.ApiClient.SendAsync(statusReq);
        Assert.Equal(HttpStatusCode.OK, statusResp.StatusCode);
        using var statusDoc = JsonDocument.Parse(await statusResp.Content.ReadAsStringAsync());
        Assert.True(statusDoc.RootElement.GetProperty("registered").GetBoolean());
        Assert.False(statusDoc.RootElement.GetProperty("notifyPendingMarkers").GetBoolean());
        Assert.False(statusDoc.RootElement.GetProperty("notifyReports").GetBoolean());
        Assert.False(statusDoc.RootElement.GetProperty("notifyFeedback").GetBoolean());
        Assert.True(statusDoc.RootElement.GetProperty("notifySubmissionUpdates").GetBoolean());

        using var delReq = fixture.AuthedRequest(
            HttpMethod.Delete,
            $"/api/push-tokens?token={Uri.EscapeDataString(longToken)}",
            userToken);
        using var delResp = await fixture.ApiClient.SendAsync(delReq);
        Assert.True(delResp.IsSuccessStatusCode);
    }
}
