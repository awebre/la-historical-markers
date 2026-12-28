using System;
using System.Collections.Generic;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class InviteService : BaseSqlService
{
    private const string CrockfordAlphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    public const int MaxResendCount = 5;
    public static readonly TimeSpan ResendCooldown = TimeSpan.FromSeconds(60);
    public static readonly TimeSpan InviteLifetime = TimeSpan.FromHours(24);
    public static readonly TimeSpan DeviceLinkLifetime = TimeSpan.FromMinutes(15);

    private readonly QueueService queueService;
    private readonly QueueSettings queueSettings;
    private readonly PasskeySettings passkeySettings;
    private readonly JwtSettings jwtSettings;
    private readonly SendGridEmailService emailService;
    private readonly ILogger<InviteService> logger;

    public InviteService(
        QueueService queueService,
        QueueSettings queueSettings,
        PasskeySettings passkeySettings,
        JwtSettings jwtSettings,
        SendGridEmailService emailService,
        IConnectionStringProvider connectionProvider,
        ILogger<InviteService> logger) : base(connectionProvider)
    {
        this.queueService = queueService;
        this.queueSettings = queueSettings;
        this.passkeySettings = passkeySettings;
        this.jwtSettings = jwtSettings;
        this.emailService = emailService;
        this.logger = logger;
    }

    public string InviteQueueName =>
        string.IsNullOrWhiteSpace(queueSettings.InviteEmailQueue)
            ? Queues.InviteEmailQueue
            : queueSettings.InviteEmailQueue;

    public async Task<InviteSummaryDto> CreateInviteAsync(
        string email,
        string role,
        Guid createdByUserId,
        CancellationToken cancellationToken = default)
    {
        var normalizedRole = AuthRoles.Normalize(role);
        var trimmedEmail = email.Trim();
        var id = Guid.NewGuid();

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var record = await connection.QuerySingleAsync<InviteRecord>(
            new CommandDefinition(@"
                INSERT INTO [dbo].[Invites] (
                    [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                    [CodeHash], [ResendCount], [SentAt], [ExpiresAt], [UsedAt], [RevokedAt], [CreatedAt]
                )
                OUTPUT INSERTED.[Id], INSERTED.[Email], INSERTED.[TargetRole], INSERTED.[TargetUserId],
                       INSERTED.[CreatedByUserId], INSERTED.[CodeHash],
                       INSERTED.[ResendCount], INSERTED.[SentAt], INSERTED.[ExpiresAt],
                       INSERTED.[UsedAt], INSERTED.[RevokedAt], INSERTED.[CreatedAt]
                VALUES (
                    @Id, @Email, @TargetRole, NULL, @CreatedByUserId,
                    NULL, 0, NULL, NULL, NULL, NULL, SYSUTCDATETIME()
                )",
                new
                {
                    Id = id,
                    Email = trimmedEmail,
                    TargetRole = normalizedRole,
                    CreatedByUserId = createdByUserId
                },
                cancellationToken: cancellationToken));

        await queueService.SendMessage(new InviteEmailQueueMessage { InviteId = id }, InviteQueueName);

        return MapSummary(record);
    }

    public async Task<IReadOnlyList<InviteSummaryDto>> ListInvitesAsync(CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var rows = await connection.QueryAsync<InviteRecord>(
            new CommandDefinition(@"
                SELECT [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                       [CodeHash], [ResendCount], [SentAt], [ExpiresAt],
                       [UsedAt], [RevokedAt], [CreatedAt]
                FROM [dbo].[Invites]
                WHERE [TargetUserId] IS NULL
                ORDER BY [CreatedAt] DESC",
                cancellationToken: cancellationToken));

        var now = DateTimeOffset.UtcNow;
        return rows.Select(r => MapSummary(r, now)).ToList();
    }

    public async Task<(ResendInviteOutcome Outcome, InviteSummaryDto? Invite, string? Error)> ResendInviteAsync(
        Guid inviteId,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var invite = await connection.QuerySingleOrDefaultAsync<InviteRecord>(
            new CommandDefinition(@"
                SELECT [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                       [CodeHash], [ResendCount], [SentAt], [ExpiresAt],
                       [UsedAt], [RevokedAt], [CreatedAt]
                FROM [dbo].[Invites]
                WHERE [Id] = @Id",
                new { Id = inviteId },
                cancellationToken: cancellationToken));

        if (invite is null)
        {
            return (ResendInviteOutcome.NotFound, null, "Invite not found.");
        }

        if (invite.TargetUserId.HasValue)
        {
            return (ResendInviteOutcome.Conflict, null, "Device link codes cannot be resent.");
        }

        if (invite.UsedAt.HasValue)
        {
            return (ResendInviteOutcome.Conflict, null, "Invite has already been used.");
        }

        if (invite.RevokedAt.HasValue)
        {
            return (ResendInviteOutcome.Conflict, null, "Invite has been revoked.");
        }

        if (invite.ResendCount >= MaxResendCount)
        {
            return (ResendInviteOutcome.TooManyRequests, null, $"Invite has reached the maximum of {MaxResendCount} resends.");
        }

        var now = DateTimeOffset.UtcNow;
        if (invite.SentAt.HasValue && now - invite.SentAt.Value < ResendCooldown)
        {
            var remaining = (int)Math.Ceiling((ResendCooldown - (now - invite.SentAt.Value)).TotalSeconds);
            return (ResendInviteOutcome.TooManyRequests, null, $"Please wait {remaining}s before resending this invite.");
        }

        var cooldownSeconds = (int)ResendCooldown.TotalSeconds;
        var updated = await connection.QuerySingleOrDefaultAsync<InviteRecord>(
            new CommandDefinition(@"
                UPDATE [dbo].[Invites]
                SET [ResendCount] = [ResendCount] + 1,
                    [SentAt] = SYSUTCDATETIME()
                OUTPUT INSERTED.[Id], INSERTED.[Email], INSERTED.[TargetRole], INSERTED.[TargetUserId],
                       INSERTED.[CreatedByUserId], INSERTED.[CodeHash],
                       INSERTED.[ResendCount], INSERTED.[SentAt], INSERTED.[ExpiresAt],
                       INSERTED.[UsedAt], INSERTED.[RevokedAt], INSERTED.[CreatedAt]
                WHERE [Id] = @Id
                  AND [TargetUserId] IS NULL
                  AND [UsedAt] IS NULL
                  AND [RevokedAt] IS NULL
                  AND [ResendCount] < @MaxResendCount
                  AND ([SentAt] IS NULL OR [SentAt] <= DATEADD(SECOND, -@CooldownSeconds, SYSUTCDATETIME()))",
                new { Id = inviteId, MaxResendCount, CooldownSeconds = cooldownSeconds },
                cancellationToken: cancellationToken));

        if (updated is null)
        {
            return (ResendInviteOutcome.TooManyRequests, null, "Please wait before resending this invite.");
        }

        await queueService.SendMessage(new InviteEmailQueueMessage { InviteId = inviteId }, InviteQueueName);

        return (ResendInviteOutcome.Queued, MapSummary(updated), null);
    }

    public async Task<bool> RevokeInviteAsync(Guid inviteId, CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var affected = await connection.ExecuteAsync(
            new CommandDefinition(@"
                UPDATE [dbo].[Invites]
                SET [RevokedAt] = SYSUTCDATETIME()
                WHERE [Id] = @Id AND [UsedAt] IS NULL AND [RevokedAt] IS NULL",
                new { Id = inviteId },
                cancellationToken: cancellationToken));

        return affected > 0;
    }

    public async Task<DeviceLinkCodeResult> CreateDeviceLinkCodeAsync(
        AppUser user,
        IReadOnlyList<string> roles,
        CancellationToken cancellationToken = default)
    {
        var code = GenerateInviteCode();
        var codeHash = HashInviteCode(code);
        var now = DateTimeOffset.UtcNow;
        var expiresAt = now.Add(DeviceLinkLifetime);
        var primaryRole = roles.Contains(AuthRoles.Admin, StringComparer.OrdinalIgnoreCase)
            ? AuthRoles.Admin
            : roles.FirstOrDefault() ?? AuthRoles.Moderator;

        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        await connection.ExecuteAsync(
            new CommandDefinition(@"
                INSERT INTO [dbo].[Invites] (
                    [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                    [CodeHash], [ResendCount], [SentAt], [ExpiresAt], [UsedAt], [RevokedAt], [CreatedAt]
                )
                VALUES (
                    @Id, @Email, @TargetRole, @TargetUserId, @CreatedByUserId,
                    @CodeHash, 0, @SentAt, @ExpiresAt, NULL, NULL, @CreatedAt
                )",
                new
                {
                    Id = Guid.NewGuid(),
                    Email = user.UserName,
                    TargetRole = primaryRole,
                    TargetUserId = user.Id,
                    CreatedByUserId = user.Id,
                    CodeHash = codeHash,
                    SentAt = now,
                    ExpiresAt = expiresAt,
                    CreatedAt = now
                },
                cancellationToken: cancellationToken));

        return new DeviceLinkCodeResult(code, expiresAt);
    }

    public async Task<InviteRecord?> FindValidInviteByCodeAsync(string rawCode, CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(rawCode))
        {
            return null;
        }

        var hash = HashInviteCode(rawCode);
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        return await connection.QuerySingleOrDefaultAsync<InviteRecord>(
            new CommandDefinition(@"
                SELECT TOP (1) [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                       [CodeHash], [ResendCount], [SentAt], [ExpiresAt],
                       [UsedAt], [RevokedAt], [CreatedAt]
                FROM [dbo].[Invites]
                WHERE [CodeHash] = @CodeHash
                  AND [UsedAt] IS NULL
                  AND [RevokedAt] IS NULL
                  AND [ExpiresAt] IS NOT NULL
                  AND [ExpiresAt] > SYSUTCDATETIME()
                ORDER BY [CreatedAt] DESC",
                new { CodeHash = hash },
                cancellationToken: cancellationToken));
    }

    public async Task<bool> ProcessInviteEmailAsync(
        Guid inviteId,
        bool isLocalOrDevEmailBypass,
        CancellationToken cancellationToken = default)
    {
        await using var connection = (SqlConnection)GetConnection();
        await connection.OpenAsync(cancellationToken);

        var invite = await connection.QuerySingleOrDefaultAsync<InviteRecord>(
            new CommandDefinition(@"
                SELECT [Id], [Email], [TargetRole], [TargetUserId], [CreatedByUserId],
                       [CodeHash], [ResendCount], [SentAt], [ExpiresAt],
                       [UsedAt], [RevokedAt], [CreatedAt]
                FROM [dbo].[Invites]
                WHERE [Id] = @Id",
                new { Id = inviteId },
                cancellationToken: cancellationToken));

        if (invite is null)
        {
            logger.LogWarning("Invite {InviteId} not found; skipping invite email.", inviteId);
            return true;
        }

        if (invite.UsedAt.HasValue || invite.RevokedAt.HasValue)
        {
            logger.LogInformation("Invite {InviteId} is already used or revoked; skipping invite email.", inviteId);
            return true;
        }

        var code = GenerateInviteCode();
        var codeHash = HashInviteCode(code);
        var sentAt = DateTimeOffset.UtcNow;
        var expiresAt = sentAt.Add(InviteLifetime);

        var updatedRows = await connection.ExecuteAsync(
            new CommandDefinition(@"
                UPDATE [dbo].[Invites]
                SET [CodeHash] = @CodeHash,
                    [SentAt] = @SentAt,
                    [ExpiresAt] = @ExpiresAt
                WHERE [Id] = @Id AND [UsedAt] IS NULL AND [RevokedAt] IS NULL",
                new
                {
                    Id = inviteId,
                    CodeHash = codeHash,
                    SentAt = sentAt,
                    ExpiresAt = expiresAt
                },
                cancellationToken: cancellationToken));

        if (updatedRows == 0)
        {
            logger.LogInformation("Invite {InviteId} changed state before email could be sent; skipping.", inviteId);
            return true;
        }

        var rpHost = string.IsNullOrWhiteSpace(passkeySettings.RpId)
            ? "api.lahistoricalmarkers.com"
            : passkeySettings.RpId.Trim();
        var inviteLink = $"https://{rpHost}/invite#{code}";
        var body =
            $"You have been invited as a {invite.TargetRole} on Louisiana Historical Markers.\n\n" +
            $"Invite Code: {code}\n" +
            $"Open in app: {inviteLink}\n\n" +
            $"This invite code expires in 24 hours (at {expiresAt:yyyy-MM-dd HH:mm} UTC).";

        if (isLocalOrDevEmailBypass)
        {
            logger.LogInformation(
                "[LOCAL INVITE EMAIL] To: {Email} | Role: {Role} | InviteId: {InviteId} | Code: {Code} | InviteLink: {InviteLink} | ExpiresAt: {ExpiresAt}",
                invite.Email, invite.TargetRole, invite.Id, code, inviteLink, expiresAt);
            return true;
        }

        var sent = await emailService.SendEmail(
            new[] { invite.Email },
            "You're invited to Louisiana Historical Markers",
            body);

        if (!sent)
        {
            logger.LogError("SendGrid failed to send invite email for InviteId {InviteId} to {Email}.", invite.Id, invite.Email);
        }

        return sent;
    }

    public static string GenerateInviteCode()
    {
        Span<byte> randomBytes = stackalloc byte[8];
        RandomNumberGenerator.Fill(randomBytes);

        Span<char> chars = stackalloc char[8];
        for (var i = 0; i < 8; i++)
        {
            chars[i] = CrockfordAlphabet[randomBytes[i] & 0x1F];
        }

        return $"LAHM-{chars[..4]}-{chars[4..]}";
    }

    public static string NormalizeInviteCode(string rawCode)
    {
        var sb = new StringBuilder(16);
        foreach (var ch in rawCode.Trim().ToUpperInvariant())
        {
            if (char.IsLetterOrDigit(ch))
            {
                sb.Append(ch);
            }
        }

        var cleaned = sb.ToString();
        var body = cleaned.StartsWith("LAHM", StringComparison.Ordinal) ? cleaned[4..] : cleaned;
        var normalizedBody = body
            .Replace('I', '1')
            .Replace('L', '1')
            .Replace('O', '0');

        return $"LAHM{normalizedBody}";
    }

    public string HashInviteCode(string rawCode)
    {
        var normalized = NormalizeInviteCode(rawCode);
        if (string.IsNullOrWhiteSpace(jwtSettings.SigningKey))
        {
            throw new InvalidOperationException("JwtSettings:SigningKey is required to hash invite codes.");
        }

        var keyBytes = Encoding.UTF8.GetBytes($"lahm-invite-hmac-v1:{jwtSettings.SigningKey}");
        var dataBytes = Encoding.UTF8.GetBytes(normalized);
        var mac = HMACSHA256.HashData(keyBytes, dataBytes);
        return Convert.ToHexString(mac);
    }

    private static InviteSummaryDto MapSummary(InviteRecord r, DateTimeOffset? now = null) =>
        new(
            r.Id,
            r.Email,
            r.TargetRole,
            r.TargetUserId,
            r.ResendCount,
            r.SentAt,
            r.ExpiresAt,
            r.UsedAt,
            r.RevokedAt,
            r.CreatedAt,
            r.ComputeStatus(now ?? DateTimeOffset.UtcNow));
}

public enum ResendInviteOutcome
{
    Queued,
    NotFound,
    Conflict,
    TooManyRequests
}
