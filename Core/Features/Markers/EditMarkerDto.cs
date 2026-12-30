using System.Collections.Generic;

namespace LaHistoricalMarkers.Core.Features.Markers;

public class EditMarkerDto
{
    public int Id { get; set; }

    public string Name { get; set; } = string.Empty;

    public string Description { get; set; } = string.Empty;

    public decimal Latitude { get; set; }

    public decimal Longitude { get; set; }

    public bool IsApproved { get; set; }

    public MarkerType Type { get; set; }

    /// <summary>
    /// Optional ordered list of approved photo GUIDs for moderator edits.
    /// When null, existing MarkerPhotos and ImageFileName are left untouched.
    /// </summary>
    public List<string>? PhotoGuids { get; set; }

    /// <summary>
    /// Optional primary/cover photo GUID (moved to index 0 of PhotoGuids when present).
    /// </summary>
    public string? PrimaryPhotoGuid { get; set; }
}