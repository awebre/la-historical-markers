namespace LAHistoricalMarkers.Core.Settings;

public class JwtSettings
{
    public string SigningKey { get; set; } = string.Empty;

    public string Issuer { get; set; } = "https://api.lahistoricalmarkers.com";

    public string Audience { get; set; } = "lahm-mobile";

    public int AccessTokenMinutes { get; set; } = 15;

    public int RefreshTokenDays { get; set; } = 30;

    public int MaxSessionLifetimeDays { get; set; } = 90;
}
