using LAHistoricalMarkers.Migrator;
using Microsoft.Extensions.Logging;

using var logs = LoggerFactory.Create(builder => builder.AddSimpleConsole());
DatabaseMigrator.Migrate(Environment.GetEnvironmentVariable("ConnectionStrings__DefaultConnection"),
    logs.CreateLogger("Migrator"));
