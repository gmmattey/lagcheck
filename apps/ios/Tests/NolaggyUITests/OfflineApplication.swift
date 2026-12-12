import XCTest

extension XCUIApplication {
    /// Testes de interface não dependem de rede: o simulador mede com adaptadores sem efeito.
    static func offline() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchEnvironment["LAGCHECK_NO_NETWORK"] = "1"
        return app
    }
}
