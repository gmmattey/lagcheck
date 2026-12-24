import SwiftUI
import UIKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

enum DiagnosticsSegment: String, CaseIterable, Identifiable {
    case myNetwork
    case internet
    case server

    var id: String { rawValue }

    var titleKey: String {
        switch self {
        case .myNetwork: return "dx.segment.my_network"
        case .internet: return "dx.segment.internet"
        case .server: return "dx.segment.server"
        }
    }
}

@MainActor
final class DiagnosticsViewModel: ObservableObject {
    @Published var selectedSegment: DiagnosticsSegment = .myNetwork

    // DX-02 Minha rede
    @Published private(set) var networkSnapshot: DiagnosticsNetworkSnapshot?
    @Published private(set) var localOutcome: DiagnosticsLocalNetworkOutcome?
    @Published private(set) var localProgress: (completed: Int, total: Int)?

    // DX-03 Internet
    @Published var selectedInternetPreset: DiagnosticsInternetPreset = .nearest
    @Published private(set) var internetStage: DiagnosticsInternetStage?
    @Published private(set) var internetOutcome: DiagnosticsInternetOutcome?

    // DX-01 Servidor
    @Published var serverHostInput: String = ""
    @Published var serverPortInput: String = ""
    @Published private(set) var validationError: DiagnosticsTargetError?
    @Published private(set) var serverStage: DiagnosticsCustomServerStage?
    @Published private(set) var liveResolvedIPs: [String] = []
    @Published private(set) var liveSelectedIP: String?
    @Published private(set) var serverOutcome: DiagnosticsCustomServerOutcome?

    @Published private(set) var isMeasuring: Bool = false

    let store: DiagnosticsStore
    private let networkInspector: any DiagnosticsNetworkInspecting
    private let localProber: any DiagnosticsLocalNetworkProbing
    private let internetProber: any DiagnosticsInternetProbing
    private let serverProber: any DiagnosticsCustomServerProbing
    private let analyticsTracker: any AnalyticsTracker

    private var activeTask: Task<Void, Never>?
    private var activeRunID: UUID?

    init(
        store: DiagnosticsStore = .shared,
        networkInspector: any DiagnosticsNetworkInspecting = DiagnosticsNetworkSnapshotProvider(),
        localProber: any DiagnosticsLocalNetworkProbing = DiagnosticsLocalNetworkProber(),
        internetProber: any DiagnosticsInternetProbing = DiagnosticsInternetProber(),
        serverProber: any DiagnosticsCustomServerProbing = DiagnosticsCustomServerProber(),
        analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker()
    ) {
        self.store = store
        self.networkInspector = networkInspector
        self.localProber = localProber
        self.internetProber = internetProber
        self.serverProber = serverProber
        self.analyticsTracker = analyticsTracker
    }

    func onAppear() async {
        await refreshNetworkSnapshot()
    }

    func refreshNetworkSnapshot() async {
        networkSnapshot = await networkInspector.currentSnapshot()
    }

    func selectSegment(_ segment: DiagnosticsSegment) {
        guard selectedSegment != segment else { return }
        cancel()
        selectedSegment = segment
        if segment == .myNetwork {
            Task { await refreshNetworkSnapshot() }
        }
    }

    private var openDxAttempt: (targetKind: String, protocolName: String, networkType: String)?

    private func trackDx(_ event: AnalyticsEvent) {
        if case let .dxCheckStarted(targetKind, protocolName, networkType) = event {
            openDxAttempt = (targetKind, protocolName, networkType)
        } else {
            openDxAttempt = nil
        }
        analyticsTracker.track(event)
    }

    func cancel() {
        if let open = openDxAttempt {
            trackDx(.dxCheckCompleted(
                targetKind: open.targetKind,
                protocolName: open.protocolName,
                networkType: open.networkType,
                outcomeStatus: "cancelled"
            ))
        }
        activeTask?.cancel()
        activeTask = nil
        activeRunID = nil
        isMeasuring = false
        localProgress = nil
        internetStage = nil
        serverStage = nil
        liveResolvedIPs = []
        liveSelectedIP = nil
    }

    // MARK: - DX-02 Minha rede

    func startLocalNetworkCheck() {
        cancel()
        let runID = UUID()
        activeRunID = runID
        isMeasuring = true
        localOutcome = nil
        localProgress = (0, DiagnosticsLocalNetworkProber.defaultSampleCount)

        activeTask = Task { [weak self] in
            guard let self else { return }
            let snapshot = await self.networkInspector.currentSnapshot()
            guard !Task.isCancelled, self.activeRunID == runID else { return }
            self.networkSnapshot = snapshot

            guard snapshot.isSupportedForLocalDiagnostics else {
                self.isMeasuring = false
                self.localProgress = nil
                return
            }

            self.trackDx(.dxCheckStarted(
                targetKind: DiagnosticsTargetKind.myNetwork.rawValue,
                protocolName: DiagnosticsProtocol.udpDnsLocal.rawValue,
                networkType: snapshot.analyticsNetworkType
            ))

            let outcome = await self.localProber.probe { [weak self] completed, total in
                await MainActor.run {
                    guard let self, self.activeRunID == runID else { return }
                    self.localProgress = (completed, total)
                }
            }

            guard !Task.isCancelled, self.activeRunID == runID else { return }
            self.networkSnapshot = outcome.networkSnapshot
            self.localOutcome = outcome
            self.localProgress = nil
            self.isMeasuring = false
            self.activeTask = nil
            self.activeRunID = nil

            self.trackDx(.dxCheckCompleted(
                targetKind: DiagnosticsTargetKind.myNetwork.rawValue,
                protocolName: outcome.reading.protocolKind.rawValue,
                networkType: outcome.networkSnapshot.analyticsNetworkType,
                outcomeStatus: outcome.reading.status.rawValue
            ))

            if !outcome.localNetworkPermissionDenied {
                let networkLabel = outcome.networkSnapshot.interface.rawValue
                let targetKey = "my_network:\(networkLabel)"
                let label = outcome.networkSnapshot.interface == .wifi
                    ? AppLocalization.string("dx.network.wifi")
                    : AppLocalization.string("dx.network.cellular")
                self.store.recordEntry(DiagnosticsHistoryEntry(
                    targetKey: targetKey,
                    targetKind: .myNetwork,
                    targetLabel: label,
                    networkType: outcome.networkSnapshot.analyticsNetworkType,
                    isVPNActive: outcome.networkSnapshot.isVPNActive,
                    usedIP: outcome.gatewayIPv4,
                    reading: outcome.reading
                ))
            }
        }
    }

