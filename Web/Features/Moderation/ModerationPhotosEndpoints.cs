using FastEndpoints;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class GetPendingPhotosRequest
{
    [QueryParam]
    public int? MarkerId { get; set; }
}

public sealed class GetPendingPhotosEndpoint : Endpoint<GetPendingPhotosRequest, List<PendingPhotoDto>>
{
    private readonly ModerationService moderationService;

    public GetPendingPhotosEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Get("moderation/photos/pending");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(GetPendingPhotosRequest req, CancellationToken ct)
    {
        var pending = await moderationService.GetPendingPhotosAsync(req.MarkerId, ct);
        await Send.OkAsync(pending, ct);
    }
}

public sealed class ApprovePendingPhotoRequest
{
    public int PhotoId { get; set; }
}

public sealed class ApprovePendingPhotoEndpoint : Endpoint<ApprovePendingPhotoRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public ApprovePendingPhotoEndpoint(
        ModerationService moderationService,
        SubmissionOutcomeService submissionOutcomeService)
    {
        this.moderationService = moderationService;
        this.submissionOutcomeService = submissionOutcomeService;
    }

    public override void Configure()
    {
        Post("moderation/photos/{photoId}/approve");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(ApprovePendingPhotoRequest req, CancellationToken ct)
    {
        Guid? actorUserId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;
        var result = await moderationService.ApprovePendingPhotoAsync(req.PhotoId, actorUserId, ct);
        if (!result.Found)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        if (!string.IsNullOrEmpty(result.ValidationError))
        {
            AddError(result.ValidationError);
            await Send.ErrorsAsync(400, ct);
            return;
        }

        if (result.Notification is not null)
        {
            await submissionOutcomeService.EnqueueSubmissionUpdateBestEffortAsync(result.Notification);
        }

        await Send.NoContentAsync(ct);
    }
}

public sealed class RejectPendingPhotoRequest
{
    public int PhotoId { get; set; }

    [QueryParam]
    public string? Reason { get; set; }
}

public sealed class RejectPendingPhotoEndpoint : Endpoint<RejectPendingPhotoRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;
    private readonly ImageStorageService imageStorageService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public RejectPendingPhotoEndpoint(
        ModerationService moderationService,
        ImageStorageService imageStorageService,
        SubmissionOutcomeService submissionOutcomeService)
    {
        this.moderationService = moderationService;
        this.imageStorageService = imageStorageService;
        this.submissionOutcomeService = submissionOutcomeService;
    }

    public override void Configure()
    {
        Delete("moderation/photos/{photoId}");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(RejectPendingPhotoRequest req, CancellationToken ct)
    {
        Guid? actorUserId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;
        var result = await moderationService.RejectPendingPhotoAsync(
            req.PhotoId,
            imageStorageService,
            moderatorNote: req.Reason,
            actorUserId: actorUserId,
            cancellationToken: ct);

        if (!result.Found)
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
