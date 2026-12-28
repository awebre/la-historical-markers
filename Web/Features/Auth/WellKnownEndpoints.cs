using System.Text.Json;
using LAHistoricalMarkers.Core.Settings;

namespace LAHistoricalMarkers.Web.Features.Auth;

public static class WellKnownEndpoints
{
    public static WebApplication MapWellKnownAuthEndpoints(this WebApplication app)
    {
        app.MapGet("/.well-known/apple-app-site-association", (PasskeySettings settings) =>
        {
            var payload = new
            {
                applinks = new
                {
                    details = new[]
                    {
                        new
                        {
                            appIDs = settings.AppleAppIds,
                            components = new[]
                            {
                                new Dictionary<string, string> { ["/"] = "/invite" },
                                new Dictionary<string, string> { ["/"] = "/invite/*" }
                            }
                        }
                    }
                },
                webcredentials = new
                {
                    apps = settings.AppleAppIds
                }
            };
            var json = JsonSerializer.Serialize(payload);
            return Results.Content(json, "application/json");
        }).AllowAnonymous();

        app.MapGet("/invite", () =>
        {
            const string html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1" />
                  <title>LA Historical Markers Invite</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #FAF6F0; color: #24180F; margin: 0; padding: 32px 20px; }
                    main { max-width: 480px; margin: 40px auto; background: #FFFFFF; border: 1px solid #E5D9C7; border-radius: 16px; padding: 24px; }
                    h1 { font-size: 22px; margin: 0 0 12px; color: #432812; }
                    p { line-height: 1.5; color: #5C4736; margin: 0 0 12px; }
                  </style>
                </head>
                <body>
                  <main>
                    <h1>Open in LA Historical Markers</h1>
                    <p>To redeem your invite, open the <strong>LA Historical Markers</strong> app on your iPhone or Android device, go to <strong>More &rarr; Account &amp; Moderation &rarr; Have an invite code?</strong>, and enter the code from your email.</p>
                  </main>
                </body>
                </html>
                """;
            return Results.Content(html, "text/html; charset=utf-8");
        }).AllowAnonymous();

        app.MapGet("/.well-known/assetlinks.json", (PasskeySettings settings) =>
        {
            var payload = new[]
            {
                new
                {
                    relation = new[]
                    {
                        "delegate_permission/common.handle_all_urls",
                        "delegate_permission/common.get_login_creds"
                    },
                    target = new
                    {
                        @namespace = "android_app",
                        package_name = settings.AndroidPackageName,
                        sha256_cert_fingerprints = settings.AndroidSha256Fingerprints ?? Array.Empty<string>()
                    }
                }
            };
            var json = JsonSerializer.Serialize(payload);
            return Results.Content(json, "application/json");
        }).AllowAnonymous();

        return app;
    }
}
