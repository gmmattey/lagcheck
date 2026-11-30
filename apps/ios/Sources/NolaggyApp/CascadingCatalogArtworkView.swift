import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure
import SwiftUI

/// Decisão 159 (só Android e iOS): capa do catálogo com cascata IGDB → Steam →
/// Apple → arte autoral local. Skeleton discreto enquanto carrega, sem
/// deslocar layout e sem nunca mostrar ícone de imagem quebrada — qualquer
/// falha cai silenciosamente para o próximo candidato e, por fim, para a
/// `localFallback` fornecida pelo chamador.
public struct CascadingCatalogArtworkView<Fallback: View>: View {
    private enum LoadState: Equatable {
        case loading
        case loaded(Data)
        case failed
    }

    private let candidates: [RemoteCatalogArtworkCandidate]
    private let loader: CascadingCatalogArtworkLoader
    private let localFallback: () -> Fallback
    @State private var state: LoadState

    public init(
        candidates: [RemoteCatalogArtworkCandidate],
        loader: CascadingCatalogArtworkLoader = CascadingCatalogArtworkLoader.shared,
        @ViewBuilder localFallback: @escaping () -> Fallback
    ) {
        self.candidates = candidates
        self.loader = loader
        self.localFallback = localFallback
        _state = State(initialValue: candidates.isEmpty ? .failed : .loading)
    }

    public var body: some View {
        content
            .task(id: candidates) {
                guard !candidates.isEmpty else {
                    state = .failed
                    return
                }
                state = .loading
                if let data = await loader.loadFirstValidImage(candidates: candidates) {
                    state = .loaded(data)
                } else {
                    state = .failed
                }
            }
    }

    @ViewBuilder
    private var content: some View {
        switch state {
        case .loading:
            ArtworkSkeleton()
        case .loaded(let data):
            if let uiImage = UIImage(data: data) {
                Image(uiImage: uiImage)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
            } else {
                localFallback()
            }
        case .failed:
            localFallback()
        }
    }
}

/// Placeholder discreto alinhado à Dark Competitive UI, visível só enquanto a cascata ainda está em curso.
private struct ArtworkSkeleton: View {
    @State private var pulsing = false

    var body: some View {
        Rectangle()
            .fill(NLColor.panel.opacity(pulsing ? 0.6 : 0.35))
            .onAppear {
                withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) {
                    pulsing = true
                }
            }
    }
}

extension CascadingCatalogArtworkLoader {
    public static let shared = CascadingCatalogArtworkLoader()
}
