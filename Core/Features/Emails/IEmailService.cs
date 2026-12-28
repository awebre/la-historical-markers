using System.Threading;
using System.Threading.Tasks;

namespace LaHistoricalMarkers.Core.Features.Emails;

public interface IEmailService
{
    Task<bool> SendEmailAsync(
        string[] tos,
        string subject,
        string textBody,
        string? htmlBody = null,
        CancellationToken cancellationToken = default);
}
