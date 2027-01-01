using System;
using System.Threading.Tasks;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Notifications;

public enum SecurityAlertChannel
{
    Email,
    Push
}

public sealed class SecurityAlertQueueMessage
{
    public SecurityAlertChannel Channel { get; set; }
    public string Action { get; set; } = string.Empty;
    public string Actor { get; set; } = string.Empty;
    public string Details { get; set; } = string.Empty;
    public DateTimeOffset OccurredAt { get; set; }
}

public sealed class SecurityAlertPublisher(
    QueueService queueService,
    QueueSettings queueSettings,
    ILogger<SecurityAlertPublisher> logger)
{
    /// <summary>Call after the action commits. Never throws, so an alert failure cannot undo or hide the action.</summary>
    public async Task PublishAsync(string action, string actor, string details)
    {
        var occurredAt = DateTimeOffset.UtcNow;
        logger.LogWarning("Security alert: {Action} by {Actor}. {Details}", action, actor, details);

        // One message per channel, so a retry of one never repeats or blocks the other.
        foreach (var channel in new[] { SecurityAlertChannel.Push, SecurityAlertChannel.Email })
        {
            try
            {
                await queueService.SendMessage(
                    new SecurityAlertQueueMessage
                    {
                        Channel = channel,
                        Action = action,
                        Actor = actor,
                        Details = details,
                        OccurredAt = occurredAt
                    },
                    queueSettings.SecurityAlertQueue);
            }
            catch (Exception ex)
            {
                logger.LogError(ex, "Failed to queue the {Channel} security alert for {Action}.", channel, action);
            }
        }
    }
}
