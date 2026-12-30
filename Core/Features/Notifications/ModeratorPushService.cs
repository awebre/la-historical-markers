using System;
using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using LaHistoricalMarkers.Core.Features.Feedback;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Notifications;

public sealed class ModeratorPushService
{
    private readonly PushTokenService pushTokenService;
    private readonly FcmPushService fcmPushService;
    private readonly ILogger<ModeratorPushService> logger;

    public ModeratorPushService(
        PushTokenService pushTokenService,
        FcmPushService fcmPushService,
        ILogger<ModeratorPushService> logger)
    {
        this.pushTokenService = pushTokenService;
        this.fcmPushService = fcmPushService;
        this.logger = logger;
    }

    public Task NotifyNewPendingMarkerAsync(PendingSubmissionDto pending, CancellationToken cancellationToken = default)
    {
        var name = string.IsNullOrWhiteSpace(pending.Name) ? $"Marker #{pending.Id}" : pending.Name.Trim();
        var body = string.IsNullOrWhiteSpace(pending.Description)
            ? $"{name} is waiting for moderation."
            : $"{name} — {Truncate(pending.Description, 110)}";

        var message = new PushNotificationMessage
        {
            Title = "New Marker Submitted",
            Body = body,
            Data = new Dictionary<string, string>(StringComparer.Ordinal)
            {
                ["type"] = "pending_marker",
                ["markerId"] = pending.Id.ToString(),
                ["tab"] = "pending"
            }
        };

        return DispatchBestEffortAsync(ModeratorNotificationKind.PendingMarker, message, cancellationToken);
    }

    public Task NotifyUserReportAsync(UserReportDto report, CancellationToken cancellationToken = default)
    {
        var body = string.IsNullOrWhiteSpace(report.Report)
            ? $"A user reported Marker #{report.MarkerId}."
            : Truncate(report.Report, 140);

        var message = new PushNotificationMessage
        {
            Title = $"Marker Reported (#{report.MarkerId})",
            Body = body,
            Data = new Dictionary<string, string>(StringComparer.Ordinal)
            {
                ["type"] = "user_report",
                ["markerId"] = report.MarkerId.ToString(),
                ["tab"] = "reports"
            }
        };

        return DispatchBestEffortAsync(ModeratorNotificationKind.UserReport, message, cancellationToken);
    }

    public Task NotifyUserFeedbackAsync(UserFeedbackDto feedback, CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(feedback.Feedback))
        {
            return Task.CompletedTask;
        }

        var message = new PushNotificationMessage
        {
            Title = "New User Feedback",
            Body = Truncate(feedback.Feedback, 140),
            Data = new Dictionary<string, string>(StringComparer.Ordinal)
            {
                ["type"] = "user_feedback",
                ["tab"] = "feedback"
            }
        };

        return DispatchBestEffortAsync(ModeratorNotificationKind.UserFeedback, message, cancellationToken);
    }

    private async Task DispatchBestEffortAsync(
        ModeratorNotificationKind kind,
        PushNotificationMessage message,
        CancellationToken cancellationToken)
    {
        if (!fcmPushService.IsConfigured)
        {
            return;
        }

        try
        {
            var tokens = await pushTokenService.GetActiveModeratorTokensAsync(kind, cancellationToken);
            if (tokens.Count == 0)
            {
                return;
            }

            var sentCount = 0;
            var prunedCount = 0;

            foreach (var token in tokens)
            {
                try
                {
                    var status = await fcmPushService.SendToTokenAsync(token, message, cancellationToken);
                    if (status == FcmDeliveryStatus.Sent)
                    {
                        sentCount++;
                    }
                    else if (status == FcmDeliveryStatus.Unregistered)
                    {
                        await pushTokenService.DeleteTokenByValueAsync(token, cancellationToken);
                        prunedCount++;
                    }
                }
                catch (Exception ex) when (!cancellationToken.IsCancellationRequested)
                {
                    logger.LogWarning(ex, "Failed to deliver {Kind} push notification to one moderator device.", kind);
                }
            }

            logger.LogInformation(
                "Dispatched {Kind} push notification to {Sent}/{Total} moderator devices (pruned {Pruned}).",
                kind,
                sentCount,
                tokens.Count,
                prunedCount);
        }
        catch (Exception ex) when (!cancellationToken.IsCancellationRequested)
        {
            logger.LogError(ex, "Best-effort moderator push dispatch failed for {Kind}.", kind);
        }
    }

    private static string Truncate(string input, int maxLength)
    {
        var singleLine = input.Replace('\r', ' ').Replace('\n', ' ').Trim();
        if (singleLine.Length <= maxLength)
        {
            return singleLine;
        }
        return $"{singleLine[..(maxLength - 1)].TrimEnd()}…";
    }
}
