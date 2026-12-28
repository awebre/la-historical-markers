using FastEndpoints;
using LAHistoricalMarkers.Web.Security;
using LAHistoricalMarkers.Web.Security.Policies;
using Microsoft.AspNetCore.Authentication.JwtBearer;

namespace LAHistoricalMarkers.Web.Endpoints.Configuration;

public class OtpAuthenticedEndpoint<TRequest, TResponse> : Endpoint<TRequest, TResponse>
    where TRequest : BaseOtpRequest
{
    protected void ConfigureMarkerAccess()
    {
        AuthSchemes(JwtBearerDefaults.AuthenticationScheme, OtpAuthOptions.Scheme);
        Policies(CustomPolicies.MarkerAccess);
    }
}

public abstract class BaseOtpRequest
{
    [QueryParam]
    public string? Otp { get; set; }
}