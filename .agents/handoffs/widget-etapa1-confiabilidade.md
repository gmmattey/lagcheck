# Handoff — Widget Etapa 1: confiabilidade, catálogo remoto e expiração 4 h

**Status:** Ready for sign-off
**Tipo:** Delivery
**Trilha:** Standard
**Architecture review:** sim — critério que disparou: alteração em contrato/persistência do snapshot de widget (`WidgetTelemetrySnapshot`, `SharedAppGroupStore`, `WidgetArtworkSnapshotWriter`, `WidgetSnapshotStore`) e integração com cache do catálogo remoto nos dois apps (iOS e Android).

## Objetivo

Garantir que o widget atual no iOS e no Android exiba qualquer teste conclusivo válido (incluindo jogos do catálogo remoto e Teste Geral), expire pontualmente após 4 horas, preserve o contexto real de plataforma/vínculo, execute o toque corretamente no Android e adote o termo "Teste" no widget (Decisões 188 e 189).

## Escopo

- **Dentro:**
  - **iOS + Android:** remover dependência obrigatória de lista fixa de artes embutidas para salvar/renderizar snapshot válido; usar miniatura leve de capa já em cache quando disponível ou fallback neutro da marca sem descartar o resultado.
  - **iOS + Android:** expiração pontual às 4 h (timeline com entrada futura de expiração em `capturedAt + 4 h` no iOS; atualização/expiração local agendada sem rede no Android) e distinção/tratamento honesto de estado vencido/sem teste recente.
  - **iOS:** gravar `platform` e `declaredExternalLink` reais em `DeepCheckFeatureView`; adicionar telemetria consentida de abertura pelo widget (`LagCheckWidget` -> app).
  - **Android:** toque no widget vazio/expirado inicia o teste (paridade com iOS); `startCheckFromWidget` passa a aceitar Teste Geral e aguardar carga do catálogo com segurança; garantir downscale/tamanho seguro de bitmap para `RemoteViews`; decidir/alinhar gravação no Teste Rápido vs Teste Completo mantendo integridade do veredito.
  - **Copy do widget:** trocar "Check" por "Teste" nas strings do widget (pt-BR, en, es conforme aplicável — mantendo `Check` -> `Teste` em pt-BR e consistência nos demais idiomas sem quebrar IDs técnicos).
  - Testes unitários de contrato/store/timeline/intent nas duas plataformas.
- **Fora:**
  - Redesign visual, novos tamanhos (`systemMedium`, `systemLarge`, Jetpack Glance `2×1`/`4×1`/`4×2`/`4×3`/`4×4`), fontes empacotadas no widget e pílula `↻ Testar` (ficam na **Etapa 2**).
  - Troca global de "Check" por "Teste" no restante das telas do app e docs de voz (fica em entrega própria da **Decisão 188** após a Etapa 1/2 conforme fila WIP = 1).
  - Live Activity, Dynamic Island, StandBy, `.systemExtraLarge`.

## Critérios de aceite

- [x] Jogo novo do catálogo remoto (sem arte embutida) e Teste Geral salvam e exibem veredito + ping reais no widget no iOS e no Android, sem apagar o snapshot *(código + testes unitários; visual em aparelho físico pendente)*.
- [x] Resultado com idade `>= 4 h` deixa de exibir ping/veredito automaticamente às 4 h, mesmo sem abrir o app *(timeline 2 entradas / `AlarmManager.RTC` + `loadState()` em código e testes unitários; transição temporal em aparelho físico pendente)*.
- [x] Resultado inconclusivo (incluindo `POOR_QUALITY` e erro de medição) limpa o snapshot atual (nunca reaproveita leitura antiga).
- [x] iOS preserva `platform` e `declaredExternalLink` no Teste Completo e registra abertura originada do widget na telemetria *(conferência de DebugView em aparelho físico pendente)*.
- [x] Android vazio/expirado dispara medição ao tocar; Teste Geral via widget funciona; imagens enviadas ao `RemoteViews` são dimensionadas com segurança (`<= 360×225` `RGB_565` / `<= 200 KB`).
- [x] Copy do widget em PT-BR usa "Teste" no lugar de "Check" (sem alterar `Lagcheck` nem IDs técnicos/deep links).
- [x] Suítes unitárias e builds iOS (`NolaggyUnitTests` + build `Nolaggy`/`LagCheckWidget`) e Android (`testProductionDebugUnitTest` + `assembleProductionDebug`) passam sem regressão.

## Responsáveis

| Agente | Papel nesta demanda | Modelo / esforço | Motivo |
|---|---|---|---|
| Lucas | Escopo, Handoff, coordenação e sign-off | Padrão (Médio) | Governança da entrega (Etapa 1) |
| Camillo | Design doc e implementação iOS + Android + testes | Pesado (Alto) | Toca persistência, ciclo de vida de WidgetKit/AppWidget, deep links e catálogo remoto |
| Mateus | Revisão independente do design doc e conferência de aderência do diff | Pesado (Alto) | Architecture review obrigatória por contrato e persistência multi-plataforma |
| Renan | Auditoria independente e prova de comportamento (happy path + erro + 4h + troca de rede) | Padrão (Médio) | Garantir zero falso positivo/negativo e honestidade de expiração |

## Riscos e rollback

- **Riscos:**
  - `RemoteViews` no Android estourar limite de IPC se miniatura não tiver teto estrito de dimensões/bytes.
  - WidgetKit `UserDefaults` no App Group com imagem grande ou falha de decoding em snapshots legados.
  - Corrida entre deep link do widget e carregamento assíncrono do catálogo remoto no cold start.
  - Alterar string do widget quebrar testes unitários/UI existentes que esperavam "Check".
- **Rollback:**
  - Reverter os commits isolados desta entrega restaura `WidgetArtworkSnapshotWriter`, `LagCheckWidget`, `WidgetSnapshotStore` e `LagCheckWidgetProvider` ao comportamento anterior sem migração destrutiva de banco (snapshots antigos/incompatíveis caem graciosamente no estado neutro).

## Evidências exigidas

- [x] Design doc aprovado pelo **Mateus** (`APPROVED WITH CONDITIONS`, todas as 6 condições incorporadas).
- [x] Diff revisado pelo **Camillo** + testes unitários e builds iOS e Android executados e verdes após última edição.
- [x] Relatório do **Renan** (Rodada 2: `PASS` em código, testes unitários e builds; `NOT VERIFIED` para renderização visual, expiração 4 h ao vivo, toque ponta-a-ponta e DebugView em aparelho físico).
- [x] Conferência de aderência (`MATCHES PLAN`) pelo **Mateus** após a Rodada 1.

