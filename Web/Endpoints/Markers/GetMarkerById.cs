using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;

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

    public override async Task<MarkerDto> ExecuteAsync(GetMarkerByIdRequest req, CancellationToken ct)
    {
        return await handler.Send(req, ct);
    }
}