using FastEndpoints;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;
using LAHistoricalMarkers.Web.Features.Moderation;
using Microsoft.AspNetCore.Authorization;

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
    private readonly ImageStorageService imageStorageService;
    private readonly IAuthorizationService authorizationService;

    public AddMarkerPhotosEndpoint(
        ModerationService moderationService,
        SubmissionOutcomeService submissionOutcomeService,
        ImageStorageService imageStorageService,
        IAuthorizationService authorizationService)
    {
        this.moderationService = moderationService;
        this.submissionOutcomeService = submissionOutcomeService;
        this.imageStorageService = imageStorageService;
        this.authorizationService = authorizationService;
    }

    public override void Configure()
    {
        Post("markers/{markerId}/photos");
        base.Configure();
    }

    public override async Task HandleAsync(AddMarkerPhotosRequest req, CancellationToken ct)
    {
        // Verify live DB role via ActiveRoleHandler (do not trust stale JWT claims for demoted moderators)
        var isModerator = User.Identity?.IsAuthenticated == true &&
            (await authorizationService.AuthorizeAsync(User, ModerationPolicies.ModerateMarkers)).Succeeded;
        Guid? userId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;

        var result = await moderationService.AddMarkerPhotosAsync(
            markerId: req.MarkerId,
            rawPhotoGuids: req.PhotoGuids,
            submittedByUserId: userId,
            isModerator: isModerator,
            imageStorageService: imageStorageService,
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
