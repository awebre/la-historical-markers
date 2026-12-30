using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class GetMarkerById : PublicApiEndpoint<GetMarkerByIdRequest, MarkerDto>
{
    private readonly GetMarkerByIdRequestHandler handler;

    public GetMarkerById(GetMarkerByIdRequestHandler handler)
    {
        this.handler = handler;
    }

    public override void Configure()
    {
        Get("/markers/{Id}");
        base.Configure();
    }

    public override async Task HandleAsync(GetMarkerByIdRequest req, CancellationToken ct)
    {
        req.IncludeSubmitterInfo = User.IsModeratorOrAdmin();
        var marker = await handler.Send(req, ct);
        if (marker is null)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.OkAsync(marker, ct);
    }
}