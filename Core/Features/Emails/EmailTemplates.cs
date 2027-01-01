using System;
using System.Globalization;
using System.Net;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;

namespace LaHistoricalMarkers.Core.Features.Emails;

public static class EmailTemplates
{
    private static string WrapHtml(string kicker, string heading, string innerHtml) =>
        $$"""
        <!DOCTYPE html>
        <html lang="en">
        <body style="margin:0;padding:24px;background-color:#F0E7DA;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#231911;">
          <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:580px;margin:0 auto;background-color:#FAF6F0;border:1px solid #D7C8B5;border-radius:16px;overflow:hidden;">
            <tr>
              <td style="background-color:#432812;padding:20px 28px;border-bottom:2px solid #C89B54;">
                <div style="font-size:11px;font-weight:700;letter-spacing:0.14em;text-transform:uppercase;color:#D8A962;">{{WebUtility.HtmlEncode(kicker)}}</div>
                <div style="margin-top:4px;font-family:Georgia,'Times New Roman',serif;font-size:22px;font-weight:700;color:#FAF6F0;">{{WebUtility.HtmlEncode(heading)}}</div>
              </td>
            </tr>
            <tr>
              <td style="padding:26px 28px;font-size:15px;line-height:1.6;color:#231911;">
                {{innerHtml}}
              </td>
            </tr>
            <tr>
              <td style="padding:14px 28px;background-color:#F3ECE0;border-top:1px solid #D7C8B5;font-size:12px;color:#6E5C4C;">
                Louisiana Historical Markers · <a href="https://lahistoricalmarkers.com" style="color:#5C3A1E;text-decoration:underline;">lahistoricalmarkers.com</a>
              </td>
            </tr>
          </table>
        </body>
        </html>
        """;

    public static (string Text, string Html) BuildInviteEmail(
        string targetRole,
        string code,
        string inviteLink,
        DateTimeOffset expiresAt)
    {
        var expiryText = $"{expiresAt:yyyy-MM-dd HH:mm} UTC";
        var text =
            $"You have been invited as a {targetRole} on Louisiana Historical Markers.\n\n" +
            $"Invite Code: {code}\n" +
            $"Open in app: {inviteLink}\n\n" +
            $"This invite code expires in 24 hours (at {expiryText}).";

        var encodedRole = WebUtility.HtmlEncode(targetRole);
        var encodedCode = WebUtility.HtmlEncode(code);
        var encodedLink = WebUtility.HtmlEncode(inviteLink);
        var encodedExpiry = WebUtility.HtmlEncode(expiryText);

        var inner =
            $"""
            <p style="margin:0 0 16px 0;">You have been invited as a <strong>{encodedRole}</strong> on Louisiana Historical Markers.</p>
            <div style="margin:20px 0;padding:18px;background-color:#F3ECE0;border:1.5px solid #C89B54;border-radius:12px;text-align:center;">
              <div style="font-size:11px;font-weight:700;letter-spacing:0.14em;text-transform:uppercase;color:#6E5C4C;">One-Time Invite Code</div>
              <div style="margin-top:6px;font-family:ui-monospace,SFMono-Regular,Menlo,Monaco,Consolas,monospace;font-size:26px;font-weight:700;letter-spacing:0.08em;color:#432812;">{encodedCode}</div>
            </div>
            <p style="margin:20px 0;text-align:center;">
              <a href="{encodedLink}" style="display:inline-block;padding:12px 24px;background-color:#5C3A1E;color:#FAF6F0;text-decoration:none;font-weight:600;border-radius:999px;">Accept Invite in App</a>
            </p>
            <p style="margin:16px 0 0 0;font-size:13px;color:#6E5C4C;">Or open LA Historical Markers → More → Account &amp; Moderation → <em>Have an invite code?</em> and enter the code above.</p>
            <p style="margin:12px 0 0 0;font-size:13px;color:#6E5C4C;">This invite expires in 24 hours (at {encodedExpiry}).</p>
            """;

        return (text, WrapHtml("Louisiana Historical Markers", "You're Invited", inner));
    }

