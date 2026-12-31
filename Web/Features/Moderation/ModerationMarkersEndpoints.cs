using FastEndpoints;
using Microsoft.AspNetCore.Authorization;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class GetPendingMarkersEndpoint : EndpointWithoutRequest<List<MarkerDto>>
{
    private readonly ModerationService moderationService;

    public GetPendingMarkersEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Get("moderation/markers/pending", "moderation/pending");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        var pending = await moderationService.GetPendingMarkersAsync(ct);
        await Send.OkAsync(pending, ct);
    }
}

internal sealed record DeleteMarkerError(string Message);

public sealed class DeleteMarkerRequest
{
    public int Id { get; set; }

    [QueryParam]
    public string? Reason { get; set; }
}

public sealed class DeleteMarkerEndpoint : Endpoint<DeleteMarkerRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;
    private readonly IAuthorizationService authorization;
    private readonly ImageStorageService imageStorageService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public DeleteMarkerEndpoint(
        ModerationService moderationService,
        IAuthorizationService authorization,
        ImageStorageService imageStorageService,
        SubmissionOutcomeService submissionOutcomeService)
    {
        this.moderationService = moderationService;
        this.authorization = authorization;
        this.imageStorageService = imageStorageService;
        this.submissionOutcomeService = submissionOutcomeService;
    }

    public override void Configure()
    {
        Delete("moderation/markers/{id}");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(DeleteMarkerRequest req, CancellationToken ct)
    {
        Guid? actorUserId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;
        var result = await moderationService.DeleteMarkerWithOutcomeAsync(
            req.Id,
            imageStorageService,
            moderatorNote: req.Reason,
            actorUserId: actorUserId,
            cancellationToken: ct,
            canDeleteApproved: (await authorization.AuthorizeAsync(User, AuthPolicies.ManageUsers)).Succeeded);
        if (result.Forbidden)
        {
            HttpContext.Response.StatusCode = StatusCodes.Status403Forbidden;
            await HttpContext.Response.WriteAsJsonAsync(
                new DeleteMarkerError("Only admins can delete approved markers."),
                WebJsonContext.Default.DeleteMarkerError, cancellationToken: ct);
            return;
        }
        if (!result.Deleted)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        if (result.Notification is not null)
        {
            await submissionOutcomeService.EnqueueSubmissionUpdateBestEffortAsync(result.Notification);
        }

        await Send.NoContentAsync(ct);
    }
}
