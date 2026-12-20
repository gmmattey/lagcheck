# Handoff — Widget Etapa 2: redesign Dark Competitive UI e novos formatos

**Status:** Ready for sign-off
**Tipo:** Delivery
**Trilha:** Standard
**Architecture review:** sim — critério que disparou: adição da dependência `androidx.glance` no Android (`libs.versions.toml` / `:app`), empacotamento de fontes/ativos na extensão `LagCheckWidget` do iOS, e possível evolução de `WidgetSnapshotState` / `WidgetTelemetrySnapshot` para expor métricas (`jitter`, `perda`, `platform`, `declaredExternalLink`) e frases de resumo sem quebrar compatibilidade.

## Objetivo

Aplicar o redesign aprovado pelo Luiz e especificado pelo **Davi** em todos os tamanhos de widget disponíveis por plataforma — **iOS** (`systemSmall`, `systemMedium`, `systemLarge` + Lock Screen `accessoryCircular`, `accessoryRectangular`, `accessoryInline`) e **Android** (Jetpack Glance `SizeMode.Responsive` nas 6 grades `2×1`, `2×2`, `4×1`, `4×2`, `4×3`, `4×4`) — com tipografia oficial, `VerdictIndicatorBadge`, scrim de contraste, idade relativa, placa neutra com `lagcheck-mark.svg`, pílula `↻ Testar` nos pequenos e terminologia **"Teste"** (Decisões 188 e 189).

## Escopo

- **Dentro:**
  - **iOS (`LagCheckWidget` + `NolaggyDesign` + `NolaggyDomain`):**
    - Adicionar `.systemMedium` e `.systemLarge` em `supportedFamilies` (mantendo fora `.systemExtraLarge`, Live Activity, Dynamic Island e StandBy).
    - Empacotar/registrar as fontes oficiais (`Barlow Semi Condensed`, `Barlow`, `Chakra Petch`) e o símbolo oficial `lagcheck-mark` no bundle da extensão `LagCheckWidget`.
    - Aplicar os tokens Dark Competitive UI (`#0B0D10`, `#15181E`, `#1E232B`, `#22C55E`, `#F59E0B`, `#FF5A36`, `#F4F5F7`, `#8A93A0`, `#606873`), zero linhas de contorno (Decisão 128), zero CTA roxo, scrim vertical/hero (`0.42 → 0.72 → #0B0D10`), placa neutra `#15181E` + `lagcheck-mark` quando sem capa / `TESTE GERAL`, e novo estado `TESTE EXPIRADO` / `SEM TESTE RECENTE`.
    - Exibir idade relativa (`agora` / `há X min` / `há X h`), plataforma estimada (`PS5 (est.)`, `Xbox (est.)`, `PC (est.)` quando aplicável), métricas `JITTER` e `PERDA` no `systemMedium`, e `PING P50` + `JITTER` + `PERDA` + frase curta + barra `"TOQUE PARA TESTAR NOVAMENTE"` no `systemLarge`.
    - Pílula `#1E232B` `↻ Testar` no `systemSmall` (recolhendo para chip `↻` em `AX1+`), mantendo o widget inteiro como alvo único de toque (`widgetURL`), e regras de `Dynamic Type` (`AX1+`) do Davi + `maxLines: 2` garantido no veredito.
    - Lock Screen: adaptar textos para `"Teste"` (`TESTE` no circular vazio, `Pronto p/ Ranked` / `Instável` / `Evite Ranked` no inline), `lagcheck-mark` monocromático quando sem capa e `maxLines: 2` no veredito do `accessoryRectangular`.
    - Voz/acessibilidade combinada (VoiceOver) alinhada à especificação do Davi (`pt-BR`, `en`, `es`).
  - **Android (`GlanceAppWidget` + `GlanceAppWidgetReceiver` + `WidgetSnapshotStore`):**
    - Migrar para **Jetpack Glance** com `SizeMode.Responsive` cobrindo as 6 grades canônicas: `2×1` (`~145×64 dp`), `2×2` (`~152×152 dp`), `4×1` (`~310×64 dp`), `4×2` (`~310×152 dp`), `4×3` (`~310×230 dp`), `4×4` (`~310×310 dp`).
    - Preservar widgets já fixados na Home (`LagCheckWidgetProvider` / `GlanceAppWidgetReceiver`, `AndroidManifest.xml`, `lagcheck_widget_info.xml`, `WidgetExpiryScheduler` e `com.lagcheck.app.WIDGET_CHECK`).
    - Estender `WidgetSnapshotState` / `WidgetSnapshotStore` com `jitterMs`, `packetLossPercent` (retrocompatível com snapshots já gravados sem esses campos), `WidgetSnapshotStore.save(...)` alimentando esses dados reais do `CheckHistoryItem`.
    - Aplicar tipografia oficial, scrim direcional, `VerdictIndicatorBadge` por forma+cor (nunca só cor), símbolo oficial `lagcheck-mark` no lugar de `ic_launcher_mascot_bg` e `"Lagcheck"` (Decisão 164) no estado neutro/vazio/expirado.
    - Pílula `#1E232B` `↻ Testar` em `2×2` e `4×1`, chip circular `↻` no `2×1`, `JITTER`/`PERDA` no `4×2` e 3 células + barra `"TOQUE PARA TESTAR NOVAMENTE"` no `4×3`/`4×4`, respeitando `fontScale >= 1.3` e `TalkBack`.
  - **Localização e docs de Design System:**
    - Novas strings em `pt-BR`, `en` e `es` nos dois apps (`widget_strings.xml` e `LagCheckWidget/*.lproj/Localizable.strings`).
    - Atualizar `shared/design-system/components.md` e `docs/04-design-system.md` se necessário para refletir a especificação aprovada.
- **Fora:**
  - Troca global de "Check" → "Teste" nas telas principais do app iOS/Android/Windows e `DESIGN.md` geral (entrega separada seguinte na fila WIP = 1).
  - `.systemExtraLarge` (iPadOS), Live Activity, Dynamic Island e StandBy (Decisão 88).
  - Anúncios no widget (estritamente proibido).

## Critérios de aceite