    public static (string Text, string Html) BuildApprovalEmail(
        ApprovalRequestDto request,
        string photosBaseUrl)
    {
        var deepLink = $"{request.DeepLinkBaseUrl}{request.Id}?otp={Uri.EscapeDataString(request.Otp ?? string.Empty)}";
        var lat = request.Latitude.ToString("0.######", CultureInfo.InvariantCulture);
        var lng = request.Longitude.ToString("0.######", CultureInfo.InvariantCulture);
        var mapsUrl = $"https://maps.google.com/?q={lat},{lng}";
        var photoUrl = string.IsNullOrWhiteSpace(request.ImageFileName)
            ? null
            : $"{photosBaseUrl.TrimEnd('/')}/{Uri.EscapeDataString(request.ImageFileName.Trim())}";

        var text =
            $"New marker submission pending review (#{request.Id})\n\n" +
            $"Name: {request.Name}\n" +
            $"Type: {request.Type}\n" +
            $"Location: {lat}, {lng} ({mapsUrl})\n\n" +
            $"Description:\n{request.Description}\n\n" +
            (photoUrl is not null ? $"Photo: {photoUrl}\n\n" : string.Empty) +
            $"Review in app: {deepLink}";

        var photoHtml = photoUrl is null
            ? string.Empty
            : $"""<div style="margin:0 0 18px 0;"><img src="{WebUtility.HtmlEncode(photoUrl)}" alt="Submitted marker photo" style="display:block;width:100%;max-height:360px;object-fit:cover;border-radius:12px;border:1px solid #D7C8B5;" /></div>""";

        var inner =
            $"""
            {photoHtml}
            <p style="margin:0 0 6px 0;font-size:12px;font-weight:700;letter-spacing:0.12em;text-transform:uppercase;color:#6E5C4C;">Marker #{request.Id} · {WebUtility.HtmlEncode(request.Type.ToString())}</p>
            <h2 style="margin:0 0 12px 0;font-family:Georgia,'Times New Roman',serif;font-size:21px;color:#432812;">{WebUtility.HtmlEncode(request.Name ?? "(Untitled)")}</h2>
            <p style="margin:0 0 16px 0;white-space:pre-line;color:#231911;">{WebUtility.HtmlEncode(request.Description ?? string.Empty)}</p>
            <p style="margin:0 0 20px 0;font-size:13px;color:#6E5C4C;">Coordinates: <a href="{WebUtility.HtmlEncode(mapsUrl)}" style="color:#5C3A1E;">{lat}, {lng}</a></p>
            <p style="margin:0;text-align:center;">
              <a href="{WebUtility.HtmlEncode(deepLink)}" style="display:inline-block;padding:12px 24px;background-color:#1E6B3A;color:#FAF6F0;text-decoration:none;font-weight:600;border-radius:999px;">Review in App</a>
            </p>
            """;

        return (text, WrapHtml("Moderation Queue", "New Marker Submission", inner));
    }

    public static (string Text, string Html) BuildUserReportEmail(int markerId, string report, string deepLink)
    {
        var text = $"The following marker was reported: #{markerId}\n\nThe user reports:\n{report}\n\n{deepLink}";
        var inner =
            $"""
            <p style="margin:0 0 12px 0;">Marker <strong>#{markerId}</strong> was flagged by a user:</p>
            <div style="margin:0 0 20px 0;padding:16px;background-color:#F3ECE0;border-left:4px solid #C0483A;border-radius:8px;white-space:pre-line;">{WebUtility.HtmlEncode(report)}</div>
            <p style="margin:0;text-align:center;">
              <a href="{WebUtility.HtmlEncode(deepLink)}" style="display:inline-block;padding:12px 24px;background-color:#5C3A1E;color:#FAF6F0;text-decoration:none;font-weight:600;border-radius:999px;">Inspect Marker in App</a>
            </p>
            """;
        return (text, WrapHtml("Moderation Alert", $"User Report · Marker #{markerId}", inner));
    }

    public static (string Text, string Html) BuildFeedbackEmail(string? senderEmail, string feedback)
    {
        var fromLabel = string.IsNullOrWhiteSpace(senderEmail) ? "an anonymous user" : senderEmail.Trim();
        var text = $"You have new feedback from {fromLabel}:\n\n{feedback}";
        var inner =
            $"""
            <p style="margin:0 0 12px 0;">New in-app feedback from <strong>{WebUtility.HtmlEncode(fromLabel)}</strong>:</p>
            <div style="margin:0;padding:16px;background-color:#F3ECE0;border-left:4px solid #C89B54;border-radius:8px;white-space:pre-line;">{WebUtility.HtmlEncode(feedback)}</div>
            """;
        return (text, WrapHtml("Community Feedback", "New User Feedback", inner));
    }

    public static (string Text, string Html) BuildSecurityAlertEmail(SecurityAlertQueueMessage alert)
    {
        var when = alert.OccurredAt.ToUniversalTime().ToString("MMMM d, yyyy h:mm:ss tt 'UTC'", CultureInfo.InvariantCulture);
        const string advice = "If you did not expect this, sign in and review the invites and passkeys now.";
        var text = $"{alert.Action}\n\n{alert.Details}\n\nBy: {alert.Actor}\nWhen: {when}\n\n{advice}";
        var inner =
            $"""
            <div style="margin:0 0 16px 0;padding:16px;background-color:#F3ECE0;border-left:4px solid #C0483A;border-radius:8px;">{WebUtility.HtmlEncode(alert.Details)}</div>
            <p style="margin:0 0 4px 0;"><strong>By:</strong> {WebUtility.HtmlEncode(alert.Actor)}</p>
            <p style="margin:0 0 16px 0;"><strong>When:</strong> {WebUtility.HtmlEncode(when)}</p>
            <p style="margin:0;">{advice}</p>
            """;
        return (text, WrapHtml("Security Alert", alert.Action, inner));
    }
}
