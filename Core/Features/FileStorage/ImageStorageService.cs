using System;
using System.IO;
using System.Threading.Tasks;
using Azure.Identity;
using Azure.Storage;
using Azure.Storage.Blobs;
using Azure.Storage.Blobs.Models;
using LAHistoricalMarkers.Core.Settings;

namespace LaHistoricalMarkers.Core.Features.FileStorage;

public class ImageStorageService
{
    private readonly BlobContainerClient containerClient;
    private readonly bool ensureContainerOnAccess;

    public ImageStorageService(StorageSettings storageSettings)
    {
        BlobServiceClient blobService;
        if (!string.IsNullOrWhiteSpace(storageSettings.Key))
        {
            var credential = new StorageSharedKeyCredential(storageSettings.Account, storageSettings.Key);
            blobService = new BlobServiceClient(storageSettings.Uri, credential);
            ensureContainerOnAccess = true;
        }
        else
        {
            var credential = new ManagedIdentityCredential(ManagedIdentityId.SystemAssigned);
            blobService = new BlobServiceClient(storageSettings.Uri, credential);
            ensureContainerOnAccess = false;
        }

        containerClient = blobService.GetBlobContainerClient(storageSettings.Container);
    }

    public async Task<string> UploadFileAndGetHandle(byte[] fileBytes)
    {
        using var memoryStream = new MemoryStream(fileBytes);

        return await UploadFileAndGetHandle(memoryStream);
    }

    public async Task<string> UploadFileAndGetHandle(Stream stream)
    {
        var fileHandle = $"{Guid.NewGuid()}.png";
        var blobClient = await GetBlobClient(fileHandle);
        var blobHeaders = new BlobHttpHeaders();
        blobHeaders.ContentType = "image/png";
        await blobClient.UploadAsync(stream, blobHeaders);
        return fileHandle;
    }

    public async Task Delete(Guid fileGuid)
    {
        var fileHandle = $"{fileGuid}.png";
        var blobClient = await GetBlobClient(fileHandle);
        await blobClient.DeleteIfExistsAsync();
    }

    public async Task<bool> ExistsAsync(Guid fileGuid, System.Threading.CancellationToken cancellationToken = default)
    {
        var fileHandle = $"{fileGuid:D}.png";
        var blobClient = containerClient.GetBlobClient(fileHandle);
        var response = await blobClient.ExistsAsync(cancellationToken);
        return response.Value;
    }

    private async Task<BlobClient> GetBlobClient(string fileHandle)
    {
        if (ensureContainerOnAccess)
        {
            await containerClient.CreateIfNotExistsAsync(PublicAccessType.Blob);
        }

        return containerClient.GetBlobClient(fileHandle);
    }
}