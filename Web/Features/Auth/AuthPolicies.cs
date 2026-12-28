using System.Security.Claims;
using LaHistoricalMarkers.Core.Features.Authentication;
using Microsoft.IdentityModel.JsonWebTokens;

namespace LAHistoricalMarkers.Web.Features.Auth;

public static class Roles
{
    public const string Admin = AuthRoles.Admin;
    public const string Moderator = AuthRoles.Moderator;
}

public static class AuthPolicies
{
    public const string AuthenticatedUser = nameof(AuthenticatedUser);
    public const string ManageUsers = nameof(ManageUsers);
}

internal sealed record AuthError(string Code, string Message);

internal static class AuthResponses
{
    public static Task WriteReauthRequiredAsync(this HttpResponse response, CancellationToken ct)
    {
        response.StatusCode = StatusCodes.Status403Forbidden;
        return response.WriteAsJsonAsync(
            new AuthError("reauth_required", "Please verify your passkey again to continue."),
            WebJsonContext.Default.AuthError, contentType: null, cancellationToken: ct);
    }
}

public static class ClaimsPrincipalExtensions
{
    public static readonly TimeSpan DefaultStepUpMaxAge = TimeSpan.FromMinutes(5);

    public static bool TryGetUserId(this ClaimsPrincipal user, out Guid userId)
    {
        var raw = user.FindFirstValue(JwtRegisteredClaimNames.Sub)
            ?? user.FindFirstValue(ClaimTypes.NameIdentifier);
        return Guid.TryParse(raw, out userId);
    }

    public static bool IsModeratorOrAdmin(this ClaimsPrincipal user) =>
        user.IsInRole(Roles.Admin) || user.IsInRole(Roles.Moderator);

    public static bool HasRecentPasskeyAuth(this ClaimsPrincipal user, TimeSpan? maxAge = null)
    {
        var raw = user.FindFirstValue(JwtRegisteredClaimNames.AuthTime);
        if (string.IsNullOrWhiteSpace(raw) || !long.TryParse(raw, out var unixSeconds))
        {
            return false;
        }

        var verifiedAt = DateTimeOffset.FromUnixTimeSeconds(unixSeconds);
        var window = maxAge ?? DefaultStepUpMaxAge;
        var now = DateTimeOffset.UtcNow;
        return verifiedAt <= now.AddMinutes(1) && (now - verifiedAt) <= window;
    }
}
