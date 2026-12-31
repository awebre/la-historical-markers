using FastEndpoints;
using FluentValidation;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class GetMarkersByRegion : PublicApiEndpoint<MarkersByRegionRequest, IEnumerable<MarkerDto>>
{
    private readonly GetMarkersByRegionRequestHandler handler;

    public GetMarkersByRegion(GetMarkersByRegionRequestHandler handler)
    {
        this.handler = handler;
    }

    public override void Configure()
    {
        Get("/markers", "/markers/region");
        base.Configure();
    }

    public override async Task<IEnumerable<MarkerDto>> ExecuteAsync(MarkersByRegionRequest req, CancellationToken ct)
    {
        var results = await handler.Send(
            new GetMarkersByRegionRequest(req.Region!, req.UserLocation, req.TypeFilters),
            ct);
        return results;
    }
}

public class MarkersByRegionRequest
{
    [QueryParam]
    public RegionDto? Region { get; set; } //Validation rules mean that this should never be null

    [QueryParam]
    public UserLocationDto? UserLocation { get; set; }

    [QueryParam]
    public MarkerType[]? TypeFilters { get; set; }
}

public class MarkersByRegionRequestValidator : Validator<MarkersByRegionRequest>
{
    public MarkersByRegionRequestValidator()
    {
        RuleFor(x => x.Region)
            .NotNull();
    }
}