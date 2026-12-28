using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Moderation;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class GetUserFeedbackRequest
{
    [QueryParam]
    public bool IncludeReviewed { get; set; } = false;
}

public sealed class GetUserFeedbackEndpoint : Endpoint<GetUserFeedbackRequest, List<FeedbackItemDto>>
{
    private readonly ModerationService moderationService;

    public GetUserFeedbackEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Get("moderation/feedback");
        Policies(ModerationPolicies.ViewFeedback);
    }

    public override async Task HandleAsync(GetUserFeedbackRequest req, CancellationToken ct)
    {
        var feedback = await moderationService.GetUserFeedbackAsync(req.IncludeReviewed, ct);
        await Send.OkAsync(feedback, ct);
    }
}

public sealed class ReviewUserFeedbackRequest
{
    public int Id { get; set; }
}

public sealed class ReviewUserFeedbackEndpoint : Endpoint<ReviewUserFeedbackRequest, EmptyResponse>
{
    private readonly ModerationService moderationService;

    public ReviewUserFeedbackEndpoint(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Post("moderation/feedback/{id}/review");
        Policies(ModerationPolicies.ViewFeedback);
    }

    public override async Task HandleAsync(ReviewUserFeedbackRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var userId))
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        var reviewed = await moderationService.ReviewUserFeedbackAsync(req.Id, userId, ct);
        if (!reviewed)
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        await Send.OkAsync(ct);
    }
}
