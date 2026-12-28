using System;
using System.Data;
using System.Linq;
using DbUp;
using DbUp.Engine.Output;
using Microsoft.Data.SqlClient;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Data;

public static class DatabaseMigrator
{
    private const string LockResourceName = "LAHM_DbMigrations";
    private const int LockTimeoutMs = 30000;

    public static void Migrate(string? connectionString, ILogger logger)
    {
        if (string.IsNullOrWhiteSpace(connectionString))
        {
            throw new ArgumentException("Database connection string cannot be null or empty.", nameof(connectionString));
        }

        using var lockConnection = new SqlConnection(connectionString);
        lockConnection.Open();

        var lockAcquired = false;
        try
        {
            logger.LogInformation("Acquiring SQL Server application lock '{LockResource}' for database migrations...", LockResourceName);

            using (var acquireCmd = lockConnection.CreateCommand())
            {
                acquireCmd.CommandText = "sp_getapplock";
                acquireCmd.CommandType = CommandType.StoredProcedure;
                acquireCmd.Parameters.AddWithValue("@Resource", LockResourceName);
                acquireCmd.Parameters.AddWithValue("@LockMode", "Exclusive");
                acquireCmd.Parameters.AddWithValue("@LockOwner", "Session");
                acquireCmd.Parameters.AddWithValue("@LockTimeout", LockTimeoutMs);

                var returnParam = acquireCmd.Parameters.Add("@ReturnValue", SqlDbType.Int);
                returnParam.Direction = ParameterDirection.ReturnValue;

                acquireCmd.ExecuteNonQuery();

                var lockResult = (int)(returnParam.Value ?? -999);
                if (lockResult < 0)
                {
                    throw new InvalidOperationException(
                        $"Failed to acquire SQL Server application lock '{LockResourceName}' (sp_getapplock returned {lockResult}).");
                }

                lockAcquired = true;
            }

            logger.LogInformation("Running DbUp database migrations...");

            var upgrader = DeployChanges.To
                .SqlDatabase(connectionString)
                .WithScriptsEmbeddedInAssembly(typeof(DatabaseMigrator).Assembly)
                .WithTransactionPerScript()
                .LogTo(new MicrosoftUpgradeLog(logger))
                .Build();

            var result = upgrader.PerformUpgrade();
            if (!result.Successful)
            {
                logger.LogError(result.Error, "Database migration failed.");
                throw new InvalidOperationException("Database migration failed.", result.Error);
            }

            var appliedCount = result.Scripts.Count();
            if (appliedCount > 0)
            {
                logger.LogInformation(
                    "Database migrations completed successfully. Applied {Count} script(s): {Scripts}",
                    appliedCount,
                    string.Join(", ", result.Scripts.Select(s => s.Name)));
            }
            else
            {
                logger.LogInformation("Database schema is already up to date (0 scripts applied).");
            }
        }
        finally
        {
            if (lockAcquired && lockConnection.State == ConnectionState.Open)
            {
                try
                {
                    using var releaseCmd = lockConnection.CreateCommand();
                    releaseCmd.CommandText = "sp_releaseapplock";
                    releaseCmd.CommandType = CommandType.StoredProcedure;
                    releaseCmd.Parameters.AddWithValue("@Resource", LockResourceName);
                    releaseCmd.Parameters.AddWithValue("@LockOwner", "Session");
                    releaseCmd.ExecuteNonQuery();
                    logger.LogInformation("Released SQL Server application lock '{LockResource}'.", LockResourceName);
                }
                catch (Exception ex)
                {
                    logger.LogWarning(ex, "Failed to explicitly release SQL Server application lock '{LockResource}'; it will release when the session closes.", LockResourceName);
                }
            }
        }
    }
}