## Registro

### Lucas (20/12/2026)
- Handoff aberto após aprovação do Luiz para executar a Etapa 1 separada do redesign (Decisões 188 e 189).
- Acionando Camillo para redigir o design doc curto antes de qualquer alteração de código.

### Design Doc (Camillo)

#### 1. Problema e objetivo
Hoje os widgets de iOS e Android descartam resultados conclusivos válidos sempre que o jogo não está na lista fixa de artes embutidas (quebrando jogos novos do catálogo remoto da Decisão 177 e o Teste Geral `generic-gaming`), podem exibir latência e veredito vencidos após 4 h se o SO adiar o refresh, e carregam inconsistências de fluxo (iOS grava `platform: .iphone` e `declaredExternalLink: nil` fixos em `DeepCheckFeatureView` além de ignorar `lagcheck://check?game=generic-gaming`; Android envia drawables de até ~2,8 MB para `RemoteViews`, abre só a Home ao tocar no widget vazio/expirado, descarta `generic-gaming` e pode travar esperando `games` se o catálogo falhar). O objetivo desta Etapa 1 é tornar o widget existente confiável nos dois apps — exibindo qualquer Teste Completo conclusivo (com miniatura leve já em cache ou placa neutra), expirando pontualmente às 4 h sem rede, preservando contexto real + analytics de abertura pelo widget, corrigindo o acionamento no Android e adotando o termo "Teste" — sem redesign estrutural nem novos tamanhos (Etapa 2).

#### 2. Contratos, miniatura leve em cache e fallback neutro
- **iOS (`WidgetTelemetrySnapshot`, `SharedAppGroupStore`, `WidgetArtworkSnapshotWriter`, `LagCheckWidget`):**
  - **Contrato compatível:** `WidgetTelemetrySnapshot` (já compatível com campos opcionais `platformRawValue` e `declaredExternalLinkRawValue`) não exige novos campos obrigatórios; adiciona-se apenas `static let ttlSeconds: TimeInterval = 14_400`.
  - **Miniatura fora do `UserDefaults`:** `SharedAppGroupStore` passa a gravar a miniatura JPEG no container do App Group (`containerURL(forSecurityApplicationGroupIdentifier: "group.com.lagcheck.app")?.appendingPathComponent("widget-artwork.jpg")`), com fallback para `userDefaults` apenas quando `containerURL` for `nil` (ex.: testes unitários sem entitlement). Ao gravar/limpar via arquivo, remove a chave legada `lagcheck.shared.telemetry.artwork` do `UserDefaults`. Teto estrito reduzido para **`maximumArtworkBytes = 200_000` (200 KB)** e dimensões máximas **480×300 px** (JPEG qualidade `0.72`, downscale direto dos bytes via `CGImageSourceCreateThumbnailAtIndex` + crop aspect-fill, evitando decodificar bitmap 4K inteiro).
  - **Origem sem rede:** `WidgetArtworkSnapshotWriter.saveArtwork(forGameID:candidates:)` recebe `igdbArtworkCandidates` já disponíveis na tela de medição e consulta exclusivamente disco local, nesta ordem: (1) novo método cache-only em `CascadingCatalogArtworkLoader.cachedImageData(candidates:)` (`Caches/lagcheck-artwork-igdb/<sha256>`, sem `URLSession`), (2) bundle local `GameArtworkAssetResolver.assetName(for:)`, (3) `nil` (remove arquivo de miniatura). **Nunca** executa download no app durante gravação do widget e **nunca** no processo da extensão.
  - **Desacoplamento e fallback neutro:** `DeepCheckFeatureView.swift` (~1200) e `QuickCheckOrchestration.swift` (~162) deixam de condicionar `saveLatestSnapshot(widgetSnapshot)` ao retorno booleano de `saveArtwork`. O snapshot é sempre salvo quando `verdict != .inconclusive` e `p50 > 0`. Em `LagCheckWidgetEntry`, `isValidAndFresh` valida apenas `snapshot != nil`, `snapshot.verdict != .inconclusive`, `snapshot.rttMedianMs > 0` e `snapshot.isFresh(referenceDate: date)` (sem exigir `artworkData != nil`). Em `LagCheckWidgetEntryView`, `validSnapshotView(snapshot:artwork:)` aceita `UIImage?`: quando `nil`, renderiza fundo sólido `NLColor.deep` / painel neutro (sem `UIImage` quebrado), preservando jogo, região, ping e veredito completos.
- **Android (`WidgetSnapshotStore`, `RemoteArtworkRepository`, `LagCheckWidgetProvider`):**
  - **Contrato compatível:** `WidgetSnapshotState` passa a ter `artworkDrawableName: String?` e `artworkPath: String?` opcionais. `WidgetSnapshotStore.loadState(now)` lê `SharedPreferences("lagcheck_widget_snapshot")` mantendo compatibilidade com snapshots gravados antes desta mudança (onde só existia `artwork` e não havia `artwork_path`).
  - **Miniatura segura para `RemoteViews`:** em `WidgetSnapshotStore.save(game, item, regionLabel)`: se `item.pingMs == null || item.pingMs <= 0 || item.verdict == INCONCLUSIVE`, chama `clear()`. Caso contrário, tenta gerar miniatura JPEG em `File(context.filesDir, "widget/latest_artwork.jpg")` com teto **480×300 px** e **`<= 200_000` bytes** (decodificando com `inJustDecodeBounds` + `inSampleSize`, escala center-crop e compressão JPEG; se exceder 200 KB, reduz qualidade antes de gravar) a partir de: (1) cache já em disco via novo helper sem rede `RemoteArtworkRepository.cachedFileIfPresent(context, GameCover.url(game), game.artworkRevision)` (`cacheDir/remote-artwork/<sha256>`), ou (2) recurso `drawableResName` no APK (que hoje chega a 2,8 MB em `res/drawable/game_borderlands_3.png`), **nunca** passando `setImageViewResource` do drawable bruto para `RemoteViews`. Se não existir nem cache nem drawable (`generic-gaming` ou jogo remoto ainda não cacheado), remove `latest_artwork.jpg`, grava `artwork_path = null` e **mantém o snapshot válido**.
  - **Fallback neutro no `buildViews`:** quando `artworkPath` existe e decodifica um `Bitmap` dentro do teto, aplica `views.setImageViewBitmap(R.id.widget_artwork, bitmap)` + `View.VISIBLE`; caso contrário (inclusive snapshot legado cujo `drawableResName` não esteja presente ou exceda o teto), oculta `R.id.widget_artwork` (`View.GONE`) sobre o fundo `#0B0D10` do `widget_lagcheck.xml` e mantém jogo, região, ping e veredito reais (removendo `neutralizedForMissingArtwork`).

