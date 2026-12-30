using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public sealed class AddMarkerPhotosRequest
{
    public int MarkerId { get; set; }
    public List<string>? PhotoGuids { get; set; }
}

public sealed class AddMarkerPhotosResponse
{
    public bool ApprovedImmediately { get; set; }
    public int AddedCount { get; set; }
}

public sealed class AddMarkerPhotosEndpoint : PublicApiEndpoint<AddMarkerPhotosRequest, AddMarkerPhotosResponse>
{
    private readonly ModerationService moderationService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public AddMarkerPhotosEndpoint(
        ModerationService moderationService,
        SubmissionOutcomeService submissionOutcomeService)
    {
        this.moderationService = moderationService;
        this.submissionOutcomeService = submissionOutcomeService;
    }

    public override void Configure()
    {
        Post("markers/{markerId}/photos");
        base.Configure();
    }

    public override async Task HandleAsync(AddMarkerPhotosRequest req, CancellationToken ct)
    {
        var isModerator = User.IsModeratorOrAdmin();
        Guid? userId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;

        var result = await moderationService.AddMarkerPhotosAsync(
            markerId: req.MarkerId,
            rawPhotoGuids: req.PhotoGuids,
            submittedByUserId: userId,
            isModerator: isModerator,
            cancellationToken: ct);

        switch (result.Status)
        {
            case AddMarkerPhotosStatus.NotFound:
                await Send.NotFoundAsync(ct);
                return;
            case AddMarkerPhotosStatus.InvalidRequest:
                AddError(result.ErrorMessage ?? "Invalid photo upload request.");
                await Send.ErrorsAsync(400, ct);
                return;
            case AddMarkerPhotosStatus.Success:
                foreach (var notification in result.Notifications)
                {
                    await submissionOutcomeService.EnqueueSubmissionUpdateBestEffortAsync(notification);
                }
                await Send.OkAsync(
                    new AddMarkerPhotosResponse
                    {
                        ApprovedImmediately = result.ApprovedImmediately,
                        AddedCount = result.AddedCount,
                    },
                    ct);
                return;
        }
    }
}
