using FastEndpoints;
using FluentValidation;
using LaHistoricalMarkers.Core.Features.Markers;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using MediatR;

namespace LAHistoricalMarkers.Web.Endpoints.Markers;

public class SubmitMarker : PublicApiEndpoint<SubmitMarkerRequest, PendingSubmissionDto>
{
    private readonly IMediator mediator;

    public SubmitMarker(
        IMediator mediator)
    {
        this.mediator = mediator;
    }

    public override void Configure()
    {
        Post("/markers");
        base.Configure();
    }

    public override async Task HandleAsync(SubmitMarkerRequest req, CancellationToken ct)
    {
        try
        {
            var result = await mediator.Send(req, ct);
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