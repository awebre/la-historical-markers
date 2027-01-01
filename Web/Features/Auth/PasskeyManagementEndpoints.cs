using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class ListMyPasskeysEndpoint : EndpointWithoutRequest<IReadOnlyList<PasskeySummaryDto>>
{
    private readonly DapperUserStore userStore;

    public ListMyPasskeysEndpoint(DapperUserStore userStore)
    {
        this.userStore = userStore;
    }

    public override void Configure()
    {
        Get("auth/passkeys");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var passkeys = await userStore.GetPasskeySummariesAsync(userId, ct);
        await Send.OkAsync(passkeys, ct);
    }
}

public sealed class DeleteMyPasskeyRequest
{
    public string CredentialIdBase64Url { get; set; } = string.Empty;
}

public sealed class DeleteMyPasskeyEndpoint : Endpoint<DeleteMyPasskeyRequest, EmptyResponse>
{
    private readonly DapperUserStore userStore;
    private readonly AdminSecurityAlerts alerts;

    public DeleteMyPasskeyEndpoint(DapperUserStore userStore, AdminSecurityAlerts alerts)
    {
        this.userStore = userStore;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Delete("auth/passkeys/{credentialIdBase64Url}");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(DeleteMyPasskeyRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        if (!User.HasRecentPasskeyAuth())
        {
            await HttpContext.Response.WriteReauthRequiredAsync(ct);
            return;
        }

        var currentUser = await userStore.FindByGuidAsync(userId, ct);
        if (currentUser is null || !currentUser.IsActive)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        byte[] credentialId;
        try
        {
            credentialId = PasskeyOriginValidator.Base64UrlDecode(req.CredentialIdBase64Url);
        }
        catch
        {
            AddError("Invalid credential ID.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var roles = await userStore.GetRolesAsync(userId, ct);
        var outcome = await userStore.DeletePasskeyIfNotLastAsync(userId, credentialId, ct);
        if (outcome == DeletePasskeyOutcome.LastPasskey)
        {
            AddError("Cannot delete your last remaining passkey.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        if (outcome == DeletePasskeyOutcome.NotFound)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await alerts.PasskeyRemovedAsync(currentUser, roles);
        // Sessions and open device-link codes were atomically revoked inside DeletePasskeyIfNotLastAsync.
        await Send.NoContentAsync(ct);
    }
}

public sealed class CreateDeviceLinkCodeEndpoint : EndpointWithoutRequest<DeviceLinkCodeResult>
{
    private readonly DapperUserStore userStore;
    private readonly InviteService inviteService;
    private readonly AdminSecurityAlerts alerts;

    public CreateDeviceLinkCodeEndpoint(DapperUserStore userStore, InviteService inviteService, AdminSecurityAlerts alerts)
    {
        this.userStore = userStore;
        this.inviteService = inviteService;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Post("auth/passkeys/device-link-code");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        if (!User.HasRecentPasskeyAuth())
        {
            await HttpContext.Response.WriteReauthRequiredAsync(ct);
            return;
        }

        var user = await userStore.FindByGuidAsync(userId, ct);
        if (user is null || !user.IsActive)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var roles = await userStore.GetRolesAsync(user.Id, ct);
        var result = await inviteService.CreateDeviceLinkCodeAsync(user, roles, ct);
        await alerts.DeviceLinkCodeCreatedAsync(user, roles);
        await Send.OkAsync(result, ct);
    }
}
