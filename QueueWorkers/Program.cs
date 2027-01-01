using System.Diagnostics;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.Feedback;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.QueueWorkers.Workers;

var startup = Stopwatch.StartNew();
var host = Host.CreateDefaultBuilder(args)
    .ConfigureServices((context, services) =>
    {
        var aspNetEnv = Environment.GetEnvironmentVariable("ASPNETCORE_ENVIRONMENT");
        var isLocal =
            context.HostingEnvironment.IsEnvironment("local") ||
            string.Equals(aspNetEnv, "local", StringComparison.OrdinalIgnoreCase);

        var resendApiKey = context.Configuration.GetSection("Resend:ApiKey").Value;
        var fromEmail = context.Configuration.GetSection("FromEmail").Value;
        if (!isLocal)
        {
            if (string.IsNullOrWhiteSpace(resendApiKey) ||
                string.Equals(resendApiKey, "local-dev-unused", StringComparison.OrdinalIgnoreCase))
            {
                throw new InvalidOperationException(
                    "Resend:ApiKey must be configured in non-local environments.");
            }

            if (string.IsNullOrWhiteSpace(fromEmail))
            {
                throw new InvalidOperationException(
                    "FromEmail must be configured in non-local environments.");
            }
        }

        services.AddSingleton<IConnectionStringProvider>(s => new SqlConnectionStringProvider(s.GetRequiredService<IConfiguration>().GetConnectionString("DefaultConnection")));
        services.AddScoped<OtpAuthService>();
        services.AddSingleton<QueueService>();
        services.AddScoped<ModerationService>();
        services.AddScoped<UserFeedbackService>();
        services.AddScoped<InviteService>();

        //Bind settings from config
        services.AddSingleton<StorageSettings>(services => services.GetRequiredService<IConfiguration>().GetSection(nameof(StorageSettings)).Get<StorageSettings>() ?? new StorageSettings());
        services.AddSingleton<QueueSettings>(services => services.GetRequiredService<IConfiguration>().GetSection(nameof(QueueSettings)).Get<QueueSettings>() ?? new QueueSettings());
        services.AddSingleton<NotificationSettings>(services => services.GetRequiredService<IConfiguration>().GetSection(nameof(NotificationSettings)).Get<NotificationSettings>() ?? new NotificationSettings());
        services.AddSingleton<PasskeySettings>(services =>
        {
            var settings = services.GetRequiredService<IConfiguration>().GetSection(nameof(PasskeySettings)).Get<PasskeySettings>() ?? new PasskeySettings();
            if (string.IsNullOrWhiteSpace(settings.RpId))
            {
                settings.RpId = "api.lahistoricalmarkers.com";
            }
            return settings;
        });

        const string localFallbackSigningKey = "local-dev-only-la-historical-markers-jwt-key-48b!";
        var jwtSettings = context.Configuration.GetSection(nameof(JwtSettings)).Get<JwtSettings>() ?? new JwtSettings();
        if (string.IsNullOrWhiteSpace(jwtSettings.SigningKey) ||
            System.Text.Encoding.UTF8.GetByteCount(jwtSettings.SigningKey) < 32)
        {
            if (isLocal && string.IsNullOrWhiteSpace(jwtSettings.SigningKey))
            {
                jwtSettings.SigningKey = localFallbackSigningKey;
            }
            else
            {
                throw new InvalidOperationException(
                    "JwtSettings:SigningKey must be configured and at least 32 bytes long.");
            }
        }
        else if (!isLocal &&
            string.Equals(jwtSettings.SigningKey.Trim(), localFallbackSigningKey, StringComparison.Ordinal))
        {
            throw new InvalidOperationException(
                "The local development fallback JwtSettings:SigningKey must not be used outside the local environment.");
        }

        services.AddSingleton(jwtSettings);

        services.AddSingleton<HttpClient>();
        services.AddSingleton<FcmSettings>(sp =>
            sp.GetRequiredService<IConfiguration>().GetSection("Fcm").Get<FcmSettings>() ?? new FcmSettings());
        services.AddSingleton<PushTokenService>();
        services.AddSingleton<FcmPushService>();
        services.AddSingleton<ModeratorPushService>();
        services.AddSingleton<IEmailService>(sp =>
            new ResendEmailService(
                sp.GetRequiredService<HttpClient>(),
                resendApiKey ?? string.Empty,
                fromEmail ?? string.Empty,
                sp.GetRequiredService<ILogger<ResendEmailService>>()));

        services.AddHostedService<ApprovalQueueWorker>();
        services.AddHostedService<UserReportQueueWorker>();
        services.AddHostedService<UserFeedbackQueueWorker>();
        services.AddHostedService<InviteEmailQueueWorker>();
        services.AddHostedService<SubmissionUpdateQueueWorker>();
        services.AddHostedService<SecurityAlertQueueWorker>();
    })
    .Build();

var logger = host.Services.GetRequiredService<ILogger<Program>>();
logger.LogInformation("Host built at {ElapsedMs} ms", startup.ElapsedMilliseconds);
host.Services.GetRequiredService<IHostApplicationLifetime>().ApplicationStarted.Register(() =>
    logger.LogInformation("ApplicationStarted at {ElapsedMs} ms", startup.ElapsedMilliseconds));
host.Run();