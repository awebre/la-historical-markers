using System;

namespace LAHistoricalMarkers.Core.Settings;

public class NotificationSettings
{
    public const string DefaultDeepLinkBaseUrl = "lahm:///admin/marker/";
    public const string DefaultPhotosBaseUrl = "https://photos.lahistoricalmarkers.com/marker-photos";

    public string ToEmails { get; set; }

    /// <summary>Kept in server configuration only, so a stolen admin account cannot redirect the alerts.</summary>
    public string SecurityAlertEmails { get; set; } = string.Empty;

    public string Template { get; set; }

    public string DeepLinkBaseUrl { get; set; } = DefaultDeepLinkBaseUrl;

    public string PhotosBaseUrl { get; set; } = DefaultPhotosBaseUrl;

    public string[] ResolveSecurityAlertEmails() =>
        (string.IsNullOrWhiteSpace(SecurityAlertEmails) ? ToEmails ?? string.Empty : SecurityAlertEmails)
            .Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);

    public string ResolveDeepLinkBaseUrl() =>
        string.IsNullOrWhiteSpace(DeepLinkBaseUrl)
            ? DefaultDeepLinkBaseUrl
            : DeepLinkBaseUrl.Trim();

    public string ResolvePhotosBaseUrl() =>
        string.IsNullOrWhiteSpace(PhotosBaseUrl)
            ? DefaultPhotosBaseUrl
            : PhotosBaseUrl.Trim();
}