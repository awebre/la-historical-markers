using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Behaviors;
using LaHistoricalMarkers.Core.Data;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Markers;

public class GetMarkerByIdRequest
{
    public int Id { get; set; }

    [System.Text.Json.Serialization.JsonIgnore]
    public System.Guid? ViewerId { get; set; }

    [System.Text.Json.Serialization.JsonIgnore]
    public bool HasValidOtp { get; set; }

    [System.Text.Json.Serialization.JsonIgnore]
    public bool IncludeSubmitterInfo { get; set; }
}

public class GetMarkerByIdRequestHandler : IRequestHandler<GetMarkerByIdRequest, MarkerDto?>
{
    private readonly IConnectionStringProvider connectionStringProvider;

    public GetMarkerByIdRequestHandler(IConnectionStringProvider connectionStringProvider)
    {
        this.connectionStringProvider = connectionStringProvider;
    }

    public async Task<MarkerDto?> Handle(GetMarkerByIdRequest request, CancellationToken cancellationToken)
    {
        await using var connection = new SqlConnection(connectionStringProvider.GetConnectionString());
        await connection.OpenAsync(cancellationToken);

        return await ReadAsync(connection, request, null);
    }

    internal static async Task<MarkerDto?> ReadAsync(SqlConnection connection, GetMarkerByIdRequest request,
        System.Data.IDbTransaction? transaction)
    {
        MarkerDto? marker;
        if (request.IncludeSubmitterInfo)
        {
            marker = await connection.QueryFirstOrDefaultAsync<MarkerDto>(@"
            SELECT TOP (1) m.[Id]
                ,COALESCE(m.[Name], '') AS [Name]
                ,COALESCE(m.[Description], '') AS [Description]
                ,m.[Location].[Lat] AS [Latitude]
                ,m.[Location].[Long] AS [Longitude]
                ,m.[ImageFileName]
                ,m.[IsApproved], m.[ModerationStatus], m.[RejectionReason], m.[RejectedAt], m.[ResubmittedAt]
                ,m.[CreatedTimestamp]
                ,m.[Type]
                ,CAST(CASE WHEN m.[SubmittedByUserId] IS NOT NULL THEN 1 ELSE 0 END AS BIT) AS [HasSubmitter]
                ,NULLIF(u.[DisplayName], '') AS [SubmittedByDisplayName]
            FROM [dbo].[Marker] m
            LEFT JOIN [dbo].[Users] u ON u.[Id] = m.[SubmittedByUserId]
            WHERE m.[Id] = @id
            ", new { id = request.Id }, transaction);
        }
        else
        {
            marker = await connection.QueryFirstOrDefaultAsync<MarkerDto>(@"
            SELECT TOP (1) [Id]
                ,COALESCE([Name], '') AS [Name]
                ,COALESCE([Description], '') AS [Description]
                ,[Location].[Lat] AS [Latitude]
                ,[Location].[Long] AS [Longitude]
                ,[ImageFileName]
                ,[IsApproved], [ModerationStatus], [RejectionReason], [RejectedAt], [ResubmittedAt]
                ,[CreatedTimestamp]
                ,[Type]
            FROM [Marker]
            WHERE [Id] = @id AND ([IsApproved] = 1 OR [SubmittedByUserId] = @ViewerId OR @HasValidOtp = 1)
            ", new { id = request.Id, request.ViewerId, request.HasValidOtp }, transaction);
        }

        if (marker is null)
        {
            return null;
        }

        marker.Photos = (await connection.QueryAsync<MarkerPhotoDto>(@"
SELECT [FileGuid], [MarkerId] FROM [MarkerPhotos]
WHERE [MarkerId] = @markerId
  AND [IsApproved] = 1
ORDER BY [Id]
", new { markerId = request.Id }, transaction)).ToList();

        return marker;
    }
}