using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.FileStorage;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed record AccountDeletionSummaryDto(string DisplayName, int PendingMarkersCount, int PendingPhotosCount,
    int ApprovedMarkersCount, int ApprovedPhotosCount, bool IsSoleActiveAdmin);

public sealed record AccountDeletionResponseDto(int DeletedPendingMarkersCount, int DeletedPendingPhotosCount,
    int AnonymizedApprovedMarkersCount, int AnonymizedApprovedPhotosCount);

internal sealed record AccountDeletionConflict(string Message);

public sealed class AccountDeletionSummaryEndpoint(AccountDeletionService service)
    : EndpointWithoutRequest<AccountDeletionSummaryDto>
{
    public override void Configure()
    {
        Get("auth/me/deletion-summary");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        HttpContext.Response.Headers.CacheControl = "no-store";
        if (!User.TryGetUserId(out var id) || await service.GetDeletionSummaryAsync(id, ct) is not { } summary)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        await Send.OkAsync(new AccountDeletionSummaryDto(summary.DisplayName, summary.PendingMarkersCount,
            summary.PendingPhotosCount, summary.ApprovedMarkersCount, summary.ApprovedPhotosCount,
            summary.IsSoleActiveAdmin), ct);
    }
}

public sealed class DeleteAccountRequest
{
    [QueryParam]
    public bool DeletePendingSubmissions { get; set; } = false;
}

public sealed class DeleteAccountEndpoint(
    AccountDeletionService service,
    ImageStorageService storage,
    DapperUserStore userStore,
    AdminSecurityAlerts alerts)
    : Endpoint<DeleteAccountRequest, AccountDeletionResponseDto>
{
    public override void Configure()
    {
        Delete("auth/me");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(DeleteAccountRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var id))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var user = await userStore.FindByGuidAsync(id, ct);
        var roles = await userStore.GetRolesAsync(id, ct);
        var result = await service.DeleteAccountAsync(id, req.DeletePendingSubmissions, storage, ct);
        switch (result.Status)
        {
            case AccountDeletionStatus.NotFoundOrInactive:
                await Send.UnauthorizedAsync(ct);
                return;
            case AccountDeletionStatus.SoleActiveAdminBlocked:
                HttpContext.Response.StatusCode = StatusCodes.Status409Conflict;
                await HttpContext.Response.WriteAsJsonAsync(new AccountDeletionConflict(
                    "You are the only active administrator. Promote another admin before deleting your account."),
                    WebJsonContext.Default.AccountDeletionConflict, cancellationToken: ct);
                return;
            default:
                if (user is not null)
                {
                    await alerts.AccountDeletedAsync(user, roles);
                }

                await Send.OkAsync(new AccountDeletionResponseDto(result.DeletedPendingMarkersCount,
                    result.DeletedPendingPhotosCount, result.AnonymizedApprovedMarkersCount,
                    result.AnonymizedApprovedPhotosCount), ct);
                return;
        }
    }
}
