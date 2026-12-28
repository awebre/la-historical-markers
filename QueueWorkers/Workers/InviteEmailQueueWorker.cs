using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.HostedServices;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.QueueWorkers.Workers;

public class InviteEmailQueueWorker : QueueProcessingBackgroundService<InviteEmailQueueMessage>
{
    private readonly InviteService inviteService;
    private readonly bool isLocalOrDevEmailBypass;

    public InviteEmailQueueWorker(
        InviteService inviteService,
        QueueService queueService,
        QueueSettings queueSettings,
        IHostEnvironment hostEnvironment,
        IConfiguration configuration,
        ILogger<QueueProcessingBackgroundService<InviteEmailQueueMessage>> logger) : base(queueService, logger)
    {
        this.inviteService = inviteService;
        QueueName = string.IsNullOrWhiteSpace(queueSettings.InviteEmailQueue)
            ? Queues.InviteEmailQueue
            : queueSettings.InviteEmailQueue;

        var aspNetEnv = Environment.GetEnvironmentVariable("ASPNETCORE_ENVIRONMENT");
        var isLocal =
            hostEnvironment.IsEnvironment("local") ||
            string.Equals(aspNetEnv, "local", StringComparison.OrdinalIgnoreCase);

        if (!isLocal)
        {
            var resendApiKey = configuration.GetSection("Resend:ApiKey").Value;
            if (string.IsNullOrWhiteSpace(resendApiKey) ||
                string.Equals(resendApiKey, "local-dev-unused", StringComparison.OrdinalIgnoreCase))
            {
                throw new InvalidOperationException(
                    "Resend:ApiKey must be configured in non-local environments.");
            }
        }

        isLocalOrDevEmailBypass = isLocal;
    }

    protected override string WorkerName => "Invite Email Worker";

    protected override Task<bool> ProcessQueueData(InviteEmailQueueMessage messageData)
    {
        if (messageData is null || messageData.InviteId == Guid.Empty)
        {
            return Task.FromResult(true);
        }

        return inviteService.ProcessInviteEmailAsync(messageData.InviteId, isLocalOrDevEmailBypass);
    }
}
