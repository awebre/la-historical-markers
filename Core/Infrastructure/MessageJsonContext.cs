using System;
using System.Text.Json.Serialization;
using System.Text.Json.Serialization.Metadata;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.Feedback;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;

namespace LaHistoricalMarkers.Core.Infrastructure;

// Queue messages use the original PascalCase JSON inside a base64 envelope.
[JsonSerializable(typeof(InviteEmailQueueMessage))]
[JsonSerializable(typeof(SubmissionStatusUpdateQueueMessage))]
[JsonSerializable(typeof(SecurityAlertQueueMessage))]
[JsonSerializable(typeof(RejectMarkerRequest))]
[JsonSerializable(typeof(ResubmitMarkerRequest))]
[JsonSerializable(typeof(PriorRejectionMatchDto))]
[JsonSerializable(typeof(System.Collections.Generic.List<PriorRejectionMatchDto>))]
[JsonSerializable(typeof(PendingSubmissionDto))]
[JsonSerializable(typeof(UserReportDto))]
[JsonSerializable(typeof(UserFeedbackDto))]
[JsonSerializable(typeof(ResendEmailService.ResendEmailRequest))]
[JsonSerializable(typeof(FcmServiceAccountCredentials))]
[JsonSerializable(typeof(FcmOAuthTokenResponse))]
[JsonSerializable(typeof(FcmJwtHeader))]
[JsonSerializable(typeof(FcmJwtClaimSet))]
[JsonSerializable(typeof(FcmSendRequest))]
internal partial class MessageJsonContext : JsonSerializerContext
{
    public static JsonTypeInfo<T> For<T>() =>
        Default.GetTypeInfo(typeof(T)) as JsonTypeInfo<T>
        ?? throw new NotSupportedException($"Unknown queue message type {typeof(T)}.");
}
