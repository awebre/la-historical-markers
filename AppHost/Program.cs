using Azure.Storage.Blobs;
using Azure.Storage.Blobs.Models;
using Microsoft.Extensions.Logging;

var builder = DistributedApplication.CreateBuilder(args);

const string azuriteAccount = "devstoreaccount1";
const string azuriteKey = "Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw==";

var sqlPassword = builder.AddParameter("sql-password", "LocalDev!Pass123", secret: true);
var sql = builder.AddSqlServer("sql", password: sqlPassword, port: 14333)
    .WithLifetime(ContainerLifetime.Persistent);

var initSql = File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "sql", "init.sql"));
var db = sql.AddDatabase("LaHistoricalMarkers")
    .WithCreationScript(initSql);

var storage = builder.AddAzureStorage("storage")
    .RunAsEmulator(azurite =>
    {
        azurite.WithBlobPort(10000);
        azurite.WithQueuePort(10001);
        azurite.WithLifetime(ContainerLifetime.Persistent);
    });

var blobs = storage.AddBlobs("blobs");
var queues = storage.AddQueues("queues");

// Seed sample marker photos into local Azurite so marker carousels render real images.
builder.Eventing.Subscribe<ResourceReadyEvent>(blobs.Resource, async (evt, ct) =>
{
    var logger = evt.Services.GetService(typeof(ILogger<Program>)) as ILogger;
    try
    {
        var connStr = await blobs.Resource.ConnectionStringExpression.GetValueAsync(ct);
        if (string.IsNullOrWhiteSpace(connStr)) return;

        var blobService = new BlobServiceClient(connStr);
        var container = blobService.GetBlobContainerClient("marker-photos");
        await container.CreateIfNotExistsAsync(PublicAccessType.Blob, cancellationToken: ct);

        // Reuse app icon PNG as a crisp real PNG fixture for seeded marker photos
        var iconPath = Path.GetFullPath(Path.Combine(builder.AppHostDirectory, "..", "client-app", "assets", "icon.png"));
        var pngBytes = File.Exists(iconPath)
            ? await File.ReadAllBytesAsync(iconPath, ct)
            : Convert.FromBase64String("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

        string[] seededPhotos =
        [
            "11111111-1111-1111-1111-111111111111.png",
            "22222222-2222-2222-2222-222222222222.png",
            "33333333-3333-3333-3333-333333333333.png",
            "44444444-4444-4444-4444-444444444444.png",
            "55555555-5555-5555-5555-555555555555.png",
        ];

        foreach (var fileName in seededPhotos)
        {
            var blobClient = container.GetBlobClient(fileName);
            if (!await blobClient.ExistsAsync(ct))
            {
                await using var ms = new MemoryStream(pngBytes);
                await blobClient.UploadAsync(ms, new BlobHttpHeaders { ContentType = "image/png" }, cancellationToken: ct);
            }
        }
    }
    catch (Exception ex)
    {
        logger?.LogWarning(ex, "Failed to seed local Azurite marker photos");
    }
});

var localRpId = Environment.GetEnvironmentVariable("LAHM_LOCAL_RP_ID");
if (string.IsNullOrWhiteSpace(localRpId))
{
    localRpId = "localhost";
}

var api = builder.AddProject<Projects.LAHistoricalMarkers_Web>("api", launchProfileName: "http")
    .WithReference(db)
    .WaitFor(db)
    .WaitFor(blobs)
    .WaitFor(queues)
    .WithEnvironment("ASPNETCORE_ENVIRONMENT", "local")
    .WithEnvironment("ConnectionStrings__DefaultConnection", db)
    .WithEnvironment("StorageSettings__Account", azuriteAccount)
    .WithEnvironment("StorageSettings__Key", azuriteKey)
    .WithEnvironment("StorageSettings__Uri", "http://127.0.0.1:10000/devstoreaccount1")
    .WithEnvironment("StorageSettings__Container", "marker-photos")
    .WithEnvironment("QueueSettings__Uri", "http://127.0.0.1:10001/devstoreaccount1/")
    .WithEnvironment("QueueSettings__ConnectionString", queues)
    .WithEnvironment("QueueSettings__InviteEmailQueue", "la-hm-invites")
    .WithEnvironment("JwtSettings__SigningKey", "local-dev-only-la-historical-markers-jwt-key-48b!")
    .WithEnvironment("PasskeySettings__RpId", localRpId)
    .WithEnvironment("AuthSettings__BootstrapAdminEmail", "local-admin@lahistoricalmarkers.com")
    .WithEnvironment("SendGrid", "local-dev-unused")
    .WithEnvironment("FromEmail", "local@lahistoricalmarkers.com")
    .WithEnvironment("NotificationSettings__ToEmails", "local@lahistoricalmarkers.com")
    .WithEnvironment("NotificationSettings__Template", "local-dev-template");

builder.AddProject<Projects.LAHistoricalMarkers_QueueWorkers>("workers")
    .WithReference(db)
    .WaitFor(api)
    .WaitFor(queues)
    .WithEnvironment("DOTNET_ENVIRONMENT", "local")
    .WithEnvironment("ASPNETCORE_ENVIRONMENT", "local")
    .WithEnvironment("ConnectionStrings__DefaultConnection", db)
    .WithEnvironment("StorageSettings__Account", azuriteAccount)
    .WithEnvironment("StorageSettings__Key", azuriteKey)
    .WithEnvironment("StorageSettings__Uri", "http://127.0.0.1:10000/devstoreaccount1")
    .WithEnvironment("StorageSettings__Container", "marker-photos")
    .WithEnvironment("QueueSettings__Uri", "http://127.0.0.1:10001/devstoreaccount1/")
    .WithEnvironment("QueueSettings__ConnectionString", queues)
    .WithEnvironment("QueueSettings__InviteEmailQueue", "la-hm-invites")
    .WithEnvironment("JwtSettings__SigningKey", "local-dev-only-la-historical-markers-jwt-key-48b!")
    .WithEnvironment("PasskeySettings__RpId", localRpId)
    .WithEnvironment("SendGrid", "local-dev-unused")
    .WithEnvironment("FromEmail", "local@lahistoricalmarkers.com")
    .WithEnvironment("NotificationSettings__ToEmails", "local@lahistoricalmarkers.com")
    .WithEnvironment("NotificationSettings__Template", "local-dev-template");

builder.Build().Run();
