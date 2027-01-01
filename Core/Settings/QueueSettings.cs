using System;

namespace LAHistoricalMarkers.Core.Settings;

public class QueueSettings
{
    public Uri Uri { get; set; }

    public string ConnectionString { get; set; }

    public string ApprovalEmailQueue { get; set; }

    public string UserReportEmailQueue { get; set; }

    public string UserFeedbackEmailQueue { get; set; }

    public string InviteEmailQueue { get; set; } = "la-hm-invites";

    public string SubmissionUpdateQueue { get; set; } = "la-hm-submission-updates";

    public string SecurityAlertQueue { get; set; } = "la-hm-security-alerts";
}