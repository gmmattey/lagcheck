import ImageIO
import UIKit
import WidgetKit
import NolaggyDomain
import NolaggyInfrastructure

/// Materializa uma miniatura pequena a partir da arte já em cache local ou do bundle iOS.
/// Não inicia transferência remota: o widget é só apresentação do último Teste Completo concluído.
enum WidgetArtworkSnapshotWriter {
    private static let maxDimension: CGFloat = 480
    private static let jpegQualities: [CGFloat] = [0.72, 0.56, 0.40, 0.28]

    @discardableResult
    static func saveArtwork(
        forGameID gameID: String,
        candidates: [RemoteCatalogArtworkCandidate] = []
    ) async -> Bool {
        let data: Data?
        if !candidates.isEmpty,
           let cachedRemote = await CascadingCatalogArtworkLoader.shared.cachedImageData(candidates: candidates),
           let thumb = thumbnailData(fromRawData: cachedRemote) {
            data = thumb
        } else if let assetName = GameArtworkAssetResolver.assetName(for: gameID),
                  let image = UIImage(named: assetName),
                  let thumb = thumbnailData(from: image) {
            data = thumb
        } else {
            data = nil
        }
        return SharedAppGroupStore.shared.saveLatestArtwork(data)
    }

    static func refreshWidget() { WidgetCenter.shared.reloadTimelines(ofKind: "LagCheckWidget") }

    private static func thumbnailData(fromRawData rawData: Data) -> Data? {
        guard let source = CGImageSourceCreateWithData(rawData as CFData, nil) else { return nil }
        let maxPixelSize = sufficientMaxPixelSize(for: source)
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: false,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixelSize
        ]
        if let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) {
            return thumbnailData(from: UIImage(cgImage: cgImage))
        }
        guard let image = UIImage(data: rawData) else { return nil }
        return thumbnailData(from: image)
    }

    /// Calcula `maxPixelSize` preservando o aspect ratio original com teto de `480 px` no maior lado, sem upscale.
    private static func sufficientMaxPixelSize(for source: CGImageSource) -> Int {
        guard let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? Int,
              let height = properties[kCGImagePropertyPixelHeight] as? Int,
              width > 0, height > 0 else {
            return Int(maxDimension)
        }
        return min(max(width, height), Int(maxDimension))
    }

    private static func thumbnailData(from image: UIImage) -> Data? {
        guard image.size.width > 0, image.size.height > 0 else { return nil }
        let longest = max(image.size.width, image.size.height)
        let scale = min(1.0, maxDimension / longest)
        let targetSize = CGSize(
            width: max(1, floor(image.size.width * scale)),
            height: max(1, floor(image.size.height * scale))
        )
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let rendered = renderer.image { _ in image.draw(in: CGRect(origin: .zero, size: targetSize)) }
        for quality in jpegQualities {
            if let jpeg = rendered.jpegData(compressionQuality: quality),
               !jpeg.isEmpty,
               jpeg.count <= SharedAppGroupStore.maximumArtworkBytes {
                return jpeg
            }
        }
        return nil
    }
}

enum GameArtworkAssetResolver {
    static func assetName(for gameID: String) -> String? {
        let id = gameID.lowercased().replacingOccurrences(of: "-", with: "")
        let mapping: [(String, String)] = [
            ("deadbydaylight", "GameDeadByDaylight"), ("forhonor", "GameForHonor"),
            ("borderlands3", "GameBorderlands3"), ("newworld", "GameNewWorld"),
            ("fortnite", "GameFortnite"), ("valorant", "GameValorant"), ("warzone", "GameWarzone"),
            ("cs2", "GameCs2"), ("leagueoflegends", "GameLeagueOfLegends"), ("roblox", "GameRoblox"),
            ("freefire", "GameFreeFire"), ("apex", "GameApexLegends"), ("rainbowsix", "GameRainbowSix"),
            ("rocketleague", "GameRocketLeague"), ("dota2", "GameDota2"), ("minecraft", "GameMinecraft"),
            ("brawlstars", "GameBrawlStars"), ("bloodstrike", "GameBloodStrike"), ("rust", "GameRust"),
            ("palworld", "GamePalworld"), ("eafc", "GameEaFc"), ("pubg", "GamePubg"),
            ("callofduty", "GameCodm"), ("codm", "GameCodm"), ("wildrift", "GameWildRift"),
            ("squidgame", "GameSquidGameUnleashed"), ("darktide", "GameWarhammerDarktide"),
            ("marvelsnap", "GameMarvelSnap"), ("outlast", "GameTheOutlastTrials"), ("midgard", "GameTribesOfMidgard"),
            ("crossfar", "GameCrossfar"), ("lostrift", "GameLostRift"), ("starwarshunters", "GameStarWarsHunters"),
            ("rematch", "GameRematch"), ("predecessor", "GamePredecessor"), ("supermegabaseball", "GameSuperMegaBaseball4"),
            ("marauders", "GameMarauders"), ("steelandsorcery", "GameLegacySteelAndSorcery"),
            ("ninjala", "GameNinjala"), ("rollerchampions", "GameRollerChampions"),
            ("breakpoint", "GameGhostReconBreakpoint"), ("darkalliance", "GameDarkAlliance"),
            ("wolcen", "GameWolcenLordsOfMayhem"), ("streamline", "GameStreamline"),
            ("tacticool", "GameTacticool"), ("ghostwar", "GameGhostWar"), ("overwatch", "GameOverwatch2"),
            ("clashroyale", "GameClashRoyale"), ("pokemonunite", "GamePokemonUnite"),
            ("genshin", "GameGenshinImpact"), ("mobilelegends", "GameMobileLegends"),
            ("deltaforce", "GameDeltaForce"), ("standoff2", "GameStandoff2")
        ]
        return mapping.first(where: { id.contains($0.0) })?.1
    }
}
