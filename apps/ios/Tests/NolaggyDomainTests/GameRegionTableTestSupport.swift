import Foundation
import NolaggyDomain

/// Instala o mapa de regiões (fonte única `shared/catalog/game-server-regions.json`) para os testes de domínio.
enum GameRegionTableTestSupport {
    static func sharedURL(file: StaticString = #filePath) -> URL {
        var dir = URL(fileURLWithPath: "\(file)").deletingLastPathComponent()
        while dir.path != "/" {
            let candidate = dir.appendingPathComponent("shared/catalog/game-server-regions.json")
            if FileManager.default.fileExists(atPath: candidate.path) { return candidate }
            dir.deleteLastPathComponent()
        }
        fatalError("shared/catalog/game-server-regions.json não encontrado")
    }

    @discardableResult
    static func install() -> GameRegionTable {
        let table = try! GameRegionTable.decode(Data(contentsOf: sharedURL()))
        GameRegionScope.install(table)
        return table
    }
}
