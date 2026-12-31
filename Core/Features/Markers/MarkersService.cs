using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Features.Notifications;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Authentication;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LAHistoricalMarkers.Core.Settings;

namespace LaHistoricalMarkers.Core.Features.Markers;

public class MarkersService : BaseSqlService
{
    private readonly OtpAuthService authService;
    private readonly ImageStorageService? imageStorageService;

    public MarkersService(
        OtpAuthService authService,
        IConnectionStringProvider connectionProvider,
        ImageStorageService? imageStorageService = null) : base(connectionProvider)
    {
        this.authService = authService;
        this.imageStorageService = imageStorageService;
    }

    [Obsolete("This should only be used by the legacy Azure Functions")]
    public async Task<IEnumerable<MarkerDto>> GetMarkersByRegion(RegionDto region, UserLocationDto userLocation,
        MarkerType[] typeFilters = null)
    {
        //If no type filters are supplied then we assume that an older
        //client is querying us (one that isn't filter-aware)
        if (typeFilters == null || !typeFilters.Any()) typeFilters = Enum.GetValues<MarkerType>();

        var latitude = region.Latitude;
        var longitude = region.Longitude;

        //deltas map to 1 degree and represent the total number of degree from edge to edge
        //so we can calculate the lat/long of various edges by adding/subtracting half the delta
        //Note: this is an assumption that SEEMS to work - it may need re-evaluation
        var longitudeDelta = Math.Clamp(region.LongitudeDelta, 0.0001m, 170m);
        var latitudeDelta = Math.Clamp(
            region.LatitudeDelta > 0 ? region.LatitudeDelta : longitudeDelta,
            0.0001m,
            170m);

        var topLat = Math.Clamp(latitude + latitudeDelta / 2, -89.9m, 89.9m).ToString(System.Globalization.CultureInfo.InvariantCulture);
        var bottomLat = Math.Clamp(latitude - latitudeDelta / 2, -89.9m, 89.9m).ToString(System.Globalization.CultureInfo.InvariantCulture);
        var leftLong = Math.Clamp(longitude - longitudeDelta / 2, -179.9m, 179.9m).ToString(System.Globalization.CultureInfo.InvariantCulture);
        var rightLong = Math.Clamp(longitude + longitudeDelta / 2, -179.9m, 179.9m).ToString(System.Globalization.CultureInfo.InvariantCulture);

        //user lat/long are used to calculate distance
        //if no user lat/long is supplied, we'll use the center of the map
        var userLatitude = userLocation?.Latitude ?? latitude;
        var userLongitude = userLocation?.Longitude ?? longitude;

        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var result = await connection.QueryAsync<MarkerDto>(@"
            SELECT TOP (1000) [Id]
                ,[Name]
                ,[Description]
                ,[Location].[Lat] AS [Latitude]
                ,[Location].[Long] AS [Longitude]
                ,[ImageFileName]
                ,[IsApproved], [ModerationStatus]
                ,[CreatedTimestamp]
                ,GEOGRAPHY::Point(@userLatitude, @userLongitude, 4326).STDistance([Location]) AS Distance
                ,[Type]
            FROM [Marker]
            WHERE GEOGRAPHY::STPolyFromText('Polygon(( ' + @rightLong + ' ' + @bottomLat + ', ' + @rightLong + ' ' + @topLat + ', ' + @leftLong + ' ' + @topLat + ', ' + @leftLong + ' ' + @bottomLat + ', ' + @rightLong + ' ' + @bottomLat + '))', 4326).STIntersects([Location]) = 1
            AND [Type] IN @typeFilters
            AND [IsApproved] = 1
            ORDER BY Distance",
            new
            {
                latitude,
                longitude,
                topLat,
                bottomLat,
                leftLong,
                rightLong,
                userLatitude,
                userLongitude,
                typeFilters = typeFilters.Select(x => x.ToString())
            }, transaction);
        transaction.Commit();
        return result.AsList();
    }

