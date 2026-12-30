using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints;

public class MarkerApproval : OtpAuthenticedEndpoint<MarkerApprovalRequest, string>
{
    private readonly ModerationService moderationService;
    private readonly SubmissionOutcomeService submissionOutcomeService;

    public MarkerApproval(
        ModerationService moderationService,
        SubmissionOutcomeService submissionOutcomeService)
    {
        this.moderationService = moderationService;
        this.submissionOutcomeService = submissionOutcomeService;
    }

    public override void Configure()
    {
        Get("/markers/{markerId}/approval/{isApproved}");
        ConfigureMarkerAccess();
    }

    public override async Task<string> ExecuteAsync(MarkerApprovalRequest req, CancellationToken ct)
    {
        ApprovalActionResult result;
        if (User.IsModeratorOrAdmin())
        {
            Guid? actorUserId = User.TryGetUserId(out var parsedUserId) ? parsedUserId : null;
            result = await moderationService.ApproveOrRejectAsModeratorWithNotificationAsync(req.IsApproved, req.MarkerId, actorUserId, ct);
        }
        else
        {
            result = await moderationService.ApproveOrRejectWithNotificationAsync(req.IsApproved, req.MarkerId, req.Otp ?? string.Empty);
        }

        if (result.Notification is not null)
        {
            await submissionOutcomeService.EnqueueSubmissionUpdateBestEffortAsync(result.Notification);
        }

        return result.ResultType switch
        {
            ApprovalResultType.Accepted => "The submission was approved.",
            ApprovalResultType.Rejected => "The submission was rejected.",
            ApprovalResultType.Unauthenticated => "The token has expired or is invalid",
            _ => throw new ArgumentOutOfRangeException(),
        };
    }
}

public class MarkerApprovalRequest : BaseOtpRequest
{
    public int MarkerId { get; set; }

    public bool IsApproved { get; set; }
}