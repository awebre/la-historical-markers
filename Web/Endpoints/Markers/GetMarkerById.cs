using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Moderation;
using Microsoft.AspNetCore.Authorization;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class GetMarkerById(GetMarkerByIdRequestHandler handler, IAuthorizationService authorizationService,
    OtpAuthService otpAuthService)
    : PublicApiEndpoint<GetMarkerByIdRequest, MarkerDto>
{
    public override void Configure()
    {
        Get("/markers/{Id}");
        base.Configure();
    }

    public override async Task HandleAsync(GetMarkerByIdRequest req, CancellationToken ct)
    {
        req.ViewerId = User.TryGetUserId(out var viewerId) ? viewerId : null;
        req.IncludeSubmitterInfo = User.Identity?.IsAuthenticated == true &&
            (await authorizationService.AuthorizeAsync(User, ModerationPolicies.ModerateMarkers)).Succeeded;
        var otp = Query<string>("otp", isRequired: false);
        req.HasValidOtp = !string.IsNullOrWhiteSpace(otp) &&
            await otpAuthService.IsOtpValidForMarkerId(req.Id, otp);
        var marker = await handler.Send(req, ct);
        if (marker is null)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.OkAsync(marker, ct);
    }
}