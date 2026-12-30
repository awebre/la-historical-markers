using System.Data;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Security;

namespace LaHistoricalMarkers.Core.Features.Authentication;

public class OtpAuthService : BaseSqlService
{
    private const int DefaultOtpExpiryDays = 7;

    public OtpAuthService(IConnectionStringProvider connectionProvider) : base(connectionProvider)
    {
    }

    public async Task<bool> IsOtpValid(string otp)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var otpId = await connection.QueryFirstOrDefaultAsync<int?>(@"
            SELECT otp.[Id]
            FROM [dbo].[OneTimePassword] otp
            WHERE otp.[Value] = @otp
              AND (otp.[ExpiresAt] IS NULL OR otp.[ExpiresAt] > SYSUTCDATETIME())",
            new { otp }, transaction);

        transaction.Commit();
        return otpId.HasValue;
    }

    public async Task<bool> IsOtpValidForMarkerId(int markerId, string otp)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();

        var otpId = await GetOtpId(markerId, otp, transaction, connection);
        transaction.Commit();
        return otpId.HasValue;
    }

    public async Task<AuthResult> GetAuthResult(int markerId, string otp, IDbTransaction transaction)
    {
        var connection = transaction.Connection;

        var otpId = await GetOtpId(markerId, otp, transaction, connection);

        if (!otpId.HasValue)
        {
            return AuthResult.Denied;
        }

        await connection.ExecuteAsync(@"
            DELETE FROM [dbo].[MarkerAccess]
            WHERE [OtpId] = @otpId", new { otpId = otpId.Value }, transaction);

        await connection.ExecuteAsync(@"
            DELETE FROM [dbo].[OneTimePassword]
            WHERE [Id] = @otpId", new { otpId = otpId.Value }, transaction);

        return AuthResult.Allowed;
    }

    public async Task RevokeOtpsForMarkerAsync(int markerId, IDbTransaction transaction)
    {
        var connection = transaction.Connection;
        if (connection is null)
        {
            return;
        }

        // Serialize revocation with approval email processing through the caller's commit.
        await connection.ExecuteScalarAsync<int>(
            "SELECT Id FROM dbo.Marker WITH (XLOCK) WHERE Id = @markerId", new { markerId }, transaction);

        await connection.ExecuteAsync(@"
            DECLARE @otpIds TABLE ([Id] INT);

            DELETE FROM [dbo].[MarkerAccess]
            OUTPUT DELETED.[OtpId] INTO @otpIds([Id])
            WHERE [MarkerId] = @markerId;

            DELETE otp
            FROM [dbo].[OneTimePassword] otp
            INNER JOIN @otpIds ids ON ids.[Id] = otp.[Id]
            WHERE NOT EXISTS (
                SELECT 1 FROM [dbo].[MarkerAccess] ma WHERE ma.[OtpId] = otp.[Id]
            );",
            new { markerId },
            transaction);
    }

    private static async Task<int?> GetOtpId(int markerId, string otp, IDbTransaction transaction, IDbConnection connection)
    {
        var otpId = await connection.QueryFirstOrDefaultAsync<int?>(@"
            SELECT otp.[Id]
            FROM [dbo].[OneTimePassword] otp
            INNER JOIN [dbo].[MarkerAccess] access
                ON otp.[Id] = access.[OtpId]
            WHERE access.[MarkerId] = @markerId
              AND otp.[Value] = @otp
              AND (otp.[ExpiresAt] IS NULL OR otp.[ExpiresAt] > SYSUTCDATETIME())",
            new { markerId, otp }, transaction);
        return otpId;
    }

    /// <summary>
    ///     Gets the current valid OTP for the specified marker or generates one, if none exists
    /// </summary>
    public async Task<string> GetOtpForMarker(int markerId, IDbTransaction transaction = null)
    {
        var connection = transaction.Connection;
        var otp = await connection.QueryFirstOrDefaultAsync<string>(@"
            SELECT TOP (1) otp.[Value]
            FROM [dbo].[OneTimePassword] otp
            INNER JOIN [dbo].[MarkerAccess] access
                ON otp.[Id] = access.[OtpId]
            WHERE access.[MarkerId] = @markerId
              AND (otp.[ExpiresAt] IS NULL OR otp.[ExpiresAt] > SYSUTCDATETIME())
            ORDER BY otp.[Id] DESC",
            new
            {
                markerId,
            }, transaction);

        if (string.IsNullOrEmpty(otp))
        {
            otp = OneTimePasswordGenerator.Generate();
            var otpId = await connection.QuerySingleAsync<int>(@"
                INSERT INTO [dbo].[OneTimePassword] ([Value], [ExpiresAt])
                OUTPUT INSERTED.[Id]
                VALUES (@otp, DATEADD(DAY, @expiryDays, SYSUTCDATETIME()))",
                new { otp, expiryDays = DefaultOtpExpiryDays }, transaction);
            connection.Execute(@"
                INSERT INTO [dbo].[MarkerAccess] ([MarkerId], [OtpId])
                VALUES (@markerId, @otpId)",
                new { markerId, otpId }, transaction);
        }

        return otp;
    }
}