- [x] iOS implementa os 6 tamanhos (`systemSmall`, `systemMedium`, `systemLarge`, `accessoryCircular`, `accessoryRectangular`, `accessoryInline`) nos estados com capa, sem capa / `TESTE GERAL`, `TESTE EXPIRADO` e `SEM TESTE RECENTE` *(código/build verificados; prova visual em tela aberta pendente)*.
- [x] Android migra para Jetpack Glance responsivo (`2×1`, `2×2`, `4×1`, `4×2`, `4×3`, `4×4`) preservando `ComponentName` e orçamento IPC *(código/R8/testes verificados; prova visual em launcher pendente)*.
- [x] Tokens Dark Competitive UI (`#0B0D10`, `#15181E`, `#1E232B`, semântica, `#8A93A0`, zero contorno, zero CTA roxo), `lagcheck-mark`, e tipografia oficial no iOS (`Barlow Semi Condensed`/`Barlow`/`Chakra Petch` via `NLTypography` + `FontRegistrar`; no Android, `SansSerif`/`Monospace` por limite do Glance/RemoteViews, documentado).
- [x] `VerdictIndicatorBadge` por forma+cor presente nos dois apps, `maxLines = 2` garantido no veredito (`Fresh4x1` corrigido), e pílula `↻ Testar` (`systemSmall`, `2×2`, `4×1`) / chip `↻` (`2×1`) implementados.
- [x] Idade ao vivo no iOS (`"agora"` + `Text(..., style: .relative)`) e horário factual `HH:mm` no Android (sem mentir entre refreshes), estimativa `(est.)` para console/PC (`PS`/`PlayStation`, `Xbox`, `PC`, `Switch`) e `"—"` para métricas ausentes.
- [x] Regras de `Dynamic Type` (`AX1+`) e `fontScale >= 1.3f` implementadas + acessibilidade VoiceOver / TalkBack em `pt-BR`, `en` e `es` *(lógica/formatos verificados; prova interativa em aparelho pendente)*.
- [x] Suítes unitárias e builds Debug + Release R8 (`assembleProductionRelease`) passando após última edição; **Davi** (`CONFORME COM A SPEC`), **Mateus** (`MATCHES PLAN`) e **Renan** (`PASS` local / `NOT VERIFIED` tela aberta) validaram antes do sign-off. *(Capturas em tela aberta seguem pendentes para homologação final antes de publicar.)*

## Responsáveis

| Agente | Papel nesta demanda | Modelo / esforço | Motivo |
|---|---|---|---|
| Lucas | Escopo, Handoff, coordenação e sign-off | Padrão (Médio) | Governança da entrega (Etapa 2) |
| Davi | Referência de UX/UI (especificação + protótipo aprovados) e auditoria visual final | Padrão (Médio) | Conferir fidelidade 1:1 das telas nos dois apps |
| Camillo | Design doc e implementação iOS + Android (Glance) + testes | Pesado (Alto) | Nova lib Glance, fontes/SVG em `RemoteViews`/WidgetKit e layouts responsivos |
| Mateus | Architecture review do Design Doc e conferência de aderência (`MATCHES PLAN`) | Pesado (Alto) | Gate obrigatório por nova dependência (`androidx.glance`) e evolução de contrato |
| Renan | Auditoria independente de qualidade, acessibilidade, regressão e prova | Padrão (Médio) | Validar todos os tamanhos/estados, IPC, expiração e ausência de dados falsos |

## Riscos e rollback

- **Riscos:**
  - **Android `RemoteViews` / Glance com fontes customizadas e gradientes:** `RemoteViews` nativo não aceita `Typeface` customizado diretamente em `TextView` via `Glance` sem API específica ou bitmap/fallback; usar bitmaps grandes para texto/fundo pode estourar o limite do Binder IPC. O Design Doc deve resolver isso explicitamente antes de codar.
  - **Troca de nome da classe `LagCheckWidgetProvider` -> `GlanceAppWidgetReceiver`:** mudar o `ComponentName` registrado no `AndroidManifest.xml` remove widgets já fixados ao atualizar o app. Deve manter exatamente o mesmo `android:name=".widget.LagCheckWidgetProvider"` (estendendo `GlanceAppWidgetReceiver`) ou `activity-alias`/`receiver` compatível.
  - **Fontes e SVG no target `LagCheckWidget` (iOS):** `LagCheckWidget` é um `.appex` separado; `FontRegistrar` de `NolaggyDesign` e `Assets.xcassets` precisam estar acessíveis no processo da extensão sem quebrar `LagCheckClip` nem inflar o binário.
  - **Consistência da idade relativa sem wakeups:** no iOS `Text(date, style: .relative)` atualiza nativamente sem timeline; no Android, `RemoteViews` precisa de abordagem honesta (`Chronometer` / texto estático atualizado no `APPWIDGET_UPDATE` ou mecanismo nativo) sem prometer atualização minuto-a-minuto em Doze.
- **Rollback:**
  - Alterações isoladas nos targets de widget/design system e `WidgetSnapshotStore` retrocompatível permitem reverter para a Etapa 1 sem perda de histórico nem quebra de snapshot.

## Evidências exigidas

- [x] Design doc aprovado pelo **Mateus** (`APPROVED WITH CONDITIONS`, todas as 6 condições incorporadas).
- [x] Builds e testes unitários iOS e Android (incluindo `:app:assembleProductionRelease` com R8 sem flag manual) passando após última edição.
- [x] Auditoria visual de código/ativos do **Davi** (`CONFORME COM A SPEC`; aprovação visual final condicionada a ver capturas com tela aberta).
- [x] Auditoria independente do **Renan** (`PASS` local / `NOT VERIFIED` tela aberta) e aderência (`MATCHES PLAN`) do **Mateus**.

## Registro

### Lucas (20/12/2026)
- Handoff aberto após escolha do Luiz pela Etapa 2 (com a especificação aprovada do Davi em `widget-layouts-davi.html`, terminologia `"Teste"` e pílula `↻ Testar`).
- Acionando Camillo para escrever o Design Doc da Etapa 2 antes de qualquer código.

### Design Doc (Camillo) — Architecture Review (20/12/2026)

#### 1. Problema e decisão
Evoluir os widgets nativos do **Lagcheck** para o redesign Dark Competitive UI (Davi, `widget-layouts-davi.html`) em todos os tamanhos-alvo — **iOS** (`systemSmall`, `systemMedium`, `systemLarge`, `accessoryCircular`, `accessoryRectangular`, `accessoryInline`) e **Android** (Jetpack Glance `SizeMode.Responsive` nas 6 grades `2×1`, `2×2`, `4×1`, `4×2`, `4×3`, `4×4`) — preservando widgets já fixados, mantendo compatibilidade com snapshots da Etapa 1, respeitando limites de IPC/bateria do sistema e sem inventar métricas ausentes.

#### 2. Android — Jetpack Glance (`SizeMode.Responsive`) e limites reais de `RemoteViews` (API 26+)

- **Dependência e compatibilidade:**
  - Adicionar em `apps/android/gradle/libs.versions.toml` e `apps/android/app/build.gradle.kts` apenas `androidx.glance:glance-appwidget:1.1.1` (`glance = "1.1.1"`, sem `glance-material3` pois os tokens são Dark Competitive UI próprios).
  - Verificado no Maven do Google (`glance-appwidget-1.1.1.module`): requer `kotlin-stdlib >= 1.8.22` e `androidx.compose.runtime >= 1.1.1` (resolvido para `1.7.0` pelo `composeBom = "2024.09.02"`), compatível com `kotlin = "2.0.20"`, `compose-compiler = "2.0.20"`, `minSdk = 26` e `compileSdk = 36`. (`1.2.0` foi preterido por exigir `kotlin-stdlib 2.0.21` / `compose.runtime 1.7.8`.)
  - **Cache Gradle:** `androidx.glance` ainda não está em `~/.gradle/caches`; o primeiro sync/build precisará de rede para baixar de `google()` (já configurado em `settings.gradle.kts` e acessível).
