using System;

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
