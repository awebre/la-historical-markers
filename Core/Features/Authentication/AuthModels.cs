using System;
using System.Collections.Generic;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public static class AuthRoles
{
    public const string Admin = "Admin";
    public const string Moderator = "Moderator";

    public static bool IsValid(string? role) =>
        string.Equals(role, Admin, StringComparison.OrdinalIgnoreCase) ||
        string.Equals(role, Moderator, StringComparison.OrdinalIgnoreCase);

    public static string Normalize(string role) =>
        string.Equals(role, Admin, StringComparison.OrdinalIgnoreCase) ? Admin : Moderator;
}

public sealed record AuthUserDto(
    Guid Id,
    string UserName,
    string DisplayName,
    IReadOnlyList<string> Roles);

public sealed record AuthTokenResponse(
    string AccessToken,
    string RefreshToken,
    int ExpiresInSeconds,
    AuthUserDto User);

public sealed record PasskeySummaryDto(
    string CredentialIdBase64Url,
    string? Name,
    DateTimeOffset CreatedAt,
    DateTimeOffset? LastUsedAt,
    bool IsBackedUp,
    string[] Transports);

public sealed record SessionSummaryDto(
    Guid Id,
    string? DeviceLabel,
    DateTimeOffset CreatedAt,
    DateTimeOffset ExpiresAt,
    DateTimeOffset AbsoluteExpiresAt);

public enum DeletePasskeyOutcome
{
    Deleted,
    NotFound,
    LastPasskey
}

public sealed class AuthChallengeRecord
{
    public Guid Id { get; set; }
    public string Purpose { get; set; } = string.Empty;
    public Guid? UserId { get; set; }
    public Guid? InviteId { get; set; }
    public string? UserName { get; set; }
    public string? DisplayName { get; set; }
    public string StateJson { get; set; } = string.Empty;
    public DateTimeOffset ExpiresAt { get; set; }
    public DateTimeOffset CreatedAt { get; set; }
}

public sealed class InviteRecord
{
    public Guid Id { get; set; }
    public string Email { get; set; } = string.Empty;
    public string TargetRole { get; set; } = string.Empty;
    public Guid? TargetUserId { get; set; }
    public Guid? CreatedByUserId { get; set; }
    public string? CodeHash { get; set; }
    public int ResendCount { get; set; }
    public DateTimeOffset? SentAt { get; set; }
    public DateTimeOffset? ExpiresAt { get; set; }
    public DateTimeOffset? UsedAt { get; set; }
    public DateTimeOffset? RevokedAt { get; set; }
    public DateTimeOffset CreatedAt { get; set; }

    public string ComputeStatus(DateTimeOffset now)
    {
        if (UsedAt.HasValue) return "Used";
        if (RevokedAt.HasValue) return "Revoked";
        if (ExpiresAt.HasValue && ExpiresAt.Value <= now) return "Expired";
        if (SentAt.HasValue) return "Sent";
        return "Pending";
    }
}

public sealed record InviteSummaryDto(
    Guid Id,
    string Email,
    string TargetRole,
    Guid? TargetUserId,
    int ResendCount,
    DateTimeOffset? SentAt,
    DateTimeOffset? ExpiresAt,
    DateTimeOffset? UsedAt,
    DateTimeOffset? RevokedAt,
    DateTimeOffset CreatedAt,
    string Status);

public sealed record DeviceLinkCodeResult(
    string Code,
    DateTimeOffset ExpiresAt);

public sealed class InviteEmailQueueMessage
{
    public Guid InviteId { get; set; }
}