    // MARK: - DX-03 Internet

    func startInternetCheck() {
        cancel()
        let runID = UUID()
        let preset = selectedInternetPreset
        activeRunID = runID
        isMeasuring = true
        internetOutcome = nil
        internetStage = preset == .nearest
            ? .selectingNearest
            : .probing(regionID: preset.rawValue, completed: 0, total: DiagnosticsInternetProber.probeCount)

        activeTask = Task { [weak self] in
            guard let self else { return }
            let snapshot = await self.networkInspector.currentSnapshot()
            guard !Task.isCancelled, self.activeRunID == runID else { return }
            self.networkSnapshot = snapshot

            self.trackDx(.dxCheckStarted(
                targetKind: DiagnosticsTargetKind.internet.rawValue,
                protocolName: DiagnosticsProtocol.udpGameLift.rawValue,
                networkType: snapshot.analyticsNetworkType
            ))

            let outcome = await self.internetProber.probe(preset: preset) { [weak self] stage in
                await MainActor.run {
                    guard let self, self.activeRunID == runID else { return }
                    self.internetStage = stage
                }
            }

            guard !Task.isCancelled, self.activeRunID == runID else { return }
            self.internetOutcome = outcome
            self.internetStage = nil
            self.isMeasuring = false
            self.activeTask = nil
            self.activeRunID = nil

            self.trackDx(.dxCheckCompleted(
                targetKind: DiagnosticsTargetKind.internet.rawValue,
                protocolName: outcome.reading.protocolKind.rawValue,
                networkType: snapshot.analyticsNetworkType,
                outcomeStatus: outcome.reading.status.rawValue
            ))

            self.store.recordEntry(DiagnosticsHistoryEntry(
                targetKey: "internet:\(outcome.resolvedRegionID)",
                targetKind: .internet,
                targetLabel: AppLocalization.regionName(outcome.resolvedRegionID),
                networkType: snapshot.analyticsNetworkType,
                isVPNActive: snapshot.isVPNActive,
                reading: outcome.reading
            ))
        }
    }

    // MARK: - DX-01 Servidor personalizado

    func clearValidationErrorIfNeeded() {
        if validationError != nil {
            validationError = nil
        }
    }

    func validateCurrentServerTarget() -> DiagnosticsTarget? {
        // Sem porta informada: site responde em 443; IP de servidor de jogo, em 27015 (Decisão 199).
        var result = DiagnosticsReadingBridge.validateTarget(
            host: serverHostInput,
            port: serverPortInput,
            defaultPort: 443
        )
        if result.target?.kind != .hostname {
            result = DiagnosticsReadingBridge.validateTarget(
                host: serverHostInput,
                port: serverPortInput,
                defaultPort: 27015
            )
        }
        guard result.valid, let target = result.target else {
            validationError = result.error ?? .invalidHost
            return nil
        }
        validationError = nil
        return target
    }

    func startServerCheck() {
        guard let target = validateCurrentServerTarget() else { return }
        cancel()
        let runID = UUID()
        activeRunID = runID
        isMeasuring = true
        serverOutcome = nil
        serverStage = .resolvingDNS
        liveResolvedIPs = []
        liveSelectedIP = nil

        activeTask = Task { [weak self] in
            guard let self else { return }
            let snapshot = await self.networkInspector.currentSnapshot()
            guard !Task.isCancelled, self.activeRunID == runID else { return }
            self.networkSnapshot = snapshot

            let analyticsKind = "custom_\(target.kind.rawValue.lowercased())"
            self.trackDx(.dxCheckStarted(
                targetKind: analyticsKind,
                protocolName: DiagnosticsProtocol.udpSteamA2S.rawValue,
                networkType: snapshot.analyticsNetworkType
            ))

            let outcome = await self.serverProber.probe(target: target) { [weak self] progress in
                await MainActor.run {
                    guard let self, self.activeRunID == runID else { return }
                    switch progress {
                    case let .resolvedIPs(ips, selectedIP):
                        self.liveResolvedIPs = ips
                        self.liveSelectedIP = selectedIP
                    case let .stage(stage):
                        if case .fallingBackToTCP = stage {
                            UIAccessibility.post(
                                notification: .announcement,
                                argument: AppLocalization.string("dx.server.a11y.fallback_tcp")
                            )
                        }
                        self.serverStage = stage
                    }
                }
            }

            guard !Task.isCancelled, self.activeRunID == runID else { return }
            self.serverOutcome = outcome
            self.serverStage = nil
            self.isMeasuring = false
            self.activeTask = nil
            self.activeRunID = nil

            self.trackDx(.dxCheckCompleted(
                targetKind: analyticsKind,
                protocolName: outcome.dnsResolutionFailed ? "none" : outcome.reading.protocolKind.rawValue,
                networkType: snapshot.analyticsNetworkType,
                outcomeStatus: outcome.dnsResolutionFailed ? "dns_failed" : outcome.reading.status.rawValue
            ))

            if !outcome.dnsResolutionFailed {
                let targetKey = SavedDiagnosticsTarget.makeTargetKey(host: target.host, port: target.port)
                let label = "\(target.host):\(target.port)"
                self.store.recordEntry(DiagnosticsHistoryEntry(
                    targetKey: targetKey,
                    targetKind: .customServer,
                    targetLabel: label,
                    networkType: snapshot.analyticsNetworkType,
                    isVPNActive: snapshot.isVPNActive,
                    resolvedIPs: outcome.resolvedIPs,
                    usedIP: outcome.usedIP,
                    reading: outcome.reading
                ))
            }
        }
    }

