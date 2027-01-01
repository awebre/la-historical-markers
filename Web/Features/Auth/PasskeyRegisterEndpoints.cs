using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;
using Microsoft.AspNetCore.Identity;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class PasskeyRegisterOptionsRequest
{
    public string? InviteCode { get; set; }
    public string? UserName { get; set; }
    public string? DisplayName { get; set; }
}

public sealed record PasskeyOptionsResponse(Guid ChallengeId, string OptionsJson);

public sealed class PasskeyRegisterOptionsEndpoint : Endpoint<PasskeyRegisterOptionsRequest, PasskeyOptionsResponse>
{
    private readonly IPasskeyHandler<AppUser> passkeyHandler;
    private readonly InviteService inviteService;
    private readonly DapperUserStore userStore;
    private readonly AuthChallengeService challengeService;

    public PasskeyRegisterOptionsEndpoint(
        IPasskeyHandler<AppUser> passkeyHandler,
        InviteService inviteService,
        DapperUserStore userStore,
        AuthChallengeService challengeService)
    {
        this.passkeyHandler = passkeyHandler;
        this.inviteService = inviteService;
        this.userStore = userStore;
        this.challengeService = challengeService;
    }

    public override void Configure()
    {
        Post("auth/passkeys/register/options");
        AllowAnonymous();
    }

    public override async Task HandleAsync(PasskeyRegisterOptionsRequest req, CancellationToken ct)
    {
        Guid targetUserId;
        Guid? inviteId = null;
        string userName;
        string displayName;

        if (!string.IsNullOrWhiteSpace(req.InviteCode))
        {
            var invite = await inviteService.FindValidInviteByCodeAsync(req.InviteCode, ct);
            if (invite is null)
            {
                AddError("Invalid or expired invite code.");
                await Send.ErrorsAsync(400, ct);
                return;
            }

            inviteId = invite.Id;

            if (invite.TargetUserId.HasValue)
            {
                var existing = await userStore.FindByGuidAsync(invite.TargetUserId.Value, ct);
                if (existing is null || !existing.IsActive)
                {
                    AddError("Target user account is inactive or missing.");
                    await Send.ErrorsAsync(400, ct);
                    return;
                }

                targetUserId = existing.Id;
                userName = existing.UserName;
                displayName = existing.DisplayName;
            }
            else
            {
                userName = string.IsNullOrWhiteSpace(req.UserName) ? invite.Email.Trim() : req.UserName.Trim();
                displayName = string.IsNullOrWhiteSpace(req.DisplayName) ? userName : req.DisplayName.Trim();

                if (userName.Length > 128 || displayName.Length > 128)
                {
                    AddError("Username and display name must be 128 characters or fewer.");
                    await Send.ErrorsAsync(400, ct);
                    return;
                }

                var existingByName = await userStore.FindByNameAsync(userName, ct);
                if (existingByName is not null)
                {
                    AddError($"Username '{userName}' is already taken.");
                    await Send.ErrorsAsync(409, ct);
                    return;
                }

                targetUserId = Guid.NewGuid();
            }
        }
        else
        {
            if (User.Identity?.IsAuthenticated != true || !User.TryGetUserId(out var currentUserId))
            {
                await Send.UnauthorizedAsync(ct);
                return;
            }

            if (!User.HasRecentPasskeyAuth())
            {
                await HttpContext.Response.WriteReauthRequiredAsync(ct);
                return;
            }

            var currentUser = await userStore.FindByGuidAsync(currentUserId, ct);
            if (currentUser is null || !currentUser.IsActive)
            {
                await Send.UnauthorizedAsync(ct);
                return;
            }

            targetUserId = currentUser.Id;
            userName = currentUser.UserName;
            displayName = currentUser.DisplayName;
        }

        var userEntity = new PasskeyUserEntity
        {
            Id = targetUserId.ToString(),
            Name = userName,
            DisplayName = displayName
        };

        var creationResult = await passkeyHandler.MakeCreationOptionsAsync(userEntity, HttpContext);
        var stateJson = creationResult.AttestationState
            ?? throw new InvalidOperationException("Passkey handler returned null attestation state.");
        var challengeId = await challengeService.SaveChallengeAsync(
            AuthChallengeService.PurposeRegister,
            stateJson,
            userId: targetUserId,
            inviteId: inviteId,
            userName: userName,
            displayName: displayName,
            cancellationToken: ct);

        await Send.OkAsync(new PasskeyOptionsResponse(challengeId, creationResult.CreationOptionsJson), ct);
    }
}

