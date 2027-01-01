using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.HostedServices;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.QueueWorkers.Workers;

public class SecurityAlertQueueWorker : QueueProcessingBackgroundService<SecurityAlertQueueMessage>
{
    private readonly ILogger<QueueProcessingBackgroundService<SecurityAlertQueueMessage>> logger;
    private readonly ModeratorPushService pushService;
    private readonly IEmailService emailService;
    private readonly string[] recipients;
    private readonly bool isLocal;

    public SecurityAlertQueueWorker(
        ILogger<QueueProcessingBackgroundService<SecurityAlertQueueMessage>> logger,
        QueueSettings queueSettings,
        QueueService queueService,
        NotificationSettings notificationSettings,
        ModeratorPushService pushService,
        IEmailService emailService,
        IHostEnvironment hostEnvironment) : base(queueService, logger)
    {
        this.logger = logger;
        this.pushService = pushService;
        this.emailService = emailService;
        QueueName = queueSettings.SecurityAlertQueue;
        recipients = notificationSettings.ResolveSecurityAlertEmails();
        isLocal = hostEnvironment.IsEnvironment("local") ||
            string.Equals(Environment.GetEnvironmentVariable("ASPNETCORE_ENVIRONMENT"), "local", StringComparison.OrdinalIgnoreCase);

        if (!isLocal && recipients.Length == 0)
        {
            throw new InvalidOperationException(
                "NotificationSettings:SecurityAlertEmails or ToEmails must be configured in non-local environments.");
        }
    }

    protected override string WorkerName => "Security Alert Worker";

    protected override async Task<bool> ProcessQueueData(SecurityAlertQueueMessage messageData)
    {
        if (messageData.Channel == SecurityAlertChannel.Push)
        {
            await pushService.NotifySecurityAlertAsync(messageData);
            return true;
        }

        var (text, html) = EmailTemplates.BuildSecurityAlertEmail(messageData);
        if (isLocal)
        {
            logger.LogInformation("[LOCAL SECURITY ALERT EMAIL] {Body}", text);
            return true;
        }

        return await emailService.SendEmailAsync(recipients, $"Security alert: {messageData.Action}", text, html);
    }
}
