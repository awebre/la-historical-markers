using System.Security.Claims;
using System.Text;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.Web.Security;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Identity;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.IdentityModel.JsonWebTokens;
using Microsoft.IdentityModel.Tokens;

namespace LAHistoricalMarkers.Web.Features.Auth;

public static class AuthFeatureRegistration
{
    private const string LocalFallbackSigningKey = "local-dev-only-la-historical-markers-jwt-key-48b!";

    public static IServiceCollection AddAuthFeature(
        this IServiceCollection services,
        IConfiguration configuration,
        IHostEnvironment environment)
    {
        var jwtSettings = configuration.GetSection(nameof(JwtSettings)).Get<JwtSettings>() ?? new JwtSettings();
        var isLocal = environment.IsEnvironment("local");

        if (string.IsNullOrWhiteSpace(jwtSettings.SigningKey) ||
            Encoding.UTF8.GetByteCount(jwtSettings.SigningKey) < 32)
        {
            if (isLocal && string.IsNullOrWhiteSpace(jwtSettings.SigningKey))
            {
                jwtSettings.SigningKey = LocalFallbackSigningKey;
            }
            else
            {
                throw new InvalidOperationException(
                    "JwtSettings:SigningKey must be configured and at least 32 bytes long.");
            }
        }
        else if (!isLocal &&
            string.Equals(jwtSettings.SigningKey.Trim(), LocalFallbackSigningKey, StringComparison.Ordinal))
        {
            throw new InvalidOperationException(
                "The local development fallback JwtSettings:SigningKey must not be used outside the local environment.");
        }

        var passkeySettings = configuration.GetSection(nameof(PasskeySettings)).Get<PasskeySettings>() ?? new PasskeySettings();
        if (string.IsNullOrWhiteSpace(passkeySettings.RpId))
        {
            passkeySettings.RpId = "api.lahistoricalmarkers.com";
        }
        if (passkeySettings.AppleAppIds is null || passkeySettings.AppleAppIds.Length == 0)
        {
            passkeySettings.AppleAppIds = ["694EQ53NPH.com.austinwebre.lahistoricalmarkers"];
        }
        if (string.IsNullOrWhiteSpace(passkeySettings.AndroidPackageName))
        {
            passkeySettings.AndroidPackageName = "com.austinwebre.lahistoricalmarkers.v2";
        }
        var rawAndroidFingerprints = configuration[$"{nameof(PasskeySettings)}:{nameof(PasskeySettings.AndroidSha256Fingerprints)}"];
        if (!string.IsNullOrWhiteSpace(rawAndroidFingerprints))
        {
            passkeySettings.AndroidSha256Fingerprints = (passkeySettings.AndroidSha256Fingerprints ?? [])
                .Concat(rawAndroidFingerprints.Split([',', ';', '\n', '\r', ' '], StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToArray();
        }

        var authSettings = configuration.GetSection(nameof(AuthSettings)).Get<AuthSettings>() ?? new AuthSettings();

        services.AddSingleton(jwtSettings);
        services.AddSingleton(passkeySettings);
        services.AddSingleton(authSettings);

        services.AddScoped<DapperUserStore>();
        services.AddScoped<IUserStore<AppUser>>(sp => sp.GetRequiredService<DapperUserStore>());
        services.AddScoped<IUserPasskeyStore<AppUser>>(sp => sp.GetRequiredService<DapperUserStore>());

        services.AddIdentityCore<AppUser>(options =>
        {
            options.User.RequireUniqueEmail = false;
        });

        services.TryAddScoped<IPasskeyHandler<AppUser>, PasskeyHandler<AppUser>>();

        services.Configure<IdentityPasskeyOptions>(options =>
        {
            options.ServerDomain = passkeySettings.RpId;
            options.ResidentKeyRequirement = "required";
            options.UserVerificationRequirement = "required";
            options.ValidateOrigin = context => ValueTask.FromResult(
                !context.CrossOrigin &&
                PasskeyOriginValidator.IsOriginAllowed(context.Origin, passkeySettings, isLocal));
        });

        var jwtTokenService = new JwtTokenService(jwtSettings);
        services.AddSingleton(jwtTokenService);
        services.AddScoped<SessionService>();
        services.AddScoped<AccountDeletionService>();
        services.AddScoped<AuthChallengeService>();
        services.AddScoped<InviteService>();
        services.AddSingleton<SecurityAlertPublisher>();
        services.AddScoped<AdminSecurityAlerts>();
        services.AddScoped<BootstrapInviteSeeder>();
        services.AddScoped<IAuthorizationHandler, ActiveUserRoleHandler>();

        services.AddAuthentication(options =>
            {
                options.DefaultAuthenticateScheme = JwtBearerDefaults.AuthenticationScheme;
                options.DefaultChallengeScheme = JwtBearerDefaults.AuthenticationScheme;
            })
            .AddJwtBearer(options =>
            {
                options.Events = new JwtBearerEvents
                {
                    OnTokenValidated = async context =>
                    {
                        var store = context.HttpContext.RequestServices.GetRequiredService<DapperUserStore>();
                        if (context.Principal is null || !context.Principal.TryGetUserId(out var id) ||
                            await store.FindByGuidAsync(id, context.HttpContext.RequestAborted) is not { IsActive: true })
                            context.Fail("Account is no longer active.");
                    }
                };
                options.TokenValidationParameters = new TokenValidationParameters
                {
                    ValidateIssuer = true,
                    ValidIssuer = jwtSettings.Issuer,
                    ValidateAudience = true,
                    ValidAudience = jwtSettings.Audience,
                    ValidateIssuerSigningKey = true,
                    IssuerSigningKey = jwtTokenService.SigningKey,
                    ValidAlgorithms = [SecurityAlgorithms.HmacSha256],
                    ValidateLifetime = true,
                    ClockSkew = TimeSpan.FromSeconds(30),
                    RoleClaimType = ClaimTypes.Role,
                    NameClaimType = JwtRegisteredClaimNames.UniqueName
                };
            })
            .AddScheme<OtpAuthOptions, OtpAuthHandler>(OtpAuthOptions.Scheme, _ => { });

        services.AddAuthorization(options =>
        {
            options.AddPolicy(AuthPolicies.AuthenticatedUser, policy =>
            {
                policy.AddAuthenticationSchemes(JwtBearerDefaults.AuthenticationScheme);
                policy.RequireAuthenticatedUser();
            });

            options.AddPolicy(AuthPolicies.ManageUsers, policy =>
            {
                policy.AddAuthenticationSchemes(JwtBearerDefaults.AuthenticationScheme);
                policy.RequireAuthenticatedUser();
                policy.Requirements.Add(new ActiveUserRoleRequirement(Roles.Admin));
            });
        });

        return services;
    }
}
