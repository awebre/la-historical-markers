using System;
using System.Collections.Generic;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Notifications;

public enum FcmDeliveryStatus
{
    Sent,
    Unregistered,
    Skipped,
    Failed
}

public sealed class FcmPushService : IDisposable
{
    private const string DefaultTokenUri = "https://oauth2.googleapis.com/token";
    private static readonly TimeSpan TokenRefreshBuffer = TimeSpan.FromMinutes(5);
    private static readonly TimeSpan RequestTimeout = TimeSpan.FromSeconds(15);

    private readonly HttpClient httpClient;
    private readonly ILogger<FcmPushService> logger;
    private readonly FcmServiceAccountCredentials? credentials;
    private readonly string fcmBaseUrl;
    private readonly SemaphoreSlim tokenLock = new(1, 1);

    private string? cachedAccessToken;
    private DateTimeOffset cachedAccessTokenExpiresAt = DateTimeOffset.MinValue;

    public bool IsConfigured => credentials is not null;

    public FcmPushService(
        HttpClient httpClient,
        FcmSettings settings,
        ILogger<FcmPushService> logger)
    {
        this.httpClient = httpClient;
        this.logger = logger;
        credentials = TryParseCredentials(settings.ServiceAccountJson, logger);
        fcmBaseUrl = string.IsNullOrWhiteSpace(settings.EndpointBaseUrl)
            ? "https://fcm.googleapis.com"
            : settings.EndpointBaseUrl.Trim().TrimEnd('/');
    }

    public async Task<FcmDeliveryStatus> SendToTokenAsync(
        string deviceToken,
        PushNotificationMessage message,
        CancellationToken cancellationToken = default)
    {
        if (credentials is null)
        {
            return FcmDeliveryStatus.Skipped;
        }

        if (string.IsNullOrWhiteSpace(deviceToken))
        {
            return FcmDeliveryStatus.Skipped;
        }

        var accessToken = await GetAccessTokenAsync(cancellationToken);
        if (string.IsNullOrWhiteSpace(accessToken))
        {
            return FcmDeliveryStatus.Failed;
        }

        var endpoint = $"{fcmBaseUrl}/v1/projects/{Uri.EscapeDataString(credentials.ProjectId)}/messages:send";
        var payload = new FcmSendRequest
        {
            Message = new FcmMessagePayload
            {
                Token = deviceToken,
                Notification = new FcmNotificationBlock
                {
                    Title = message.Title,
                    Body = message.Body
                },
                Data = message.Data.Count > 0 ? message.Data : null,
                Android = new FcmAndroidConfig
                {
                    Priority = "HIGH",
                    Notification = new FcmAndroidNotification
                    {
                        ChannelId = "moderation_alerts"
                    }
                },
                Apns = new FcmApnsConfig
                {
                    Headers = new Dictionary<string, string>(StringComparer.Ordinal)
                    {
                        ["apns-priority"] = "10",
                        ["apns-push-type"] = "alert"
                    },
                    Payload = new FcmApnsPayload
                    {
                        Aps = new FcmApnsAps
                        {
                            Sound = "default",
                            InterruptionLevel = "active"
                        }
                    }
                }
            }
        };

        using var request = new HttpRequestMessage(HttpMethod.Post, endpoint)
        {
            Content = JsonContent.Create(payload, MessageJsonContext.Default.FcmSendRequest)
        };
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", accessToken);

        using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        timeoutCts.CancelAfter(RequestTimeout);
        var requestToken = timeoutCts.Token;

        using var response = await httpClient.SendAsync(request, requestToken);
        if (response.IsSuccessStatusCode)
        {
            return FcmDeliveryStatus.Sent;
        }

        var errorBody = await response.Content.ReadAsStringAsync(requestToken);
        if (IsUnregisteredTokenError(response.StatusCode, errorBody))
        {
            logger.LogInformation("FCM reported unregistered device token; scheduling cleanup.");
            return FcmDeliveryStatus.Unregistered;
        }

        logger.LogError(
            "FCM HTTP v1 send failed with HTTP {StatusCode}: {ErrorBody}",
            (int)response.StatusCode,
            errorBody);
        return FcmDeliveryStatus.Failed;
    }

