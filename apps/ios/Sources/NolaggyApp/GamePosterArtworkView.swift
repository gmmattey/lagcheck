import SwiftUI
import UIKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Capa vertical (`3:4`) do jogo, sempre a do catálogo remoto (Decisão 177). Sem ela ou sem rede,
/// exibe a placa neutra escura com monograma (`GameArtwork`).
struct GamePosterArtworkView: View {
    let game: CatalogMeasurementJourney.Game
    var aspectRatio: CGFloat = 0.75

    var body: some View {
        ZStack {
            if !game.igdbArtworkCandidates.isEmpty {
                CascadingCatalogArtworkView(candidates: game.igdbArtworkCandidates) {
                    neutralFallback
                }
            } else {
                neutralFallback
            }
        }
        .aspectRatio(aspectRatio, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
    }

    private var neutralFallback: some View {
        GameArtwork(image: nil, title: game.name, aspectRatio: aspectRatio)
    }
}
