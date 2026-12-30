using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.Authentication;
using LAHistoricalMarkers.Core.Settings;

namespace LaHistoricalMarkers.Core.Features.Markers;

public class MarkersService : BaseSqlService
{
    private readonly OtpAuthService authService;

    public MarkersService(OtpAuthService authService, IConnectionStringProvider connectionProvider) : base(
        connectionProvider)
    {
        this.authService = authService;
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
                ,[IsApproved]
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
                [IsApproved], 
                [CreatedTimestamp],
                [ImageFileName],
                [Type]
            )
            OUTPUT INSERTED.Id
            VALUES (
                @name,
                @description,
                GEOGRAPHY::Point(@latitude, @longitude, 4326),
                0,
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
                ,[IsApproved]
                ,[CreatedTimestamp]
                ,[Type]
            FROM [Marker]
            WHERE [Id] = @id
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
                [IsApproved] = @isApproved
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

    public async Task<(bool Updated, LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? Notification)> EditMarkerAsModeratorAsync(
        EditMarkerDto markerDto,
        Guid? actorUserId = null)
    {
        using var connection = GetConnection();
        connection.Open();
        using var transaction = connection.BeginTransaction();

        var prior = await connection.QuerySingleOrDefaultAsync<MarkerApprovalStateRow>(
            "SELECT [IsApproved], [SubmittedByUserId], COALESCE([Name], '') AS [Name] FROM [dbo].[Marker] WHERE [Id] = @id",
            new { id = markerDto.Id },
            transaction);

        var affected = await connection.ExecuteAsync(@"
            UPDATE [dbo].[Marker]
            SET
                [Name] = @name,
                [Description] = @description,
                [Location] = GEOGRAPHY::Point(@latitude, @longitude, 4326),
                [Type] = @type,
                [IsApproved] = @isApproved
            WHERE [Id] = @id",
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

        if (affected > 0)
        {
            await authService.RevokeOtpsForMarkerAsync(markerDto.Id, transaction);
        }

        transaction.Commit();

        LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage? notification = null;
        if (affected > 0 && prior is not null && !prior.IsApproved && markerDto.IsApproved &&
            prior.SubmittedByUserId.HasValue && prior.SubmittedByUserId != actorUserId)
        {
            notification = new LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage
            {
                RecipientUserId = prior.SubmittedByUserId.Value,
                Kind = LaHistoricalMarkers.Core.Features.Notifications.SubmissionStatusUpdateQueueMessage.KindApproved,
                MarkerId = markerDto.Id,
                MarkerName = string.IsNullOrWhiteSpace(markerDto.Name) ? prior.Name : markerDto.Name
            };
        }

        return (affected > 0, notification);
    }

    internal sealed class MarkerApprovalStateRow
    {
        public bool IsApproved { get; set; }
        public Guid? SubmittedByUserId { get; set; }
        public string Name { get; set; } = string.Empty;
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
                ,[IsApproved]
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