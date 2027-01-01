using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class RefreshSessionRequest
{
    public string RefreshToken { get; set; } = string.Empty;
}

public sealed class RefreshSessionEndpoint : Endpoint<RefreshSessionRequest, AuthTokenResponse>
{
    private readonly SessionService sessionService;

    public RefreshSessionEndpoint(SessionService sessionService)
    {
        this.sessionService = sessionService;
    }

    public override void Configure()
    {
        Post("auth/sessions/refresh");
        AllowAnonymous();
    }

    public override async Task HandleAsync(RefreshSessionRequest req, CancellationToken ct)
    {
        var result = await sessionService.RotateRefreshTokenAsync(req.RefreshToken, ct);
        if (result is null)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        await Send.OkAsync(result, ct);
    }
}

public sealed class LogoutSessionRequest
{
    public string RefreshToken { get; set; } = string.Empty;
}

public sealed class LogoutSessionEndpoint : Endpoint<LogoutSessionRequest, EmptyResponse>
{
    private readonly SessionService sessionService;

    public LogoutSessionEndpoint(SessionService sessionService)
    {
        this.sessionService = sessionService;
    }

    public override void Configure()
    {
        Post("auth/sessions/logout");
        AllowAnonymous();
    }

    public override async Task HandleAsync(LogoutSessionRequest req, CancellationToken ct)
    {
        await sessionService.RevokeRefreshTokenAsync(req.RefreshToken, ct);
        await Send.OkAsync(ct);
    }
}

public sealed class GetCurrentUserEndpoint : EndpointWithoutRequest<AuthUserDto>
{
    private readonly DapperUserStore userStore;

    public GetCurrentUserEndpoint(DapperUserStore userStore)
    {
        this.userStore = userStore;
    }

    public override void Configure()
    {
        Get("auth/me");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var user = await userStore.FindByGuidAsync(userId, ct);
        if (user is null || !user.IsActive)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var roles = await userStore.GetRolesAsync(user.Id, ct);
        await Send.OkAsync(new AuthUserDto(user.Id, user.UserName, user.DisplayName, roles), ct);
    }
}

public sealed class UpdateCurrentUserRequest
{
    public string? DisplayName { get; set; }
}

public sealed class UpdateCurrentUserEndpoint : Endpoint<UpdateCurrentUserRequest, AuthUserDto>
{
    private readonly DapperUserStore userStore;

    public UpdateCurrentUserEndpoint(DapperUserStore userStore)
    {
        this.userStore = userStore;
    }

    public override void Configure()
    {
        Patch("auth/me");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(UpdateCurrentUserRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var trimmed = req.DisplayName?.Trim() ?? string.Empty;
        if (trimmed.Length > 128)
        {
            AddError(r => r.DisplayName, "Display name must be 128 characters or fewer.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var updated = await userStore.UpdateDisplayNameAsync(userId, trimmed, ct);
        if (updated is null)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var roles = await userStore.GetRolesAsync(updated.Id, ct);
        await Send.OkAsync(new AuthUserDto(updated.Id, updated.UserName, updated.DisplayName ?? string.Empty, roles), ct);
    }
}

public sealed class ListMySessionsEndpoint : EndpointWithoutRequest<IReadOnlyList<SessionSummaryDto>>
{
    private readonly SessionService sessionService;

    public ListMySessionsEndpoint(SessionService sessionService)
    {
        this.sessionService = sessionService;
    }

    public override void Configure()
    {
        Get("auth/sessions");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var sessions = await sessionService.ListActiveSessionsForUserAsync(userId, ct);
        await Send.OkAsync(sessions, ct);
    }
}

public sealed class RevokeAllSessionsEndpoint : EndpointWithoutRequest<EmptyResponse>
{
    private readonly SessionService sessionService;

    public RevokeAllSessionsEndpoint(SessionService sessionService)
    {
        this.sessionService = sessionService;
    }

    public override void Configure()
    {
        Post("auth/sessions/revoke-all");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        await sessionService.RevokeAllSessionsForUserAsync(userId, ct);
        await Send.NoContentAsync(ct);
    }
}

public sealed class DeactivateUserRequest
{
    public Guid UserId { get; set; }
}

public sealed class DeactivateUserEndpoint : Endpoint<DeactivateUserRequest, EmptyResponse>
{
    private readonly DapperUserStore userStore;
    private readonly AdminSecurityAlerts alerts;

    public DeactivateUserEndpoint(DapperUserStore userStore, AdminSecurityAlerts alerts)
    {
        this.userStore = userStore;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Post("auth/users/{userId}/deactivate");
        Policies(AuthPolicies.ManageUsers);
    }

    public override async Task HandleAsync(DeactivateUserRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var actorUserId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        if (!User.HasRecentPasskeyAuth())
        {
            await HttpContext.Response.WriteReauthRequiredAsync(ct);
            return;
        }

        var actor = await userStore.FindByGuidAsync(actorUserId, ct);
        if (actor is null || !actor.IsActive)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var actorRoles = await userStore.GetRolesAsync(actorUserId, ct);
        if (!actorRoles.Contains(AuthRoles.Admin, StringComparer.OrdinalIgnoreCase))
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        if (req.UserId == Guid.Empty)
        {
            AddError("UserId is required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        if (req.UserId == actorUserId)
        {
            AddError("You cannot deactivate your own account.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var target = await userStore.FindByGuidAsync(req.UserId, ct);
        var targetRoles = await userStore.GetRolesAsync(req.UserId, ct);
        var deactivated = await userStore.DeactivateUserAsync(req.UserId, ct);
        if (!deactivated)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await alerts.UserDeactivatedAsync(actorUserId, target, req.UserId, targetRoles);

        await Send.NoContentAsync(ct);
    }
}
