using System;
using System.Data;
using Microsoft.Data.SqlClient;

[module: Dapper.DapperAot]

namespace LaHistoricalMarkers.Core.Data;

public class BaseSqlService(IConnectionStringProvider connectionProvider)
{
    public SqlConnection GetConnection() => new(connectionProvider.GetConnectionString());

    // Dapper.AOT #226 expands byte arrays as collections. Keep binary input parameters
    // on SqlClient, including the nullable credential on older refresh sessions.
    protected static SqlCommand CredentialCommand(IDbConnection connection, IDbTransaction? transaction,
        string sql, byte[]? credentialId)
    {
        var command = new SqlCommand(sql, (SqlConnection)connection, (SqlTransaction?)transaction);
        command.Parameters.Add("@CredentialId", SqlDbType.VarBinary, -1).Value = (object?)credentialId ?? DBNull.Value;
        return command;
    }
}
