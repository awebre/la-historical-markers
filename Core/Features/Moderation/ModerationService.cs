using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Moderation;

public enum ApprovalEmailResult { Sent, Failed, NoLongerPending }

public partial class ModerationService : BaseSqlService
{
    private readonly OtpAuthService authService;
    private readonly IEmailService emailService;
    private readonly NotificationSettings notificationSettings;

    public ModerationService(
        NotificationSettings notificationSettings,
        IEmailService emailService,
        OtpAuthService authService,
        IConnectionStringProvider connectionProvider) : base(connectionProvider)
    {
        this.notificationSettings = notificationSettings;
        this.emailService = emailService;
        this.authService = authService;
    }

    public async Task<ApprovalEmailResult> SendApprovalEmail(PendingSubmissionDto pending)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        // Hold the marker through OTP creation so deletion cannot invalidate its foreign key.
        if (await connection.ExecuteScalarAsync<int>(
            "SELECT COUNT(*) FROM dbo.Marker WITH (HOLDLOCK) WHERE Id = @Id AND ModerationStatus = 'Pending' AND IsApproved = 0", new { pending.Id }, transaction) == 0)
        {
            transaction.Commit();
            return ApprovalEmailResult.NoLongerPending;
        }
        var otp = await authService.GetOtpForMarker(pending.Id, transaction);

        var tos = notificationSettings.ToEmails.Split(",");
        var dto = new ApprovalRequestDto(pending)
        {
            DeepLinkBaseUrl = notificationSettings.ResolveDeepLinkBaseUrl(),
            Otp = otp,
        };
        var (text, html) = EmailTemplates.BuildApprovalEmail(dto, notificationSettings.ResolvePhotosBaseUrl());
        var subject = string.IsNullOrWhiteSpace(pending.Name)
            ? $"New Marker Submission (#{pending.Id})"
            : $"New Marker Submission: {pending.Name}";
        var successful = await emailService.SendEmailAsync(tos, subject, text, html);

