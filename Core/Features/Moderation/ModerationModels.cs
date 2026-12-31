using System;
using System.Collections.Generic;
using LaHistoricalMarkers.Core.Features.Markers;

namespace LaHistoricalMarkers.Core.Features.Moderation;

public sealed class MarkerReportDto
{
    public int Id { get; set; }
    public int MarkerId { get; set; }
    public string MarkerName { get; set; } = string.Empty;
    public string ReportText { get; set; } = string.Empty;
    public DateTimeOffset CreatedAt { get; set; }
    public DateTimeOffset? ResolvedAt { get; set; }
    public Guid? ResolvedByUserId { get; set; }
}

public sealed class FeedbackItemDto
{
    public int Id { get; set; }
    public string? Email { get; set; }
    public string FeedbackText { get; set; } = string.Empty;
    public DateTimeOffset CreatedAt { get; set; }
    public bool IsReviewed { get; set; }
    public DateTimeOffset? ReviewedAt { get; set; }
    public Guid? ReviewedByUserId { get; set; }
}

public sealed class DuplicatePairDto
{
    public MarkerDto First { get; set; } = new();
    public MarkerDto Second { get; set; } = new();
    public double DistanceMeters { get; set; }
    public double NameSimilarity { get; set; }
    public double DescriptionSimilarity { get; set; }
    public string Confidence { get; set; } = "LOW";
    public string Reason { get; set; } = string.Empty;
    public bool IsDismissed { get; set; }
}

public sealed class DuplicateAuditResponseDto
{
    public int ScannedCount { get; set; }
    public List<DuplicatePairDto> Pairs { get; set; } = new();
}

public sealed class DuplicateCandidateDto
{
    public MarkerDto Marker { get; set; } = new();
    public double DistanceMeters { get; set; }
    public double NameSimilarity { get; set; }
    public double TextSimilarity { get; set; }
    public string Confidence { get; set; } = "LOW";
    public string Reason { get; set; } = string.Empty;
}

public sealed class MarkerDuplicateCheckResponseDto
{
    public List<DuplicateCandidateDto> Candidates { get; set; } = new();
    public List<MarkerDto> NearbyMarkers { get; set; } = new();
}

public sealed class DismissedPairRow
{
    public int MarkerIdA { get; set; }
    public int MarkerIdB { get; set; }
}

public sealed class MergeMarkersCommand
{
    public int TargetMarkerId { get; set; }
    public int SourceMarkerId { get; set; }
    public string Name { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public decimal Latitude { get; set; }
    public decimal Longitude { get; set; }
    public MarkerType Type { get; set; } = MarkerType.Official;
    public bool IsApproved { get; set; } = true;
    public List<string> KeepPhotoGuids { get; set; } = new();
    public string? PrimaryPhotoGuid { get; set; }
}

public enum MergeMarkersStatus
{
    Success,
    NotFound,
    InvalidRequest,
}

public sealed class MergeMarkersResult
{
    public MergeMarkersStatus Status { get; set; }
    public string? ErrorMessage { get; set; }
    public MarkerDto? MergedMarker { get; set; }
    public List<LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage> Notifications { get; set; } = new();
}

public sealed class DeleteMarkerResult
{
    public bool Forbidden { get; set; }
    public bool Deleted { get; set; }
    public LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? Notification { get; set; }
}

public sealed class ApprovalActionResult
{
    public ApprovalResultType ResultType { get; set; }
    public LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? Notification { get; set; }
}

internal sealed class MarkerTransitionRow
{
    public string ModerationStatus { get; set; } = string.Empty;
    public bool IsApproved { get; set; }
    public Guid? SubmittedByUserId { get; set; }
    public string? Name { get; set; }
    public string? ImageFileName { get; set; }
}

public sealed class PendingPhotoDto
{
    public int Id { get; set; }
    public string FileGuid { get; set; } = string.Empty;
    public int MarkerId { get; set; }
    public string MarkerName { get; set; } = string.Empty;
    public string? MarkerCoverFileName { get; set; }
    public bool HasSubmitter { get; set; }
    public string? SubmittedByDisplayName { get; set; }
    public DateTimeOffset CreatedAtUtc { get; set; }
}

public enum AddMarkerPhotosStatus
{
    Success,
    NotFound,
    InvalidRequest,
}

public sealed class AddMarkerPhotosResult
{
    public AddMarkerPhotosStatus Status { get; set; }
    public string? ErrorMessage { get; set; }
    public bool ApprovedImmediately { get; set; }
    public int AddedCount { get; set; }
    public List<LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage> Notifications { get; set; } = new();
}

public sealed class PhotoModerationActionResult
{
    public bool Found { get; set; }
    public int MarkerId { get; set; }
    public string? ValidationError { get; set; }
    public LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? Notification { get; set; }
}

internal sealed class PendingPhotoRow
{
    public int Id { get; set; }
    public string FileGuid { get; set; } = string.Empty;
    public int MarkerId { get; set; }
    public bool IsApproved { get; set; }
    public Guid? SubmittedByUserId { get; set; }
    public string MarkerName { get; set; } = string.Empty;
    public string? MarkerImageFileName { get; set; }
}
