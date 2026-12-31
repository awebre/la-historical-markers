using System;
using System.Collections.Generic;
using System.Data;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.FileStorage;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public sealed record AccountDeletionSummary(string DisplayName, int PendingMarkersCount, int PendingPhotosCount,
    int ApprovedMarkersCount, int ApprovedPhotosCount, bool IsSoleActiveAdmin);

public enum AccountDeletionStatus { NotFoundOrInactive, SoleActiveAdminBlocked, Deleted }

public sealed record AccountDeletionResult(AccountDeletionStatus Status, int DeletedPendingMarkersCount = 0,
    int DeletedPendingPhotosCount = 0, int AnonymizedApprovedMarkersCount = 0, int AnonymizedApprovedPhotosCount = 0);

public sealed class AccountDeletionService(IConnectionStringProvider provider, OtpAuthService authService,
    ILogger<AccountDeletionService> logger) : BaseSqlService(provider)
{
    internal sealed record PendingFile(int Id, string? FileName);
    internal sealed record Account(string UserName, bool IsActive);

    public async Task<AccountDeletionSummary?> GetDeletionSummaryAsync(Guid userId, CancellationToken ct)
    {
        await using var db = GetConnection();
        await db.OpenAsync(ct);
        return await db.QuerySingleOrDefaultAsync<AccountDeletionSummary>("""
            SELECT COALESCE(u.DisplayName, '') AS DisplayName,
                markers.PendingMarkersCount, photos.PendingPhotosCount, markers.ApprovedMarkersCount, photos.ApprovedPhotosCount,
                CAST(CASE WHEN EXISTS (SELECT 1 FROM dbo.UserRoles WHERE UserId = @UserId AND Role = 'Admin')
                AND NOT EXISTS (SELECT 1 FROM dbo.UserRoles r JOIN dbo.Users a ON a.Id = r.UserId
                    WHERE r.Role = 'Admin' AND a.IsActive = 1 AND a.Id <> @UserId)
                THEN 1 ELSE 0 END AS bit) AS IsSoleActiveAdmin
            FROM dbo.Users u
            CROSS JOIN (
                SELECT COUNT(CASE WHEN IsApproved = 0 THEN 1 END) AS PendingMarkersCount,
                       COUNT(CASE WHEN IsApproved = 1 THEN 1 END) AS ApprovedMarkersCount
                FROM dbo.Marker WHERE SubmittedByUserId = @UserId
            ) markers
            CROSS JOIN (
                SELECT COUNT(CASE WHEN p.IsApproved = 0 THEN 1 END) AS PendingPhotosCount,
                       COUNT(CASE WHEN p.IsApproved = 1 THEN 1 END) AS ApprovedPhotosCount
                FROM dbo.MarkerPhotos p JOIN dbo.Marker m ON m.Id = p.MarkerId
                WHERE p.SubmittedByUserId = @UserId AND m.IsApproved = 1
            ) photos
            WHERE u.Id = @UserId AND u.IsActive = 1
            """, new { UserId = userId, cancellationToken = ct });
    }

    public async Task<AccountDeletionResult> DeleteAccountAsync(Guid userId, bool deletePendingSubmissions,
        ImageStorageService? imageStorageService, CancellationToken ct)
    {
        var safeToDelete = new List<Guid>();
        var markers = 0;
        var photos = 0;
        var args = new { UserId = userId, cancellationToken = ct };
        await using var db = GetConnection();
        await db.OpenAsync(ct);
        await using var tx = await db.BeginTransactionAsync(IsolationLevel.ReadCommitted, ct);
        var user = await db.QuerySingleOrDefaultAsync<Account>(
            "SELECT UserName, IsActive FROM dbo.Users WHERE Id = @UserId", args, tx);
        if (user is not { IsActive: true })
        {
            await tx.RollbackAsync(ct);
            return new(AccountDeletionStatus.NotFoundOrInactive);
        }

        var isAdmin = await db.ExecuteScalarAsync<int>(
            "SELECT COUNT(*) FROM dbo.UserRoles WHERE UserId = @UserId AND Role = 'Admin'", args, tx);
        if (isAdmin != 0)
        {
            var lockResult = await db.ExecuteScalarAsync<int>("""
                DECLARE @lockResult INT;
                EXEC @lockResult = sp_getapplock
                    @Resource = N'LAHM_AdminAccountDeletion', @LockMode = N'Exclusive',
                    @LockOwner = N'Transaction', @LockTimeout = 10000;
                SELECT @lockResult;
                """, transaction: tx);
            if (lockResult < 0)
                throw new InvalidOperationException($"Admin deletion lock failed ({lockResult}).");

            var others = await db.ExecuteScalarAsync<int>("""
                SELECT COUNT(r.UserId) FROM dbo.UserRoles r JOIN dbo.Users a ON a.Id = r.UserId
                WHERE r.Role = 'Admin' AND a.IsActive = 1 AND a.Id <> @UserId
                """, args, tx);
            if (others == 0)
            {
                await tx.RollbackAsync(ct);
                return new(AccountDeletionStatus.SoleActiveAdminBlocked);
            }
        }

        var approvedMarkers = await db.ExecuteScalarAsync<int>(
            "SELECT COUNT(*) FROM dbo.Marker WHERE SubmittedByUserId = @UserId AND IsApproved = 1", args, tx);
        var approvedPhotos = await db.ExecuteScalarAsync<int>("""
            SELECT COUNT(p.Id) FROM dbo.MarkerPhotos p INNER JOIN dbo.Marker m ON m.Id = p.MarkerId
            WHERE p.SubmittedByUserId = @UserId AND p.IsApproved = 1 AND m.IsApproved = 1
            """, args, tx);
        if (deletePendingSubmissions)
        {
            var candidates = new HashSet<Guid>();
            void Collect(string? name)
            {
                if (name?.EndsWith(".png", StringComparison.OrdinalIgnoreCase) == true)
                    name = name[..^4];
                if (Guid.TryParse(name, out var id)) candidates.Add(id);
            }

            var pending = await db.QueryAsync<PendingFile>("""
                SELECT Id, ImageFileName AS FileName FROM dbo.Marker WITH (UPDLOCK)
                WHERE SubmittedByUserId = @UserId AND IsApproved = 0
                """, args, tx);
            foreach (var marker in pending)
            {
                var key = new { MarkerId = marker.Id, cancellationToken = ct };
                Collect(marker.FileName);
                foreach (var file in await db.QueryAsync<string>(
                    "SELECT FileGuid FROM dbo.MarkerPhotos WHERE MarkerId = @MarkerId", key, tx))
                    Collect(file);
                await authService.RevokeOtpsForMarkerAsync(marker.Id, tx);
                await db.ExecuteAsync("""
                    DELETE FROM dbo.MarkerDuplicateDismissals WHERE MarkerIdA = @MarkerId OR MarkerIdB = @MarkerId;
                    DELETE FROM dbo.MarkerReports WHERE MarkerId = @MarkerId;
                    DELETE FROM dbo.MarkerPhotos WHERE MarkerId = @MarkerId;
                    DELETE FROM dbo.Marker WHERE Id = @MarkerId;
                    """, key, tx);
                markers++;
            }

            var remaining = await db.QueryAsync<PendingFile>("""
                SELECT Id, FileGuid AS FileName FROM dbo.MarkerPhotos WITH (UPDLOCK)
                WHERE SubmittedByUserId = @UserId AND IsApproved = 0
                """, args, tx);
            foreach (var photo in remaining)
            {
                Collect(photo.FileName);
                photos += await db.ExecuteAsync("""
                    DELETE FROM dbo.MarkerPhotos WHERE Id = @Id AND SubmittedByUserId = @UserId AND IsApproved = 0
                    """, new { photo.Id, UserId = userId, cancellationToken = ct }, tx);
            }

            foreach (var id in candidates)
            {
                var referenced = await db.ExecuteScalarAsync<int>("""
                    SELECT CASE WHEN EXISTS (SELECT 1 FROM dbo.MarkerPhotos WHERE FileGuid IN (@Form1, @Form2, @Form3))
                        OR EXISTS (SELECT 1 FROM dbo.Marker WHERE ImageFileName IN (@Form1, @Form2, @Form3))
                        THEN 1 ELSE 0 END
                    """, new { Form1 = id.ToString("D"), Form2 = $"{id:D}.png", Form3 = id.ToString("N"), cancellationToken = ct }, tx);
                if (referenced == 0) safeToDelete.Add(id);
            }
        }

        await db.ExecuteAsync("""
            DELETE FROM dbo.AuthChallenges WHERE UserId = @UserId;
            DELETE FROM dbo.Invites WHERE RedeemedByUserId = @UserId
                OR (TargetUserId IS NULL AND @UserName <> '' AND LOWER(Email) = LOWER(@UserName));
            UPDATE dbo.Invites SET CreatedByUserId = NULL WHERE CreatedByUserId = @UserId;
            UPDATE dbo.MarkerReports SET ResolvedByUserId = NULL WHERE ResolvedByUserId = @UserId;
            UPDATE dbo.UserFeedback SET ReviewedByUserId = NULL WHERE ReviewedByUserId = @UserId;
            UPDATE dbo.MarkerDuplicateDismissals SET DismissedByUserId = NULL WHERE DismissedByUserId = @UserId;
            UPDATE dbo.Marker SET RejectedByUserId = NULL WHERE RejectedByUserId = @UserId;
            UPDATE dbo.Marker SET SubmittedByUserId = NULL WHERE SubmittedByUserId = @UserId;
            UPDATE dbo.MarkerPhotos SET SubmittedByUserId = NULL WHERE SubmittedByUserId = @UserId;
            DELETE FROM dbo.Users WHERE Id = @UserId;
            """, new { UserId = userId, user.UserName, cancellationToken = ct }, tx);
        await tx.CommitAsync(ct);
        await db.CloseAsync();

        if (imageStorageService is not null)
        {
            foreach (var id in safeToDelete)
            {
                try { await imageStorageService.Delete(id); }
                catch (Exception ex) { logger.LogWarning(ex, "Failed to delete orphaned photo {PhotoId}", id); }
            }
        }
        return new(AccountDeletionStatus.Deleted, markers, photos, approvedMarkers, approvedPhotos);
    }
}
