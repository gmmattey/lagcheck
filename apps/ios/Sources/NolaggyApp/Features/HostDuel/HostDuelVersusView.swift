import SwiftUI
import NolaggyApplication
import NolaggyDomain
import NolaggyDesign

/// Tela de Confronto do Duelo de Host (Decisão 112).
/// Design Dark Competitive UI com profundidade tonal de camadas (sem linhas em cards).
public struct HostDuelVersusView: View {
    public let challenger: HostDuelPayload
    public let opponent: HostDuelPayload
    public let gameTitle: String
    public let onDismiss: () -> Void
    public let onShare: (ShareSignal) -> Void

    @State private var copiedNotice: Bool = false
    @State private var activeShareDestination: ShareDestination? = nil

    private enum ShareDestination: Identifiable {
        case text(String)
        case image(UIImage, ShareAttempt)
        var id: String {
            switch self {
            case .text: return "text"
            case .image: return "image"
            }
        }
    }

    public init(
        challenger: HostDuelPayload,
        opponent: HostDuelPayload,
        gameTitle: String,
        onDismiss: @escaping () -> Void,
        onShare: @escaping (ShareSignal) -> Void = { _ in }
    ) {
        self.challenger = challenger
        self.opponent = opponent
        self.gameTitle = gameTitle
        self.onDismiss = onDismiss
        self.onShare = onShare
    }

