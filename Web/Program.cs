using System.Diagnostics;
using System.Runtime.CompilerServices;
using System.Text.Json;
using System.Text.Json.Serialization.Metadata;
using FastEndpoints;
using FastEndpoints.OpenApi;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.MarkerPhotos;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.Web;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Endpoints.MarkerPhotos;
using LAHistoricalMarkers.Web.Features.Auth;
using LAHistoricalMarkers.Web.Features.Moderation;
using LAHistoricalMarkers_Web;
using Microsoft.AspNetCore.Http.Features;

var startup = Stopwatch.StartNew();
var builder = WebApplication.CreateSlimBuilder(args);
if (builder.Environment.IsEnvironment("local") || builder.Environment.IsDevelopment())
{
    builder.WebHost.UseKestrelHttpsConfiguration();
}

if (RuntimeFeature.IsDynamicCodeSupported && builder.IsExportMode())
{
    // Documentation export exits before starting the host and needs no deployment secrets.
    builder.Configuration["JwtSettings:SigningKey"] = Convert.ToBase64String(System.Security.Cryptography.RandomNumberGenerator.GetBytes(32));
    builder.Configuration["StorageSettings:Uri"] = "https://example.invalid";
    builder.Configuration["QueueSettings:Uri"] = "https://example.invalid";
}

//Register custom services
builder.Services.AddLogging();
builder.Services.AddSingleton<IConnectionStringProvider>(_ =>
    new SqlConnectionStringProvider(builder.Configuration.GetConnectionString("DefaultConnection") ?? string.Empty));
builder.Services.AddScoped<OtpAuthService>();
builder.Services.AddScoped<MarkersService>();
builder.Services.AddSingleton<QueueService>();
builder.Services.AddScoped<ModerationService>();
builder.Services.AddScoped<PushTokenService>();
builder.Services.AddScoped<SubmissionOutcomeService>();

builder.Services.AddScoped<GetMarkerByIdRequestHandler>();
builder.Services.AddScoped<GetMarkerCountQueryHandler>();
builder.Services.AddScoped<GetMarkersByRegionRequestHandler>();
builder.Services.AddScoped<GetMarkerTextSearchRequestHandler>();
builder.Services.AddScoped<UploadPhotoRequestHandler>();
builder.Services.AddScoped<DeleteMarkerPhotoRequestHandler>();
builder.Services.AddScoped<SubmitMarkerRequestHandler>();
builder.Services.AddScoped<GetAuthoredMarkersRequestHandler>();
builder.Services.AddScoped<GetMarkerPhotosByMarkerIdsQueryHandler>();

//Bind settings from config
builder.Services.AddSingleton<StorageSettings>(services =>
    services.GetRequiredService<IConfiguration>().GetSection(nameof(StorageSettings)).Get<StorageSettings>() ?? new StorageSettings());
builder.Services.AddSingleton<QueueSettings>(services =>
    services.GetRequiredService<IConfiguration>().GetSection(nameof(QueueSettings)).Get<QueueSettings>() ?? new QueueSettings());
builder.Services.AddSingleton<NotificationSettings>(services =>
    services.GetRequiredService<IConfiguration>().GetSection(nameof(NotificationSettings)).Get<NotificationSettings>() ?? new NotificationSettings());

builder.Services.AddSingleton<ImageStorageService>();

// Web API queues emails for QueueWorkers; it never sends email directly.
builder.Services.AddSingleton<IEmailService, NullEmailService>();

builder.Services.AddAuthFeature(builder.Configuration, builder.Environment);
builder.Services.AddModerationFeature();

builder.Services.AddFastEndpoints(DiscoveredTypes.All);
if (RuntimeFeature.IsDynamicCodeSupported)
{
    builder.Services.OpenApiDocument(o =>
    {
        o.DocumentName = "v1";
        o.ShortSchemaNames = true;
        o.EndpointFilter = e => builder.Environment.IsEnvironment("local")
            || e.EndpointTags?.Contains(EndpointTagNames.PublicApi) is true;
    });
}

