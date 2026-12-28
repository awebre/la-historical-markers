using FastEndpoints;
using LAHistoricalMarkers.Web.Security;

namespace LAHistoricalMarkers.Web.Endpoints;

public class OtpHealthCheck : EndpointWithoutRequest<string>
{
    public override void Configure()
    {
        Get("otp");
        AuthSchemes(OtpAuthOptions.Scheme);
    }

    public override Task<string> ExecuteAsync(CancellationToken ct)
    {
        return Task.FromResult("You have a valid otp!");
    }
}