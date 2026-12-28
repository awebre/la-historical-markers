using LaHistoricalMarkers.Core.Features.Authentication;
using LAHistoricalMarkers.Web.Features.Auth;
using Microsoft.AspNetCore.Authorization;

namespace LAHistoricalMarkers.Web.Security.Policies;

public class MarkerAccessHandler : AuthorizationHandler<MarkerAccessPolicyRequirement>
{
    private readonly OtpAuthService authService;
    private readonly DapperUserStore userStore;
    private readonly IHttpContextAccessor httpContextAccessor;

    public MarkerAccessHandler(
        IHttpContextAccessor httpContextAccessor,
        OtpAuthService authService,
        DapperUserStore userStore)
    {
        this.httpContextAccessor = httpContextAccessor;
        this.authService = authService;
        this.userStore = userStore;
    }

    protected override async Task HandleRequirementAsync(AuthorizationHandlerContext context, MarkerAccessPolicyRequirement requirement)
    {
        if (context.User.Identity?.IsAuthenticated == true &&
            context.User.TryGetUserId(out var userId) &&
            await userStore.HasActiveRoleAsync(userId, [Roles.Admin, Roles.Moderator]))
        {
            context.Succeed(requirement);
            return;
        }

        var otp = context.User.FindFirst(c => c.Type == OtpAuthOptions.OtpClaimType);
        if (otp is null)
        {
            return;
        }

        var rawMarkerId = httpContextAccessor.HttpContext?.GetRouteValue("markerId")?.ToString()
            ?? httpContextAccessor.HttpContext?.GetRouteValue("id")?.ToString();

        if (int.TryParse(rawMarkerId, out var markerId))
        {
            var isValid = await authService.IsOtpValidForMarkerId(markerId, otp.Value);
            if (isValid)
            {
                context.Succeed(requirement);
            }
        }
    }
}