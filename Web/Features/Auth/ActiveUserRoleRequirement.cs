using LaHistoricalMarkers.Core.Features.Authentication;
using Microsoft.AspNetCore.Authorization;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class ActiveUserRoleRequirement : IAuthorizationRequirement
{
    public ActiveUserRoleRequirement(params string[] allowedRoles)
    {
        AllowedRoles = allowedRoles;
    }

    public IReadOnlyCollection<string> AllowedRoles { get; }
}

public sealed class ActiveUserRoleHandler : AuthorizationHandler<ActiveUserRoleRequirement>
{
    private readonly DapperUserStore userStore;

    public ActiveUserRoleHandler(DapperUserStore userStore)
    {
        this.userStore = userStore;
    }

    protected override async Task HandleRequirementAsync(
        AuthorizationHandlerContext context,
        ActiveUserRoleRequirement requirement)
    {
        if (context.User.Identity?.IsAuthenticated != true ||
            !context.User.TryGetUserId(out var userId))
        {
            return;
        }

        if (await userStore.HasActiveRoleAsync(userId, requirement.AllowedRoles))
        {
            context.Succeed(requirement);
        }
    }
}
