using System.Net;
using System.Text.Json;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

[Collection(AspireIntegrationCollection.Name)]
public sealed class SecurityAlertTests(AspireTestFixture fixture)
{
    private static string Name(string prefix) => $"{prefix}-{Guid.NewGuid():N}"[..20];

    private async Task<string> RegisterDeviceWithAlertsOffAsync(string accessToken)
    {
        var device = $"mock-alert-{Guid.NewGuid():N}";
        using var request = fixture.AuthedRequest(HttpMethod.Put, "/api/push-tokens", accessToken, new
        {
            token = device,
            platform = "ios",
            notifyPendingMarkers = false,
            notifyReports = false,
            notifyFeedback = false,
            notifySubmissionUpdates = true,
        });
        using var response = await fixture.ApiClient.SendAsync(request);
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        return device;
    }

    private async Task<HttpResponseMessage> SendAsync(HttpMethod method, string path, string token, object? body = null)
    {
        using var request = fixture.AuthedRequest(method, path, token, body);
        return await fixture.ApiClient.SendAsync(request);
    }

    private async Task<CapturedFcmPush> WaitForAlertAsync(string device, string action, string detail)
    {
        for (var i = 0; i < 60; i++)
        {
            var push = fixture.MockFcm.CapturedPushes.FirstOrDefault(p =>
                p.DeviceToken == device && p.Title == $"Security alert: {action}" && p.Body.Contains(detail));
            if (push is not null) return push;
            await Task.Delay(250);
        }

        throw new Xunit.Sdk.XunitException($"No '{action}' alert reached {device}.");
    }

    [Fact]
    public async Task InviteChanges_AlertEveryAdminDespitePreferences_ButNotModerators()
    {
        var (_, actor, staleActor) = await fixture.CreateTestUserWithStaleTokenAsync(Name("actor"), "Alert Actor", "Admin");
        var (_, other) = await fixture.CreateTestUserAsync(Name("other"), "Other Admin", "Admin");
        var (_, moderator) = await fixture.CreateTestUserAsync(Name("mod"), "Alert Mod", "Moderator");
        var actorDevice = await RegisterDeviceWithAlertsOffAsync(actor);
        var otherDevice = await RegisterDeviceWithAlertsOffAsync(other);
        var moderatorDevice = await RegisterDeviceWithAlertsOffAsync(moderator);
        var email = $"{Guid.NewGuid():N}@example.com";

        using var created = await SendAsync(HttpMethod.Post, "/api/auth/invites", actor, new { email, role = "Admin" });
        Assert.Equal(HttpStatusCode.OK, created.StatusCode);
        using var json = JsonDocument.Parse(await created.Content.ReadAsStringAsync());
        var inviteId = json.RootElement.GetProperty("id").GetGuid();

        var alert = await WaitForAlertAsync(otherDevice, "Invite created", email);
        await WaitForAlertAsync(actorDevice, "Invite created", email);
        Assert.Contains("Admin", alert.Body);
        Assert.Contains("Alert Actor", alert.Body);
        Assert.Equal("security_alert", alert.Data["type"]);

        using var blocked = await SendAsync(HttpMethod.Delete, $"/api/auth/invites/{inviteId}", staleActor);
        Assert.Equal(HttpStatusCode.Forbidden, blocked.StatusCode);
        Assert.Contains("reauth_required", await blocked.Content.ReadAsStringAsync());

        using var revoked = await SendAsync(HttpMethod.Delete, $"/api/auth/invites/{inviteId}", actor);
        Assert.Equal(HttpStatusCode.NoContent, revoked.StatusCode);
        await WaitForAlertAsync(otherDevice, "Invite revoked", email);

        Assert.DoesNotContain(fixture.MockFcm.CapturedPushes, p => p.DeviceToken == moderatorDevice);
    }

    [Fact]
    public async Task AccountChanges_AlertForStaffAndDeactivations_ButNotExplorers()
    {
        var (_, admin) = await fixture.CreateTestUserAsync(Name("admin"), "Alert Admin", "Admin");
        var moderatorName = Name("target");
        var (moderatorId, moderator) = await fixture.CreateTestUserAsync(moderatorName, moderatorName, "Moderator");
        var explorerName = Name("explorer");
        var (_, explorer) = await fixture.CreateTestUserAsync(explorerName, explorerName);
        var device = await RegisterDeviceWithAlertsOffAsync(admin);

        using var explorerCode = await SendAsync(HttpMethod.Post, "/api/auth/passkeys/device-link-code", explorer);
        Assert.Equal(HttpStatusCode.OK, explorerCode.StatusCode);
        using var code = await SendAsync(HttpMethod.Post, "/api/auth/passkeys/device-link-code", moderator);
        Assert.Equal(HttpStatusCode.OK, code.StatusCode);
        await WaitForAlertAsync(device, "Device link code created", moderatorName);

        using var deactivated = await SendAsync(HttpMethod.Post, $"/api/auth/users/{moderatorId}/deactivate", admin);
        Assert.Equal(HttpStatusCode.NoContent, deactivated.StatusCode);
        var alert = await WaitForAlertAsync(device, "User deactivated", moderatorName);
        Assert.Contains("Moderator", alert.Body);
        Assert.Contains("Alert Admin", alert.Body);

        Assert.DoesNotContain(fixture.MockFcm.CapturedPushes, p => p.Body.Contains(explorerName));
    }
}
