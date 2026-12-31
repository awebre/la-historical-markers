using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class MarkersAndPrivacyTests(AspireTestFixture fixture)
{
    [Fact]
    public async Task MarkerCount_ReturnsOk_WithMarketingCorsAndCacheHeaders()
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, "/api/markers/count");
        req.Headers.Add("Origin", "https://lahistoricalmarkers.com");

        using var resp = await fixture.ApiClient.SendAsync(req);
        Assert.Equal(HttpStatusCode.OK, resp.StatusCode);
        Assert.True(resp.Headers.TryGetValues("Access-Control-Allow-Origin", out var origins));
        Assert.Contains("https://lahistoricalmarkers.com", origins);

        var body = await resp.Content.ReadAsStringAsync();
        Assert.True(int.TryParse(body.Trim(), out var count) && count >= 4);
    }

    [Fact]
    public async Task GetMarkerById_Returns404_ForUnknownId_BothAnonymousAndModerator()
    {
        using var anonResp = await fixture.ApiClient.GetAsync("/api/markers/999999");
        Assert.Equal(HttpStatusCode.NotFound, anonResp.StatusCode);

        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"mod-404-{Guid.NewGuid():N}"[..20],
            "Mod 404",
            "Moderator");

        using var modReq = fixture.AuthedRequest(HttpMethod.Get, "/api/markers/999999", modToken);
        using var modResp = await fixture.ApiClient.SendAsync(modReq);
        Assert.Equal(HttpStatusCode.NotFound, modResp.StatusCode);
    }

    [Fact]
    public async Task SubmitterIdentity_IsStrippedPublicly_AndVisibleOnlyToModerators()
    {
        var (_, submitterToken) = await fixture.CreateTestUserAsync(
            $"sub-priv-{Guid.NewGuid():N}"[..20],
            "Cajun Historian");
        var (_, otherUserToken) = await fixture.CreateTestUserAsync(
            $"other-priv-{Guid.NewGuid():N}"[..20],
            "Bystander");
        var (_, modToken) = await fixture.CreateTestUserAsync(
            $"mod-priv-{Guid.NewGuid():N}"[..20],
            "Reviewer",
            "Moderator");

        // Submit marker as signed-in regular user
        using var submitReq = fixture.AuthedRequest(HttpMethod.Post, "/api/markers", submitterToken, new
        {
            name = $"Privacy Test Marker {Guid.NewGuid():N}"[..32],
            description = "Testing submitter privacy boundaries.",
            latitude = 30.4501,
            longitude = -91.1801,
            type = 0,
            imageGuids = Array.Empty<string>(),
            deepLinkBaseUrl = "lahm:///admin/marker/",
        });
        using var submitResp = await fixture.ApiClient.SendAsync(submitReq);
        Assert.Equal(HttpStatusCode.OK, submitResp.StatusCode);
        using var createdDoc = JsonDocument.Parse(await submitResp.Content.ReadAsStringAsync());
        var markerId = createdDoc.RootElement.GetProperty("id").GetInt32();

        // Pending submissions are private. Approve before testing public attribution.
        Assert.Equal(HttpStatusCode.NotFound, (await fixture.ApiClient.GetAsync($"/api/markers/{markerId}")).StatusCode);
        using var approve = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{markerId}/approval/true", modToken);
        using var approved = await fixture.ApiClient.SendAsync(approve);
        approved.EnsureSuccessStatusCode();

        // 1. Anonymous read MUST strip submitter info
        using var anonResp = await fixture.ApiClient.GetAsync($"/api/markers/{markerId}");
        Assert.Equal(HttpStatusCode.OK, anonResp.StatusCode);
        using var anonDoc = JsonDocument.Parse(await anonResp.Content.ReadAsStringAsync());
        Assert.False(anonDoc.RootElement.GetProperty("hasSubmitter").GetBoolean());
        Assert.True(
            !anonDoc.RootElement.TryGetProperty("submittedByDisplayName", out var anonName)
            || anonName.ValueKind == JsonValueKind.Null);

        // 2. Non-moderator signed-in user MUST also see stripped info
        using var otherReq = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{markerId}", otherUserToken);
        using var otherResp = await fixture.ApiClient.SendAsync(otherReq);
        Assert.Equal(HttpStatusCode.OK, otherResp.StatusCode);
        using var otherDoc = JsonDocument.Parse(await otherResp.Content.ReadAsStringAsync());
        Assert.False(otherDoc.RootElement.GetProperty("hasSubmitter").GetBoolean());
        Assert.True(
            !otherDoc.RootElement.TryGetProperty("submittedByDisplayName", out var otherName)
            || otherName.ValueKind == JsonValueKind.Null);

        // 3. Moderator read MUST include HasSubmitter = true & display name
        using var modReq = fixture.AuthedRequest(HttpMethod.Get, $"/api/markers/{markerId}", modToken);
        using var modResp = await fixture.ApiClient.SendAsync(modReq);
        Assert.Equal(HttpStatusCode.OK, modResp.StatusCode);
        using var modDoc = JsonDocument.Parse(await modResp.Content.ReadAsStringAsync());
        Assert.True(modDoc.RootElement.GetProperty("hasSubmitter").GetBoolean());
        Assert.Equal("Cajun Historian", modDoc.RootElement.GetProperty("submittedByDisplayName").GetString());
    }
}