- **Preservação do `ComponentName` e pipeline de atualização:**
  - `LagCheckWidgetProvider` passa a estender `GlanceAppWidgetReceiver()`, mantendo o mesmo nome qualificado `com.lagcheck.android.widget.LagCheckWidgetProvider` no `AndroidManifest.xml` (widgets já fixados na Home não somem na atualização).
  - `override val glanceAppWidget: GlanceAppWidget = LagCheckGlanceWidget()`
  - `LagCheckWidgetProvider.refresh(context)` dispara `LagCheckGlanceWidget().updateAll(context)` em um `CoroutineScope(SupervisorJob() + Dispatchers.IO)` (sem bloquear a main thread).
  - `WidgetExpiryReceiver.onReceive(context, intent)` usa `val pendingResult = goAsync()` + `CoroutineScope(Dispatchers.IO).launch { try { LagCheckGlanceWidget().updateAll(context) } finally { pendingResult.finish() } }` para garantir que o processo não seja encerrado antes do Glance commitar o estado `TESTE EXPIRADO` às 4 h.
  - O clique continua cobrindo o widget inteiro via `actionStartActivity(launchIntent)` com a action `"com.lagcheck.app.WIDGET_CHECK"` e os mesmos extras (`EXTRA_WIDGET_GAME_ID`, `EXTRA_WIDGET_PLATFORM`, `EXTRA_WIDGET_EXTERNAL_LINK`).
- **Grades responsivas (`SizeMode.Responsive`) e `lagcheck_widget_info.xml`:**
  - No Glance, `SizeMode.Responsive` escolhe o maior `DpSize` cuja largura e altura sejam `<=` ao tamanho real reportado pelo launcher (fallback no menor bucket):
    - `SIZE_2x1 = DpSize(110.dp, 48.dp)` (compacto `2×1`)
    - `SIZE_2x2 = DpSize(110.dp, 110.dp)` (quadrado `2×2`)
    - `SIZE_4x1 = DpSize(250.dp, 48.dp)` (barra larga `4×1`)
    - `SIZE_4x2 = DpSize(250.dp, 110.dp)` (médio `4×2`)
    - `SIZE_4x3 = DpSize(250.dp, 190.dp)` (grande `4×3`)
    - `SIZE_4x4 = DpSize(250.dp, 270.dp)` (expandido `4×4`)
  - `apps/android/app/src/main/res/xml/lagcheck_widget_info.xml`: atualizar para `android:minWidth="110dp"`, `android:minHeight="110dp"`, `android:minResizeWidth="110dp"`, `android:minResizeHeight="40dp"`, `android:targetCellWidth="2"`, `android:targetCellHeight="2"` (atributos de API 31+ ignorados com segurança pelo parser em API 26–30), `android:resizeMode="horizontal|vertical"`, `android:updatePeriodMillis="1800000"`. Manter `android:initialLayout="@layout/widget_lagcheck"` reduzido a um placeholder sólido `#0B0D10` para evitar flash claro ou spinner padrão enquanto o Glance faz o primeiro bind.
- **Fontes, scrim, badge, `lagcheck-mark` e orçamento de bytes IPC (Binder):**
  - **Limitação real de fontes:** `Glance` `Text` mapeia para `android.widget.TextView` via `RemoteViews`, que **não** aceita `Typeface`/`res/font/*.ttf` dinâmico em `TextStyle` (`FontFamily` no Glance só suporta famílias de sistema `SansSerif`, `Monospace`, `Serif`, `Cursive`).
  - **Decisão:** usar `Glance` `Text` nativo com `FontFamily.SansSerif` (Bold/Medium) para jogo/veredito/corpo e `FontFamily.Monospace` para métricas numéricas/rótulos técnicos. Isso preserva `TalkBack`, `fontScale` nativo, `maxLines = 2`, nitidez em qualquer DPI e zero inflação do Parcel IPC. *(Alternativa caso o Davi/Mateus exija `Barlow Semi Condensed` / `Chakra Petch` nos widgets Android: encapsular apenas os slots de título/veredito/ping via `AndroidRemoteViews` apontando para `<TextView android:fontFamily="@font/...">` em XML — suportado em API 26+, porém com risco conhecido de fallback em launchers OEM como MIUI/OneUI e manutenção de templates XML extras. Recomenda-se validar a abordagem pura Glance primeiro.)*
  - **Scrims, superfícies, badge e marca em 4 bytes IPC:** scrims (`widget_scrim_vertical.xml`, `widget_scrim_hero.xml`), cards/pílulas sem contorno (`#15181E`, `#1E232B` com raios `8dp`/`12dp`/`20dp`/`pill`), `VerdictIndicatorBadge` (`ic_widget_badge_ready.xml`, `ic_widget_badge_caution.xml`, `ic_widget_badge_not_ready.xml` — forma + cor) e `R.drawable.lagcheck_mark` (já existente em `<vector>`) são referenciados por `resId` (`ImageProvider(R.drawable.*)`), consumindo **4 bytes** cada no Parcel `RemoteViews`.
  - **Orçamento total de Binder IPC:** a única imagem raster trafegada continua sendo a miniatura de capa em `WidgetSnapshotStore` (`<= 360×225 px`, arquivo JPEG `<= 200 KB`, decodificada em `Bitmap.Config.RGB_565` = **162.000 bytes / ~158 KB** brutos no Parcel). Somada à árvore `RemoteViews` e recursos por `resId`, a transação inteira fica em **~170 KB com capa** e **< 10 KB sem capa/expirado** — folgadamente abaixo do teto de ~500 KB de launchers OEM e do buffer de 1 MB do processo Binder.
- **Idade relativa no Android sem acordar CPU/rede:**
  - `Chronometer` do `RemoteViews` formata apenas cronômetro `MM:SS` (`08:12`), não `"há 8m"` / `"agora"`, além de variar em Doze/launchers.
  - **Solução honesta:** formatar a string relativa (`agora`, `há %dm`, `há %dh`) em `provideGlance` a partir de `capturedAt`, reatualizando em: (1) `save()` / `clear()`, (2) `onUpdate` periódico (`updatePeriodMillis = 1800000` = 30 min, mínimo do Android sem `AlarmManager` repetitivo), (3) `onAppWidgetOptionsChanged` (redimensionamento) e (4) `WidgetExpiryReceiver` às 4 h. **Trade-off explícito:** entre ticks de 30 min (ou em Doze), a idade exibida no Android pode defasar até ~30 min em relação ao relógio real — nunca acordando CPU/rede por minuto para mascarar isso.

