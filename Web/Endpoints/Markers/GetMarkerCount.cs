using FastEndpoints;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class GetMarkerCount : PublicApiEndpoint<EmptyRequest, int>
{
    private readonly GetMarkerCountQueryHandler handler;

    public GetMarkerCount(GetMarkerCountQueryHandler handler)
    {
        this.handler = handler;
    }

    public override void Configure()
    {
        Get("/markers/count");
        base.Configure();
    }

    public override Task<int> ExecuteAsync(EmptyRequest req, CancellationToken ct)
    {
        HttpContext.Response.Headers.AccessControlAllowOrigin = "https://lahistoricalmarkers.com";
        HttpContext.Response.Headers.CacheControl = "public, max-age=300";
        return handler.Send(new GetMarkerCountQuery(), ct);
    }
}