    public var body: some View {
        let resolution = HostDuelResolver.resolve(
            challenger: challenger,
            opponent: opponent
        )

        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                // Top Bar
                HStack {
                    HStack(spacing: 6) {
                        Circle()
                            .fill(NLColor.gamerPurple)
                            .frame(width: 6, height: 6)
                        Text(AppLocalization.format("host_duel.game.eyebrow %@", gameTitle.uppercased()))
                            .font(.system(size: 11, weight: .bold, design: .monospaced))
                            .foregroundStyle(NLColor.textTertiary)
                            .tracking(0.8)
                    }

                    Spacer()

                    Button(action: onDismiss) {
                        Text(LocalizedStringKey("common.close"))
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(NLColor.textSecondary)
                            .frame(minWidth: 44, minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.top, 12)

                // Veredito Gamer de Batalha
                VStack(alignment: .leading, spacing: 6) {
                    Text(LocalizedStringKey("host_duel.verdict.eyebrow"))
                        .font(.system(size: 11, weight: .heavy, design: .monospaced))
                        .foregroundStyle(NLColor.scoreExcellent)
                        .tracking(1.2)

                    Text(localizedHeadline(for: resolution))
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(Color.white)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 2)

                    Text(localizedSubheadline(for: resolution))
                        .font(NLTypography.callout)
                        .foregroundStyle(NLColor.textSecondary)
                        .padding(.top, 2)
                }
                .padding(.top, 28)

                // Arena Versus (Profundidade e Elevação, Zero Linhas de Bordas)
                VStack(spacing: 12) {
                    if resolution.winner == .opponent {
                        playerFighterCard(payload: opponent, isWinner: true, defaultLabel: AppLocalization.string("host_duel.name.you", comment: ""))
                        playerFighterCard(payload: challenger, isWinner: false, defaultLabel: AppLocalization.string("host_duel.name.challenger", comment: ""))
                    } else {
                        playerFighterCard(payload: challenger, isWinner: resolution.winner == .challenger, defaultLabel: AppLocalization.string("host_duel.name.challenger", comment: ""))
                        playerFighterCard(payload: opponent, isWinner: false, defaultLabel: AppLocalization.string("host_duel.name.you", comment: ""))
                    }
                }
                .padding(.top, 24)

                // Nota de Expiração e Regra
                HStack {
                    let remainingMin = min(challenger.remainingSeconds(), opponent.remainingSeconds()) / 60
                    Text(AppLocalization.format("host_duel.expires %d", max(1, remainingMin)))
                        .font(.system(size: 11, weight: .medium, design: .monospaced))
                        .foregroundStyle(NLColor.textTertiary)

                    Spacer()

                    Text(LocalizedStringKey("host_duel.rule"))
                        .font(.system(size: 11, weight: .medium, design: .monospaced))
                        .foregroundStyle(NLColor.textTertiary)
                }
                .padding(.top, 16)
                .padding(.horizontal, 4)

                if copiedNotice {
                    Text(LocalizedStringKey("host_duel.copied"))
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(NLColor.scoreExcellent)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.top, 12)
                }

                // Ações
                VStack(spacing: 10) {
                    Button(action: {
                        copyDiscordText(resolution: resolution)
                    }) {
                        HStack(spacing: 8) {
                            Image(systemName: "doc.on.doc.fill")
                                .font(.system(size: 15, weight: .bold))
                            Text(LocalizedStringKey("host_duel.copy_discord"))
                                .font(.system(size: 16, weight: .heavy))
                        }
                        .foregroundStyle(Color.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 56)
                        .background(NLColor.gamerPurple, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .shadow(color: NLColor.gamerPurple.opacity(0.35), radius: 12, x: 0, y: 6)
                    }
                    .buttonStyle(.plain)

                    Button(action: {
                        shareVersusCardImage(resolution: resolution)
                    }) {
                        Text(LocalizedStringKey("host_duel.share_image"))
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(NLColor.textPrimary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 50)
                            .background(NLColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
                .padding(.top, 28)
            }
            .padding(.horizontal, 22)
            .padding(.bottom, 36)
        }
        .background(NLColor.deep.ignoresSafeArea())
        .sheet(item: $activeShareDestination) { dest in
            switch dest {
            case let .text(txt):
                ShareSheet(items: [txt])
            case let .image(img, share):
                ShareSheet(items: [img]) { status, group in onShare(.finished(share, status, group)) }
            }
        }
    }

    // MARK: - Componente de Card com Profundidade
    private func playerFighterCard(payload: HostDuelPayload, isWinner: Bool, defaultLabel: String) -> some View {
        let name = payload.challengerNick.isEmpty ? defaultLabel : payload.challengerNick
        let initial = String(name.prefix(1)).uppercased()

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                HStack(spacing: 10) {
                    Text(initial)
                        .font(.system(size: 12, weight: .black, design: .monospaced))
                        .foregroundStyle(Color.white)
                        .frame(width: 28, height: 28)
                        .background(isWinner ? NLColor.gamerPurple : Color.white.opacity(0.1), in: Circle())

                    Text(name)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(NLColor.textPrimary)
                }

                Spacer()

                Text(isWinner ? AppLocalization.string("host_duel.room_host", comment: "") : verdictSub(payload.verdict))
                    .font(.system(size: 11, weight: .heavy, design: .monospaced))
                    .foregroundStyle(isWinner ? NLColor.scoreExcellent : NLColor.textSecondary)
                    .tracking(0.5)
            }

            HStack(alignment: .lastTextBaseline) {
                HStack(alignment: .lastTextBaseline, spacing: 2) {
                    Text("\(Int(round(payload.p50Ms)))")
                        .font(.system(size: 38, weight: .black, design: .monospaced))
                        .foregroundStyle(Color.white)
                    Text(LocalizedStringKey("host_duel.unit.ms"))
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(NLColor.textSecondary)
                }

                Spacer()

                VStack(alignment: .trailing, spacing: 2) {
                    Text(AppLocalization.format("host_duel.metrics.loss %.1f", payload.packetLossPercent))
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .foregroundStyle(payload.packetLossPercent > 0.5 ? NLColor.cautionYellow : NLColor.textSecondary)
                    Text(AppLocalization.format("host_duel.metrics.jitter %d", Int(round(payload.jitterMs))))
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .foregroundStyle(NLColor.textSecondary)
                }
            }
        }
        .padding(18)
        .background(
            isWinner ? NLColor.panel : NLColor.surface,
            in: RoundedRectangle(cornerRadius: 18, style: .continuous)
        )
        .shadow(
            color: Color.black.opacity(isWinner ? 0.45 : 0.25),
            radius: isWinner ? 16 : 8,
            x: 0,
            y: isWinner ? 8 : 4
        )
        .opacity(isWinner ? 1.0 : 0.85)
    }

    private func verdictSub(_ verdict: GameReadinessVerdict) -> String {
        switch verdict {
        case .ready: return AppLocalization.string("host_duel.verdict.ready", comment: "")
        case .caution: return AppLocalization.string("host_duel.verdict.caution", comment: "")
        case .notReady: return AppLocalization.string("host_duel.verdict.not_ready", comment: "")
        case .inconclusive: return AppLocalization.string("host_duel.verdict.inconclusive", comment: "")
        }
    }

