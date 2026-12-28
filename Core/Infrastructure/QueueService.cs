using System;
using System.Collections.Concurrent;
using System.Text;
using System.Text.Json;
using System.Threading.Tasks;
using Azure;
using Azure.Identity;
using Azure.Storage.Queues;
using Azure.Storage.Queues.Models;
using LAHistoricalMarkers.Core.Settings;
using Microsoft.Extensions.Logging;

namespace LaHistoricalMarkers.Core.Infrastructure;

public class QueueService
{
    private readonly ILogger<QueueService> logger;
    private readonly QueueServiceClient queueServiceClient;
    private readonly bool ensureQueueOnAccess;
    private readonly ConcurrentDictionary<string, QueueClient> queueClients = new(StringComparer.OrdinalIgnoreCase);

    public QueueService(QueueSettings queueSettings, ILogger<QueueService> logger)
    {
        this.logger = logger;

        if (!string.IsNullOrWhiteSpace(queueSettings.ConnectionString))
        {
            queueServiceClient = new QueueServiceClient(queueSettings.ConnectionString);
            ensureQueueOnAccess = true;
        }
        else
        {
            var credential = new ManagedIdentityCredential(ManagedIdentityId.SystemAssigned);
            queueServiceClient = new QueueServiceClient(queueSettings.Uri, credential);
            ensureQueueOnAccess = false;
        }
    }

    public async Task<Response<QueueMessage>> DequeueMessage(string queueName)
    {
        var queueClient = await GetQueueClient(queueName);
        return await queueClient.ReceiveMessageAsync();
    }

    public async Task DeleteMessageFromQueue(string message, string popReceipt, string queueName)
    {
        var queueClient = await GetQueueClient(queueName);
        await queueClient.DeleteMessageAsync(message, popReceipt);
    }

    public async Task SendMessage<T>(T message, string queueName, bool poison = false)
    {
        if (poison)
        {
            queueName = $"{queueName}-poison";
        }
        var queueClient = await GetQueueClient(queueName);
        var bytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(message));
        await queueClient.SendMessageAsync(Convert.ToBase64String(bytes));
    }

    private async Task<QueueClient> GetQueueClient(string queueName)
    {
        var queueClient = queueClients.GetOrAdd(queueName, name =>
        {
            logger.LogInformation("Initializing queue client for {queueName}", name);
            return queueServiceClient.GetQueueClient(name);
        });

        if (ensureQueueOnAccess)
        {
            await queueClient.CreateIfNotExistsAsync();
        }

        return queueClient;
    }
}