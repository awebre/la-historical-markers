using LaHistoricalMarkers.Core.Features.HostedServices;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.QueueWorkers.Workers;

public class SubmissionUpdateQueueWorker : QueueProcessingBackgroundService<SubmissionStatusUpdateQueueMessage>
{
    private readonly ILogger<QueueProcessingBackgroundService<SubmissionStatusUpdateQueueMessage>> logger;
    private readonly ModeratorPushService pushService;

    public SubmissionUpdateQueueWorker(
        ILogger<QueueProcessingBackgroundService<SubmissionStatusUpdateQueueMessage>> logger,
        QueueSettings queueSettings,
        QueueService queueService,
        ModeratorPushService pushService) : base(queueService, logger)
    {
        this.logger = logger;
        this.pushService = pushService;
        QueueName = string.IsNullOrWhiteSpace(queueSettings.SubmissionUpdateQueue)
            ? "la-hm-submission-updates"
            : queueSettings.SubmissionUpdateQueue;
    }

    protected override string WorkerName => "Submission Update Push Worker";

    protected override async Task<bool> ProcessQueueData(SubmissionStatusUpdateQueueMessage messageData)
    {
        if (string.Equals(messageData.Kind, SubmissionStatusUpdateQueueMessage.KindPendingPhotoModerator, StringComparison.Ordinal))
        {
            logger.LogInformation("{name}: dispatching pending_photo moderator push for marker #{markerId}...", WorkerName, messageData.MarkerId);
            await pushService.NotifyNewPendingPhotoAsync(messageData);
            return true;
        }

        logger.LogInformation("{name}: dispatching {kind} push for user {userId}...", WorkerName, messageData.Kind, messageData.RecipientUserId);
        await pushService.NotifySubmitterAsync(messageData);
        return true;
    }
}
