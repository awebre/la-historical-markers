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
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Moderation;

public class ModerationService : BaseSqlService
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

    public async Task<bool> SendApprovalEmail(PendingSubmissionDto pending)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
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
        return successful;
    }

    public async Task<ApprovalResultType> ApproveOrReject(bool approved, int markerId, string otp)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var authResult = await authService.GetAuthResult(markerId, otp, transaction);

        if (authResult == AuthResult.Denied)
        {
            transaction.Commit();
            return ApprovalResultType.Unauthenticated;
        }

        connection.Execute(@"
            UPDATE [dbo].[Marker]
            SET IsApproved = @approved
            WHERE [Id] = @markerId",
            new { approved, markerId }, transaction);

        transaction.Commit();
        return approved ? ApprovalResultType.Accepted : ApprovalResultType.Rejected;
    }

    public async Task<ApprovalResultType> ApproveOrRejectAsModeratorAsync(bool approved, int markerId, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            await connection.ExecuteAsync(
                @"
                    UPDATE [dbo].[Marker]
                    SET [IsApproved] = @approved
                    WHERE [Id] = @markerId",
                new { approved, markerId, cancellationToken }, transaction);

            await authService.RevokeOtpsForMarkerAsync(markerId, transaction);
            await transaction.CommitAsync(cancellationToken);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }

        return approved ? ApprovalResultType.Accepted : ApprovalResultType.Rejected;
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

    public async Task<List<MarkerDto>> GetPendingMarkersAsync(CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var markers = (await connection.QueryAsync<MarkerDto>(
            @"
                SELECT [Id]
                    ,COALESCE([Name], '') AS [Name]
                    ,COALESCE([Description], '') AS [Description]
                    ,[Location].[Lat] AS [Latitude]
                    ,[Location].[Long] AS [Longitude]
                    ,[ImageFileName]
                    ,[IsApproved]
                    ,[CreatedTimestamp]
                    ,[Type]
                FROM [dbo].[Marker]
                WHERE [IsApproved] = 0
                ORDER BY [CreatedTimestamp] DESC",
            new { cancellationToken })).ToList();

        if (markers.Count == 0)
        {
            return markers;
        }

        var markerIds = markers.Select(m => m.Id).ToArray();
        var photos = (await connection.QueryAsync<MarkerPhotoDto>(
            @"
                SELECT [FileGuid], [MarkerId]
                FROM [dbo].[MarkerPhotos]
                WHERE [MarkerId] IN @MarkerIds",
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
        var candidateGuids = new HashSet<Guid>();

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var legacyImageFileName = await connection.QuerySingleOrDefaultAsync<string?>(
                "SELECT [ImageFileName] FROM [dbo].[Marker] WHERE [Id] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction);

            var exists = await connection.ExecuteScalarAsync<int>(
                "SELECT COUNT(1) FROM [dbo].[Marker] WHERE [Id] = @MarkerId",
                new { MarkerId = markerId, cancellationToken }, transaction);

            if (exists == 0)
            {
                await transaction.RollbackAsync(cancellationToken);
                return false;
            }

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

            await authService.RevokeOtpsForMarkerAsync(markerId, transaction);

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

        return true;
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
}