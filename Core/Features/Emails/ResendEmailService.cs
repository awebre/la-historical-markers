using LaHistoricalMarkers.Core.Infrastructure;
using System;
using System.Linq;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json.Serialization;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Features.Emails;

public sealed class ResendEmailService : IEmailService
{
    private static readonly Uri ResendEmailsEndpoint = new("https://api.resend.com/emails");

    private readonly HttpClient httpClient;
    private readonly string apiKey;
    private readonly string fromHeader;
    private readonly ILogger<ResendEmailService> logger;

    public ResendEmailService(
        HttpClient httpClient,
        string apiKey,
        string fromEmail,
        ILogger<ResendEmailService> logger)
    {
        this.httpClient = httpClient;
        this.apiKey = apiKey?.Trim() ?? string.Empty;
        var cleanFrom = fromEmail?.Trim() ?? string.Empty;
        fromHeader = cleanFrom.Contains('<') ? cleanFrom : $"LA Historical Markers <{cleanFrom}>";
        this.logger = logger;
    }

    public async Task<bool> SendEmailAsync(
        string[] tos,
        string subject,
        string textBody,
        string? htmlBody = null,
        CancellationToken cancellationToken = default)
    {
        var recipients = tos
            .Select(t => t?.Trim())
            .Where(t => !string.IsNullOrWhiteSpace(t))
            .Select(t => t!)
            .ToArray();

        if (recipients.Length == 0)
        {
            logger.LogWarning("Skipping email '{Subject}' because no valid recipients were provided.", subject);
            return true;
        }

        var payload = new ResendEmailRequest
        {
            From = fromHeader,
            To = recipients,
            Subject = subject,
            Text = textBody,
            Html = htmlBody
        };

        using var request = new HttpRequestMessage(HttpMethod.Post, ResendEmailsEndpoint)
        {
            Content = JsonContent.Create(payload, MessageJsonContext.Default.ResendEmailRequest)
        };
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", apiKey);

        using var response = await httpClient.SendAsync(request, cancellationToken);
        if (response.IsSuccessStatusCode)
        {
            return true;
        }

        var errorBody = await response.Content.ReadAsStringAsync(cancellationToken);
        logger.LogError(
            "Resend API failed with HTTP {StatusCode} for subject '{Subject}': {ErrorBody}",
            (int)response.StatusCode,
            subject,
            errorBody);
        return false;
    }

    internal sealed class ResendEmailRequest
    {
        [JsonPropertyName("from")]
        public string From { get; set; } = string.Empty;

        [JsonPropertyName("to")]
        public string[] To { get; set; } = Array.Empty<string>();

        [JsonPropertyName("subject")]
        public string Subject { get; set; } = string.Empty;

        [JsonPropertyName("text")]
        public string Text { get; set; } = string.Empty;

        [JsonPropertyName("html")]
        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public string? Html { get; set; }
    }
}

public sealed class NullEmailService : IEmailService
{
    public Task<bool> SendEmailAsync(
        string[] tos,
        string subject,
        string textBody,
        string? htmlBody = null,
        CancellationToken cancellationToken = default) =>
        Task.FromResult(false);
}
