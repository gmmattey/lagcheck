/// Uma janela por posição durante a vida do processo. O relógio contínuo
/// inclui o tempo em repouso e não muda com ajustes da data do aparelho.
@MainActor
public final class NativeAdFrequency {
    public enum Placement: CaseIterable { case home, history, games, result, xray }

    private var lastRequest: [Placement: ContinuousClock.Instant] = [:]

    public init() {}

    public func claim(_ placement: Placement, now: ContinuousClock.Instant = .now) -> Bool {
        if let previous = lastRequest[placement], now < previous.advanced(by: .seconds(300)) {
            return false
        }
        lastRequest[placement] = now
        return true
    }
}