#### 3. iOS — WidgetKit (`LagCheckWidget`) e `NolaggyDesign`

- **Acesso às fontes em `LagCheckWidget.appex`:**
  - Verificado em `project.yml` e `Nolaggy.xcodeproj/project.pbxproj`: `NolaggyDesign` é um `framework` dinâmico embedado em `Nolaggy.app/Frameworks/` e linkado por `LagCheckWidget.appex` (que já possui `@executable_path/../../Frameworks` em `LD_RUNPATH_SEARCH_PATHS`).
  - `NLTypography.swift` já executa `FontRegistrar.ensureRegistered()` via `CTFontManagerRegisterFontsForURL(url, .process, nil)` usando `Bundle(for: BundleToken.self)` (o bundle do `NolaggyDesign.framework`) no processo da extensão.
  - Para os tamanhos específicos do widget (`11–28 pt`) sem duplicar `.ttf` dentro de `LagCheckWidget`, expor um helper público em `NLTypography` (ex.: `NLTypography.display(size:weight:relativeTo:)`, `body(...)`, `telemetry(...)`) que passa obrigatoriamente por `FontRegistrar.ensureRegistered()` e aplica `.monospacedDigit()` em `ChakraPetch`.
- **Ativo vetorial `lagcheck-mark`:**
  - Hoje `LagCheckMark.imageset` está apenas em `Sources/NolaggyApp/Assets.xcassets`, inacessível à extensão.
  - Adicionar `Sources/LagCheckWidget/Assets.xcassets` com dois image sets apontando para o vetor oficial (`preserves-vector-representation: true`):
    1. `LagCheckMarkColor` (render original `#8C4CFC` + `#F8F7F7`) para placa neutra / sem capa / `TESTE GERAL` / `TESTE EXPIRADO` / `SEM TESTE RECENTE` na Home.
    2. `LagCheckMarkTemplate` (`template-rendering-intent: template`) para render monocromático na Lock Screen (`accessoryCircular`, `accessoryRectangular`, `accessoryInline`) com suporte a `.widgetAccentable()`.
- **Idade relativa no iOS (`Text(..., style: .relative)` + timeline 3 entradas):**
  - Para manter `agora` abaixo de 1 min e atualização ao vivo de `1 min` até `4 h` com **zero wakeups extras**, `WidgetTimelineEntryModel.timelineEntries(...)` passa a emitir até 3 entradas determinísticas quando fresco:
    1. `now` (`< capturedAt + 60s`): exibe texto estático localizado `"agora"` / `"now"` / `"ahora"`.
    2. `capturedAt + 60s` (se ainda não atingiu 60s): ativa interpolação nativa de WidgetKit (`"há \(Text(snapshot.capturedAt, style: .relative))"` em `pt-BR`, `"\(Text(...)) ago"` em `en`, `"hace \(Text(...))"` em `es`), que o SpringBoard/Lock Screen atualiza ao vivo. *(Nota: WidgetKit formata a unidade abreviada do sistema, ex. `"8 min"` / `"8m"`, o que atende à especificação sem acordar o processo.)*
    3. `capturedAt + 4h`: `isExplicitlyExpired = true`, `artworkData = nil`, mudando para `TESTE EXPIRADO`.
- **`Dynamic Type` (`@Environment(\.dynamicTypeSize)`) e garantia de 2 linhas no veredito:**
  - Em `dynamicTypeSize >= .accessibility1`:
    - `systemSmall`: oculta sublinha de região/idade e recolhe a pílula `↻ Testar` para chip circular `↻` (`24×24 pt`).
    - `systemMedium`: oculta a miniatura `3:4` (`94×130 pt`) para dar largura total ao veredito e métricas.
    - `systemLarge`: reduz o Hero (`124 pt` → `88 pt`) e oculta a frase curta de resumo (`summary`).
  - Veredito em `systemSmall`, `systemMedium`, `systemLarge` e `accessoryRectangular` usa `.lineLimit(2)` + `.fixedSize(horizontal: false, vertical: true)` + `.minimumScaleFactor(0.85)` para nunca cortar `"EU EVITARIA RANKED AGORA"` em 1 linha; `gameName` e meta truncam antes (`lineLimit(1)`). `supportedFamilies` passa a incluir `.accessoryCircular`, `.accessoryRectangular`, `.accessoryInline`, `.systemSmall`, `.systemMedium`, `.systemLarge`.

#### 4. Evolução de contratos (retrocompatível)

- **Android (`WidgetSnapshotState` / `WidgetSnapshotStore`):**
  - Adicionar `val jitterMs: Double? = null` e `val packetLossPercent: Double? = null` em `WidgetSnapshotState`.
  - `WidgetSnapshotStore.save(game, item, regionLabel)` grava `"jitter_ms"` e `"packet_loss_pct"` (como `Float`, ou remove a chave se `null`/não-finito) a partir de `item.jitterMs` e `item.packetLossPercentage` (já presentes em `CheckHistoryItem`).
  - `WidgetSnapshotStore.loadState()` e `WidgetSnapshotEvaluator.evaluate(...)` mantêm parâmetros novos com default `null`: snapshots gravados antes da Etapa 2 seguem retornando `WidgetReadResult.Fresh` com `jitterMs = null` / `packetLossPercent = null`, e a UI exibe `"—"` (nunca `0`).
- **iOS (`WidgetTelemetrySnapshot`):**
  - Já possui `jitterMs`, `packetLossPercentage`, `platformRawValue` e `declaredExternalLinkRawValue`; apenas garantir na UI que valores não-finitos/negativos renderizem `"—"`.
- **Rótulo de plataforma estimada e `TESTE GERAL` (iOS + Android):**
  - Helper compartilhado de apresentação no widget (sem alterar `gameId` nem valores persistidos):
    - `generic-gaming`: título exibido no widget mapeia para `"TESTE GERAL"` (`pt-BR`) / `"GENERAL TEST"` (`en`) / `"TEST GENERAL"` (`es`).
    - Plataforma: `iphone` / `mobile` não carrega `(est.)` (meta longa: `"<região> · iPhone · <idade>"` no iOS e `"<região> · Android · <idade>"` no Android; meta curta omite plataforma). Demais plataformas mapeiam para estimativa: `playstation` → `"PlayStation (est.)"` *(nota para Davi/Mateus: o domínio `Platform` não distingue PS4 de PS5; usando `PlayStation (est.)` evitamos afirmar `PS5` sem evidência — ajustar se preferirem abreviação `PS (est.)`)*, `xbox` → `"Xbox (est.)"`, `pc` → `"PC (est.)"`, `nintendo` → `"Switch (est.)"`.

#### 5. Localização, falhas, rollback e validação

