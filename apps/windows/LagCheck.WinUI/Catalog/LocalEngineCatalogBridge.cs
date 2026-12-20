using LagCheck.WinUI.Diagnostic;

namespace LagCheck.WinUI.Catalog;

/// <summary>Catalog adapter over the already shared local Kotlin host.</summary>
public sealed class LocalEngineCatalogBridge : ICatalogBridge
{
    private readonly DiagnosticEngineClient _engine;
    public LocalEngineCatalogBridge(DiagnosticEngineClient engine) => _engine = engine ?? throw new ArgumentNullException(nameof(engine));

    public async Task<IReadOnlyList<CatalogGame>> GetSnapshotAsync(CancellationToken cancellationToken = default) =>
        (await _engine.GetCatalogSnapshotAsync(cancellationToken).ConfigureAwait(false))
            .Select(game => new CatalogGame(game.Id, game.Name, game.CoverPath, game.RegionId, game.RegionLabel))
            .ToArray();

    public Task<EngineCatalogSnapshot> GetSnapshotV2Async(int offset = 0, int limit = 600, CancellationToken cancellationToken = default) =>
        _engine.GetCatalogSnapshotV2Async(offset, limit, cancellationToken);

    public Task<EngineCatalogSnapshot> RefreshAsync(bool force = false, CancellationToken cancellationToken = default) =>
        _engine.RefreshCatalogAsync(force, cancellationToken);

    public Task<EngineCatalogSearchResult> SearchAsync(
        string query,
        string? platformKey = null,
        bool onlyInstalled = false,
        string sort = "az",
        int offset = 0,
        int limit = 600,
        CancellationToken cancellationToken = default) =>
        _engine.SearchCatalogAsync(query, platformKey, onlyInstalled, sort, offset, limit, cancellationToken);

    public Task<EngineArtworkResolutionResult> ResolveArtworkAsync(IReadOnlyList<string> gameIds, CancellationToken cancellationToken = default) =>
        _engine.ResolveCatalogArtworkAsync(gameIds, cancellationToken);
}
