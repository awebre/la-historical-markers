using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;

namespace LaHistoricalMarkers.Core.Features.Notifications;

public sealed class PushTokenService : BaseSqlService
{
    public const int MaxTokenLength = 512;
    public const int MaxDeviceLabelLength = 128;

    public PushTokenService(IConnectionStringProvider connectionProvider) : base(connectionProvider)
    {
    }

    public async Task<PushTokenStatusResponse> UpsertTokenAsync(
        Guid userId,
        RegisterPushTokenRequest request,
        CancellationToken cancellationToken = default)
    {
        var token = (request.Token ?? string.Empty).Trim();
        if (string.IsNullOrWhiteSpace(token) || token.Length > MaxTokenLength)
        {
            throw new ArgumentException($"Push token must be between 1 and {MaxTokenLength} characters.");
        }

        var platform = (request.Platform ?? string.Empty).Trim().ToLowerInvariant();
        if (platform is not ("ios" or "android"))
        {
            throw new ArgumentException("Platform must be either 'ios' or 'android'.");
        }

        var deviceLabel = string.IsNullOrWhiteSpace(request.DeviceLabel)
            ? null
            : request.DeviceLabel.Trim();
        if (deviceLabel is not null && deviceLabel.Length > MaxDeviceLabelLength)
        {
            deviceLabel = deviceLabel[..MaxDeviceLabelLength];
        }

        var notifyPending = request.NotifyPendingMarkers ?? true;
        var notifyReports = request.NotifyReports ?? true;
        var notifyFeedback = request.NotifyFeedback ?? true;
        var notifySubmissionUpdates = request.NotifySubmissionUpdates ?? true;

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var updated = await connection.ExecuteAsync(
                @"
                UPDATE [dbo].[DevicePushTokens]
                SET [UserId] = @userId,
                    [Platform] = @platform,
                    [DeviceLabel] = COALESCE(@deviceLabel, [DeviceLabel]),
                    [NotifyPendingMarkers] = @notifyPending,
                    [NotifyReports] = @notifyReports,
                    [NotifyFeedback] = @notifyFeedback,
                    [NotifySubmissionUpdates] = @notifySubmissionUpdates,
                    [UpdatedAt] = SYSUTCDATETIME()
                WHERE [Token] = @token",
                new
                {
                    token,
                    userId,
                    platform,
                    deviceLabel,
                    notifyPending,
                    notifyReports,
                    notifyFeedback,
                    notifySubmissionUpdates
                },
                transaction);

            if (updated == 0)
            {
                await connection.ExecuteAsync(
                    @"
                    INSERT INTO [dbo].[DevicePushTokens]
                        ([Token], [UserId], [Platform], [DeviceLabel], [NotifyPendingMarkers], [NotifyReports], [NotifyFeedback], [NotifySubmissionUpdates])
                    VALUES
                        (@token, @userId, @platform, @deviceLabel, @notifyPending, @notifyReports, @notifyFeedback, @notifySubmissionUpdates)",
                    new
                    {
                        token,
                        userId,
                        platform,
                        deviceLabel,
                        notifyPending,
                        notifyReports,
                        notifyFeedback,
                        notifySubmissionUpdates
                    },
                    transaction);
            }

            await transaction.CommitAsync(cancellationToken);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }

        return new PushTokenStatusResponse
        {
            Registered = true,
            NotifyPendingMarkers = notifyPending,
            NotifyReports = notifyReports,
            NotifyFeedback = notifyFeedback,
            NotifySubmissionUpdates = notifySubmissionUpdates
        };
    }

    public async Task<PushTokenStatusResponse> GetTokenStatusAsync(
        Guid userId,
        string token,
        CancellationToken cancellationToken = default)
    {
        var clean = (token ?? string.Empty).Trim();
        if (string.IsNullOrWhiteSpace(clean) || clean.Length > MaxTokenLength)
        {
            return new PushTokenStatusResponse { Registered = false };
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        var row = await connection.QuerySingleOrDefaultAsync<PushTokenRow>(
            @"
            SELECT [NotifyPendingMarkers], [NotifyReports], [NotifyFeedback], [NotifySubmissionUpdates]
            FROM [dbo].[DevicePushTokens]
            WHERE [Token] = @token AND [UserId] = @userId",
            new { token = clean, userId });

        if (row is null)
        {
            return new PushTokenStatusResponse { Registered = false };
        }

        return new PushTokenStatusResponse
        {
            Registered = true,
            NotifyPendingMarkers = row.NotifyPendingMarkers,
            NotifyReports = row.NotifyReports,
            NotifyFeedback = row.NotifyFeedback,
            NotifySubmissionUpdates = row.NotifySubmissionUpdates
        };
    }

    public async Task<bool> DeleteTokenAsync(
        Guid userId,
        string token,
        CancellationToken cancellationToken = default)
    {
        var clean = (token ?? string.Empty).Trim();
        if (string.IsNullOrWhiteSpace(clean) || clean.Length > MaxTokenLength)
        {
            return false;
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        var affected = await connection.ExecuteAsync(
            @"
            DELETE FROM [dbo].[DevicePushTokens]
            WHERE [Token] = @token AND [UserId] = @userId",
            new { token = clean, userId });

        return affected > 0;
    }

    public async Task DeleteTokenByValueAsync(
        string token,
        CancellationToken cancellationToken = default)
    {
        var clean = (token ?? string.Empty).Trim();
        if (string.IsNullOrWhiteSpace(clean) || clean.Length > MaxTokenLength)
        {
            return;
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await connection.ExecuteAsync(
            @"DELETE FROM [dbo].[DevicePushTokens] WHERE [Token] = @token",
            new { token = clean });
    }

    public async Task<List<string>> GetActiveModeratorTokensAsync(
        ModeratorNotificationKind kind,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        IEnumerable<string> tokens = kind switch
        {
            ModeratorNotificationKind.PendingMarker => await connection.QueryAsync<string>(
                @"
                SELECT DISTINCT t.[Token]
                FROM [dbo].[DevicePushTokens] t
                INNER JOIN [dbo].[Users] u ON u.[Id] = t.[UserId]
                WHERE u.[IsActive] = 1
                  AND t.[NotifyPendingMarkers] = 1
                  AND EXISTS (
                      SELECT 1
                      FROM [dbo].[UserRoles] r
                      WHERE r.[UserId] = u.[Id]
                        AND r.[Role] IN ('Admin', 'Moderator')
                  )"),
            ModeratorNotificationKind.UserReport => await connection.QueryAsync<string>(
                @"
                SELECT DISTINCT t.[Token]
                FROM [dbo].[DevicePushTokens] t
                INNER JOIN [dbo].[Users] u ON u.[Id] = t.[UserId]
                WHERE u.[IsActive] = 1
                  AND t.[NotifyReports] = 1
                  AND EXISTS (
                      SELECT 1
                      FROM [dbo].[UserRoles] r
                      WHERE r.[UserId] = u.[Id]
                        AND r.[Role] IN ('Admin', 'Moderator')
                  )"),
            ModeratorNotificationKind.UserFeedback => await connection.QueryAsync<string>(
                @"
                SELECT DISTINCT t.[Token]
                FROM [dbo].[DevicePushTokens] t
                INNER JOIN [dbo].[Users] u ON u.[Id] = t.[UserId]
                WHERE u.[IsActive] = 1
                  AND t.[NotifyFeedback] = 1
                  AND EXISTS (
                      SELECT 1
                      FROM [dbo].[UserRoles] r
                      WHERE r.[UserId] = u.[Id]
                        AND r.[Role] IN ('Admin', 'Moderator')
                  )"),
            // Admins cannot opt out, so this ignores the Notify* preferences.
            ModeratorNotificationKind.SecurityAlert => await connection.QueryAsync<string>(
                @"
                SELECT DISTINCT t.[Token]
                FROM [dbo].[DevicePushTokens] t
                INNER JOIN [dbo].[Users] u ON u.[Id] = t.[UserId]
                WHERE u.[IsActive] = 1
                  AND EXISTS (
                      SELECT 1
                      FROM [dbo].[UserRoles] r
                      WHERE r.[UserId] = u.[Id]
                        AND r.[Role] = 'Admin'
                  )"),
            _ => throw new ArgumentOutOfRangeException(nameof(kind))
        };

        return tokens.Where(t => !string.IsNullOrWhiteSpace(t)).ToList();
    }

    public async Task<List<string>> GetActiveUserSubmissionTokensAsync(
        Guid userId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var tokens = await connection.QueryAsync<string>(
            @"
            SELECT DISTINCT t.[Token]
            FROM [dbo].[DevicePushTokens] t
            INNER JOIN [dbo].[Users] u ON u.[Id] = t.[UserId]
            WHERE t.[UserId] = @userId
              AND u.[IsActive] = 1
              AND t.[NotifySubmissionUpdates] = 1",
            new { userId });

        return tokens.Where(t => !string.IsNullOrWhiteSpace(t)).ToList();
    }

    internal sealed class PushTokenRow
    {
        public bool NotifyPendingMarkers { get; set; }
        public bool NotifyReports { get; set; }
        public bool NotifyFeedback { get; set; }
        public bool NotifySubmissionUpdates { get; set; }
    }
}