- **Localização (`pt-BR`, `en`, `es`):**
  - Atualizar/adicionar chaves em `apps/android/app/src/main/res/values/widget_strings.xml` (`pt-BR`), `values-en/widget_strings.xml` (`en`), `values-es/widget_strings.xml` (`es`) e `apps/ios/Sources/LagCheckWidget/{pt-BR,en,es}.lproj/Localizable.strings` (incluindo `TESTE GERAL`, `JITTER`, `PERDA`, `PING P50`, `↻ Testar`, `FAZER TESTE`, `FAZER TESTE AGORA`, `TOQUE PARA TESTAR NOVAMENTE`, frases curtas por veredito, idade relativa, etiquetas `(est.)` e `accessibilityLabel` combinada conforme especificação do Davi).
  - No Android, resolver strings do widget respeitando o idioma salvo do app se houver preferência persistida (ou `Context` localizado), alinhado ao `WidgetLocalization` do iOS.
- **Modos de falha e guardrails:**
  - Capa ausente/corrompida/excedendo limite → nunca falha o widget nem descarta o snapshot; renderiza placa neutra `#15181E` + `lagcheck-mark`.
  - `jitter`/`perda` ausentes ou não-finitos → exibe `"—"`, nunca `0`.
  - Último teste inconclusivo ou `> 4 h` → exibe estado neutro (`SEM TESTE RECENTE` / `TESTE EXPIRADO`) zerando métricas e capa antigas.
  - Nenhum anúncio no widget e nenhuma chamada de rede/download de imagem a partir do `TimelineProvider` ou `GlanceAppWidget`.
- **Plano de testes e validação:**
  - **Android:** estender `WidgetSnapshotEvaluatorTest` (persistência/leitura retrocompatível de `jitterMs`/`packetLossPercent`, fallback `null`, idade relativa, plataforma `(est.)`); adicionar testes JVM/Robolectric ou snapshot de layout se aplicável + `./gradlew :app:testValidationDebugUnitTest :app:assembleValidationDebug` + validação visual no emulador nas 6 grades e `fontScale = 1.4f` + TalkBack.
  - **iOS:** estender `WidgetTelemetrySnapshotTests` (timeline de 3 entradas `< 60s` / `>= 60s` / `4h`) + `xcodegen generate` + `xcodebuild test` (`NolaggyUnitTests`) + validação visual no simulador iPhone (Home `systemSmall`/`Medium`/`Large` + Lock Screen + `Dynamic Type` `AX2` + VoiceOver).
- **Fora de escopo:** troca global de `"Check"` → `"Teste"` nas telas do app e `DESIGN.md` geral; `.systemExtraLarge` (iPadOS), Live Activity, Dynamic Island, StandBy (Decisão 88); anúncios em widgets.
- **Rollback:** dependências e código confinados a `LagCheckWidget`/`NolaggyDesign` (helper de fonte) e `com.lagcheck.android.widget`/`lagcheck_widget_info.xml`, mantendo chaves legadas de `SharedPreferences` e `UserDefaults` intactas.

### Architecture Review (Mateus — `APPROVED WITH CONDITIONS`)
Veredito: **`APPROVED WITH CONDITIONS`**. O código da Etapa 2 pode avançar incorporando estas **6 condições obrigatórias** (que serão conferidas no `MATCHES PLAN`):
1. **Android `PendingIntent` / extras únicos:** usar `data = Uri.parse(...)` único no `Intent` de `actionStartActivity` (que `MainActivity.consumeDeepLink` ignore e `consumeWidgetCheck` trate via `WIDGET_CHECK`), evitando colisão por `Intent.filterEquals` ao trocar de jogo/estado.
2. **Android `SizeMode.Responsive` alinhado ao XML:** ajustar thresholds mínimos dos buckets de `SizeMode.Responsive` para não excederem os mínimos reais (`height <= 40.dp` em `2x1` e `4x1` se `minResizeHeight="40dp"`, e margens seguras para `110.dp`/`250.dp`) para que `4×1` nunca caia no fallback `2×1`; atualizar `widget_lagcheck.xml` para placeholder neutro escuro compatível.
3. **Android idade factual (`HH:mm`), refresh serializado (`Mutex`) e troca de idioma:**
   - No Android, **não** usar `"agora"`/`"há X min"` estático preso ao ciclo de 30 min: exibir horário da medição **`HH:mm`** (ex.: `São Paulo · 23:45`, e `"Medido às HH:mm"` no TalkBack) — no iOS segue `"agora"` (< 60 s via entrada inicial) + `Text(capturedAt, style: .relative)` ao vivo pelo WidgetKit.
   - Serializar `LagCheckWidgetProvider.refresh(context)` com `Mutex` + função `suspend` usada em `WidgetSnapshotStore.save/clear` (já em `Dispatchers.IO`) e dentro de `goAsync()` de `WidgetExpiryReceiver`.
   - Disparar refresh do widget em `MainViewModel.setLanguage` (`MainViewModel.kt:697-703`).
4. **Android R8, `fontScale` e `lagcheck_mark`:**
   - Validar `./gradlew :app:assembleRelease` (`isMinifyEnabled = true`) e ajustar `proguard-rules.pro` se necessário para Glance/DataStore.
   - Tratar `fontScale >= 1.3` nos buckets pequenos (`2×1`, `2×2`, `4×1` recolhendo `↻ Testar` para `↻`, e `4×2` ocultando capa `3:4`) e criar/usar asset proporcional dedicado para a marca sem aplicar tint bicolor destrutivo.
5. **iOS `FontRegistrar`, timeline resiliente e `jitterMs` opcional:**
   - Garantir chamada a `FontRegistrar.ensureRegistered()` via helper público em `NLTypography`, aplicar `.environment(\.locale, WidgetLocalization.locale)` em toda a árvore e priorizar a idade em `systemSmall` sem truncar > 60 min.
   - Na timeline iOS, omitir a entrada `"agora"` quando `now >= capturedAt + 60s` e aplicar clamp defensivo se `capturedAt > now`.
   - Corrigir `DeepCheckFeatureView.swift:1204` (e `QuickCheckOrchestration.swift`) para **não** gravar `0.0` quando `jitterMilliseconds == nil`: tornar `jitterMs: Double?` (retrocompatível no JSON) e exibir `"—"` quando `nil` ou `< 0`.
6. **Acessibilidade de contraste e contrato de plataforma/fallback:**
   - Usar `#8A93A0` (`textSecondary`) em todos os textos de leitura essencial em 10–12 pt (idade, métricas, vazio/expirado), reservando `#606873` apenas para separadores/chevron.
   - Documentar e testar unitariamente o mapeamento de plataforma nos 3 idiomas (`PS (est.)` / `PlayStation (est.)`, `Xbox (est.)`, `PC (est.)`, `Switch (est.)`, sem `(est.)` para iPhone/Mobile) e fallback `TESTE GERAL` / `GENERAL TEST` / `TEST GENERAL`.

### Implementação (Camillo — 20/12/2026)

