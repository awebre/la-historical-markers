using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.Web.Endpoints.Configuration;

namespace LAHistoricalMarkers.Web.Endpoints;

public class ReportMarker : PublicApiEndpoint<UserReportDto, EmptyResponse>
{
    private readonly QueueService queueService;
    private readonly QueueSettings queueSettings;
    private readonly ModerationService moderationService;

    public ReportMarker(
        QueueService queueService,
        QueueSettings queueSettings,
        ModerationService moderationService)
    {
        this.queueService = queueService;
        this.queueSettings = queueSettings;
        this.moderationService = moderationService;
    }
    public override void Configure()
    {
        Post("markers/report");
        base.Configure();
    }

    private const int MaxReportLength = 2000;

    public override async Task HandleAsync(UserReportDto req, CancellationToken ct)
    {
        var report = req.Report?.Trim() ?? string.Empty;
        if (string.IsNullOrWhiteSpace(report))
        {
            AddError(r => r.Report, "Report text is required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        if (report.Length > MaxReportLength)
        {
            AddError(r => r.Report, $"Report text must be {MaxReportLength} characters or fewer.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        req.Report = report;
        await moderationService.RecordMarkerReportAsync(req.MarkerId, report, ct);
        await queueService.SendMessage(req, queueSettings.UserReportEmailQueue);
        await Send.OkAsync(ct);
    }
}