        transaction.Commit();
        return successful ? ApprovalEmailResult.Sent : ApprovalEmailResult.Failed;
    }

    public async Task<ApprovalResultType> ApproveOrReject(bool approved, int markerId, string otp)
    {
        var result = await ApproveOrRejectWithNotificationAsync(approved, markerId, otp);
        return result.ResultType;
    }

    public async Task<ApprovalActionResult> ApproveOrRejectWithNotificationAsync(bool approved, int markerId, string otp)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var authResult = await authService.GetAuthResult(markerId, otp, transaction);

        if (authResult == AuthResult.Denied)
        {
            transaction.Commit();
            return new ApprovalActionResult { ResultType = ApprovalResultType.Unauthenticated };
        }

        var prior = await connection.QuerySingleOrDefaultAsync<MarkerTransitionRow>(
            "SELECT [IsApproved], [ModerationStatus], [SubmittedByUserId], COALESCE([Name], '') AS [Name], [ImageFileName] FROM [dbo].[Marker] WITH (UPDLOCK) WHERE [Id] = @markerId",
            new { markerId }, transaction);

        connection.Execute(@"
            UPDATE [dbo].[Marker]
            SET [IsApproved] = @approved,
                [ModerationStatus] = CASE WHEN @approved = 1 THEN 'Approved' ELSE 'Pending' END,
                [RejectionReason] = CASE WHEN @approved = 0 THEN [RejectionReason] END,
                [RejectedAt] = CASE WHEN @approved = 0 THEN [RejectedAt] END,
                [RejectedByUserId] = CASE WHEN @approved = 0 THEN [RejectedByUserId] END
            WHERE [Id] = @markerId",
            new { approved, markerId }, transaction);

        if (approved)
            await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, markerId);
        transaction.Commit();

        SubmissionStatusUpdateQueueMessage? notification = null;
        if (approved && prior is not null && !prior.IsApproved && prior.SubmittedByUserId.HasValue)
        {
            notification = new SubmissionStatusUpdateQueueMessage
            {
                RecipientUserId = prior.SubmittedByUserId.Value,
                Kind = SubmissionStatusUpdateQueueMessage.KindApproved,
                MarkerId = markerId,
                MarkerName = prior.Name ?? string.Empty
            };
        }

        return new ApprovalActionResult
        {
            ResultType = approved ? ApprovalResultType.Accepted : ApprovalResultType.Rejected,
            Notification = notification
        };
    }

    public async Task<ApprovalResultType> ApproveOrRejectAsModeratorAsync(bool approved, int markerId, CancellationToken cancellationToken = default)
    {
        var result = await ApproveOrRejectAsModeratorWithNotificationAsync(approved, markerId, null, cancellationToken);
        return result.ResultType;
    }

    public async Task<ApprovalActionResult> ApproveOrRejectAsModeratorWithNotificationAsync(
        bool approved,
        int markerId,
        Guid? actorUserId = null,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        MarkerTransitionRow? prior;
        try
        {
            prior = await connection.QuerySingleOrDefaultAsync<MarkerTransitionRow>(
                "SELECT [IsApproved], [ModerationStatus], [SubmittedByUserId], COALESCE([Name], '') AS [Name], [ImageFileName] FROM [dbo].[Marker] WITH (UPDLOCK) WHERE [Id] = @markerId",
                new { markerId, cancellationToken }, transaction);

            await connection.ExecuteAsync(
                @"
                    UPDATE [dbo].[Marker]
                    SET [IsApproved] = @approved,
                        [ModerationStatus] = CASE WHEN @approved = 1 THEN 'Approved' ELSE 'Pending' END,
                        [RejectionReason] = CASE WHEN @approved = 0 THEN [RejectionReason] END,
                        [RejectedAt] = CASE WHEN @approved = 0 THEN [RejectedAt] END,
                        [RejectedByUserId] = CASE WHEN @approved = 0 THEN [RejectedByUserId] END
                    WHERE [Id] = @markerId",
                new { approved, markerId, cancellationToken }, transaction);

            if (approved)
                await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, markerId);
            await authService.RevokeOtpsForMarkerAsync(markerId, transaction);
            await transaction.CommitAsync(cancellationToken);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }

        SubmissionStatusUpdateQueueMessage? notification = null;
        if (approved && prior is not null && !prior.IsApproved &&
            prior.SubmittedByUserId.HasValue && prior.SubmittedByUserId != actorUserId)
        {
            notification = new SubmissionStatusUpdateQueueMessage
            {
                RecipientUserId = prior.SubmittedByUserId.Value,
                Kind = SubmissionStatusUpdateQueueMessage.KindApproved,
                MarkerId = markerId,
                MarkerName = prior.Name ?? string.Empty
            };
        }

        return new ApprovalActionResult
        {
            ResultType = approved ? ApprovalResultType.Accepted : ApprovalResultType.Rejected,
            Notification = notification
        };
    }

    public async Task<bool> SendUserReportEmail(UserReportDto reportDto)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var otp = await authService.GetOtpForMarker(reportDto.MarkerId, transaction);

        var tos = notificationSettings.ToEmails.Split(",");
        var deepLink = $"{notificationSettings.ResolveDeepLinkBaseUrl()}{reportDto.MarkerId}?otp={Uri.EscapeDataString(otp)}";
        var (text, html) = EmailTemplates.BuildUserReportEmail(reportDto.MarkerId, reportDto.Report, deepLink);
        var successful = await emailService.SendEmailAsync(tos, $"User Report: Marker #{reportDto.MarkerId}", text, html);

        transaction.Commit();

        return successful;
    }

    public async Task<int> RecordMarkerReportAsync(int markerId, string reportText, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleAsync<int>(
            @"
                INSERT INTO [dbo].[MarkerReports] ([MarkerId], [ReportText], [CreatedAt])
                OUTPUT INSERTED.[Id]
                VALUES (@MarkerId, @ReportText, SYSUTCDATETIME())",
            new { MarkerId = markerId, ReportText = reportText, cancellationToken });
    }

    public async Task<int> RecordUserFeedbackAsync(string? email, string feedbackText, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleAsync<int>(
            @"
                INSERT INTO [dbo].[UserFeedback] ([Email], [FeedbackText], [CreatedAt], [IsReviewed])
                OUTPUT INSERTED.[Id]
                VALUES (@Email, @FeedbackText, SYSUTCDATETIME(), 0)",
            new
            {
                Email = string.IsNullOrWhiteSpace(email) ? null : email.Trim(),
                FeedbackText = feedbackText,
                cancellationToken
            });
    }

    public Task<List<MarkerDto>> GetPendingMarkersAsync(CancellationToken cancellationToken = default) =>
        GetQueueAsync("Pending", cancellationToken);

    public Task<List<MarkerDto>> GetRejectedMarkersAsync(CancellationToken cancellationToken = default) =>
        GetQueueAsync("Rejected", cancellationToken);

    private async Task<List<MarkerDto>> GetQueueAsync(string status, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var markers = (await connection.QueryAsync<MarkerDto>(
            @"
                SELECT m.[Id]
                    ,COALESCE(m.[Name], '') AS [Name]
                    ,COALESCE(m.[Description], '') AS [Description]
                    ,m.[Location].[Lat] AS [Latitude]
                    ,m.[Location].[Long] AS [Longitude]
                    ,m.[ImageFileName]
                    ,m.[IsApproved], m.[ModerationStatus], m.[RejectionReason], m.[RejectedAt], m.[ResubmittedAt]
                    ,m.[CreatedTimestamp]
                    ,m.[Type]
                    ,CAST(CASE WHEN m.[SubmittedByUserId] IS NOT NULL THEN 1 ELSE 0 END AS BIT) AS [HasSubmitter]
                    ,NULLIF(u.[DisplayName], '') AS [SubmittedByDisplayName]
                FROM [dbo].[Marker] m
                LEFT JOIN [dbo].[Users] u ON u.[Id] = m.[SubmittedByUserId]
                WHERE m.[ModerationStatus] = @status AND m.[IsApproved] = 0
                ORDER BY COALESCE(CASE WHEN @status = 'Rejected' THEN m.[RejectedAt] END, m.[CreatedTimestamp]) DESC,
                         m.[CreatedTimestamp] DESC",
            new { status, cancellationToken })).ToList();

        if (markers.Count == 0)
        {
            return markers;
        }

        var markerIds = markers.Select(m => m.Id).ToArray();
        var photos = (await connection.QueryAsync<MarkerPhotoDto>(
            @"
                SELECT [FileGuid], [MarkerId]
                FROM [dbo].[MarkerPhotos]
                WHERE [MarkerId] IN @MarkerIds
                  AND [IsApproved] = 1
                ORDER BY [Id]",
            new { MarkerIds = markerIds, cancellationToken })).ToLookup(p => p.MarkerId);

        foreach (var marker in markers)
        {
            marker.Photos = photos[marker.Id].ToList();
        }

        return markers;
    }

    public async Task<bool> DeleteMarkerAsync(
        int markerId,
        ImageStorageService? imageStorageService,
        CancellationToken cancellationToken = default)
    {
        var result = await DeleteMarkerWithOutcomeAsync(markerId, imageStorageService, null, null, cancellationToken);
        return result.Deleted;
    }

    public async Task<DeleteMarkerResult> DeleteMarkerWithOutcomeAsync(
        int markerId,
        ImageStorageService? imageStorageService,
        string? moderatorNote = null,
        Guid? actorUserId = null,
        CancellationToken cancellationToken = default, bool canDeleteApproved = false)
    {
        var candidateGuids = new HashSet<Guid>();
        var cleanNote = SubmissionOutcomeService.NormalizeModeratorNote(moderatorNote);
        SubmissionStatusUpdateQueueMessage? notification = null;

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var markerRow = await connection.QuerySingleOrDefaultAsync<MarkerTransitionRow>(
                "SELECT [IsApproved], [ModerationStatus], [SubmittedByUserId], COALESCE([Name], '') AS [Name], [ImageFileName] FROM [dbo].[Marker] WITH (UPDLOCK) WHERE [Id] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction);

            if (markerRow is null)
            {
                await transaction.RollbackAsync(cancellationToken);
                return new DeleteMarkerResult { Deleted = false };
            }

            if (markerRow.IsApproved && !canDeleteApproved)
                return new DeleteMarkerResult { Forbidden = true };

            var legacyImageFileName = markerRow.ImageFileName;

            var photoGuids = (await connection.QueryAsync<string>(
                "SELECT [FileGuid] FROM [dbo].[MarkerPhotos] WHERE [MarkerId] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction)).ToList();

            foreach (var raw in photoGuids.Append(legacyImageFileName))
            {
                if (string.IsNullOrWhiteSpace(raw)) continue;
                var trimmed = raw.Trim();
                if (trimmed.EndsWith(".png", StringComparison.OrdinalIgnoreCase))
                {
                    trimmed = trimmed[..^4];
                }
                if (Guid.TryParse(trimmed, out var parsed))
                {
                    candidateGuids.Add(parsed);
                }
            }

            await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, markerId);
            if (markerRow.ModerationStatus != "Rejected" && markerRow.SubmittedByUserId.HasValue)
            {
                await SubmissionOutcomeService.RecordOutcomeInTransactionAsync(
                    connection,
                    transaction,
                    userId: markerRow.SubmittedByUserId.Value,
                    originalMarkerId: markerId,
                    markerName: markerRow.Name ?? string.Empty,
                    outcome: "removed",
                    moderatorNote: cleanNote);

                if (markerRow.SubmittedByUserId != actorUserId)
                {
                    notification = new SubmissionStatusUpdateQueueMessage
                    {
                        RecipientUserId = markerRow.SubmittedByUserId.Value,
                        Kind = SubmissionStatusUpdateQueueMessage.KindRemoved,
                        MarkerId = markerId,
                        MarkerName = markerRow.Name ?? string.Empty,
                        ModeratorNote = cleanNote
                    };
                }
            }

            await authService.RevokeOtpsForMarkerAsync(markerId, transaction);

            await connection.ExecuteAsync(
                "DELETE FROM [dbo].[MarkerDuplicateDismissals] WHERE [MarkerIdA] = @MarkerId OR [MarkerIdB] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction);

            await connection.ExecuteAsync(
                "DELETE FROM [dbo].[MarkerPhotos] WHERE [MarkerId] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction);

            await connection.ExecuteAsync(
                "DELETE FROM [dbo].[Marker] WHERE [Id] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction);

            // H-A: Only delete blobs that are no longer referenced by ANY remaining marker.
            var safeToDelete = new List<Guid>();
            foreach (var guid in candidateGuids)
            {
                var forms = new[] { guid.ToString("D"), $"{guid:D}.png", guid.ToString("N") };
                var stillReferenced = await connection.ExecuteScalarAsync<int>(
                    @"
                        SELECT CASE
                            WHEN EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE [FileGuid] IN @Forms)
                              OR EXISTS (SELECT 1 FROM [dbo].[Marker] WHERE [ImageFileName] IN @Forms)
                            THEN 1 ELSE 0
                        END",
                    new { Forms = forms, cancellationToken }, transaction) == 1;

                if (!stillReferenced)
                {
                    safeToDelete.Add(guid);
                }
            }

            await transaction.CommitAsync(cancellationToken);

            if (imageStorageService is not null)
            {
                foreach (var fileGuid in safeToDelete)
                {
                    try
                    {
                        await imageStorageService.Delete(fileGuid);
                    }
                    catch
                    {
                        // Best-effort blob cleanup after DB deletion succeeds.
                    }
                }
            }
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }

        return new DeleteMarkerResult
        {
            Deleted = true,
            Notification = notification
        };
    }

    public async Task<List<MarkerReportDto>> GetMarkerReportsAsync(bool includeResolved, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        const string sql = @"
                SELECT r.[Id], r.[MarkerId], COALESCE(m.[Name], '') AS [MarkerName], r.[ReportText],
                       r.[CreatedAt], r.[ResolvedAt], r.[ResolvedByUserId]
                FROM [dbo].[MarkerReports] r
                INNER JOIN [dbo].[Marker] m ON m.[Id] = r.[MarkerId]
                WHERE @includeResolved = 1 OR r.[ResolvedAt] IS NULL
                ORDER BY r.[CreatedAt] DESC";

        return (await connection.QueryAsync<MarkerReportDto>(
            sql, new { includeResolved, cancellationToken })).ToList();
    }

    public async Task<bool> ResolveMarkerReportAsync(int reportId, Guid resolvedByUserId, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            @"
                UPDATE [dbo].[MarkerReports]
                SET [ResolvedAt] = COALESCE([ResolvedAt], SYSUTCDATETIME()),
                    [ResolvedByUserId] = COALESCE([ResolvedByUserId], @ResolvedByUserId)
                WHERE [Id] = @Id",
            new { Id = reportId, ResolvedByUserId = resolvedByUserId, cancellationToken });

        return affected > 0;
    }

    public async Task<List<FeedbackItemDto>> GetUserFeedbackAsync(bool includeReviewed, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        const string sql = @"
                SELECT [Id], [Email], [FeedbackText], [CreatedAt], [IsReviewed], [ReviewedAt], [ReviewedByUserId]
                FROM [dbo].[UserFeedback]
                WHERE @includeReviewed = 1 OR [IsReviewed] = 0
                ORDER BY [CreatedAt] DESC";

        return (await connection.QueryAsync<FeedbackItemDto>(
            sql, new { includeReviewed, cancellationToken })).ToList();
    }

    public async Task<bool> ReviewUserFeedbackAsync(int feedbackId, Guid reviewedByUserId, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            @"
                UPDATE [dbo].[UserFeedback]
                SET [IsReviewed] = 1,
                    [ReviewedAt] = COALESCE([ReviewedAt], SYSUTCDATETIME()),
                    [ReviewedByUserId] = COALESCE([ReviewedByUserId], @ReviewedByUserId)
                WHERE [Id] = @Id",
            new { Id = feedbackId, ReviewedByUserId = reviewedByUserId, cancellationToken });

        return affected > 0;
    }

    public async Task<DuplicateAuditResponseDto> GetDuplicatePairsAsync(
        bool includeDismissed = false,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var approved = (await connection.QueryAsync<MarkerDto>(
            @"
                SELECT m.[Id]
                    ,COALESCE(m.[Name], '') AS [Name]
                    ,COALESCE(m.[Description], '') AS [Description]
                    ,m.[Location].[Lat] AS [Latitude]
                    ,m.[Location].[Long] AS [Longitude]
                    ,m.[ImageFileName]
                    ,m.[IsApproved], m.[ModerationStatus], m.[RejectionReason], m.[RejectedAt], m.[ResubmittedAt]
                    ,m.[CreatedTimestamp]
                    ,m.[Type]
                    ,CAST(CASE WHEN m.[SubmittedByUserId] IS NOT NULL THEN 1 ELSE 0 END AS BIT) AS [HasSubmitter]
                    ,NULLIF(u.[DisplayName], '') AS [SubmittedByDisplayName]
                FROM [dbo].[Marker] m
                LEFT JOIN [dbo].[Users] u ON u.[Id] = m.[SubmittedByUserId]
                WHERE m.[IsApproved] = 1
                ORDER BY m.[Id]",
            new { cancellationToken })).ToList();

        var dismissedRows = (await connection.QueryAsync<DismissedPairRow>(
            "SELECT [MarkerIdA], [MarkerIdB] FROM [dbo].[MarkerDuplicateDismissals]",
            new { cancellationToken })).ToList();

        var dismissedSet = new HashSet<(int A, int B)>(dismissedRows.Count);
        foreach (var row in dismissedRows)
        {
            dismissedSet.Add(DuplicateDetectionEngine.CanonicalPair(row.MarkerIdA, row.MarkerIdB));
        }

        var pairs = DuplicateDetectionEngine.FindDuplicatePairs(
            approvedMarkers: approved,
            dismissedPairs: dismissedSet,
            includeDismissed: includeDismissed,
            maxProximityMeters: 200.0,
            maxResults: 50);

        if (pairs.Count > 0)
        {
            var markerIds = pairs
                .SelectMany(p => new[] { p.First.Id, p.Second.Id })
                .Distinct()
                .ToArray();

            var photos = (await connection.QueryAsync<MarkerPhotoDto>(
                @"
                    SELECT [FileGuid], [MarkerId]
                    FROM [dbo].[MarkerPhotos]
                    WHERE [MarkerId] IN @MarkerIds
                      AND [IsApproved] = 1
                    ORDER BY [Id]",
                new { MarkerIds = markerIds, cancellationToken })).ToLookup(p => p.MarkerId);

            foreach (var pair in pairs)
            {
                pair.First.Photos = photos[pair.First.Id].ToList();
                pair.Second.Photos = photos[pair.Second.Id].ToList();
            }
        }

        return new DuplicateAuditResponseDto
        {
            ScannedCount = approved.Count,
            Pairs = pairs,
        };
    }

    public async Task<MarkerDuplicateCheckResponseDto> FindMarkerDuplicatesAsync(
        int targetId,
        double latitude,
        double longitude,
        string name,
        string description,
        string? ocrText,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var approved = (await connection.QueryAsync<MarkerDto>(
            @"
                SELECT m.[Id]
                    ,COALESCE(m.[Name], '') AS [Name]
                    ,COALESCE(m.[Description], '') AS [Description]
                    ,m.[Location].[Lat] AS [Latitude]
                    ,m.[Location].[Long] AS [Longitude]
                    ,m.[ImageFileName]
                    ,m.[IsApproved], m.[ModerationStatus], m.[RejectionReason], m.[RejectedAt], m.[ResubmittedAt]
                    ,m.[CreatedTimestamp]
                    ,m.[Type]
                FROM [dbo].[Marker] m
                WHERE m.[IsApproved] = 1
                  AND m.[Id] <> @TargetId",
            new { TargetId = targetId, cancellationToken })).ToList();

        var dismissedRows = (await connection.QueryAsync<DismissedPairRow>(
            @"
                SELECT [MarkerIdA], [MarkerIdB]
                FROM [dbo].[MarkerDuplicateDismissals]
                WHERE [MarkerIdA] = @TargetId OR [MarkerIdB] = @TargetId",
            new { TargetId = targetId, cancellationToken })).ToList();

        var dismissedSet = new HashSet<(int A, int B)>(dismissedRows.Count);
        foreach (var row in dismissedRows)
        {
            dismissedSet.Add(DuplicateDetectionEngine.CanonicalPair(row.MarkerIdA, row.MarkerIdB));
        }

        var candidates = DuplicateDetectionEngine.FindCandidatesForMarker(
            targetId: targetId,
            targetName: name ?? string.Empty,
            targetDescription: description ?? string.Empty,
            targetLatitude: latitude,
            targetLongitude: longitude,
            approvedMarkers: approved,
            dismissedPairs: dismissedSet,
            ocrText: ocrText,
            maxProximityMeters: 300.0,
            maxResults: 6);

        var nearbyMarkers = approved
            .Where(m => Math.Abs((double)m.Latitude - latitude) <= 0.08
                        && Math.Abs((double)m.Longitude - longitude) <= 0.08)
            .OrderBy(m => DuplicateDetectionEngine.DistanceMeters(
                latitude, longitude, (double)m.Latitude, (double)m.Longitude))
            .Take(40)
            .ToList();

        if (candidates.Count > 0)
        {
            var candidateIds = candidates.Select(c => c.Marker.Id).Distinct().ToArray();
            var photos = (await connection.QueryAsync<MarkerPhotoDto>(
                @"
                    SELECT [FileGuid], [MarkerId]
                    FROM [dbo].[MarkerPhotos]
                    WHERE [MarkerId] IN @MarkerIds
                      AND [IsApproved] = 1
                    ORDER BY [Id]",
                new { MarkerIds = candidateIds, cancellationToken })).ToLookup(p => p.MarkerId);

            foreach (var candidate in candidates)
            {
                candidate.Marker.Photos = photos[candidate.Marker.Id].ToList();
            }
        }

        return new MarkerDuplicateCheckResponseDto
        {
            Candidates = candidates,
            NearbyMarkers = nearbyMarkers,
        };
    }

    public async Task<int> DismissDuplicatesAsync(
        IReadOnlyList<int>? markerIds,
        Guid dismissedByUserId,
        int? anchorMarkerId = null,
        CancellationToken cancellationToken = default)
    {
        if (markerIds is null)
        {
            return -1;
        }

        var distinct = markerIds
            .Where(id => id > 0)
            .Distinct()
            .OrderBy(id => id)
            .ToList();

        if (anchorMarkerId.HasValue)
        {
            var anchor = anchorMarkerId.Value;
            if (anchor <= 0) return -1;
            var others = distinct.Where(id => id != anchor).ToList();
            if (others.Count < 1 || others.Count > 24) return -1;

            var allRequested = others.Append(anchor).Distinct().OrderBy(id => id).ToArray();
            await using var anchorConn = GetConnection();
            await anchorConn.OpenAsync(cancellationToken);
            await using var anchorTx = await anchorConn.BeginTransactionAsync(cancellationToken);

            try
            {
                var existingIds = (await anchorConn.QueryAsync<int>(
                    "SELECT [Id] FROM [dbo].[Marker] WHERE [Id] IN @Ids",
                    new { Ids = allRequested, cancellationToken }, anchorTx)).ToHashSet();

                if (!existingIds.Contains(anchor))
                {
                    await anchorTx.RollbackAsync(cancellationToken);
                    return 0;
                }

                var validOthers = others.Where(existingIds.Contains).ToList();
                if (validOthers.Count == 0)
                {
                    await anchorTx.RollbackAsync(cancellationToken);
                    return 0;
                }

                var count = 0;
                foreach (var otherId in validOthers)
                {
                    var (idA, idB) = DuplicateDetectionEngine.CanonicalPair(anchor, otherId);
                    await anchorConn.ExecuteAsync(
                        @"
                            IF NOT EXISTS (
                                SELECT 1 FROM [dbo].[MarkerDuplicateDismissals]
                                WHERE [MarkerIdA] = @IdA AND [MarkerIdB] = @IdB
                            )
                            BEGIN
                                INSERT INTO [dbo].[MarkerDuplicateDismissals] ([MarkerIdA], [MarkerIdB], [DismissedByUserId], [CreatedAt])
                                VALUES (@IdA, @IdB, @UserId, SYSUTCDATETIME())
                            END",
                        new { IdA = idA, IdB = idB, UserId = dismissedByUserId, cancellationToken },
                        anchorTx);
                    count++;
                }

                await anchorTx.CommitAsync(cancellationToken);
                return count;
            }
            catch
            {
                await anchorTx.RollbackAsync(cancellationToken);
                throw;
            }
        }

        if (distinct.Count < 2 || distinct.Count > 25)
        {
            return -1;
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var existingIds = (await connection.QueryAsync<int>(
                "SELECT [Id] FROM [dbo].[Marker] WHERE [Id] IN @Ids",
                new { Ids = distinct.ToArray(), cancellationToken }, transaction)).ToHashSet();

            var valid = distinct.Where(existingIds.Contains).ToList();
            if (valid.Count < 2)
            {
                await transaction.RollbackAsync(cancellationToken);
                return 0;
            }

            var insertedOrConfirmed = 0;
            for (var i = 0; i < valid.Count; i++)
            {
                for (var j = i + 1; j < valid.Count; j++)
                {
                    var (idA, idB) = DuplicateDetectionEngine.CanonicalPair(valid[i], valid[j]);
                    await connection.ExecuteAsync(
                        @"
                            IF NOT EXISTS (
                                SELECT 1 FROM [dbo].[MarkerDuplicateDismissals]
                                WHERE [MarkerIdA] = @IdA AND [MarkerIdB] = @IdB
                            )
                            BEGIN
                                INSERT INTO [dbo].[MarkerDuplicateDismissals] ([MarkerIdA], [MarkerIdB], [DismissedByUserId], [CreatedAt])
                                VALUES (@IdA, @IdB, @UserId, SYSUTCDATETIME())
                            END",
                        new { IdA = idA, IdB = idB, UserId = dismissedByUserId, cancellationToken },
                        transaction);
                    insertedOrConfirmed++;
                }
            }

            await transaction.CommitAsync(cancellationToken);
            return insertedOrConfirmed;
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<bool> RestoreDismissedDuplicateAsync(
        int markerIdA,
        int markerIdB,
        CancellationToken cancellationToken = default)
    {
        if (markerIdA <= 0 || markerIdB <= 0 || markerIdA == markerIdB)
        {
            return false;
        }

        var (idA, idB) = DuplicateDetectionEngine.CanonicalPair(markerIdA, markerIdB);
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            "DELETE FROM [dbo].[MarkerDuplicateDismissals] WHERE [MarkerIdA] = @IdA AND [MarkerIdB] = @IdB",
            new { IdA = idA, IdB = idB, cancellationToken });

        return affected > 0;
    }

    public async Task<MergeMarkersResult> MergeMarkersAsync(
        MergeMarkersCommand cmd,
        ImageStorageService? imageStorageService,
        CancellationToken cancellationToken = default,
        Guid? actorUserId = null)
    {
        if (cmd.TargetMarkerId <= 0 || cmd.SourceMarkerId <= 0 || cmd.TargetMarkerId == cmd.SourceMarkerId)
        {
            return new MergeMarkersResult
            {
                Status = MergeMarkersStatus.InvalidRequest,
                ErrorMessage = "Target and source markers must be two distinct valid markers.",
            };
        }

        if (string.IsNullOrWhiteSpace(cmd.Name))
        {
            return new MergeMarkersResult
            {
                Status = MergeMarkersStatus.InvalidRequest,
                ErrorMessage = "Merged marker name is required.",
            };
        }

        var trimmedName = cmd.Name.Trim();
        if (trimmedName.Length > 256)
        {
            return new MergeMarkersResult
            {
                Status = MergeMarkersStatus.InvalidRequest,
                ErrorMessage = "Merged marker name cannot exceed 256 characters.",
            };
        }

        var trimmedDescription = (cmd.Description ?? string.Empty).Trim();

        if (cmd.Latitude < -90m || cmd.Latitude > 90m || cmd.Longitude < -180m || cmd.Longitude > 180m)
        {
            return new MergeMarkersResult
            {
                Status = MergeMarkersStatus.InvalidRequest,
                ErrorMessage = "Invalid marker coordinates.",
            };
        }

        var safeToDeleteBlobs = new List<Guid>();
        var notifications = new List<SubmissionStatusUpdateQueueMessage>();
        MarkerDto? mergedMarker = null;

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            // Acquire row locks in ascending ID order so opposite concurrent merges (A->B and B->A) never deadlock.
            var (minLockId, maxLockId) = DuplicateDetectionEngine.CanonicalPair(cmd.TargetMarkerId, cmd.SourceMarkerId);
            var bothMarkers = (await connection.QueryAsync<MarkerDto>(
                @"
                    SELECT [Id]
                        ,COALESCE([Name], '') AS [Name]
                        ,COALESCE([Description], '') AS [Description]
                        ,[Location].[Lat] AS [Latitude]
                        ,[Location].[Long] AS [Longitude]
                        ,[ImageFileName]
                        ,[IsApproved], [ModerationStatus]
                        ,[CreatedTimestamp]
                        ,[Type]
                    FROM [dbo].[Marker] WITH (UPDLOCK, HOLDLOCK)
                    WHERE [Id] IN (@MinId, @MaxId)
                    ORDER BY [Id]",
                new { MinId = minLockId, MaxId = maxLockId, cancellationToken },
                transaction)).ToList();

            var target = bothMarkers.FirstOrDefault(m => m.Id == cmd.TargetMarkerId);
            var source = bothMarkers.FirstOrDefault(m => m.Id == cmd.SourceMarkerId);
            if (target is null || source is null)
            {
                await transaction.RollbackAsync(cancellationToken);
                return new MergeMarkersResult
                {
                    Status = MergeMarkersStatus.NotFound,
                    ErrorMessage = "One or both markers no longer exist.",
                };
            }

            var existingPhotos = (await connection.QueryAsync<MarkerPhotoDto>(
                @"
                    SELECT [FileGuid], [MarkerId]
                    FROM [dbo].[MarkerPhotos]
                    WHERE [MarkerId] IN @Ids
                      AND [IsApproved] = 1
                    ORDER BY [Id]",
                new { Ids = new[] { cmd.TargetMarkerId, cmd.SourceMarkerId }, cancellationToken },
                transaction)).ToList();

            // Gather every photo GUID legitimately owned by either marker (MarkerPhotos + legacy ImageFileName)
            var ownedGuids = new HashSet<Guid>();
            foreach (var photo in existingPhotos)
            {
                if (TryParsePhotoGuid(photo.FileGuid, out var parsed))
                {
                    ownedGuids.Add(parsed);
                }
            }
            foreach (var legacy in new[] { target.ImageFileName, source.ImageFileName })
            {
                if (TryParsePhotoGuid(legacy, out var parsed))
                {
                    ownedGuids.Add(parsed);
                }
            }

            // Build ordered deduplicated list of kept photo GUIDs restricted strictly to ownedGuids
            var keptGuids = new List<Guid>();
            var keptSet = new HashSet<Guid>();
            foreach (var raw in cmd.KeepPhotoGuids ?? new List<string>())
            {
                if (TryParsePhotoGuid(raw, out var parsed) && ownedGuids.Contains(parsed) && keptSet.Add(parsed))
                {
                    keptGuids.Add(parsed);
                }
            }

            // Put PrimaryPhotoGuid first if it is in the kept list
            if (TryParsePhotoGuid(cmd.PrimaryPhotoGuid, out var primaryGuid) && keptSet.Contains(primaryGuid))
            {
                keptGuids.Remove(primaryGuid);
                keptGuids.Insert(0, primaryGuid);
            }

            if (keptGuids.Count > 10)
            {
                await transaction.RollbackAsync(cancellationToken);
                return new MergeMarkersResult
                {
                    Status = MergeMarkersStatus.InvalidRequest,
                    ErrorMessage = "A marker cannot keep more than 10 photos.",
                };
            }

            var droppedGuids = ownedGuids.Where(g => !keptSet.Contains(g)).ToList();

            // Preserve any pending community photos from the source marker by repointing them to target
            await connection.ExecuteAsync(
                "UPDATE [dbo].[MarkerPhotos] SET [MarkerId] = @TargetId WHERE [MarkerId] = @SourceId AND [IsApproved] = 0",
                new { TargetId = cmd.TargetMarkerId, SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction);

            // Re-sync approved MarkerPhotos for both markers in exact desired order (primary first!)
            await connection.ExecuteAsync(
                "DELETE FROM [dbo].[MarkerPhotos] WHERE [MarkerId] IN (@SourceId, @TargetId) AND [IsApproved] = 1",
                new { TargetId = cmd.TargetMarkerId, SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction);

            foreach (var guid in keptGuids)
            {
                var guidStr = guid.ToString("D");
                await connection.ExecuteAsync(
                    @"
                        IF NOT EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE LOWER([FileGuid]) = @GuidStr)
                        BEGIN
                            INSERT INTO [dbo].[MarkerPhotos] ([FileGuid], [MarkerId], [IsApproved])
                            VALUES (@GuidStr, @TargetId, 1)
                        END",
                    new { GuidStr = guidStr, TargetId = cmd.TargetMarkerId, cancellationToken },
                    transaction);
            }

            string? newImageFileName = keptGuids.Count > 0 ? $"{keptGuids[0]:D}.png" : null;

            // Preserve creator attribution if the surviving marker has none and the merged source had one.
            // Never overwrite an existing creator with the moderator performing the merge.
            var sourceSubmittedByUserId = await connection.QuerySingleOrDefaultAsync<Guid?>(
                "SELECT [SubmittedByUserId] FROM [dbo].[Marker] WHERE [Id] = @SourceId",
                new { SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction);

            var targetSubmittedByUserId = await connection.QuerySingleOrDefaultAsync<Guid?>(
                "SELECT [SubmittedByUserId] FROM [dbo].[Marker] WHERE [Id] = @TargetId",
                new { TargetId = cmd.TargetMarkerId, cancellationToken },
                transaction);

            await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, cmd.SourceMarkerId);
            await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, cmd.TargetMarkerId);

            await SubmissionOutcomeService.RepointMergedTargetInTransactionAsync(
                connection,
                transaction,
                oldTargetMarkerId: cmd.SourceMarkerId,
                newTargetMarkerId: cmd.TargetMarkerId,
                newTargetMarkerName: trimmedName);

            if (sourceSubmittedByUserId.HasValue)
            {
                await SubmissionOutcomeService.RecordOutcomeInTransactionAsync(
                    connection,
                    transaction,
                    userId: sourceSubmittedByUserId.Value,
                    originalMarkerId: cmd.SourceMarkerId,
                    markerName: source.Name,
                    outcome: "merged",
                    targetMarkerId: cmd.TargetMarkerId,
                    targetMarkerName: trimmedName);

                if (sourceSubmittedByUserId != actorUserId)
                {
                    notifications.Add(new SubmissionStatusUpdateQueueMessage
                    {
                        RecipientUserId = sourceSubmittedByUserId.Value,
                        Kind = SubmissionStatusUpdateQueueMessage.KindMerged,
                        MarkerId = cmd.SourceMarkerId,
                        MarkerName = source.Name,
                        TargetMarkerId = cmd.TargetMarkerId,
                        TargetMarkerName = trimmedName
                    });
                }
            }

            if (!target.IsApproved && cmd.IsApproved &&
                targetSubmittedByUserId.HasValue &&
                targetSubmittedByUserId != actorUserId &&
                targetSubmittedByUserId != sourceSubmittedByUserId)
            {
                notifications.Add(new SubmissionStatusUpdateQueueMessage
                {
                    RecipientUserId = targetSubmittedByUserId.Value,
                    Kind = SubmissionStatusUpdateQueueMessage.KindApproved,
                    MarkerId = cmd.TargetMarkerId,
                    MarkerName = trimmedName
                });
            }

            // Update surviving target marker
            await connection.ExecuteAsync(
                @"
                    UPDATE [dbo].[Marker]
                    SET [Name] = @Name,
                        [Description] = @Description,
                        [Location] = GEOGRAPHY::Point(@Latitude, @Longitude, 4326),
                        [Type] = @Type,
                        [IsApproved] = @IsApproved,
                        [ModerationStatus] = CASE WHEN @IsApproved = 1 THEN 'Approved' ELSE 'Pending' END,
                        [RejectionReason] = CASE WHEN @IsApproved = 0 THEN [RejectionReason] END,
                        [RejectedAt] = CASE WHEN @IsApproved = 0 THEN [RejectedAt] END,
                        [RejectedByUserId] = CASE WHEN @IsApproved = 0 THEN [RejectedByUserId] END,
                        [ImageFileName] = @ImageFileName,
                        [SubmittedByUserId] = COALESCE([SubmittedByUserId], @SourceSubmittedByUserId)
                    WHERE [Id] = @TargetId",
                new
                {
                    Name = trimmedName,
                    Description = trimmedDescription,
                    Latitude = cmd.Latitude,
                    Longitude = cmd.Longitude,
                    Type = cmd.Type.ToString(),
                    IsApproved = cmd.IsApproved,
                    ImageFileName = newImageFileName,
                    SourceSubmittedByUserId = sourceSubmittedByUserId,
                    TargetId = cmd.TargetMarkerId,
                    cancellationToken,
                },
                transaction);

            // Transfer any user reports from source -> target
            await connection.ExecuteAsync(
                "UPDATE [dbo].[MarkerReports] SET [MarkerId] = @TargetId WHERE [MarkerId] = @SourceId",
                new { TargetId = cmd.TargetMarkerId, SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction);

            // Re-point any duplicate dismissals referencing source -> target (skipping self/existing)
            var sourceDismissals = (await connection.QueryAsync<DismissedPairRow>(
                @"
                    SELECT [MarkerIdA], [MarkerIdB]
                    FROM [dbo].[MarkerDuplicateDismissals]
                    WHERE [MarkerIdA] = @SourceId OR [MarkerIdB] = @SourceId",
                new { SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction)).ToList();

            foreach (var row in sourceDismissals)
            {
                var otherId = row.MarkerIdA == cmd.SourceMarkerId ? row.MarkerIdB : row.MarkerIdA;
                if (otherId == cmd.TargetMarkerId) continue;
                var (idA, idB) = DuplicateDetectionEngine.CanonicalPair(cmd.TargetMarkerId, otherId);
                await connection.ExecuteAsync(
                    @"
                        IF NOT EXISTS (
                            SELECT 1 FROM [dbo].[MarkerDuplicateDismissals]
                            WHERE [MarkerIdA] = @IdA AND [MarkerIdB] = @IdB
                        )
                        BEGIN
                            INSERT INTO [dbo].[MarkerDuplicateDismissals] ([MarkerIdA], [MarkerIdB], [CreatedAt])
                            VALUES (@IdA, @IdB, SYSUTCDATETIME())
                        END",
                    new { IdA = idA, IdB = idB, cancellationToken },
                    transaction);
            }

            await connection.ExecuteAsync(
                "DELETE FROM [dbo].[MarkerDuplicateDismissals] WHERE [MarkerIdA] = @SourceId OR [MarkerIdB] = @SourceId",
                new { SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction);

            // Revoke OTPs for BOTH target and source markers (matches moderator edit/approve behavior)
            await authService.RevokeOtpsForMarkerAsync(cmd.TargetMarkerId, transaction);
            await authService.RevokeOtpsForMarkerAsync(cmd.SourceMarkerId, transaction);

            await connection.ExecuteAsync(
                "DELETE FROM [dbo].[Marker] WHERE [Id] = @SourceId",
                new { SourceId = cmd.SourceMarkerId, cancellationToken },
                transaction);

            // Only delete dropped blobs that are no longer referenced by any remaining marker
            foreach (var guid in droppedGuids)
            {
                var forms = new[] { guid.ToString("D"), $"{guid:D}.png", guid.ToString("N") };
                var stillReferenced = await connection.ExecuteScalarAsync<int>(
                    @"
                        SELECT CASE
                            WHEN EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE [FileGuid] IN @Forms)
                              OR EXISTS (SELECT 1 FROM [dbo].[Marker] WHERE [ImageFileName] IN @Forms)
                            THEN 1 ELSE 0
                        END",
                    new { Forms = forms, cancellationToken }, transaction) == 1;

                if (!stillReferenced)
                {
                    safeToDeleteBlobs.Add(guid);
                }
            }

            mergedMarker = await connection.QuerySingleAsync<MarkerDto>(
                @"
                    SELECT [Id]
                        ,COALESCE([Name], '') AS [Name]
                        ,COALESCE([Description], '') AS [Description]
                        ,[Location].[Lat] AS [Latitude]
                        ,[Location].[Long] AS [Longitude]
                        ,[ImageFileName]
                        ,[IsApproved], [ModerationStatus]
                        ,[CreatedTimestamp]
                        ,[Type]
                    FROM [dbo].[Marker]
                    WHERE [Id] = @TargetId",
                new { TargetId = cmd.TargetMarkerId, cancellationToken },
                transaction);

            mergedMarker.Photos = (await connection.QueryAsync<MarkerPhotoDto>(
                @"
                    SELECT [FileGuid], [MarkerId]
                    FROM [dbo].[MarkerPhotos]
                    WHERE [MarkerId] = @TargetId
                      AND [IsApproved] = 1
                    ORDER BY [Id]",
                new { TargetId = cmd.TargetMarkerId, cancellationToken },
                transaction)).ToList();

            await transaction.CommitAsync(cancellationToken);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }

        if (imageStorageService is not null)
        {
            foreach (var guid in safeToDeleteBlobs)
            {
                try
                {
                    await imageStorageService.Delete(guid);
                }
                catch
                {
                    // Best-effort blob cleanup after DB merge succeeds.
                }
            }
        }

        return new MergeMarkersResult
        {
            Status = MergeMarkersStatus.Success,
            MergedMarker = mergedMarker,
            Notifications = notifications,
        };
    }

    public async Task<AddMarkerPhotosResult> AddMarkerPhotosAsync(
        int markerId,
        IReadOnlyList<string>? rawPhotoGuids,
        Guid? submittedByUserId,
        bool isModerator,
        ImageStorageService? imageStorageService = null,
        CancellationToken cancellationToken = default)
    {
        if (rawPhotoGuids is null || rawPhotoGuids.Count == 0)
        {
            return new AddMarkerPhotosResult
            {
                Status = AddMarkerPhotosStatus.InvalidRequest,
                ErrorMessage = "At least one photo GUID is required.",
            };
        }

        var parsedGuids = new List<Guid>();
        var seen = new HashSet<Guid>();
        foreach (var raw in rawPhotoGuids)
        {
            if (!TryParsePhotoGuid(raw, out var parsed) || parsed == Guid.Empty)
            {
                return new AddMarkerPhotosResult
                {
                    Status = AddMarkerPhotosStatus.InvalidRequest,
                    ErrorMessage = "One or more photo GUIDs are invalid.",
                };
            }
            if (seen.Add(parsed))
            {
                parsedGuids.Add(parsed);
            }
        }

        if (parsedGuids.Count > 10)
        {
            return new AddMarkerPhotosResult
            {
                Status = AddMarkerPhotosStatus.InvalidRequest,
                ErrorMessage = "Cannot attach more than 10 photos at once.",
            };
        }

        // Verify every submitted photo blob actually exists in storage before accepting it
        if (imageStorageService is not null)
        {
            foreach (var guid in parsedGuids)
            {
                if (!await imageStorageService.ExistsAsync(guid, cancellationToken))
                {
                    return new AddMarkerPhotosResult
                    {
                        Status = AddMarkerPhotosStatus.InvalidRequest,
                        ErrorMessage = "One or more uploaded photos could not be found. Please re-upload and try again.",
                    };
                }
            }
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var marker = await connection.QuerySingleOrDefaultAsync<MarkerTransitionRow>(
                @"
                    SELECT [IsApproved], [ModerationStatus], [SubmittedByUserId], COALESCE([Name], '') AS [Name], [ImageFileName]
                    FROM [dbo].[Marker] WITH (UPDLOCK, HOLDLOCK)
                    WHERE [Id] = @MarkerId",
                new { MarkerId = markerId, cancellationToken },
                transaction);

            if (marker is null || (!marker.IsApproved && !isModerator))
            {
                await transaction.RollbackAsync(cancellationToken);
                return new AddMarkerPhotosResult
                {
                    Status = AddMarkerPhotosStatus.NotFound,
                    ErrorMessage = "Marker not found.",
                };
            }

            var existingApprovedCount = await connection.ExecuteScalarAsync<int>(
                "SELECT COUNT(1) FROM [dbo].[MarkerPhotos] WHERE [MarkerId] = @MarkerId AND [IsApproved] = 1",
                new { MarkerId = markerId, cancellationToken },
                transaction);

            if (existingApprovedCount + parsedGuids.Count > 10)
            {
                await transaction.RollbackAsync(cancellationToken);
                var remaining = Math.Max(0, 10 - existingApprovedCount);
                return new AddMarkerPhotosResult
                {
                    Status = AddMarkerPhotosStatus.InvalidRequest,
                    ErrorMessage = remaining == 0
                        ? "This marker already has the maximum of 10 photos."
                        : $"This marker can only accept {remaining} more {(remaining == 1 ? "photo" : "photos")}.",
                };
            }

            if (!isModerator)
            {
                var existingPendingCount = await connection.ExecuteScalarAsync<int>(
                    "SELECT COUNT(1) FROM [dbo].[MarkerPhotos] WHERE [MarkerId] = @MarkerId AND [IsApproved] = 0",
                    new { MarkerId = markerId, cancellationToken },
                    transaction);

                if (existingPendingCount + parsedGuids.Count > 20)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return new AddMarkerPhotosResult
                    {
                        Status = AddMarkerPhotosStatus.InvalidRequest,
                        ErrorMessage = "This marker already has too many photos awaiting moderation.",
                    };
                }
            }

            var candidateForms = parsedGuids
                .SelectMany(g => new[] { g.ToString("D"), $"{g:D}.png", g.ToString("N") })
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToArray();

            var alreadyAttached = await connection.ExecuteScalarAsync<int>(
                @"
                    SELECT CASE
                        WHEN EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE [FileGuid] IN @Candidates)
                          OR EXISTS (SELECT 1 FROM [dbo].[Marker] WHERE [ImageFileName] IN @Candidates)
                        THEN 1 ELSE 0
                    END",
                new { Candidates = candidateForms, cancellationToken },
                transaction) == 1;

            if (alreadyAttached)
            {
                await transaction.RollbackAsync(cancellationToken);
                return new AddMarkerPhotosResult
                {
                    Status = AddMarkerPhotosStatus.InvalidRequest,
                    ErrorMessage = "One or more submitted photos are already attached to a marker.",
                };
            }

            foreach (var guid in parsedGuids)
            {
                await connection.ExecuteAsync(
                    @"
                        INSERT INTO [dbo].[MarkerPhotos] ([FileGuid], [MarkerId], [IsApproved], [SubmittedByUserId], [CreatedAtUtc])
                        VALUES (@FileGuid, @MarkerId, @IsApproved, @SubmittedByUserId, SYSUTCDATETIME())",
                    new
                    {
                        FileGuid = guid.ToString("D"),
                        MarkerId = markerId,
                        IsApproved = isModerator,
                        SubmittedByUserId = submittedByUserId,
                        cancellationToken,
                    },
                    transaction);
            }

            if (isModerator && string.IsNullOrWhiteSpace(marker.ImageFileName))
            {
                await connection.ExecuteAsync(
                    "UPDATE [dbo].[Marker] SET [ImageFileName] = @ImageFileName WHERE [Id] = @MarkerId",
                    new
                    {
                        ImageFileName = $"{parsedGuids[0]:D}.png",
                        MarkerId = markerId,
                        cancellationToken,
                    },
                    transaction);
            }

            await transaction.CommitAsync(cancellationToken);

            var notifications = new List<LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage>();
            if (!isModerator)
            {
                notifications.Add(new LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage
                {
                    RecipientUserId = Guid.Empty,
                    Kind = LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage.KindPendingPhotoModerator,
                    MarkerId = markerId,
                    MarkerName = string.IsNullOrWhiteSpace(marker.Name) ? $"Marker #{markerId}" : marker.Name,
                });
            }

            return new AddMarkerPhotosResult
            {
                Status = AddMarkerPhotosStatus.Success,
                ApprovedImmediately = isModerator,
                AddedCount = parsedGuids.Count,
                Notifications = notifications,
            };
        }
        catch (Microsoft.Data.SqlClient.SqlException ex) when (ex.Number == 2601 || ex.Number == 2627)
        {
            await transaction.RollbackAsync(cancellationToken);
            return new AddMarkerPhotosResult
            {
                Status = AddMarkerPhotosStatus.InvalidRequest,
                ErrorMessage = "One or more submitted photos are already attached to a marker.",
            };
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<List<PendingPhotoDto>> GetPendingPhotosAsync(
        int? markerId = null,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return (await connection.QueryAsync<PendingPhotoDto>(
            @"
                SELECT TOP (200)
                    p.[Id],
                    p.[FileGuid],
                    p.[MarkerId],
                    COALESCE(m.[Name], '') AS [MarkerName],
                    m.[ImageFileName] AS [MarkerCoverFileName],
                    CAST(CASE WHEN p.[SubmittedByUserId] IS NOT NULL THEN 1 ELSE 0 END AS BIT) AS [HasSubmitter],
                    NULLIF(u.[DisplayName], '') AS [SubmittedByDisplayName],
                    p.[CreatedAtUtc]
                FROM [dbo].[MarkerPhotos] p
                INNER JOIN [dbo].[Marker] m ON m.[Id] = p.[MarkerId]
                LEFT JOIN [dbo].[Users] u ON u.[Id] = p.[SubmittedByUserId]
                WHERE p.[IsApproved] = 0
                  AND (@MarkerId IS NULL OR p.[MarkerId] = @MarkerId)
                ORDER BY p.[CreatedAtUtc] DESC, p.[Id] DESC",
            new { MarkerId = markerId, cancellationToken })).ToList();
    }

    public async Task<PhotoModerationActionResult> ApprovePendingPhotoAsync(
        int photoId,
        Guid? actorUserId = null,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var row = await connection.QuerySingleOrDefaultAsync<PendingPhotoRow>(
                @"
                    SELECT
                        p.[Id],
                        p.[FileGuid],
                        p.[MarkerId],
                        p.[IsApproved],
                        p.[SubmittedByUserId],
                        COALESCE(m.[Name], '') AS [MarkerName],
                        m.[ImageFileName] AS [MarkerImageFileName]
                    FROM [dbo].[MarkerPhotos] p WITH (UPDLOCK, HOLDLOCK)
                    INNER JOIN [dbo].[Marker] m WITH (UPDLOCK, HOLDLOCK) ON m.[Id] = p.[MarkerId]
                    WHERE p.[Id] = @PhotoId",
                new { PhotoId = photoId, cancellationToken },
                transaction);

            if (row is null)
            {
                await transaction.RollbackAsync(cancellationToken);
                return new PhotoModerationActionResult { Found = false };
            }

            if (row.IsApproved)
            {
                await transaction.CommitAsync(cancellationToken);
                return new PhotoModerationActionResult { Found = true, MarkerId = row.MarkerId };
            }

            var existingApprovedCount = await connection.ExecuteScalarAsync<int>(
                "SELECT COUNT(1) FROM [dbo].[MarkerPhotos] WHERE [MarkerId] = @MarkerId AND [IsApproved] = 1",
                new { MarkerId = row.MarkerId, cancellationToken },
                transaction);

            if (existingApprovedCount >= 10)
            {
                await transaction.RollbackAsync(cancellationToken);
                return new PhotoModerationActionResult
                {
                    Found = true,
                    MarkerId = row.MarkerId,
                    ValidationError = "This marker already has the maximum of 10 photos. Remove an existing photo before approving another.",
                };
            }

            await connection.ExecuteAsync(
                "UPDATE [dbo].[MarkerPhotos] SET [IsApproved] = 1 WHERE [Id] = @PhotoId",
                new { PhotoId = photoId, cancellationToken },
                transaction);

            if (string.IsNullOrWhiteSpace(row.MarkerImageFileName) && TryParsePhotoGuid(row.FileGuid, out var parsedGuid))
            {
                await connection.ExecuteAsync(
                    "UPDATE [dbo].[Marker] SET [ImageFileName] = @ImageFileName WHERE [Id] = @MarkerId",
                    new { ImageFileName = $"{parsedGuid:D}.png", MarkerId = row.MarkerId, cancellationToken },
                    transaction);
            }

            LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? notification = null;
            if (row.SubmittedByUserId.HasValue && row.SubmittedByUserId != actorUserId)
            {
                var markerTitle = string.IsNullOrWhiteSpace(row.MarkerName) ? $"Marker #{row.MarkerId}" : row.MarkerName;
                await SubmissionOutcomeService.RecordOutcomeInTransactionAsync(
                    connection,
                    transaction,
                    userId: row.SubmittedByUserId.Value,
                    originalMarkerId: row.MarkerId,
                    markerName: markerTitle,
                    outcome: "photo_approved",
                    targetMarkerId: row.MarkerId,
                    targetMarkerName: markerTitle);

                notification = new LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage
                {
                    RecipientUserId = row.SubmittedByUserId.Value,
                    Kind = LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage.KindPhotoApproved,
                    MarkerId = row.MarkerId,
                    MarkerName = markerTitle,
                    TargetMarkerId = row.MarkerId,
                    TargetMarkerName = markerTitle,
                };
            }

            await transaction.CommitAsync(cancellationToken);
            return new PhotoModerationActionResult
            {
                Found = true,
                MarkerId = row.MarkerId,
                Notification = notification,
            };
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<PhotoModerationActionResult> RejectPendingPhotoAsync(
        int photoId,
        ImageStorageService? imageStorageService = null,
        string? moderatorNote = null,
        Guid? actorUserId = null,
        CancellationToken cancellationToken = default)
    {
        Guid? blobToDelete = null;
        PendingPhotoRow? row;
        LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? notification = null;

        await using (var connection = GetConnection())
        {
            await connection.OpenAsync(cancellationToken);
            await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

            try
            {
                row = await connection.QuerySingleOrDefaultAsync<PendingPhotoRow>(
                    @"
                        SELECT
                            p.[Id],
                            p.[FileGuid],
                            p.[MarkerId],
                            p.[IsApproved],
                            p.[SubmittedByUserId],
                            COALESCE(m.[Name], '') AS [MarkerName],
                            m.[ImageFileName] AS [MarkerImageFileName]
                        FROM [dbo].[MarkerPhotos] p WITH (UPDLOCK, HOLDLOCK)
                        INNER JOIN [dbo].[Marker] m ON m.[Id] = p.[MarkerId]
                        WHERE p.[Id] = @PhotoId
                          AND p.[IsApproved] = 0",
                    new { PhotoId = photoId, cancellationToken },
                    transaction);

                if (row is null)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return new PhotoModerationActionResult { Found = false };
                }

                await connection.ExecuteAsync(
                    "DELETE FROM [dbo].[MarkerPhotos] WHERE [Id] = @PhotoId",
                    new { PhotoId = photoId, cancellationToken },
                    transaction);

                if (TryParsePhotoGuid(row.FileGuid, out var parsedGuid))
                {
                    var forms = new[] { parsedGuid.ToString("D"), $"{parsedGuid:D}.png", parsedGuid.ToString("N") };
                    var stillReferenced = await connection.ExecuteScalarAsync<int>(
                        @"
                            SELECT CASE
                                WHEN EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE [FileGuid] IN @Forms)
                                  OR EXISTS (SELECT 1 FROM [dbo].[Marker] WHERE [ImageFileName] IN @Forms)
                                THEN 1 ELSE 0
                            END",
                        new { Forms = forms, cancellationToken },
                        transaction) == 1;

                    if (!stillReferenced)
                    {
                        blobToDelete = parsedGuid;
                    }
                }

                var cleanNote = SubmissionOutcomeService.NormalizeModeratorNote(moderatorNote);
                if (row.SubmittedByUserId.HasValue && row.SubmittedByUserId != actorUserId)
                {
                    var markerTitle = string.IsNullOrWhiteSpace(row.MarkerName) ? $"Marker #{row.MarkerId}" : row.MarkerName;
                    await SubmissionOutcomeService.RecordOutcomeInTransactionAsync(
                        connection,
                        transaction,
                        userId: row.SubmittedByUserId.Value,
                        originalMarkerId: row.MarkerId,
                        markerName: markerTitle,
                        outcome: "photo_rejected",
                        targetMarkerId: row.MarkerId,
                        targetMarkerName: markerTitle,
                        moderatorNote: cleanNote);

                    notification = new LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage
                    {
                        RecipientUserId = row.SubmittedByUserId.Value,
                        Kind = LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage.KindPhotoRejected,
                        MarkerId = row.MarkerId,
                        MarkerName = markerTitle,
                        TargetMarkerId = row.MarkerId,
                        TargetMarkerName = markerTitle,
                        ModeratorNote = cleanNote,
                    };
                }

                await transaction.CommitAsync(cancellationToken);
            }
            catch
            {
                await transaction.RollbackAsync(cancellationToken);
                throw;
            }
        }

        if (imageStorageService is not null && blobToDelete.HasValue)
        {
            try
            {
                await imageStorageService.Delete(blobToDelete.Value);
            }
            catch
            {
                // Best-effort blob cleanup after DB reject succeeds.
            }
        }

        return new PhotoModerationActionResult
        {
            Found = true,
            MarkerId = row.MarkerId,
            Notification = notification,
        };
    }

    private static bool TryParsePhotoGuid(string? raw, out Guid parsed)
    {
        parsed = Guid.Empty;
        if (string.IsNullOrWhiteSpace(raw)) return false;
        var trimmed = raw.Trim();
        if (trimmed.EndsWith(".png", StringComparison.OrdinalIgnoreCase))
        {
            trimmed = trimmed[..^4];
        }
        return Guid.TryParse(trimmed, out parsed);
    }
}