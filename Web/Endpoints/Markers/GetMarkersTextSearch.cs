using FastEndpoints;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class GetMarkersTextSearch : PublicApiEndpoint<MarkerTextSearchRequest, IEnumerable<MarkerDto>>
{
    private readonly GetMarkerTextSearchRequestHandler handler;

    public GetMarkersTextSearch(GetMarkerTextSearchRequestHandler handler)
    {
        this.handler = handler;
    }

    public override void Configure()
    {
        Get("/markers/search/{search}", "/markers/search");
        base.Configure();
    }

    public override async Task<IEnumerable<MarkerDto>> ExecuteAsync(MarkerTextSearchRequest req, CancellationToken ct)
    {
        var markers = await handler.Send(new GetMarkerTextSearchRequest(req.Search, req.UserLocation), ct);
        return markers;
    }
}

public class MarkerTextSearchRequest
{
    public string? Search { get; set; }

    [QueryParam]
    public UserLocationDto? UserLocation { get; set; }
}