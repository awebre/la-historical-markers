using Aspire.Hosting;
using Azure.Storage.Blobs;
using Azure.Storage.Blobs.Models;
using Microsoft.Extensions.Logging;

var builder = DistributedApplication.CreateBuilder(args);

var isIsolated = args.Contains("--isolated", StringComparer.OrdinalIgnoreCase)
    || string.Equals(Environment.GetEnvironmentVariable("LAHM_ISOLATED_TEST"), "1", StringComparison.Ordinal);

string? endpointsFile = null;
for (var i = 0; i < args.Length - 1; i++)
{
    if (string.Equals(args[i], "--print-endpoints-file", StringComparison.OrdinalIgnoreCase))
    {
        endpointsFile = args[i + 1];
        break;
    }
}
endpointsFile ??= Environment.GetEnvironmentVariable("LAHM_ENDPOINTS_FILE");

var aotWebBin = Environment.GetEnvironmentVariable("LAHM_AOT_WEB_BIN");
var aotWorkersBin = Environment.GetEnvironmentVariable("LAHM_AOT_WORKERS_BIN");
var testFcmSaJson = Environment.GetEnvironmentVariable("LAHM_TEST_FCM_SA_JSON");
var testFcmBaseUrl = Environment.GetEnvironmentVariable("LAHM_TEST_FCM_BASE_URL");

const string azuriteAccount = "devstoreaccount1";
const string azuriteKey = "Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw==";

var sqlPassword = builder.AddParameter("sql-password", "LocalDev!Pass123", secret: true);
var sql = isIsolated
    ? builder.AddSqlServer("sql", password: sqlPassword)
        .WithLifetime(ContainerLifetime.Session)
    : builder.AddSqlServer("sql", password: sqlPassword, port: 14333)
        .WithLifetime(ContainerLifetime.Persistent);

var initSql = File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "sql", "init.sql"));
var db = sql.AddDatabase("LaHistoricalMarkers")
    .WithCreationScript(initSql);

var storage = builder.AddAzureStorage("storage")
    .RunAsEmulator(azurite =>
    {
        if (isIsolated)
        {
            azurite.WithLifetime(ContainerLifetime.Session);
        }
        else
        {
            azurite.WithBlobPort(10000);
            azurite.WithQueuePort(10001);
            azurite.WithLifetime(ContainerLifetime.Persistent);
        }
    });

var blobs = storage.AddBlobs("blobs");
var queues = storage.AddQueues("queues");

var blobEndpoint = storage.GetEndpoint("blob");
var queueEndpoint = storage.GetEndpoint("queue");
var storageBlobUri = isIsolated
    ? ReferenceExpression.Create($"http://127.0.0.1:{blobEndpoint.Property(EndpointProperty.Port)}/devstoreaccount1")
    : ReferenceExpression.Create($"http://127.0.0.1:10000/devstoreaccount1");
var storageQueueUri = isIsolated
    ? ReferenceExpression.Create($"http://127.0.0.1:{queueEndpoint.Property(EndpointProperty.Port)}/devstoreaccount1/")
    : ReferenceExpression.Create($"http://127.0.0.1:10001/devstoreaccount1/");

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

var appEnv = "local";

var migrator = builder.AddProject<Projects.LAHistoricalMarkers_Migrator>("migrator")
    .WaitFor(db)
    .WithEnvironment("ConnectionStrings__DefaultConnection", db);

