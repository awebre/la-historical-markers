using LaHistoricalMarkers.Core.Features.HostedServices;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.QueueWorkers.Workers;

public class UserReportQueueWorker : QueueProcessingBackgroundService<UserReportDto>
{
    private readonly ModerationService moderationService;
    private readonly ModeratorPushService moderatorPushService;

    public UserReportQueueWorker(
        ModerationService moderationService,
        ModeratorPushService moderatorPushService,
        QueueService queueService,
        QueueSettings queueSettings,
        ILogger<QueueProcessingBackgroundService<UserReportDto>> logger) : base(queueService, logger)
    {
        this.moderationService = moderationService;
        this.moderatorPushService = moderatorPushService;
        QueueName = queueSettings.UserReportEmailQueue;
    }

    protected override string WorkerName => "User Report Email Worker";

    protected override async Task<bool> ProcessQueueData(UserReportDto messageData)
    {
        var sent = await moderationService.SendUserReportEmail(messageData);
        if (sent)
        {
            await moderatorPushService.NotifyUserReportAsync(messageData);
        }

        return sent;
    }
}