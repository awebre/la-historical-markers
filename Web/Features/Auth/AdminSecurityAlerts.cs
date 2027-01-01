using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Notifications;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class AdminSecurityAlerts(
    DapperUserStore userStore,
    SecurityAlertPublisher publisher,
    ILogger<AdminSecurityAlerts> logger)
{
    public Task InviteCreatedAsync(Guid actorId, InviteSummaryDto invite) =>
        PublishAsync("Invite created", actorId, $"{invite.Email} was invited as {invite.TargetRole}.");

    public Task InviteResentAsync(Guid actorId, InviteSummaryDto invite) =>
        PublishAsync("Invite sent again", actorId, $"The {invite.TargetRole} invite for {invite.Email} was sent again.");

    public Task InviteRevokedAsync(Guid actorId, InviteSummaryDto invite) =>
        PublishAsync("Invite revoked", actorId, $"The {invite.TargetRole} invite for {invite.Email} was revoked.");

    public Task InviteAcceptedAsync(AppUser user, IReadOnlyList<string> roles) =>
        publisher.PublishAsync("Invite accepted", Describe(user), $"{Describe(user)} now has the {RoleList(roles)} role.");

    public Task UserDeactivatedAsync(Guid actorId, AppUser? target, Guid targetId, IReadOnlyList<string> roles) =>
        PublishAsync("User deactivated", actorId,
            $"{(target is null ? targetId.ToString() : Describe(target))} ({RoleList(roles)}) was deactivated.");

    public Task PasskeyAddedAsync(AppUser user, IReadOnlyList<string> roles, string passkeyName) =>
        PublishForStaffAsync("Passkey added", user, roles, $"Passkey \"{passkeyName}\" was added to");

    public Task PasskeyRemovedAsync(AppUser user, IReadOnlyList<string> roles) =>
        PublishForStaffAsync("Passkey removed", user, roles, "A passkey was removed from");

    public Task DeviceLinkCodeCreatedAsync(AppUser user, IReadOnlyList<string> roles) =>
        PublishForStaffAsync("Device link code created", user, roles, "A code that can add a new device was created for");

    public Task AccountDeletedAsync(AppUser user, IReadOnlyList<string> roles) =>
        PublishForStaffAsync("Account deleted", user, roles, "The owner deleted");

    private Task PublishForStaffAsync(string action, AppUser user, IReadOnlyList<string> roles, string change) =>
        roles.Any(AuthRoles.IsValid)
            ? publisher.PublishAsync(action, Describe(user), $"{change} the {RoleList(roles)} account {Describe(user)}.")
            : Task.CompletedTask;

    private async Task PublishAsync(string action, Guid actorId, string details)
    {
        var actor = actorId.ToString();
        try
        {
            if (await userStore.FindByGuidAsync(actorId, CancellationToken.None) is { } user)
            {
                actor = Describe(user);
            }
        }
        catch (Exception ex)
        {
            logger.LogError(ex, "Could not load the actor {ActorId} for a security alert.", actorId);
        }

        await publisher.PublishAsync(action, actor, details);
    }

    private static string RoleList(IReadOnlyList<string> roles) =>
        roles.Count == 0 ? "Explorer" : string.Join(" and ", roles);

    private static string Describe(AppUser user) =>
        string.IsNullOrWhiteSpace(user.DisplayName) || user.DisplayName == user.UserName
            ? user.UserName
            : $"{user.DisplayName} ({user.UserName})";
}
