using System.Threading.Tasks;
using LaHistoricalMarkers.Core.Features.Emails;
using LAHistoricalMarkers.Core.Settings;

namespace LaHistoricalMarkers.Core.Features.Feedback;

public class UserFeedbackService
{
    private readonly IEmailService emailService;
    private readonly NotificationSettings notificationSettings;

    public UserFeedbackService(
        NotificationSettings notificationSettings,
        IEmailService emailService)
    {
        this.notificationSettings = notificationSettings;
        this.emailService = emailService;
    }

    public async Task<bool> SendFeedbackEmail(UserFeedbackDto feedbackDto)
    {
        if (string.IsNullOrWhiteSpace(feedbackDto.Feedback))
        {
            return true;
        }

        var tos = notificationSettings.ToEmails.Split(",");
        var (text, html) = EmailTemplates.BuildFeedbackEmail(feedbackDto.Email, feedbackDto.Feedback);
        return await emailService.SendEmailAsync(tos, "User Feedback", text, html);
    }
}