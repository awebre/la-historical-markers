using System.Collections.Concurrent;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Aspire.Hosting;
using Aspire.Hosting.ApplicationModel;
using Aspire.Hosting.Testing;
using LaHistoricalMarkers.Core.Features.Authentication;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;
using Microsoft.Extensions.DependencyInjection;
using Xunit;

namespace LAHistoricalMarkers.IntegrationTests;

/// <summary>
/// Shared Aspire isolated test fixture that boots SQL Server, Azurite, Migrator, Web (Debug or Native AOT),
/// QueueWorkers (Debug or Native AOT), and a local mock FCM HTTP v1 server with zero port conflicts
/// against the developer's local Aspire stack and automatic container teardown on DisposeAsync.
/// </summary>
public sealed class AspireTestFixture : IAsyncLifetime
{
    private DistributedApplication? app;
    private MockFcmServer? mockFcm;

    public HttpClient ApiClient { get; private set; } = null!;
    public Uri ApiBaseUri { get; private set; } = null!;
    public string SqlConnectionString { get; private set; } = string.Empty;
    public string BlobConnectionString { get; private set; } = string.Empty;
    public MockFcmServer MockFcm => mockFcm ?? throw new InvalidOperationException("MockFcm not started.");
    public bool IsAotMode { get; private set; }

    public async Task InitializeAsync()
    {
        mockFcm = new MockFcmServer();
        mockFcm.Start();

        var aotWeb = Environment.GetEnvironmentVariable("LAHM_AOT_WEB_BIN");
        var aotWorkers = Environment.GetEnvironmentVariable("LAHM_AOT_WORKERS_BIN");
        IsAotMode = !string.IsNullOrWhiteSpace(aotWeb) && File.Exists(aotWeb);

        Environment.SetEnvironmentVariable("LAHM_ISOLATED_TEST", "1");
        Environment.SetEnvironmentVariable("LAHM_TEST_FCM_SA_JSON", mockFcm.ServiceAccountJson);
        Environment.SetEnvironmentVariable("LAHM_TEST_FCM_BASE_URL", mockFcm.BaseUrl);

        var appHost = await DistributedApplicationTestingBuilder.CreateAsync<Projects.LAHistoricalMarkers_AppHost>(
            ["--isolated"]);

        appHost.Services.ConfigureHttpClientDefaults(clientBuilder =>
        {
            clientBuilder.AddStandardResilienceHandler();
        });

        app = await appHost.BuildAsync();
        await app.StartAsync();

        var notificationService = app.Services.GetRequiredService<ResourceNotificationService>();
        using var startupCts = new CancellationTokenSource(TimeSpan.FromMinutes(3));
        await notificationService.WaitForResourceAsync("api", KnownResourceStates.Running, startupCts.Token);
        await notificationService.WaitForResourceAsync("workers", KnownResourceStates.Running, startupCts.Token);

        ApiBaseUri = app.GetEndpoint("api", "http");
        ApiClient = new HttpClient { BaseAddress = ApiBaseUri, Timeout = TimeSpan.FromSeconds(30) };
        SqlConnectionString = await app.GetConnectionStringAsync("LaHistoricalMarkers", startupCts.Token)
            ?? throw new InvalidOperationException("Unable to resolve test SQL connection string.");
        BlobConnectionString = await app.GetConnectionStringAsync("blobs", startupCts.Token)
            ?? throw new InvalidOperationException("Unable to resolve test blob connection string.");

        // Wait until /api responds 200 OK
        for (var i = 0; i < 40; i++)
        {
            try
            {
                using var health = await ApiClient.GetAsync("/api", startupCts.Token);
                if (health.IsSuccessStatusCode) break;
            }
            catch
            {
                // Startup still warming up
            }
            await Task.Delay(250, startupCts.Token);
        }
    }

    public async Task DisposeAsync()
    {
        ApiClient?.Dispose();
        if (app is not null)
        {
            await app.DisposeAsync();
        }
        mockFcm?.Dispose();
        Environment.SetEnvironmentVariable("LAHM_ISOLATED_TEST", null);
        Environment.SetEnvironmentVariable("LAHM_TEST_FCM_SA_JSON", null);
        Environment.SetEnvironmentVariable("LAHM_TEST_FCM_BASE_URL", null);
    }

