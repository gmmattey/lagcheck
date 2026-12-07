import Foundation
import NolaggyDomain

/// Resolves strings against the language chosen in Settings, falling back to the
/// current system language when the user chose the automatic option.
enum AppLocalization {
    static let selectedLanguageKey = "app_selected_language"

    static var language: AppLanguage {
        AppLanguage(rawValue: UserDefaults.standard.string(forKey: selectedLanguageKey) ?? AppLanguage.system.rawValue) ?? .system
    }

    static var locale: Locale { language.locale }

    static func string(_ key: String, comment: String = "") -> String {
        language.localizedString(key)
    }

    static func regionName(_ id: String) -> String {
        let name = GlobalProbeRegistry.friendlyLabel(for: id, languageCode: locale.identifier)
        return name.isEmpty || name == id ? string("quick_check.region.reference") : name
    }

    static func format(_ key: String, _ arguments: CVarArg...) -> String {
        String(format: string(key), locale: locale, arguments: arguments)
    }
}
