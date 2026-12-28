using LaHistoricalMarkers.Core.Features.Moderation;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Endpoints;

public class MarkerApproval : OtpAuthenticedEndpoint<MarkerApprovalRequest, string>
{
    private readonly ModerationService moderationService;
    public MarkerApproval(ModerationService moderationService)
    {
        this.moderationService = moderationService;
    }

    public override void Configure()
    {
        Get("/markers/{markerId}/approval/{isApproved}");
        ConfigureMarkerAccess();
    }

    public override async Task<string> ExecuteAsync(MarkerApprovalRequest req, CancellationToken ct)
    {
        var result = User.IsModeratorOrAdmin()
            ? await moderationService.ApproveOrRejectAsModeratorAsync(req.IsApproved, req.MarkerId, ct)
            : await moderationService.ApproveOrReject(req.IsApproved, req.MarkerId, req.Otp ?? string.Empty);
        return result switch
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