    /// <summary>
    /// Creates an authenticated user directly in the isolated test DB and signs a valid local JWT
    /// (works identically in both Debug and Native AOT modes where dev-login is compiled out).
    /// </summary>
    public async Task<(Guid UserId, string AccessToken)> CreateTestUserAsync(
        string userName,
        string displayName,
        params string[] roles)
    {
        var (userId, freshToken, _) = await CreateTestUserWithStaleTokenAsync(userName, displayName, roles);
        return (userId, freshToken);
    }

    /// <summary>Also returns a token whose passkey check is too old for step-up endpoints.</summary>
    public async Task<(Guid UserId, string AccessToken, string StaleAccessToken)> CreateTestUserWithStaleTokenAsync(
        string userName,
        string displayName,
        params string[] roles)
    {
        var userId = Guid.NewGuid();
        var securityStamp = Guid.NewGuid().ToString("N");

        await using var conn = new SqlConnection(SqlConnectionString);
        await conn.OpenAsync();
        await using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = """
                INSERT INTO [dbo].[Users] ([Id], [UserName], [DisplayName], [SecurityStamp], [IsActive], [CreatedAt])
                VALUES (@Id, @UserName, @DisplayName, @SecurityStamp, 1, SYSUTCDATETIME());
                """;
            cmd.Parameters.AddWithValue("@Id", userId);
            cmd.Parameters.AddWithValue("@UserName", userName);
            cmd.Parameters.AddWithValue("@DisplayName", displayName);
            cmd.Parameters.AddWithValue("@SecurityStamp", securityStamp);
            await cmd.ExecuteNonQueryAsync();
        }

        foreach (var role in roles)
        {
            await using var roleCmd = conn.CreateCommand();
            roleCmd.CommandText = "INSERT INTO [dbo].[UserRoles] ([UserId], [Role]) VALUES (@UserId, @Role);";
            roleCmd.Parameters.AddWithValue("@UserId", userId);
            roleCmd.Parameters.AddWithValue("@Role", role);
            await roleCmd.ExecuteNonQueryAsync();
        }

        var jwtService = new JwtTokenService(new JwtSettings
        {
            SigningKey = "local-dev-only-la-historical-markers-jwt-key-48b!",
        });
        var appUser = new AppUser
        {
            Id = userId,
            UserName = userName,
            DisplayName = displayName,
            SecurityStamp = securityStamp,
            IsActive = true,
            CreatedAt = DateTimeOffset.UtcNow,
        };
        var (jwt, _) = jwtService.CreateAccessToken(appUser, roles, passkeyVerifiedAt: DateTimeOffset.UtcNow);
        var (staleJwt, _) = jwtService.CreateAccessToken(appUser, roles, passkeyVerifiedAt: DateTimeOffset.UtcNow.AddHours(-1));
        return (userId, jwt, staleJwt);
    }

    public HttpRequestMessage AuthedRequest(HttpMethod method, string path, string accessToken, object? jsonBody = null)
    {
        var req = new HttpRequestMessage(method, path);
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", accessToken);
        if (jsonBody is not null)
        {
            req.Content = JsonContent.Create(jsonBody);
        }
        return req;
    }
}

[CollectionDefinition(Name)]
public sealed class AspireIntegrationCollection : ICollectionFixture<AspireTestFixture>
{
    public const string Name = "AspireIntegration";
}

/// <summary>
/// Lightweight local HTTP server emulating Google OAuth2 token exchange + FCM HTTP v1 send,
/// capturing every push payload sent by QueueWorkers without ever contacting Google.
/// </summary>
public sealed class MockFcmServer : IDisposable
{
    private readonly HttpListener listener = new();
    private readonly CancellationTokenSource cts = new();
    private Task? loopTask;

    public string BaseUrl { get; }
    public string ServiceAccountJson { get; }
    public ConcurrentQueue<CapturedFcmPush> CapturedPushes { get; } = new();
    public ConcurrentDictionary<string, bool> UnregisteredTokens { get; } = new(StringComparer.Ordinal);

