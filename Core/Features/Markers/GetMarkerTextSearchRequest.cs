using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.MarkerPhotos;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Markers;

public record GetMarkerTextSearchRequest(string? Search, UserLocationDto? UserLocation)
    : IIgnoreTransaction;

public class GetMarkerTextSearchRequestHandler : IRequestHandler<GetMarkerTextSearchRequest, IEnumerable<MarkerDto>>
{
    private readonly IConnectionStringProvider connectionStringProvider;

    private readonly GetMarkerPhotosByMarkerIdsQueryHandler handleMarkerPhotosRequest;

    public GetMarkerTextSearchRequestHandler(IConnectionStringProvider connectionStringProvider,
        GetMarkerPhotosByMarkerIdsQueryHandler handleMarkerPhotosRequest)
    {
        this.connectionStringProvider = connectionStringProvider;
        this.handleMarkerPhotosRequest = handleMarkerPhotosRequest;
    }

    public async Task<IEnumerable<MarkerDto>> Handle(GetMarkerTextSearchRequest request, CancellationToken token)
    {
        await using var connection = new SqlConnection(connectionStringProvider.GetConnectionString());
        await connection.OpenAsync(token);
        var markers = (await connection.QueryAsync<MarkerDto>(@"
            SELECT TOP (50)
                 [Id]
                ,COALESCE([Name], '') AS [Name]
                ,COALESCE([Description], '') AS [Description]
                ,[Location].[Lat] AS [Latitude]
                ,[Location].[Long] AS [Longitude]
                ,[ImageFileName]
                ,[IsApproved], [ModerationStatus]
                ,[CreatedTimestamp]
                ,CASE
                    WHEN @userLatitude IS NULL OR @userLongitude IS NULL THEN 0
                    ELSE GEOGRAPHY::Point(@userLatitude, @userLongitude, 4326).STDistance([Location])
                 END AS Distance
                ,[Type]
            FROM [Marker]
            WHERE [IsApproved] = 1 AND ([Name] LIKE @search OR [Description] LIKE @search)
            ORDER BY Distance",
            new
            {
                search = $"%{request.Search}%",
                userLatitude = request.UserLocation?.Latitude,
                userLongitude = request.UserLocation?.Longitude
            })).ToList();

        if (markers.Count == 0)
        {
            return markers;
        }

        var markerIds = markers.Select(x => x.Id).ToList();
        var photos = await handleMarkerPhotosRequest.Handle(new GetMarkerPhotosByMarkerIdsQuery(markerIds), token);
        var photosById = photos.ToLookup(x => x.MarkerId);
        foreach (var marker in markers)
        {
            marker.Photos = photosById[marker.Id].ToList();
        }

        return markers;
    }
}