IResourceBuilder<IResourceWithWaitSupport> apiResource;
if (isIsolated && !string.IsNullOrWhiteSpace(aotWebBin) && File.Exists(aotWebBin))
{
    var aotApi = builder.AddExecutable("api", aotWebBin, Path.GetDirectoryName(aotWebBin)!)
        .WithHttpEndpoint(env: "PORT")
        .WithReference(db)
        .WaitForCompletion(migrator)
        .WaitFor(blobs)
        .WaitFor(queues)
        .WithEnvironment("ASPNETCORE_ENVIRONMENT", appEnv)
        .WithEnvironment("ConnectionStrings__DefaultConnection", db)
        .WithEnvironment("StorageSettings__Account", azuriteAccount)
        .WithEnvironment("StorageSettings__Key", azuriteKey)
        .WithEnvironment("StorageSettings__Uri", storageBlobUri)
        .WithEnvironment("StorageSettings__Container", "marker-photos")
        .WithEnvironment("QueueSettings__Uri", storageQueueUri)
        .WithEnvironment("QueueSettings__ConnectionString", queues)
        .WithEnvironment("QueueSettings__InviteEmailQueue", "la-hm-invites")
        .WithEnvironment("QueueSettings__SubmissionUpdateQueue", "la-hm-submission-updates")
        .WithEnvironment("QueueSettings__SecurityAlertQueue", "la-hm-security-alerts")
        .WithEnvironment("JwtSettings__SigningKey", "local-dev-only-la-historical-markers-jwt-key-48b!")
        .WithEnvironment("PasskeySettings__RpId", localRpId)
        .WithEnvironment("AuthSettings__BootstrapAdminEmail", "local-admin@lahistoricalmarkers.com")
        .WithEnvironment("FromEmail", "local@lahistoricalmarkers.com")
        .WithEnvironment("NotificationSettings__ToEmails", "local@lahistoricalmarkers.com");

    aotApi.WithEnvironment(ctx =>
    {
        var ep = aotApi.GetEndpoint("http");
        ctx.EnvironmentVariables["ASPNETCORE_URLS"] = ReferenceExpression.Create($"http://127.0.0.1:{ep.Property(EndpointProperty.TargetPort)}");
    });

    apiResource = aotApi;
}
else
{
    var projectApi = isIsolated
        ? builder.AddProject<Projects.LAHistoricalMarkers_Web>("api", options =>
            {
                options.ExcludeLaunchProfile = true;
            })
            .WithHttpEndpoint()
        : builder.AddProject<Projects.LAHistoricalMarkers_Web>("api", launchProfileName: "http");

    projectApi
        .WithReference(db)
        .WaitForCompletion(migrator)
        .WaitFor(blobs)
        .WaitFor(queues)
        .WithEnvironment("ASPNETCORE_ENVIRONMENT", appEnv)
        .WithEnvironment("ConnectionStrings__DefaultConnection", db)
        .WithEnvironment("StorageSettings__Account", azuriteAccount)
        .WithEnvironment("StorageSettings__Key", azuriteKey)
        .WithEnvironment("StorageSettings__Uri", storageBlobUri)
        .WithEnvironment("StorageSettings__Container", "marker-photos")
        .WithEnvironment("QueueSettings__Uri", storageQueueUri)
        .WithEnvironment("QueueSettings__ConnectionString", queues)
        .WithEnvironment("QueueSettings__InviteEmailQueue", "la-hm-invites")
        .WithEnvironment("QueueSettings__SubmissionUpdateQueue", "la-hm-submission-updates")
        .WithEnvironment("QueueSettings__SecurityAlertQueue", "la-hm-security-alerts")
        .WithEnvironment("JwtSettings__SigningKey", "local-dev-only-la-historical-markers-jwt-key-48b!")
        .WithEnvironment("PasskeySettings__RpId", localRpId)
        .WithEnvironment("AuthSettings__BootstrapAdminEmail", "local-admin@lahistoricalmarkers.com")
        .WithEnvironment("FromEmail", "local@lahistoricalmarkers.com")
        .WithEnvironment("NotificationSettings__ToEmails", "local@lahistoricalmarkers.com");

    apiResource = projectApi;
}

