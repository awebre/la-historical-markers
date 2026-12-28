using System;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class AuthChallengeService : BaseSqlService
{
    public const string PurposeRegister = "register";
    public const string PurposeLogin = "login";
    private static readonly long CleanupIntervalTicks = TimeSpan.FromMinutes(5).Ticks;
    private static long lastCleanupUtcTicks;

    public AuthChallengeService(IConnectionStringProvider connectionProvider) : base(connectionProvider)
    {
    }

    public async Task<Guid> SaveChallengeAsync(
        string purpose,
        string stateJson,
        Guid? userId = null,
        Guid? inviteId = null,
        string? userName = null,
        string? displayName = null,
        TimeSpan? lifetime = null,
        CancellationToken cancellationToken = default)
    {
        var id = Guid.NewGuid();
        var expiresAt = DateTimeOffset.UtcNow.Add(lifetime ?? TimeSpan.FromMinutes(5));

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                INSERT INTO [dbo].[AuthChallenges] (
                    [Id], [Purpose], [UserId], [InviteId], [UserName], [DisplayName], [StateJson], [ExpiresAt], [CreatedAt]
                )
                VALUES (
                    @Id, @Purpose, @UserId, @InviteId, @UserName, @DisplayName, @StateJson, @ExpiresAt, SYSUTCDATETIME()
                )",
                new
                {
                    Id = id,
                    Purpose = purpose,
                    UserId = userId,
                    InviteId = inviteId,
                    UserName = userName,
                    DisplayName = displayName,
                    StateJson = stateJson,
                    ExpiresAt = expiresAt
                },
                cancellationToken: cancellationToken));

        if (ShouldRunPeriodicCleanup())
        {
            await connection.ExecuteAsync(
                new CommandDefinition(@"
                    DELETE TOP (500) FROM [dbo].[AuthChallenges]
                    WHERE [ExpiresAt] <= SYSUTCDATETIME()",
                    cancellationToken: cancellationToken));
        }

        return id;
    }

    private static bool ShouldRunPeriodicCleanup()
    {
        var nowTicks = DateTimeOffset.UtcNow.UtcTicks;
        var previousTicks = Interlocked.Read(ref lastCleanupUtcTicks);
        if (nowTicks - previousTicks < CleanupIntervalTicks)
        {
            return false;
        }

        return Interlocked.CompareExchange(ref lastCleanupUtcTicks, nowTicks, previousTicks) == previousTicks;
    }

    public async Task<AuthChallengeRecord?> ConsumeChallengeAsync(
        Guid id,
        string expectedPurpose,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<AuthChallengeRecord>(
            new CommandDefinition(@"
                DELETE FROM [dbo].[AuthChallenges]
                OUTPUT DELETED.[Id], DELETED.[Purpose], DELETED.[UserId], DELETED.[InviteId],
                       DELETED.[UserName], DELETED.[DisplayName], DELETED.[StateJson],
                       DELETED.[ExpiresAt], DELETED.[CreatedAt]
                WHERE [Id] = @Id
                  AND [Purpose] = @Purpose
                  AND [ExpiresAt] > SYSUTCDATETIME()",
                new { Id = id, Purpose = expectedPurpose },
                cancellationToken: cancellationToken));
    }
}
