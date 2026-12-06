import SwiftUI
import NolaggyDesign

struct GamingWelcome: View {
    // O teste de persistência usa seu próprio marcador, inclusive ao reabrir o app.
    static let preferenceKey = UITestFixtures.isEnabled("-ui-fixture-onboarding")
        ? "ui_test_onboarding_gaming_v1" : "onboarding_gaming_v1"
    static var bypassForFixture: Bool {
        #if DEBUG
        !UITestFixtures.isEnabled("-ui-fixture-onboarding")
            && ProcessInfo.processInfo.arguments.contains { $0.hasPrefix("-ui-fixture-") }
        #else
        false
        #endif
    }

    let finish: () -> Void
    @State private var map = RouteMapController(animate: false)

    private enum Step: Int, CaseIterable {
        case overview, modes, shortcuts
    }

    @State private var step = Step.overview
    @AccessibilityFocusState private var headingFocused: Bool

    var body: some View {
        VStack(spacing: NLSpacing.space4) {
            header
            GeometryReader { area in
                ScrollView {
                    content
                        .frame(maxWidth: .infinity, minHeight: area.size.height)
                }
                .scrollBounceBehavior(.basedOnSize)
                .id(step)
            }
            footer
        }
        .foregroundStyle(NLColor.textPrimary)
        .background(NLColor.backgroundBase.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .onChange(of: step) { _, _ in headingFocused = true }
    }

    private var header: some View {
        VStack(spacing: NLSpacing.space3) {
            HStack {
                Image("LagCheckWordmark")
                    .resizable().scaledToFit().frame(height: NLSpacing.space6)
                    .accessibilityLabel(Text(verbatim: "Lagcheck"))
                Spacer()
                Button(action: finish) {
                    Text("welcome.gaming.skip")
                        .font(NLTypography.bodyEmphasis)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityIdentifier("welcome-skip")
            }
            HStack(spacing: NLSpacing.space2) {
                ForEach(Step.allCases, id: \.self) { item in
                    Capsule().fill(item.rawValue <= step.rawValue ? NLColor.gamerPurpleLight : NLColor.panel)
                        .frame(height: NLSpacing.space1)
                }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: AppLocalization.format("welcome.gaming.step", step.rawValue + 1)))
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    private var footer: some View {
        HStack(spacing: NLSpacing.space3) {
            if step != .overview {
                Button {
                    step = step == .shortcuts ? .modes : .overview
                } label: {
                    Image(systemName: "chevron.left").font(.headline)
                        .frame(width: NLSizing.primaryButtonHeight, height: NLSizing.primaryButtonHeight)
                        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md))
                }
                .accessibilityLabel(Text("welcome.gaming.back"))
                .accessibilityIdentifier("welcome-back")
            }
            PrimaryButton(title: step == .shortcuts ? "welcome.gaming.done" : "welcome.gaming.next",
                          accessibilityIdentifier: step == .shortcuts ? "welcome-done" : "welcome-next") {
                switch step {
                case .overview: step = .modes
                case .modes: step = .shortcuts
                case .shortcuts: finish()
                }
            }
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
        .padding(.bottom, NLSpacing.space4)
    }

    private var content: some View {
        VStack(spacing: NLSpacing.space6) {
            if step == .overview {
                illustration
                    .aspectRatio(1.8, contentMode: .fit)
                    .frame(maxWidth: 480)
                    .accessibilityHidden(true)
            } else if step == .shortcuts {
                covers.accessibilityHidden(true)
            }
            VStack(spacing: NLSpacing.space4) {
                switch step {
                case .overview:
                    title("welcome.gaming.title")
                    copy("welcome.gaming.body")
                case .modes:
                    title("welcome.gaming.modes")
                    VStack(alignment: .leading, spacing: NLSpacing.space6) {
                        mode("timer", "welcome.gaming.quick", "welcome.gaming.quick_body")
                        mode("chart.xyaxis.line", "welcome.gaming.full", "welcome.gaming.full_body")
                    }
                    .padding(.vertical, NLSpacing.space4)
                    copy("welcome.gaming.default")
                case .shortcuts:
                    title("welcome.gaming.access")
                    copy("welcome.gaming.access_body")
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .frame(maxWidth: 520)
        }
    }

    private func title(_ key: LocalizedStringKey) -> some View {
        Text(key).font(NLTypography.verdictHeroHeadline).multilineTextAlignment(.center)
            .accessibilityAddTraits(.isHeader).accessibilityFocused($headingFocused)
    }

    private func copy(_ key: LocalizedStringKey) -> some View {
        Text(key).font(NLTypography.body).lineSpacing(NLSpacing.space1)
            .foregroundStyle(NLColor.textSecondary).multilineTextAlignment(.center)
    }

    private func mode(_ icon: String, _ name: LocalizedStringKey, _ detail: LocalizedStringKey) -> some View {
        HStack(alignment: .top, spacing: NLSpacing.space4) {
            Image(systemName: icon).font(.title2).foregroundStyle(NLColor.gamerPurpleLight)
                .frame(width: NLSpacing.space8).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: NLSpacing.space2) {
                Text(name).font(NLTypography.headline)
                Text(detail).font(NLTypography.body).lineSpacing(NLSpacing.space1)
                    .foregroundStyle(NLColor.textSecondary)
            }
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine)
    }

    private var illustration: some View {
        RouteMeasurementMapView(controller: map, userLabel: "", unavailableLabel: "",
            accessibilityText: "", backdropMode: true, framed: false, regionName: { _ in "" })
            .mask(LinearGradient(colors: [.clear, .black, .black, .clear], startPoint: .top, endPoint: .bottom))
            .overlay {
                HStack(spacing: NLSpacing.space3) {
                    Image(systemName: "iphone").font(.largeTitle)
                        .frame(width: 64, height: 64).background(NLColor.panel, in: Circle())
                    Canvas { context, size in
                        var route = Path()
                        route.move(to: CGPoint(x: 0, y: size.height / 2))
                        route.addLine(to: CGPoint(x: size.width, y: size.height / 2))
                        context.stroke(route, with: .color(NLColor.gamerPurpleLight),
                                       style: StrokeStyle(lineWidth: 3, lineCap: .round, dash: [1, 8]))
                    }
                    .frame(height: NLSpacing.space2)
                    Image(systemName: "dot.circle").font(.largeTitle)
                        .foregroundStyle(NLColor.gamerPurpleLight)
                        .frame(width: 64, height: 64).background(NLColor.panel, in: Circle())
                }
                .padding(.horizontal, NLSpacing.space8)
                .frame(maxWidth: 320)
            }
    }

    private var covers: some View {
        HStack(spacing: NLSpacing.space3) {
            ForEach(0..<3) { index in
                let color = [NLColor.gamerPurpleLight, NLColor.textSecondary, NLColor.gamerPurple][index]
                RoundedRectangle(cornerRadius: NLRadius.sm)
                    .fill(LinearGradient(colors: [color.opacity(0.65), NLColor.panel, NLColor.surface],
                                         startPoint: .topTrailing, endPoint: .bottomLeading))
                    .aspectRatio(0.75, contentMode: .fit)
                    .overlay {
                        Image(systemName: ["flag.checkered", "gamecontroller.fill", "trophy.fill"][index])
                            .font(.largeTitle).foregroundStyle(NLColor.textPrimary.opacity(0.65))
                    }
                    .overlay(alignment: .topTrailing) {
                        Image(systemName: index == 2 ? "plus" : "checkmark")
                            .font(.headline).frame(width: NLSpacing.space8, height: NLSpacing.space8)
                            .background(index == 2 ? NLColor.deep : NLColor.gamerPurple, in: Circle())
                            .padding(NLSpacing.space2)
                    }
            }
        }
        .frame(maxWidth: 320)
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }
}
