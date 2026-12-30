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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        try
        {
            await connection.ExecuteAsync(
                @"
                    INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                    VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                new { user.Id, user.UserName, user.DisplayName, user.SecurityStamp, user.IsActive, user.CreatedAt, cancellationToken });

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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            @"
                UPDATE [dbo].[Users]
                SET [UserName] = @UserName,
                    [DisplayName] = @DisplayName,
                    [SecurityStamp] = @SecurityStamp,
                    [IsActive] = @IsActive
                WHERE [Id] = @Id",
            new { user.Id, user.UserName, user.DisplayName, user.SecurityStamp, user.IsActive, cancellationToken });

        return IdentityResult.Success;
    }

    public async Task<AppUser?> UpdateDisplayNameAsync(Guid userId, string? displayName, CancellationToken cancellationToken = default)
    {
        var clean = string.IsNullOrWhiteSpace(displayName) ? string.Empty : displayName.Trim();
        if (clean.Length > 128)
        {
            clean = clean[..128];
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            @"
                UPDATE [dbo].[Users]
                SET [DisplayName] = @DisplayName
                WHERE [Id] = @Id AND [IsActive] = 1",
            new { Id = userId, DisplayName = clean, cancellationToken });

        if (affected == 0)
        {
            return null;
        }

        return await FindByGuidAsync(userId, cancellationToken);
    }

    public async Task<IdentityResult> DeleteAsync(AppUser user, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            "DELETE FROM [dbo].[Users] WHERE [Id] = @Id",
            new { user.Id, cancellationToken });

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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<AppUser>(
            @"
                SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                FROM [dbo].[Users]
                WHERE [Id] = @Id",
            new { Id = id, cancellationToken });
    }

    public async Task<AppUser?> FindByNameAsync(string normalizedUserName, CancellationToken cancellationToken)
    {
        if (string.IsNullOrWhiteSpace(normalizedUserName))
        {
            return null;
        }

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<AppUser>(
            @"
                SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                FROM [dbo].[Users]
                WHERE [UserName] = @UserName",
            new { UserName = normalizedUserName.Trim(), cancellationToken });
    }

    public async Task AddOrUpdatePasskeyAsync(AppUser user, UserPasskeyInfo passkey, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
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
        await using var command = CredentialCommand(connection, transaction, @"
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
                END", passkey.CredentialId);
        AddPasskeyParameters(command, userId, passkey, passkey.Name);
        await command.ExecuteNonQueryAsync(cancellationToken);
    }

    private static void AddPasskeyParameters(SqlCommand command, Guid userId, UserPasskeyInfo passkey, string? name)
    {
        var transports = passkey.Transports is { Length: > 0 }
            ? string.Join(",", passkey.Transports)
            : null;

        command.Parameters.Add("@UserId", SqlDbType.UniqueIdentifier).Value = userId;
        command.Parameters.Add("@PublicKey", SqlDbType.VarBinary, -1).Value = passkey.PublicKey;
        command.Parameters.Add("@SignCount", SqlDbType.BigInt).Value = (long)passkey.SignCount;
        command.Parameters.Add("@Transports", SqlDbType.NVarChar, -1).Value = (object?)transports ?? DBNull.Value;
        command.Parameters.Add("@IsUserVerified", SqlDbType.Bit).Value = passkey.IsUserVerified;
        command.Parameters.Add("@IsBackupEligible", SqlDbType.Bit).Value = passkey.IsBackupEligible;
        command.Parameters.Add("@IsBackedUp", SqlDbType.Bit).Value = passkey.IsBackedUp;
        command.Parameters.Add("@AttestationObject", SqlDbType.VarBinary, -1).Value = passkey.AttestationObject;
        command.Parameters.Add("@ClientDataJson", SqlDbType.VarBinary, -1).Value = passkey.ClientDataJson;
        command.Parameters.Add("@Name", SqlDbType.NVarChar, 128).Value = (object?)name ?? DBNull.Value;
        command.Parameters.Add("@CreatedAt", SqlDbType.DateTimeOffset).Value = passkey.CreatedAt == default ? DateTimeOffset.UtcNow : passkey.CreatedAt;
    }

    private static async Task InsertPasskeyOnlyAsync(
        IDbConnection connection,
        IDbTransaction transaction,
        Guid userId,
        UserPasskeyInfo passkey,
        CancellationToken cancellationToken)
    {
        var truncatedName = string.IsNullOrWhiteSpace(passkey.Name)
            ? null
            : (passkey.Name.Trim().Length <= 128 ? passkey.Name.Trim() : passkey.Name.Trim()[..128]);

        await using var command = CredentialCommand(connection, transaction, @"
                INSERT INTO [dbo].[UserPasskeys] (
                    [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                    [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                    [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                )
                VALUES (
                    @CredentialId, @UserId, @PublicKey, @SignCount, @Transports,
                    @IsUserVerified, @IsBackupEligible, @IsBackedUp,
                    @AttestationObject, @ClientDataJson, @Name, @CreatedAt, NULL
                )", passkey.CredentialId);
        AddPasskeyParameters(command, userId, passkey, truncatedName);
        await command.ExecuteNonQueryAsync(cancellationToken);
    }

    public async Task<IList<UserPasskeyInfo>> GetPasskeysAsync(AppUser user, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<PasskeyRow>(
            @"
                SELECT [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                       [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                       [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId
                ORDER BY [CreatedAt] DESC",
            new { UserId = user.Id, cancellationToken });

        return rows.Select(MapToUserPasskeyInfo).ToList();
    }

    public async Task<AppUser?> FindByPasskeyIdAsync(byte[] credentialId, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await using var command = CredentialCommand(connection, null, @"
                SELECT u.[Id], u.[UserName], u.[DisplayName], u.[SecurityStamp], u.[IsActive], u.[CreatedAt]
                FROM [dbo].[Users] u
                INNER JOIN [dbo].[UserPasskeys] p ON p.[UserId] = u.[Id]
                WHERE p.[CredentialId] = @CredentialId", credentialId);
        await using var reader = await command.ExecuteReaderAsync(cancellationToken);
        if (!await reader.ReadAsync(cancellationToken)) return null;
        return new AppUser
        {
            Id = reader.GetGuid(0),
            UserName = reader.GetString(1),
            DisplayName = reader.GetString(2),
            SecurityStamp = reader.GetString(3),
            IsActive = reader.GetBoolean(4),
            CreatedAt = reader.GetFieldValue<DateTimeOffset>(5)
        };
    }

    public async Task<UserPasskeyInfo?> FindPasskeyAsync(AppUser user, byte[] credentialId, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await using var command = CredentialCommand(connection, null, @"
                SELECT [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                       [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                       [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId", credentialId);
        command.Parameters.Add("@UserId", SqlDbType.UniqueIdentifier).Value = user.Id;
        await using var reader = await command.ExecuteReaderAsync(cancellationToken);
        if (!await reader.ReadAsync(cancellationToken)) return null;
        var row = new PasskeyRow
        {
            CredentialId = reader.GetFieldValue<byte[]>(0),
            UserId = reader.GetGuid(1),
            PublicKey = reader.GetFieldValue<byte[]>(2),
            SignCount = reader.GetInt64(3),
            Transports = reader.IsDBNull(4) ? null : reader.GetString(4),
            IsUserVerified = reader.GetBoolean(5),
            IsBackupEligible = reader.GetBoolean(6),
            IsBackedUp = reader.GetBoolean(7),
            AttestationObject = reader.GetFieldValue<byte[]>(8),
            ClientDataJson = reader.GetFieldValue<byte[]>(9),
            Name = reader.IsDBNull(10) ? null : reader.GetString(10),
            CreatedAt = reader.GetFieldValue<DateTimeOffset>(11)
        };

        return MapToUserPasskeyInfo(row);
    }

    public async Task RemovePasskeyAsync(AppUser user, byte[] credentialId, CancellationToken cancellationToken)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await using var command = CredentialCommand(connection, null, @"
                DELETE FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId", credentialId);
        command.Parameters.Add("@UserId", SqlDbType.UniqueIdentifier).Value = user.Id;
        await command.ExecuteNonQueryAsync(cancellationToken);
    }

    public async Task<bool> DeletePasskeyForUserAsync(Guid userId, byte[] credentialId, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await using var command = CredentialCommand(connection, null, @"
                DELETE FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId", credentialId);
        command.Parameters.Add("@UserId", SqlDbType.UniqueIdentifier).Value = userId;
        var affected = await command.ExecuteNonQueryAsync(cancellationToken);

        return affected > 0;
    }

    public async Task<DeletePasskeyOutcome> DeletePasskeyIfNotLastAsync(
        Guid userId,
        byte[] credentialId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var totalCount = await connection.ExecuteScalarAsync<int>(
                @"
                    SELECT COUNT(1)
                    FROM [dbo].[UserPasskeys] WITH (UPDLOCK, HOLDLOCK)
                    WHERE [UserId] = @UserId",
                new { UserId = userId, cancellationToken }, transaction);

            await using var existsCommand = CredentialCommand(connection, transaction, @"
                    SELECT COUNT(1)
                    FROM [dbo].[UserPasskeys]
                    WHERE [UserId] = @UserId AND [CredentialId] = @CredentialId", credentialId);
            existsCommand.Parameters.Add("@UserId", SqlDbType.UniqueIdentifier).Value = userId;
            var exists = (int)(await existsCommand.ExecuteScalarAsync(cancellationToken))! > 0;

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
            await using var command = CredentialCommand(connection, transaction, @"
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
                      AND [RevokedAt] IS NULL;", credentialId);
            command.Parameters.Add("@UserId", SqlDbType.UniqueIdentifier).Value = userId;
            await command.ExecuteNonQueryAsync(cancellationToken);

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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var affected = await connection.ExecuteAsync(
                @"
                    UPDATE [dbo].[Users]
                    SET [IsActive] = 0,
                        [SecurityStamp] = @SecurityStamp
                    WHERE [Id] = @UserId",
                new { UserId = userId, SecurityStamp = Guid.NewGuid().ToString("N"), cancellationToken }, transaction);

            if (affected == 0)
            {
                await transaction.RollbackAsync(cancellationToken);
                return false;
            }

            await connection.ExecuteAsync(
                @"
                    UPDATE [dbo].[UserSessions]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE [UserId] = @UserId AND [RevokedAt] IS NULL;

                    UPDATE [dbo].[Invites]
                    SET [RevokedAt] = SYSUTCDATETIME()
                    WHERE ([CreatedByUserId] = @UserId OR [TargetUserId] = @UserId)
                      AND [UsedAt] IS NULL
                      AND [RevokedAt] IS NULL;",
                new { UserId = userId, cancellationToken }, transaction);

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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.ExecuteScalarAsync<int>(
            "SELECT COUNT(1) FROM [dbo].[UserPasskeys] WHERE [UserId] = @UserId",
            new { UserId = userId, cancellationToken });
    }

    public async Task<IReadOnlyList<PasskeySummaryDto>> GetPasskeySummariesAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<PasskeyRow>(
            @"
                SELECT [CredentialId], [UserId], [PublicKey], [SignCount], [Transports],
                       [IsUserVerified], [IsBackupEligible], [IsBackedUp],
                       [AttestationObject], [ClientDataJson], [Name], [CreatedAt], [LastUsedAt]
                FROM [dbo].[UserPasskeys]
                WHERE [UserId] = @UserId
                ORDER BY [CreatedAt] DESC",
            new { UserId = userId, cancellationToken });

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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await using var command = CredentialCommand(connection, null, @"
                UPDATE [dbo].[UserPasskeys]
                SET [SignCount] = CASE
                        WHEN @SignCount > [SignCount] THEN @SignCount
                        ELSE [SignCount]
                    END,
                    [IsUserVerified] = @IsUserVerified,
                    [IsBackedUp] = @IsBackedUp,
                    [LastUsedAt] = SYSUTCDATETIME()
                WHERE [CredentialId] = @CredentialId", credentialId);
        command.Parameters.Add("@SignCount", SqlDbType.BigInt).Value = (long)signCount;
        command.Parameters.Add("@IsUserVerified", SqlDbType.Bit).Value = isUserVerified;
        command.Parameters.Add("@IsBackedUp", SqlDbType.Bit).Value = isBackedUp;
        await command.ExecuteNonQueryAsync(cancellationToken);
    }

    public async Task<IReadOnlyList<string>> GetRolesAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        var roles = await connection.QueryAsync<string>(
            @"
                SELECT [Role]
                FROM [dbo].[UserRoles]
                WHERE [UserId] = @UserId
                ORDER BY [Role]",
            new { UserId = userId, cancellationToken });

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

        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.ExecuteScalarAsync<int>(
            @"
                SELECT CASE WHEN EXISTS (
                    SELECT 1
                    FROM [dbo].[Users] u
                    INNER JOIN [dbo].[UserRoles] r ON r.[UserId] = u.[Id]
                    WHERE u.[Id] = @UserId
                      AND u.[IsActive] = 1
                      AND r.[Role] IN @Roles
                ) THEN 1 ELSE 0 END",
            new { UserId = userId, Roles = allowedRoles, cancellationToken }) == 1;
    }

    public async Task AddRoleAsync(Guid userId, string role, CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            @"
                IF NOT EXISTS (SELECT 1 FROM [dbo].[UserRoles] WHERE [UserId] = @UserId AND [Role] = @Role)
                BEGIN
                    INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);
                END",
            new { UserId = userId, Role = role, cancellationToken });
    }

    public async Task<(bool Success, string? Error, AppUser? User, IReadOnlyList<string> Roles)> CompletePasskeyRegistrationAsync(
        AuthChallengeRecord challenge,
        UserPasskeyInfo passkey,
        CancellationToken cancellationToken = default)
    {
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            AppUser user;

            if (challenge.InviteId.HasValue)
            {
                var invite = await connection.QuerySingleOrDefaultAsync<InviteRecord>(
                    @"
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
                    new { InviteId = challenge.InviteId.Value, cancellationToken }, transaction);

                if (invite is null)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Invite code is no longer valid or has already been used.", null, Array.Empty<string>());
                }

                if (invite.TargetUserId.HasValue)
                {
                    var existing = await connection.QuerySingleOrDefaultAsync<AppUser>(
                        @"
                            SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                            FROM [dbo].[Users]
                            WHERE [Id] = @Id AND [IsActive] = 1",
                        new { Id = invite.TargetUserId.Value, cancellationToken }, transaction);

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
                            @"
                                INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                                VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                            new { user.Id, user.UserName, user.DisplayName, user.SecurityStamp, user.IsActive, user.CreatedAt, cancellationToken }, transaction);
                    }
                    catch (SqlException ex) when (ex.Number is 2627 or 2601)
                    {
                        await transaction.RollbackAsync(cancellationToken);
                        return (false, $"Username '{userName}' is already taken.", null, Array.Empty<string>());
                    }

                    await connection.ExecuteAsync(
                        @"
                            IF NOT EXISTS (SELECT 1 FROM [dbo].[UserRoles] WHERE [UserId] = @UserId AND [Role] = @Role)
                            BEGIN
                                INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);
                            END",
                        new { UserId = user.Id, Role = invite.TargetRole, cancellationToken }, transaction);
                    await connection.ExecuteAsync(
                        "UPDATE dbo.Invites SET RedeemedByUserId = @UserId WHERE Id = @InviteId",
                        new { UserId = user.Id, InviteId = invite.Id, cancellationToken }, transaction);
                }
            }
            else if (string.Equals(challenge.Purpose, AuthChallengeService.PurposeRegisterAnonymous, StringComparison.Ordinal))
            {
                var userId = challenge.UserId ?? Guid.NewGuid();
                var userName = (challenge.UserName ?? $"explorer-{userId:N}"[..17]).Trim();
                var displayName = string.IsNullOrWhiteSpace(challenge.DisplayName) ? string.Empty : challenge.DisplayName.Trim();
                if (displayName.Length > 128)
                {
                    displayName = displayName[..128];
                }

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
                        @"
                            INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                            VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                        new { user.Id, user.UserName, user.DisplayName, user.SecurityStamp, user.IsActive, user.CreatedAt, cancellationToken }, transaction);
                }
                catch (SqlException ex) when (ex.Number is 2627 or 2601)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Could not create anonymous account. Please try again.", null, Array.Empty<string>());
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
                    @"
                        SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                        FROM [dbo].[Users]
                        WHERE [Id] = @Id AND [IsActive] = 1",
                    new { Id = challenge.UserId.Value, cancellationToken }, transaction);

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
                "SELECT [Role] FROM [dbo].[UserRoles] WHERE [UserId] = @UserId ORDER BY [Role]",
                new { UserId = user.Id, cancellationToken }, transaction)).ToList();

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
        await using var connection = GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var user = await connection.QuerySingleOrDefaultAsync<AppUser>(
                @"
                    SELECT [Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt]
                    FROM [dbo].[Users]
                    WHERE [UserName] = @UserName",
                new { UserName = userName, cancellationToken }, transaction);

            if (user is not null)
            {
                if (!user.IsActive)
                {
                    await transaction.RollbackAsync(cancellationToken);
                    return (false, "Account is inactive.", null, Array.Empty<string>());
                }

                var passkeyCount = await connection.ExecuteScalarAsync<int>(
                    "SELECT COUNT(1) FROM [dbo].[UserPasskeys] WHERE [UserId] = @UserId",
                    new { UserId = user.Id, cancellationToken }, transaction);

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
                    @"
                        INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                        VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, @IsActive, @CreatedAt)",
                    new { user.Id, user.UserName, user.DisplayName, user.SecurityStamp, user.IsActive, user.CreatedAt, cancellationToken }, transaction);
            }

            await connection.ExecuteAsync(
                @"
                    IF NOT EXISTS (SELECT 1 FROM [dbo].[UserRoles] WHERE [UserId] = @UserId AND [Role] = @Role)
                    BEGIN
                        INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);
                    END",
                new { UserId = user.Id, Role = role, cancellationToken }, transaction);

            var roles = (await connection.QueryAsync<string>(
                "SELECT [Role] FROM [dbo].[UserRoles] WHERE [UserId] = @UserId ORDER BY [Role]",
                new { UserId = user.Id, cancellationToken }, transaction)).ToList();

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

    internal sealed class PasskeyRow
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
