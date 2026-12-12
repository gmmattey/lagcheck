import SwiftUI
import NolaggyDesign
import UIKit
@preconcurrency import UserNotifications
import NolaggyApplication
import NolaggyDomain
import NolaggyInfrastructure

@main
struct NolaggyApp: App {
    @UIApplicationDelegateAdaptor(ReminderAppDelegate.self) private var reminderDelegate
    @AppStorage(AppLocalization.selectedLanguageKey) private var selectedLanguage: String = AppLanguage.system.rawValue
    private let historyRepository: any MeasurementHistoryRepository
    private let regionalPreferenceRepository: any RegionalPreferenceRepository
    private let analyticsCollectionPreference: AnalyticsCollectionPreference
    private let analyticsTracker: any AnalyticsTracker
    @StateObject private var catalog: LagcheckCatalogStore

    private static func localHistory() -> any MeasurementHistoryRepository {
        (try? SwiftDataMeasurementHistoryRepository()) ?? NoopMeasurementHistoryRepository()
    }

    private var currentLanguage: AppLanguage {
        AppLanguage(rawValue: selectedLanguage) ?? .system
    }

    private var currentLocale: Locale {
        currentLanguage.locale
    }

    init() {
        // Cada cenário de UI começa no idioma do sistema. Diferente de passar
        // `-app_selected_language system`, isto não cria uma camada de
        // argumentos que impeça a pessoa de trocar de idioma durante o teste.
        if UITestFixtures.isEnabled(UITestFixtures.resetLanguageArgument) {
            UserDefaults.standard.removeObject(forKey: AppLocalization.selectedLanguageKey)
        }
        #if DEBUG
        if UITestFixtures.isEnabled("-ui-fixture-onboarding-reset") {
            UserDefaults.standard.removeObject(forKey: GamingWelcome.preferenceKey)
        }
        if let argument = ProcessInfo.processInfo.arguments.first(where: { $0.hasPrefix("-ui-history-count=") }),
           let count = Int(argument.dropFirst("-ui-history-count=".count)), (0...8).contains(count) {
            historyRepository = HistoryPreviewRepository(count: count)
        } else {
            historyRepository = Self.localHistory()
        }
        #else
        historyRepository = Self.localHistory()
        #endif
        regionalPreferenceRepository = UserDefaultsRegionalPreferenceRepository()
        let analyticsCollectionPreference = AnalyticsCollectionPreference()
        self.analyticsCollectionPreference = analyticsCollectionPreference
        FirebaseAnalyticsRuntime.configure(collectionEnabled: analyticsCollectionPreference.isCollectionEnabled)
        analyticsTracker = CollectionGatedAnalyticsTracker(
            preference: analyticsCollectionPreference,
            tracker: CompositeAnalyticsTracker(trackers: [
                CloudflareWorkerAnalyticsTracker(),
                FirebaseAnalyticsTracker()
            ])
        )
        #if DEBUG
        let catalogFixtures = ["-ui-fixture-catalog", "-ui-fixture-confirmed-region", "-ui-fixture-inconclusive-history",
                               "-ui-fixture-regional-confirming", "-ui-fixture-regional-no-viable"]
        if catalogFixtures.contains(where: UITestFixtures.isEnabled) {
            _catalog = StateObject(wrappedValue: UITestCatalogFixture.store())
        } else {
            _catalog = StateObject(wrappedValue: LagcheckCatalogStore())
        }
        #else
        _catalog = StateObject(wrappedValue: LagcheckCatalogStore())
        #endif
    }

    var body: some Scene {
        WindowGroup {
            Group {
                if let regionalPresentation = RegionalSelectionUITestFixture.presentation {
                    RegionalSelectionFixtureHost(presentation: regionalPresentation, catalog: catalog)
                } else if UITestFixtures.isEnabled("-ui-fixture-deep-standalone") {
                    DeepCheckFeatureView(
                        resolvedContext: try! PilotCatalog.pilotBase.resolve(GameContext(gameID: "fortnite", market: "BR", platform: .iphone)),
                        gameName: "Fortnite",
                        historyRepository: historyRepository,
                        analyticsTracker: analyticsTracker
                    )
                } else {
                    QuickCheckFeatureView(
                        historyRepository: historyRepository,
                        regionalPreferenceRepository: regionalPreferenceRepository,
                        catalog: catalog,
                        analyticsTracker: analyticsTracker
                    )
                }
            }
            .environment(\.locale, currentLocale)
            .onChange(of: selectedLanguage, initial: true) { _, language in
                guard let group = UserDefaults(suiteName: SharedAppGroupStore.appGroupIdentifier),
                      group.string(forKey: AppLocalization.selectedLanguageKey) != language else { return }
                group.set(language, forKey: AppLocalization.selectedLanguageKey)
                WidgetArtworkSnapshotWriter.refreshWidget()
            }
            .onOpenURL { url in
                handleInternalAnalyticsControl(url)
            }
        }
    }

    private func handleInternalAnalyticsControl(_ url: URL) {
        guard url.scheme == "lagcheck", url.host == "internal", url.path == "/analytics",
              let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
              let collection = components.queryItems?.first(where: { $0.name == "collection" })?.value
        else { return }

        switch collection.lowercased() {
        case "off":
            analyticsCollectionPreference.setOwnerExcluded(true)
        case "on":
            analyticsCollectionPreference.setOwnerExcluded(false)
        default:
            return
        }

        FirebaseAnalyticsRuntime.setCollectionEnabled(analyticsCollectionPreference.isCollectionEnabled)
    }
}

extension Notification.Name { static let lagCheckReminderOpened = Notification.Name("lagCheckReminderOpened") }

final class ReminderAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey : Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse, withCompletionHandler completionHandler: @escaping () -> Void) {
        if let gameID = response.notification.request.content.userInfo["gameID"] as? String {
            UserDefaults.standard.set(gameID, forKey: "pendingPreMatchReminderGameID")
            NotificationCenter.default.post(name: .lagCheckReminderOpened, object: nil, userInfo: ["gameID": gameID])
        }
        completionHandler()
    }
}

/// A seleção regional não tem mais telas intermediárias de sugestão/escolha
/// manual — é sempre automática (ver `RegionalPreferenceRepository` para o
/// override persistido em Configurações). Só restam dois estados visuais
/// nesta jornada: carregando e "nenhum candidato viável".
private enum RegionalSelectionUITestFixture {
    static var presentation: RegionalSelectionPresentation? {
        if UITestFixtures.isEnabled("-ui-fixture-regional-confirming") { return .confirming }
        if UITestFixtures.isEnabled("-ui-fixture-regional-no-viable") { return .noViableCandidate }
        return nil
    }

}

private struct RegionalSelectionFixtureHost: View {
    @State private var presentation: RegionalSelectionPresentation
    @State private var returnedHome = false

    @State private var routeMap = RouteMapController()
    private let catalog: LagcheckCatalogStore

    init(presentation: RegionalSelectionPresentation, catalog: LagcheckCatalogStore) {
        _presentation = State(initialValue: presentation)
        self.catalog = catalog
    }

    var body: some View {
        if returnedHome {
            QuickCheckFeatureView(catalog: catalog)
        } else {
            RegionalSelectionFeatureView(
                gameTitle: "Fortnite",
                routeMap: routeMap,
                presentation: $presentation,
                onRetry: { presentation = .confirming },
                onBackOrCancel: { returnedHome = true }
            )
        }
    }
}
