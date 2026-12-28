using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Moderation;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class GetMarkerReportsRequest
{
    [QueryParam]
    public bool IncludeResolved { get; set; } = false;
}

public sealed class GetMarkerReportsEndpoint : Endpoint<GetMarkerReportsRequest, List<MarkerReportDto>>
{
    private readonly ModerationService moderationService;

    public GetMarkerReportsEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Get("moderation/reports");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(GetMarkerReportsRequest req, CancellationToken ct)
    {
        var reports = await moderationService.GetMarkerReportsAsync(req.IncludeResolved, ct);
        await Send.OkAsync(reports, ct);
    }
}

public sealed class ResolveMarkerReportRequest
{
    public int Id { get; set; }
}

public sealed class ResolveMarkerReportEndpoint : Endpoint<ResolveMarkerReportRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;

    public ResolveMarkerReportEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Post("moderation/reports/{id}/resolve");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(ResolveMarkerReportRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var resolved = await moderationService.ResolveMarkerReportAsync(req.Id, userId, ct);
        if (!resolved)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.OkAsync(ct);
    }
}
