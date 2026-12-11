import Foundation

/// Decisão 175: onde o servidor do jogo roda para quem joga a partir do Brasil.
///
/// Só entra jogo com FONTE OFICIAL conferida (`sourceURL` + `checkedOn`). Sem fonte, sem entrada: o jogo segue medido
/// contra a referência regional e a tela nunca diz que aquela região é o servidor do jogo. Quando o jogo não publica a
/// cidade exata, `regionIDs` traz o grupo da região (ex.: América do Norte) e a pré-leitura (`regional-selection-1`)
/// escolhe a mais próxima do grupo. Não altera score, veredito nem a regra de seleção: só reduz as regiões candidatas.
/// Espelho de `GameRegionScope.kt` (KMP) e `game-region-scope.ts` (site); os três usam os mesmos vetores.
public struct GameRegionScopeEntry: Equatable, Sendable {
    public let gameID: String
    public let regionIDs: [String]
    public let sourceURL: String
    /// AAAA-MM-DD em que a fonte oficial foi conferida.
    public let checkedOn: String
}

public enum GameRegionScope {
    public static let version = "game-region-scope-1"

    /// As listas valem para o jogador no Brasil. Outro mercado nunca herda o escopo.
    public static let market = "BR"

    private static let northAmerica = ["us-east-1", "us-east-2", "us-west-1", "us-west-2"]

    public static let entries: [GameRegionScopeEntry] = [
        GameRegionScopeEntry(
            gameID: "fortnite",
            regionIDs: ["sa-east-1"],
            sourceURL: "https://www.epicgames.com/help/en-US/c-Category_Fortnite/c-Fortnite_Gameplay/where-are-fortnite-s-servers-located-a000084976",
            checkedOn: "2026-12-11"
        ),
        GameRegionScopeEntry(
            gameID: "valorant",
            regionIDs: ["sa-east-1"],
            sourceURL: "https://support-valorant.riotgames.com/hc/en-us/articles/360055678634-Server-Select",
            checkedOn: "2026-12-11"
        ),
        GameRegionScopeEntry(
            gameID: "league-of-legends",
            regionIDs: ["sa-east-1"],
            sourceURL: "https://technology.riotgames.com/news/leveling-networking-multi-game-future",
            checkedOn: "2026-12-11"
        ),
        // Servidores oficiais: América, Europa, Ásia e TW/HK/MO. Nenhum na América do Sul, e a cidade da América não é
        // publicada: grupo América do Norte, a mais próxima do grupo vence.
        GameRegionScopeEntry(
            gameID: "genshin-impact",
            regionIDs: northAmerica,
            sourceURL: "https://www.hoyolab.com/article/149534",
            checkedOn: "2026-12-11"
        )
    ]

    public static func entry(for gameID: String) -> GameRegionScopeEntry? {
        entries.first { $0.gameID == gameID }
    }

    /// Mantém só os itens das regiões do escopo do jogo. Sem escopo, fora do Brasil, ou se o escopo não cruzar com
    /// nenhum item, devolve a lista inteira com `scoped == false` (nunca esvazia a medição nem inventa região).
    public static func restrict<T>(
        gameID: String,
        market: String,
        items: [T],
        regionID: (T) -> String
    ) -> (items: [T], scoped: Bool) {
        guard market == Self.market, let entry = entry(for: gameID) else { return (items, false) }
        let kept = items.filter { entry.regionIDs.contains(regionID($0)) }
        return kept.isEmpty ? (items, false) : (kept, true)
    }
}
