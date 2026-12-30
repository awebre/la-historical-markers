using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Markers;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class GetAuthoredMarkersEndpoint : EndpointWithoutRequest<List<MarkerDto>>
{
    private readonly GetAuthoredMarkersRequestHandler handler;

    public GetAuthoredMarkersEndpoint(GetAuthoredMarkersRequestHandler handler)
    {
        this.handler = handler;
    }

    public override void Configure()
    {
        Get("auth/authored-markers");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var markers = await handler.HandleAsync(userId, ct);
        await Send.OkAsync(markers, ct);
    }
}