- **Condições do Mateus incorporadas:**
  1. `PendingIntent` único no Android via `data = Uri.parse(WidgetPresentation.launchUriString(state))` (`lagcheck://widget-launch/<gameId>?platform=<platform>&ts=<capturedAt>`), ignorado por `DeepLinkParser` e consumido por `MainActivity.consumeWidgetCheck`.
  2. `SizeMode.Responsive` alinhado a `lagcheck_widget_info.xml` (`110×40 dp`, `110×110 dp`, `250×40 dp`, `250×110 dp`, `250×190 dp`, `250×270 dp`; `minResizeHeight="40dp"`) e `widget_lagcheck.xml` simplificado para placeholder `#0B0D10`.
  3. Idade factual `HH:mm` no Android (`WidgetPresentation.formattedClockTime`), `LagCheckWidgetProvider.refresh(context)` serializado com `Mutex` (`suspend fun refresh`, `refreshAsync`, `refreshFromReceiver` com `goAsync()`) e `MainViewModel.setLanguage` disparando `refreshAsync`.
  4. `:app:assembleProductionRelease` (`minifyProductionReleaseWithR8`) validado; `fontScale >= 1.3f` tratado em `2×1`, `2×2`, `4×1`, `4×2` e `4×3`/`4×4`; `lagcheck_mark` proporcional (`520:360`, `ContentScale.Fit`) + `ic_widget_mark_watermark.xml` / `ic_widget_mark_mono.xml`.
  5. `NLTypography` expõe helpers públicos (`widgetDisplay`, `widgetBody`, `widgetTelemetry`) passando por `FontRegistrar.ensureRegistered()`; `.environment(\.locale, WidgetLocalization.locale)` aplicado; `systemSmall` prioriza a idade (`layoutPriority(2)`); timeline omite `"agora"` quando `now >= capturedAt + 60s` e `clampedCapturedAt` evita regressiva futura; `WidgetTelemetrySnapshot.jitterMs` alterado para `Double?` retrocompatível e corrigido em `DeepCheckFeatureView.swift` / `QuickCheckOrchestration.swift` para não gravar `0.0` falso; `Sources/LagCheckWidget/Assets.xcassets` criado com `LagCheckMarkColor` e `LagCheckMarkTemplate`.
  6. Contraste `#8A93A0` aplicado em todos os textos essenciais `10–12 pt` (`#606873` apenas em chevron `›`); mapeamento de plataforma e `TESTE GERAL` / `GENERAL TEST` / `TEST GENERAL` implementados e testados nos 3 idiomas.

- **Arquivos tocados/criados nesta entrega:**
  - **iOS:**
    - `apps/ios/Sources/NolaggyDomain/WidgetTelemetrySnapshot.swift`
    - `apps/ios/Sources/NolaggyDesign/Tokens/NLTypography.swift`
    - `apps/ios/Sources/NolaggyApp/DeepCheckFeatureView.swift`
    - `apps/ios/Sources/NolaggyApp/Features/Measurement/QuickCheckOrchestration.swift`
    - `apps/ios/Sources/LagCheckWidget/LagCheckWidget.swift`
    - `apps/ios/Sources/LagCheckWidget/{pt-BR,en,es}.lproj/Localizable.strings`
    - `apps/ios/Sources/LagCheckWidget/Assets.xcassets/` (`Contents.json`, `LagCheckMarkColor.imageset`, `LagCheckMarkTemplate.imageset`)
    - `apps/ios/Nolaggy.xcodeproj/project.pbxproj` (regenerado por `xcodegen generate`)
    - `apps/ios/Tests/NolaggyDomainTests/WidgetTelemetrySnapshotTests.swift`
  - **Android:**
    - `apps/android/gradle/libs.versions.toml`, `apps/android/app/build.gradle.kts` (`androidx.glance:glance-appwidget:1.1.1`)
    - `apps/android/app/src/main/kotlin/com/lagcheck/android/widget/{LagCheckWidgetProvider.kt,LagCheckGlanceWidget.kt,WidgetPresentation.kt,WidgetSnapshotStore.kt,WidgetExpiryScheduler.kt}`
    - `apps/android/app/src/main/kotlin/com/lagcheck/android/ui/MainViewModel.kt`
    - `apps/android/app/src/main/res/xml/lagcheck_widget_info.xml`, `res/layout/widget_lagcheck.xml`
    - `apps/android/app/src/main/res/values{,-en,-es}/widget_strings.xml`
    - `apps/android/app/src/main/res/drawable/{widget_bg_deep,widget_bg_neutral,widget_scrim_vertical,widget_scrim_hero,widget_surface_card,widget_pill_elevated,widget_cta_elevated,widget_cta_elevated_sm,ic_widget_badge_ready,ic_widget_badge_caution,ic_widget_badge_not_ready,ic_widget_mark_watermark,ic_widget_mark_mono}.xml`
    - `apps/android/app/src/test/kotlin/com/lagcheck/android/widget/{WidgetSnapshotEvaluatorTest.kt,WidgetPresentationTest.kt}`
  - **Docs:** `docs/04-design-system.md`, `shared/design-system/components.md`.

- **Comandos e evidências verificadas após a última edição:**
  - iOS: `xcodegen generate` OK; `xcodebuild test -project Nolaggy.xcodeproj -scheme NolaggyUnitTests -destination 'id=7953BFFA-0862-40A9-BB90-33B46E57D9FA' -quiet` OK (`WidgetTelemetrySnapshotTests`: 8/8 testes passaram); `xcodebuild build -project Nolaggy.xcodeproj -scheme Nolaggy -destination 'id=7953BFFA-0862-40A9-BB90-33B46E57D9FA' -quiet` OK (`LagCheckWidget.appex/Assets.car` e `NolaggyDesign.framework/*.ttf` verificados no produto compilado).
  - Android: `./gradlew :core:domain:jvmTest :app:testProductionDebugUnitTest :app:assembleProductionDebug :app:assembleProductionRelease -Dorg.gradle.jvmargs="-Xmx4096m -Dfile.encoding=UTF-8"` → `BUILD SUCCESSFUL` (`WidgetLaunchResolverTest`: 3/3, `WidgetPresentationTest`: 4/4, `WidgetSnapshotEvaluatorTest`: 7/7, R8 `minifyProductionReleaseWithR8` OK). *(Nota: o daemon padrão com `-Xmx2048m` de `gradle.properties` entrou em thrashing no R8 e foi substituído por `-Xmx4096m` na invocação sem alterar `gradle.properties`.)*

- **Riscos e o que não foi testado aqui:**
  - **Não testado visualmente em execução:** não havia emulador Android conectado (`adb devices` vazio) nem foram geradas capturas de tela dos 6 tamanhos no simulador iOS / launcher Android, nem teste interativo de VoiceOver / TalkBack, `Dynamic Type` (`AX1+`), `fontScale >= 1.3`, troca de idioma em runtime ou disparo real do alarme de 4 h em aparelho. Fica pendente para a etapa de validação visual/QA (Davi + Renan).

