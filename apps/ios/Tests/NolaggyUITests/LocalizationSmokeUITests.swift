import XCTest

final class LocalizationSmokeUITests: XCTestCase {
    @MainActor
    func testQuickToCompleteRequiresConsentWithoutEnoughReplies() {
        let app = XCUIApplication()
        app.launchArguments = ["-app_selected_language", "pt-BR", "-check_default_mode", "quick",
                               "-ui-fixture-confirmed-region", "-ui-fixture-cellular-consent", "-ui-history-count=0"]
        app.launch()
        let start = app.buttons["home-cta-start-lagcheck"].firstMatch
        XCTAssertTrue(start.waitForExistence(timeout: 10))
        start.tap()
        let full = app.buttons["quick-reading-complete"].firstMatch
        XCTAssertTrue(full.waitForExistence(timeout: 26))
        XCTAssertFalse(app.staticTexts["quick-reading-ping"].exists)
        XCTAssertFalse(app.staticTexts["check-completo-verdict"].exists)
        full.tap()
        let cancel = app.buttons["cellular-consent-cancel"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 6))
        cancel.tap()
        XCTAssertTrue(start.waitForExistence(timeout: 6))
        XCTAssertFalse(app.buttons["check-completo-back"].exists)
    }

    @MainActor
    func testModePreferenceSurvivesRelaunchAndTemporaryChoice() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(pt-BR)", "-AppleLocale", "pt_BR",
                               "-app_selected_language", "pt-BR", "-ui-fixture-confirmed-region"]
        app.launch()
        let settings = app.tabBars.buttons["Ajustes"]
        let mode = app.buttons["home-mode"].firstMatch
        XCTAssertTrue(mode.waitForExistence(timeout: 8))
        let original = (mode.value as? String)?.contains("20 s") == true ? "quick" : "complete"
        defer {
            app.terminate()
            app.launch()
            if settings.waitForExistence(timeout: 6) {
                settings.tap()
                app.buttons["settings-mode-" + original].firstMatch.tap()
            }
            app.terminate()
        }
        settings.tap()
        let quick = app.buttons["settings-mode-quick"].firstMatch
        XCTAssertTrue(quick.waitForExistence(timeout: 5))
        quick.tap()
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "mode-preference"
        shot.lifetime = .keepAlways
        add(shot)
        app.terminate()
        app.launch()
        XCTAssertTrue(mode.waitForExistence(timeout: 8))
        XCTAssertTrue((mode.value as? String)?.contains("20 s") == true)
        mode.tap()
        app.buttons["Completo · ~1 min"].firstMatch.tap()
        XCTAssertTrue((mode.value as? String)?.contains("1 min") == true)
        app.terminate()
        app.launch()
        XCTAssertTrue(mode.waitForExistence(timeout: 8))
        XCTAssertTrue((mode.value as? String)?.contains("20 s") == true)
    }

    func testGamesCatalogExposesFilterAndSortControls() {
        let app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", "(pt-BR)",
            "-AppleLocale", "pt_BR",
            "-app_selected_language", "system",
            "-ui-fixture-history-tab", "-ui-fixture-inconclusive-history"
        ]
        app.launch()

        XCTAssertTrue(app.buttons["Jogos"].waitForExistence(timeout: 3))
        app.buttons["Jogos"].tap()

        let filters = app.buttons["catalog-filters"]
        let sort = app.buttons["catalog-sort"]
        XCTAssertTrue(filters.waitForExistence(timeout: 3))
        XCTAssertTrue(sort.exists)

        let catalogShot = XCTAttachment(screenshot: app.screenshot())
        catalogShot.name = "quick-catalog"
        catalogShot.lifetime = .keepAlways
        add(catalogShot)
        filters.tap()
        let tested = app.buttons["Já testados"]
        XCTAssertTrue(tested.waitForExistence(timeout: 2))
        let filterShot = XCTAttachment(screenshot: app.screenshot())
        filterShot.name = "quick-filters"
        filterShot.lifetime = .keepAlways
        add(filterShot)
        tested.tap()
        filters.tap()
        app.buttons["PC e consoles"].tap()
        let result = app.buttons["catalog-result-fortnite"].firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 4))

        sort.tap()
        let recent = app.buttons["Testados recentemente"]
        XCTAssertTrue(recent.waitForExistence(timeout: 2))
        recent.tap()
        XCTAssertTrue(result.waitForExistence(timeout: 3))
        let filtered = XCTAttachment(screenshot: app.screenshot())
        filtered.name = "quick-filtered"
        filtered.lifetime = .keepAlways
        add(filtered)
        app.buttons["catalog-filter-reset"].tap()
        XCTAssertFalse(result.exists)
    }

    @MainActor
    func testCatalogSelectionUsesTheSystemLanguageForEverySupportedLocale() {
        let expectations: [(language: String, locale: String, games: String, start: String, cancel: String)] = [
            ("pt-BR", "pt_BR", "Jogos", "TESTAR AGORA", "Cancelar"),
            ("en", "en_US", "Games", "TEST NOW", "Cancel"),
            ("es", "es_ES", "Juegos", "PROBAR AHORA", "Cancelar")
        ]

        for expectation in expectations {
            let app = XCUIApplication()
            // A fixture usa o catálogo assinado empacotado e impede o refresh
            // remoto: a prova de idioma não depende da rede.
            app.launchArguments += [
                "-AppleLanguages", "(\(expectation.language))",
                "-AppleLocale", expectation.locale,
                "-app_selected_language", "system",
                "-ui-fixture-confirmed-region"
            ]
            app.launch()

            XCTAssertTrue(app.buttons[expectation.games].waitForExistence(timeout: 3), expectation.language)
            app.buttons[expectation.games].tap()
            if !app.buttons["catalog-game-fortnite"].waitForExistence(timeout: 2) {
                let search = app.textFields["catalog-search-input"]
                XCTAssertTrue(search.waitForExistence(timeout: 3), expectation.language)
                search.tap()
                search.typeText("Fortnite")
            }
            XCTAssertTrue(app.buttons["catalog-game-fortnite"].waitForExistence(timeout: 3), expectation.language)
            let game = app.buttons["catalog-game-fortnite"]
            game.tap()
            let start = app.buttons["catalog-confirm-test"].firstMatch
            XCTAssertTrue(start.waitForExistence(timeout: 4), expectation.language)
            XCTAssertFalse(app.buttons["deep-check-back"].exists)
            if expectation.language == "pt-BR" {
                let shot = XCTAttachment(screenshot: app.screenshot())
                shot.name = "catalog-confirmation"
                shot.lifetime = .keepAlways
                add(shot)
            }
            XCTAssertEqual(start.label.uppercased(), expectation.start)
            let cancel = app.buttons["catalog-confirm-cancel"].firstMatch
            XCTAssertEqual(cancel.label, expectation.cancel)
            cancel.tap()
            XCTAssertTrue(game.waitForExistence(timeout: 3))
            XCTAssertFalse(app.buttons["deep-check-back"].exists)
            game.tap()
            XCTAssertTrue(start.waitForExistence(timeout: 4))
            start.tap()
            XCTAssertTrue(app.buttons["deep-check-back"].waitForExistence(timeout: 3), expectation.language)
            app.terminate()
        }
    }

    @MainActor
    func testSelectedLanguageOverridesTheSystemLanguage() {
        let app = XCUIApplication()
        app.launchArguments += [
            "-AppleLanguages", "(pt-BR)",
            "-AppleLocale", "pt_BR",
            "-app_selected_language", "es",
            "-ui-fixture-confirmed-region"
        ]
        app.launch()

        XCTAssertTrue(app.buttons["Inicio"].waitForExistence(timeout: 3))
        XCTAssertTrue(app.buttons["Juegos"].exists)
        XCTAssertFalse(app.buttons["Início"].exists)
    }

    @MainActor
    func testSettingsScreenShowsLocalizedTitleAndNoTechnicalKeysLeaking() {
        let app = XCUIApplication()
        app.launchArguments += [
            "-AppleLanguages", "(pt-BR)",
            "-AppleLocale", "pt_BR",
            "-app_selected_language", "pt-BR",
            "-ui-fixture-confirmed-region"
        ]
        app.launch()

        let settingsBtn = app.tabBars.buttons["Ajustes"]
        XCTAssertTrue(settingsBtn.waitForExistence(timeout: 3))
        settingsBtn.tap()

        // Verify "Ajustes" title exists and "navigation.settings" does not leak
        XCTAssertTrue(app.staticTexts["Ajustes"].waitForExistence(timeout: 3))
        XCTAssertFalse(app.staticTexts["navigation.settings"].exists)

        // Capture screenshot of settings screen for visual verification
        let screenshot = app.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}

