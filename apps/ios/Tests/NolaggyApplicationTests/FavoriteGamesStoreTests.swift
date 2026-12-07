import XCTest
@testable import NolaggyApplication

@MainActor
final class FavoriteGamesStoreTests: XCTestCase {
    private let defaultsKey = "lagcheck_favorite_game_ids"

    override func tearDown() {
        UserDefaults.standard.removeObject(forKey: defaultsKey)
        FavoriteGamesStore.shared.loadFavorites()
        super.tearDown()
    }

    func testSetFavoritesLimitsSelectionToThreeGames() {
        let store = FavoriteGamesStore.shared
        store.setFavorites(["game1", "game2", "game3", "game4", "game5", "game6"])

        XCTAssertEqual(store.favoriteGameIDs.count, 3)
        XCTAssertEqual(store.favoriteGameIDs, ["game1", "game2", "game3"])
    }

    func testGenericGamingCannotBeFavorited() {
        let store = FavoriteGamesStore.shared
        store.setFavorites(["generic-gaming", "cs2", "valorant"])

        XCTAssertFalse(store.isFavorite(gameID: "generic-gaming"))
        XCTAssertTrue(store.isFavorite(gameID: "cs2"))
        XCTAssertTrue(store.isFavorite(gameID: "valorant"))
    }

    func testToggleFavorite() {
        let store = FavoriteGamesStore.shared
        store.setFavorites(["cs2", "valorant"])

        XCTAssertTrue(store.isFavorite(gameID: "cs2"))

        // Desmarcar
        store.toggleFavorite(gameID: "cs2")
        XCTAssertFalse(store.isFavorite(gameID: "cs2"))

        // Marcar novamente
        store.toggleFavorite(gameID: "cs2")
        XCTAssertTrue(store.isFavorite(gameID: "cs2"))
    }

    func testFourthAdditionIsRejectedWithoutReplacingAnExistingFavorite() {
        let store = FavoriteGamesStore.shared
        store.setFavorites([])
        ["a", "b", "c"].forEach { store.toggleFavorite(gameID: $0) }

        XCTAssertEqual(store.toggleFavorite(gameID: "d"), .rejectedAtLimit)
        XCTAssertEqual(store.favoriteGameIDs, ["c", "b", "a"])
    }

    func testRemovingFavoriteFreesSpaceForAnotherGame() {
        let store = FavoriteGamesStore.shared
        store.setFavorites(["c", "b", "a"])

        XCTAssertEqual(store.toggleFavorite(gameID: "b"), .removed)
        XCTAssertEqual(store.toggleFavorite(gameID: "d"), .added)
        XCTAssertEqual(store.favoriteGameIDs, ["d", "c", "a"])
    }

    func testLegacyFavoritesAboveLimitRemainOnDiskButOnlyExposeThree() {
        let store = FavoriteGamesStore.shared
        UserDefaults.standard.set(["a", "b", "c", "d"], forKey: defaultsKey)

        store.loadFavorites()

        XCTAssertEqual(store.favoriteGameIDs, ["a", "b", "c"])
        XCTAssertEqual(UserDefaults.standard.stringArray(forKey: defaultsKey), ["a", "b", "c", "d"])

        XCTAssertEqual(store.toggleFavorite(gameID: "b"), .removed)
        XCTAssertEqual(store.favoriteGameIDs, ["a", "c"])
        XCTAssertEqual(UserDefaults.standard.stringArray(forKey: defaultsKey), ["a", "c"])
    }
}
