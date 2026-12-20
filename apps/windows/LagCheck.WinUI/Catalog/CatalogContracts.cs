using LagCheck.WinUI.Diagnostic;

namespace LagCheck.WinUI.Catalog;

public sealed record CatalogGame(string Id, string Name, string? ArtworkPath, string? RegionId, string? RegionLabel);

public interface ICatalogBridge
{
    Task<IReadOnlyList<CatalogGame>> GetSnapshotAsync(CancellationToken cancellationToken = default);
    Task<EngineCatalogSnapshot> GetSnapshotV2Async(int offset = 0, int limit = 600, CancellationToken cancellationToken = default);
    Task<EngineCatalogSnapshot> RefreshAsync(bool force = false, CancellationToken cancellationToken = default);
    Task<EngineCatalogSearchResult> SearchAsync(
        string query,
        string? platformKey = null,
        bool onlyInstalled = false,
        string sort = "az",
        int offset = 0,
        int limit = 600,
        CancellationToken cancellationToken = default);
    Task<EngineArtworkResolutionResult> ResolveArtworkAsync(IReadOnlyList<string> gameIds, CancellationToken cancellationToken = default);
}

public sealed class UnavailableCatalogBridge : ICatalogBridge
{
    public static UnavailableCatalogBridge Instance { get; } = new();
    private const string UnavailableMessage = "O catálogo ainda não está conectado ao host local.";

    public Task<IReadOnlyList<CatalogGame>> GetSnapshotAsync(CancellationToken cancellationToken = default) =>
        Task.FromException<IReadOnlyList<CatalogGame>>(new DiagnosticEngineException("CATALOG_UNAVAILABLE", UnavailableMessage));

    public Task<EngineCatalogSnapshot> GetSnapshotV2Async(int offset = 0, int limit = 600, CancellationToken cancellationToken = default) =>
        Task.FromException<EngineCatalogSnapshot>(new DiagnosticEngineException("CATALOG_UNAVAILABLE", UnavailableMessage));

    public Task<EngineCatalogSnapshot> RefreshAsync(bool force = false, CancellationToken cancellationToken = default) =>
        Task.FromException<EngineCatalogSnapshot>(new DiagnosticEngineException("CATALOG_UNAVAILABLE", UnavailableMessage));

    public Task<EngineCatalogSearchResult> SearchAsync(
        string query,
        string? platformKey = null,
        bool onlyInstalled = false,
        string sort = "az",
        int offset = 0,
        int limit = 600,
        CancellationToken cancellationToken = default) =>
        Task.FromException<EngineCatalogSearchResult>(new DiagnosticEngineException("CATALOG_UNAVAILABLE", UnavailableMessage));

    public Task<EngineArtworkResolutionResult> ResolveArtworkAsync(IReadOnlyList<string> gameIds, CancellationToken cancellationToken = default) =>
        Task.FromException<EngineArtworkResolutionResult>(new DiagnosticEngineException("CATALOG_UNAVAILABLE", UnavailableMessage));
}

public static class CatalogPageServices
{
    private static ICatalogBridge _bridge = UnavailableCatalogBridge.Instance;
    public static ICatalogBridge Bridge => _bridge;
    public static void Configure(ICatalogBridge bridge) => _bridge = bridge ?? throw new ArgumentNullException(nameof(bridge));
}

public static class CatalogPaginationExtensions
{
    public const int DefaultPageSize = 600;

    public static async Task<EngineCatalogSnapshot> LoadAllSnapshotV2Async(
        this ICatalogBridge bridge,
        CancellationToken cancellationToken = default)
    {
        var first = await bridge.GetSnapshotV2Async(0, DefaultPageSize, cancellationToken).ConfigureAwait(false);
        return await CollectRemainingSnapshotPagesAsync(bridge, first, cancellationToken).ConfigureAwait(false);
    }

    public static async Task<EngineCatalogSnapshot> RefreshAllV2Async(
        this ICatalogBridge bridge,
        bool force = true,
        CancellationToken cancellationToken = default)
    {
        var first = await bridge.RefreshAsync(force, cancellationToken).ConfigureAwait(false);
        return await CollectRemainingSnapshotPagesAsync(bridge, first, cancellationToken).ConfigureAwait(false);
    }

    public static async Task<EngineCatalogSearchResult> SearchAllAsync(
        this ICatalogBridge bridge,
        string query,
        string? platformKey = null,
        bool onlyInstalled = false,
        string sort = "az",
        CancellationToken cancellationToken = default)
    {
        var first = await bridge.SearchAsync(query, platformKey, onlyInstalled, sort, 0, DefaultPageSize, cancellationToken)
            .ConfigureAwait(false);
        if (first.Games.Count >= first.Total || first.Games.Count == 0)
        {
            return first;
        }

        var all = new List<EngineCatalogGame>(first.Total);
        all.AddRange(first.Games);
        var fromServer = first.FromServer;
        while (all.Count < first.Total)
        {
            var page = await bridge.SearchAsync(query, platformKey, onlyInstalled, sort, all.Count, DefaultPageSize, cancellationToken)
                .ConfigureAwait(false);
            if (page.Games.Count == 0) break;
            fromServer |= page.FromServer;
            all.AddRange(page.Games);
        }
        return first with { FromServer = fromServer, Games = all };
    }

    private static async Task<EngineCatalogSnapshot> CollectRemainingSnapshotPagesAsync(
        ICatalogBridge bridge,
        EngineCatalogSnapshot first,
        CancellationToken cancellationToken)
    {
        if (first.Games.Count >= first.TotalGames || first.Games.Count == 0)
        {
            return first;
        }

        var all = new List<EngineCatalogGame>(first.TotalGames);
        all.AddRange(first.Games);
        while (all.Count < first.TotalGames)
        {
            var page = await bridge.GetSnapshotV2Async(all.Count, DefaultPageSize, cancellationToken).ConfigureAwait(false);
            if (page.Games.Count == 0) break;
            all.AddRange(page.Games);
        }
        return first with { Games = all };
    }
}
