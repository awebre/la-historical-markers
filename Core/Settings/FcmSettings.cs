namespace LAHistoricalMarkers.Core.Settings;

public sealed class FcmSettings
{
    /// <summary>
    /// Firebase service account JSON (raw JSON or base64-encoded JSON) for FCM HTTP v1.
    /// Leave empty to disable push notifications gracefully.
    /// </summary>
    public string ServiceAccountJson { get; set; } = string.Empty;

    public bool IsConfigured => !string.IsNullOrWhiteSpace(ServiceAccountJson);
}