#### 3. Expiração pontual às 4 h (sem acordar rede)
- **iOS (`LagCheckTimelineProvider`):**
  - Em `getTimeline(in:completion:)`, quando existe `snapshot` válido e `snapshot.isFresh(referenceDate: now)`: gera **2 entradas** na timeline — `(date: now, snapshot: snapshot, artworkData: artwork)` e `(date: expiresAt, snapshot: snapshot, artworkData: nil)` onde `expiresAt = snapshot.capturedAt.addingTimeInterval(WidgetTelemetrySnapshot.ttlSeconds)` — com política `.never` (novos testes disparam `WidgetCenter.shared.reloadTimelines(ofKind: "LagCheckWidget")`). Quando já estiver expirado na leitura inicial (`snapshot != nil && !snapshot.isFresh(referenceDate: now)`), emite 1 entrada expirada com `.never`; quando não há snapshot (`nil`), emite 1 entrada vazia com `.never`.
  - Em `isValidAndFresh`, como `snapshot.isFresh(referenceDate:)` compara `referenceDate.timeIntervalSince(capturedAt) < 14_400`, no instante exato `expiresAt` (`14_400 s`) `isValidAndFresh` passa para `false` determinística e pontualmente sem acordar rede nem depender de refresh a cada 30 min. A view neutra distingue estado expirado (`snapshot != nil && !snapshot.isFresh(...)` -> título/a11y `"TESTE EXPIRADO"`) de estado vazio (`snapshot == nil` -> `"SEM TESTE RECENTE"`).
  - **Android (`WidgetExpiryScheduler` + `WidgetExpiryReceiver` + `LagCheckWidgetProvider`):**
    - **Escolha técnica — `AlarmManager` local (`RTC` + `setAndAllowWhileIdle`) em vez de `WorkManager` ou alarme exato:** `WorkManager` não é dependência atual do módulo `:app` (adicioná-lo aumentaria APK/startup sem ganho para um único disparo local offline) e `setExact*` exige `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` (permissão invasiva desde Android 12/14). Já o app usa `AlarmManager.setAndAllowWhileIdle` em `PreMatchReminder.kt`. Usando **`AlarmManager.RTC`** (sem `_WAKEUP`) com `setAndAllowWhileIdle(AlarmManager.RTC, capturedAt + FOUR_HOURS, pendingIntent)`, o Android não acorda o aparelho nem abre rede enquanto a tela está desligada e dispara o `WidgetExpiryReceiver` (`exported = false`) assim que o aparelho sai de idle / usuário desbloqueia a tela após as 4 h (ou na janela de manutenção), chamando apenas `LagCheckWidgetProvider.refresh(context)`. **Pós-reboot:** sem precisar de `RECEIVE_BOOT_COMPLETED`, o launcher dispara `APPWIDGET_UPDATE` e `lagcheck_widget_info.xml` mantém `updatePeriodMillis="1800000"`; em `buildViews`, se o snapshot ainda for `Fresh`, o alarme é rearmado automaticamente.
    - Em `WidgetSnapshotStore`: `loadState(now)` usa intervalo estrito `0 until FOUR_HOURS` (hoje `0..FOUR_HOURS` aceitava o milissegundo exato de 4 h) e retorna um estado selado `Fresh(state)`, `Expired` (`capturedAt > 0` fora da janela) ou `Empty` (`capturedAt <= 0` / limpo por inconclusivo). `save(...)` agenda `capturedAt + FOUR_HOURS`; `clear()` e o ramo `Expired`/`Empty` no `buildViews` cancelam o alarme pendente. `buildViews` distingue `Expired` (`R.string.widget_test_expired`) de `Empty` (`R.string.widget_no_recent_check`), sempre com ping `"—"` e sem exibir métrica vencida.

#### 4. Contexto, deep link, analytics e paridade de fluxos
- **iOS — contexto real em `DeepCheckFeatureView.swift`:** na gravação de `WidgetTelemetrySnapshot` (~1196-1197), substituir `platform: .iphone` e `declaredExternalLink: nil` por `platform: activeContext.context.platform` e `declaredExternalLink: activeContext.context.declaredExternalLink`.
- **iOS — `generic-gaming` via deep link do widget:** `availableGames` contém apenas jogos do catálogo remoto, nunca `generic-gaming`. Em `QuickCheckFeatureView.handleIncomingURL` (`.quickCheck`), tratar `gameID == GameContext.genericGamingID` chamando `startGeneralGamingCheckDirectly(platform:declaredExternalLink:)` (ou resolvendo `CatalogMeasurementJourney.genericGamingGame` com a plataforma/vínculo do link), para que o toque no widget após Teste Geral não caia no fallback silencioso da Home.
- **iOS — analytics de abertura pelo widget sem poluir outros deep links:** em `LagCheckWidget.destinationURL`, anexar `URLQueryItem(name: "source", value: "widget")` em ambas as URLs (`lagcheck://quicktest?source=widget` e `lagcheck://check?game=...&source=widget`). Em `DeepLinkParser`, preservar a assinatura de `AppDeepLink.quickCheck(gameID:platform:declaredExternalLink:)` (mantendo 100% de compatibilidade com `DeepLinkParserTests` e links de Spotlight/web) e expor `DeepLinkParser.isWidgetSource(url:) -> Bool`. Em `AnalyticsEvent` + `FirebaseAnalyticsTracker` (espelhando `ProductAnalytics.kt` do Android; `CloudflareWorkerAnalyticsTracker` ignora eventos locais em `default`), adicionar `.widgetOpened` (`widget_opened`) e `.widgetCheckStarted(gameID:platform:)` (`widget_check_started`), disparados exclusivamente quando `isWidgetSource(url)` for verdadeiro em `handleIncomingURL`.
- **Android — toque no widget vazio/expirado + `startCheckFromWidget`:**
  - `MainActivity.consumeWidgetCheck(intent)` verifica `intent.action == "com.lagcheck.app.WIDGET_CHECK"`, registra `viewModel.onWidgetOpened()` e: se houver `EXTRA_WIDGET_GAME_ID` e `EXTRA_WIDGET_PLATFORM`, chama `viewModel.startCheckFromWidget(...)`; se não houver (widget vazio ou expirado), chama `viewModel.startDefaultCheckFromWidget()`, alinhando com `lagcheck://quicktest` do iOS (`startDefaultCheckFromWidget` aguarda breve resolução do catálogo em cache/rede com timeout limitado e inicia o teste padrão no jogo selecionado ou `OfficialGameCatalog.genericGaming`).
  - Em `MainViewModel.startCheckFromWidget(gameId, platform, declaredExternalLink)`:
    1. Trata `PlatformLabels.isGenericGameId(gameId)` diretamente via `OfficialGameCatalog.genericGaming` sem exigir presença em `games.value` e sem barrar `platform` (console/PC/Mobile são válidos para Teste Geral, como já ocorre em `startCheck`).
    2. Substitui `games.filter { it.isNotEmpty() }.first()` (que trava indefinidamente se o catálogo falhar ou estiver offline) por observação com timeout (`withTimeoutOrNull(5_000)` combinando `_games` e `_catalogFailed` / `currentCatalog()`): se o catálogo falhar ou expirar sem dados, registra `CheckSetupInconclusive(..., "catalog_unavailable")` e leva para `Screen.Home` / estado de erro sem travar; se o catálogo carregar e `gameId` não existir mais, aborta sem substituir silenciosamente por outro jogo e limpa o snapshot órfão (`WidgetSnapshotStore.clear()`).
    3. Quando resolve o jogo com sucesso, registra `WidgetCheckStarted` e inicia o teste.
