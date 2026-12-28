using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Feedback;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.Web.Endpoints.Configuration;

namespace LAHistoricalMarkers.Web.Endpoints;

public class PostFeedback : PublicApiEndpoint<FeedbackRequest, EmptyResponse>
{
    private readonly QueueService queueService;
    private readonly QueueSettings queueSettings;
    private readonly ModerationService moderationService;

    public PostFeedback(
        QueueService queueService,
        QueueSettings queueSettings,
        ModerationService moderationService)
    {
        this.queueService = queueService;
        this.queueSettings = queueSettings;
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Post("/feedback");
        base.Configure();
    }

    private const int MaxFeedbackLength = 4000;
    private const int MaxEmailLength = 256;

    public override async Task HandleAsync(FeedbackRequest req, CancellationToken ct)
    {
        var feedback = req.Feedback?.Trim() ?? string.Empty;
        if (string.IsNullOrWhiteSpace(feedback))
        {
            AddError(r => r.Feedback, "Feedback text is required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        if (feedback.Length > MaxFeedbackLength)
        {
            AddError(r => r.Feedback, $"Feedback must be {MaxFeedbackLength} characters or fewer.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var email = string.IsNullOrWhiteSpace(req.Email) ? null : req.Email.Trim();
        if (email is not null && email.Length > MaxEmailLength)
        {
            AddError(r => r.Email, $"Email must be {MaxEmailLength} characters or fewer.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        req.Email = email;
        req.Feedback = feedback;
        await moderationService.RecordUserFeedbackAsync(email, feedback, ct);
        await queueService.SendMessage<UserFeedbackDto>(req, queueSettings.UserFeedbackEmailQueue);
        await Send.OkAsync(ct);
    }
}

public class FeedbackRequest : UserFeedbackDto
{
}