if (isIsolated && !string.IsNullOrWhiteSpace(aotWorkersBin) && File.Exists(aotWorkersBin))
{
    var aotWorkers = builder.AddExecutable("workers", aotWorkersBin, Path.GetDirectoryName(aotWorkersBin)!)
        .WithReference(db)
        .WaitFor(apiResource)
        .WaitFor(queues)
        .WithEnvironment("DOTNET_ENVIRONMENT", appEnv)
        .WithEnvironment("ASPNETCORE_ENVIRONMENT", appEnv)
        .WithEnvironment("ConnectionStrings__DefaultConnection", db)
        .WithEnvironment("StorageSettings__Account", azuriteAccount)
        .WithEnvironment("StorageSettings__Key", azuriteKey)
        .WithEnvironment("StorageSettings__Uri", storageBlobUri)
        .WithEnvironment("StorageSettings__Container", "marker-photos")
        .WithEnvironment("QueueSettings__Uri", storageQueueUri)
        .WithEnvironment("QueueSettings__ConnectionString", queues)
        .WithEnvironment("QueueSettings__InviteEmailQueue", "la-hm-invites")
        .WithEnvironment("QueueSettings__SubmissionUpdateQueue", "la-hm-submission-updates")
        .WithEnvironment("QueueSettings__SecurityAlertQueue", "la-hm-security-alerts")
        .WithEnvironment("JwtSettings__SigningKey", "local-dev-only-la-historical-markers-jwt-key-48b!")
        .WithEnvironment("PasskeySettings__RpId", localRpId)
        .WithEnvironment("FromEmail", "local@lahistoricalmarkers.com")
        .WithEnvironment("NotificationSettings__ToEmails", "local@lahistoricalmarkers.com");

    if (!string.IsNullOrWhiteSpace(testFcmSaJson))
    {
        aotWorkers.WithEnvironment("Fcm__ServiceAccountJson", testFcmSaJson);
    }
    if (!string.IsNullOrWhiteSpace(testFcmBaseUrl))
    {
        aotWorkers.WithEnvironment("Fcm__EndpointBaseUrl", testFcmBaseUrl);
    }
}
else
{
    var workers = builder.AddProject<Projects.LAHistoricalMarkers_QueueWorkers>("workers")
        .WithReference(db)
        .WaitFor(apiResource)
        .WaitFor(queues)
        .WithEnvironment("DOTNET_ENVIRONMENT", appEnv)
        .WithEnvironment("ASPNETCORE_ENVIRONMENT", appEnv)
        .WithEnvironment("ConnectionStrings__DefaultConnection", db)
        .WithEnvironment("StorageSettings__Account", azuriteAccount)
        .WithEnvironment("StorageSettings__Key", azuriteKey)
        .WithEnvironment("StorageSettings__Uri", storageBlobUri)
        .WithEnvironment("StorageSettings__Container", "marker-photos")
        .WithEnvironment("QueueSettings__Uri", storageQueueUri)
        .WithEnvironment("QueueSettings__ConnectionString", queues)
        .WithEnvironment("QueueSettings__InviteEmailQueue", "la-hm-invites")
        .WithEnvironment("QueueSettings__SubmissionUpdateQueue", "la-hm-submission-updates")
        .WithEnvironment("QueueSettings__SecurityAlertQueue", "la-hm-security-alerts")
        .WithEnvironment("JwtSettings__SigningKey", "local-dev-only-la-historical-markers-jwt-key-48b!")
        .WithEnvironment("PasskeySettings__RpId", localRpId)
        .WithEnvironment("FromEmail", "local@lahistoricalmarkers.com")
        .WithEnvironment("NotificationSettings__ToEmails", "local@lahistoricalmarkers.com");

    if (!string.IsNullOrWhiteSpace(testFcmSaJson))
    {
        workers.WithEnvironment("Fcm__ServiceAccountJson", testFcmSaJson);
    }
    if (!string.IsNullOrWhiteSpace(testFcmBaseUrl))
    {
        workers.WithEnvironment("Fcm__EndpointBaseUrl", testFcmBaseUrl);
    }
}

if (!string.IsNullOrWhiteSpace(endpointsFile))
{
    var targetPath = endpointsFile;
    builder.Eventing.Subscribe<ResourceReadyEvent>(apiResource.Resource, async (evt, ct) =>
    {
        var apiHttp = apiResource.Resource.Annotations
            .OfType<EndpointAnnotation>()
            .FirstOrDefault(e => e.Name == "http");
        var apiUrl = apiHttp?.AllocatedEndpoint?.UriString ?? "http://127.0.0.1:5295";
        var blobAllocated = blobEndpoint.IsAllocated ? blobEndpoint.Url : "http://127.0.0.1:10000";
        var photosUrl = $"{blobAllocated.TrimEnd('/')}/devstoreaccount1/marker-photos";
        var content = $"API_URL={apiUrl}\nPHOTOS_URL={photosUrl}\nREADY=1\n";
        var dir = Path.GetDirectoryName(targetPath);
        if (!string.IsNullOrEmpty(dir))
        {
            Directory.CreateDirectory(dir);
        }
        await File.WriteAllTextAsync(targetPath, content, ct);
    });
}

builder.Build().Run();
