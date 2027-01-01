using System;
using System.Collections.Generic;
using System.Text.Json.Serialization;

namespace LaHistoricalMarkers.Core.Features.Notifications;

public enum ModeratorNotificationKind
{
    PendingMarker,
    UserReport,
    UserFeedback,
    SecurityAlert
}

public sealed class RegisterPushTokenRequest
{
    public string Token { get; set; } = string.Empty;
    public string Platform { get; set; } = string.Empty;
    public string? DeviceLabel { get; set; }
    public bool? NotifyPendingMarkers { get; set; }
    public bool? NotifyReports { get; set; }
    public bool? NotifyFeedback { get; set; }
    public bool? NotifySubmissionUpdates { get; set; }
}

public sealed class PushTokenStatusResponse
{
    public bool Registered { get; set; }
    public bool NotifyPendingMarkers { get; set; }
    public bool NotifyReports { get; set; }
    public bool NotifyFeedback { get; set; }
    public bool NotifySubmissionUpdates { get; set; }
}

public sealed class SubmissionStatusUpdateQueueMessage
{
    public const string KindApproved = "submission_approved";
    public const string KindMerged = "submission_merged";
    public const string KindRejected = "submission_rejected";
    public const string KindRemoved = "submission_removed";
    public const string KindPhotoApproved = "photo_approved";
    public const string KindPhotoRejected = "photo_rejected";
    public const string KindPendingPhotoModerator = "pending_photo";

    public Guid RecipientUserId { get; set; }
    public string Kind { get; set; } = string.Empty;
    public int? MarkerId { get; set; }
    public string MarkerName { get; set; } = string.Empty;
    public int? TargetMarkerId { get; set; }
    public string? TargetMarkerName { get; set; }
    public string? ModeratorNote { get; set; }
}

public sealed class SubmissionOutcomeDto
{
    public long Id { get; set; }
    public int OriginalMarkerId { get; set; }
    public string MarkerName { get; set; } = string.Empty;
    public string Outcome { get; set; } = string.Empty;
    public int? TargetMarkerId { get; set; }
    public string? TargetMarkerName { get; set; }
    public string? ModeratorNote { get; set; }
    public DateTimeOffset CreatedAt { get; set; }
}

public sealed class AuthoredSubmissionsResponse
{
    public List<LaHistoricalMarkers.Core.Features.Markers.MarkerDto> Markers { get; set; } = new();
    public List<SubmissionOutcomeDto> Outcomes { get; set; } = new();
}

public sealed class PushNotificationMessage
{
    public string Title { get; set; } = string.Empty;
    public string Body { get; set; } = string.Empty;
    public Dictionary<string, string> Data { get; set; } = new(StringComparer.Ordinal);
}

internal sealed class FcmServiceAccountCredentials
{
    [JsonPropertyName("project_id")]
    public string ProjectId { get; set; } = string.Empty;

    [JsonPropertyName("client_email")]
    public string ClientEmail { get; set; } = string.Empty;

    [JsonPropertyName("private_key")]
    public string PrivateKey { get; set; } = string.Empty;

    [JsonPropertyName("token_uri")]
    public string? TokenUri { get; set; }
}

internal sealed class FcmOAuthTokenResponse
{
    [JsonPropertyName("access_token")]
    public string AccessToken { get; set; } = string.Empty;

    [JsonPropertyName("expires_in")]
    public int ExpiresIn { get; set; }
}

internal sealed class FcmJwtHeader
{
    [JsonPropertyName("alg")]
    public string Alg { get; set; } = "RS256";

    [JsonPropertyName("typ")]
    public string Typ { get; set; } = "JWT";
}

internal sealed class FcmJwtClaimSet
{
    [JsonPropertyName("iss")]
    public string Iss { get; set; } = string.Empty;

    [JsonPropertyName("scope")]
    public string Scope { get; set; } = "https://www.googleapis.com/auth/firebase.messaging";

    [JsonPropertyName("aud")]
    public string Aud { get; set; } = string.Empty;

    [JsonPropertyName("iat")]
    public long Iat { get; set; }

    [JsonPropertyName("exp")]
    public long Exp { get; set; }
}

internal sealed class FcmSendRequest
{
    [JsonPropertyName("message")]
    public FcmMessagePayload Message { get; set; } = new();
}

internal sealed class FcmMessagePayload
{
    [JsonPropertyName("token")]
    public string Token { get; set; } = string.Empty;

    [JsonPropertyName("notification")]
    public FcmNotificationBlock Notification { get; set; } = new();

    [JsonPropertyName("data")]
    [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public Dictionary<string, string>? Data { get; set; }

    [JsonPropertyName("android")]
    [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public FcmAndroidConfig? Android { get; set; }

    [JsonPropertyName("apns")]
    [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
    public FcmApnsConfig? Apns { get; set; }
}

internal sealed class FcmNotificationBlock
{
    [JsonPropertyName("title")]
    public string Title { get; set; } = string.Empty;

    [JsonPropertyName("body")]
    public string Body { get; set; } = string.Empty;
}

internal sealed class FcmAndroidConfig
{
    [JsonPropertyName("priority")]
    public string Priority { get; set; } = "HIGH";

    [JsonPropertyName("notification")]
    public FcmAndroidNotification Notification { get; set; } = new();
}

internal sealed class FcmAndroidNotification
{
    [JsonPropertyName("channel_id")]
    public string ChannelId { get; set; } = "moderation_alerts";
}

internal sealed class FcmApnsConfig
{
    [JsonPropertyName("headers")]
    public Dictionary<string, string> Headers { get; set; } = new(StringComparer.Ordinal);

    [JsonPropertyName("payload")]
    public FcmApnsPayload Payload { get; set; } = new();
}

internal sealed class FcmApnsPayload
{
    [JsonPropertyName("aps")]
    public FcmApnsAps Aps { get; set; } = new();
}

internal sealed class FcmApnsAps
{
    [JsonPropertyName("sound")]
    public string Sound { get; set; } = "default";

    [JsonPropertyName("interruption-level")]
    public string InterruptionLevel { get; set; } = "active";
}
