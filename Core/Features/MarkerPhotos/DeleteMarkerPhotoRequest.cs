using System;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Data;
using LaHistoricalMarkers.Core.Features.FileStorage;
using MediatR;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.MarkerPhotos;

public enum DeleteMarkerPhotoOutcome
{
    Deleted,
    Forbidden
}

public class DeleteMarkerPhotoRequest : IRequest<DeleteMarkerPhotoOutcome>
{
    public Guid PhotoHandle { get; set; }
    public bool IsModerator { get; set; }
}

public class DeleteMarkerPhotoRequestHandler : IRequestHandler<DeleteMarkerPhotoRequest, DeleteMarkerPhotoOutcome>
{
    private readonly IConnectionStringProvider connectionStringProvider;
    private readonly ImageStorageService imageStorageService;

    public DeleteMarkerPhotoRequestHandler(
        ImageStorageService imageStorageService,
        IConnectionStringProvider connectionStringProvider)
    {
        this.imageStorageService = imageStorageService;
        this.connectionStringProvider = connectionStringProvider;
    }

    public async Task<DeleteMarkerPhotoOutcome> Handle(DeleteMarkerPhotoRequest request, CancellationToken cancellationToken)
    {
        var fileGuid = request.PhotoHandle.ToString("D");
        var fileGuidPng = $"{fileGuid}.png";
        var fileGuidCompact = request.PhotoHandle.ToString("N");
        var parameters = new { fileGuid, fileGuidPng, fileGuidCompact };

        await using var connection = new SqlConnection(connectionStringProvider.GetConnectionString());
        await connection.OpenAsync(cancellationToken);

        var isAttached = await connection.ExecuteScalarAsync<int>(
            new CommandDefinition(@"
SELECT CASE
    WHEN EXISTS (
        SELECT 1
        FROM [dbo].[MarkerPhotos]
        WHERE [FileGuid] IN (@fileGuid, @fileGuidPng, @fileGuidCompact)
    )
    OR EXISTS (
        SELECT 1
        FROM [dbo].[Marker]
        WHERE [ImageFileName] IN (@fileGuid, @fileGuidPng, @fileGuidCompact)
    )
    THEN 1 ELSE 0
END", parameters, cancellationToken: cancellationToken)) == 1;

        if (isAttached && !request.IsModerator)
        {
            return DeleteMarkerPhotoOutcome.Forbidden;
        }

        if (isAttached)
        {
            await connection.ExecuteAsync(
                new CommandDefinition(@"
DELETE FROM [dbo].[MarkerPhotos]
WHERE [FileGuid] IN (@fileGuid, @fileGuidPng, @fileGuidCompact);

UPDATE [dbo].[Marker]
SET [ImageFileName] = NULL
WHERE [ImageFileName] IN (@fileGuid, @fileGuidPng, @fileGuidCompact);",
                    parameters,
                    cancellationToken: cancellationToken));
        }

        await imageStorageService.Delete(request.PhotoHandle);
        return DeleteMarkerPhotoOutcome.Deleted;
    }
}