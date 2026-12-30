using FastEndpoints;
using FluentValidation;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class SubmitMarker : PublicApiEndpoint<SubmitMarkerRequest, PendingSubmissionDto>
{
    private readonly SubmitMarkerRequestHandler handler;

    public SubmitMarker(
        SubmitMarkerRequestHandler handler)
    {
        this.handler = handler;
    }

    public override void Configure()
    {
        Post("/markers");
        base.Configure();
    }

    public override async Task HandleAsync(SubmitMarkerRequest req, CancellationToken ct)
    {
        // Only associate the creator from a verified JWT (never from request body).
        // Applies to anonymous passkey accounts as well as Moderator/Admin accounts when they create a marker.
        req.SubmittedByUserId = User.Identity?.IsAuthenticated == true && User.TryGetUserId(out var userId)
            ? userId
            : null;

        try
        {
            var result = await handler.Send(req, ct);
            await Send.OkAsync(result, ct);
        }
        catch (DuplicateMarkerPhotoException ex)
        {
            AddError(ex.Message);
            await Send.ErrorsAsync(400, ct);
        }
    }
}

public class MarkerSubmissionValidator : Validator<SubmitMarkerRequest>
{
    public MarkerSubmissionValidator()
    {
        RuleFor(x => x.Name)
            .NotEmpty()
            .WithMessage("Name is required")
            .MaximumLength(256)
            .WithMessage("Name must be 256 characters or fewer");

        RuleFor(x => x.Description)
            .NotEmpty()
            .WithMessage("Description is required")
            .MaximumLength(20000)
            .WithMessage("Description must be 20,000 characters or fewer");

        RuleFor(x => x.ImageGuids)
            .Must(guids => guids is null || guids.Count <= SubmitMarkerRequestHandler.MaxPhotosPerMarker)
            .WithMessage($"At most {SubmitMarkerRequestHandler.MaxPhotosPerMarker} photos may be attached");
    }
}