### Aderência ao plano (Mateus — `MATCHES PLAN`)
- Veredito: **`MATCHES PLAN`**. Todas as 6 condições obrigatórias implementadas e escopo contido na Etapa 2.

### Auditoria Visual de Código (Davi — Rodada 1)
- Sem aprovação visual final até ver telas/capturas rodando. Desvios apontados para correção:
  1. **Android `Fresh4x1` (`LagCheckGlanceWidget.kt:467`):** `maxLines = 1` no veredito trunca `"EU EVITARIA RANKED AGORA"` / `"I'D AVOID RANKED RIGHT NOW"`; permitir `maxLines = 2` e ajustar padding/thumb quando altura for `40–56 dp`.
  2. **iOS `LagCheckMarkTemplate` (`LagCheckMarkTemplate.imageset/lagcheck-mark.svg`):** 2 paths sobrepostos viram bloco sólido no modo `template`; criar SVG com recorte (*knockout* / `evenodd`) real do check.
  3. **Android `Fresh2x2` (`LagCheckGlanceWidget.kt:306-328`):** `defaultWeight()` separa região e horário para pontas opostas; unificar em um único `Text("$prefix · $time")`.
  4. **iOS `Dynamic Type` (`AX1+`):** dupla escala (`NLTypography` `relativeTo:` + tamanhos base aumentados no `isA11yLarge` + ternário `isA11yLarge ? 28 : 28`). Manter tamanhos base constantes e usar `isA11yLarge` só para adaptações estruturais.
  5. **Polimentos:** remover repetição do título dentro de `ThumbnailCard` em `systemMedium` e `4×2`; espaço em `"${ping} ms"` no `Fresh2x1`; encurtar `widget.expired.inline` (`pt-BR`/`es`); usar scrim com raio `8dp` no `ThumbnailCard` e cantos arredondados consistentes no `FullBleedBackdrop` em API 26–30.

### Auditoria Independente (Renan — Rodada 1: `FIX` / `NOT VERIFIED`)
- **`[FIX]` Android Release R8 (`apps/android/gradle.properties` / `shared/scripts/android-release.sh`):** `minifyProductionReleaseWithR8` entrou em thrashing com `-Xmx2048m`; `android-release.sh` não passa `-Xmx4096m`.
- **`[FOLLOW-UP]` Android `Fresh4x1`:** altura interna (~64 dp) vs bucket mínimo `40.dp` e `longSub` em `Neutral4x1` `maxLines = 1`.
- Código e testes unitários (`259 + 89` Android; `247 + 24 + 70 + 91` iOS) e build/bundle iOS (`NolaggyDesign/*.ttf`, `Assets.car`, `LC_RPATH`) verificados localmente; prova visual em tela aberta e aparelho físico pendentes.

### Correção da Auditoria — Rodada 1 (Camillo — 20/12/2026)