    [Obsolete("This should only be used by the legacy Azure Functions")]
    public async Task<PendingSubmissionDto> AddMarkerSubmission(MarkerSubmissionDto submission, string fileHandle)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var id = await connection.QuerySingleAsync<int>(@"
            INSERT INTO [Marker] (
                [Name], 
                [Description], 
                [Location], 
                [IsApproved], [ModerationStatus],
                [CreatedTimestamp],
                [ImageFileName],
                [Type]
            )
            OUTPUT INSERTED.Id
            VALUES (
                @name,
                @description,
                GEOGRAPHY::Point(@latitude, @longitude, 4326),
                0, 'Pending',
                SYSDATETIMEOFFSET(),
                @imageFileName,
                @type
            )",
            new
            {
                name = submission.Name,
                description = submission.Description,
                latitude = submission.Latitude,
                longitude = submission.Longitude,
                imageFileName = fileHandle,
                type = submission.Type.ToString()
            }, transaction);
        transaction.Commit();

        return new PendingSubmissionDto
        {
            Id = id,
            Name = submission.Name,
            Description = submission.Description,
            Latitude = submission.Latitude,
            Longitude = submission.Longitude,
            ImageFileName = fileHandle,
            DeepLinkBaseUrl = NotificationSettings.DefaultDeepLinkBaseUrl,
            Type = submission.Type.ToString()
        };
    }

    [Obsolete("This should only be used by the legacy Azure Functions")]
    public async Task<MarkerDto> GetMarkerById(int id)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var result = await connection.QueryFirstOrDefaultAsync<MarkerDto>(@"
            SELECT TOP (1) [Id]
                ,[Name]
                ,[Description]
                ,[Location].[Lat] AS [Latitude]
                ,[Location].[Long] AS [Longitude]
                ,[ImageFileName]
                ,[IsApproved], [ModerationStatus]
                ,[CreatedTimestamp]
                ,[Type]
            FROM [Marker]
            WHERE [Id] = @id AND [IsApproved] = 1
            ", new { id }, transaction);
        transaction.Commit();
        return result;
    }

    [Obsolete("This should only be used by the legacy Azure Functions")]
    public async Task<EditMarkerResult> EditMarker(EditMarkerDto markerDto, string otp)
    {
        var (result, _) = await EditMarkerWithTransitionAsync(markerDto, otp);
        return result;
    }

    public async Task<(EditMarkerResult Result, LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? Notification)> EditMarkerWithTransitionAsync(
        EditMarkerDto markerDto,
        string otp)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var authResult = await authService.GetAuthResult(markerDto.Id, otp, transaction);

        if (authResult == AuthResult.Denied)
        {
            transaction.Commit();
            return (EditMarkerResult.Unauthenticated, null);
        }

        var prior = await connection.QuerySingleOrDefaultAsync<MarkerApprovalStateRow>(
            "SELECT [IsApproved], [SubmittedByUserId], COALESCE([Name], '') AS [Name] FROM [dbo].[Marker] WHERE [Id] = @id",
            new { id = markerDto.Id },
            transaction);

        connection.Execute(@"
            UPDATE [dbo].[Marker]
            SET 
                [Name] = @name,
                [Description] = @description,
                [Location] = GEOGRAPHY::Point(@latitude, @longitude, 4326),
                [Type] = @type,
                [IsApproved] = @isApproved,
                [ModerationStatus] = CASE WHEN @isApproved = 1 THEN 'Approved' WHEN [ModerationStatus] = 'Rejected' THEN 'Rejected' ELSE 'Pending' END,
                [RejectionReason] = CASE WHEN @isApproved = 0 THEN [RejectionReason] END,
                [RejectedAt] = CASE WHEN @isApproved = 0 THEN [RejectedAt] END,
                [RejectedByUserId] = CASE WHEN @isApproved = 0 THEN [RejectedByUserId] END
            WHERE Id = @id",
            new
            {
                id = markerDto.Id,
                name = markerDto.Name,
                description = markerDto.Description,
                latitude = markerDto.Latitude,
                longitude = markerDto.Longitude,
                type = markerDto.Type.ToString(),
                isApproved = markerDto.IsApproved
            }, transaction);
        if (markerDto.IsApproved)
            await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, markerDto.Id);
        transaction.Commit();

        LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? notification = null;
        if (prior is not null && !prior.IsApproved && markerDto.IsApproved && prior.SubmittedByUserId.HasValue)
        {
            notification = new LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage
            {
                RecipientUserId = prior.SubmittedByUserId.Value,
                Kind = LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage.KindApproved,
                MarkerId = markerDto.Id,
                MarkerName = string.IsNullOrWhiteSpace(markerDto.Name) ? prior.Name : markerDto.Name
            };
        }

        return (EditMarkerResult.Succes, notification);
    }

    public async Task<(bool Updated, string? ValidationError, LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? Notification)> EditMarkerAsModeratorAsync(
        EditMarkerDto markerDto,
        Guid? actorUserId = null)
    {
        var trimmedName = (markerDto.Name ?? string.Empty).Trim();
        if (string.IsNullOrWhiteSpace(trimmedName) || trimmedName.Length > 256)
        {
            return (false, "Marker name must be between 1 and 256 characters.", null);
        }

        var description = markerDto.Description ?? string.Empty;

        // Parse and deduplicate optional moderator PhotoGuids when supplied
        List<Guid>? desiredGuids = null;
        if (markerDto.PhotoGuids is not null)
        {
            desiredGuids = new List<Guid>();
            var seen = new HashSet<Guid>();
            foreach (var raw in markerDto.PhotoGuids)
            {
                if (!TryParsePhotoGuid(raw, out var parsed) || parsed == Guid.Empty)
                {
                    return (false, "One or more photo GUIDs are invalid.", null);
                }
                if (seen.Add(parsed))
                {
                    desiredGuids.Add(parsed);
                }
            }

            if (TryParsePhotoGuid(markerDto.PrimaryPhotoGuid, out var primaryGuid) && seen.Contains(primaryGuid))
            {
                desiredGuids.Remove(primaryGuid);
                desiredGuids.Insert(0, primaryGuid);
            }

            if (desiredGuids.Count > 10)
            {
                return (false, "A marker cannot have more than 10 photos.", null);
            }
        }

        var safeToDeleteBlobs = new List<Guid>();
        MarkerApprovalStateRow? prior;
        int affected;

        await using (var connection = GetConnection())
        {
            await connection.OpenAsync();
            await using var transaction = await connection.BeginTransactionAsync();

            try
            {
                prior = await connection.QuerySingleOrDefaultAsync<MarkerApprovalStateRow>(
                    "SELECT [IsApproved], [SubmittedByUserId], COALESCE([Name], '') AS [Name], [ImageFileName] FROM [dbo].[Marker] WHERE [Id] = @id",
                    new { id = markerDto.Id },
                    transaction);

                if (prior is null)
                {
                    await transaction.RollbackAsync();
                    return (false, null, null);
                }

                if (desiredGuids is not null)
                {
                    // Ensure none of the desired photo GUIDs belong to a DIFFERENT marker
                    if (desiredGuids.Count > 0)
                    {
                        var candidateForms = desiredGuids
                            .SelectMany(g => new[] { g.ToString("D"), $"{g:D}.png", g.ToString("N") })
                            .Distinct(StringComparer.OrdinalIgnoreCase)
                            .ToArray();

                        var foreignOwned = await connection.ExecuteScalarAsync<int>(
                            @"
                                SELECT CASE
                                    WHEN EXISTS (
                                        SELECT 1 FROM [dbo].[MarkerPhotos]
                                        WHERE [FileGuid] IN @Candidates AND [MarkerId] <> @MarkerId
                                    )
                                    OR EXISTS (
                                        SELECT 1 FROM [dbo].[Marker]
                                        WHERE [ImageFileName] IN @Candidates AND [Id] <> @MarkerId
                                    )
                                    THEN 1 ELSE 0
                                END",
                            new { Candidates = candidateForms, MarkerId = markerDto.Id },
                            transaction) == 1;

                        if (foreignOwned)
                        {
                            await transaction.RollbackAsync();
                            return (false, "One or more photos already belong to another marker.", null);
                        }
                    }

                    // Collect currently approved photos (with metadata) on this marker so we preserve submitter/timestamps & prune removed blobs
                    var currentApproved = (await connection.QueryAsync<ExistingPhotoMetaRow>(
                        @"
                            SELECT [FileGuid], [SubmittedByUserId], [CreatedAtUtc]
                            FROM [dbo].[MarkerPhotos]
                            WHERE [MarkerId] = @MarkerId AND [IsApproved] = 1",
                        new { MarkerId = markerDto.Id },
                        transaction)).ToList();

                    var currentMetaByGuid = new Dictionary<Guid, ExistingPhotoMetaRow>();
                    var currentOwnedGuids = new HashSet<Guid>();
                    foreach (var row in currentApproved)
                    {
                        if (TryParsePhotoGuid(row.FileGuid, out var g))
                        {
                            currentOwnedGuids.Add(g);
                            currentMetaByGuid.TryAdd(g, row);
                        }
                    }
                    if (TryParsePhotoGuid(prior.ImageFileName, out var legacyGuid))
                    {
                        currentOwnedGuids.Add(legacyGuid);
                    }

                    var desiredSet = new HashSet<Guid>(desiredGuids);
                    var droppedGuids = currentOwnedGuids.Where(g => !desiredSet.Contains(g)).ToList();

                    // Re-sync ONLY approved rows (preserve any pending IsApproved = 0 community photos unless explicitly approved)
                    await connection.ExecuteAsync(
                        "DELETE FROM [dbo].[MarkerPhotos] WHERE [MarkerId] = @MarkerId AND [IsApproved] = 1",
                        new { MarkerId = markerDto.Id },
                        transaction);

                    foreach (var guid in desiredGuids)
                    {
                        var guidStr = guid.ToString("D");
                        var guidPng = $"{guidStr}.png";
                        var guidCompact = guid.ToString("N");
                        var updatedPending = await connection.ExecuteAsync(
                            @"
                                UPDATE [dbo].[MarkerPhotos]
                                SET [IsApproved] = 1
                                WHERE [MarkerId] = @MarkerId
                                  AND [FileGuid] IN (@GuidStr, @GuidPng, @GuidCompact)",
                            new { MarkerId = markerDto.Id, GuidStr = guidStr, GuidPng = guidPng, GuidCompact = guidCompact },
                            transaction);

                        if (updatedPending == 0)
                        {
                            currentMetaByGuid.TryGetValue(guid, out var existingMeta);
                            await connection.ExecuteAsync(
                                @"
                                    INSERT INTO [dbo].[MarkerPhotos] ([FileGuid], [MarkerId], [IsApproved], [SubmittedByUserId], [CreatedAtUtc])
                                    VALUES (@GuidStr, @MarkerId, 1, @SubmittedByUserId, @CreatedAtUtc)",
                                new
                                {
                                    GuidStr = guidStr,
                                    MarkerId = markerDto.Id,
                                    SubmittedByUserId = existingMeta?.SubmittedByUserId,
                                    CreatedAtUtc = existingMeta?.CreatedAtUtc ?? DateTimeOffset.UtcNow,
                                },
                                transaction);
                        }
                    }

                    var newImageFileName = desiredGuids.Count > 0 ? $"{desiredGuids[0]:D}.png" : null;

                    affected = await connection.ExecuteAsync(@"
                        UPDATE [dbo].[Marker]
                        SET
                            [Name] = @name,
                            [Description] = @description,
                            [Location] = GEOGRAPHY::Point(@latitude, @longitude, 4326),
                            [Type] = @type,
                            [IsApproved] = @isApproved,
                            [ModerationStatus] = CASE WHEN @isApproved = 1 THEN 'Approved' WHEN [ModerationStatus] = 'Rejected' THEN 'Rejected' ELSE 'Pending' END,
                            [RejectionReason] = CASE WHEN @isApproved = 0 THEN [RejectionReason] END,
                            [RejectedAt] = CASE WHEN @isApproved = 0 THEN [RejectedAt] END,
                            [RejectedByUserId] = CASE WHEN @isApproved = 0 THEN [RejectedByUserId] END,
                            [ImageFileName] = @imageFileName
                        WHERE [Id] = @id",
                        new
                        {
                            id = markerDto.Id,
                            name = trimmedName,
                            description,
                            latitude = markerDto.Latitude,
                            longitude = markerDto.Longitude,
                            type = markerDto.Type.ToString(),
                            isApproved = markerDto.IsApproved,
                            imageFileName = newImageFileName
                        }, transaction);

                    foreach (var guid in droppedGuids)
                    {
                        var forms = new[] { guid.ToString("D"), $"{guid:D}.png", guid.ToString("N") };
                        var stillReferenced = await connection.ExecuteScalarAsync<int>(
                            @"
                                SELECT CASE
                                    WHEN EXISTS (SELECT 1 FROM [dbo].[MarkerPhotos] WHERE [FileGuid] IN @Forms)
                                      OR EXISTS (SELECT 1 FROM [dbo].[Marker] WHERE [ImageFileName] IN @Forms)
                                    THEN 1 ELSE 0
                                END",
                            new { Forms = forms },
                            transaction) == 1;

                        if (!stillReferenced)
                        {
                            safeToDeleteBlobs.Add(guid);
                        }
                    }
                }
                else
                {
                    affected = await connection.ExecuteAsync(@"
                        UPDATE [dbo].[Marker]
                        SET
                            [Name] = @name,
                            [Description] = @description,
                            [Location] = GEOGRAPHY::Point(@latitude, @longitude, 4326),
                            [Type] = @type,
                            [IsApproved] = @isApproved,
                            [ModerationStatus] = CASE WHEN @isApproved = 1 THEN 'Approved' WHEN [ModerationStatus] = 'Rejected' THEN 'Rejected' ELSE 'Pending' END,
                            [RejectionReason] = CASE WHEN @isApproved = 0 THEN [RejectionReason] END,
                            [RejectedAt] = CASE WHEN @isApproved = 0 THEN [RejectedAt] END,
                            [RejectedByUserId] = CASE WHEN @isApproved = 0 THEN [RejectedByUserId] END
                        WHERE [Id] = @id",
                        new
                        {
                            id = markerDto.Id,
                            name = trimmedName,
                            description,
                            latitude = markerDto.Latitude,
                            longitude = markerDto.Longitude,
                            type = markerDto.Type.ToString(),
                            isApproved = markerDto.IsApproved
                        }, transaction);
                }

                if (affected > 0)
                {
                    if (markerDto.IsApproved)
                        await SubmissionOutcomeService.DismissRejectionsAsync(connection, transaction, markerDto.Id);
                    await authService.RevokeOtpsForMarkerAsync(markerDto.Id, transaction);
                }

                await transaction.CommitAsync();
            }
            catch
            {
                await transaction.RollbackAsync();
                throw;
            }
        }

        if (imageStorageService is not null)
        {
            foreach (var guid in safeToDeleteBlobs)
            {
                try
                {
                    await imageStorageService.Delete(guid);
                }
                catch
                {
                    // Best-effort blob cleanup after DB edit succeeds.
                }
            }
        }

        LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? notification = null;
        if (affected > 0 && prior is not null && !prior.IsApproved && markerDto.IsApproved &&
            prior.SubmittedByUserId.HasValue && prior.SubmittedByUserId != actorUserId)
        {
            notification = new LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage
            {
                RecipientUserId = prior.SubmittedByUserId.Value,
                Kind = LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage.KindApproved,
                MarkerId = markerDto.Id,
                MarkerName = string.IsNullOrWhiteSpace(trimmedName) ? prior.Name : trimmedName
            };
        }

        return (affected > 0, null, notification);
    }

    private static bool TryParsePhotoGuid(string? raw, out Guid parsed)
    {
        parsed = Guid.Empty;
        if (string.IsNullOrWhiteSpace(raw)) return false;
        var trimmed = raw.Trim();
        if (trimmed.EndsWith(".png", StringComparison.OrdinalIgnoreCase))
        {
            trimmed = trimmed[..^4];
        }
        return Guid.TryParse(trimmed, out parsed);
    }

    internal sealed class MarkerApprovalStateRow
    {
        public bool IsApproved { get; set; }
        public Guid? SubmittedByUserId { get; set; }
        public string Name { get; set; } = string.Empty;
        public string? ImageFileName { get; set; }
    }

    internal sealed class ExistingPhotoMetaRow
    {
        public string FileGuid { get; set; } = string.Empty;
        public Guid? SubmittedByUserId { get; set; }
        public DateTimeOffset CreatedAtUtc { get; set; }
    }

    [Obsolete("This should only be used by the legacy Azure Functions")]
    public async Task<IEnumerable<MarkerDto>> GetMarkersBySearchTerm(string search, UserLocationDto userLocation)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();
        var result = await connection.QueryAsync<MarkerDto>(@"
            SELECT TOP (50)
                 [Id]
                ,[Name]
                ,[Description]
                ,[Location].[Lat] AS [Latitude]
                ,[Location].[Long] AS [Longitude]
                ,[ImageFileName]
                ,[IsApproved], [ModerationStatus]
                ,[CreatedTimestamp]
                ,GEOGRAPHY::Point(@userLatitude, @userLongitude, 4326).STDistance([Location]) AS Distance
                ,[Type]
            FROM [Marker]
            WHERE [IsApproved] = 1 AND ([Name] LIKE @search OR [Description] LIKE @search)
            ORDER BY Distance",
            new
            {
                search = $"%{search}%",
                userLatitude = userLocation.Latitude,
                userLongitude = userLocation.Longitude
            }, transaction);
        transaction.Commit();
        return result.ToList();
    }
}