    private async Task<string?> GetAccessTokenAsync(CancellationToken cancellationToken)
    {
        if (credentials is null)
        {
            return null;
        }

        var now = DateTimeOffset.UtcNow;
        if (!string.IsNullOrEmpty(cachedAccessToken) && now + TokenRefreshBuffer < cachedAccessTokenExpiresAt)
        {
            return cachedAccessToken;
        }

        await tokenLock.WaitAsync(cancellationToken);
        try
        {
            now = DateTimeOffset.UtcNow;
            if (!string.IsNullOrEmpty(cachedAccessToken) && now + TokenRefreshBuffer < cachedAccessTokenExpiresAt)
            {
                return cachedAccessToken;
            }

            var tokenUri = string.IsNullOrWhiteSpace(credentials.TokenUri)
                ? DefaultTokenUri
                : credentials.TokenUri.Trim();

            var assertion = BuildSignedJwtAssertion(credentials, tokenUri, now);
            using var form = new FormUrlEncodedContent(new[]
            {
                new KeyValuePair<string, string>("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer"),
                new KeyValuePair<string, string>("assertion", assertion)
            });

            using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
            timeoutCts.CancelAfter(RequestTimeout);
            var requestToken = timeoutCts.Token;

            using var response = await httpClient.PostAsync(tokenUri, form, requestToken);
            if (!response.IsSuccessStatusCode)
            {
                var body = await response.Content.ReadAsStringAsync(requestToken);
                logger.LogError("Google OAuth token exchange for FCM failed with HTTP {StatusCode}: {Body}",
                    (int)response.StatusCode, body);
                return null;
            }

            var tokenResponse = await response.Content.ReadFromJsonAsync(
                MessageJsonContext.Default.FcmOAuthTokenResponse,
                requestToken);

            if (tokenResponse is null || string.IsNullOrWhiteSpace(tokenResponse.AccessToken))
            {
                logger.LogError("Google OAuth token exchange for FCM returned an empty access token.");
                return null;
            }

            var ttlSeconds = Math.Clamp(tokenResponse.ExpiresIn, 60, 3600);
            cachedAccessToken = tokenResponse.AccessToken;
            cachedAccessTokenExpiresAt = now.AddSeconds(ttlSeconds);
            return cachedAccessToken;
        }
        finally
        {
            tokenLock.Release();
        }
    }

    private static string BuildSignedJwtAssertion(
        FcmServiceAccountCredentials creds,
        string audience,
        DateTimeOffset now)
    {
        var headerJson = JsonSerializer.Serialize(new FcmJwtHeader(), MessageJsonContext.Default.FcmJwtHeader);
        var claimsJson = JsonSerializer.Serialize(
            new FcmJwtClaimSet
            {
                Iss = creds.ClientEmail,
                Aud = audience,
                Iat = now.ToUnixTimeSeconds(),
                Exp = now.AddHours(1).ToUnixTimeSeconds()
            },
            MessageJsonContext.Default.FcmJwtClaimSet);

        var signingInput = $"{Base64UrlEncode(Encoding.UTF8.GetBytes(headerJson))}.{Base64UrlEncode(Encoding.UTF8.GetBytes(claimsJson))}";

        using var rsa = RSA.Create();
        rsa.ImportFromPem(creds.PrivateKey);
        var signature = rsa.SignData(
            Encoding.UTF8.GetBytes(signingInput),
            HashAlgorithmName.SHA256,
            RSASignaturePadding.Pkcs1);

        return $"{signingInput}.{Base64UrlEncode(signature)}";
    }

    private static bool IsUnregisteredTokenError(HttpStatusCode statusCode, string errorBody)
    {
        if (statusCode == HttpStatusCode.NotFound &&
            errorBody.Contains("UNREGISTERED", StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }

        if (statusCode == HttpStatusCode.BadRequest &&
            errorBody.Contains("not a valid FCM registration token", StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }

        return false;
    }

    private static FcmServiceAccountCredentials? TryParseCredentials(
        string? rawSetting,
        ILogger<FcmPushService> logger)
    {
        if (string.IsNullOrWhiteSpace(rawSetting))
        {
            logger.LogInformation("Fcm:ServiceAccountJson is not configured; push notifications are disabled.");
            return null;
        }

        var trimmed = rawSetting.Trim();
        string jsonText;
        if (trimmed.StartsWith('{'))
        {
            jsonText = trimmed;
        }
        else
        {
            try
            {
                jsonText = Encoding.UTF8.GetString(Convert.FromBase64String(trimmed));
            }
            catch (FormatException ex)
            {
                logger.LogError(ex, "Fcm:ServiceAccountJson is neither raw JSON nor valid base64; push notifications disabled.");
                return null;
            }
        }

        try
        {
            var creds = JsonSerializer.Deserialize(jsonText, MessageJsonContext.Default.FcmServiceAccountCredentials);
            if (creds is null ||
                string.IsNullOrWhiteSpace(creds.ProjectId) ||
                string.IsNullOrWhiteSpace(creds.ClientEmail) ||
                string.IsNullOrWhiteSpace(creds.PrivateKey))
            {
                logger.LogError("Fcm:ServiceAccountJson is missing project_id, client_email, or private_key; push notifications disabled.");
                return null;
            }

            // Validate PEM upfront so misconfiguration surfaces clearly in logs.
            using var rsa = RSA.Create();
            rsa.ImportFromPem(creds.PrivateKey);

            logger.LogInformation("FCM HTTP v1 push notifications enabled for Firebase project {ProjectId}.", creds.ProjectId);
            return creds;
        }
        catch (Exception ex)
        {
            logger.LogError(ex, "Failed to parse Fcm:ServiceAccountJson; push notifications disabled.");
            return null;
        }
    }

    private static string Base64UrlEncode(byte[] data) =>
        Convert.ToBase64String(data)
            .TrimEnd('=')
            .Replace('+', '-')
            .Replace('/', '_');

    public void Dispose()
    {
        tokenLock.Dispose();
    }
}
