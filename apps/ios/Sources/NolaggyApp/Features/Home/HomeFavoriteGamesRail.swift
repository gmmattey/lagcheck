import SwiftUI
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain

/// Seção da Home com a lista de Acesso Rápido do usuário (até 3 jogos).
/// Não exibe o jogo genérico e permite inclusão/gerenciamento a partir do catálogo.
public struct HomeFavoriteGamesRail: View {
    let favoriteGames: [CatalogMeasurementJourney.Game]
    let selectedGameID: String?
    let onSelectGame: (CatalogMeasurementJourney.Game) -> Void
    let onManageFavorites: () -> Void

    public init(
        favoriteGames: [CatalogMeasurementJourney.Game],
        selectedGameID: String?,
        onSelectGame: @escaping (CatalogMeasurementJourney.Game) -> Void,
        onManageFavorites: @escaping () -> Void
    ) {
        self.favoriteGames = favoriteGames
        self.selectedGameID = selectedGameID
        self.onSelectGame = onSelectGame
        self.onManageFavorites = onManageFavorites
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            // Cabeçalho da Seção com Ação "Ver todos ›"
            HStack {
                Text(LocalizedStringKey("home.favorite_games.title"))
                    .font(NLTypography.sectionHeader)
                    .foregroundStyle(NLColor.textSecondary)
                    .textCase(.uppercase)

                Spacer()

                Button(action: onManageFavorites) {
                    HStack(spacing: 2) {
                        Text(LocalizedStringKey("home.quick_rail.see_all"))
                            .font(.system(size: 13, weight: .semibold))
                        Text(verbatim: "›")
                            .font(.system(size: 15, weight: .bold))
                    }
                    .foregroundStyle(NLColor.textSecondary)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 4)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("home-favorite-games-manage")
            }
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)

            if favoriteGames.isEmpty {
                Button(action: onManageFavorites) {
                    Label(LocalizedStringKey("home.favorite_games.add_favorite"), systemImage: "plus")
                        .font(NLTypography.bodyEmphasis)
                        .foregroundStyle(NLColor.textSecondary)
                        .padding(.horizontal, NLSpacing.md)
                        .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget, alignment: .leading)
                        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("home-favorite-game-add-slot")
                .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            } else {
                LazyVGrid(
                    columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: 3),
                    alignment: .leading,
                    spacing: 12
                ) {
                    ForEach(Array(favoriteGames.prefix(FavoriteGamesStore.maxFavorites))) { game in
                        HomePosterGameCard(
                            game: game,
                            isSelected: game.id == selectedGameID,
                            fillsWidth: true,
                            accessibilityID: "home-favorite-game-\(game.id)",
                            toggleAccessibilityID: "home-favorite-toggle-\(game.id)",
                            onTap: { onSelectGame(game) }
                        )
                    }

                    if favoriteGames.count < FavoriteGamesStore.maxFavorites {
                        Button(action: onManageFavorites) {
                            VStack(spacing: NLSpacing.xs) {
                                Image(systemName: "plus")
                                    .font(.system(size: 20, weight: .bold))
                                    .foregroundStyle(NLColor.textSecondary)

                                Text(LocalizedStringKey("home.favorite_games.add"))
                                    .font(NLTypography.captionStrong)
                                    .foregroundStyle(NLColor.textSecondary)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .aspectRatio(0.75, contentMode: .fit)
                            .background(
                                NLColor.surface,
                                in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("home-favorite-game-add-slot")
                    }
                }
                .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            }
        }
    }
}

/// Grade 2x3 de jogos populares na Home (pôsteres 3:4, confirmação antes do teste).
public struct HomePopularGamesRail: View {
    let popularGames: [CatalogMeasurementJourney.Game]
    let selectedGameID: String?
    let onSelectGame: (CatalogMeasurementJourney.Game) -> Void
    let onSeeAll: () -> Void

