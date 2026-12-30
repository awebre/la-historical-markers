using LaHistoricalMarkers.Core.Features.HostedServices;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.QueueWorkers.Workers;

public class ApprovalQueueWorker : QueueProcessingBackgroundService<PendingSubmissionDto>
{
    private readonly ILogger<QueueProcessingBackgroundService<PendingSubmissionDto>> logger;
    private readonly ModerationService moderationService;
    private readonly ModeratorPushService moderatorPushService;

    public ApprovalQueueWorker(
        ILogger<QueueProcessingBackgroundService<PendingSubmissionDto>> logger,
        QueueSettings queueSettings,
        QueueService queueService,
        ModerationService moderationService,
        ModeratorPushService moderatorPushService) : base(queueService, logger)
    {
        this.logger = logger;
        this.moderationService = moderationService;
        this.moderatorPushService = moderatorPushService;
        QueueName = queueSettings.ApprovalEmailQueue;
    }

    protected override string WorkerName => "Approval Email Worker";
    protected override async Task<bool> ProcessQueueData(PendingSubmissionDto messageData)
    {
        logger.LogInformation("{name}: sending approval email...", WorkerName);
        var result = await moderationService.SendApprovalEmail(messageData);
        if (result == ApprovalEmailResult.NoLongerPending) return true;
        if (result == ApprovalEmailResult.Sent)
        {
            logger.LogInformation("{name}: approval email sent at {time}", WorkerName, DateTimeOffset.UtcNow);
            await moderatorPushService.NotifyNewPendingMarkerAsync(messageData);
        }
        else
        {
            logger.LogError("{name}: failed to send approval email", WorkerName);
        }

        return result == ApprovalEmailResult.Sent;
    }
}