public sealed class PasskeyRegisterVerifyRequest
{
    public Guid ChallengeId { get; set; }
    public string CredentialJson { get; set; } = string.Empty;
    public string? DeviceLabel { get; set; }
}

public sealed class PasskeyRegisterVerifyEndpoint : Endpoint<PasskeyRegisterVerifyRequest, AuthTokenResponse>
{
    private readonly IPasskeyHandler<AppUser> passkeyHandler;
    private readonly AuthChallengeService challengeService;
    private readonly DapperUserStore userStore;
    private readonly SessionService sessionService;
    private readonly AdminSecurityAlerts alerts;

    public PasskeyRegisterVerifyEndpoint(
        IPasskeyHandler<AppUser> passkeyHandler,
        AuthChallengeService challengeService,
        DapperUserStore userStore,
        SessionService sessionService,
        AdminSecurityAlerts alerts)
    {
        this.passkeyHandler = passkeyHandler;
        this.challengeService = challengeService;
        this.userStore = userStore;
        this.sessionService = sessionService;
        this.alerts = alerts;
    }

    public override void Configure()
    {
        Post("auth/passkeys/register/verify");
        AllowAnonymous();
    }

    public override async Task HandleAsync(PasskeyRegisterVerifyRequest req, CancellationToken ct)
    {
        if (req.ChallengeId == Guid.Empty || string.IsNullOrWhiteSpace(req.CredentialJson))
        {
            AddError("ChallengeId and CredentialJson are required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var challenge = await challengeService.ConsumeChallengeAsync(
            req.ChallengeId,
            AuthChallengeService.PurposeRegister,
            ct);

        if (challenge is null)
        {
            AddError("Registration challenge is invalid or expired.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var attestationResult = await passkeyHandler.PerformAttestationAsync(new PasskeyAttestationContext
        {
            HttpContext = HttpContext,
            CredentialJson = req.CredentialJson,
            AttestationState = challenge.StateJson
        });

        if (!attestationResult.Succeeded || attestationResult.Passkey is null)
        {
            AddError(attestationResult.Failure?.Message ?? "Passkey attestation failed.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var rawLabel = string.IsNullOrWhiteSpace(req.DeviceLabel)
            ? "Passkey"
            : req.DeviceLabel.Trim();
        attestationResult.Passkey.Name = rawLabel.Length <= 128 ? rawLabel : rawLabel[..128];

        // Device-link codes also use invites, but they target an account that already exists.
        var isNewAccount = challenge.UserId is not { } challengeUserId ||
            await userStore.FindByGuidAsync(challengeUserId, ct) is null;

        var (success, error, user, roles) = await userStore.CompletePasskeyRegistrationAsync(
            challenge,
            attestationResult.Passkey,
            ct);

        if (!success || user is null)
        {
            AddError(error ?? "Unable to complete passkey registration.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        await (isNewAccount
            ? alerts.InviteAcceptedAsync(user, roles)
            : alerts.PasskeyAddedAsync(user, roles, attestationResult.Passkey.Name));

        var response = await sessionService.CreateSessionAsync(
            user,
            roles,
            req.DeviceLabel,
            ct,
            credentialId: attestationResult.Passkey.CredentialId,
            passkeyVerifiedAt: DateTimeOffset.UtcNow);
        await Send.OkAsync(response, ct);
    }
}

public sealed class AnonymousPasskeyRegisterOptionsRequest
{
    public string? DisplayName { get; set; }
}

public sealed class AnonymousPasskeyRegisterOptionsEndpoint
    : Endpoint<AnonymousPasskeyRegisterOptionsRequest, PasskeyOptionsResponse>
{
    private readonly IPasskeyHandler<AppUser> passkeyHandler;
    private readonly AuthChallengeService challengeService;

    public AnonymousPasskeyRegisterOptionsEndpoint(
        IPasskeyHandler<AppUser> passkeyHandler,
        AuthChallengeService challengeService)
    {
        this.passkeyHandler = passkeyHandler;
        this.challengeService = challengeService;
    }

    public override void Configure()
    {
        Post("auth/passkeys/register/anonymous/options");
        AllowAnonymous();
    }

    public override async Task HandleAsync(AnonymousPasskeyRegisterOptionsRequest req, CancellationToken ct)
    {
        var targetUserId = Guid.NewGuid();
        var suffix = targetUserId.ToString("N")[..8];
        var userName = $"explorer-{suffix}";
        var trimmedDisplay = req.DisplayName?.Trim() ?? string.Empty;
        if (trimmedDisplay.Length > 128)
        {
            AddError(r => r.DisplayName, "Display name must be 128 characters or fewer.");
            await Send.ErrorsAsync(400, ct);
            return;
        }
        var passkeyDisplay = trimmedDisplay.Length > 0 ? trimmedDisplay : "LAHM Explorer";

        var userEntity = new PasskeyUserEntity
        {
            Id = targetUserId.ToString(),
            Name = userName,
            DisplayName = passkeyDisplay
        };

        var creationResult = await passkeyHandler.MakeCreationOptionsAsync(userEntity, HttpContext);
        var stateJson = creationResult.AttestationState
            ?? throw new InvalidOperationException("Passkey handler returned null attestation state.");
        var challengeId = await challengeService.SaveChallengeAsync(
            AuthChallengeService.PurposeRegisterAnonymous,
            stateJson,
            userId: targetUserId,
            inviteId: null,
            userName: userName,
            displayName: trimmedDisplay,
            cancellationToken: ct);

        await Send.OkAsync(new PasskeyOptionsResponse(challengeId, creationResult.CreationOptionsJson), ct);
    }
}

public sealed class AnonymousPasskeyRegisterVerifyEndpoint
    : Endpoint<PasskeyRegisterVerifyRequest, AuthTokenResponse>
{
    private readonly IPasskeyHandler<AppUser> passkeyHandler;
    private readonly AuthChallengeService challengeService;
    private readonly DapperUserStore userStore;
    private readonly SessionService sessionService;

    public AnonymousPasskeyRegisterVerifyEndpoint(
        IPasskeyHandler<AppUser> passkeyHandler,
        AuthChallengeService challengeService,
        DapperUserStore userStore,
        SessionService sessionService)
    {
        this.passkeyHandler = passkeyHandler;
        this.challengeService = challengeService;
        this.userStore = userStore;
        this.sessionService = sessionService;
    }

    public override void Configure()
    {
        Post("auth/passkeys/register/anonymous/verify");
        AllowAnonymous();
    }

    public override async Task HandleAsync(PasskeyRegisterVerifyRequest req, CancellationToken ct)
    {
        if (req.ChallengeId == Guid.Empty || string.IsNullOrWhiteSpace(req.CredentialJson))
        {
            AddError("ChallengeId and CredentialJson are required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var challenge = await challengeService.ConsumeChallengeAsync(
            req.ChallengeId,
            AuthChallengeService.PurposeRegisterAnonymous,
            ct);

        if (challenge is null)
        {
            AddError("Registration challenge is invalid or expired.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var attestationResult = await passkeyHandler.PerformAttestationAsync(new PasskeyAttestationContext
        {
            HttpContext = HttpContext,
            CredentialJson = req.CredentialJson,
            AttestationState = challenge.StateJson
        });

        if (!attestationResult.Succeeded || attestationResult.Passkey is null)
        {
            AddError(attestationResult.Failure?.Message ?? "Passkey attestation failed.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var rawLabel = string.IsNullOrWhiteSpace(req.DeviceLabel)
            ? "Passkey"
            : req.DeviceLabel.Trim();
        attestationResult.Passkey.Name = rawLabel.Length <= 128 ? rawLabel : rawLabel[..128];

        var (success, error, user, roles) = await userStore.CompletePasskeyRegistrationAsync(
            challenge,
            attestationResult.Passkey,
            ct);

        if (!success || user is null)
        {
            AddError(error ?? "Unable to complete passkey registration.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var response = await sessionService.CreateSessionAsync(
            user,
            roles,
            req.DeviceLabel,
            ct,
            credentialId: attestationResult.Passkey.CredentialId,
            passkeyVerifiedAt: DateTimeOffset.UtcNow);
        await Send.OkAsync(response, ct);
    }
}
