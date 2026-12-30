using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class RegisterPushTokenEndpoint : Endpoint<RegisterPushTokenRequest, PushTokenStatusResponse>
{
    private readonly PushTokenService pushTokenService;

    public RegisterPushTokenEndpoint(PushTokenService pushTokenService)
    {
        this.pushTokenService = pushTokenService;
    }

    public override void Configure()
    {
        Put("push-tokens", "moderation/push-tokens");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(RegisterPushTokenRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        if (!User.IsModeratorOrAdmin())
        {
            req.NotifyPendingMarkers = false;
            req.NotifyReports = false;
            req.NotifyFeedback = false;
        }

        try
        {
            var status = await pushTokenService.UpsertTokenAsync(userId, req, ct);
            await Send.OkAsync(status, ct);
        }
        catch (ArgumentException ex)
        {
            ThrowError(ex.Message, StatusCodes.Status400BadRequest);
        }
    }
}

public sealed class PushTokenQueryRequest
{
    [QueryParam]
    public string Token { get; set; } = string.Empty;
}

public sealed class GetPushTokenStatusEndpoint : Endpoint<PushTokenQueryRequest, PushTokenStatusResponse>
{
    private readonly PushTokenService pushTokenService;

    public GetPushTokenStatusEndpoint(PushTokenService pushTokenService)
    {
        this.pushTokenService = pushTokenService;
    }

    public override void Configure()
    {
        Get("push-tokens/status", "moderation/push-tokens/status");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(PushTokenQueryRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var status = await pushTokenService.GetTokenStatusAsync(userId, req.Token, ct);
        await Send.OkAsync(status, ct);
    }
}

public sealed class UnregisterPushTokenEndpoint : Endpoint<PushTokenQueryRequest, EmptyResponse>
{
    private readonly PushTokenService pushTokenService;

    public UnregisterPushTokenEndpoint(PushTokenService pushTokenService)
    {
        this.pushTokenService = pushTokenService;
    }

    public override void Configure()
    {
        Delete("push-tokens", "moderation/push-tokens");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(PushTokenQueryRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        await pushTokenService.DeleteTokenAsync(userId, req.Token, ct);
        await Send.NoContentAsync(ct);
    }
}
