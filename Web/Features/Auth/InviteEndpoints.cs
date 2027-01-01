using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class ListInvitesEndpoint : EndpointWithoutRequest<IReadOnlyList<InviteSummaryDto>>
{
    private readonly InviteService inviteService;

    public ListInvitesEndpoint(InviteService inviteService)
    {
        this.inviteService = inviteService;
    }

    public override void Configure()
    {
        Get("auth/invites");
        Policies(AuthPolicies.ManageUsers);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        var invites = await inviteService.ListInvitesAsync(ct);
        await Send.OkAsync(invites, ct);
    }
}

public sealed class CreateInviteRequest
{
    public string Email { get; set; } = string.Empty;
    public string Role { get; set; } = AuthRoles.Moderator;
}

public sealed class CreateInviteEndpoint : Endpoint<CreateInviteRequest, InviteSummaryDto>
{
    private readonly InviteService inviteService;
    private readonly AdminSecurityAlerts alerts;

    public CreateInviteEndpoint(InviteService inviteService, AdminSecurityAlerts alerts)
    {
        this.inviteService = inviteService;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Post("auth/invites");
        Policies(AuthPolicies.ManageUsers);
    }

    public override async Task HandleAsync(CreateInviteRequest req, CancellationToken ct)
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

        if (string.IsNullOrWhiteSpace(req.Email) || !req.Email.Contains('@'))
        {
            AddError("A valid email address is required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var role = string.IsNullOrWhiteSpace(req.Role) ? AuthRoles.Moderator : req.Role.Trim();
        if (!AuthRoles.IsValid(role))
        {
            AddError($"Role must be '{AuthRoles.Admin}' or '{AuthRoles.Moderator}'.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var created = await inviteService.CreateInviteAsync(req.Email, role, userId, ct);
        await alerts.InviteCreatedAsync(userId, created);
        await Send.OkAsync(created, ct);
    }
}

public sealed class InviteIdRequest
{
    public Guid Id { get; set; }
}

public sealed class ResendInviteEndpoint : Endpoint<InviteIdRequest, InviteSummaryDto>
{
    private readonly InviteService inviteService;
    private readonly AdminSecurityAlerts alerts;

    public ResendInviteEndpoint(InviteService inviteService, AdminSecurityAlerts alerts)
    {
        this.inviteService = inviteService;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Post("auth/invites/{id}/resend");
        Policies(AuthPolicies.ManageUsers);
    }

    public override async Task HandleAsync(InviteIdRequest req, CancellationToken ct)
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

        var (outcome, invite, error) = await inviteService.ResendInviteAsync(req.Id, ct);
        switch (outcome)
        {
            case ResendInviteOutcome.Queued when invite is not null:
                await alerts.InviteResentAsync(userId, invite);
                await Send.OkAsync(invite, ct);
                return;
            case ResendInviteOutcome.NotFound:
                await Send.NotFoundAsync(ct);
                return;
            case ResendInviteOutcome.TooManyRequests:
                AddError(error ?? "Too many resend attempts.");
                await Send.ErrorsAsync(429, ct);
                return;
            default:
                AddError(error ?? "Unable to resend invite.");
                await Send.ErrorsAsync(409, ct);
                return;
        }
    }
}

public sealed class RevokeInviteEndpoint : Endpoint<InviteIdRequest, EmptyResponse>
{
    private readonly InviteService inviteService;
    private readonly AdminSecurityAlerts alerts;

    public RevokeInviteEndpoint(InviteService inviteService, AdminSecurityAlerts alerts)
    {
        this.inviteService = inviteService;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Delete("auth/invites/{id}");
        Policies(AuthPolicies.ManageUsers);
    }

    public override async Task HandleAsync(InviteIdRequest req, CancellationToken ct)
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

        var revoked = await inviteService.RevokeInviteAsync(req.Id, ct);
        if (revoked is null)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await alerts.InviteRevokedAsync(userId, revoked);
        await Send.NoContentAsync(ct);
    }
}
