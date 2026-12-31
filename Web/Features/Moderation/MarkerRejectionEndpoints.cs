using FastEndpoints;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.Web.Features.Auth;

namespace LAHistoricalMarkers.Web.Features.Moderation;

public sealed class RejectMarkerEndpoint(ModerationService moderation, SubmissionOutcomeService outcomes)
    : Endpoint<RejectMarkerRequest, MarkerDto>
{
    public override void Configure()
    {
        Post("moderation/markers/{id}/reject");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(RejectMarkerRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var actor)) { await Send.UnauthorizedAsync(ct); return; }
        if (req.ModeratorNote?.Length > SubmissionOutcomeService.MaxModeratorNoteLength)
            ThrowError("Moderator note must be at most 500 characters.");

        var (marker, error, notification) = await moderation.RejectAsync(req.Id, actor, req.ModeratorNote, ct);
        if (error == TransitionError.Missing) { await Send.NotFoundAsync(ct); return; }
        if (error == TransitionError.Conflict)
        {
            AddError("This marker has already been reviewed and cannot be rejected.");
            await Send.ErrorsAsync(409, ct);
            return;
        }
        if (notification is not null) await outcomes.EnqueueSubmissionUpdateBestEffortAsync(notification);
        await Send.OkAsync(marker!, ct);
    }
}

public sealed class RejectedMarkersEndpoint(ModerationService moderation) : EndpointWithoutRequest<List<MarkerDto>>
{
    public override void Configure()
    {
        Get("moderation/rejected");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(CancellationToken ct) =>
        await Send.OkAsync(await moderation.GetRejectedMarkersAsync(ct), ct);
}

public sealed class PriorRejectionsEndpoint(ModerationService moderation) : EndpointWithoutRequest<List<PriorRejectionMatchDto>>
{
    public override void Configure()
    {
        Get("moderation/markers/{id}/prior-rejections");
        Policies(ModerationPolicies.ModerateMarkers);
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        var matches = await moderation.PriorRejectionsAsync(Route<int>("id"), ct);
        if (matches is null) { await Send.NotFoundAsync(ct); return; }
        await Send.OkAsync(matches, ct);
    }
}

public sealed class ResubmitMarkerEndpoint(ModerationService moderation, ImageStorageService storage,
    QueueService queue, QueueSettings settings, NotificationSettings notifications)
    : Endpoint<ResubmitMarkerRequest, MarkerDto>
{
    public override void Configure()
    {
        Put("auth/submissions/{id}");
        Policies(AuthPolicies.AuthenticatedUser);
    }

    public override async Task HandleAsync(ResubmitMarkerRequest req, CancellationToken ct)
    {
        if (!User.TryGetUserId(out var owner)) { await Send.UnauthorizedAsync(ct); return; }
        if (string.IsNullOrWhiteSpace(req.Name) || req.Name.Length > 256 || string.IsNullOrWhiteSpace(req.Description)
            || req.Description.Length > 20000 || req.Latitude is < -90 or > 90 || req.Longitude is < -180 or > 180 || !Enum.IsDefined(req.Type))
            ThrowError("Provide a valid marker name, description, location and type.");

        var (marker, error) = await moderation.ResubmitAsync(req, owner, storage, ct);
        switch (error)
        {
            case TransitionError.Missing: await Send.NotFoundAsync(ct); return;
            case TransitionError.Forbidden: await Send.ForbiddenAsync(ct); return;
            case TransitionError.Conflict:
                AddError("Only rejected markers can be resubmitted.");
                await Send.ErrorsAsync(409, ct);
                return;
            case TransitionError.InvalidPhoto: ThrowError("Provide up to ten distinct, available photo GUIDs."); return;
        }
        await queue.SendMessage(new PendingSubmissionDto
        {
            Id = req.Id, Name = req.Name, Description = req.Description,
            Latitude = req.Latitude, Longitude = req.Longitude, Type = req.Type.ToString(),
            ImageFileName = marker!.ImageFileName, DeepLinkBaseUrl = notifications.ResolveDeepLinkBaseUrl()
        }, settings.ApprovalEmailQueue);
        await Send.OkAsync(marker, ct);
    }
}
