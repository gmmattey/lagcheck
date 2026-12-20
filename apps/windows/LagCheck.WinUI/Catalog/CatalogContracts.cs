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
