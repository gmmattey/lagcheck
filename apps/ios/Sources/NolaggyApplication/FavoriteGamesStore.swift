import Foundation

/// Gerencia a lista de jogos de acesso rápido do jogador (limite de 3 jogos).
/// Não inclui o jogo genérico e persiste a seleção em UserDefaults.
@MainActor
public final class FavoriteGamesStore: ObservableObject {
    public static let shared = FavoriteGamesStore()

    public static let maxFavorites: Int = 3
    private let userDefaultsKey = "lagcheck_favorite_game_ids"

    @Published public private(set) var favoriteGameIDs: [String] = []

    public init() {
        loadFavorites()
    }

    public func loadFavorites() {
        if let stored = UserDefaults.standard.stringArray(forKey: userDefaultsKey), !stored.isEmpty {
            // Não migramos apagando seleções antigas: instalações que já tinham
            // mais de três itens continuam íntegras no disco. A interface expõe
            // apenas os três primeiros, sem promover um quarto oculto após remoção.
            self.favoriteGameIDs = visibleIDs(from: stored)
        } else {
            // Favoritos são uma escolha explícita da pessoa. Uma sugestão
            // editorial aqui faria a vitrine mentir quando ainda não há dados.
            self.favoriteGameIDs = []
        }
    }

    public func setFavorites(_ ids: [String]) {
        let visibleIDs = visibleIDs(from: ids)
        self.favoriteGameIDs = visibleIDs
        UserDefaults.standard.set(visibleIDs, forKey: userDefaultsKey)
    }

    public enum ToggleResult: Equatable {
        case added
        case removed
        case rejectedAtLimit
        case ignored
    }

    /// O favorito mais novo entra primeiro. Ao atingir o limite, a quarta inclusão
    /// é rejeitada sem alterar a seleção nem persistir uma escrita parcial.
    @discardableResult
    public func toggleFavorite(gameID: String) -> ToggleResult {
        guard !gameID.isEmpty, gameID != "generic-gaming" else { return .ignored }
        var current = favoriteGameIDs
        if let index = current.firstIndex(of: gameID) {
            current.remove(at: index)
            setFavorites(current)
            return .removed
        }

        guard current.count < Self.maxFavorites else {
            return .rejectedAtLimit
        }

        current.insert(gameID, at: 0)
        setFavorites(current)
        return .added
    }

    public func isFavorite(gameID: String) -> Bool {
        favoriteGameIDs.contains(gameID)
    }

    private func visibleIDs(from ids: [String]) -> [String] {
        var result: [String] = []
        for id in ids where !id.isEmpty && id != "generic-gaming" && !result.contains(id) {
            result.append(id)
            if result.count == Self.maxFavorites { break }
        }
        return result
    }
}
