using System;
using System.Collections.Generic;
using System.Data;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Notifications;

public sealed class SubmissionOutcomeService : BaseSqlService
{
    public const int MaxModeratorNoteLength = 500;

    private readonly QueueService queueService;
    private readonly QueueSettings queueSettings;
    private readonly ILogger<SubmissionOutcomeService> logger;

    public SubmissionOutcomeService(
        IConnectionStringProvider connectionProvider,
        QueueService queueService,
        QueueSettings queueSettings,
        ILogger<SubmissionOutcomeService> logger) : base(connectionProvider)
    {
        this.queueService = queueService;
        this.queueSettings = queueSettings;
        this.logger = logger;
    }

    public static string? NormalizeModeratorNote(string? rawNote)
    {
        if (string.IsNullOrWhiteSpace(rawNote))
        {
            return null;
        }
        var trimmed = rawNote.Trim();
        return trimmed.Length > MaxModeratorNoteLength
            ? trimmed[..MaxModeratorNoteLength]
            : trimmed;
    }

    internal static Task DismissRejectionsAsync(IDbConnection connection, IDbTransaction transaction, int markerId) =>
        connection.ExecuteAsync("""
            UPDATE dbo.SubmissionOutcomes SET DismissedAt = SYSUTCDATETIME()
            WHERE OriginalMarkerId = @markerId AND Outcome = 'rejected' AND DismissedAt IS NULL
            """, new { markerId }, transaction);

    public static async Task RecordOutcomeInTransactionAsync(
        IDbConnection connection,
        IDbTransaction transaction,
        Guid userId,
        int originalMarkerId,
        string markerName,
        string outcome,
        int? targetMarkerId = null,
        string? targetMarkerName = null,
        string? moderatorNote = null)
    {
        var cleanName = string.IsNullOrWhiteSpace(markerName)
            ? $"Marker #{originalMarkerId}"
            : markerName.Trim();
        if (cleanName.Length > 256)
        {
            cleanName = cleanName[..256];
        }

        string? cleanTargetName = string.IsNullOrWhiteSpace(targetMarkerName)
            ? null
            : targetMarkerName.Trim();
        if (cleanTargetName is not null && cleanTargetName.Length > 256)
        {
            cleanTargetName = cleanTargetName[..256];
        }

        var cleanNote = NormalizeModeratorNote(moderatorNote);

        await connection.ExecuteAsync(
            @"
            INSERT INTO [dbo].[SubmissionOutcomes]
                ([UserId], [OriginalMarkerId], [MarkerName], [Outcome], [TargetMarkerId], [TargetMarkerName], [ModeratorNote], [CreatedAt])
            VALUES
                (@UserId, @OriginalMarkerId, @MarkerName, @Outcome, @TargetMarkerId, @TargetMarkerName, @ModeratorNote, SYSUTCDATETIME())",
            new
            {
                UserId = userId,
                OriginalMarkerId = originalMarkerId,
                MarkerName = cleanName,
                Outcome = outcome,
                TargetMarkerId = targetMarkerId,
                TargetMarkerName = cleanTargetName,
                ModeratorNote = cleanNote
            },
            transaction);
    }

    public static async Task RepointMergedTargetInTransactionAsync(
        IDbConnection connection,
        IDbTransaction transaction,
        int oldTargetMarkerId,
        int newTargetMarkerId,
        string newTargetMarkerName)
    {
        var cleanTargetName = string.IsNullOrWhiteSpace(newTargetMarkerName)
            ? $"Marker #{newTargetMarkerId}"
            : newTargetMarkerName.Trim();
        if (cleanTargetName.Length > 256)
        {
            cleanTargetName = cleanTargetName[..256];
        }

        await connection.ExecuteAsync(
            @"
            UPDATE [dbo].[SubmissionOutcomes]
            SET [TargetMarkerId] = @NewTargetMarkerId,
                [TargetMarkerName] = @NewTargetMarkerName
            WHERE [Outcome] IN (N'merged', N'photo_approved')
              AND [TargetMarkerId] = @OldTargetMarkerId",
            new
            {
                OldTargetMarkerId = oldTargetMarkerId,
                NewTargetMarkerId = newTargetMarkerId,
                NewTargetMarkerName = cleanTargetName
            },
            transaction);
    }

    public async Task<List<SubmissionOutcomeDto>> GetActiveOutcomesForUserAsync(
        Guid userId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<SubmissionOutcomeDto>(
            @"
            SELECT TOP (50)
                [Id],
                [OriginalMarkerId],
                [MarkerName],
                [Outcome],
                [TargetMarkerId],
                [TargetMarkerName],
                [ModeratorNote],
                [CreatedAt]
            FROM [dbo].[SubmissionOutcomes]
            WHERE [UserId] = @userId
              AND [DismissedAt] IS NULL
            ORDER BY [CreatedAt] DESC, [Id] DESC",
            new { userId });

        return rows.ToList();
    }

    public async Task<bool> DismissOutcomeAsync(
        Guid userId,
        long outcomeId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            @"
            UPDATE [dbo].[SubmissionOutcomes]
            SET [DismissedAt] = COALESCE([DismissedAt], SYSUTCDATETIME())
            WHERE [Id] = @outcomeId
              AND [UserId] = @userId",
            new { outcomeId, userId });

        return affected > 0;
    }

    public async Task EnqueueSubmissionUpdateBestEffortAsync(SubmissionStatusUpdateQueueMessage message)
    {
        var isModeratorBroadcast = string.Equals(
            message.Kind,
            SubmissionStatusUpdateQueueMessage.KindPendingPhotoModerator,
            StringComparison.Ordinal);

        if (!isModeratorBroadcast && message.RecipientUserId == Guid.Empty)
        {
            return;
        }

        try
        {
            var queueName = string.IsNullOrWhiteSpace(queueSettings.SubmissionUpdateQueue)
                ? "la-hm-submission-updates"
                : queueSettings.SubmissionUpdateQueue;
            await queueService.SendMessage(message, queueName);
        }
        catch (Exception ex)
        {
            logger.LogWarning(ex, "Best-effort enqueue of {Kind} submission notification failed.", message.Kind);
        }
    }
}
