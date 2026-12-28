using LAHistoricalMarkers.Web.Features.Auth;
using LAHistoricalMarkers.Web.Security;
using LAHistoricalMarkers.Web.Security.Policies;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Authorization;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public static class ModerationFeatureRegistration
{
    public static IServiceCollection AddModerationFeature(this IServiceCollection services)
    {
        services.AddHttpContextAccessor();
        services.AddScoped<IAuthorizationHandler, MarkerAccessHandler>();

        services.AddAuthorization(options =>
        {
            options.AddPolicy(ModerationPolicies.ModerateMarkers, policy =>
            {
                policy.AddAuthenticationSchemes(JwtBearerDefaults.AuthenticationScheme);
                policy.RequireAuthenticatedUser();
                policy.Requirements.Add(new ActiveUserRoleRequirement(Roles.Admin, Roles.Moderator));
            });

            options.AddPolicy(ModerationPolicies.ViewFeedback, policy =>
            {
                policy.AddAuthenticationSchemes(JwtBearerDefaults.AuthenticationScheme);
                policy.RequireAuthenticatedUser();
                policy.Requirements.Add(new ActiveUserRoleRequirement(Roles.Admin, Roles.Moderator));
            });

            options.AddPolicy(CustomPolicies.MarkerAccess, policy =>
            {
                policy.AddAuthenticationSchemes(JwtBearerDefaults.AuthenticationScheme, OtpAuthOptions.Scheme);
                policy.Requirements.Add(new MarkerAccessPolicyRequirement());
            });
        });

        return services;
    }
}
