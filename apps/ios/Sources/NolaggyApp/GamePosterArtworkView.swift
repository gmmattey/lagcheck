import SwiftUI
import UIKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Capa vertical (`3:4`) do jogo alimentada pelas capas IGDB do LagCheck
/// (Decisões 159/161: candidatos IGDB do catálogo/site e rota `/v1/catalog/igdb`).
/// Nunca recorre às ilustrações locais antigas — quando indisponível ou offline,
/// exibe apenas a placa neutra escura com monograma (`GameArtwork`).
struct GamePosterArtworkView: View {
    let game: CatalogMeasurementJourney.Game
    var aspectRatio: CGFloat = 0.75

    @State private var resolvedCandidates: [RemoteCatalogArtworkCandidate] = []
    @State private var loadedImage: UIImage?
    @Environment(\.artworkDownloadsAllowed) private var downloadsAllowed

    private var immediateCandidates: [RemoteCatalogArtworkCandidate] {
        if !game.igdbArtworkCandidates.isEmpty {
            return game.igdbArtworkCandidates
        }
        return SiteIgdbCoverRegistry.candidates(forGameID: game.id)
    }

    var body: some View {
        ZStack {
            if !immediateCandidates.isEmpty {
                CascadingCatalogArtworkView(candidates: immediateCandidates) {
                    neutralFallback
                }
            } else if let loadedImage {
                GeometryReader { proxy in
                    Image(uiImage: loadedImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: proxy.size.width, height: proxy.size.height)
                        .clipped()
                }
            } else {
                neutralFallback
            }
        }
        .aspectRatio(aspectRatio, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
        .task(id: "\(game.id)|\(immediateCandidates.count)|\(downloadsAllowed)") {
            guard immediateCandidates.isEmpty, downloadsAllowed else { return }
            let candidates = await CatalogIgdbArtworkResolver.shared.candidates(
                forGameID: game.id,
                name: game.name
            )
            guard !Task.isCancelled, !candidates.isEmpty else { return }
            resolvedCandidates = candidates
            guard let data = await CascadingCatalogArtworkLoader.shared.loadFirstValidImage(candidates: candidates),
                  !Task.isCancelled,
                  let uiImage = UIImage(data: data) else {
                return
            }
            loadedImage = uiImage
        }
    }

    private var neutralFallback: some View {
        GameArtwork(image: nil, title: game.name, aspectRatio: aspectRatio)
    }
}
