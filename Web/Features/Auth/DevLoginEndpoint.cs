#if DEBUG
using System.Net;
using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;
using Microsoft.Data.SqlClient;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class DevLoginRequest
{
    public string? UserName { get; set; }
    public string? DisplayName { get; set; }
    public string? Role { get; set; }
}

public sealed class DevLoginEndpoint : Endpoint<DevLoginRequest, AuthTokenResponse>
{
    private readonly IHostEnvironment environment;
    private readonly IConfiguration configuration;
    private readonly DapperUserStore userStore;
    private readonly SessionService sessionService;

    public DevLoginEndpoint(
        IHostEnvironment environment,
        IConfiguration configuration,
        DapperUserStore userStore,
        SessionService sessionService)
    {
        this.environment = environment;
        this.configuration = configuration;
        this.userStore = userStore;
        this.sessionService = sessionService;
    }

    public override void Configure()
    {
        Post("auth/dev-login");
        AllowAnonymous();
    }

    public override async Task HandleAsync(DevLoginRequest req, CancellationToken ct)
    {
        if (!environment.IsEnvironment("local") && !environment.IsEnvironment("Testing"))
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        // Only allow direct loopback callers (rejects LAN/Tailscale-proxied traffic).
        var remoteIp = HttpContext.Connection.RemoteIpAddress;
        var hasForwardedHeader = HttpContext.Request.Headers.ContainsKey("X-Forwarded-For")
            || HttpContext.Request.Headers.ContainsKey("Forwarded");
        if (remoteIp is null || !IPAddress.IsLoopback(remoteIp) || hasForwardedHeader)
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        // Never allow dev-login against a remote/production SQL Server (H3).
        var connectionString = configuration.GetConnectionString("DefaultConnection");
        if (!IsLocalDatabaseConnectionString(connectionString))
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        var userName = string.IsNullOrWhiteSpace(req.UserName) ? "local-admin" : req.UserName.Trim();
        if (!userName.StartsWith("local-", StringComparison.OrdinalIgnoreCase))
        {
            AddError("Local dev usernames must start with 'local-'.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var displayName = string.IsNullOrWhiteSpace(req.DisplayName) ? "Local Dev Admin" : req.DisplayName.Trim();
        var role = string.IsNullOrWhiteSpace(req.Role) || !AuthRoles.IsValid(req.Role)
            ? AuthRoles.Admin
            : AuthRoles.Normalize(req.Role);

        var (success, error, user, roles) = await userStore.EnsureLocalDevUserAsync(userName, displayName, role, ct);
        if (!success || user is null)
        {
            AddError(error ?? "Unable to sign in with local dev account.");
            await Send.ErrorsAsync(403, ct);
            return;
        }

        var response = await sessionService.CreateSessionAsync(
            user,
            roles,
            "Local Dev",
            ct,
            passkeyVerifiedAt: DateTimeOffset.UtcNow);
        await Send.OkAsync(response, ct);
    }

    private static bool IsLocalDatabaseConnectionString(string? connectionString)
    {
        if (string.IsNullOrWhiteSpace(connectionString))
        {
            return false;
        }

        try
        {
            var builder = new SqlConnectionStringBuilder(connectionString);
            var dataSource = builder.DataSource?.Trim();
            if (string.IsNullOrWhiteSpace(dataSource))
            {
                return false;
            }

            if (dataSource.StartsWith("tcp:", StringComparison.OrdinalIgnoreCase))
            {
                dataSource = dataSource[4..];
            }

            var commaIndex = dataSource.IndexOf(',');
            if (commaIndex >= 0)
            {
                dataSource = dataSource[..commaIndex];
            }

            var slashIndex = dataSource.IndexOf('\\');
            if (slashIndex >= 0)
            {
                dataSource = dataSource[..slashIndex];
            }

            dataSource = dataSource.Trim();
            return dataSource.Equals("localhost", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("127.0.0.1", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("::1", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("[::1]", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals(".", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("(local)", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("(localdb)", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("host.docker.internal", StringComparison.OrdinalIgnoreCase);
        }
        catch
        {
            return false;
        }
    }
}
#endif
