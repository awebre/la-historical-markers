namespace LAHistoricalMarkers.Core.Settings;

public class NotificationSettings
{
    public const string DefaultDeepLinkBaseUrl = "lahm:///admin/marker/";
    public const string DefaultPhotosBaseUrl = "https://photos.lahistoricalmarkers.com/marker-photos";

    public string ToEmails { get; set; }

    public string Template { get; set; }

    public string DeepLinkBaseUrl { get; set; } = DefaultDeepLinkBaseUrl;

    public string PhotosBaseUrl { get; set; } = DefaultPhotosBaseUrl;

    public string ResolveDeepLinkBaseUrl() =>
        string.IsNullOrWhiteSpace(DeepLinkBaseUrl)
            ? DefaultDeepLinkBaseUrl
            : DeepLinkBaseUrl.Trim();

    public string ResolvePhotosBaseUrl() =>
        string.IsNullOrWhiteSpace(PhotosBaseUrl)
            ? DefaultPhotosBaseUrl
            : PhotosBaseUrl.Trim();
}