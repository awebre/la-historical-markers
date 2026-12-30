namespace LAHistoricalMarkers.Core.Settings;

public sealed class FcmSettings
{
    /// <summary>
    /// Firebase service account JSON (raw JSON or base64-encoded JSON) for FCM HTTP v1.
    /// Leave empty to disable push notifications gracefully.
    /// </summary>
    public string ServiceAccountJson { get; set; } = string.Empty;

    /// <summary>
    /// Optional base URL override for FCM HTTP v1 (e.g. local mock server in automated tests).
    /// Defaults to https://fcm.googleapis.com when empty.
    /// </summary>
    public string EndpointBaseUrl { get; set; } = string.Empty;

    public bool IsConfigured => !string.IsNullOrWhiteSpace(ServiceAccountJson);
}
