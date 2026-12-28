using System.Text.Json;
using FastEndpoints;
using FastEndpoints.Swagger;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.Emails;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using LAHistoricalMarkers.Web.Endpoints.Configuration;
using LAHistoricalMarkers.Web.Features.Auth;
using LAHistoricalMarkers.Web.Features.Moderation;
using MediatR;
using Microsoft.AspNetCore.Http.Features;

var builder = WebApplication.CreateBuilder(args);

//Register custom services
builder.Services.AddLogging();
builder.Services.AddSingleton<IConnectionStringProvider>(s =>
    new SqlConnectionStringProvider(s.GetRequiredService<IConfiguration>().GetConnectionString("DefaultConnection")));
builder.Services.AddScoped<OtpAuthService>();
builder.Services.AddScoped<MarkersService>();
builder.Services.AddSingleton<QueueService>();
builder.Services.AddScoped<ModerationService>();

builder.Services.AddMediatR(config => config.RegisterServicesFromAssemblyContaining<MarkerDto>())
    .AddScoped(typeof(IPipelineBehavior<,>), typeof(TransactionScopePipelineBehavior<,>));

//Bind settings from config
builder.Services.AddSingleton<StorageSettings>(services =>
    services.GetRequiredService<IConfiguration>().GetSection(nameof(StorageSettings)).Get<StorageSettings>() ?? new StorageSettings());
builder.Services.AddSingleton<QueueSettings>(services =>
    services.GetRequiredService<IConfiguration>().GetSection(nameof(QueueSettings)).Get<QueueSettings>() ?? new QueueSettings());
builder.Services.AddSingleton<NotificationSettings>(services =>
    services.GetRequiredService<IConfiguration>().GetSection(nameof(NotificationSettings)).Get<NotificationSettings>() ?? new NotificationSettings());

builder.Services.AddSingleton<ImageStorageService>(s =>
{
    var storageSettings = s.GetService<StorageSettings>();
    if (storageSettings is null)
    {
        throw new Exception($"{nameof(StorageSettings)} must be populated via Configuration");
    }

    return new ImageStorageService(storageSettings);
});

//TODO: this app doesn't actually use sendgrid, so we need to decouple things a little better
builder.Services.AddScoped<SendGridEmailService>(s =>
{
    var config = s.GetService<IConfiguration>();
    if (config is null)
    {
        throw new Exception("IConfiguration was not registered");
    }

    return new SendGridEmailService(config.GetSection("SendGrid").Value, config.GetSection("FromEmail").Value);
});

builder.Services.AddAuthFeature(builder.Configuration, builder.Environment);
builder.Services.AddModerationFeature();

builder.Services.AddFastEndpoints();
builder.Services.SwaggerDocument(o =>
{
    o.ShortSchemaNames = true;
    o.EndpointFilter = e =>
    {
        //Locally, we want the ability to test all endpoints via Swagger
        if (builder.Environment.IsEnvironment("local"))
        {
            return true;
        }

        return e.EndpointTags?.Contains(EndpointTagNames.PublicApi) is true;
    };
});

var app = builder.Build();
app.UseAuthentication();
app.UseAuthorization();
app.MapWellKnownAuthEndpoints();
app.UseFastEndpoints(c =>
{
    c.Endpoints.RoutePrefix = "api";
    c.Endpoints.ShortNames = true;
#if DEBUG
    c.Endpoints.Filter = ep =>
        app.Environment.IsEnvironment("local") || ep.EndpointType != typeof(DevLoginEndpoint);
#endif
    // Preserve v1 client-app query-string wire compatibility where JSON.stringify(null) sends "null".
    c.Binding.ValueParserFor<UserLocationDto>(input =>
    {
        var raw = input.ToString();
        if (string.IsNullOrWhiteSpace(raw) || raw.Equals("null", StringComparison.OrdinalIgnoreCase))
        {
            return new ParseResult(true, null);
        }

        try
        {
            return new ParseResult(true, JsonSerializer.Deserialize<UserLocationDto>(raw, JsonSerializerOptions.Web));
        }
        catch
        {
            return new ParseResult(false, null);
        }
    });
    c.Binding.ValueParserFor<MarkerType[]>(input =>
    {
        var raw = input.ToString();
        if (string.IsNullOrWhiteSpace(raw) || raw.Equals("null", StringComparison.OrdinalIgnoreCase))
        {
            return new ParseResult(true, null);
        }

        try
        {
            return new ParseResult(true, JsonSerializer.Deserialize<MarkerType[]>(raw, JsonSerializerOptions.Web));
        }
        catch
        {
            return new ParseResult(false, null);
        }
    });
});
app.UseSwaggerGen();

app.UseWhen(context => context.Request.Path.StartsWithSegments("/api/marker-photos"),
    appBuilder => appBuilder.Use(FileSizeLimitMiddleware));

DatabaseMigrator.Migrate(app.Configuration.GetConnectionString("DefaultConnection"), app.Logger);

using (var scope = app.Services.CreateScope())
{
    var bootstrapSeeder = scope.ServiceProvider.GetRequiredService<BootstrapInviteSeeder>();
    await bootstrapSeeder.SeedIfNeededAsync();
}

app.Run();

async Task FileSizeLimitMiddleware(HttpContext context, RequestDelegate next)
{
    var requestBodySizeFeature = context.Features.Get<IHttpMaxRequestBodySizeFeature>();
    if (requestBodySizeFeature != null)
    {
        requestBodySizeFeature.MaxRequestBodySize = 200_000_000;
    }

    await next(context);
}