- **Decisão explícita — Teste Rápido vs Teste Completo (fechada na Condição #6):** nos dois apps, `CheckMode.QUICK` (leitura rápida de 20 s, Decisão 168) executa apenas UDP em repouso e **não gera `GameReadinessVerdict` nem entra no histórico**. Pela regra de integridade (Decisões 75 e 189 — nunca inventar veredito), **apenas `CheckMode.COMPLETE` grava/atualiza o snapshot do widget** (e se o Teste Completo der inconclusivo, limpa o snapshot). Toque em **widget populado** (`lagcheck://check` / `startCheckFromWidget`) dispara sempre **`CheckMode.COMPLETE`** nos dois apps; toque em **widget vazio/expirado** (`lagcheck://quicktest` / `startDefaultCheckFromWidget`) respeita `preferredMode` (iOS) / `defaultCheckMode` (Android). Todo toque originado do widget dispara `widget_opened` e, ao resolver jogo/modo e iniciar a medição, dispara `widget_check_started` (`game_id`, `game_platform` normalizado) nos dois apps.

#### 5. Copy "Teste" no widget (Decisão 188)
Preserva **"Lagcheck"** e todos os identificadores (`widget_no_recent_check`, `lagcheck://check`, `LagCheckWidget`, `com.lagcheck.app.WIDGET_CHECK`, chaves de analytics):
- **iOS (`apps/ios/Sources/LagCheckWidget/{pt-BR,en,es}.lproj/Localizable.strings`):**
  - `pt-BR`: `"widget.empty.check"` `"CHECK"` → `"TESTE"`; `"widget.empty.title"` `"SEM CHECK RECENTE"` → `"SEM TESTE RECENTE"`; `"widget.empty.inline"` `"Lagcheck: sem check recente · Toque para medir"` → `"Lagcheck: sem teste recente · Toque para medir"`; `"widget.empty.open_app"` `"Sem check recente. Abra o app para medir."` → `"Sem teste recente. Abra o app para medir."`; `"widget.a11y.empty"` `"Lagcheck. Sem check recente. Abra o app para medir a rota."` → `"Lagcheck. Sem teste recente. Abra o app para medir a rota."`. Novas chaves de expirado: `widget.expired.title` (`"TESTE EXPIRADO"`), `widget.expired.inline` (`"Lagcheck: teste expirado · Toque para medir"`), `widget.expired.open_app` (`"Teste expirado. Abra o app para medir."`), `widget.a11y.expired` (`"Lagcheck. Teste expirado. Abra o app para medir a rota."`).
  - `en`: `"widget.empty.check"` → `"TEST"`; `"widget.empty.title"` → `"NO RECENT TEST"`; `"widget.empty.inline"` → `"Lagcheck: no recent test · Tap to measure"`; `"widget.empty.open_app"` → `"No recent test. Open the app to measure."`; `"widget.a11y.empty"` → `"Lagcheck. No recent test. Open the app to measure the route."`. Novas chaves `widget.expired.*` (`"TEST EXPIRED"`, etc.).
  - `es`: `"widget.empty.check"` → `"TEST"`; `"widget.empty.title"` → `"SIN TEST RECIENTE"`; `"widget.empty.inline"` → `"Lagcheck: sin test reciente · Toca para medir"`; `"widget.empty.open_app"` → `"Sin test reciente. Abre la app para medir."`; `"widget.a11y.empty"` → `"Lagcheck. Sin test reciente. Abre la app para medir la ruta."`. Novas chaves `widget.expired.*` (`"TEST EXPIRADO"`, etc.).
- **Android (`apps/android/app/src/main/res/values*/widget_strings.xml`):**
  - `values/widget_strings.xml`: `widget_no_recent_check` `"SEM CHECK RECENTE"` → `"SEM TESTE RECENTE"`; adicionar `widget_test_expired` = `"TESTE EXPIRADO"`.
  - `values-en/widget_strings.xml`: `widget_no_recent_check` `"NO RECENT CHECK"` → `"NO RECENT TEST"`; adicionar `widget_test_expired` = `"TEST EXPIRED"`.
  - `values-es/widget_strings.xml`: `widget_no_recent_check` `"SIN CHECK RECIENTE"` → `"SIN TEST RECIENTE"`; adicionar `widget_test_expired` = `"TEST EXPIRADO"`.

#### 6. Modos de falha, compatibilidade, validação e fora de escopo
- **Modos de falha cobertos:** imagem corrompida/truncada no cache → ignorada e cai na placa neutra sem apagar o snapshot; App Group container ausente em testes unitários → fallback controlado em `SharedAppGroupStore`; processo morto após alarme Android ou app não aberto há >4 h → `buildViews` e timeline exibem estado expirado sem rede; jogo remoto removido do catálogo após snapshot → deep link no iOS e `startCheckFromWidget` no Android abortam medição sem substituir por outro jogo; cold start offline → timeout em `startCheckFromWidget` sem deadlock.
- **Compatibilidade e rollback:** nenhuma migração destrutiva de banco/histórico. Snapshots legados do iOS (`UserDefaults`) e do Android (`SharedPreferences` sem `artwork_path`) continuam decodificáveis; se revertido o commit, snapshots sem `artwork` voltam ao estado neutro com segurança.
- **Validação exigida antes de passar ao Renan:**
  - **iOS:** testes unitários novos em `NolaggyUnitTests` cobrindo `SharedAppGroupStore` (snapshot sem artwork, teto 200 KB, migração/limpeza da chave legada), `LagCheckTimelineProvider` (2 entradas com expiração em `capturedAt + 4 h` e `isValidAndFresh` no limite exato), `DeepLinkParser.isWidgetSource` + `generic-gaming` e serialização de contexto não-iPhone (`ps`/`pc` + `ethernet`); build limpo de `Nolaggy` + `LagCheckWidget`.
  - **Android:** testes unitários JVM/Robolectric ou Robo-free em `:app:testProductionDebugUnitTest` cobrindo `WidgetSnapshotStore` (jogo remoto sem drawable, `generic-gaming`, snapshot legado, expiração `>= 4 h` estrita, inconclusivo limpando, downscale <= 200 KB / 360×225), resolução em `startCheckFromWidget` (`generic-gaming`, timeout de catálogo) e `assembleProductionDebug`.
- **Fora desta Etapa 1 (Etapa 2 / entregas futuras):** redesign visual Dark Competitive UI, novos tamanhos (`systemMedium`, `systemLarge`, Jetpack Glance `2×1`/`4×1`/`4×2`/`4×3`/`4×4`), fontes empacotadas no widget, pílula `↻ Testar`, troca global de "Check" → "Teste" nas demais telas do app e Live Activity / Dynamic Island / StandBy.

### Architecture Review (Mateus — `APPROVED WITH CONDITIONS`)
Veredito: **`APPROVED WITH CONDITIONS`**. O código pode avançar incorporando estas 6 condições obrigatórias (a serem conferidas no `MATCHES PLAN`):
1. **iOS `DeepCheckFeatureView.swift`:** limpar `SharedAppGroupStore.shared.clearSnapshot()` + `refreshWidget()` também nos ramos inconclusivos das linhas `1241` (`case .completed:` sem resultado) e `1254` (`poorSampleQuality`).
2. **iOS expiração 4 h sem erro de `Double`:** corrigir `WidgetTelemetrySnapshot.isFresh` para `(0..<ttlSeconds).contains(elapsed)` e garantir que a 2ª entrada da timeline em `LagCheckTimelineProvider` entre determinística e pontualmente no estado expirado mesmo com arredondamento IEEE 754 e `policy: .never` (ex.: flag explícita `isExpired: true` na entry ou `+0.001` além da validação `0..<ttlSeconds`).
3. **iOS `SharedAppGroupStore` & `WidgetArtworkSnapshotWriter`:** aceitar `containerURL` injetável para testes; tornar `cachedImageData` (ignorando TTL de 24h em disco) e `saveArtwork` `async` usando `CascadingCatalogArtworkLoader.shared`; corrigir crop de capas 3:4 (`maxPixelSize` suficiente para aspect-fill sem upscale) + loop de qualidade JPEG até `<= 200_000` bytes; fazer fallback de leitura na chave legada do `UserDefaults` enquanto existir; omitir a miniatura em `.accessoryRectangular` quando `artwork == nil`.
4. **Android threading & IPC `RemoteViews`:** mover `WidgetSnapshotStore.save(...)` e `clear()` para `Dispatchers.IO` no `MainViewModel`; validar `inJustDecodeBounds` em `LagCheckWidgetProvider.buildViews` e usar `Bitmap.Config.RGB_565` (e/ou teto menor como `360×225`) para manter o `Bitmap` descomprimido no Binder bem abaixo do limite de IPC mesmo com múltiplos widgets.
5. **Android `consumeWidgetCheck` + corrida/reboot + sessão ativa:** guarda `intent.action == "com.lagcheck.app.WIDGET_CHECK"` antes de `startDefaultCheckFromWidget()`; tratar sessão ativa interrompida pelo widget com evento terminal de analytics (Decisão 182) nos dois apps; evitar limpar snapshot válido por corrida entre `HistoryRepository` e `pinnedGameIds()`; reagendar alarme em `buildViews` quando `Fresh` e documentar fallback pós-reboot via `APPWIDGET_UPDATE` + `updatePeriodMillis`.
6. **Paridade `QUICK` vs `COMPLETE` e schema GA4 (alinhamento fechado pelo Lucas):**
   - Widget **populado** (`lagcheck://check` / `startCheckFromWidget`) dispara sempre **`COMPLETE`** nos dois apps (para atualizar o próprio veredito do widget).
   - Widget **vazio/expirado** (`lagcheck://quicktest` / `startDefaultCheckFromWidget`) respeita `preferredMode` (iOS) / `defaultCheckMode` (Android).
   - Todo toque vindo do widget dispara `widget_opened`; após resolver jogo/modo e iniciar a medição, dispara `widget_check_started` com `game_id` e `game_platform` normalizado nos dois apps (incluindo toque em widget vazio/expirado quando o teste inicia).

### Implementação (Camillo)

#### O que foi implementado e atendimento às 6 condições do Mateus
- **iOS:**
  - `WidgetTelemetrySnapshot.swift`: adicionado `ttlSeconds = 14_400`, `isFresh` corrigido para intervalo semi-aberto `(0..<ttlSeconds)` (Condição #2) e criado `WidgetTimelineEntryModel` puro com `isValidAndFresh`, `isExpired`, `destinationURL` (`source=widget`) e `timelineEntries(...)` emitindo 2 entradas (`now` + `capturedAt + 4h` com `isExplicitlyExpired: true`, Condição #2).
  - `SharedAppGroupStore.swift`: `containerURL` injetável em `init` para testes; miniatura persistida em arquivo `widget-artwork.jpg` no App Group com teto `200_000` bytes (fallback de escrita só quando `containerURL == nil` e fallback de leitura na chave legada do `UserDefaults`, removendo a chave legada ao atualizar/limpar, Condição #3).
  - `CascadingCatalogArtworkLoader.swift` + `WidgetArtworkSnapshotWriter.swift`: `cachedImageData(candidates:)` lê exclusivamente disco local ignorando TTL de 24 h e sem `URLSession`; `WidgetArtworkSnapshotWriter.saveArtwork` virou `async`, calcula `maxPixelSize` suficiente para aspect-fill de capas 3:4 sem upscale e comprime JPEG em loop `[0.72, 0.56, 0.40, 0.28]` até `<= 200_000` bytes (Condição #3).
  - `DeepCheckFeatureView.swift` + `QuickCheckOrchestration.swift`: gravam `WidgetTelemetrySnapshot` sempre que o Teste Completo for conclusivo (mesmo sem arte), usando `activeContext.context.platform` e `declaredExternalLink` reais; limpam o snapshot nos dois ramos inconclusivos extra (`case .completed:` sem resultado e `case .cancelled(_, .poorSampleQuality)` — Condição #1); e `onDisappear` fecha tentativa ativa com `lagcheck_cancelled` (`reason: "interrupted"`) cancelando `coordinator`/`quickReadingCoordinator` (Condição #5).
  - `DeepLinkParser.swift` + `AnalyticsEvent.swift` + `FirebaseAnalyticsTracker.swift` + `QuickCheckFeatureView.swift` + `HomeFeatureView.swift`: `DeepLinkParser.isWidgetSource(url:)` preserva `AppDeepLink.quickCheck`; `.widgetOpened` e `.widgetCheckStarted` mapeados em `FirebaseAnalyticsTracker` com `game_platform` normalizado; `handleIncomingURL` trata `generic-gaming`, dispensa `deepCheckDestination` anterior se ativo, força `.complete` em widget populado e respeita `preferredMode` no vazio/expirado (`startLagCheckFromCTA(fromWidget:)`, Condição #6).
  - `LagCheckWidget.swift` + `Localizable.strings` (`pt-BR`, `en`, `es`): timeline usa `WidgetTimelineEntryModel.timelineEntries` + `policy: .never`; `.accessoryRectangular` omite miniatura quando `artwork == nil` e `.systemSmall` exibe fundo escuro neutro (Condição #3); strings atualizadas para `"TESTE"` / `"TEST"` e adicionadas chaves `widget.expired.*`.
- **Android:**
  - `RemoteArtworkRepository.kt`: adicionado `cachedFileIfPresent` (leitura apenas em disco, sem rede e ignorando TTL de 24 h).
  - `WidgetSnapshotStore.kt`: extraído `WidgetSnapshotEvaluator` (intervalo estrito `0 until FOUR_HOURS`, `Fresh`/`Expired`/`Empty`, aceitando ausência de arte e snapshots legados); miniatura materializada em `filesDir/widget/latest_artwork.jpg` com teto `360×225` px (`RGB_565`) e `<= 200_000` bytes a partir de cache remoto ou downsample do drawable local.
  - `WidgetExpiryScheduler.kt` + `WidgetExpiryReceiver.kt` + `AndroidManifest.xml`: alarme local `AlarmManager.RTC` + `setAndAllowWhileIdle` em `capturedAt + 4h` sem `SCHEDULE_EXACT_ALARM` e sem acordar rede; `WidgetExpiryReceiver` (`exported="false"`) chama `LagCheckWidgetProvider.refresh(context)`.
  - `LagCheckWidgetProvider.kt`: `buildViews` distingue `Empty`, `Expired` (`widget_test_expired`) e `Fresh` (rearmando o alarme pós-reboot/`APPWIDGET_UPDATE`, validando `inJustDecodeBounds <= 480 px` e decodificando `RGB_565`, ou ocultando `widget_artwork` com `View.GONE` sem apagar snapshot válido — Condições #4 e #5).
  - `MainActivity.kt` + `WidgetLaunchResolver.kt` + `MainViewModel.kt`: `consumeWidgetCheck` protegido por `intent.action == "com.lagcheck.app.WIDGET_CHECK"` (Condição #5); toque vazio/expirado chama `startDefaultCheckFromWidget()` respeitando `defaultCheckMode` e disparando `WidgetCheckStarted`; toque populado resolve `generic-gaming` e jogos remotos em `COMPLETE`, espera catálogo com timeout de `5 s` (`withTimeoutOrNull`), inclui `WidgetSnapshotStore.currentGameId()` em `pinnedGameIds()`, fecha sessão ativa com `trackCancellation("interrupted")` antes de `cancelActiveSession()`, e executa `WidgetSnapshotStore.save`/`clear` em `Dispatchers.IO` (Condições #4, #5 e #6).
  - `values*/widget_strings.xml`: `"SEM TESTE RECENTE"` / `"NO RECENT TEST"` / `"SIN TEST RECIENTE"` + `widget_test_expired`.

#### Arquivos tocados
- **iOS:**
  - `apps/ios/Sources/NolaggyDomain/WidgetTelemetrySnapshot.swift`
  - `apps/ios/Sources/NolaggyDomain/DeepLinkParser.swift`
  - `apps/ios/Sources/NolaggyApplication/Analytics/AnalyticsEvent.swift`
  - `apps/ios/Sources/NolaggyInfrastructure/SharedAppGroupStore.swift`
  - `apps/ios/Sources/NolaggyInfrastructure/CascadingCatalogArtworkLoader.swift`
  - `apps/ios/Sources/NolaggyApp/Analytics/FirebaseAnalyticsTracker.swift`
  - `apps/ios/Sources/NolaggyApp/WidgetArtworkSnapshotWriter.swift`
  - `apps/ios/Sources/NolaggyApp/DeepCheckFeatureView.swift`
  - `apps/ios/Sources/NolaggyApp/Features/Measurement/QuickCheckOrchestration.swift`
  - `apps/ios/Sources/NolaggyApp/QuickCheckFeatureView.swift`
  - `apps/ios/Sources/NolaggyApp/Features/Home/HomeFeatureView.swift`
  - `apps/ios/Sources/LagCheckWidget/LagCheckWidget.swift`
  - `apps/ios/Sources/LagCheckWidget/{pt-BR,en,es}.lproj/Localizable.strings`
  - `apps/ios/Tests/NolaggyDomainTests/WidgetTelemetrySnapshotTests.swift`
  - `apps/ios/Tests/NolaggyDomainTests/DeepLinkParserTests.swift`
  - `apps/ios/Tests/NolaggyInfrastructureTests/CascadingCatalogArtworkLoaderTests.swift`
  - `apps/ios/Tests/NolaggyInfrastructureTests/SharedAppGroupStoreTests.swift` (novo)
  - `apps/ios/Nolaggy.xcodeproj/project.pbxproj` (regenerado via `xcodegen generate`)
- **Android:**
  - `apps/android/app/src/main/AndroidManifest.xml`
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/data/RemoteArtworkRepository.kt`
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/widget/WidgetExpiryScheduler.kt` (novo)
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/widget/WidgetSnapshotStore.kt`
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/widget/LagCheckWidgetProvider.kt`
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/widget/WidgetLaunchResolver.kt` (novo)
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/MainActivity.kt`
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/ui/MainViewModel.kt`
  - `apps/android/app/src/main/res/values*/widget_strings.xml`
  - `apps/android/app/src/test/kotlin/com/lagcheck/android/widget/WidgetSnapshotEvaluatorTest.kt` (novo)
  - `apps/android/app/src/test/kotlin/com/lagcheck/android/widget/WidgetLaunchResolverTest.kt` (novo)

#### Comandos e resultados observados após a última edição
- **Android** (`apps/android/`):
  - `./gradlew :core:domain:jvmTest :app:testProductionDebugUnitTest :app:assembleProductionDebug` → **`BUILD SUCCESSFUL`**; `:core:domain`: `259` testes (`0` falhas, `0` ignorados); `:app:testProductionDebugUnitTest`: `83` testes (`0` falhas, `0` ignorados, incluindo os 8 novos em `WidgetSnapshotEvaluatorTest` e `WidgetLaunchResolverTest`).
- **iOS** (`apps/ios/`):
  - `xcodegen generate` → projeto atualizado.
  - `xcodebuild test -project Nolaggy.xcodeproj -scheme NolaggyUnitTests -destination 'id=7953BFFA-0862-40A9-BB90-33B46E57D9FA'` → **passou (`0` falhas)**: `NolaggyDomainTests` (`244` testes), `NolaggyDesignTests` (`24` testes), `NolaggyApplicationTests` (`70` testes), `NolaggyInfrastructureTests` (`91` testes).
  - `xcodebuild build -project Nolaggy.xcodeproj -scheme Nolaggy -destination 'id=7953BFFA-0862-40A9-BB90-33B46E57D9FA' -quiet` → **compilado sem erros** (inclui `Nolaggy`, `LagCheckWidget` e `LagCheckClip`).

#### Riscos restantes / pendências para Renan (validação em UI e aparelho físico)
- Renderização visual real do `LagCheckWidget` (WidgetKit Home + Lock Screen) e `LagCheckWidgetProvider` (Launcher Android com e sem miniatura / estado expirado) não foi testada em aparelho físico neste turno.
- Disparo real do `WidgetExpiryReceiver` pelo `AlarmManager.RTC` após 4 h em Doze/idle e transição automática da timeline do WidgetKit às 4 h exigem validação em aparelho físico ou simulação de relógio/debug.
- Múltiplos widgets no launcher Android, fonte ampliada, TalkBack e VoiceOver.

### Aderência ao plano (Mateus — `MATCHES PLAN`)
- Veredito: **`MATCHES PLAN`** após conferência das 6 condições no código e isolamento de escopo da Etapa 1.
- Observação não bloqueante levantada para o Renan conferir: ramo `POOR_QUALITY` em `MainViewModel.kt#L1243-L1247`.

### Auditoria Independente (Renan — `BLOCKER`, Rodada 1)
- Veredito: **`BLOCKER`**. Achados para correção antes do sign-off:
  1. **`[BLOCKER]` Android (`MainViewModel.kt#L1242-L1247`, `#L1364-L1367`):** `abortReason != null` (`POOR_SAMPLE_QUALITY`) e exceção no `catch` retornam/saem antes de limpar `WidgetSnapshotStore` em `Dispatchers.IO`, preservando snapshot antigo no widget após Teste Completo inconclusivo/falho.
  2. **`[FIX]` iOS (`QuickCheckFeatureView.swift#L219-L228`, `#L542-L565`, `#L720-L725`):**
     - Toque no widget com `remoteCatalog == nil` (`catalog.failed`) falha silenciosamente sem feedback nem `check_setup_inconclusive`.
     - Jogo removido de `availableGames` aborta o teste mas não limpa `SharedAppGroupStore.shared.clearSnapshot()` + `refreshWidget()`.
     - `loadCatalog()` não inclui `SharedAppGroupStore.shared.loadLatestSnapshot()?.gameID` em `pinned`.
  3. **`[FIX]` iOS (`QuickCheckFeatureView.swift#L536-L541`):** troca de `fullScreenCover` com `150 ms` de sleep pode perder a nova apresentação contra o dismissal de ~350 ms do UIKit.
  4. **`[FOLLOW-UP]`:** gravar/limpar `WidgetArtworkSnapshotWriter.saveArtwork` antes de `saveLatestSnapshot` no iOS; chamar `cancelActiveSession()` nos ramos precoces de erro em `startCheckFromWidget` no Android.

### Correção da Auditoria — Rodada 1 (Camillo)
- **1. `[BLOCKER]` Android (`MainViewModel.kt`, `WidgetSnapshotStore.kt`, `WidgetSnapshotEvaluatorTest.kt`):**
  - Extraído `WidgetCompletionPolicy` (`SAVE` / `CLEAR` / `KEEP`) em `WidgetSnapshotStore.kt` para governar o desfecho do widget no Teste Completo.
  - Em `MainViewModel.kt`, quando `result.abortReason != null` (`POOR_QUALITY`) ou ocorre exceção no `catch` de `runCheck` (exceto `CancellationException`), executa `WidgetSnapshotStore(getApplication()).clear()` em `Dispatchers.IO` (`NonCancellable + Dispatchers.IO` no `catch`) antes de `cancelledScreen(...)`, impedindo que resultado antigo de "Pronto" permaneça no widget.
  - Adicionado teste unitário em `WidgetSnapshotEvaluatorTest.kt` cobrindo `WidgetCompletionPolicy.decide` para `POOR_QUALITY`, `measurement_error`, `INCONCLUSIVE`, `READY` e `CheckMode.QUICK`.
- **2. `[FIX]` iOS (`QuickCheckFeatureView.swift`):**
  - Catálogo indisponível (`remoteCatalog == nil`) ao abrir deep link/widget: registra `checkSetupInconclusive(..., reason: "catalog_unavailable")` (quando originado do widget) e força `presentation = .context` na Home (onde `discoveryView` já exibe `catalogUnavailable` quando `remoteCatalog == nil`), sem falha silenciosa.
  - Jogo removido do catálogo (`remoteCatalog != nil` e ausente em `availableGames`): quando `fromWidget`, chama `SharedAppGroupStore.shared.clearSnapshot()` e `WidgetArtworkSnapshotWriter.refreshWidget()` e mantém `presentation = .context` na Home.
  - `loadCatalog()` passa a incluir `SharedAppGroupStore.shared.loadLatestSnapshot()?.gameID` nos `pinnedIDs`.
- **3. `[FIX]` iOS (`QuickCheckFeatureView.swift` — troca determinística de `fullScreenCover`):**
  - Removido o sleep fixo de `150 ms`; adicionado `@State private var pendingIncomingURL: URL?` e `trackWidgetOpen: Bool`. Quando `deepCheckDestination != nil`, armazena `pendingIncomingURL = url`, zera `deepCheckDestination = nil` e executa `handleIncomingURL(pendingURL, trackWidgetOpen: false)` no `onDismiss` do `.fullScreenCover` após o dismissal do UIKit concluir (evitando duplicar `widget_opened`).
- **4. `[FOLLOW-UP]` iOS & Android:**
  - `DeepCheckFeatureView.swift` e `QuickCheckOrchestration.swift` agora executam `await WidgetArtworkSnapshotWriter.saveArtwork(...)` **antes** de `SharedAppGroupStore.shared.saveLatestSnapshot(widgetSnapshot)`.
  - `MainViewModel.kt` extraiu `interruptActiveMeasurementForWidget()` e passa a chamá-lo nos ramos precoces `CatalogUnavailable`, `GameRemovedFromCatalog` e `InvalidPlatform` de `startCheckFromWidget`.
- **Arquivos tocados nesta rodada:**
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/widget/WidgetSnapshotStore.kt`
  - `apps/android/app/src/main/kotlin/com/lagcheck/android/ui/MainViewModel.kt`
  - `apps/android/app/src/test/kotlin/com/lagcheck/android/widget/WidgetSnapshotEvaluatorTest.kt`
  - `apps/ios/Sources/NolaggyApp/QuickCheckFeatureView.swift`
  - `apps/ios/Sources/NolaggyApp/DeepCheckFeatureView.swift`
  - `apps/ios/Sources/NolaggyApp/Features/Measurement/QuickCheckOrchestration.swift`
- **Validação após a última edição:**
  - **Android** (`apps/android/`): `./gradlew :core:domain:jvmTest :app:testProductionDebugUnitTest :app:assembleProductionDebug` → `BUILD SUCCESSFUL`; `:core:domain`: `259` testes (`0` falhas, `0` ignorados); `:app:testProductionDebugUnitTest`: `84` testes (`0` falhas, `0` ignorados).
  - **iOS** (`apps/ios/`): `xcodebuild test -project Nolaggy.xcodeproj -scheme NolaggyUnitTests -destination 'id=7953BFFA-0862-40A9-BB90-33B46E57D9FA'` → `TEST SUCCEEDED` (`NolaggyDomainTests`: `244`, `NolaggyDesignTests`: `24`, `NolaggyApplicationTests`: `70`, `NolaggyInfrastructureTests`: `91`; `0` falhas); `xcodebuild build -project Nolaggy.xcodeproj -scheme Nolaggy -destination 'id=7953BFFA-0862-40A9-BB90-33B46E57D9FA' -quiet` → exit code `0`.

### Reconferência de aderência (Mateus — Rodada 1: `MATCHES PLAN`)
- Veredito: **`MATCHES PLAN`**. Todas as correções da Rodada 1 (`WidgetCompletionPolicy`, `POOR_QUALITY`/`catch` em `Dispatchers.IO`, `interruptActiveMeasurementForWidget()`, `remoteCatalog == nil`, limpeza de jogo removido, pin no `loadCatalog()`, `pendingIncomingURL` + `onDismiss` sem duplo `widget_opened` e `saveArtwork` antes de `saveLatestSnapshot`) permanecem estritamente no escopo da Etapa 1.

### Reauditoria Independente (Renan — Rodada 2: `PASS` local / `NOT VERIFIED` físico)
- Veredito: **`PASS`** em leitura de código, testes unitários (`259 + 84` Android; `244 + 24 + 70 + 91` iOS) e builds após a última edição; **`NOT VERIFIED`** para prova em UI real e aparelho físico.
- Pendências para homologação física antes de distribuir:
  1. Renderização visual real do `LagCheckWidget` (Home/Lock Screen) e `LagCheckWidgetProvider` (com capa em cache, sem capa, Teste Geral, vazio e expirado).
  2. Transição temporal real às 4 h em WidgetKit e disparo de `AlarmManager.RTC` / `WidgetExpiryReceiver` em Doze e pós-reboot.
  3. Toque ponta-a-ponta (widget populado, vazio/expirado, interrupção de medição ativa e DebugView GA4 `widget_opened` / `widget_check_started` / `check_setup_inconclusive`).
  4. Fonte ampliada, VoiceOver / TalkBack e múltiplos widgets no launcher Android.

### Sign-off (Lucas — 20/12/2026)
- **7 critérios:**
  - *Necessidade & Valor:* **OK** — destrava o widget para jogos do catálogo remoto, Teste Geral e expiração honesta às 4 h.
  - *Coerência:* **OK** — paridade `COMPLETE`/`preferredMode`/`defaultCheckMode` e schema GA4 alinhados entre iOS e Android; marca Lagcheck preservada.
  - *Experiência:* **OK** — "Teste" no lugar de "Check", distinção entre vazio e expirado, e toque funcional no Android.
  - *Funcionamento E2E:* **Parcial** — verificado em código e testes unitários/builds; falta prova ponta-a-ponta em aparelho físico.
  - *Qualidade / Prova:* **OK local / Pendente físico** — Camillo corrigiu o blocker do Renan e rodou todas as suítes; Mateus deu `MATCHES PLAN`; Renan deu `PASS` local e `NOT VERIFIED` físico.
  - *Simplicidade:* **OK** — sem dependências externas novas (`AlarmManager.RTC` local e container App Group nativo).

## Sign-off

- **Lucas:** APPROVED WITH NOTES *(implementação, builds e testes unitários aprovados; pendente validação em iPhone e Android físicos antes de publicar; próximo passo na fila WIP=1: Etapa 2 do redesign ou troca global "Check" → "Teste" conforme prioridade do Luiz)*
- **Luiz:** (release, publicação e produção)