    func saveCurrentTarget(from outcome: DiagnosticsCustomServerOutcome) {
        let target = outcome.target
        let targetKey = SavedDiagnosticsTarget.makeTargetKey(host: target.host, port: target.port)
        let saved = SavedDiagnosticsTarget(
            targetKey: targetKey,
            label: "\(target.host):\(target.port)",
            host: target.host,
            port: target.port,
            hostKind: target.kind,
            lastProtocol: outcome.reading.protocolKind
        )
        store.saveTarget(saved)
        let networkType = networkSnapshot?.analyticsNetworkType ?? "unknown"
        analyticsTracker.track(.dxTargetSaved(
            targetKind: "custom_\(target.kind.rawValue.lowercased())",
            protocolName: outcome.reading.protocolKind.rawValue,
            networkType: networkType
        ))
    }

    func removeSavedTarget(_ target: SavedDiagnosticsTarget) {
        store.removeTarget(targetKey: target.targetKey)
    }

    func removeSavedTarget(for outcome: DiagnosticsCustomServerOutcome) {
        let key = SavedDiagnosticsTarget.makeTargetKey(host: outcome.target.host, port: outcome.target.port)
        store.removeTarget(targetKey: key)
    }

    func isSaved(_ outcome: DiagnosticsCustomServerOutcome) -> Bool {
        let key = SavedDiagnosticsTarget.makeTargetKey(host: outcome.target.host, port: outcome.target.port)
        return store.isSaved(targetKey: key)
    }

    func applySavedTarget(_ target: SavedDiagnosticsTarget) {
        serverHostInput = target.host
        serverPortInput = String(target.port)
        validationError = nil
    }
}