var app = builder.Build();
app.Logger.LogInformation("Host built at {ElapsedMs} ms", startup.ElapsedMilliseconds);
app.Lifetime.ApplicationStarted.Register(() =>
    app.Logger.LogInformation("ApplicationStarted at {ElapsedMs} ms", startup.ElapsedMilliseconds));
var firstRequest = 1;
app.Use((context, next) =>
{
    if (Interlocked.Exchange(ref firstRequest, 0) == 1)
        app.Logger.LogInformation("First request at {ElapsedMs} ms", startup.ElapsedMilliseconds);
    return next(context);
});
app.UseAuthentication();
app.UseAuthorization();
app.MapWellKnownAuthEndpoints();
app.MapGet("/delete-account", AccountDeletionPage.Render).AllowAnonymous();
app.UseFastEndpoints(c =>
{
    c.Binding.ReflectionCache.AddFromLAHistoricalMarkersWeb();
    c.Serializer.Options.AddSerializerContextsFromLAHistoricalMarkers_Web();
    c.Serializer.Options.TypeInfoResolverChain.Add(WebJsonContext.Default);
    c.Endpoints.RoutePrefix = "api";
    c.Endpoints.ShortNames = true;
#if DEBUG
    c.Endpoints.Filter = ep =>
        app.Environment.IsEnvironment("local") || ep.EndpointType != typeof(DevLoginEndpoint);
#endif
    // v1 sends JSON.stringify(null) for optional values. Keep numeric and named filters.
    c.Binding.ValueParserFor<RegionDto>(input =>
        ParseQuery(input.ToString(), WebJsonContext.Default.RegionDto));
    c.Binding.ValueParserFor<UserLocationDto>(input =>
        ParseQuery(input.ToString(), WebJsonContext.Default.UserLocationDto, optional: true));
    c.Binding.ValueParserFor<MarkerType[]>(input =>
        ParseQuery(input.ToString(), FilterJsonContext.Default.MarkerTypeArray, optional: true));
});
app.Logger.LogInformation("Endpoints registered at {ElapsedMs} ms", startup.ElapsedMilliseconds);

if (RuntimeFeature.IsDynamicCodeSupported)
{
    app.MapOpenApi();
    app.MapOpenApi("/swagger/{documentName}/swagger.json");
    await app.ExportOpenApiDocsAndExitAsync("v1");
}
else
{
    var document = Path.Combine(AppContext.BaseDirectory, "wwwroot", "openapi", "v1.json");
    app.MapGet("/openapi/v1.json", () => TypedResults.PhysicalFile(document, "application/json"));
    app.MapGet("/swagger/v1/swagger.json", () => TypedResults.PhysicalFile(document, "application/json"));
}
app.UseSwaggerUI(o => o.SwaggerEndpoint("/openapi/v1.json", "Louisiana Historical Markers"));

app.UseWhen(context => context.Request.Path.StartsWithSegments("/api/marker-photos"),
    appBuilder => appBuilder.Use(FileSizeLimitMiddleware));

if (!string.IsNullOrWhiteSpace(app.Services.GetRequiredService<AuthSettings>().BootstrapAdminEmail))
{
    using var scope = app.Services.CreateScope();
    var bootstrapSeeder = scope.ServiceProvider.GetRequiredService<BootstrapInviteSeeder>();
    await bootstrapSeeder.SeedIfNeededAsync();
}

app.Run();

static ParseResult ParseQuery<T>(string raw, JsonTypeInfo<T> type, bool optional = false)
{
    if (optional && (string.IsNullOrWhiteSpace(raw) || raw.Equals("null", StringComparison.OrdinalIgnoreCase)))
        return new ParseResult(true, null);

    try
    {
        return new ParseResult(true, JsonSerializer.Deserialize(raw, type));
    }
    catch (JsonException)
    {
        return new ParseResult(false, null);
    }
}

static async Task FileSizeLimitMiddleware(HttpContext context, RequestDelegate next)
{
    var requestBodySizeFeature = context.Features.Get<IHttpMaxRequestBodySizeFeature>();
    if (requestBodySizeFeature != null)
    {
        requestBodySizeFeature.MaxRequestBodySize = 200_000_000;
    }

    await next(context);
}
