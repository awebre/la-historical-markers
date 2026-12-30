using LaHistoricalMarkers.Core.Features.Feedback;
using LaHistoricalMarkers.Core.Features.HostedServices;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.QueueWorkers.Workers;

public class UserFeedbackQueueWorker : QueueProcessingBackgroundService<UserFeedbackDto>
{
    private readonly UserFeedbackService feedbackService;
    private readonly ModeratorPushService moderatorPushService;

    public UserFeedbackQueueWorker(
        UserFeedbackService feedbackService,
        ModeratorPushService moderatorPushService,
        QueueService queueService,
        QueueSettings queueSettings,
        ILogger<QueueProcessingBackgroundService<UserFeedbackDto>> logger) : base(queueService, logger)
    {
        this.feedbackService = feedbackService;
        this.moderatorPushService = moderatorPushService;
        QueueName = queueSettings.UserFeedbackEmailQueue;
    }

    protected override string WorkerName => "User Feedback Email Worker";

    protected override async Task<bool> ProcessQueueData(UserFeedbackDto messageData)
    {
        var sent = await feedbackService.SendFeedbackEmail(messageData);
        if (sent)
        {
            await moderatorPushService.NotifyUserFeedbackAsync(messageData);
        }

        return sent;
    }
}