    private func copyDiscordText(resolution: HostDuelResolution) {
        let cName = challenger.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.challenger", comment: "") : challenger.challengerNick
        let oName = opponent.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.duo", comment: "") : opponent.challengerNick
        let cPing = Int(round(challenger.p50Ms))
        let oPing = Int(round(opponent.p50Ms))
        let cLoss = Int(round(challenger.packetLossPercent))
        let oLoss = Int(round(opponent.packetLossPercent))

        let text = AppLocalization.format(
            "host_duel.discord %@ %@ %@ %d %d %@ %d %d %@",
            gameTitle.uppercased(),
            localizedHeadline(for: resolution),
            cName,
            cPing,
            cLoss,
            oName,
            oPing,
            oLoss,
            localizedSubheadline(for: resolution)
        )

        let share = ShareAttempt(origin: .duelVersus, group: .copy)
        onShare(.opened(share))
        UIPasteboard.general.string = text
        onShare(.finished(share, .completed))
        copiedNotice = true
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) {
            copiedNotice = false
        }
    }

    private func localizedHeadline(for resolution: HostDuelResolution) -> String {
        switch resolution.winner {
        case .challenger:
            return AppLocalization.format("host_duel.resolution.host %@", challenger.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.challenger", comment: "") : challenger.challengerNick.uppercased())
        case .opponent:
            return AppLocalization.format("host_duel.resolution.host %@", opponent.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.you", comment: "") : opponent.challengerNick.uppercased())
        case .tie:
            return AppLocalization.string("host_duel.resolution.tie", comment: "")
        }
    }

    private func localizedSubheadline(for resolution: HostDuelResolution) -> String {
        switch resolution.reason {
        case .verdict:
            let winner = resolution.winner == .challenger ? challenger : opponent
            return AppLocalization.format(
                "host_duel.reason.verdict %@ %@",
                displayName(for: winner, challenger: resolution.winner == .challenger),
                verdictSub(winner.verdict)
            )
        case .packetLoss:
            let winner = resolution.winner == .challenger ? challenger : opponent
            let other = resolution.winner == .challenger ? opponent : challenger
            return AppLocalization.format(
                "host_duel.reason.loss %@ %d %d",
                displayName(for: winner, challenger: resolution.winner == .challenger),
                Int(winner.packetLossPercent.rounded()),
                Int(other.packetLossPercent.rounded())
            )
        case .latency:
            return AppLocalization.format("host_duel.reason.latency %d", Int(resolution.deltaMs.rounded()))
        case .tie:
            return AppLocalization.string("host_duel.reason.tie", comment: "")
        }
    }

    private func displayName(for payload: HostDuelPayload, challenger: Bool) -> String {
        if !payload.challengerNick.isEmpty { return payload.challengerNick }
        return AppLocalization.string(challenger ? "host_duel.name.challenger" : "host_duel.name.you", comment: "")
    }

    @MainActor
    private func shareVersusCardImage(resolution: HostDuelResolution) {
        // Prepara visual de renderização
        let renderView = HostDuelVersusCardSnapshot(
            challenger: challenger,
            opponent: opponent,
            gameTitle: gameTitle,
            resolution: resolution
        )
        .frame(width: 360, height: 420)
        .background(NLColor.deep)

        let renderer = ImageRenderer(content: renderView)
        renderer.scale = UIScreen.main.scale
        let share = ShareAttempt(origin: .duelVersus)
        onShare(.opened(share))
        if let uiImage = renderer.uiImage {
            activeShareDestination = .image(uiImage, share)
        } else {
            onShare(.finished(share, .failed))
        }
    }
}

/// Snapshot estático e limpo para gerar imagem do placar
public struct HostDuelVersusCardSnapshot: View {
    public let challenger: HostDuelPayload
    public let opponent: HostDuelPayload
    public let gameTitle: String
    public let resolution: HostDuelResolution

    public var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text(LocalizedStringKey("host_duel.snapshot.eyebrow"))
                    .font(.system(size: 11, weight: .heavy, design: .monospaced))
                    .foregroundStyle(NLColor.gamerPurple)
                Spacer()
                Text(gameTitle.uppercased())
                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                    .foregroundStyle(NLColor.textSecondary)
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(snapshotHeadline)
                    .font(.system(size: 26, weight: .black, design: .rounded))
                    .foregroundStyle(Color.white)
                Text(snapshotSubheadline)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(NLColor.textSecondary)
            }

            HStack(spacing: 12) {
                snapshotPlayer(payload: challenger, defaultName: AppLocalization.string("host_duel.name.challenger", comment: ""), isWinner: resolution.winner == .challenger)
                snapshotPlayer(payload: opponent, defaultName: AppLocalization.string("host_duel.name.duo", comment: ""), isWinner: resolution.winner == .opponent)
            }

            HStack {
                Text("lagcheck.signallq.com")
                    .font(.system(size: 10, weight: .bold, design: .monospaced))
                    .foregroundStyle(NLColor.textTertiary)
                Spacer()
                Text(LocalizedStringKey("host_duel.snapshot.disclaimer"))
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(NLColor.textTertiary)
            }
        }
        .padding(20)
        .background(NLColor.deep)
    }

    private func snapshotPlayer(payload: HostDuelPayload, defaultName: String, isWinner: Bool) -> some View {
        let name = payload.challengerNick.isEmpty ? defaultName : payload.challengerNick
        return VStack(alignment: .leading, spacing: 6) {
            Text(name)
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(isWinner ? NLColor.scoreExcellent : NLColor.textPrimary)

            Text("\(Int(round(payload.p50Ms))) ms")
                .font(.system(size: 28, weight: .black, design: .monospaced))
                .foregroundStyle(Color.white)

            Text(AppLocalization.format("host_duel.metrics.loss_jitter %.1f %d", payload.packetLossPercent, Int(round(payload.jitterMs))))
                .font(.system(size: 10, weight: .semibold, design: .monospaced))
                .foregroundStyle(NLColor.textSecondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(isWinner ? NLColor.panel : NLColor.surface, in: RoundedRectangle(cornerRadius: 14))
    }

    private var snapshotHeadline: String {
        switch resolution.winner {
        case .challenger:
            return AppLocalization.format("host_duel.resolution.host %@", challenger.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.challenger", comment: "") : challenger.challengerNick.uppercased())
        case .opponent:
            return AppLocalization.format("host_duel.resolution.host %@", opponent.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.duo", comment: "") : opponent.challengerNick.uppercased())
        case .tie:
            return AppLocalization.string("host_duel.resolution.tie", comment: "")
        }
    }

    private var snapshotSubheadline: String {
        switch resolution.reason {
        case .verdict:
            let winner = resolution.winner == .challenger ? challenger : opponent
            let name = winner.challengerNick.isEmpty
                ? AppLocalization.string(resolution.winner == .challenger ? "host_duel.name.challenger" : "host_duel.name.duo", comment: "")
                : winner.challengerNick
            let verdict = verdictLabel(winner.verdict)
            return AppLocalization.format("host_duel.reason.verdict %@ %@", name, verdict)
        case .packetLoss:
            let winner = resolution.winner == .challenger ? challenger : opponent
            let other = resolution.winner == .challenger ? opponent : challenger
            let name = winner.challengerNick.isEmpty ? AppLocalization.string("host_duel.name.challenger", comment: "") : winner.challengerNick
            return AppLocalization.format("host_duel.reason.loss %@ %d %d", name, Int(winner.packetLossPercent.rounded()), Int(other.packetLossPercent.rounded()))
        case .latency:
            return AppLocalization.format("host_duel.reason.latency %d", Int(resolution.deltaMs.rounded()))
        case .tie:
            return AppLocalization.string("host_duel.reason.tie", comment: "")
        }
    }

    private func verdictLabel(_ verdict: GameReadinessVerdict) -> String {
        switch verdict {
        case .ready: return AppLocalization.string("host_duel.verdict.ready", comment: "")
        case .caution: return AppLocalization.string("host_duel.verdict.caution", comment: "")
        case .notReady: return AppLocalization.string("host_duel.verdict.not_ready", comment: "")
        case .inconclusive: return AppLocalization.string("host_duel.verdict.inconclusive", comment: "")
        }
    }
}
