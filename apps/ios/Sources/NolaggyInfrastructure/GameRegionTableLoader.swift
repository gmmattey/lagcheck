import Foundation
import NolaggyDomain

/// Decisão 177: carrega o mapa de regiões de servidor por jogo (`game-server-regions.json`, cópia byte-idêntica de
/// `shared/catalog`) e o instala no domínio. Chamado uma vez na abertura do app, antes de qualquer medição.
public enum GameRegionTableLoader {
    public static func bundledData(bundle: Bundle? = nil) -> Data {
        let resolvedBundle = bundle ?? Bundle(for: GameRegionBundleMarker.self)
        guard let url = resolvedBundle.url(forResource: "game-server-regions", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return Data() }
        return data
    }

    @discardableResult
    public static func installBundled(bundle: Bundle? = nil) -> Bool {
        guard let table = try? GameRegionTable.decode(bundledData(bundle: bundle)) else { return false }
        GameRegionScope.install(table)
        return true
    }
}

final class GameRegionBundleMarker {}
