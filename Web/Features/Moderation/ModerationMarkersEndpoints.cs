using FastEndpoints;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;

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
        Get("moderation/markers/pending");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        var pending = await moderationService.GetPendingMarkersAsync(ct);
        await Send.OkAsync(pending, ct);
    }
}

public sealed class DeleteMarkerRequest
{
    public int Id { get; set; }
}

public sealed class DeleteMarkerEndpoint : Endpoint<DeleteMarkerRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;
    private readonly ImageStorageService imageStorageService;

    public DeleteMarkerEndpoint(
        ModerationService moderationService,
        ImageStorageService imageStorageService)
    {
        this.moderationService = moderationService;
        this.imageStorageService = imageStorageService;
    }

    public override void Configure()
    {
        Delete("moderation/markers/{id}");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(DeleteMarkerRequest req, CancellationToken ct)
    {
        var deleted = await moderationService.DeleteMarkerAsync(req.Id, imageStorageService, ct);
        if (!deleted)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.NoContentAsync(ct);
    }
}
