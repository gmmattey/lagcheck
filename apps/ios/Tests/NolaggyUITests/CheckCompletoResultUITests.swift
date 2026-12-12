import XCTest

final class CheckCompletoResultUITests: XCTestCase {

    @MainActor
    func testValidResultScreenInPortuguese() {
        let app = XCUIApplication.offline()
        app.launchArguments += [
            "-AppleLanguages", "(pt-BR)",
            "-AppleLocale", "pt_BR",
            "-app_selected_language", "system",
            "-ui-fixture-deep-standalone",
            "-ui-fixture-deep-result"
        ]
        app.launch()

        // 1. Contexto compacto no topo
        XCTAssertTrue(app.staticTexts["check-completo-context"].waitForExistence(timeout: 3))
        let contextLabel = app.staticTexts["check-completo-context"].label
        XCTAssertTrue(contextLabel.contains("Fortnite"))
        XCTAssertTrue(contextLabel.contains("iPhone"))
        XCTAssertTrue(contextLabel.contains("São Paulo"))

        // 2. Hero de resultado: Veredito semântico protagonista (Decisões 50 e 51)
        XCTAssertTrue(app.staticTexts["check-completo-verdict"].exists)
        let verdictLabel = app.staticTexts["check-completo-verdict"].label
        let validVerdicts = [
            "PRONTO PARA RANKED",
            "CONDIÇÕES INSTÁVEIS",
            "EU EVITARIA RANKED AGORA",
            "— INCONCLUSIVO"
        ]
        XCTAssertTrue(validVerdicts.contains(verdictLabel), "Veredito inesperado: \(verdictLabel)")

        // 3. Telemetria grande (Ping, Jitter, Perda)
        XCTAssertTrue(app.staticTexts["PING"].exists)
        XCTAssertTrue(app.staticTexts["JITTER"].exists)
        XCTAssertTrue(app.staticTexts["PERDA"].exists)

        // 4. O score numérico sai do hero (está na folha técnica secundária)
        XCTAssertFalse(app.staticTexts["check-completo-score"].exists)

        // 5. Ações principais na tela (card e ícones saíram do corpo e vão na sheet "Mandar pro squad")
        let primaryAction = app.buttons["check-completo-primary-action"]
        XCTAssertTrue(primaryAction.exists)

        let sendSquad = app.buttons["check-completo-send-squad"]
        XCTAssertTrue(sendSquad.exists)
        XCTAssertFalse(app.buttons["check-completo-share-preview"].exists)

        XCTAssertTrue(app.buttons["check-completo-details"].exists)

        // A jornada completa mantém uma única affordance de retorno na barra.
        let back = app.buttons["check-completo-back"]
        XCTAssertTrue(back.exists)
        XCTAssertEqual(app.buttons.matching(identifier: "check-completo-back").count, 1)

        // Abre a sheet de compartilhamento e valida card + ícones sociais + exportar PDF
        sendSquad.tap()
        let sharePreview = app.buttons["check-completo-share-preview"]
        XCTAssertTrue(sharePreview.waitForExistence(timeout: 3))
        for network in ["whatsapp", "telegram", "x", "tiktok", "instagram", "discord"] {
            XCTAssertTrue(app.buttons["share-network-\(network)"].exists, network)
        }
        XCTAssertGreaterThan(app.buttons["share-network-whatsapp"].frame.minY, sharePreview.frame.maxY)
        XCTAssertTrue(app.buttons["check-completo-export-pdf"].exists)

        let ready = XCTNSPredicateExpectation(
            predicate: NSPredicate(format: "isEnabled == true"), object: app.buttons["share-network-whatsapp"]
        )
        XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 15), .completed)
        saveScreenshot(named: "check_completo_valid_pt_br")
    }

    @MainActor
    func testValidResultScreenInEnglish() {
        let app = XCUIApplication.offline()
        app.launchArguments += [
            "-AppleLanguages", "(en)",
            "-AppleLocale", "en_US",
            "-app_selected_language", "system",
            "-ui-fixture-deep-standalone",
            "-ui-fixture-deep-result"
        ]
        app.launch()

        // 1. Context header in English
        XCTAssertTrue(app.staticTexts["check-completo-context"].waitForExistence(timeout: 3))

        // 2. Hero: Semantic verdict in English
        XCTAssertTrue(app.staticTexts["check-completo-verdict"].exists)
        let verdictLabel = app.staticTexts["check-completo-verdict"].label
        let validEnglishVerdicts = [
            "READY FOR RANKED",
            "UNSTABLE CONDITIONS",
            "I'D AVOID RANKED RIGHT NOW",
            "— INCONCLUSIVE"
        ]
        XCTAssertTrue(validEnglishVerdicts.contains(verdictLabel), "Unexpected English verdict: \(verdictLabel)")

        // 3. Compact telemetry in English
        XCTAssertTrue(app.staticTexts["PING"].exists)
        XCTAssertTrue(app.staticTexts["JITTER"].exists)
        XCTAssertTrue(app.staticTexts["LOSS"].exists)

        // 4. Primary and secondary actions
        let primaryAction = app.buttons["check-completo-primary-action"]
        XCTAssertTrue(primaryAction.exists)
        XCTAssertTrue(app.buttons["check-completo-details"].exists)

        saveScreenshot(named: "check_completo_valid_en")
    }

    @MainActor
    func testInconclusiveResultScreenHasNoScoreAndOnlyRetestAction() {
        let app = XCUIApplication.offline()
        app.launchArguments += [
            "-AppleLanguages", "(pt-BR)",
            "-AppleLocale", "pt_BR",
            "-app_selected_language", "system",
            "-ui-fixture-deep-standalone",
            "-ui-fixture-deep-inconclusive"
        ]
        app.launch()

        // 1. Inconclusive semantic verdict
        XCTAssertTrue(app.staticTexts["check-completo-verdict"].waitForExistence(timeout: 3))
        XCTAssertEqual(app.staticTexts["check-completo-verdict"].label, "— INCONCLUSIVO")

        // 2. Score must NOT exist
        XCTAssertFalse(app.staticTexts["check-completo-score"].exists)

        // 3. Primary action exists
        let primaryAction = app.buttons["check-completo-primary-action"]
        XCTAssertTrue(primaryAction.exists)

        // 4. Inconclusive state does not offer a details sheet or improvement action.
        XCTAssertFalse(app.buttons["check-completo-details"].exists)
        XCTAssertFalse(app.buttons["check-completo-improve"].exists)

        // Resultado inconclusivo não pode preparar nem oferecer card de compartilhamento.
        XCTAssertFalse(app.buttons["check-completo-discord-share"].exists)
        XCTAssertFalse(app.buttons["check-completo-whatsapp-share"].exists)
        XCTAssertFalse(app.buttons["check-completo-share-preview"].exists)

        saveScreenshot(named: "check_completo_inconclusive_pt_br")
    }

    @MainActor
    func testShareNetworkBarInteractions() {
        let app = XCUIApplication.offline()
        app.launchArguments += [
            "-AppleLanguages", "(pt-BR)",
            "-AppleLocale", "pt_BR",
            "-app_selected_language", "system",
            "-ui-fixture-deep-standalone",
            "-ui-fixture-deep-result"
        ]
        app.launch()

        // Abre a sheet de compartilhamento "Mandar pro squad"
        let sendSquad = app.buttons["check-completo-send-squad"]
        XCTAssertTrue(sendSquad.waitForExistence(timeout: 5))
        sendSquad.tap()

        // Ícones abaixo do card: WhatsApp, Telegram, X, TikTok e Instagram.
        let networks = ["whatsapp", "telegram", "x", "tiktok", "instagram", "discord"]
        for network in networks {
            XCTAssertTrue(app.buttons["share-network-\(network)"].waitForExistence(timeout: 10), network)
        }

        // Card pronto: o toque abre o menu do sistema na hora, sem etapa intermediária.
        let whatsapp = app.buttons["share-network-whatsapp"]
        let enabledExpectation = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: whatsapp)
        XCTAssertEqual(XCTWaiter.wait(for: [enabledExpectation], timeout: 15), .completed)
        whatsapp.tap()
        XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 5))
        saveScreenshot(named: "check_completo_share_card_menu_pt_br")
        // O menu do sistema abre por cima da sheet; o rótulo do botão de fechar varia por versão do iOS.
        let closeLabels = ["Fechar", "Close"]
        if let close = closeLabels.map({ app.buttons[$0].firstMatch }).first(where: { $0.exists }) {
            close.tap()
        } else {
            app.otherElements["ActivityListView"].swipeDown(velocity: .fast)
        }

        // Vídeo: pop-up de progresso com Cancelar; ao cancelar, volta ao resultado.
        let tiktok = app.buttons["share-network-tiktok"]
        // Fechar o menu do sistema pode fechar junto a sheet "Mandar pro squad": reabre se precisar.
        if !tiktok.waitForExistence(timeout: 3) {
            XCTAssertTrue(sendSquad.waitForExistence(timeout: 5))
            sendSquad.tap()
        }
        XCTAssertTrue(tiktok.waitForExistence(timeout: 10))
        tiktok.tap()
        let cancel = app.buttons["share-video-cancel"]
        if cancel.waitForExistence(timeout: 3) {
            saveScreenshot(named: "check_completo_share_video_progress_pt_br")
            cancel.tap()
            XCTAssertTrue(app.staticTexts["check-completo-verdict"].waitForExistence(timeout: 10))
        } else {
            // Geração rápida: o menu do sistema já abriu com o vídeo.
            XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 10))
        }
    }

    @MainActor
    private func saveScreenshot(named name: String) {
        let screenshot = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
