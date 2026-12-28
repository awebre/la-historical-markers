using System;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class BootstrapInviteSeeder : BaseSqlService
{
    private readonly AuthSettings authSettings;
    private readonly QueueService queueService;
    private readonly QueueSettings queueSettings;
    private readonly ILogger<BootstrapInviteSeeder> logger;

    public BootstrapInviteSeeder(
        AuthSettings authSettings,
        QueueService queueService,
        QueueSettings queueSettings,
        IConnectionStringProvider connectionProvider,
        ILogger<BootstrapInviteSeeder> logger) : base(connectionProvider)
    {
        this.authSettings = authSettings;
        this.queueService = queueService;
        this.queueSettings = queueSettings;
        this.logger = logger;
    }

    public async Task SeedIfNeededAsync(CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(authSettings.BootstrapAdminEmail))
        {
            return;
        }

        var email = authSettings.BootstrapAdminEmail.Trim();
        Guid? inviteIdToEnqueue = null;
        var createdNew = false;

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);
        await using var transaction = await connection.BeginTransactionAsync(cancellationToken);

        try
        {
            var hasAdmin = await connection.ExecuteScalarAsync<int>(
                new CommandDefinition(@"
                    SELECT CASE
                        WHEN EXISTS (SELECT 1 FROM [dbo].[UserRoles] WITH (UPDLOCK, HOLDLOCK) WHERE [Role] = @AdminRole)
                        THEN 1
                        ELSE 0
                    END",
                    new { AdminRole = AuthRoles.Admin },
                    transaction: transaction,
                    cancellationToken: cancellationToken));

            if (hasAdmin == 0)
            {
                var existingInvite = await connection.QueryFirstOrDefaultAsync<BootstrapInviteCandidate>(
                    new CommandDefinition(@"
                        SELECT TOP (1) [Id], [SentAt]
                        FROM [dbo].[Invites] WITH (UPDLOCK, HOLDLOCK)
                        WHERE [Email] = @Email
                          AND [TargetRole] = @AdminRole
                          AND [TargetUserId] IS NULL
                          AND [UsedAt] IS NULL
                          AND [RevokedAt] IS NULL
                        ORDER BY [CreatedAt] DESC",
                        new { Email = email, AdminRole = AuthRoles.Admin },
                        transaction: transaction,
                        cancellationToken: cancellationToken));

                if (existingInvite is null)
                {
                    var inviteId = Guid.NewGuid();
                    await connection.ExecuteAsync(
                        new CommandDefinition(@"
                            INSERT INTO [dbo].[Invites] (
                                [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                                [CodeHash], [ResendCount], [SentAt], [ExpiresAt], [UsedAt], [RevokedAt], [CreatedAt]
                            )
                            VALUES (
                                @Id, @Email, @AdminRole, NULL, NULL,
                                NULL, 0, NULL, NULL, NULL, NULL, SYSUTCDATETIME()
                            )",
                            new { Id = inviteId, Email = email, AdminRole = AuthRoles.Admin },
                            transaction: transaction,
                            cancellationToken: cancellationToken));

                    inviteIdToEnqueue = inviteId;
                    createdNew = true;
                }
                else if (existingInvite.SentAt is null)
                {
                    inviteIdToEnqueue = existingInvite.Id;
                }
            }

            await transaction.CommitAsync(cancellationToken);
        }
        catch
        {
            await transaction.RollbackAsync(cancellationToken);
            throw;
        }

        if (inviteIdToEnqueue.HasValue)
        {
            var queueName = string.IsNullOrWhiteSpace(queueSettings.InviteEmailQueue)
                ? Queues.InviteEmailQueue
                : queueSettings.InviteEmailQueue;

            await queueService.SendMessage(
                new InviteEmailQueueMessage { InviteId = inviteIdToEnqueue.Value },
                queueName);

            logger.LogInformation(
                createdNew
                    ? "Seeded bootstrap Admin invite {InviteId} for {Email} and enqueued to {QueueName}."
                    : "Re-enqueued unsent bootstrap Admin invite {InviteId} for {Email} to {QueueName}.",
                inviteIdToEnqueue.Value, email, queueName);
        }
    }

    private sealed class BootstrapInviteCandidate
    {
        public Guid Id { get; set; }
        public DateTimeOffset? SentAt { get; set; }
    }
}
