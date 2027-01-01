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

    public Task NotifyNewPendingPhotoAsync(SubmissionStatusUpdateQueueMessage pendingPhoto, CancellationToken cancellationToken = default)
    {
        var name = string.IsNullOrWhiteSpace(pendingPhoto.MarkerName)
            ? (pendingPhoto.MarkerId.HasValue ? $"Marker #{pendingPhoto.MarkerId.Value}" : "a marker")
            : Truncate(pendingPhoto.MarkerName, 90);

        var data = new Dictionary<string, string>(StringComparer.Ordinal)
        {
            ["type"] = "pending_photo",
            ["tab"] = "pending"
        };
        if (pendingPhoto.MarkerId.HasValue)
        {
            data["markerId"] = pendingPhoto.MarkerId.Value.ToString();
        }

        var message = new PushNotificationMessage
        {
            Title = "New Photo Submitted",
            Body = $"A new photo for \"{name}\" is waiting for moderation.",
            Data = data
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

    public Task NotifySecurityAlertAsync(SecurityAlertQueueMessage alert, CancellationToken cancellationToken = default)
    {
        var message = new PushNotificationMessage
        {
            Title = $"Security alert: {alert.Action}",
            Body = Truncate($"{alert.Details} By {alert.Actor}.", 200),
            Data = new Dictionary<string, string>(StringComparer.Ordinal)
            {
                ["type"] = "security_alert",
                ["tab"] = "invites"
            }
        };

        return DispatchBestEffortAsync(ModeratorNotificationKind.SecurityAlert, message, cancellationToken);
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

    public async Task NotifySubmitterAsync(
        SubmissionStatusUpdateQueueMessage update,
        CancellationToken cancellationToken = default)
    {
        if (!fcmPushService.IsConfigured || update.RecipientUserId == Guid.Empty)
        {
            return;
        }

        var markerTitle = string.IsNullOrWhiteSpace(update.MarkerName)
            ? (update.MarkerId.HasValue ? $"Marker #{update.MarkerId.Value}" : "Your marker")
            : Truncate(update.MarkerName, 90);

        string title;
        string body;
        var data = new Dictionary<string, string>(StringComparer.Ordinal)
        {
            ["type"] = update.Kind,
            ["tab"] = "authored"
        };

        switch (update.Kind)
        {
            case SubmissionStatusUpdateQueueMessage.KindApproved:
                title = "Marker Approved";
                body = $"\"{markerTitle}\" is now live on the map!";
                if (update.MarkerId.HasValue)
                {
                    data["markerId"] = update.MarkerId.Value.ToString();
                }
                break;

            case SubmissionStatusUpdateQueueMessage.KindMerged:
                var targetTitle = string.IsNullOrWhiteSpace(update.TargetMarkerName)
                    ? "an existing marker"
                    : $"\"{Truncate(update.TargetMarkerName, 80)}\"";
                title = "Submission Merged";
                body = $"Your submission \"{markerTitle}\" was merged into {targetTitle}.";
                if (update.TargetMarkerId.HasValue)
                {
                    data["markerId"] = update.TargetMarkerId.Value.ToString();
                }
                break;

            case SubmissionStatusUpdateQueueMessage.KindRejected:
                title = "Submission needs changes";
                body = string.IsNullOrWhiteSpace(update.ModeratorNote)
                    ? $"Please review and resubmit {markerTitle}."
                    : $"{markerTitle} — {Truncate(update.ModeratorNote, 130)}";
                if (update.MarkerId.HasValue) data["markerId"] = update.MarkerId.Value.ToString();
                break;

            case SubmissionStatusUpdateQueueMessage.KindRemoved:
                title = "Submission Removed";
                body = string.IsNullOrWhiteSpace(update.ModeratorNote)
                    ? $"Your submission \"{markerTitle}\" was removed by a moderator."
                    : $"\"{markerTitle}\" was removed: {Truncate(update.ModeratorNote, 130)}";
                break;

            case SubmissionStatusUpdateQueueMessage.KindPhotoApproved:
                title = "Photo Approved";
                body = $"Your photo for \"{markerTitle}\" is now live!";
                if (update.MarkerId.HasValue)
                {
                    data["markerId"] = update.MarkerId.Value.ToString();
                }
                break;

            case SubmissionStatusUpdateQueueMessage.KindPhotoRejected:
                title = "Photo Not Added";
                body = string.IsNullOrWhiteSpace(update.ModeratorNote)
                    ? $"Your photo for \"{markerTitle}\" wasn't added."
                    : $"Your photo for \"{markerTitle}\" wasn't added: {Truncate(update.ModeratorNote, 130)}";
                if (update.MarkerId.HasValue)
                {
                    data["markerId"] = update.MarkerId.Value.ToString();
                }
                break;

            default:
                return;
        }

        var message = new PushNotificationMessage
        {
            Title = title,
            Body = body,
            Data = data
        };

        try
        {
            var tokens = await pushTokenService.GetActiveUserSubmissionTokensAsync(update.RecipientUserId, cancellationToken);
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
                    logger.LogWarning(ex, "Failed to deliver {Kind} submitter push to one device.", update.Kind);
                }
            }

            logger.LogInformation(
                "Dispatched {Kind} submitter push to {Sent}/{Total} devices (pruned {Pruned}).",
                update.Kind,
                sentCount,
                tokens.Count,
                prunedCount);
        }
        catch (Exception ex) when (!cancellationToken.IsCancellationRequested)
        {
            logger.LogError(ex, "Best-effort submitter push dispatch failed for {Kind}.", update.Kind);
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
