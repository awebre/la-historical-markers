using FastEndpoints;
using LaHistoricalMarkers.Core.Features.Authentication;
using Microsoft.AspNetCore.Identity;

namespace LAHistoricalMarkers.Web.Features.Auth;

public sealed class PasskeyLoginOptionsRequest
{
    public string? UserName { get; set; }
}

public sealed class PasskeyLoginOptionsEndpoint : Endpoint<PasskeyLoginOptionsRequest, PasskeyOptionsResponse>
{
    private readonly IPasskeyHandler<AppUser> passkeyHandler;
    private readonly DapperUserStore userStore;
    private readonly AuthChallengeService challengeService;

    public PasskeyLoginOptionsEndpoint(
        IPasskeyHandler<AppUser> passkeyHandler,
        DapperUserStore userStore,
        AuthChallengeService challengeService)
    {
        this.passkeyHandler = passkeyHandler;
        this.userStore = userStore;
        this.challengeService = challengeService;
    }

    public override void Configure()
    {
        Post("auth/passkeys/login/options");
        AllowAnonymous();
    }

    public override async Task HandleAsync(PasskeyLoginOptionsRequest req, CancellationToken ct)
    {
        // Always issue discoverable passkey request options (user = null) to prevent account enumeration (L1).
        var requestOptions = await passkeyHandler.MakeRequestOptionsAsync(user: null, HttpContext);
        var stateJson = requestOptions.AssertionState
            ?? throw new InvalidOperationException("Passkey handler returned null assertion state.");
        var challengeId = await challengeService.SaveChallengeAsync(
            AuthChallengeService.PurposeLogin,
            stateJson,
            userId: null,
            cancellationToken: ct);

        await Send.OkAsync(new PasskeyOptionsResponse(challengeId, requestOptions.RequestOptionsJson), ct);
    }
}

public sealed class PasskeyLoginVerifyRequest
{
    public Guid ChallengeId { get; set; }
    public string CredentialJson { get; set; } = string.Empty;
    public string? DeviceLabel { get; set; }
}

public sealed class PasskeyLoginVerifyEndpoint : Endpoint<PasskeyLoginVerifyRequest, AuthTokenResponse>
{
    private readonly IPasskeyHandler<AppUser> passkeyHandler;
    private readonly AuthChallengeService challengeService;
    private readonly DapperUserStore userStore;
    private readonly SessionService sessionService;

    public PasskeyLoginVerifyEndpoint(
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
        Post("auth/passkeys/login/verify");
        AllowAnonymous();
    }

    public override async Task HandleAsync(PasskeyLoginVerifyRequest req, CancellationToken ct)
    {
        if (req.ChallengeId == Guid.Empty || string.IsNullOrWhiteSpace(req.CredentialJson))
        {
            AddError("ChallengeId and CredentialJson are required.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var challenge = await challengeService.ConsumeChallengeAsync(
            req.ChallengeId,
            AuthChallengeService.PurposeLogin,
            ct);

        if (challenge is null)
        {
            AddError("Login challenge is invalid or expired.");
            await Send.ErrorsAsync(400, ct);
            return;
        }

        var assertionResult = await passkeyHandler.PerformAssertionAsync(new PasskeyAssertionContext
        {
            HttpContext = HttpContext,
            CredentialJson = req.CredentialJson,
            AssertionState = challenge.StateJson
        });

        if (!assertionResult.Succeeded || assertionResult.User is null || assertionResult.Passkey is null)
        {
            await Send.UnauthorizedAsync(ct);
            return;
        }

        if (!assertionResult.User.IsActive)
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        await userStore.UpdatePasskeyUsageAsync(
            assertionResult.Passkey.CredentialId,
            assertionResult.Passkey.SignCount,
            assertionResult.Passkey.IsUserVerified,
            assertionResult.Passkey.IsBackedUp,
            ct);

        var roles = await userStore.GetRolesAsync(assertionResult.User.Id, ct);
        var response = await sessionService.CreateSessionAsync(
            assertionResult.User,
            roles,
            req.DeviceLabel,
            ct,
            credentialId: assertionResult.Passkey.CredentialId,
            passkeyVerifiedAt: DateTimeOffset.UtcNow);
        await Send.OkAsync(response, ct);
    }
}
