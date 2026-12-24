import XCTest

final class LocalizationSmokeUITests: XCTestCase {
    @MainActor
    func testQuickToCompleteRequiresConsentWithoutEnoughReplies() {
        let app = XCUIApplication.offline()
        app.launchArguments = ["-app_selected_language", "pt-BR", "-check_default_mode", "quick",
                               "-ui-fixture-confirmed-region", "-ui-fixture-cellular-consent", "-ui-history-count=0"]
        app.launch()
        let start = app.buttons["home-cta-start-lagcheck"].firstMatch
        XCTAssertTrue(start.waitForExistence(timeout: 10))
        start.tap()
        let full = app.buttons["quick-reading-complete"].firstMatch
        XCTAssertTrue(full.waitForExistence(timeout: 26))
        XCTAssertFalse(app.descendants(matching: .any)["quick-reading-ping"].exists)
        XCTAssertFalse(app.staticTexts["check-completo-verdict"].exists)
        full.tap()
        let cancel = app.buttons["cellular-consent-cancel"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 6))
        cancel.tap()
        XCTAssertTrue(start.waitForExistence(timeout: 6))
        XCTAssertFalse(app.buttons["check-completo-back"].exists)
    }

    @MainActor
    private func openQuickResult(_ fixture: String) -> XCUIApplication {
        let app = XCUIApplication.offline()
        app.launchArguments = ["-app_selected_language", "pt-BR", "-ui-fixture-deep-standalone", fixture]
        app.launch()
        XCTAssertTrue(app.buttons["quick-reading-complete"].waitForExistence(timeout: 8))
        return app
    }

    @MainActor
    func testQuickResultShowsOnlyWhatQuickMeasures() {
        let app = openQuickResult("-ui-fixture-quick-result")
        let ping = app.descendants(matching: .any)["quick-reading-ping"]
        XCTAssertTrue(ping.exists)
        XCTAssertEqual(ping.label, "Ping típico, 15 ms")
        XCTAssertEqual(app.descendants(matching: .any)["quick-reading-peak"].label, "Maior ping, 21 ms")
        XCTAssertFalse(app.staticTexts["check-completo-verdict"].exists)
        XCTAssertFalse(app.buttons["check-completo-details"].exists)
        XCTAssertFalse(app.buttons["check-completo-send-squad"].exists)
        XCTAssertTrue(app.buttons["quick-reading-close"].isHittable)

        // Repetir continua no Rápido e não reaproveita o número anterior.
        app.buttons["quick-reading-retry"].tap()
        // O identificador da tela de medição rápida é herdado pelo botão de cancelar.
        XCTAssertTrue(app.buttons["quick-reading-screen"].waitForExistence(timeout: 4))
        XCTAssertFalse(ping.exists)
        XCTAssertTrue(app.buttons["quick-reading-complete"].waitForExistence(timeout: 30))
        XCTAssertFalse(ping.exists)
    }

    @MainActor
    func testQuickResultWithoutDataShowsNoNumber() {
        let app = openQuickResult("-ui-fixture-quick-no-data")
        XCTAssertFalse(app.descendants(matching: .any)["quick-reading-ping"].exists)
        XCTAssertFalse(app.staticTexts["check-completo-verdict"].exists)
        XCTAssertFalse(app.descendants(matching: .any)["quick-reading-map"].exists)
        XCTAssertEqual(app.descendants(matching: .any)["quick-reading-peak"].label, "Maior ping, sem dado")
        XCTAssertTrue(app.buttons["quick-reading-retry"].exists)
    }

    @MainActor
    private func openHistory(count: Int, language: String = "pt-BR", ireland: Bool = false) -> XCUIApplication {
        let app = XCUIApplication.offline()
        app.launchArguments = ["-AppleLanguages", "(\(language))", "-AppleLocale", "pt_BR",
                               "-app_selected_language", language, "-ui-fixture-history-tab",
                               "-ui-fixture-confirmed-region", "-ui-history-count=\(count)"]
        if ireland { app.launchArguments.append("-ui-history-ireland") }
        app.launch()
        return app
    }

    @MainActor
    private func captureHistory(_ app: XCUIApplication, _ name: String) {
        let internalText = NSPredicate(format: "label MATCHES[c] %@", ".*(sa-east-1|eu-west-1|readiness-v|pilot-20|history[.]|details[.]|game_readiness[.]).*")
        XCTAssertFalse(app.staticTexts.matching(internalText).firstMatch.exists)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "history-latest-" + name
        shot.lifetime = .keepAlways
        add(shot)
    }

    @MainActor
    func testModePreferenceSurvivesRelaunchAndTemporaryChoice() throws {
        let app = XCUIApplication.offline()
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
        app.buttons["Completo · até 35 s"].firstMatch.tap()
        XCTAssertTrue((mode.value as? String)?.contains("35 s") == true)
        app.terminate()
        app.launch()
        XCTAssertTrue(mode.waitForExistence(timeout: 8))
        XCTAssertTrue((mode.value as? String)?.contains("20 s") == true)
    }

    @MainActor
    func testHistoryShowsOneMeasurementWithoutDuplicatingIt() {
        let app = openHistory(count: 1)
        let rows = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "history-latest-"))
        XCTAssertTrue(rows.firstMatch.waitForExistence(timeout: 6))
        XCTAssertEqual(rows.count, 1)
        XCTAssertFalse(app.buttons["history-compare"].exists)
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "São Paulo")).firstMatch.exists)
        captureHistory(app, "single")
        rows.firstMatch.tap()
        XCTAssertTrue(app.buttons["measurement-details-back"].waitForExistence(timeout: 4))
        captureHistory(app, "details")
        XCTAssertFalse(app.buttons["deep-check-back"].exists)
    }

    @MainActor
    func testHistoryEvolutionAndPeriod() {
        let app = openHistory(count: 8)
        let compare = app.buttons["history-compare"]
        XCTAssertTrue(compare.waitForExistence(timeout: 6))
        captureHistory(app, "evolution")
        let period = app.buttons["history-period"]
        XCTAssertTrue(period.waitForExistence(timeout: 2))
        period.tap()
        let week = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@", "7 dias")).firstMatch
        XCTAssertTrue(week.waitForExistence(timeout: 3))
        week.tap()
        XCTAssertTrue(compare.waitForExistence(timeout: 3))
        compare.tap()
        XCTAssertTrue(app.staticTexts["history-compare-delta"].waitForExistence(timeout: 3))
        captureHistory(app, "comparison")
        XCTAssertFalse(app.buttons["deep-check-back"].exists)
    }

    @MainActor
    func testHistoryUsesSavedRegionAndLanguage() {
        for (language, city) in [("en", "Ireland"), ("es", "Irlanda")] {
            let app = openHistory(count: 8, language: language, ireland: true)
            XCTAssertTrue(app.buttons["history-compare"].waitForExistence(timeout: 6))
            XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", city)).firstMatch.exists)
            XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "São Paulo")).firstMatch.exists)
            captureHistory(app, language)
            app.terminate()
        }
    }

    @MainActor
    func testResultDetailsKeepInternalCodesHidden() {
        let app = XCUIApplication.offline()
        app.launchArguments = ["-app_selected_language", "pt-BR", "-ui-fixture-deep-standalone", "-ui-fixture-deep-result"]
        app.launch()
        let details = app.buttons["check-completo-details"]
        XCTAssertTrue(details.waitForExistence(timeout: 6))
        details.tap()
        XCTAssertTrue(app.buttons["technical-details-close"].waitForExistence(timeout: 4))
        captureHistory(app, "result-details")
        app.swipeUp()
        captureHistory(app, "findings")
    }

    @MainActor
    func testHistoryEmptyHasNoTrend() {
        let app = openHistory(count: 0)
        XCTAssertTrue(app.staticTexts["Nenhum teste ainda"].waitForExistence(timeout: 6))
        XCTAssertFalse(app.buttons["history-compare"].exists)
        captureHistory(app, "empty")
    }

    @MainActor
    func testGamesCatalogExposesFilterAndSortControls() {
        let app = XCUIApplication.offline()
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
    func testExpandedCatalogSearchAndConfirmation() throws {
        let app = XCUIApplication.offline()
        app.launchArguments = ["-app_selected_language", "pt-BR", "-ui-fixture-confirmed-region",
                               "-ui-fixture-games-tab", "-check_default_mode", "quick"]
        app.launch()
        let search = app.textFields["catalog-search-input"]
        XCTAssertTrue(search.waitForExistence(timeout: 10))
        search.tap()
        search.typeText("Portal 2")
        let game = app.buttons["catalog-game-igdb-72"].firstMatch
        XCTAssertTrue(game.waitForExistence(timeout: 6))
        XCTAssertEqual(app.buttons.matching(identifier: "catalog-game-igdb-72").count, 1)
        XCTAssertTrue(app.staticTexts["PC"].exists)
        let results = XCTAttachment(screenshot: app.screenshot())
        results.name = "expanded-search"
        results.lifetime = .keepAlways
        add(results)
        game.tap()
        let confirm = app.buttons["catalog-confirm-test"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["deep-check-back"].exists)
        app.buttons["catalog-confirm-cancel"].firstMatch.tap()
        XCTAssertTrue(game.waitForExistence(timeout: 4))
        game.tap()
        XCTAssertTrue(confirm.waitForExistence(timeout: 4))
        confirm.tap()
        let measuring = app.buttons["quick-reading-screen"].waitForExistence(timeout: 6)
        let measurement = XCTAttachment(screenshot: app.screenshot())
        measurement.name = "expanded-measurement"
        measurement.lifetime = .keepAlways
        add(measurement)
        XCTAssertTrue(measuring)
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Portal 2 ·")).firstMatch.exists)
        app.terminate()
    }

    @MainActor
    func testCatalogSelectionUsesTheSystemLanguageForEverySupportedLocale() {
        let expectations: [(language: String, locale: String, games: String, start: String, cancel: String)] = [
            ("pt-BR", "pt_BR", "Jogos", "TESTAR AGORA", "Cancelar"),
            ("en", "en_US", "Games", "TEST NOW", "Cancel"),
            ("es", "es_ES", "Juegos", "PROBAR AHORA", "Cancelar")
        ]

        for expectation in expectations {
            let app = XCUIApplication.offline()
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
    func testRecentHistoryOpensDetailsWithoutStartingMeasurement() {
        let app = XCUIApplication.offline()
        app.launchArguments = ["-AppleLanguages", "(pt-BR)", "-AppleLocale", "pt_BR",
                               "-app_selected_language", "system", "-ui-fixture-history-tab",
                               "-ui-fixture-inconclusive-history"]
        app.launch()
        let recent = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "history-latest-")).firstMatch
        XCTAssertTrue(recent.waitForExistence(timeout: 6))
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "history-latest"
        shot.lifetime = .keepAlways
        add(shot)
        recent.tap()
        XCTAssertTrue(app.buttons["measurement-details-back"].waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["deep-check-back"].exists)
    }

    @MainActor
    func testSelectedLanguageOverridesTheSystemLanguage() {
        let app = XCUIApplication.offline()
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
        let app = XCUIApplication.offline()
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
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label ==[c] %@", "Ajustes")).firstMatch.waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["navigation.settings"].exists)

        // Capture screenshot of settings screen for visual verification
        let screenshot = app.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}


final class GamingWelcomeUITests: XCTestCase {
    @MainActor
    func testWelcomeAndSkipStayDismissed() {
        for (language, skip, lastPage) in [("pt-BR", "Pular", 3), ("en", "Skip", 1), ("es", "Omitir", 2)] {
            let app = XCUIApplication.offline()
            let args = ["-ui-fixture-onboarding", "-ui-fixture-confirmed-region", "-app_selected_language", language]
            app.launchArguments = args + ["-ui-fixture-onboarding-reset"]
            app.launch()
            for page in 1...lastPage {
                let skipButton = app.buttons["welcome-skip"]
                XCTAssertTrue(skipButton.waitForExistence(timeout: 6))
                XCTAssertEqual(skipButton.label, skip)
                XCTAssertFalse(app.tabBars.firstMatch.exists)
                XCTAssertFalse(app.otherElements["native-ad-home"].exists)
                if language == "pt-BR" {
                    let text = ["ANTES DA RANKED, TESTE A CONEXÃO.", "QUAL TESTE FAZER?", "ACESSO RÁPIDO"][page - 1]
                    XCTAssertTrue(app.staticTexts[text].waitForExistence(timeout: 4))
                    let capture = XCTAttachment(screenshot: app.screenshot())
                    capture.name = "welcome-\(page)"
                    capture.lifetime = .keepAlways
                    add(capture)
                }
                if page < lastPage { app.buttons["welcome-next"].tap() }
            }
            if lastPage == 3 {
                app.buttons["welcome-back"].tap()
                XCTAssertTrue(app.staticTexts["Rápido · 20 s"].waitForExistence(timeout: 3))
                app.buttons["welcome-next"].tap()
                app.buttons["welcome-done"].tap()
            } else {
                app.buttons["welcome-skip"].tap()
            }
            XCTAssertTrue(app.tabBars.firstMatch.waitForExistence(timeout: 6))
            app.terminate()
            app.launchArguments = args
            app.launch()
            XCTAssertTrue(app.tabBars.firstMatch.waitForExistence(timeout: 6))
            XCTAssertFalse(app.buttons["welcome-skip"].exists)
            app.terminate()
        }
    }
}
