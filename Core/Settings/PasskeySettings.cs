using System;

namespace LAHistoricalMarkers.Core.Settings;

public class PasskeySettings
{
    public string RpId { get; set; } = "api.lahistoricalmarkers.com";

    public string[] AllowedOrigins { get; set; } = Array.Empty<string>();

    public string[] AppleAppIds { get; set; } =
    {
        "694EQ53NPH.com.austinwebre.lahistoricalmarkers"
    };

    public string AndroidPackageName { get; set; } = "com.austinwebre.lahistoricalmarkers.v2";

    public string[] AndroidSha256Fingerprints { get; set; } = Array.Empty<string>();
}