    private let columns = Array(
        repeating: GridItem(.flexible(), spacing: 12, alignment: .top),
        count: 3
    )

    public init(
        popularGames: [CatalogMeasurementJourney.Game],
        selectedGameID: String?,
        onSelectGame: @escaping (CatalogMeasurementJourney.Game) -> Void,
        onSeeAll: @escaping () -> Void
    ) {
        self.popularGames = popularGames
        self.selectedGameID = selectedGameID
        self.onSelectGame = onSelectGame
        self.onSeeAll = onSeeAll
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            HStack {
                Text(LocalizedStringKey("home.popular"))
                    .font(NLTypography.sectionHeader)
                    .foregroundStyle(NLColor.textSecondary)
                    .textCase(.uppercase)

                Spacer()

                Button(action: onSeeAll) {
                    HStack(spacing: 2) {
                        Text(LocalizedStringKey("home.quick_rail.see_all"))
                            .font(.system(size: 13, weight: .semibold))
                        Text(verbatim: "›")
                            .font(.system(size: 15, weight: .bold))
                    }
                    .foregroundStyle(NLColor.textSecondary)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 4)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("home-popular-games-see-all")
            }
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)

            LazyVGrid(columns: columns, spacing: 12) {
                ForEach(Array(popularGames.prefix(6))) { game in
                    HomePosterGameCard(
                        game: game,
                        isSelected: game.id == selectedGameID,
                        fillsWidth: true,
                        accessibilityID: "home-popular-game-\(game.id)",
                        toggleAccessibilityID: "home-popular-toggle-\(game.id)",
                        onTap: { onSelectGame(game) }
                    )
                }
            }
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
        }
    }
}

/// O controle de inclusão e remoção nunca inicia um teste.
struct QuickAccessToggleButton: View {
    let game: CatalogMeasurementJourney.Game
    let accessibilityIdentifier: String
    var onChanged: ((CatalogMeasurementJourney.Game, Bool) -> Void)? = nil

    @ObservedObject private var store = FavoriteGamesStore.shared
    @State private var isLimitAlertPresented = false

    var body: some View {
        let isPinned = store.isFavorite(gameID: game.id)
        Button {
            switch store.toggleFavorite(gameID: game.id) {
            case .added:
                onChanged?(game, true)
            case .removed:
                onChanged?(game, false)
            case .rejectedAtLimit:
                isLimitAlertPresented = true
            case .ignored:
                break
            }
        } label: {
            Image(systemName: isPinned ? "checkmark" : "plus")
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(NLColor.textPrimary)
                .frame(width: 28, height: 28)
                .background(
                    isPinned ? NLColor.accentPrimary : Color.black.opacity(0.62),
                    in: Circle()
                )
                .frame(width: NLSizing.touchTarget, height: NLSizing.touchTarget)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(LocalizedStringKey(isPinned ? "games.favorite.remove" : "games.favorite.add"))
        .accessibilityIdentifier(accessibilityIdentifier)
        .alert(LocalizedStringKey("quick_access.full.title"), isPresented: $isLimitAlertPresented) {
            Button(LocalizedStringKey("common.ok"), role: .cancel) {}
                .accessibilityIdentifier("quick-access-full-ok")
        } message: {
            Text(LocalizedStringKey("quick_access.full.message"))
        }
    }
}

private struct HomePosterGameCard: View {
    let game: CatalogMeasurementJourney.Game
    let isSelected: Bool
    var fillsWidth: Bool = false
    let accessibilityID: String
    let toggleAccessibilityID: String
    let onTap: () -> Void

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Button(action: onTap) {
                VStack(alignment: .leading, spacing: 6) {
                    GamePosterArtworkView(game: game, aspectRatio: 0.75)
                        .modifier(PosterCardSizingModifier(fillsWidth: fillsWidth))
                        .background(NLColor.surface)
                        .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))

                    Text(game.name)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(NLColor.textPrimary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: fillsWidth ? .infinity : 114, alignment: .leading)
                }
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier(accessibilityID)

