using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.MarkerPhotos;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Markers;

public sealed class GetAuthoredMarkersRequestHandler
{
    private readonly IConnectionStringProvider connectionStringProvider;
    private readonly GetMarkerPhotosByMarkerIdsQueryHandler handleMarkerPhotosRequest;

    public GetAuthoredMarkersRequestHandler(
        IConnectionStringProvider connectionStringProvider,
        GetMarkerPhotosByMarkerIdsQueryHandler handleMarkerPhotosRequest)
    {
        this.connectionStringProvider = connectionStringProvider;
        this.handleMarkerPhotosRequest = handleMarkerPhotosRequest;
    }

    public async Task<List<MarkerDto>> HandleAsync(Guid userId, CancellationToken cancellationToken = default)
    {
        await using var connection = new SqlConnection(connectionStringProvider.GetConnectionString());
        await connection.OpenAsync(cancellationToken);

        var markers = (await connection.QueryAsync<MarkerDto>(
            @"
                SELECT [Id]
                    ,COALESCE([Name], '') AS [Name]
                    ,COALESCE([Description], '') AS [Description]
                    ,[Location].[Lat] AS [Latitude]
                    ,[Location].[Long] AS [Longitude]
                    ,[ImageFileName]
                    ,[IsApproved], [ModerationStatus], [RejectionReason], [RejectedAt], [ResubmittedAt]
                    ,[CreatedTimestamp]
                    ,[Type]
                FROM [dbo].[Marker]
                WHERE [SubmittedByUserId] = @UserId
                ORDER BY [CreatedTimestamp] DESC, [Id] DESC",
            new { UserId = userId })).ToList();

        if (markers.Count == 0)
        {
            return markers;
        }

        var markerIds = markers.Select(m => m.Id).ToList();
        var photos = await handleMarkerPhotosRequest.Handle(new GetMarkerPhotosByMarkerIdsQuery(markerIds), cancellationToken);
        var photosById = photos.ToLookup(p => p.MarkerId);
        foreach (var marker in markers)
        {
            marker.Photos = photosById[marker.Id].ToList();
        }

        return markers;
    }
}
