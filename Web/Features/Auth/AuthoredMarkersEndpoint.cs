using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Notifications;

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

public sealed class GetAuthoredSubmissionsEndpoint : EndpointWithoutRequest<AuthoredSubmissionsResponse>
{
    private readonly GetAuthoredMarkersRequestHandler handler;
    private readonly SubmissionOutcomeService outcomeService;

    public GetAuthoredSubmissionsEndpoint(
        GetAuthoredMarkersRequestHandler handler,
        SubmissionOutcomeService outcomeService)
    {
        this.handler = handler;
        this.outcomeService = outcomeService;
    }

    public override void Configure()
    {
        Get("auth/submissions");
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
        var outcomes = await outcomeService.GetActiveOutcomesForUserAsync(userId, ct);
        await Send.OkAsync(new AuthoredSubmissionsResponse
        {
            Markers = markers,
            Outcomes = outcomes
        }, ct);
    }
}

public sealed class DismissSubmissionOutcomeRequest
{
    public long Id { get; set; }
}

public sealed class DismissSubmissionOutcomeEndpoint : Endpoint<DismissSubmissionOutcomeRequest, EmptyResponse>
{
    private readonly SubmissionOutcomeService outcomeService;

    public DismissSubmissionOutcomeEndpoint(SubmissionOutcomeService outcomeService)
    {
        this.outcomeService = outcomeService;
    }

    public override void Configure()
    {
        Post("auth/submissions/outcomes/{id}/dismiss");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(DismissSubmissionOutcomeRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var dismissed = await outcomeService.DismissOutcomeAsync(userId, req.Id, ct);
        if (!dismissed)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.NoContentAsync(ct);
    }
}
