using System;
using System.Collections.Generic;
using System.Linq;
using LAHistoricalMarkers.Core.Settings;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public static class PasskeyOriginValidator
{
    public static bool IsOriginAllowed(string? origin, PasskeySettings settings, bool isLocalEnvironment)
    {
        if (string.IsNullOrWhiteSpace(origin))
        {
            return false;
        }

        var trimmed = origin.Trim();

        // 1. Standard HTTPS origin for configured RpId (Web & iOS Associated Domains)
        if (!string.IsNullOrWhiteSpace(settings.RpId))
        {
            var expectedHttps = $"https://{settings.RpId.Trim()}";
            if (string.Equals(trimmed, expectedHttps, StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }

            if (isLocalEnvironment &&
                string.Equals(settings.RpId.Trim(), "localhost", StringComparison.OrdinalIgnoreCase) &&
                Uri.TryCreate(trimmed, UriKind.Absolute, out var uri) &&
                string.Equals(uri.Host, "localhost", StringComparison.OrdinalIgnoreCase) &&
                (uri.Scheme == Uri.UriSchemeHttp || uri.Scheme == Uri.UriSchemeHttps))
            {
                return true;
            }
        }

        // 2. Explicitly configured AllowedOrigins (e.g. Tailscale HTTPS hostnames or custom origins)
        if (settings.AllowedOrigins is { Length: > 0 })
        {
            foreach (var allowed in settings.AllowedOrigins)
            {
                if (string.IsNullOrWhiteSpace(allowed)) continue;
                var candidate = allowed.Trim();
                if (candidate.StartsWith("android:apk-key-hash:", StringComparison.Ordinal))
                {
                    if (string.Equals(trimmed, candidate, StringComparison.Ordinal))
                    {
                        return true;
                    }
                }
                else if (string.Equals(trimmed, candidate, StringComparison.OrdinalIgnoreCase))
                {
                    return true;
                }
            }
        }

        // 3. Android native Credential Manager origins: android:apk-key-hash:<base64url(sha256)>
        if (trimmed.StartsWith("android:apk-key-hash:", StringComparison.Ordinal) &&
            settings.AndroidSha256Fingerprints is { Length: > 0 })
        {
            foreach (var fingerprint in settings.AndroidSha256Fingerprints)
            {
                var expectedAndroidOrigin = TryBuildAndroidOrigin(fingerprint);
                if (expectedAndroidOrigin is not null &&
                    string.Equals(trimmed, expectedAndroidOrigin, StringComparison.Ordinal))
                {
                    return true;
                }
            }
        }

        return false;
    }

    public static string? TryBuildAndroidOrigin(string? sha256Fingerprint)
    {
        if (string.IsNullOrWhiteSpace(sha256Fingerprint))
        {
            return null;
        }

        var hex = new string(sha256Fingerprint.Where(Uri.IsHexDigit).ToArray());
        if (hex.Length != 64)
        {
            return null;
        }

        var bytes = Convert.FromHexString(hex);
        var base64Url = Base64UrlEncode(bytes);
        return $"android:apk-key-hash:{base64Url}";
    }

    public static string Base64UrlEncode(byte[] bytes) =>
        Convert.ToBase64String(bytes)
            .TrimEnd('=')
            .Replace('+', '-')
            .Replace('/', '_');

    public static byte[] Base64UrlDecode(string input)
    {
        var padded = input.Replace('-', '+').Replace('_', '/');
        switch (padded.Length % 4)
        {
            case 2: padded += "=="; break;
            case 3: padded += "="; break;
        }

        return Convert.FromBase64String(padded);
    }
}
