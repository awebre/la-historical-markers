using FastEndpoints;
using LaHistoricalMarkers.Core.Features.MarkerPhotos;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Moderation;
using MediatR;
using Microsoft.AspNetCore.Authorization;

namespace LAHistoricalMarkers.Web.Endpoints.MarkerPhotos;

public class DeleteMarkerPhotoEndpointRequest
{
    public Guid PhotoHandle { get; set; }
}

public class DeleteMarkerPhoto : PublicApiEndpoint<DeleteMarkerPhotoEndpointRequest, EmptyResponse>
{
    private readonly IMediator mediator;
    private readonly IAuthorizationService authorizationService;

    public DeleteMarkerPhoto(IMediator mediator, IAuthorizationService authorizationService)
    {
        this.mediator = mediator;
        this.authorizationService = authorizationService;
    }

    public override void Configure()
    {
        Delete("/marker-photos/{PhotoHandle}");
        base.Configure();
    }

    public override async Task HandleAsync(DeleteMarkerPhotoEndpointRequest req, CancellationToken ct)
    {
        var isModerator = User.Identity?.IsAuthenticated == true &&
            (await authorizationService.AuthorizeAsync(User, ModerationPolicies.ModerateMarkers)).Succeeded;

        var outcome = await mediator.Send(
            new DeleteMarkerPhotoRequest
            {
                PhotoHandle = req.PhotoHandle,
                IsModerator = isModerator
            },
            ct);

        if (outcome == DeleteMarkerPhotoOutcome.Forbidden)
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        await Send.OkAsync(EmptyResponse.Instance, ct);
    }
}