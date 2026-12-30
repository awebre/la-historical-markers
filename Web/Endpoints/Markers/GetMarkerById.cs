using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Moderation;
using Microsoft.AspNetCore.Authorization;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class GetMarkerById(GetMarkerByIdRequestHandler handler, IAuthorizationService authorizationService)
    : PublicApiEndpoint<GetMarkerByIdRequest, MarkerDto>
{
    public override void Configure()
    {
        Get("/markers/{Id}");
        base.Configure();
    }

    public override async Task HandleAsync(GetMarkerByIdRequest req, CancellationToken ct)
    {
        req.IncludeSubmitterInfo = User.Identity?.IsAuthenticated == true &&
            (await authorizationService.AuthorizeAsync(User, ModerationPolicies.ModerateMarkers)).Succeeded;
        var marker = await handler.Send(req, ct);
        if (marker is null)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.OkAsync(marker, ct);
    }
}