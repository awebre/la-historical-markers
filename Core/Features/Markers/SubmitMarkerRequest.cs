using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Infrastructure;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Data.SqlClient;
using Microsoft.Extensions.Logging;
using System;
using System.Text.Json.Serialization;

namespace LaHistoricalMarkers.Core.Features.Markers;

public sealed class DuplicateMarkerPhotoException : Exception
{
    public DuplicateMarkerPhotoException(string message) : base(message)
    {
    }
}

public class SubmitMarkerRequest : MarkerSubmissionDto
{
    public List<Guid> ImageGuids { get; set; } = new();

    [JsonIgnore]
    public Guid? SubmittedByUserId { get; set; }
}

public class SubmitMarkerRequestHandler : IRequestHandler<SubmitMarkerRequest, PendingSubmissionDto>
{
    public const int MaxPhotosPerMarker = 10;

    private readonly IConnectionStringProvider connectionStringProvider;
    private readonly ImageStorageService imageStorageService;
    private readonly ILogger<SubmitMarkerRequest> logger;
    private readonly QueueService queueService;
    private readonly QueueSettings queueSettings;
    private readonly NotificationSettings notificationSettings;

    public SubmitMarkerRequestHandler(
        ImageStorageService imageStorageService,
        IConnectionStringProvider connectionStringProvider,
        QueueService queueService,
        QueueSettings queueSettings,
        NotificationSettings notificationSettings,
        ILogger<SubmitMarkerRequest> logger)
    {
        this.imageStorageService = imageStorageService;
        this.connectionStringProvider = connectionStringProvider;
        this.queueService = queueService;
        this.queueSettings = queueSettings;
        this.notificationSettings = notificationSettings;
        this.logger = logger;
    }

    public async Task<PendingSubmissionDto> Handle(SubmitMarkerRequest request, CancellationToken cancellationToken)
    {
        var imageGuids = (request.ImageGuids ?? new List<Guid>())
            .Where(g => g != Guid.Empty)
            .Distinct()
            .ToList();

        if (imageGuids.Count > MaxPhotosPerMarker)
        {
            throw new DuplicateMarkerPhotoException($"A maximum of {MaxPhotosPerMarker} photos can be attached to a marker.");
        }

        await using var connection = new SqlConnection(connectionStringProvider.GetConnectionString());
        await connection.OpenAsync(cancellationToken);

        // H-A: Reject any submitted photo GUID already attached to another marker (in MarkerPhotos or legacy ImageFileName).
        if (imageGuids.Count > 0)
        {
            var candidateValues = imageGuids
                .SelectMany(g => new[] { g.ToString("D"), $"{g:D}.png", g.ToString("N") })
                .ToArray();

            var alreadyAttached = await connection.ExecuteScalarAsync<int>(
                @"
                    SELECT CASE
                        WHEN EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE [FileGuid] IN @Candidates)
                          OR EXISTS (SELECT 1 FROM [dbo].[Marker] WHERE [ImageFileName] IN @Candidates)
                        THEN 1 ELSE 0
                    END",
                new { Candidates = candidateValues, cancellationToken }) == 1;

            if (alreadyAttached)
            {
                throw new DuplicateMarkerPhotoException("One or more photo GUIDs are already attached to an existing marker.");
            }
        }

        string fileHandle = null;
        if (!string.IsNullOrEmpty(request.Base64Image))
        {
            var fileBytes = Convert.FromBase64String(request.Base64Image);
            fileHandle = await imageStorageService.UploadFileAndGetHandle(fileBytes);
            var trimmed = fileHandle.EndsWith(".png", StringComparison.OrdinalIgnoreCase)
                ? fileHandle[..^4]
                : fileHandle;
            if (Guid.TryParse(trimmed, out var uploadedGuid) && !imageGuids.Contains(uploadedGuid))
            {
                imageGuids.Insert(0, uploadedGuid);
            }
        }
        else
        {
            var fileGuid = imageGuids.FirstOrDefault();
            fileHandle = fileGuid == Guid.Empty ? null : $"{fileGuid}.png";
        }

        var id = await connection.QuerySingleAsync<int>(@"
            INSERT INTO [Marker] (
                [Name], 
                [Description], 
                [Location], 
                [IsApproved], [ModerationStatus],
                [CreatedTimestamp],
                [ImageFileName],
                [Type],
                [SubmittedByUserId]
            )
            OUTPUT INSERTED.Id
            VALUES (
                @name,
                @description,
                GEOGRAPHY::Point(@latitude, @longitude, 4326),
                0, 'Pending',
                SYSDATETIMEOFFSET(),
                @imageFileName,
                @type,
                @submittedByUserId
            )",
            new
            {
                name = request.Name,
                description = request.Description,
                latitude = request.Latitude,
                longitude = request.Longitude,
                imageFileName = fileHandle,
                type = request.Type.ToString(),
                submittedByUserId = request.SubmittedByUserId
            });

        foreach (var guid in imageGuids)
        {
            await connection.ExecuteAsync(@"
INSERT INTO [dbo].[MarkerPhotos] (FileGuid, MarkerId, SubmittedByUserId)
VALUES (@fileGuid, @markerId, @SubmittedByUserId)
", new { fileGuid = guid.ToString("D"), markerId = id, request.SubmittedByUserId });
        }

        var pending = new PendingSubmissionDto
        {
            Id = id,
            Name = request.Name,
            Description = request.Description,
            Latitude = request.Latitude,
            Longitude = request.Longitude,
            ImageFileName = fileHandle,
            DeepLinkBaseUrl = notificationSettings.ResolveDeepLinkBaseUrl(),
            Type = request.Type.ToString()
        };

        logger.LogInformation($"DeepLinkBaseUrl: {pending.DeepLinkBaseUrl}");
        await queueService.SendMessage(pending, queueSettings.ApprovalEmailQueue);

        return pending;
    }
}