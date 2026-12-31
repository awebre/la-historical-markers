#if DEBUG
using System.Net;
using FastEndpoints;
using Microsoft.Data.SqlClient;

namespace LAHistoricalMarkers.Web.Features.Auth;

/// <summary>
/// Fast local-only database reset endpoint for automated E2E and regression tests.
/// Compiled out of Release/Native AOT builds and guarded by local/Testing environment,
/// direct loopback caller, and local SQL Server connection checks.
/// </summary>
public sealed class DevResetEndpoint : EndpointWithoutRequest
{
    private readonly IHostEnvironment environment;
    private readonly IConfiguration configuration;

    public DevResetEndpoint(IHostEnvironment environment, IConfiguration configuration)
    {
        this.environment = environment;
        this.configuration = configuration;
    }

    public override void Configure()
    {
        Post("dev/reset");
        AllowAnonymous();
    }

    public override async Task HandleAsync(CancellationToken ct)
    {
        if (!environment.IsEnvironment("local") && !environment.IsEnvironment("Testing"))
        {
            await Send.NotFoundAsync(ct);
            return;
        }

        var remoteIp = HttpContext.Connection.RemoteIpAddress;
        var hasForwardedHeader = HttpContext.Request.Headers.ContainsKey("X-Forwarded-For")
            || HttpContext.Request.Headers.ContainsKey("Forwarded");
        if (remoteIp is null || !IPAddress.IsLoopback(remoteIp) || hasForwardedHeader)
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        var connectionString = configuration.GetConnectionString("DefaultConnection");
        if (!IsLocalDatabaseConnectionString(connectionString))
        {
            await Send.ForbiddenAsync(ct);
            return;
        }

        await using var connection = new SqlConnection(connectionString);
        await connection.OpenAsync(ct);
        await using var transaction = (SqlTransaction)await connection.BeginTransactionAsync(ct);

        await using var cmd = new SqlCommand(
            """
            DELETE FROM [dbo].[SubmissionOutcomes];
            DELETE FROM [dbo].[DevicePushTokens];
            DELETE FROM [dbo].[MarkerDuplicateDismissals];
            DELETE FROM [dbo].[MarkerAccess];
            DELETE FROM [dbo].[OneTimePassword];
            DELETE FROM [dbo].[MarkerPhotos];
            DELETE FROM [dbo].[MarkerReports];
            DELETE FROM [dbo].[UserFeedback];
            DELETE FROM [dbo].[Marker];
            DELETE FROM [dbo].[UserSessions];
            DELETE FROM [dbo].[AuthChallenges];
            DELETE FROM [dbo].[UserPasskeys];
            DELETE FROM [dbo].[UserRoles];
            DELETE FROM [dbo].[Invites];
            DELETE FROM [dbo].[Users];

            DBCC CHECKIDENT ('[dbo].[Marker]', RESEED, 0);
            DBCC CHECKIDENT ('[dbo].[MarkerPhotos]', RESEED, 0);
            DBCC CHECKIDENT ('[dbo].[OneTimePassword]', RESEED, 0);
            DBCC CHECKIDENT ('[dbo].[MarkerAccess]', RESEED, 0);

            SET IDENTITY_INSERT [dbo].[Marker] ON;
            INSERT INTO [dbo].[Marker] ([Id], [Name], [Description], [Location], [ImageFileName], [IsApproved], [ModerationStatus], [CreatedTimestamp], [Type])
            VALUES
                (1, 'Old State Capitol', 'Built in 1847-1852, this Gothic Revival castle overlooked the Mississippi River and housed the Louisiana Legislature until 1932.', GEOGRAPHY::Point(30.4474, -91.1890, 4326), '11111111-1111-1111-1111-111111111111.png', 1, 'Approved', '2024-01-15T12:00:00+00:00', 'Official'),
                (2, 'USS Kidd Veterans Museum', 'Fletcher-class destroyer DD-661, nicknamed the Pirate of the Pacific, permanently moored on the Mississippi River in Baton Rouge.', GEOGRAPHY::Point(30.4443, -91.1917, 4326), '22222222-2222-2222-2222-222222222222.png', 1, 'Approved', '2024-01-16T12:00:00+00:00', 'Other'),
                (3, 'Jackson Square', 'Historic park in the French Quarter of New Orleans, site of the 1803 Louisiana Purchase transfer ceremony.', GEOGRAPHY::Point(29.9574, -90.0630, 4326), '33333333-3333-3333-3333-333333333333.png', 1, 'Approved', '2024-01-17T12:00:00+00:00', 'Official'),
                (4, 'Skirmish of Boutte Station', 'Union train with sixty men was ambushed here on September 4, 1862 during the Civil War campaign west of New Orleans.', GEOGRAPHY::Point(29.9008, -90.3887, 4326), NULL, 1, 'Approved', '2024-01-18T12:00:00+00:00', 'Official'),
                (5, 'Pending Test Marker', 'A pending marker submission awaiting moderator review via deep link.', GEOGRAPHY::Point(30.4515, -91.1871, 4326), '55555555-5555-5555-5555-555555555555.png', 0, 'Pending', '2024-01-19T12:00:00+00:00', 'Official');
            SET IDENTITY_INSERT [dbo].[Marker] OFF;

            INSERT INTO [dbo].[MarkerPhotos] ([FileGuid], [MarkerId])
            VALUES
                ('11111111-1111-1111-1111-111111111111', 1),
                ('44444444-4444-4444-4444-444444444444', 1),
                ('33333333-3333-3333-3333-333333333333', 3),
                ('55555555-5555-5555-5555-555555555555', 5);

            INSERT INTO [dbo].[OneTimePassword] ([Value])
            VALUES ('local-test-otp');

            DECLARE @otpId INT = SCOPE_IDENTITY();
            INSERT INTO [dbo].[MarkerAccess] ([MarkerId], [OtpId])
            VALUES (5, @otpId);
            """,
            connection,
            transaction);
        await cmd.ExecuteNonQueryAsync(ct);

        await transaction.CommitAsync(ct);
        await Send.NoContentAsync(ct);
    }

    private static bool IsLocalDatabaseConnectionString(string? connectionString)
    {
        if (string.IsNullOrWhiteSpace(connectionString))
        {
            return false;
        }

        try
        {
            var builder = new SqlConnectionStringBuilder(connectionString);
            var dataSource = builder.DataSource?.Trim();
            if (string.IsNullOrWhiteSpace(dataSource))
            {
                return false;
            }

            if (dataSource.StartsWith("tcp:", StringComparison.OrdinalIgnoreCase))
            {
                dataSource = dataSource[4..];
            }

            var commaIndex = dataSource.IndexOf(',');
            if (commaIndex >= 0)
            {
                dataSource = dataSource[..commaIndex];
            }

            var slashIndex = dataSource.IndexOf('\\');
            if (slashIndex >= 0)
            {
                dataSource = dataSource[..slashIndex];
            }

            dataSource = dataSource.Trim();
            return dataSource.Equals("localhost", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("127.0.0.1", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("::1", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("[::1]", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals(".", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("(local)", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("(localdb)", StringComparison.OrdinalIgnoreCase)
                || dataSource.Equals("host.docker.internal", StringComparison.OrdinalIgnoreCase);
        }
        catch
        {
            return false;
        }
    }
}
#endif