    public MockFcmServer()
    {
        var port = GetFreePort();
        BaseUrl = $"http://127.0.0.1:{port}";
        listener.Prefixes.Add($"{BaseUrl}/");

        using var rsa = RSA.Create(2048);
        var privateKeyPem = rsa.ExportPkcs8PrivateKeyPem();
        ServiceAccountJson = JsonSerializer.Serialize(new Dictionary<string, string>
        {
            ["type"] = "service_account",
            ["project_id"] = "lahm-test-project",
            ["private_key_id"] = "test-key-id",
            ["private_key"] = privateKeyPem,
            ["client_email"] = "test@lahm-test-project.iam.gserviceaccount.com",
            ["token_uri"] = $"{BaseUrl}/oauth2/token",
        });
    }

    public void Start()
    {
        listener.Start();
        loopTask = Task.Run(AcceptLoopAsync);
    }

    private async Task AcceptLoopAsync()
    {
        while (!cts.IsCancellationRequested)
        {
            HttpListenerContext ctx;
            try
            {
                ctx = await listener.GetContextAsync();
            }
            catch
            {
                break;
            }

            try
            {
                var path = ctx.Request.Url?.AbsolutePath ?? "";
                using var reader = new StreamReader(ctx.Request.InputStream, Encoding.UTF8);
                var body = await reader.ReadToEndAsync();

                if (path.Equals("/oauth2/token", StringComparison.OrdinalIgnoreCase))
                {
                    var tokenResp = """{"access_token":"mock-fcm-access-token","expires_in":3600,"token_type":"Bearer"}""";
                    await WriteJsonAsync(ctx.Response, 200, tokenResp);
                }
                else if (path.EndsWith("/messages:send", StringComparison.OrdinalIgnoreCase))
                {
                    using var doc = JsonDocument.Parse(body);
                    var msg = doc.RootElement.GetProperty("message");
                    var token = msg.GetProperty("token").GetString() ?? "";
                    var title = msg.TryGetProperty("notification", out var notif) && notif.TryGetProperty("title", out var t)
                        ? t.GetString() ?? ""
                        : "";
                    var msgBody = msg.TryGetProperty("notification", out var notif2) && notif2.TryGetProperty("body", out var b)
                        ? b.GetString() ?? ""
                        : "";
                    var data = new Dictionary<string, string>(StringComparer.Ordinal);
                    if (msg.TryGetProperty("data", out var dataEl) && dataEl.ValueKind == JsonValueKind.Object)
                    {
                        foreach (var prop in dataEl.EnumerateObject())
                        {
                            data[prop.Name] = prop.Value.GetString() ?? "";
                        }
                    }

                    CapturedPushes.Enqueue(new CapturedFcmPush(token, title, msgBody, data));

                    if (UnregisteredTokens.ContainsKey(token))
                    {
                        await WriteJsonAsync(
                            ctx.Response,
                            404,
                            """{"error":{"code":404,"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}""");
                    }
                    else
                    {
                        await WriteJsonAsync(ctx.Response, 200, """{"name":"projects/lahm-test-project/messages/mock-1"}""");
                    }
                }
                else
                {
                    ctx.Response.StatusCode = 404;
                    ctx.Response.Close();
                }
            }
            catch
            {
                try { ctx.Response.StatusCode = 500; ctx.Response.Close(); } catch { }
            }
        }
    }

    private static async Task WriteJsonAsync(HttpListenerResponse response, int statusCode, string json)
    {
        var bytes = Encoding.UTF8.GetBytes(json);
        response.StatusCode = statusCode;
        response.ContentType = "application/json";
        response.ContentLength64 = bytes.Length;
        await response.OutputStream.WriteAsync(bytes);
        response.Close();
    }

    private static int GetFreePort()
    {
        using var tcp = new System.Net.Sockets.TcpListener(IPAddress.Loopback, 0);
        tcp.Start();
        return ((IPEndPoint)tcp.LocalEndpoint).Port;
    }

    public void Dispose()
    {
        cts.Cancel();
        try { listener.Stop(); } catch { }
        try { listener.Close(); } catch { }
        cts.Dispose();
    }
}

public sealed record CapturedFcmPush(
    string DeviceToken,
    string Title,
    string Body,
    Dictionary<string, string> Data);