            QuickAccessToggleButton(
                game: game,
                accessibilityIdentifier: toggleAccessibilityID
            )
        }
    }
}

private struct PosterCardSizingModifier: ViewModifier {
    let fillsWidth: Bool

    func body(content: Content) -> some View {
        if fillsWidth {
            content
                .frame(maxWidth: .infinity)
                .aspectRatio(0.75, contentMode: .fit)
        } else {
            content
                .frame(width: 114, height: 152)
        }
    }
}

/// Seleção de até três jogos para o Acesso Rápido.
public struct FavoriteGamesSelectionSheet: View {
    @Environment(\.dismiss) private var dismiss
    let allGames: [CatalogMeasurementJourney.Game]
    @ObservedObject var store = FavoriteGamesStore.shared
    @State private var searchQuery: String = ""

    public init(allGames: [CatalogMeasurementJourney.Game]) {
        self.allGames = allGames.filter { $0.id != GameContext.genericGamingID }
    }

    private var filteredGames: [CatalogMeasurementJourney.Game] {
        if searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return allGames
        }
        return allGames.filter { $0.name.localizedCaseInsensitiveContains(searchQuery) }
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: NLSpacing.sm) {
                // Header com instrução
                Text(String(format: AppLocalization.string("home.favorite_games.selection_hint", comment: ""), store.favoriteGameIDs.count, FavoriteGamesStore.maxFavorites))
                    .font(NLTypography.caption)
                    .foregroundStyle(NLColor.textSecondary)
                    .padding(.horizontal, NLSpacing.md)
                    .padding(.top, NLSpacing.xs)

                // Barra de Busca
                HStack {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(NLColor.textTertiary)
                    TextField(LocalizedStringKey("catalog.search.placeholder"), text: $searchQuery)
                        .foregroundStyle(NLColor.textPrimary)
                    if !searchQuery.isEmpty {
                        Button(action: { searchQuery = "" }) {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(NLColor.textTertiary)
                        }
                    }
                }
                .padding(.horizontal, NLSpacing.md)
                .padding(.vertical, 12)
                .frame(minHeight: 46)
                .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                .padding(.horizontal, NLSpacing.md)

                // Lista de Jogos
                List {
                    ForEach(filteredGames) { game in
                        let isFav = store.isFavorite(gameID: game.id)
                        let canAdd = store.favoriteGameIDs.count < FavoriteGamesStore.maxFavorites

                        Button(action: {
                            store.toggleFavorite(gameID: game.id)
                        }) {
                            HStack(spacing: NLSpacing.sm) {
                                GamePosterArtworkView(game: game, aspectRatio: 0.75)
                                    .frame(width: 39, height: 52)
                                    .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm))

                                Text(game.name)
                                    .font(NLTypography.bodyEmphasis)
                                    .foregroundStyle(NLColor.textPrimary)

                                Spacer()

                                if isFav {
                                    Image(systemName: "checkmark.circle.fill")
                                        .font(.system(size: 20))
                                        .foregroundStyle(NLColor.accentPrimary)
                                } else {
                                    Image(systemName: "circle")
                                        .font(.system(size: 20))
                                        .foregroundStyle(canAdd ? NLColor.textTertiary : NLColor.textDisabled)
                                }
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(!isFav && !canAdd)
                        .listRowBackground(NLColor.surface)
                        .listRowSeparatorTint(NLColor.borderHairline)
                    }
                }
                .listStyle(.plain)
                .scrollContentBackground(.hidden)
            }
            .background(NLColor.deep.ignoresSafeArea())
            .navigationTitle(LocalizedStringKey("home.favorite_games.title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: { dismiss() }) {
                        Text(LocalizedStringKey("common.done"))
                            .font(NLTypography.headline)
                            .foregroundStyle(NLColor.accentPrimary)
                    }
                }
            }
        }
        .preferredColorScheme(.dark)
    }
}
