using System;
using System.Collections.Generic;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class SessionService : BaseSqlService
{
    private readonly JwtTokenService jwtTokenService;
    private readonly JwtSettings jwtSettings;

    public SessionService(
        JwtTokenService jwtTokenService,
        JwtSettings jwtSettings,
        IConnectionStringProvider connectionProvider) : base(connectionProvider)
    {
        this.jwtTokenService = jwtTokenService;
        this.jwtSettings = jwtSettings;
    }

    public async Task<AuthTokenResponse> CreateSessionAsync(
        AppUser user,
        IReadOnlyList<string> roles,
        string? deviceLabel = null,
        CancellationToken cancellationToken = default,
        byte[]? credentialId = null,
        DateTimeOffset? passkeyVerifiedAt = null)
    {
        var sessionId = Guid.NewGuid();
        var familyId = sessionId;
        var refreshToken = GenerateOpaqueToken();
        var refreshTokenHash = ComputeSha256Hex(refreshToken);
        var refreshDays = jwtSettings.RefreshTokenDays > 0 ? jwtSettings.RefreshTokenDays : 30;
        var maxLifetimeDays = jwtSettings.MaxSessionLifetimeDays > 0
            ? Math.Max(jwtSettings.MaxSessionLifetimeDays, refreshDays)
            : Math.Max(90, refreshDays);
        var now = DateTimeOffset.UtcNow;
        var absoluteExpiresAt = now.AddDays(maxLifetimeDays);
        var expiresAt = now.AddDays(refreshDays);
        if (expiresAt > absoluteExpiresAt)
        {
            expiresAt = absoluteExpiresAt;
        }

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                INSERT INTO [dbo].[UserSessions] (
                    [Id], [UserId], [RefreshTokenHash], [DeviceLabel],
                    [ExpiresAt], [AbsoluteExpiresAt], [FamilyId], [ReplacedBySessionId],
                    [CredentialId], [RevokedAt], [CreatedAt]
                )
                VALUES (
                    @Id, @UserId, @RefreshTokenHash, @DeviceLabel,
                    @ExpiresAt, @AbsoluteExpiresAt, @FamilyId, NULL,
                    @CredentialId, NULL, SYSUTCDATETIME()
                )",
                new
                {
                    Id = sessionId,
                    UserId = user.Id,
                    RefreshTokenHash = refreshTokenHash,
                    DeviceLabel = Truncate(deviceLabel, 128),
                    ExpiresAt = expiresAt,
                    AbsoluteExpiresAt = absoluteExpiresAt,
                    FamilyId = familyId,
                    CredentialId = credentialId
                },
                cancellationToken: cancellationToken));

        var (accessToken, expiresInSeconds) = jwtTokenService.CreateAccessToken(user, roles, passkeyVerifiedAt);
        return new AuthTokenResponse(
            accessToken,
            refreshToken,
            expiresInSeconds,
            new AuthUserDto(user.Id, user.UserName, user.DisplayName, roles));
    }

    public async Task<AuthTokenResponse?> RotateRefreshTokenAsync(
        string refreshToken,
        CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(refreshToken))
        {
            return null;
        }

        var oldHash = ComputeSha256Hex(refreshToken.Trim());
        var newSessionId = Guid.NewGuid();
        var newRefreshToken = GenerateOpaqueToken();
        var newHash = ComputeSha256Hex(newRefreshToken);
        var refreshDays = jwtSettings.RefreshTokenDays > 0 ? jwtSettings.RefreshTokenDays : 30;
        var now = DateTimeOffset.UtcNow;

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var existing = await connection.QuerySingleOrDefaultAsync<SessionRow>(
                new CommandDefinition(@"
                    SELECT [Id], [UserId], [DeviceLabel], [ExpiresAt], [AbsoluteExpiresAt],
                           [FamilyId], [ReplacedBySessionId], [CredentialId], [RevokedAt]
                    FROM [dbo].[UserSessions] WITH (UPDLOCK, HOLDLOCK)
                    WHERE [RefreshTokenHash] = @Hash",
                    new { Hash = oldHash },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            if (existing is null)
            {
                await transaction.RollbackAsync(cancellationToken);
                return null;
            }

            if (existing.RevokedAt.HasValue)
            {
                // Reuse of an already-rotated token signals possible token theft: revoke the entire family.
                if (existing.ReplacedBySessionId.HasValue)
                {
                    await connection.ExecuteAsync(
                        new CommandDefinition(@"
                            UPDATE [dbo].[UserSessions]
                            SET [RevokedAt] = SYSUTCDATETIME()
                            WHERE [FamilyId] = @FamilyId AND [RevokedAt] IS NULL",
                            new { existing.FamilyId },
                            transaction: transaction,
                            cancellationToken: cancellationToken));
                    await transaction.CommitAsync(cancellationToken);
                }
                else
                {
                    await transaction.RollbackAsync(cancellationToken);
                }

                return null;
            }

            if (existing.ExpiresAt <= now || existing.AbsoluteExpiresAt <= now)
            {
                await connection.ExecuteAsync(
                    new CommandDefinition(@"
                        UPDATE [dbo].[UserSessions]
                        SET [RevokedAt] = SYSUTCDATETIME()
                        WHERE [Id] = @Id AND [RevokedAt] IS NULL",
                        new { existing.Id },
                        transaction: transaction,
                        cancellationToken: cancellationToken));
                await transaction.CommitAsync(cancellationToken);
                return null;
            }

            var user = await connection.QuerySingleOrDefaultAsync<AppUser>(
                new CommandDefinition(@"
                    SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                    FROM [dbo].[Users]
                    WHERE [Id] = @UserId AND [IsActive] = 1",
                    new { existing.UserId },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            if (user is null)
            {
                await connection.ExecuteAsync(
                    new CommandDefinition(@"
                        UPDATE [dbo].[UserSessions]
                        SET [RevokedAt] = SYSUTCDATETIME()
                        WHERE [UserId] = @UserId AND [RevokedAt] IS NULL",
                        new { existing.UserId },
                        transaction: transaction,
                        cancellationToken: cancellationToken));
                await transaction.CommitAsync(cancellationToken);
                return null;
            }

            var roles = (await connection.QueryAsync<string>(
                new CommandDefinition("SELECT [Role] FROM [dbo].[UserRoles] WHERE [UserId] = @UserId ORDER BY [Role]",
                    new { UserId = user.Id },
                    transaction: transaction,
                    cancellationToken: cancellationToken))).ToList();

            var slidingExpiresAt = now.AddDays(refreshDays);
            var newExpiresAt = slidingExpiresAt < existing.AbsoluteExpiresAt
                ? slidingExpiresAt
                : existing.AbsoluteExpiresAt;

            await connection.ExecuteAsync(
                new CommandDefinition(@"
                    INSERT INTO [dbo].[UserSessions] (
                        [Id], [UserId], [RefreshTokenHash], [DeviceLabel],
                        [ExpiresAt], [AbsoluteExpiresAt], [FamilyId], [ReplacedBySessionId],
                        [CredentialId], [RevokedAt], [CreatedAt]
                    )
                    VALUES (
                        @Id, @UserId, @RefreshTokenHash, @DeviceLabel,
                        @ExpiresAt, @AbsoluteExpiresAt, @FamilyId, NULL,
                        @CredentialId, NULL, SYSUTCDATETIME()
                    );

                    UPDATE [dbo].[UserSessions]
                    SET [RevokedAt] = SYSUTCDATETIME(),
                        [ReplacedBySessionId] = @Id
                    WHERE [Id] = @OldId AND [RevokedAt] IS NULL;",
                    new
                    {
                        Id = newSessionId,
                        OldId = existing.Id,
                        UserId = user.Id,
                        RefreshTokenHash = newHash,
                        existing.DeviceLabel,
                        ExpiresAt = newExpiresAt,
                        existing.AbsoluteExpiresAt,
                        existing.FamilyId,
                        existing.CredentialId
                    },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            await transaction.CommitAsync(cancellationToken);

            var (accessToken, expiresInSeconds) = jwtTokenService.CreateAccessToken(user, roles);
            return new AuthTokenResponse(
                accessToken,
                newRefreshToken,
                expiresInSeconds,
                new AuthUserDto(user.Id, user.UserName, user.DisplayName, roles));
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task RevokeRefreshTokenAsync(string refreshToken, CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(refreshToken))
        {
            return;
        }

        var hash = ComputeSha256Hex(refreshToken.Trim());
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                UPDATE [dbo].[UserSessions]
                SET [RevokedAt] = SYSUTCDATETIME()
                WHERE [RefreshTokenHash] = @Hash AND [RevokedAt] IS NULL",
                new { Hash = hash },
                cancellationToken: cancellationToken));
    }

    public async Task<int> RevokeSessionsForCredentialAsync(
        Guid userId,
        byte[] credentialId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.ExecuteAsync(
            new CommandDefinition(@"
                UPDATE [dbo].[UserSessions]
                SET [RevokedAt] = SYSUTCDATETIME()
                WHERE [UserId] = @UserId
                  AND [CredentialId] = @CredentialId
                  AND [RevokedAt] IS NULL",
                new { UserId = userId, CredentialId = credentialId },
                cancellationToken: cancellationToken));
    }

    public async Task<int> RevokeAllSessionsForUserAsync(
        Guid userId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var revoked = await connection.ExecuteAsync(
                new CommandDefinition(@"
                    UPDATE [dbo].[UserSessions]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE [UserId] = @UserId AND [RevokedAt] IS NULL;

                    UPDATE [dbo].[Invites]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE [TargetUserId] = @UserId
                      AND [UsedAt] IS NULL
                      AND [RevokedAt] IS NULL;",
                    new { UserId = userId },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            await transaction.CommitAsync(cancellationToken);
            return revoked;
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<IReadOnlyList<SessionSummaryDto>> ListActiveSessionsForUserAsync(
        Guid userId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<SessionSummaryDto>(
            new CommandDefinition(@"
                SELECT [Id], [DeviceLabel], [CreatedAt], [ExpiresAt], [AbsoluteExpiresAt]
                FROM [dbo].[UserSessions]
                WHERE [UserId] = @UserId
                  AND [RevokedAt] IS NULL
                  AND [ExpiresAt] > SYSUTCDATETIME()
                  AND [AbsoluteExpiresAt] > SYSUTCDATETIME()
                ORDER BY [CreatedAt] DESC",
                new { UserId = userId },
                cancellationToken: cancellationToken));

        return rows.ToList();
    }

    public static string GenerateOpaqueToken()
    {
        var bytes = RandomNumberGenerator.GetBytes(32);
        return PasskeyOriginValidator.Base64UrlEncode(bytes);
    }

    public static string ComputeSha256Hex(string input)
    {
        var hash = SHA256.HashData(Encoding.UTF8.GetBytes(input));
        return Convert.ToHexString(hash);
    }

    private static string? Truncate(string? value, int maxLen)
    {
        if (string.IsNullOrWhiteSpace(value)) return null;
        var trimmed = value.Trim();
        return trimmed.Length <= maxLen ? trimmed : trimmed[..maxLen];
    }

    private sealed class SessionRow
    {
        public Guid Id { get; set; }
        public Guid UserId { get; set; }
        public string? DeviceLabel { get; set; }
        public DateTimeOffset ExpiresAt { get; set; }
        public DateTimeOffset AbsoluteExpiresAt { get; set; }
        public Guid FamilyId { get; set; }
        public Guid? ReplacedBySessionId { get; set; }
        public byte[]? CredentialId { get; set; }
        public DateTimeOffset? RevokedAt { get; set; }
    }
}