- **Correções aplicadas:**
  1. **Gradle Release R8 (`apps/android/gradle.properties`):** `org.gradle.jvmargs` elevado de `-Xmx2048m` para `-Xmx4096m`, validado sem flag manual de heap na CLI (`:app:assembleProductionRelease` -> `BUILD SUCCESSFUL` em 1m 21s).
  2. **Android `Fresh4x1` & `Neutral4x1` (`LagCheckGlanceWidget.kt`):** `Fresh4x1` com `maxLines = 2` no veredito (`10.5.sp`), `padding(vertical = 4.dp)` e thumb `32×42 dp` (`18×12 dp` marca); `Neutral4x1` com `padding(vertical = 4.dp)`, bloco `32×42 dp` e `longSub` `maxLines = 2`.
  3. **iOS `LagCheckMarkTemplate` (`LagCheckMarkTemplate.imageset/lagcheck-mark.svg`):** paths combinados em um único `<path fill="#000000" fill-rule="evenodd" ...>` para preservar o recorte no modo template da Lock Screen.
  4. **Android `Fresh2x2` (`LagCheckGlanceWidget.kt`):** `metaLineShort` unificado em um único `Text(maxLines = 1)` à esquerda do badge (removido `defaultWeight()` que separava região e horário).
  5. **iOS `Dynamic Type` (`LagCheckWidget.swift`):** removidas as escalas manuais duplicadas por `isA11yLarge` (mantendo tamanhos base constantes em `NLTypography(..., relativeTo:)` e usando `isA11yLarge` somente para adaptações estruturais em `systemSmall`/`systemMedium`/`systemLarge`).
  6. **Polimentos Davi (#6, #8, #9, #10):** título duplicado removido de `ThumbnailCard` em `systemMedium` (iOS) e `4×2` (Android); `"$ping ${unit}"` com espaço em `Fresh2x1`; `widget.expired.inline` encurtado em `pt-BR` (`"Lagcheck · Expirou · Toque p/ testar"`) e `es` (`"Lagcheck · Expiró · Toca p/ probar"`); `widget_scrim_thumb.xml` com raio `8dp` aplicado em `ThumbnailCard` (`4×2`).

- **Validação após a última edição:**
  - **iOS:** `xcodegen generate` OK; `xcodebuild test ... NolaggyUnitTests` OK (`WidgetTelemetrySnapshotTests` 8/8 passaram via `test-without-building`); `xcodebuild build ... Nolaggy` OK.
  - **Android:** `./gradlew --stop && ./gradlew :core:domain:jvmTest :app:testProductionDebugUnitTest :app:assembleProductionDebug :app:assembleProductionRelease` (sem `-Dorg.gradle.jvmargs` na CLI) → `BUILD SUCCESSFUL` (`WidgetLaunchResolverTest` 3/3, `WidgetPresentationTest` 4/4, `WidgetSnapshotEvaluatorTest` 7/7, 0 falhas).
- **Pendente para QA/Visual:** capturas em simulador iOS / emulador Android / aparelho físico (não executadas neste ambiente).

### Reconferência de aderência (Mateus — Rodada 1: `MATCHES PLAN`)
- Veredito: **`MATCHES PLAN`**. Ajustes da Rodada 1 (`gradle.properties` `-Xmx4096m`, `widget_scrim_thumb.xml`, `Fresh2x1`/`Fresh2x2`/`Fresh4x1`/`Neutral4x1`/`ThumbnailCard`, `LagCheckMarkTemplate` `evenodd`, remoção de dupla escala em `Dynamic Type` e `widget.expired.inline`) estritamente no escopo da Etapa 2 e sem regressões.

### Reauditoria Visual de Código (Davi — Rodada 1: `CONFORME COM A SPEC`)
- Veredito em código e recursos: **`CONFORME COM A SPEC`** (todos os bloqueios apontados na Rodada 1 resolvidos).
- **Aprovação visual final do Davi:** **PENDENTE** de ver capturas reais rodando em simulador/emulador/aparelho físico nos 6 formatos iOS (`AX1`/`AX3` e Lock Screen `LagCheckMarkTemplate`) e 6 grades Android (`"EU EVITARIA RANKED AGORA"` em `4×1`/`2×1` e `fontScale >= 1.3`).
- Notas menores para observar no QA visual: `FullBleedBackdrop` em Android < 12 (`2×2`), `widget.expired.inline` em inglês (`37` chars) e `Fresh2x1` linha `213` (`11.sp` redundante).

### Reauditoria Independente (Renan — Rodada 2: `PASS` local / `NOT VERIFIED` tela aberta)
- Veredito: **`PASS`** em leitura de código, testes unitários (`259 + 89` Android; `247 + 24 + 70 + 91` iOS) e builds Debug + Release R8 (`:app:assembleProductionRelease` sem flag manual de heap); **`NOT VERIFIED`** para prova visual em tela aberta, `Dynamic Type`/`fontScale`, VoiceOver/TalkBack e ciclo temporal ao vivo em aparelho físico.

### Validação no Simulador iPhone 17 Pro — Pós-revisão do Luiz (20/12/2026)
- **Achados corrigidos pelo Camillo após captura ao vivo:**
  1. `LagCheckWidget.swift`: `fullBleedBackdrop`, Hero do `systemLarge`, `thumbnailCard` e `accessoryRectangular` isolados com `Color.clear.overlay { Image(...) }.clipped()` para impedir o bitmap `480×300` de expandir a largura do `systemSmall`; `thumbnailCard` do `systemMedium` ajustado para `90×122`.
  2. `WidgetTelemetrySnapshot.swift` (`WidgetPresentationFormatter.formattedClockTime`) + `LagCheckWidget.swift`: horário curto factual (`01:31`) no lugar de `Text(..., style: .relative)` (que exibia `"há 4 min e 4 seg"` e espremia `"São Paulo"` para `"..."`), simplificando a timeline para 2 entradas (`now` e `+4h`).
  3. Contraste no topo sobre capa: scrim `0.56 → 0.76 → 1.0` (`#8F0B0D10` / `#C20B0D10` / `#FF0B0D10` no Android) e subtítulo sobre capa em `NLColor.textPrimary.opacity(0.78)` (`#C7F4F5F7` no Android `Fresh2x2`).
- **Verificação conjunta após reinstalação (`Nolaggy.app` / `LagCheckWidget.appex` `Dec 20 01:37:15`, `iPhone 17 Pro`):**
  - **Davi:** **`systemSmall` aprovado visualmente na tela aberta** (`COUNTER-STRIKE 2`, `PC (est.) · 01:31`, badge `[!]`, `16 ms`, pílula `↻ Testar` e `CONDIÇÕES INSTÁVEIS`).
  - **Mateus:** **`MATCHES PLAN`**.
  - **Renan:** **`PASS`** (código, suítes `--rerun-tasks`, R8 e `systemSmall` iOS no simulador).

### Validação do `systemLarge` e Aspect Ratio no Simulador — Pós-revisão do Luiz (20/12/2026)
- **Achados corrigidos pelo Camillo após captura do `systemLarge`:**
  1. `LagCheckWidget.swift`: Hero do `systemLarge` ampliado para `152 pt` (`96 pt` em `isA11yLarge`), alinhado no topo (`.overlay(alignment: .top)`) para preservar cabeça/óculos da capa, e fundo sólido `.background(NLColor.deep)` na raiz de `systemLarge` e `systemMedium` para eliminar o material cinza do iOS 27 e a linha horizontal seca na base do Hero.
  2. `WidgetArtworkSnapshotWriter.swift` (`maxDimension = 480 px`) e `WidgetSnapshotStore.kt` (`MAX_ARTWORK_DIM = 360 px`, `RGB_565`, `<= 200 KB`): miniaturas passaram a preservar o aspect ratio original (sem crop landscape forçado sobre capas `3:4`).
- **Verificação conjunta após reinstalação (`Nolaggy.app` / `LagCheckWidget.appex` `Dec 20 01:44:49`, `iPhone 17 Pro`):**
  - **Davi:** **`systemLarge` aprovado visualmente na tela aberta** (`sim-large-v2.png` — Hero `152 pt` sem corte e sem emenda para `#0B0D10`, células `#15181E`, barra `#1E232B`; nota opcional futura: `JITTER 2ms` sem espaço vs `16 ms`); seguem pendentes de captura `systemMedium`, Lock Screen, demais estados/vereditos no iOS e Android Glance.
  - **Mateus:** **`MATCHES PLAN`** (inclusive orçamento IPC Android com `3:4` `270×360 RGB_565` = `~190 KB`).
  - **Renan:** **`PASS`** (`--rerun-tasks` `259 + 89` Android + `:app:assembleProductionRelease`, `247 + 24 + 70 + 91` iOS + build `Nolaggy`, e `systemSmall` + `systemLarge` iOS no simulador); **`NOT VERIFIED`** para `systemMedium`, Lock Screen, Android em emulador e aparelho físico.

### Sign-off (Lucas — 20/12/2026)
- **7 critérios:**
  - *Necessidade & Valor:* **OK** — cobertura completa de tamanhos iOS e Android (Glance) com clareza imediata de decisão, métricas no médio/grande e atalho `↻ Testar` nos pequenos.
  - *Coerência:* **OK** — tokens Dark Competitive UI, zero contornos, sem CTA roxo, `"Lagcheck"` e `"Teste"` preservados; paridade de horário factual `HH:mm` fechada entre iOS e Android.
  - *Experiência:* **`systemSmall` e `systemLarge` iOS aprovados em tela real**; faltam capturas de `systemMedium`, Lock Screen, estados neutro/expirado/sem capa e Android Glance em emulador/aparelho.
  - *Funcionamento E2E:* **Parcial** — unitários (`--rerun-tasks`), R8 Release, build `Nolaggy`/`LagCheckWidget` e `systemSmall` + `systemLarge` no simulador verificados; falta prova interativa dos demais formatos e aparelho físico.
  - *Qualidade / Prova:* **OK local + `systemSmall`/`systemLarge` simulador / Pendente demais tamanhos e aparelho físico** — Mateus `MATCHES PLAN`, Davi aprovou `systemSmall` e `systemLarge` em tela aberta, Renan `PASS` local + `systemSmall`/`systemLarge` / `NOT VERIFIED` demais formatos e aparelho físico.
  - *Simplicidade:* **OK** — `glance-appwidget:1.1.1` sem `glance-material3`, drawables XML leves (4 bytes IPC) + `RGB_565` com downscale, timeline iOS simplificada para 2 entradas.

## Sign-off

- **Lucas:** APPROVED WITH NOTES *(código, builds Debug/Release R8, suítes unitárias e `systemSmall` + `systemLarge` no simulador iPhone 17 Pro aprovados; faltam capturas de `systemMedium`/Lock Screen/Android e validação em aparelho físico antes de publicar)*
- **Luiz:** (release, publicação e produção)
