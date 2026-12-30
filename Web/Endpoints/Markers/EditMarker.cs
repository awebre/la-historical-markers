using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class EditMarker : OtpAuthenticedEndpoint<EditMarkerRequest, EmptyResponse>
{
    private readonly MarkersService markersService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public EditMarker(
        MarkersService markersService,
        SubmissionOutcomeService submissionOutcomeService)
    {
        this.markersService = markersService;
        this.submissionOutcomeService = submissionOutcomeService;
    }

    public override void Configure()
    {
        Put("markers/{markerId}");
        ConfigureMarkerAccess();
    }

    public override async Task HandleAsync(EditMarkerRequest req, CancellationToken ct)
    {
        var markerDto = new EditMarkerDto
        {
            Id = req.MarkerId,
            Name = req.Name,
            Description = req.Description,
            IsApproved = req.IsApproved,
            Latitude = req.Latitude,
            Longitude = req.Longitude,
            Type = req.Type,
            PhotoGuids = req.PhotoGuids,
            PrimaryPhotoGuid = req.PrimaryPhotoGuid,
        };

        SubmissionStatusUpdateQueueMessage? notification = null;
        if (User.IsModeratorOrAdmin())
        {
            Guid? actorUserId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;
            var (updated, validationError, pendingNotification) = await markersService.EditMarkerAsModeratorAsync(markerDto, actorUserId);
            if (!string.IsNullOrEmpty(validationError))
            {
                AddError(validationError);
                await Send.ErrorsAsync(400, ct);
                return;
            }
            if (!updated)
            {
                await Send.NotFoundAsync(ct);
                return;
            }
            notification = pendingNotification;
        }
        else
        {
            var (result, pendingNotification) = await markersService.EditMarkerWithTransitionAsync(markerDto, req.Otp ?? string.Empty);
            if (result == EditMarkerResult.Unauthenticated)
            {
                await Send.UnauthorizedAsync(ct);
                return;
            }
            notification = pendingNotification;
        }

        if (notification is not null)
        {
            await submissionOutcomeService.EnqueueSubmissionUpdateBestEffortAsync(notification);
        }

        await Send.OkAsync(ct);
    }
}

public class EditMarkerRequest : BaseOtpRequest
{
    public int MarkerId { get; set; }

    public string Name { get; set; } = string.Empty;

    public string Description { get; set; } = string.Empty;

    public decimal Latitude { get; set; }

    public decimal Longitude { get; set; }

    public bool IsApproved { get; set; }

    public MarkerType Type { get; set; }

    public List<string>? PhotoGuids { get; set; }

    public string? PrimaryPhotoGuid { get; set; }
}