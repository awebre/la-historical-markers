using System;
using System.Collections.Generic;
using System.Data;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using Microsoft.AspNetCore.Identity;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class DapperUserStore : BaseSqlService, IUserStore<AppUser>, IUserPasskeyStore<AppUser>
{
    public DapperUserStore(IConnectionStringProvider connectionProvider) : base(connectionProvider)
    {
    }

    public void Dispose()
    {
    }

    public Task<string> GetUserIdAsync(AppUser user, CancellationToken cancellationToken)
        => Task.FromResult(user.Id.ToString());

    public Task<string?> GetUserNameAsync(AppUser user, CancellationToken cancellationToken)
        => Task.FromResult<string?>(user.UserName);

    public Task SetUserNameAsync(AppUser user, string? userName, CancellationToken cancellationToken)
    {
        user.UserName = userName?.Trim() ?? string.Empty;
        return Task.CompletedTask;
    }

    public Task<string?> GetNormalizedUserNameAsync(AppUser user, CancellationToken cancellationToken)
        => Task.FromResult<string?>(user.UserName?.Trim().ToUpperInvariant());

    public Task SetNormalizedUserNameAsync(AppUser user, string? normalizedName, CancellationToken cancellationToken)
        => Task.CompletedTask;

    public async Task<IdentityResult> CreateAsync(AppUser user, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        try
        {
            await connection.ExecuteAsync(
                new CommandDefinition(@"
                    INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                    VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                    user,
                    cancellationToken: cancellationToken));

            return IdentityResult.Success;
        }
        catch (SqlException ex) when (ex.Number is 2627 or 2601)
        {
            return IdentityResult.Failed(new IdentityError
            {
                Code = "DuplicateUserName",
                Description = $"Username '{user.UserName}' is already taken."
            });
        }
    }

    public async Task<IdentityResult> UpdateAsync(AppUser user, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                UPDATE [dbo].[Users]
                SET [UserName] = @UserName,
                    [DisplayName] = @DisplayName,
                    [SecurityStamp] = @SecurityStamp,
                    [IsActive] = @IsActive
                WHERE [Id] = @Id",
                user,
                cancellationToken: cancellationToken));

        return IdentityResult.Success;
    }

    public async Task<IdentityResult> DeleteAsync(AppUser user, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition("DELETE FROM [dbo].[Users] WHERE [Id] = @Id",
                new { user.Id },
                cancellationToken: cancellationToken));

        return IdentityResult.Success;
    }

    public async Task<AppUser?> FindByIdAsync(string userId, CancellationToken cancellationToken)
    {
        if (!Guid.TryParse(userId, out var id))
        {
            return null;
        }

        return await FindByGuidAsync(id, cancellationToken);
    }

    public async Task<AppUser?> FindByGuidAsync(Guid id, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<AppUser>(
            new CommandDefinition(@"
                SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                FROM [dbo].[Users]
                WHERE [Id] = @Id",
                new { Id = id },
                cancellationToken: cancellationToken));
    }

    public async Task<AppUser?> FindByNameAsync(string normalizedUserName, CancellationToken cancellationToken)
    {
        if (string.IsNullOrWhiteSpace(normalizedUserName))
        {
            return null;
        }

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<AppUser>(
            new CommandDefinition(@"
                SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                FROM [dbo].[Users]
                WHERE [UserName] = @UserName",
                new { UserName = normalizedUserName.Trim() },
                cancellationToken: cancellationToken));
    }

    public async Task AddOrUpdatePasskeyAsync(AppUser user, UserPasskeyInfo passkey, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await UpsertPasskeyAsync(connection, null, user.Id, passkey, cancellationToken);
    }

    public static async Task UpsertPasskeyAsync(
        IDbConnection connection,
        IDbTransaction? transaction,
        Guid userId,
        UserPasskeyInfo passkey,
        CancellationToken cancellationToken)
    {
        var transports = passkey.Transports is { Length: > 0 }
            ? string.Join(",", passkey.Transports)
            : null;

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                IF EXISTS (SELECT 1 FROM [dbo].[UserPasskeys] WHERE [CredentialId] = @CredentialId)
                BEGIN
                    UPDATE [dbo].[UserPasskeys]
                    SET [PublicKey] = @PublicKey,
                        [SignCount] = @SignCount,
                        [Transports] = COALESCE(@Transports, [Transports]),
                        [IsUserVerified] = @IsUserVerified,
                        [IsBackupEligible] = @IsBackupEligible,
                        [IsBackedUp] = @IsBackedUp,
                        [AttestationObject] = @AttestationObject,
                        [ClientDataJson] = @ClientDataJson,
                        [Name] = COALESCE(@Name, [Name]),
                        [LastUsedAt] = SYSUTCDATETIME()
                    WHERE [CredentialId] = @CredentialId AND [UserId] = @UserId;
                END
                ELSE
                BEGIN
                    INSERT INTO [dbo].[UserPasskeys] (
                        [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                        [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                        [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                    )
                    VALUES (
                        @CredentialId, @UserId, @PublicKey, @SignCount, @Transports,
                        @IsUserVerified, @IsBackupEligible, @IsBackedUp,
                        @AttestationObject, @ClientDataJson, @Name, @CreatedAt, NULL
                    );
                END",
                new
                {
                    passkey.CredentialId,
                    UserId = userId,
                    passkey.PublicKey,
                    SignCount = (long)passkey.SignCount,
                    Transports = transports,
                    passkey.IsUserVerified,
                    passkey.IsBackupEligible,
                    passkey.IsBackedUp,
                    passkey.AttestationObject,
                    passkey.ClientDataJson,
                    passkey.Name,
                    CreatedAt = passkey.CreatedAt == default ? DateTimeOffset.UtcNow : passkey.CreatedAt
                },
                transaction: transaction,
                cancellationToken: cancellationToken));
    }

    private static async Task InsertPasskeyOnlyAsync(
        IDbConnection connection,
        IDbTransaction transaction,
        Guid userId,
        UserPasskeyInfo passkey,
        CancellationToken cancellationToken)
    {
        var transports = passkey.Transports is { Length: > 0 }
            ? string.Join(",", passkey.Transports)
            : null;
        var truncatedName = string.IsNullOrWhiteSpace(passkey.Name)
            ? null
            : (passkey.Name.Trim().Length <= 128 ? passkey.Name.Trim() : passkey.Name.Trim()[..128]);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                INSERT INTO [dbo].[UserPasskeys] (
                    [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                    [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                    [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                )
                VALUES (
                    @CredentialId, @UserId, @PublicKey, @SignCount, @Transports,
                    @IsUserVerified, @IsBackupEligible, @IsBackedUp,
                    @AttestationObject, @ClientDataJson, @Name, @CreatedAt, NULL
                )",
                new
                {
                    passkey.CredentialId,
                    UserId = userId,
                    passkey.PublicKey,
                    SignCount = (long)passkey.SignCount,
                    Transports = transports,
                    passkey.IsUserVerified,
                    passkey.IsBackupEligible,
                    passkey.IsBackedUp,
                    passkey.AttestationObject,
                    passkey.ClientDataJson,
                    Name = truncatedName,
                    CreatedAt = passkey.CreatedAt == default ? DateTimeOffset.UtcNow : passkey.CreatedAt
                },
                transaction: transaction,
                cancellationToken: cancellationToken));
    }

    public async Task<IList<UserPasskeyInfo>> GetPasskeysAsync(AppUser user, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<PasskeyRow>(
            new CommandDefinition(@"
                SELECT [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                       [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                       [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId
                ORDER BY [CreatedAt] DESC",
                new { UserId = user.Id },
                cancellationToken: cancellationToken));

        return rows.Select(MapToUserPasskeyInfo).ToList();
    }

    public async Task<AppUser?> FindByPasskeyIdAsync(byte[] credentialId, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<AppUser>(
            new CommandDefinition(@"
                SELECT u.[Id], u.[UserName], u.[DisplayName], u.[SecurityStamp], u.[IsActive], u.[CreatedAt]
                FROM [dbo].[Users] u
                INNER JOIN [dbo].[UserPasskeys] p ON p.[UserId] = u.[Id]
                WHERE p.[CredentialId] = @CredentialId",
                new { CredentialId = credentialId },
                cancellationToken: cancellationToken));
    }

    public async Task<UserPasskeyInfo?> FindPasskeyAsync(AppUser user, byte[] credentialId, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var row = await connection.QuerySingleOrDefaultAsync<PasskeyRow>(
            new CommandDefinition(@"
                SELECT [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                       [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                       [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId",
                new { UserId = user.Id, CredentialId = credentialId },
                cancellationToken: cancellationToken));

        return row is null ? null : MapToUserPasskeyInfo(row);
    }

    public async Task RemovePasskeyAsync(AppUser user, byte[] credentialId, CancellationToken cancellationToken)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                DELETE FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId",
                new { UserId = user.Id, CredentialId = credentialId },
                cancellationToken: cancellationToken));
    }

    public async Task<bool> DeletePasskeyForUserAsync(Guid userId, byte[] credentialId, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            new CommandDefinition(@"
                DELETE FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId",
                new { UserId = userId, CredentialId = credentialId },
                cancellationToken: cancellationToken));

        return affected > 0;
    }

    public async Task<DeletePasskeyOutcome> DeletePasskeyIfNotLastAsync(
        Guid userId,
        byte[] credentialId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var totalCount = await connection.ExecuteScalarAsync<int>(
                new CommandDefinition(@"
                    SELECT COUNT(1)
                    FROM [dbo].[UserPasskeys] WITH (UPDLOCK, HOLDLOCK)
                    WHERE [UserId] = @UserId",
                    new { UserId = userId },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            var exists = await connection.ExecuteScalarAsync<int>(
                new CommandDefinition(@"
                    SELECT COUNT(1)
                    FROM [dbo].[UserPasskeys]
                    WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId",
                    new { UserId = userId, CredentialId = credentialId },
                    transaction: transaction,
                    cancellationToken: cancellationToken)) > 0;

            if (!exists)
            {
                await transaction.RollbackAsync(cancellationToken);
                return DeletePasskeyOutcome.NotFound;
            }

            if (totalCount <= 1)
            {
                await transaction.RollbackAsync(cancellationToken);
                return DeletePasskeyOutcome.LastPasskey;
            }

            // Atomically delete the passkey, revoke sessions created by it, and revoke open device-link codes (Low 1 & 2).
            await connection.ExecuteAsync(
                new CommandDefinition(@"
                    DELETE FROM [dbo].[UserPasskeys]
                    WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId;

                    UPDATE [dbo].[UserSessions]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE [UserId] = @UserId
                      AND [CredentialId] = @CredentialId
                      AND [RevokedAt] IS NULL;

                    UPDATE [dbo].[Invites]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE [TargetUserId] = @UserId
                      AND [UsedAt] IS NULL
                      AND [RevokedAt] IS NULL;",
                    new { UserId = userId, CredentialId = credentialId },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            await transaction.CommitAsync(cancellationToken);
            return DeletePasskeyOutcome.Deleted;
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<bool> DeactivateUserAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var affected = await connection.ExecuteAsync(
                new CommandDefinition(@"
                    UPDATE [dbo].[Users]
                    SET [IsActive] = 0,
                        [SecurityStamp] = @SecurityStamp
                    WHERE [Id] = @UserId",
                    new { UserId = userId, SecurityStamp = Guid.NewGuid().ToString("N") },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            if (affected == 0)
            {
                await transaction.RollbackAsync(cancellationToken);
                return false;
            }

            await connection.ExecuteAsync(
                new CommandDefinition(@"
                    UPDATE [dbo].[UserSessions]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE [UserId] = @UserId AND [RevokedAt] IS NULL;

                    UPDATE [dbo].[Invites]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE ([CreatedByUserId] = @UserId OR [TargetUserId] = @UserId)
                      AND [UsedAt] IS NULL
                      AND [RevokedAt] IS NULL;",
                    new { UserId = userId },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            await transaction.CommitAsync(cancellationToken);
            return true;
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<int> CountPasskeysAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.ExecuteScalarAsync<int>(
            new CommandDefinition("SELECT COUNT(1) FROM [dbo].[UserPasskeys] WHERE [UserId] = @UserId",
                new { UserId = userId },
                cancellationToken: cancellationToken));
    }

    public async Task<IReadOnlyList<PasskeySummaryDto>> GetPasskeySummariesAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<PasskeyRow>(
            new CommandDefinition(@"
                SELECT [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                       [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                       [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId
                ORDER BY [CreatedAt] DESC",
                new { UserId = userId },
                cancellationToken: cancellationToken));

        return rows.Select(r => new PasskeySummaryDto(
            PasskeyOriginValidator.Base64UrlEncode(r.CredentialId),
            r.Name,
            r.CreatedAt,
            r.LastUsedAt,
            r.IsBackedUp,
            SplitTransports(r.Transports))).ToList();
    }

    public async Task UpdatePasskeyUsageAsync(
        byte[] credentialId,
        uint signCount,
        bool isUserVerified,
        bool isBackedUp,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                UPDATE [dbo].[UserPasskeys]
                SET [SignCount] = CASE
                        WHEN @SignCount > [SignCount] THEN @SignCount
                        ELSE [SignCount]
                    END,
                    [IsUserVerified] = @IsUserVerified,
                    [IsBackedUp] = @IsBackedUp,
                    [LastUsedAt] = SYSUTCDATETIME()
                WHERE [CredentialId] = @CredentialId",
                new
                {
                    CredentialId = credentialId,
                    SignCount = (long)signCount,
                    IsUserVerified = isUserVerified,
                    IsBackedUp = isBackedUp
                },
                cancellationToken: cancellationToken));
    }

    public async Task<IReadOnlyList<string>> GetRolesAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var roles = await connection.QueryAsync<string>(
            new CommandDefinition(@"
                SELECT [Role]
                FROM [dbo].[UserRoles]
                WHERE [UserId] = @UserId
                ORDER BY [Role]",
                new { UserId = userId },
                cancellationToken: cancellationToken));

        return roles.ToList();
    }

    public async Task<bool> HasActiveRoleAsync(
        Guid userId,
        IReadOnlyCollection<string> allowedRoles,
        CancellationToken cancellationToken = default)
    {
        if (allowedRoles.Count == 0)
        {
            return false;
        }

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.ExecuteScalarAsync<int>(
            new CommandDefinition(@"
                SELECT CASE WHEN EXISTS (
                    SELECT 1
                    FROM [dbo].[Users] u
                    INNER JOIN [dbo].[UserRoles] r ON r.[UserId] = u.[Id]
                    WHERE u.[Id] = @UserId
                      AND u.[IsActive] = 1
                      AND r.[Role] IN @Roles
                ) THEN 1 ELSE 0 END",
                new { UserId = userId, Roles = allowedRoles },
                cancellationToken: cancellationToken)) == 1;
    }

    public async Task AddRoleAsync(Guid userId, string role, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                IF NOT EXISTS (SELECT 1 FROM [dbo].[UserRoles] WHERE [UserId] = @UserId AND [Role] = @Role)
                BEGIN
                    INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);
                END",
                new { UserId = userId, Role = role },
                cancellationToken: cancellationToken));
    }

    public async Task<(bool Success, string? Error, AppUser? User, IReadOnlyList<string> Roles)> CompletePasskeyRegistrationAsync(
        AuthChallengeRecord challenge,
        UserPasskeyInfo passkey,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            AppUser user;

            if (challenge.InviteId.HasValue)
            {
                var invite = await connection.QuerySingleOrDefaultAsync<InviteRecord>(
                    new CommandDefinition(@"
                        UPDATE [dbo].[Invites]
                        SET [UsedAt] = SYSUTCDATETIME()
                        OUTPUT INSERTED.[Id], INSERTED.[Email], INSERTED.[TargetRole], INSERTED.[TargetUserId],
                               INSERTED.[CreatedByUserId], INSERTED.[CodeHash],
                               INSERTED.[ResendCount], INSERTED.[SentAt], INSERTED.[ExpiresAt],
                               INSERTED.[UsedAt], INSERTED.[RevokedAt], INSERTED.[CreatedAt]
                        WHERE [Id] = @InviteId
                          AND [UsedAt] IS NULL
                          AND [RevokedAt] IS NULL
                          AND [ExpiresAt] IS NOT NULL
                          AND [ExpiresAt] > SYSUTCDATETIME()",
                        new { InviteId = challenge.InviteId.Value },
                        transaction: transaction,
                        cancellationToken: cancellationToken));

                if (invite is null)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Invite code is no longer valid or has already been used.", null, Array.Empty<string>());
                }

                if (invite.TargetUserId.HasValue)
                {
                    var existing = await connection.QuerySingleOrDefaultAsync<AppUser>(
                        new CommandDefinition(@"
                            SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                            FROM [dbo].[Users]
                            WHERE [Id] = @Id AND [IsActive] = 1",
                            new { Id = invite.TargetUserId.Value },
                            transaction: transaction,
                            cancellationToken: cancellationToken));

                    if (existing is null)
                    {
                        await transaction.RollbackAsync(cancellationToken);
                        return (false, "Target user account is inactive or missing.", null, Array.Empty<string>());
                    }

                    user = existing;
                }
                else
                {
                    var userId = challenge.UserId ?? Guid.NewGuid();
                    var userName = (challenge.UserName ?? invite.Email).Trim();
                    var displayName = string.IsNullOrWhiteSpace(challenge.DisplayName) ? userName : challenge.DisplayName.Trim();

                    user = new AppUser
                    {
                        Id = userId,
                        UserName = userName,
                        DisplayName = displayName,
                        SecurityStamp = Guid.NewGuid().ToString("N"),
                        IsActive = true,
                        CreatedAt = DateTimeOffset.UtcNow
                    };

                    try
                    {
                        await connection.ExecuteAsync(
                            new CommandDefinition(@"
                                INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                                VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                                user,
                                transaction: transaction,
                                cancellationToken: cancellationToken));
                    }
                    catch (SqlException ex) when (ex.Number is 2627 or 2601)
                    {
                        await transaction.RollbackAsync(cancellationToken);
                        return (false, $"Username '{userName}' is already taken.", null, Array.Empty<string>());
                    }

                    await connection.ExecuteAsync(
                        new CommandDefinition(@"
                            IF NOT EXISTS (SELECT 1 FROM [dbo].[UserRoles] WHERE [UserId] = @UserId AND [Role] = @Role)
                            BEGIN
                                INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);
                            END",
                            new { UserId = user.Id, Role = invite.TargetRole },
                            transaction: transaction,
                            cancellationToken: cancellationToken));
                }
            }
            else
            {
                if (!challenge.UserId.HasValue)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Invalid registration challenge.", null, Array.Empty<string>());
                }

                var existing = await connection.QuerySingleOrDefaultAsync<AppUser>(
                    new CommandDefinition(@"
                        SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                        FROM [dbo].[Users]
                        WHERE [Id] = @Id AND [IsActive] = 1",
                        new { Id = challenge.UserId.Value },
                        transaction: transaction,
                        cancellationToken: cancellationToken));

                if (existing is null)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "User account is inactive or missing.", null, Array.Empty<string>());
                }

                user = existing;
            }

            try
            {
                await InsertPasskeyOnlyAsync(connection, transaction, user.Id, passkey, cancellationToken);
            }
            catch (SqlException ex) when (ex.Number is 2627 or 2601)
            {
                await transaction.RollbackAsync(cancellationToken);
                return (false, "This passkey is already registered.", null, Array.Empty<string>());
            }

            var roles = (await connection.QueryAsync<string>(
                new CommandDefinition("SELECT [Role] FROM [dbo].[UserRoles] WHERE [UserId] = @UserId ORDER BY [Role]",
                    new { UserId = user.Id },
                    transaction: transaction,
                    cancellationToken: cancellationToken))).ToList();

            await transaction.CommitAsync(cancellationToken);
            return (true, null, user, roles);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    public async Task<(bool Success, string? Error, AppUser? User, IReadOnlyList<string> Roles)> EnsureLocalDevUserAsync(
        string userName,
        string displayName,
        string role,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var user = await connection.QuerySingleOrDefaultAsync<AppUser>(
                new CommandDefinition(@"
                    SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                    FROM [dbo].[Users]
                    WHERE [UserName] = @UserName",
                    new { UserName = userName },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            if (user is not null)
            {
                if (!user.IsActive)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Account is inactive.", null, Array.Empty<string>());
                }

                var passkeyCount = await connection.ExecuteScalarAsync<int>(
                    new CommandDefinition("SELECT COUNT(1) FROM [dbo].[UserPasskeys] WHERE [UserId] = @UserId",
                        new { UserId = user.Id },
                        transaction: transaction,
                        cancellationToken: cancellationToken));

                if (passkeyCount > 0)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Cannot use dev-login on an account with registered passkeys.", null, Array.Empty<string>());
                }
            }
            else
            {
                user = new AppUser
                {
                    Id = Guid.NewGuid(),
                    UserName = userName,
                    DisplayName = displayName,
                    SecurityStamp = Guid.NewGuid().ToString("N"),
                    IsActive = true,
                    CreatedAt = DateTimeOffset.UtcNow
                };

                await connection.ExecuteAsync(
                    new CommandDefinition(@"
                        INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                        VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                        user,
                        transaction: transaction,
                        cancellationToken: cancellationToken));
            }

            await connection.ExecuteAsync(
                new CommandDefinition(@"
                    IF NOT EXISTS (SELECT 1 FROM [dbo].[UserRoles] WHERE [UserId] = @UserId AND [Role] = @Role)
                    BEGIN
                        INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);
                    END",
                    new { UserId = user.Id, Role = role },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            var roles = (await connection.QueryAsync<string>(
                new CommandDefinition("SELECT [Role] FROM [dbo].[UserRoles] WHERE [UserId] = @UserId ORDER BY [Role]",
                    new { UserId = user.Id },
                    transaction: transaction,
                    cancellationToken: cancellationToken))).ToList();

            await transaction.CommitAsync(cancellationToken);
            return (true, null, user, roles);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }
    }

    private static UserPasskeyInfo MapToUserPasskeyInfo(PasskeyRow row) =>
        new(
            row.CredentialId,
            row.PublicKey,
            row.CreatedAt,
            (uint)row.SignCount,
            SplitTransports(row.Transports),
            row.IsUserVerified,
            row.IsBackupEligible,
            row.IsBackedUp,
            row.AttestationObject,
            row.ClientDataJson)
        {
            Name = row.Name
        };

    private static string[] SplitTransports(string? transports) =>
        string.IsNullOrWhiteSpace(transports)
            ? Array.Empty<string>()
            : transports.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);

    private sealed class PasskeyRow
    {
        public byte[] CredentialId { get; set; } = Array.Empty<byte>();
        public Guid UserId { get; set; }
        public byte[] PublicKey { get; set; } = Array.Empty<byte>();
        public long SignCount { get; set; }
        public string? Transports { get; set; }
        public bool IsUserVerified { get; set; }
        public bool IsBackupEligible { get; set; }
        public bool IsBackedUp { get; set; }
        public byte[] AttestationObject { get; set; } = Array.Empty<byte>();
        public byte[] ClientDataJson { get; set; } = Array.Empty<byte>();
        public string? Name { get; set; }
        public DateTimeOffset CreatedAt { get; set; }
        public DateTimeOffset? LastUsedAt { get; set; }
    }
}
