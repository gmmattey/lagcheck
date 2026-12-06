import NolaggyDesign
import UIKit

/// Imagens dos cards e do vídeo. Usa a capa publicada pelo catálogo quando disponível,
/// ou o símbolo oficial `lagcheck-mark` sobre grafite quando não houver capa.
/// Paridade com ShareMediaImages.kt do Android, com STORE_URL apontando para a App Store.
public final class ShareMediaImages: @unchecked Sendable {
    public static let STORE_URL = "https://apps.apple.com/app/id6818706960"

    public let art: UIImage?
    public let brandMark: UIImage?
    public let wordmark: UIImage?
    public let tiles: [UIImage]

    public init(art: UIImage?, brandMark: UIImage? = nil, wordmark: UIImage?, tiles: [UIImage]) {
        self.art = art
        self.brandMark = brandMark
        self.wordmark = wordmark
        self.tiles = tiles
    }

    /// Artes da grade da primeira cena do vídeo (sem o jogo escolhido).
    private static let gridAssetNames = [
        "GameFortnite", "GameCs2", "GameFreeFire", "GameLeagueOfLegends", "GameRoblox",
        "GameMinecraft", "GameEaFc", "GameApexLegends", "GameValorant"
    ]

    public static func load(scene: ShareMediaScene, withTiles: Bool, remoteArtData: Data? = nil) -> ShareMediaImages {
        let resolvedArt = remoteArtData.flatMap { UIImage(data: $0) }

        let brandMarkImg = findImage(named: "LagCheckMark")
        let wordmarkImg = findImage(named: "WordmarkPrimary")

        let tiles: [UIImage]
        if withTiles {
            tiles = gridAssetNames
                .filter { $0 != scene.artAssetName }
                .prefix(8)
                .compactMap { findImage(named: $0) }
        } else {
            tiles = []
        }

        return ShareMediaImages(
            art: resolvedArt,
            brandMark: brandMarkImg,
            wordmark: wordmarkImg,
            tiles: tiles
        )
    }

    private static func findImage(named name: String) -> UIImage? {
        if let img = UIImage(named: name, in: .main, with: nil) {
            return img
        }
        return UIImage(named: name)
    }
}
