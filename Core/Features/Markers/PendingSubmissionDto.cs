namespace LaHistoricalMarkers.Core.Features.Markers;

public class PendingSubmissionDto
{
    public int Id { get; set; }

    public string Name { get; set; } = string.Empty;

    public string Description { get; set; } = string.Empty;

    public decimal Latitude { get; set; }

    public decimal Longitude { get; set; }

    public string? ImageFileName { get; set; }

    public string Type { get; set; } = string.Empty;

    public string DeepLinkBaseUrl { get; set; } = string.Empty;
}