struct DiagnosticsView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    private let isTabRoot: Bool
    @State private var isKeyboardVisible = false
    @State private var isHistoryExpanded = false

    @StateObject private var viewModel: DiagnosticsViewModel
    @ObservedObject private var store: DiagnosticsStore
    @State private var showingClearHistoryConfirmation = false
    @State private var showingRegionChoice = false
    @FocusState private var focusedField: ServerField?

    private let analyticsTracker: any AnalyticsTracker

    private enum ServerField: Hashable {
        case host
        case port
    }

    init(analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker(), isTabRoot: Bool = false) {
        self.isTabRoot = isTabRoot
        let store = DiagnosticsStore.shared
        self.analyticsTracker = analyticsTracker
        _store = ObservedObject(wrappedValue: store)
        _viewModel = StateObject(wrappedValue: DiagnosticsViewModel(
            store: store,
            analyticsTracker: analyticsTracker
        ))
    }

    private var showsNativeAd: Bool {
        guard !isKeyboardVisible else { return false }
        let reading: DiagnosticsReadingResult?
        switch viewModel.selectedSegment {
        case .myNetwork: reading = viewModel.localOutcome?.reading
        case .internet: reading = viewModel.internetOutcome?.reading
        case .server: reading = viewModel.serverOutcome?.reading
        }
        return reading?.status == .completed
    }

    var body: some View {
        NolaggyCollapsibleScreen(
            title: LocalizedStringKey("dx.screen.title"),
            leadingAction: isTabRoot ? nil : {
                viewModel.cancel()
                dismiss()
            },
            leadingAccessibilityIdentifier: "diagnostics-back"
        ) {
            VStack(alignment: .leading, spacing: NLSpacing.lg) {
                segmentPicker

                switch viewModel.selectedSegment {
                case .myNetwork:
                    myNetworkSection
                case .internet:
                    internetSection
                case .server:
                    serverSection
                }

                // Só com resultado concluído na aba em vista, e nunca com o teclado aberto (Decisão 180).
                if showsNativeAd {
                    NativeAdSlot(placement: .xray)
                }
            }
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .padding(.top, NLSpacing.md)
            .padding(.bottom, NLSpacing.xxl)
        }
        .background(NLColor.backgroundBase.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .preferredColorScheme(.dark)
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in
            isKeyboardVisible = true
        }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in
            isKeyboardVisible = false
        }
        .task {
            analyticsTracker.track(.screenViewed(screenName: "diagnostics"))
            await viewModel.onAppear()
        }
        .onChange(of: viewModel.isMeasuring) { _, isMeasuring in
            UIApplication.shared.isIdleTimerDisabled = isMeasuring
        }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            viewModel.cancel()
            isHistoryExpanded = false
        }
        .onChange(of: scenePhase, initial: false) { _, phase in
            if phase == .background {
                viewModel.cancel()
            }
        }
        .alert(LocalizedStringKey("dx.history.clear_confirm.title"), isPresented: $showingClearHistoryConfirmation) {
            Button(LocalizedStringKey("dx.history.clear_confirm.action"), role: .destructive) {
                store.clearHistory()
            }
            Button(LocalizedStringKey("common.cancel"), role: .cancel) {}
        } message: {
            Text(LocalizedStringKey("dx.history.clear_confirm.message"))
        }
    }

    // MARK: - Segmented Control (#15181E / #1E232B, sem roxo)

    private var segmentPicker: some View {
        HStack(spacing: 4) {
            ForEach(DiagnosticsSegment.allCases) { segment in
                let isSelected = viewModel.selectedSegment == segment
                Button {
                    focusedField = nil
                    viewModel.selectSegment(segment)
                } label: {
                    Text(LocalizedStringKey(segment.titleKey))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(isSelected ? NLColor.textPrimary : NLColor.textSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                        .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget)
                        .background(
                            isSelected ? NLColor.panel : Color.clear,
                            in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                        )
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
                .accessibilityIdentifier("dx-segment-\(segment.rawValue)")
            }
        }
        .padding(4)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
    }

    // MARK: - DX-02 Minha rede

    private var myNetworkSection: some View {
        VStack(alignment: .leading, spacing: NLSpacing.md) {
            networkStatusPanel

            if let snapshot = viewModel.networkSnapshot, !snapshot.isSupportedForLocalDiagnostics {
                unsupportedLocalNetworkCard(interface: snapshot.interface)
            } else {
                if viewModel.isMeasuring {
                    measuringProgressCard(
                        labelKey: "dx.my_network.measuring",
                        progress: viewModel.localProgress
                    )
                    PrimaryButton(
                        title: LocalizedStringKey("dx.action.cancel"),
                        style: .filledCritical,
                        accessibilityIdentifier: "dx-local-cancel",
                        action: { viewModel.cancel() }
                    )
                } else {
                    PrimaryButton(
                        title: LocalizedStringKey("dx.my_network.cta"),
                        accessibilityIdentifier: "dx-local-start",
                        action: { viewModel.startLocalNetworkCheck() }
                    )
                }

                if let outcome = viewModel.localOutcome {
                    if outcome.localNetworkPermissionDenied {
                        localNetworkDeniedCard
                    } else {
                        localNetworkResultCard(outcome)
                    }
                }
            }
        }
    }

    private var networkStatusPanel: some View {
        let snapshot = viewModel.networkSnapshot
        return VStack(alignment: .leading, spacing: NLSpacing.xs) {
            HStack(spacing: NLSpacing.xs) {
                Text(LocalizedStringKey("dx.my_network.connection_label"))
                    .font(NLTypography.caption)
                    .foregroundStyle(NLColor.textSecondary)

                Spacer()

                if let snapshot, snapshot.isVPNActive {
                    Text(LocalizedStringKey("dx.vpn.active_badge"))
                        .font(NLTypography.technicalEvidence)
                        .tracking(NLTypography.technicalEvidenceTracking)
                        .textCase(.uppercase)
                        .foregroundStyle(NLColor.semanticCaution)
                        .padding(.horizontal, NLSpacing.xs)
                        .padding(.vertical, 4)
                        .background(
                            NLColor.semanticCaution.opacity(0.14),
                            in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                        )
                        .accessibilityIdentifier("dx-vpn-badge")
                }
            }

            Text(networkInterfaceLabel(snapshot?.interface))
                .font(NLTypography.headline)
                .foregroundStyle(NLColor.textPrimary)

            if let snapshot, snapshot.isVPNActive {
                Text(LocalizedStringKey("dx.vpn.notice"))
                    .font(NLTypography.footnote)
                    .foregroundStyle(NLColor.semanticCaution)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
    }

    private func unsupportedLocalNetworkCard(interface: DiagnosticsNetworkInterface) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.xs) {
            Text(LocalizedStringKey(interface == .ethernet ? "dx.my_network.ethernet_title" : "dx.my_network.offline_title"))
                .font(NLTypography.bodyEmphasis)
                .foregroundStyle(NLColor.coralSolar)

            Text(LocalizedStringKey(interface == .ethernet ? "dx.my_network.ethernet_body" : "dx.my_network.offline_body"))
                .font(NLTypography.footnote)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
        .accessibilityIdentifier("dx-local-unsupported")
    }

    private var localNetworkDeniedCard: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            Text(LocalizedStringKey("dx.my_network.local_denied.title"))
                .font(NLTypography.bodyEmphasis)
                .foregroundStyle(NLColor.semanticCaution)

            Text(LocalizedStringKey("dx.my_network.local_denied.body"))
                .font(NLTypography.footnote)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)

            Button {
                if let url = URL(string: UIApplication.openSettingsURLString) {
                    openURL(url)
                }
            } label: {
                Text(LocalizedStringKey("dx.my_network.open_settings"))
                    .font(NLTypography.ctaButton)
                    .foregroundStyle(NLColor.textPrimary)
                    .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget)
                    .background(
                        NLColor.panel,
                        in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("dx-open-settings")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
        .accessibilityIdentifier("dx-local-permission-denied")
    }

    private func localNetworkResultCard(_ outcome: DiagnosticsLocalNetworkOutcome) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.md) {
            HStack {
                protocolTag(outcome.reading.protocolKind)
                Spacer()
                if let gw = outcome.gatewayIPv4 {
                    Text(gw)
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textSecondary)
                }
            }

            if outcome.reading.status == .unobservable || outcome.reading.status == .noResponse {
                VStack(alignment: .leading, spacing: NLSpacing.xs) {
                    Text(LocalizedStringKey("dx.status.unobservable"))
                        .font(NLTypography.headline)
                        .foregroundStyle(NLColor.textPrimary)

                    Text(LocalizedStringKey(
                        outcome.networkSnapshot.interface == .cellular
                            ? "dx.my_network.unobservable_cellular"
                            : "dx.my_network.unobservable_wifi"
                    ))
                    .font(NLTypography.footnote)
                    .foregroundStyle(NLColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                }
            } else {
                if outcome.reading.status == .insufficientSamples {
                    Text(LocalizedStringKey("dx.status.insufficient_samples"))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.semanticCaution)
                }
                diagnosticsMetricsGrid(reading: outcome.reading, isTCP: false)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
    }

    // MARK: - DX-03 Internet

    private var internetSection: some View {
        VStack(alignment: .leading, spacing: NLSpacing.md) {
            Text(LocalizedStringKey("dx.internet.region_label"))
                .font(NLTypography.sectionHeader)
                .tracking(NLTypography.sectionTracking)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: NLSpacing.xs) {
                    ForEach(DiagnosticsInternetPreset.allCases) { preset in
                        let isSelected = viewModel.selectedInternetPreset == preset
                        Button {
                            viewModel.selectedInternetPreset = preset
                        } label: {
                            Text(internetPresetLabel(preset))
                                .font(NLTypography.captionStrong)
                                .foregroundStyle(isSelected ? NLColor.textPrimary : NLColor.textSecondary)
                                .padding(.horizontal, NLSpacing.md)
                                .frame(minHeight: NLSizing.touchTarget)
                                .background(
                                    isSelected ? NLColor.panel : NLColor.surface,
                                    in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                                )
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(viewModel.isMeasuring)
                        .accessibilityAddTraits(isSelected ? .isSelected : [])
                        .accessibilityIdentifier("dx-internet-preset-\(preset.rawValue)")
                    }
                }
            }

            let other = !DiagnosticsInternetPreset.allCases.contains(viewModel.selectedInternetPreset)
            Button {
                showingRegionChoice = true
            } label: {
                Text(other ? internetPresetLabel(viewModel.selectedInternetPreset) : AppLocalization.string("dx.internet.other_regions"))
                    .font(NLTypography.captionStrong)
                    .foregroundStyle(other ? NLColor.textPrimary : NLColor.textSecondary)
                    .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget)
                    .background(
                        other ? NLColor.panel : NLColor.surface,
                        in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                    )
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(viewModel.isMeasuring)
            .accessibilityAddTraits(other ? .isSelected : [])
            .accessibilityIdentifier("dx-internet-other-regions")

            if viewModel.isMeasuring {
                internetProgressCard
                PrimaryButton(
                    title: LocalizedStringKey("dx.action.cancel"),
                    style: .filledCritical,
                    accessibilityIdentifier: "dx-internet-cancel",
                    action: { viewModel.cancel() }
                )
            } else {
                PrimaryButton(
                    title: LocalizedStringKey("dx.internet.cta"),
                    accessibilityIdentifier: "dx-internet-start",
                    action: { viewModel.startInternetCheck() }
                )
            }

            if let outcome = viewModel.internetOutcome {
                internetResultCard(outcome)
            }
        }
        .sheet(isPresented: $showingRegionChoice) {
            RegionChoiceSheet(choices: allRegionChoices, selectedID: viewModel.selectedInternetPreset.rawValue) { id in
                viewModel.selectedInternetPreset = DiagnosticsInternetPreset(rawValue: id)
                showingRegionChoice = false
            }
        }
    }

    /// Todas as regiões homologadas, por continente, como no seletor dos jogos.
    private var allRegionChoices: [RegionChoice] {
        let language = AppLocalization.locale.identifier
        return LagcheckRegionGroup.group(GlobalProbeRegistry.allRegions.map(\.id), language: language).flatMap { group in
            group.regionIds.map { RegionChoice(id: $0, label: AppLocalization.regionName($0), group: group.name) }
        }
    }

    @ViewBuilder
    private var internetProgressCard: some View {
        switch viewModel.internetStage {
        case .selectingNearest:
            measuringProgressCard(labelKey: "dx.internet.selecting_nearest", progress: nil)
        case let .probing(regionID, completed, total):
            VStack(alignment: .leading, spacing: NLSpacing.xs) {
                HStack {
                    Text(AppLocalization.format("dx.internet.probing_format %@", AppLocalization.regionName(regionID)))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.textPrimary)
                    Spacer()
                    Text("\(completed)/\(total)")
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textSecondary)
                }
                progressBar(completed: completed, total: total)
            }
            .padding(NLSpacing.cardPadding)
            .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
        case .none:
            EmptyView()
        }
    }

    private func internetResultCard(_ outcome: DiagnosticsInternetOutcome) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.md) {
            HStack {
                protocolTag(outcome.reading.protocolKind)
                Spacer()
                Text(AppLocalization.regionName(outcome.resolvedRegionID))
                    .font(NLTypography.statusLine)
                    .foregroundStyle(NLColor.textSecondary)
            }

            if outcome.reading.status == .noResponse || outcome.reading.status == .unobservable {
                Text(LocalizedStringKey("dx.status.no_response"))
                    .font(NLTypography.headline)
                    .foregroundStyle(NLColor.coralSolar)
            } else {
                if outcome.reading.status == .insufficientSamples {
                    Text(LocalizedStringKey("dx.status.insufficient_samples"))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.semanticCaution)
                }
                diagnosticsMetricsGrid(reading: outcome.reading, isTCP: false)
            }

            Text(LocalizedStringKey("dx.internet.transparency_note"))
                .font(NLTypography.footnote)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
    }

    // MARK: - DX-01 + DX-04 Servidor

    private var serverSection: some View {
        VStack(alignment: .leading, spacing: NLSpacing.md) {
            serverInputForm

            if let validationError = viewModel.validationError {
                Text(LocalizedStringKey(isAddressRange(viewModel.serverHostInput) ? "dx.server.error.address_range" : validationErrorMessageKey(validationError)))
                    .font(NLTypography.footnote)
                    .foregroundStyle(NLColor.coralSolar)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("dx-server-validation-error")
            }

            if viewModel.isMeasuring {
                serverLiveProgressCard
                PrimaryButton(
                    title: LocalizedStringKey("dx.action.cancel"),
                    style: .filledCritical,
                    accessibilityIdentifier: "dx-server-cancel",
                    action: { viewModel.cancel() }
                )
            } else {
                PrimaryButton(
                    title: LocalizedStringKey("dx.server.cta"),
                    accessibilityIdentifier: "dx-server-start",
                    action: {
                        focusedField = nil
                        viewModel.startServerCheck()
                    }
                )
            }

            if let outcome = viewModel.serverOutcome {
                serverResultCard(outcome)
            }

            if !store.savedTargets.isEmpty {
                savedTargetsSection
            }

            if !store.history.isEmpty {
                recentHistorySection
            }
        }
    }

    private var serverInputForm: some View {
        HStack(spacing: NLSpacing.sm) {
            VStack(alignment: .leading, spacing: 4) {
                Text(LocalizedStringKey("dx.server.host_label"))
                    .font(NLTypography.caption)
                    .foregroundStyle(NLColor.textSecondary)

                TextField(
                    "",
                    text: $viewModel.serverHostInput,
                    prompt: Text(LocalizedStringKey("dx.server.host_placeholder")).foregroundStyle(NLColor.textTertiary)
                )
                .font(NLTypography.body)
                .foregroundStyle(NLColor.textPrimary)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
                .submitLabel(.next)
                .focused($focusedField, equals: .host)
                .onSubmit { focusedField = .port }
                .onChange(of: viewModel.serverHostInput) { _, _ in
                    viewModel.clearValidationErrorIfNeeded()
                }
                .padding(.horizontal, NLSpacing.md)
                .frame(minHeight: 46)
                .background(
                    NLColor.surface,
                    in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                )
                .accessibilityIdentifier("dx-server-host-input")
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(LocalizedStringKey("dx.server.port_label"))
                    .font(NLTypography.caption)
                    .foregroundStyle(NLColor.textSecondary)

                TextField(
                    "",
                    text: $viewModel.serverPortInput,
                    prompt: Text(LocalizedStringKey("dx.server.port_optional")).foregroundStyle(NLColor.textTertiary)
                )
                .font(NLTypography.statusLine)
                .foregroundStyle(NLColor.textPrimary)
                .keyboardType(.numberPad)
                .focused($focusedField, equals: .port)
                .onChange(of: viewModel.serverPortInput) { _, _ in
                    viewModel.clearValidationErrorIfNeeded()
                }
                .padding(.horizontal, NLSpacing.sm)
                .frame(minWidth: 92, maxWidth: 92, minHeight: 46)
                .background(
                    NLColor.surface,
                    in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                )
                .accessibilityIdentifier("dx-server-port-input")
            }
        }
    }

    private var serverLiveProgressCard: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            switch viewModel.serverStage {
            case .resolvingDNS:
                measuringProgressCard(labelKey: "dx.server.stage.dns", progress: nil)
            case let .probingUDP(completed, total):
                measuringProgressCard(labelKey: "dx.server.stage.udp", progress: (completed, total))
            case .fallingBackToTCP:
                measuringProgressCard(labelKey: "dx.server.stage.fallback_tcp", progress: nil)
            case let .probingTCP(completed, total):
                measuringProgressCard(labelKey: "dx.server.stage.tcp", progress: (completed, total))
            case .none:
                EmptyView()
            }

            if !viewModel.liveResolvedIPs.isEmpty {
                resolvedIPsBlock(ips: viewModel.liveResolvedIPs, usedIP: viewModel.liveSelectedIP)
            }
        }
    }

    private func serverResultCard(_ outcome: DiagnosticsCustomServerOutcome) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.md) {
            if outcome.dnsResolutionFailed {
                Text(LocalizedStringKey("dx.server.error.dns_failed"))
                    .font(NLTypography.bodyEmphasis)
                    .foregroundStyle(NLColor.coralSolar)
            } else {
                HStack {
                    protocolTag(outcome.reading.protocolKind)
                    Spacer()
                    Text(verbatim: "\(outcome.target.host):\(outcome.target.port)")
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textSecondary)
                        .lineLimit(1)
                }

                if outcome.reading.protocolKind == .tcpConnect {
                    HStack(alignment: .top, spacing: NLSpacing.xs) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(NLColor.semanticCaution)
                            .accessibilityHidden(true)

                        Text(LocalizedStringKey("dx.server.tcp_warning"))
                            .font(NLTypography.footnote.weight(.semibold))
                            .foregroundStyle(NLColor.semanticCaution)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(NLSpacing.sm)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        NLColor.semanticCaution.opacity(0.12),
                        in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                    )
                    .accessibilityIdentifier("dx-server-tcp-warning")
                }

                if !outcome.resolvedIPs.isEmpty {
                    resolvedIPsBlock(ips: outcome.resolvedIPs, usedIP: outcome.usedIP)
                }

                if outcome.reading.status == .noResponse || outcome.reading.status == .unobservable {
                    Text(LocalizedStringKey("dx.status.no_response"))
                        .font(NLTypography.headline)
                        .foregroundStyle(NLColor.coralSolar)
                    Text(LocalizedStringKey("dx.server.no_response_hint"))
                        .font(NLTypography.footnote)
                        .foregroundStyle(NLColor.textSecondary)
                } else {
                    if outcome.reading.status == .insufficientSamples {
                        Text(LocalizedStringKey("dx.status.insufficient_samples"))
                            .font(NLTypography.captionStrong)
                            .foregroundStyle(NLColor.semanticCaution)
                    }
                    diagnosticsMetricsGrid(
                        reading: outcome.reading,
                        isTCP: outcome.reading.protocolKind == .tcpConnect
                    )
                }

                serverResultActions(outcome)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
    }

    private func serverResultActions(_ outcome: DiagnosticsCustomServerOutcome) -> some View {
        let isSaved = viewModel.isSaved(outcome)
        return HStack(spacing: NLSpacing.sm) {
            Button {
                viewModel.startServerCheck()
            } label: {
                Text(LocalizedStringKey("dx.action.retry"))
                    .font(NLTypography.captionStrong)
                    .foregroundStyle(NLColor.textPrimary)
                    .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget)
                    .background(
                        NLColor.panel,
                        in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("dx-server-retry")

            if isSaved {
                HStack(spacing: NLSpacing.xs) {
                    Text(LocalizedStringKey("dx.server.target_saved"))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.semanticReady)
                        .frame(minHeight: NLSizing.touchTarget)
                        .padding(.horizontal, NLSpacing.sm)
                        .background(
                            NLColor.panel,
                            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                        )

                    Button {
                        viewModel.removeSavedTarget(for: outcome)
                    } label: {
                        Text(LocalizedStringKey("dx.action.remove"))
                            .font(NLTypography.captionStrong)
                            .foregroundStyle(NLColor.coralSolar)
                            .frame(minHeight: NLSizing.touchTarget)
                            .padding(.horizontal, NLSpacing.sm)
                            .background(
                                NLColor.panel,
                                in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("dx-server-remove-saved")
                }
            } else {
                Button {
                    viewModel.saveCurrentTarget(from: outcome)
                } label: {
                    Text(LocalizedStringKey("dx.server.save_target"))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.textPrimary)
                        .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget)
                        .background(
                            NLColor.panel,
                            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("dx-server-save-target")
            }
        }
    }

    private func resolvedIPsBlock(ips: [String], usedIP: String?) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(LocalizedStringKey("dx.server.resolved_ips"))
                .font(NLTypography.metricsLabel)
                .tracking(NLTypography.metricsLabelTracking)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)

            ForEach(ips, id: \.self) { ip in
                let isUsed = (ip == usedIP)
                HStack(spacing: NLSpacing.xs) {
                    Text(ip)
                        .font(NLTypography.statusLine)
                        .foregroundStyle(isUsed ? NLColor.textPrimary : NLColor.textSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)

                    Spacer()

                    if isUsed {
                        Text(LocalizedStringKey("dx.server.ip_used"))
                            .font(NLTypography.technicalEvidence)
                            .tracking(NLTypography.technicalEvidenceTracking)
                            .textCase(.uppercase)
                            .foregroundStyle(NLColor.semanticReady)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(
                                NLColor.semanticReady.opacity(0.14),
                                in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                            )
                    }
                }
            }
        }
        .padding(NLSpacing.sm)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            NLColor.panel,
            in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
        )
    }

    // MARK: - DX-04 Saved Targets & History

    private var savedTargetsSection: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            Text(LocalizedStringKey("dx.saved_targets.title"))
                .font(NLTypography.sectionHeader)
                .tracking(NLTypography.sectionTracking)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)

            ForEach(store.savedTargets) { target in
                HStack(spacing: NLSpacing.sm) {
                    Button {
                        viewModel.applySavedTarget(target)
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(target.label)
                                .font(NLTypography.bodyEmphasis)
                                .foregroundStyle(NLColor.textPrimary)
                                .lineLimit(1)

                            if let proto = target.lastProtocol {
                                Text(protocolDisplayName(proto))
                                    .font(NLTypography.technicalEvidence)
                                    .foregroundStyle(NLColor.textSecondary)
                            }
                        }
                        .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)

                    Button {
                        viewModel.removeSavedTarget(target)
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(NLColor.coralSolar)
                            .frame(width: NLSizing.touchTarget, height: NLSizing.touchTarget)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text(LocalizedStringKey("dx.action.remove")))
                }
                .padding(.leading, NLSpacing.md)
                .padding(.trailing, NLSpacing.xs)
                .padding(.vertical, NLSpacing.xs)
                .background(
                    NLColor.surface,
                    in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                )
            }
        }
    }

    private var recentHistorySection: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            HStack {
                Button {
                    isHistoryExpanded.toggle()
                } label: {
                    HStack(spacing: NLSpacing.xs) {
                        Text(LocalizedStringKey("dx.history.title"))
                            .font(NLTypography.sectionHeader)
                            .tracking(NLTypography.sectionTracking)
                            .textCase(.uppercase)
                        Image(systemName: isHistoryExpanded ? "chevron.up" : "chevron.down")
                            .font(.system(size: 12, weight: .semibold))
                            .accessibilityHidden(true)
                    }
                    .foregroundStyle(NLColor.textSecondary)
                    .frame(maxWidth: .infinity, minHeight: NLSizing.touchTarget, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityValue(Text(LocalizedStringKey(isHistoryExpanded ? "dx.history.expanded" : "dx.history.collapsed")))
                .accessibilityIdentifier("dx-history-toggle")

                if isHistoryExpanded {
                Button {
                    showingClearHistoryConfirmation = true
                } label: {
                    Text(LocalizedStringKey("dx.history.clear"))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.coralSolar)
                        .frame(minHeight: NLSizing.touchTarget)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("dx-history-clear")
                }
            }

            ForEach(store.history.prefix(isHistoryExpanded ? 20 : 0)) { entry in
                HStack(spacing: NLSpacing.sm) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(entry.targetLabel)
                            .font(NLTypography.bodyEmphasis)
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)

                        Text("\(protocolDisplayName(entry.reading.protocolKind)) · \(relativeDate(entry.measuredAt))")
                            .font(NLTypography.caption)
                            .foregroundStyle(NLColor.textSecondary)
                            .lineLimit(1)
                    }

                    Spacer()

                    Text(historySummaryValue(entry.reading))
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textPrimary)
                }
                .padding(.horizontal, NLSpacing.md)
                .padding(.vertical, NLSpacing.sm)
                .frame(minHeight: 52)
                .background(
                    NLColor.surface,
                    in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                )
            }
        }
    }

    // MARK: - Shared Subviews

    private func measuringProgressCard(labelKey: String, progress: (completed: Int, total: Int)?) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.xs) {
            HStack {
                Text(LocalizedStringKey(labelKey))
                    .font(NLTypography.captionStrong)
                    .foregroundStyle(NLColor.textPrimary)
                Spacer()
                if let progress {
                    Text("\(progress.completed)/\(progress.total)")
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textSecondary)
                }
            }

            if let progress, progress.total > 0 {
                progressBar(completed: progress.completed, total: progress.total)
            } else {
                ProgressView()
                    .tint(NLColor.gamerPurple)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(
            NLColor.surface,
            in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
        )
    }

    private func progressBar(completed: Int, total: Int) -> some View {
        let fraction = total > 0 ? min(1, max(0, Double(completed) / Double(total))) : 0
        return GeometryReader { geo in
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: NLRadius.pill, style: .continuous)
                    .fill(NLColor.panel)
                    .frame(height: 6)

                RoundedRectangle(cornerRadius: NLRadius.pill, style: .continuous)
                    .fill(NLColor.gamerPurple)
                    .frame(width: geo.size.width * fraction, height: 6)
            }
        }
        .frame(height: 6)
    }

    private func protocolTag(_ protocolKind: DiagnosticsProtocol) -> some View {
        Text(protocolDisplayName(protocolKind))
            .font(NLTypography.technicalEvidence)
            .tracking(NLTypography.technicalEvidenceTracking)
            .textCase(.uppercase)
            .foregroundStyle(NLColor.textPrimary)
            .padding(.horizontal, NLSpacing.xs)
            .padding(.vertical, 4)
            .background(
                NLColor.panel,
                in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
            )
            .accessibilityIdentifier("dx-protocol-tag-\(protocolKind.rawValue)")
    }

    private func diagnosticsMetricsGrid(reading: DiagnosticsReadingResult, isTCP: Bool) -> some View {
        let columns = [
            GridItem(.flexible(), spacing: NLSpacing.xs),
            GridItem(.flexible(), spacing: NLSpacing.xs)
        ]

        return LazyVGrid(columns: columns, spacing: NLSpacing.xs) {
            metricCell(labelKey: "dx.metric.p50", value: formatMs(reading.p50Ms))
            metricCell(labelKey: "dx.metric.p95", value: formatMs(reading.p95Ms))
            metricCell(labelKey: "dx.metric.min", value: formatMs(reading.minMs))
            metricCell(labelKey: "dx.metric.max", value: formatMs(reading.maxMs))
            metricCell(labelKey: "dx.metric.jitter", value: formatMs(reading.jitterMs))
            if isTCP {
                metricCell(
                    labelKey: "dx.metric.connections",
                    value: "\(reading.validCount)/\(reading.plannedCount)"
                )
            } else {
                metricCell(
                    labelKey: "dx.metric.loss",
                    value: formatLoss(reading.packetLossPercentage)
                )
                metricCell(
                    labelKey: "dx.metric.samples",
                    value: "\(reading.validCount)/\(reading.plannedCount)"
                )
            }
        }
    }

    private func metricCell(labelKey: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(LocalizedStringKey(labelKey))
                .font(NLTypography.metricsLabel)
                .tracking(NLTypography.metricsLabelTracking)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)
                .lineLimit(1)

            Text(value)
                .font(NLTypography.metricsNumber)
                .foregroundStyle(NLColor.textPrimary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.sm)
        .background(
            NLColor.panel,
            in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
        )
    }

    // MARK: - Formatting Helpers

    private func protocolDisplayName(_ protocolKind: DiagnosticsProtocol) -> String {
        switch protocolKind {
        case .udpGameLift: return AppLocalization.string("dx.protocol.udp_gamelift")
        case .udpSteamA2S: return AppLocalization.string("dx.protocol.udp_steam_a2s")
        case .udpDnsLocal: return AppLocalization.string("dx.protocol.udp_dns_local")
        case .tcpConnect: return AppLocalization.string("dx.protocol.tcp_connect")
        }
    }

    private func networkInterfaceLabel(_ interface: DiagnosticsNetworkInterface?) -> String {
        switch interface {
        case .wifi: return AppLocalization.string("dx.network.wifi")
        case .cellular: return AppLocalization.string("dx.network.cellular")
        case .ethernet: return AppLocalization.string("dx.network.ethernet")
        case .offline, .none: return AppLocalization.string("dx.network.offline")
        }
    }

    private func internetPresetLabel(_ preset: DiagnosticsInternetPreset) -> String {
        switch preset {
        case .nearest: return AppLocalization.string("dx.internet.preset.nearest")
        case .saoPaulo: return AppLocalization.regionName("sa-east-1")
        case .virginia: return AppLocalization.regionName("us-east-1")
        case .frankfurt: return AppLocalization.regionName("eu-central-1")
        case .tokyo: return AppLocalization.regionName("ap-northeast-1")
        default: return AppLocalization.regionName(preset.rawValue)
        }
    }

    /// Faixa no formato "209.197.29.0/24": o erro é explicado à parte.
    private func isAddressRange(_ input: String) -> Bool {
        input.trimmingCharacters(in: .whitespaces)
            .range(of: #"^[0-9A-Fa-f.:]+/[0-9]{1,3}$"#, options: .regularExpression) != nil
    }

    private func validationErrorMessageKey(_ error: DiagnosticsTargetError) -> String {
        switch error {
        case .emptyHost: return "dx.server.error.empty_host"
        case .invalidHost: return "dx.server.error.invalid_host"
        case .unspecifiedHost: return "dx.server.error.unspecified_host"
        case .invalidPort: return "dx.server.error.invalid_port"
        }
    }

    private func formatMs(_ value: Double?) -> String {
        guard let value, value.isFinite else { return "—" }
        return "\(Int(value.rounded())) ms"
    }

    private func formatLoss(_ value: Double?) -> String {
        guard let value, value.isFinite else { return "—" }
        if value == 0 { return "0%" }
        return String(format: "%.1f%%", locale: AppLocalization.locale, value)
    }

    private func historySummaryValue(_ reading: DiagnosticsReadingResult) -> String {
        switch reading.status {
        case .completed, .insufficientSamples:
            return formatMs(reading.p50Ms)
        case .noResponse:
            return AppLocalization.string("dx.status.no_response")
        case .unobservable:
            return AppLocalization.string("dx.status.unobservable")
        }
    }

    private func relativeDate(_ date: Date) -> String {
        let formatter = RelativeDateTimeFormatter()
        formatter.unitsStyle = .short
        return formatter.localizedString(for: date, relativeTo: Date())
    }
}
