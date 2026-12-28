using System;
using System.Collections.Generic;
using System.Security.Claims;
using System.Text;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.IdentityModel.JsonWebTokens;
using Microsoft.IdentityModel.Tokens;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class JwtTokenService
{
    private readonly JwtSettings settings;
    private readonly SymmetricSecurityKey signingKey;
    private readonly JsonWebTokenHandler tokenHandler = new();

    public JwtTokenService(JwtSettings settings)
    {
        this.settings = settings ?? throw new ArgumentNullException(nameof(settings));
        if (string.IsNullOrWhiteSpace(settings.SigningKey) || Encoding.UTF8.GetByteCount(settings.SigningKey) < 32)
        {
            throw new InvalidOperationException("JwtSettings:SigningKey must be configured and at least 32 bytes long.");
        }

        signingKey = new SymmetricSecurityKey(Encoding.UTF8.GetBytes(settings.SigningKey));
    }

    public SymmetricSecurityKey SigningKey => signingKey;

    public JwtSettings Settings => settings;

    public (string AccessToken, int ExpiresInSeconds) CreateAccessToken(
        AppUser user,
        IReadOnlyList<string> roles,
        DateTimeOffset? passkeyVerifiedAt = null)
    {
        var now = DateTime.UtcNow;
        var expiresMinutes = settings.AccessTokenMinutes > 0 ? settings.AccessTokenMinutes : 15;
        var expires = now.AddMinutes(expiresMinutes);

        var claims = new List<Claim>
        {
            new(JwtRegisteredClaimNames.Sub, user.Id.ToString()),
            new(JwtRegisteredClaimNames.UniqueName, user.UserName),
            new(JwtRegisteredClaimNames.Name, user.DisplayName),
            new(JwtRegisteredClaimNames.Jti, Guid.NewGuid().ToString("N"))
        };

        if (passkeyVerifiedAt.HasValue)
        {
            claims.Add(new Claim(
                JwtRegisteredClaimNames.AuthTime,
                passkeyVerifiedAt.Value.ToUnixTimeSeconds().ToString(),
                ClaimValueTypes.Integer64));
        }

        foreach (var role in roles)
        {
            claims.Add(new Claim(ClaimTypes.Role, role));
        }

        var descriptor = new SecurityTokenDescriptor
        {
            Issuer = settings.Issuer,
            Audience = settings.Audience,
            Subject = new ClaimsIdentity(claims),
            NotBefore = now,
            IssuedAt = now,
            Expires = expires,
            SigningCredentials = new SigningCredentials(signingKey, SecurityAlgorithms.HmacSha256)
        };

        var token = tokenHandler.CreateToken(descriptor);
        return (token, expiresMinutes * 60);
    }
}
