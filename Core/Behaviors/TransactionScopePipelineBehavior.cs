using System.Threading;
using System.Threading.Tasks;
using System.Transactions;

namespace LaHistoricalMarkers.Core.Behaviors;

public interface IRequestHandler<TRequest, TResponse>
{
    Task<TResponse> Handle(TRequest request, CancellationToken cancellationToken);
}

public static class TransactionScopePipelineBehavior
{
    public static async Task<TResponse> Send<TRequest, TResponse>(
        this IRequestHandler<TRequest, TResponse> handler, TRequest request, CancellationToken cancellationToken)
    {
        if (request is IIgnoreTransaction)
        {
            return await handler.Handle(request, cancellationToken);
        }
        using var transactionScope = new TransactionScope(TransactionScopeAsyncFlowOption.Enabled);
        var response = await handler.Handle(request, cancellationToken);
        transactionScope.Complete();
        return response;
    }
}

public interface IIgnoreTransaction
{
}