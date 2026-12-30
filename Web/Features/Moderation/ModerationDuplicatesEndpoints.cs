using FastEndpoints;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class GetDuplicatesRequest
{
    [QueryParam]
    public bool IncludeDismissed { get; set; } = false;
}

public sealed class GetDuplicatesEndpoint : Endpoint<GetDuplicatesRequest, DuplicateAuditResponseDto>
{
    private readonly ModerationService moderationService;

    public GetDuplicatesEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Get("moderation/duplicates");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(GetDuplicatesRequest req, CancellationToken ct)
    {
        var result = await moderationService.GetDuplicatePairsAsync(req.IncludeDismissed, ct);
        await Send.OkAsync(result, ct);
    }
}

public sealed class CheckMarkerDuplicatesRequest
{
    public int Id { get; set; }
    public double Latitude { get; set; }
    public double Longitude { get; set; }
    public string Name { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public string? OcrText { get; set; }
}

public sealed class CheckMarkerDuplicatesEndpoint : Endpoint<CheckMarkerDuplicatesRequest, MarkerDuplicateCheckResponseDto>
{
    private readonly ModerationService moderationService;

    public CheckMarkerDuplicatesEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Post("moderation/markers/{id}/duplicates");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(CheckMarkerDuplicatesRequest req, CancellationToken ct)
    {
        var result = await moderationService.FindMarkerDuplicatesAsync(
            targetId: req.Id,
            latitude: req.Latitude,
            longitude: req.Longitude,
            name: req.Name,
            description: req.Description,
            ocrText: req.OcrText,
            cancellationToken: ct);

        await Send.OkAsync(result, ct);
    }
}

public sealed class DismissDuplicatesRequest
{
    public int? AnchorMarkerId { get; set; }
    public List<int>? MarkerIds { get; set; }
}

public sealed class DismissDuplicatesResponse
{
    public int DismissedPairsCount { get; set; }
}

public sealed class DismissDuplicatesEndpoint : Endpoint<DismissDuplicatesRequest, DismissDuplicatesResponse>
{
    private readonly ModerationService moderationService;

    public DismissDuplicatesEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Post("moderation/duplicates/dismissals");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(DismissDuplicatesRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var count = await moderationService.DismissDuplicatesAsync(req.MarkerIds, userId, req.AnchorMarkerId, ct);
        if (count < 0)
        {
            AddError("Provide between 2 and 25 distinct marker IDs.");
            await Send.ErrorsAsync(400, ct);
            return;
        }
        if (count == 0)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.OkAsync(new DismissDuplicatesResponse { DismissedPairsCount = count }, ct);
    }
}

public sealed class RestoreDismissedDuplicateRequest
{
    [QueryParam]
    public int MarkerIdA { get; set; }

    [QueryParam]
    public int MarkerIdB { get; set; }
}

public sealed class RestoreDismissedDuplicateEndpoint : Endpoint<RestoreDismissedDuplicateRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;

    public RestoreDismissedDuplicateEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Delete("moderation/duplicates/dismissals");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(RestoreDismissedDuplicateRequest req, CancellationToken ct)
    {
        var deleted = await moderationService.RestoreDismissedDuplicateAsync(req.MarkerIdA, req.MarkerIdB, ct);
        if (!deleted)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.NoContentAsync(ct);
    }
}

public sealed class MergeMarkersEndpointRequest
{
    public int TargetId { get; set; }
    public int SourceMarkerId { get; set; }
    public string? Name { get; set; }
    public string? Description { get; set; }
    public decimal Latitude { get; set; }
    public decimal Longitude { get; set; }
    public MarkerType Type { get; set; } = MarkerType.Official;
    public bool IsApproved { get; set; } = true;
    public List<string>? KeepPhotoGuids { get; set; }
    public string? PrimaryPhotoGuid { get; set; }
}

public sealed class MergeMarkersEndpoint : Endpoint<MergeMarkersEndpointRequest, MarkerDto>
{
    private readonly ModerationService moderationService;
    private readonly ImageStorageService imageStorageService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public MergeMarkersEndpoint(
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
        Post("moderation/markers/{targetId}/merge");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(MergeMarkersEndpointRequest req, CancellationToken ct)
    {
        Guid? actorUserId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;
        var result = await moderationService.MergeMarkersAsync(
            new MergeMarkersCommand
            {
                TargetMarkerId = req.TargetId,
                SourceMarkerId = req.SourceMarkerId,
                Name = req.Name ?? string.Empty,
                Description = req.Description ?? string.Empty,
                Latitude = req.Latitude,
                Longitude = req.Longitude,
                Type = req.Type,
                IsApproved = req.IsApproved,
                KeepPhotoGuids = req.KeepPhotoGuids ?? new List<string>(),
                PrimaryPhotoGuid = req.PrimaryPhotoGuid,
            },
            imageStorageService,
            ct,
            actorUserId);

        switch (result.Status)
        {
            case MergeMarkersStatus.InvalidRequest:
                AddError(result.ErrorMessage ?? "Invalid merge request.");
                await Send.ErrorsAsync(400, ct);
                return;
            case MergeMarkersStatus.NotFound:
                await Send.NotFoundAsync(ct);
                return;
            case MergeMarkersStatus.Success:
                foreach (var notification in result.Notifications)
                {
                    await submissionOutcomeService.EnqueueSubmissionUpdateBestEffortAsync(notification);
                }
                await Send.OkAsync(result.MergedMarker!, ct);
                return;
        }
    }
}
