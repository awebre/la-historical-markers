namespace LAHistoricalMarkers.Core.Settings;

public class NotificationSettings
{
    public const string DefaultDeepLinkBaseUrl = "lahm:///admin/marker/";

    public string ToEmails { get; set; }

    public string Template { get; set; }

    public string DeepLinkBaseUrl { get; set; } = DefaultDeepLinkBaseUrl;

    public string ResolveDeepLinkBaseUrl() =>
        string.IsNullOrWhiteSpace(DeepLinkBaseUrl)
            ? DefaultDeepLinkBaseUrl
            : DeepLinkBaseUrl.Trim();
}