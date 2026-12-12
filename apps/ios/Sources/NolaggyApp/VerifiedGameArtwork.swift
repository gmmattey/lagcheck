import SwiftUI
import UIKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

private struct ArtworkDownloadsAllowedKey: EnvironmentKey {
    static let defaultValue = true
}
extension EnvironmentValues {
    var artworkDownloadsAllowed: Bool {
        get { self[ArtworkDownloadsAllowedKey.self] }
        set { self[ArtworkDownloadsAllowedKey.self] = newValue }
    }
}

/// Arte remota verificada, sem fallback para ilustrações locais antigas (usa placa neutra escura).
struct VerifiedGameArtwork: View {
    let game: CatalogMeasurementJourney.Game
    var aspectRatio: CGFloat? = nil

    @State private var verifiedImage: Image?
    @Environment(\.artworkDownloadsAllowed) private var downloadsAllowed

    /// Espaço largo usa a arte horizontal; o resto, a capa (Decisão 177).
    private var catalogCandidates: [RemoteCatalogArtworkCandidate] {
        if (aspectRatio ?? 1) > 1, !game.wideArtworkCandidates.isEmpty { return game.wideArtworkCandidates }
        return game.igdbArtworkCandidates
    }

    var body: some View {
        if downloadsAllowed, !catalogCandidates.isEmpty {
            GeometryReader { proxy in
                CascadingCatalogArtworkView(candidates: catalogCandidates) {
                    GameArtwork(image: nil, title: game.name, aspectRatio: aspectRatio)
                }
                .frame(width: proxy.size.width, height: proxy.size.height)
                .clipped()
            }
            .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(game.name))
        } else {
            signedArtwork
        }
    }

    private var signedArtwork: some View {
        GameArtwork(
            image: verifiedImage,
            title: game.name,
            aspectRatio: aspectRatio
        )
        .task(id: "\(artworkIdentity)|\(downloadsAllowed)") {
            guard downloadsAllowed else { return }
            verifiedImage = nil
            guard let data = await VerifiedRemoteArtworkLoader.shared.imageData(
                artwork: game.artwork, assetBaseURL: game.assetBaseURL
            ), !Task.isCancelled, let image = UIImage(data: data) else { return }
            verifiedImage = Image(uiImage: image)
        }
    }

    private var artworkIdentity: String {
        "\(game.assetBaseURL ?? "")|\(game.artwork?.path ?? "")|\(game.artwork?.sha256 ?? "")"
    }
}
