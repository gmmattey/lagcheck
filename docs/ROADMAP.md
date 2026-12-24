# Lagcheck — Roadmap, Backlog e Estado Atual

**2.2 com os ajustes do teste (iOS build 26, Android build 20) · 24/12/2026** · Plataforma fora do app, porta opcional, aviso de atualização, anúncio do Raio-X, VPN falsa no iOS e declaração de criptografia isenta. Validar em aparelho antes de promover.

**iOS 2.2 (25) enviado ao TestFlight em 23/12/2026** · Build de distribuição, sem a marca de teste interno. Upload confirmado pelo Xcode; processamento na Apple não conferido. **Antes de promover:** teste em iPhone, DebugView, dimensões no GA4, notas e capturas na ficha.

**Resultado rápido, resposta local e tela acesa em 23/12/2026** · [Decisão 197](DECISOES.md#decisão-197) · Handoff [ios-resultado-rapido.md](../.agents/handoffs/ios-resultado-rapido.md), branch `fix/ios-resultado-rapido`. O resultado do Rápido no iOS e no Android segue a estrutura do Completo; iOS e Android consultam `localhost` na sonda do roteador e mantêm a tela acesa só enquanto medem. Testado no simulador e em testes unitários; aprovado pelo Renan no código. **Falta:** aparelho físico, mais de um roteador (inclusive Windows), tela acesa no App Clip e investigar 21 testes de UI antigos que falham. Na mesma entrega: telemetria 2.2 ([Decisão 198](DECISOES.md#decisão-198)), falta DebugView e registrar as dimensões no GA4; e “Check” virou “Teste” na interface (Decisão 188).

**Widgets — Etapa 2 (redesign multi-tamanho) em 20/12/2026** · [Decisão 188](DECISOES.md#decisão-188) e [189](DECISOES.md#decisão-189) · Handoff [widget-etapa2-redesign.md](../.agents/handoffs/widget-etapa2-redesign.md) (`APPROVED WITH NOTES` local, sem commit/publicação). iOS passa a oferecer os 6 formatos (`systemSmall`, `systemMedium`, `systemLarge` + Lock Screen) com fontes oficiais, `LagCheckMarkColor`/`Template`, horário curto `HH:mm` (paridade com Android) e `jitterMs` opcional (`—` quando ausente). Android migra para Jetpack Glance `1.1.1` (`SizeMode.Responsive` nas 6 grades `2×1` a `4×4`), com `VerdictIndicatorBadge` por forma+cor, scrim direcional, `PendingIntent` único e pílula `↻ Testar` nos pequenos (`2×2`/`4×1`; chip `↻` no `2×1`). Validação visual no simulador `iPhone 17 Pro` aprovou o `systemSmall` e o `systemLarge` (`COUNTER-STRIKE 2 · PC (est.) · 01:31`); suítes unitárias (`259 + 89` Android; `247 + 24 + 70 + 91` iOS) e builds Debug + Release R8 (`-Xmx4096m` em `gradle.properties`) verdes. **Falta:** validação visual de `systemMedium`, Lock Screen, demais estados/vereditos e Android Glance em emulador/aparelho físico; próximo item na fila: troca global **"Check" → "Teste"** no restante do app (Decisão 188).

**Widgets — Etapa 1 (confiabilidade) em 20/12/2026** · [Decisão 188](DECISOES.md#decisão-188) e [189](DECISOES.md#decisão-189) · Handoff [widget-etapa1-confiabilidade.md](../.agents/handoffs/widget-etapa1-confiabilidade.md) (`APPROVED WITH NOTES` local, sem commit/publicação). Widgets de iOS e Android passam a aceitar jogos do catálogo remoto e Teste Geral com miniatura leve só de disco (`<= 200 KB`) ou fundo neutro, expiram pontualmente às 4 h sem rede, limpam o card em qualquer resultado inconclusivo/erro, preservam contexto real + analytics no iOS, disparam teste ao tocar no Android vazio/expirado e usam "Teste" no lugar de "Check". Suítes unitárias (`259 + 84` Android; `244 + 24 + 70 + 91` iOS) e builds locais verdes. **Falta:** prova visual, expiração 4 h e toque ponta-a-ponta em iPhone e Android físicos; na fila separada: **Etapa 2** (redesign multi-tamanho com Jetpack Glance) e troca global **"Check" → "Teste"** no app inteiro.

**Check mais curto e carga corrigida em 14/12/2026** · [Decisão 184](DECISOES.md#decisão-184) e [185](DECISOES.md#decisão-185) · Repouso com 60 medições a cada 350 ms; sob carga, o iOS e o Android medem só enquanto o download está ativo, por 20 portas. A carga baixa por 10 s, até 300 MB no Wi-Fi e 50 MB no celular ([186](DECISOES.md#decisão-186)), com a barra até o fim; o teste completo leva até cerca de 35 s. O site usa o mesmo ritmo no repouso. Implementado e testado localmente, PR rascunho [113](https://github.com/gmmattey/lagcheck/pull/113), sem publicação. Falta aparelho real em Wi-Fi e rede móvel.

**2.1 distribuída e correção no iOS em 12/12/2026** · PRs [110](https://github.com/gmmattey/lagcheck/pull/110) e [111](https://github.com/gmmattey/lagcheck/pull/111) na `main`.

- **Android 2.1 (18), publicado:** APK com anúncios no release [`android-v2.1-b18`](https://github.com/gmmattey/lagcheck/releases/tag/android-v2.1-b18) e AAB sem anúncios enviado à trilha `alpha` do Google Play. A revisão do Google não foi conferida. Testado em emulador.
- **iOS 2.1, TestFlight interno:** builds 23 e 24 como `Pronta para envio`. A App Store pública exibe a 2.0.
- **iOS, teste completo encerrado como “mudança de rede”:** relato em iPhone no Wi-Fi, 3 a 4 tentativas. O build 24 só aceita a troca quando interface ou gateway mudam, ou a conexão cai, por 2 s. Testes unitários passaram; **causa e correção ainda não confirmadas no aparelho**. Código na branch `fix/ios-falsa-troca-de-rede`. O Android não foi verificado para o mesmo problema.
- **Site:** publicado com a telemetria, a página do Raio-X, a privacidade atualizada e o download do APK 2.1 (PRs [82](https://github.com/gmmattey/landings/pull/82) e [83](https://github.com/gmmattey/landings/pull/83)).
- **Fichas das lojas:** textos da 2.1 preparados em pt-BR, inglês e espanhol, com instrução para o agente Dot. **Não aplicados.**
- **Pendente:** testar o build 24 e o Android em aparelho físico; revisão do Renan; segredo `ADMOB_NATIVE_XRAY_UNIT_ID`; recebimento dos eventos no GA4/Firebase; capturas do Raio-X; conferir declarações de anúncios e de segurança dos dados na Play.

As duas entradas abaixo registram a situação **antes** dessa distribuição.

**Telemetria em 12/12/2026** · Decisão 182 · Branch `feature/telemetria-funil`, sem push. Funil com o modo Rápido, correlação por jornada e tentativa e cancelamentos do iOS. Testes unitários de Android e iOS passaram; falta conferir o recebimento no DebugView do Firebase em aparelho.

**Preparação da 2.1 em 12/12/2026** · Branch `feature/diagnostics`, sem push, tag ou envio a loja. Reúne o catálogo remoto (Decisão 177), o Raio-X da conexão (178 a 180) e anúncios (181). Testes unitários de Android, iOS, Worker e scripts passaram neste Mac. O projeto iOS passa a `2.1`; o build vem da automação. **Antes de publicar:** criar o segredo `ADMOB_NATIVE_XRAY_UNIT_ID`; testar em iPhone e Android físicos; revisão do Renan; corrigir testes de interface já quebrados (`CheckCompletoResultUITests`, `DeepCheckJourneyUITests`); publicar `expanded-v1.json` para as versões antigas (HTTP 404 hoje); revisar política de privacidade e declarações das lojas; confirmar a situação da 2.0 na App Store.

**Google Play alpha em 07/12/2026** · Android **2.0 (17)** enviado à trilha `alpha` (teste fechado) pelo workflow `android-play-alpha.yml` ([run #9](https://github.com/gmmattey/lagcheck/actions/runs/47974768309), `success`, release `v2.0 (17)`, status `completed`), com `ValidationRelease`, anúncios desativados (`ADS_ENABLED=false`) e GA4 `testing`. Mesmo versionamento do APK oficial `2.0 (17)` e da versão 2.0 do iOS. O run #8 parou no teste de textos soltos, que acusava a marca `IGDB` como texto sem tradução; o teste foi corrigido sem mudar o app. A revisão do Google para o teste fechado e a instalação pela Play em aparelho físico seguem pendentes.

**APK Android oficial em 06/12/2026** · Release [`android-v2.0-b17`](https://github.com/gmmattey/lagcheck/releases/tag/android-v2.0-b17) publicada no GitHub Releases (`Lagcheck Android 2.0 (build 17)`, `isPrerelease: false`), com anúncios ativados em produção (`ADS_ENABLED = true`), auto-atualização habilitada, assinatura verificada (`SHA-256: d29b94b1fff24308c65e8098bfc759527dff5060955c5a1a3a0dd8dfded68482`) e notas comerciais geradas desde a `1.3 (build 14)`.

**Catálogo e App Store em 06/12/2026** · Decisão 172 · O catálogo local passa de 213 para 233 jogos. A revisão 3 traz 17 títulos para PC, dois para Xbox One e um com disponibilidade em iOS e Android. Restam 2.432 candidatos da triagem inicial. A atualização por arquivo estático foi validada localmente com os leitores dos dois apps. O endpoint de produção ainda retornava HTTP 404 na consulta. Os criativos en-US da 2.0 (22) foram aprovados com a capa A (Decisão 173), e a 4ª captura (`Jogos`) foi atualizada sem contagem fixa nos três idiomas (`Find your game before you queue`, `Busque seu jogo antes da fila`, `Busca tu juego antes de la cola`). No App Store Connect, a versão **2.0 (Build 1)** foi **enviada para revisão da Apple em 06/12/2026 às 20:56 BRT (`Aguardando revisão`, lançamento automático após aprovação)** com textos, 30 capturas, novos **Cabeçalhos** (`3840 × 1646`, área segura `1646 × 661`, sem mockup), **Resultados da busca** limpos (`0 de 1`), **Clipe de app** preenchido (`1800 × 1200`, ação `Abrir`) nos três idiomas, vídeo antigo removido de `pt-BR` e **Privacidade do app** publicada (8 tipos de dados, sem tracking). A App Store pública ainda exibe a 1.2 até a aprovação.

**Catálogo mobile em 06/12/2026** · Decisão 171 · Versão local 1.5 (19) com os 124 jogos atuais e 89 complementares. IDs, plataformas e arquivos conferidos nos dois pacotes. Busca local, confirmação e entrada na medição testadas no simulador iPhone 17 Pro e no emulador Android 16. Arquivo estático validado localmente. A publicação do site, o uso comercial do IGDB e os testes em aparelhos físicos seguem pendentes.

**Anúncios em 06/12/2026** · [Decisão 170](DECISOES.md#decisão-170) · iOS e Android limitam os pedidos a um por posição a cada cinco minutos na sessão. O Histórico deixa a nota de armazenamento acima da publicidade. A reserva durante o carregamento não recebe toques e desaparece em caso de falha. Builds locais e testes em simulador e emulador. Ainda sem validação em aparelhos físicos ou publicação dos apps.

**Boas-vindas em 06/12/2026** · [Decisão 169](DECISOES.md#decisão-169) · iOS e Android apresentam a rota de referência, os modos Rápido e Completo e o Acesso Rápido em três etapas. Pular e Entendi concluem a apresentação uma vez para quem instala ou atualiza. Nome sob o ícone corrigido para Lagcheck. Validação local em simulador e emulador, sem publicação nem homologação física.

**Modos de teste em 06/12/2026** · [Decisão 168](DECISOES.md#decisão-168) · Desenvolvimento local no iOS e Android. O Rápido mede a rota em repouso por até 20 segundos e fica fora do Histórico. O Completo continua como padrão, com repouso, carga e veredito. Ambos mantêm o mapa e exibem a faixa de resposta do Wi-Fi quando medida. Ajustes salva o padrão. Uma troca no Início ou na confirmação do jogo vale para aquela sessão. Validação em simulador e emulador. Falta homologar em aparelhos físicos. Sem publicação.

**Histórico em 06/12/2026** · [Decisão 167](DECISOES.md#decisão-167) · iOS e Android em desenvolvimento local. A última medição ganha destaque até haver três testes comparáveis. Depois, o gráfico de evolução abre no topo e permite comparar testes. A região acompanha o registro salvo. Validação local com dados de teste no iPhone 17 Pro simulado e Android 16 emulado. Pendente em aparelhos físicos. Sem publicação.

**Jornada mobile em 06/12/2026** · [Decisão 166](DECISOES.md#decisão-166) · Implementação local em iOS e Android. O Início permite testar em um toque pelos três atalhos. Jogos pede confirmação, mostra Acesso Rápido antes de Recentes sem repetir os atalhos e combina busca, plataforma, histórico e ordenação. Histórico prioriza os últimos testes. A prévia de compartilhamento usa a capa do IGDB. Validação em simulador e emulador, com homologação em aparelhos físicos pendente. Sem publicação.

**Resultado e idiomas em 06/12/2026** · Em alertas de oscilação com pico medido, a tela compara o ping típico e o maior atraso. A regra do veredito foi preservada. Revisados os textos do duelo, da acessibilidade, do widget e do App Clip. Verificação de chaves e argumentos em PT-BR, inglês e espanhol. Testes locais de unidade em iOS e Android. Falta revisão visual completa nos três idiomas.

**Atualização de governança em 06/12/2026** · Bruno assume a direção de experiência, voz e arte. [Decisão 165](DECISOES.md#decisão-165) · Consulta por tema disponível para os quatro especialistas. [Inteligência de produto](INTELIGENCIA-DE-PRODUTO.md) · [Decisão 164](DECISOES.md#decisão-164)

**Fonte de diagnóstico:** Auditoria da Missão 00 (fatos verificados no repositório e suítes locais)

---

## 1. Estado Atual por Plataforma

A marca Premium Gaming aprovada na Decisão 162 foi aplicada aos recursos do iOS, do App Clip, do Android e dos protótipos Windows em desenvolvimento.

Diferenciação explícita entre o que existe no código (**Implementado**), o que tem cobertura automatizada (**Testado**), o que passou por prova em hardware/ambiente real (**Homologado**) e o que está entregue aos usuários (**Publicado**).

| Plataforma | Implementado | Testado (automatizado) | Homologado (prova física / real) | Publicado / Tags |
| :--- | :--- | :--- | :--- | :--- |
| **Motor KMP (`:core:domain`)** | `readiness-v3.0`, `deep-load-impact-v5`, `load-transfer-v4`, `sample-quality-v3`, `spike-pattern-v3`, `stability-summary-v2`, `root-cause-v2`, `use-cases-v1` | `22` arquivos de teste (`6` `commonTest` + `16` `jvmTest`); artefatos pré-compilados (`XCFrameworks/debug`, `dist/js`, JVM) | Paridade lógica validada por vetores normativos; prova física das regras v3 pendente nos apps | Consumido em produção por iOS, Android e Site; Windows em protótipo |
| **iOS (`apps/ios/`)** | 4 abas, Check UDP + carga HTTP, mapa, histórico SwiftData, share (cards + vídeo 14s), PDF, Widget, App Clip, Spotlight/Intents, Host Duel, AdMob Native + UMP, Firebase Analytics | `60` arquivos de teste (`30` Domain, `8` Application, `2` Design, `17` Infrastructure, `3` UI) | Simulador validado em entregas anteriores; **prova em iPhone físico pendente** para Decisões 135, 136 e 147 | Tag mais recente: `ios-v1.2-b13`; `project.yml` em `1.1 (12)` |
| **Android (`apps/android/`)** | 4 abas, Check UDP + carga HTTP + rádio Wi-Fi, catálogo remoto `ETag`, histórico JSON, share (cards + vídeo 14s), PDF, Widget, auto-updater (`directApk` vs Play), Host Duel, AdMob Native + UMP, Firebase Analytics | `13` arquivos unitários em `app/src/test` + suítes `:core:*`. **`app/src/androidTest` inexistente** (0 testes instrumentados) | Emulador validado em entregas anteriores; **prova em Android físico pendente** para Decisões 135, 136 e 147 | Tag mais recente: `android-v1.3-b12` (Play `alpha` sem ads; APK GitHub com ads) |
| **Windows (`apps/windows/` + `engine-host`)** | WinUI 3 redesenhado (Decisões 190–195): Início, Jogos e Neste PC, teste rápido e completo, resultado e detalhes, histórico e comparação, squad com QR, Raio-X, Duelo, bandeja e lembrete; motor `lagcheck-engine-v2` com catálogo remoto e capas IGDB | `LagCheck.WinUI.Tests`, `:engine-host:test` e `:desktop:test`, com CI `windows-validate` no GitHub | **0.4.0 publicada em 20/12/2026 como prévia; PR #118 em rascunho; rodou em PC com Windows no cabo e atualizou da 0.3.0 com histórico preservado; Wi-Fi, troca de rede, suspensão, atualização da 0.1.0 e escalas sem teste** | GitHub Releases `windows-v0.4.0` (commit a80c7b4) |
| **Worker (`apps/worker/`)** | `GET /v1/load`, `POST /v1/telemetry`, além de rotas legadas fora do contrato (`/v1/waitlist`, `/v1/click`, `/v1/visit`, `/v1/report/test`, `/artwork/games/*`, cron Workers AI) | `59/59` testes `node --test` passando (executados em 2026-11-27) | Em produção (`nolaggy-deep-check`) | Publicado em Cloudflare Workers |
| **Site (`pages/lagcheck`)** | Landing, guias de jogos/plataformas, blog, status, comparador de operadoras, `/check`, `/squad`, `/v1/approx-location`, `/api/catalog-v3.json`, `/api/status`; consome `lagcheck-engine` JS | Suítes `vitest`, `astro check` e `check-site.mjs` presentes (não executadas nesta missão) | Publicado no domínio `lagcheck.signallq.com` | Publicado em Cloudflare Pages |

---

## 2. Estratégia de Testes

- **Domínio KMP (`:core:domain`):** Toda regra de veredito, score, carga, picos ou estabilidade exige vetores normativos em `commonTest`/`jvmTest` antes de qualquer alteração nos apps.
- **Clientes Mobile (iOS e Android):**
  - *Unitários / Contrato:* Obrigatórios a cada entrega (`NolaggyUnitTests` no iOS; `:core:domain:allTests` e `:app:testProductionDebugUnitTest` no Android).
  - *Instrumentados / UI:* iOS possui 3 arquivos em `NolaggyUITests`; Android precisa estabelecer cobertura mínima de smoke test em `androidTest` (Missão 04).
  - *Aparelho Físico (Gate Obrigatório):* Simulador/emulador não valida UDP real, troca Wi-Fi ↔ 4G/5G, permissões de rádio, UMP/AdMob ou ciclo de vida em background. Nenhuma versão avança para distribuição sem prova física registrada.
- **Windows:** `LagCheck.WinUI.Tests` (contrato NDJSON, persistência, estabilidade) + `:engine-host:test` + conferência visual em Windows real (100%–200% DPI).
- **Worker & Scripts:** `npm test --prefix apps/worker` e `python3 -m unittest discover -s shared/scripts/tests -v` via CI (`analytics-ci.yml`).

---

## 3. Roadmap Oficial (Missões 01–08)

| Missão | Nome | Objetivo | Critério de saída | Status |
| :--- | :--- | :--- | :--- | :--- |
| **01** | **Foundation** | Consolidar modelo operacional por missões, fontes únicas de verdade, roadmap, backlog e Obsidian | Documentação coerente, instruções centralizadas, zero código alterado | **Concluída** |
| **02** | **Integrity** | Corrigir desvios comprovados de telemetria, check geral, marca, segurança `Secrets.plist` e preparar prova física | Correções implementadas e testadas; `GEMINI_API_KEY` revogada (27/11/2026); **homologação física pendente** | **Implementada / Testada** |
| **03** | **Cleanup** | Eliminar código morto no iOS (Gemini Booster, views mortas), Android e rota `/v1/visit` no Worker; mapear catálogo | Código morto removido e testado; Worker/catálogo mapeados; **homologação física pendente** | **Implementada / Testada** |
| **04** | **Reliability** | Criar smoke tests instrumentados (`androidTest`) no Android e CI automatizado para Windows | `6/6` `androidTest` no emulador; `.github/workflows/windows-ci.yml` criado (não executado remotamente); `:core:domain:allTests` verde | **Implementada / Testada** |
| **05** | **Experience** | Avaliar experiência real (iOS/Android/Site), corrigir UI tests iOS e propor evolução de jornada, 64s, catálogo, NAT e métricas | UI tests PT/EN corrigidos; capturas reais coletadas; proposta consolidada | **Reconciliada pela 05A** |
| **05A** | **Production Baseline** | Investigar divergência da captura iOS na Missão 05, estabelecer baseline de produção (`1.2`) e regra de rastreabilidade | Causa comprovada (`DerivedData` `1.0.3 (9)`), build isolado capturado (`ios_m05a_home.png`), governança atualizada | **Concluída** |
| **05B** | **Experience Refinement** | Compactar Favoritos vazios e tirar I/O da Main Thread no Android; baseline progressivo; early-exit pré-leitura; eventos GA4; corrigir share UI test iOS | Home iOS preservada; `androidTest` `8/8`; `CheckCompletoResultUITests` `4/4`; `NolaggyUnitTests`, `:core:*` e APK verdes | **Implementada / Testada** |
| **06** | **Release** | Enviar `iOS 1.3 (16)` ao TestFlight e `Android 1.4 (15)` ao Google Play Alpha; preparar APK oficial `1.4 (16)` (com AdMob prod); auditar privacidade e site | `iOS 1.3 (16)` no TestFlight e iPhone 17; `Android 1.4 (15)` no Play Alpha; APK oficial `1.4 (16)` preparado; **homologação física e autorização de publicação pendentes** | **Em Homologação (TestFlight + Play Alpha + APK Oficial Preparado)** |
| **07** | **Desktop** | Homologar o redesenho do Windows em PC real (cabo e Wi-Fi, troca de rede, suspensão, DPI 100–200%, atualização da versão antiga) e decidir Exportar PDF e assinatura do instalador | Capturas com versão, commit e máquina; pronto para eventual autorização | Em andamento (PR #118) |
| **08** | **Growth** | Evoluir retenção, compartilhamento viral, ASO e comparador de operadoras com base em métricas reais | Experimentos mensuráveis no funil sem quebrar custo zero ou integridade diagnóstica | Planejada |

---

## 4. Backlog Priorizado (Insumos da Missão 00)

> **Regra de classificação:** Achados observados em código estão marcados como **Fato verificado**. Riscos potenciais de segurança/privacidade ainda não explorados em runtime estão classificados como **Hipótese** até comprovação.

### Missão 02 — Integrity (Implementada / Testada · Homologação física pendente)
- **[Concluído · Segurança iOS]** `Secrets/Secrets.plist` removido de `apps/ios/project.yml` e `Nolaggy.xcodeproj`; **`GEMINI_API_KEY` revogada pelo Luiz em 27/11/2026** (sem geração de nova chave).
- **[Concluído · Android]** Corrigido `analyticsGamePlatform` (`Platform.MOBILE -> "mobile"`) em `ProductAnalytics.kt` / `MainViewModel.kt` com teste de regressão em `ProductAnalyticsEventTest.kt`.
- **[Concluído · Android]** Unificado `onStartGeneralCheck` em `MainActivity.kt` para usar `viewModel.startGeneralCheck()` (`OfficialGameCatalog.genericGaming`), com teste em `GeneralCheckContractTest.kt`.
- **[Concluído · Android]** Removidas funções mortas em `VerdictScreen.kt` e excluído `LagCheckDiscordCardExporter.kt`; compartilhamento consolidado em `ShareMediaRenderer`.
- **[Concluído · iOS]** Atualizado `LagCheckClip.swift` para wordmark oficial `"Lagcheck"`.
- **[Pendente · Hardware físico]** Executar roteiro de homologação física (Wi-Fi, 4G/5G, consentimento, carga, troca de rede, cancelamento, ciclo de vida, AdMob/UMP, telemetria, compartilhamento) em iPhone e Android reais.

### Missão 03 — Cleanup (Implementada / Testada)
- **[Concluído · iOS]** Removida pilha morta do Gemini Booster (6 arquivos + wiring em `DeepCheckFeatureView`/`CheckCompletoResultView`/`VocabularyGuardrail`) e 3 views/exportadores mortos (`DeepCheckResultView`, `DeepCheckDetailsView`, `LagCheckDiscordCardExporter`) + stub `startBackgroundQuickCheck()`.
- **[Concluído · Android]** Removido fluxo morto `Screen.NetworkCockpit`, `NetworkReportPdfExporter`, composables `HomeTopBar`/`SecondaryScreenHeader`/`GameArtworkView`, `setSelectedConnectionType`, `reminderEnabled()`, drawables obsoletos e deps `ui.tooling`.
- **[Concluído · Worker]** Removido endpoint no-op `/v1/visit`; preservados `/v1/load`, `/v1/telemetry`, `/v1/click`, `/artwork/games/*`, `WAITLIST_KV` e `/v1/waitlist` (pendente atualização de `privacy/index.astro` no site).
- **[Pendente · Missão 05]** Consolidar catálogo único (site `124` jogos vs apps `56` vs desktop/worker `54`, `ruleVersion` `2026.09.08.1` → `2026.11.14.1` e `assetBaseURL`).

### Missão 03 — Cleanup
- **[Fato] Pilha Gemini Booster morta no iOS:** Remover `GeminiConnectionBoosterService.swift`, `ConnectionBoosterCoordinator.swift`, `ConnectionBoosterSheet.swift`, `BoosterComponents.swift`, `ConnectionBoosterTests.swift` e desacoplar `DeepCheckFeatureView.swift`.
- **[Fato / Hipótese de segurança] `Secrets/Secrets.plist` no bundle iOS:** Verificar dependências residuais de `Secrets/Secrets.plist` em `apps/ios/project.yml` e removê-lo se pertencer apenas ao Gemini morto (*hipótese: exposição desnecessária de chaves em bundle se houver valor configurado*).
- **[Fato] Telas mortas no iOS:** Limpar `DeepCheckResultView.swift`, `DeepCheckDetailsView.swift`, `ResultFeatureView.swift` e `QuickCheckBackgroundMeasurement.swift` (stub vazio), mantendo apenas a casca necessária em `QuickCheckFeatureView.swift`.
- **[Fato / Hipótese de privacidade] Worker fora do contrato:** Remover `/v1/waitlist` (`WAITLIST_KV` com e-mail/PII — *hipótese de risco de privacidade/conformidade caso dados ainda existam em produção*), `/v1/click`, `/v1/visit`, `/v1/report/test`, `/artwork/games/*` e cron `growth-intelligence.js` após checar referências no site (`pages/lagcheck`).
- **[Fato] Catálogo e regras legadas:** Alinhar ou limpar `apps/worker/catalog/catalog-v3.candidate.json` (`*-2026.09.08.1`) e avaliar remoção de `DeepCheckLoadImpactRuleV1` se não for mais necessária para compatibilidade histórica.

### Missão 04 — Reliability (Implementada / Testada · CI Windows não executado remotamente)
- **[Concluído · Android]** Criados `LagCheckAppSmokeTest.kt` e `VerdictAndHistorySmokeTest.kt` em `apps/android/app/src/androidTest`; `6/6` aprovados no emulador `signallq_validacao` (`1m 6s`).
- **[Concluído · Windows CI]** Criado `.github/workflows/windows-ci.yml` (`LagCheck.WinUI.Tests` + build WinUI + `:engine-host:test` + `:desktop:test`). Executado no GitHub Actions no PR #118.
- **[Concluído · KMP]** `:core:domain:allTests` (JVM, iOS Simulator Arm64, JS Browser e JS Node) + `:engine-host:test` + `:desktop:test` aprovados (`41s`).
- **[Concluído · Processo]** Estratégia de validação em 3 níveis documentada em `.agents/WORKFLOW.md`.
- **[Insumo · Missão 05]** `CheckCompletoResultUITests` (UI test pré-existente no iOS) falhou no simulador e precisa de alinhamento na Missão 05.

### Missão 05 — Experience
- **[Fato] NAT fixado em `false` no iOS:** Avaliar ativação ou remoção do indicador em `CheckCompletoResultDomain.swift:200` (`natEvaluated = false`).
- **[Hipótese de produto] Duração do Check (~64s):** Monitorar taxa de abandono após Decisão 135 (60 probes por fase) para decidir se há necessidade de ajuste de UX na espera.

### Missão 07 — Desktop
- **[Fato] Acoplamento `:engine-host` → `:desktop`:** Extrair scanners/preferências para módulo não-UI próprio e aposentar a UI Compose Desktop (`0.1.0`).
- **[Fato] GA4 inativo e auto-update parcial no WinUI:** Decidir ativação de `Ga4Config` no empacotamento WinUI e suporte a download/instalação de release no `DiagnosticEngineClient`.
