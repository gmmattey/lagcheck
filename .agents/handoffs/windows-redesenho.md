# Handoff — Redesenho do Lagcheck Windows

**Status:** In review — falta a prova em Windows
**Tipo:** Delivery
**Trilha:** Standard
**Architecture review:** sim — muda o contrato entre app e motor (`lagcheck-engine-v2`), ajusta carga/Raio-X no cabo e traz o catálogo remoto ao Windows.

Plano revisado em 20/12/2026 pelo Camillo após o parecer `BLOCKED` do Mateus. Não há Windows nem .NET neste Mac: toda lógica, persistência e regra vão para Kotlin testável aqui; o C# fica restrito a telas e sensores do sistema.

## Objetivo

O Windows passa a entregar as 25 telas aprovadas (Decisões 190 e 191), com catálogo remoto (Decisão 177), carga no cabo de até 300 MB (Decisão 192), Raio-X no cabo e contrato fechado `lagcheck-engine-v2`, sem quebrar o Android publicado nem o WinUI entre etapas.

## Escopo

- **Dentro:** catálogo remoto no Windows, **sem nenhum jogo embutido** (Decisão 193); imagens IGDB com cache e crédito; classificação local em "Neste PC"; seletor de servidor e mapa; Teste Completo (300 MB no cabo sem limite) e Teste Rápido (20 s); Resultado e Detalhes vindos do motor; Histórico v2 (migração v1→v2), comparação e compartilhamento; Raio-X (Servidor, Minha rede com cabo, Internet, alvos salvos e histórico); Acesso Rápido (3 vagas); Ajustes, boas-vindas e estados; Duelo, bandeja e lembrete; retirada de Galeria, grade de widgets, notícias, capturas da loja, requisitos, ficha técnica e atalhos soltos.
- **Fora:** sessão de jogo (piloto); leitura de jogos da Riot; número da loja na rota do catálogo; mudança de score, veredito, limiares ou regras do Android/iOS; alteração em `MainViewModel.kt`; publicação.

## O que já existe

O Windows conversa com o motor por processo local (`apps/android/engine-host`), que já depende de `core:domain`, `core:session`, `core:desktop` e `core:catalog` (via `core:session`).

| Peça | No código compartilhado | No Windows hoje |
| --- | --- | --- |
| Teste completo | `CheckOrchestrator` (`CheckEnvironment` já separa `isWiFi` e `isMetered`; linha 160 usa `env.isWiFi && !env.isMetered`) | ligado sem sensor real; carga no cabo cai para 50 MB |
| Teste rápido | `QuickCheckOrchestrator` (`QuickCheckStage`, `QuickCheckResult`) | não ligado |
| Servidor | `RemoteRegionRule` e `RegionArea` em `core:domain`; `MeasurementPlanner` e `RegionalPreReadCoordinator` em `core:session` | região fixa do catálogo embutido |
| Catálogo remoto | `RemoteCatalogV2` em `core:domain`; `LagcheckCatalogMapping` em `core:catalog`; download/cache em `LagcheckCatalogRepository` (`app`) | embute `catalog-base.json` com **124 jogos (99 de PC)** e `game-server-regions.json` |
| Raio-X | `DiagnosticsInternetCoordinator` (`core:session`), `DiagnosticsProber` e `GatewayProber` (`core:network`); `LocalNetworkReporter` é só do `CockpitPresenter` | não ligado; `DiagnosticsProber` e `GatewayProber` rejeitam `ETHERNET` |
| Textos e resumo | `ReadinessPresenter` e `LagCheckEngine.stabilitySummary` (`core:domain`) | WinUI duplica regras em `Verdicts.cs`, `DiagnosticPage.cs` e `NetworkStabilitySummary.cs` |
| Histórico e alvos | `HistoryRepository` e `DiagnosticsRepository` em `app` | `SessionHistoryPersistence.cs` (v1) em C# |
| Troca de rede / suspensão | — | sem sensor do Windows nem envio de `cancel` |
| Bandeja e lembrete | — | não existem |

## Desenho técnico

### 1. Catálogo remoto e imagens IGDB (sem quebrar Android publicado)

- **Alternativa menor no Android:** extrair o cliente HTTP e cache puro de `LagcheckCatalogRepository` para `core:catalog` (`RemoteCatalogClient`), parametrizado por `initialPages`, `maxCachedGames` e política de erro/página. `LagcheckCatalogRepository` em `apps/android/app` vira um wrapper fino que mantém exatamente a assinatura atual, `INITIAL_PAGES = 4`, `MAXIMUM_CACHED_GAMES = 2_000` e os testes de `LagcheckCatalogRepositoryTest` intactos. **`MainViewModel.kt` não é alterado.**
- **Consumo no Windows (`engine-host`):**
  - Baixa todas as páginas (`initialPages = Int.MAX_VALUE`, hoje 12 páginas / ~556 jogos), sempre com **`pinned = emptySet()`** — nenhum ID de jogo instalado é consultado em `/v2/catalog/games/{id}`.
  - Só grava novo cache quando a paginação chegar até `nextCursor == null` sem erro em nenhuma página; se qualquer página falhar, mantém o cache completo anterior intacto.
  - Só aceita `304 Not Modified` na página 1 quando o cache atual em disco já estiver completo (`nextCursor == null`); se o cache for parcial, força carga inteira.
  - Cache renovado a cada 24 h; vencido e offline continua valendo (`status = "stale"`); sem cache e sem rede retorna estado `cacheMissing` para a tela exibir erro com "Tentar de novo".
- **Imagens:** somente `https://images.igdb.com/...` já validadas por `RemoteCatalogV2`, baixadas sob demanda por lote (respeitando `artworkDownloadEnabled`), gravadas em cache local do Windows e entregues à UI apenas como caminho de arquivo local. Crédito IGDB visível nas telas que exibem capa do catálogo (Decisão 190).
- **Sem jogo embutido (Decisão 193):** saem `catalog-base.json` (`engine-host` e `desktop`), a cópia de `game-server-regions.json` no `engine-host`, `OFFLINE_TITLES`, `STEAM_APP_TO_CATALOG` e qualquer lista de jogos no código. Jogos, perfis, regiões e arte vêm só de `/v2/catalog`, com o cache persistido. `shared/catalog/game-server-regions.json` fica (não vai para o app). O teste que compara a cópia do `engine-host` (`GameRegionCoverageTest`) sai junto.
- **Transição sem quebra:** nas etapas 1 a 3, o `catalog.snapshot` v1 continua com o mesmo formato, montado a partir do catálogo remoto, para o `LocalEngineCatalogBridge` atual não quebrar.
- **Protótipo Compose Desktop aposentado (Decisão 194):** saem a interface Compose, `Shots.kt`, `Measurement.kt`, o `catalog-base.json`, o empacotamento e os recursos de capa (`../app/src/main/res/drawable*` no `build.gradle.kts`). Fica o que o `engine-host` usa (biblioteca de jogos instalados, dados da loja, localização, atualização, telemetria, preferências) e o que o WinUI copia dali (mapa e fontes). O módulo `:desktop` passa a ser só biblioteca.
- **Compatibilidade `v1` (condição do Mateus):** `catalog.snapshot` sem `offset`/`limit` devolve **todos** os jogos em cache (não corta em 100) e sempre traz `"games": []`, mesmo sem cache.
- **Android e diretório:** o wrapper continua com `CatalogHttpTransport` e `HttpUrlConnectionCatalogTransport` em `com.lagcheck.android.data`. No Windows, cache do catálogo e capas ficam em `LocalData.directory` (`%APPDATA%/LagCheck`), num lugar só; o histórico v2 fica onde está o `history-v1.json`.

### 2. Jogos neste PC e privacidade

- O cruzamento ocorre **100% no PC** via `NetworkSupportResolver`, reexecutado sempre que o catálogo remoto é carregado ou atualizado (emitindo evento `library.snapshot` atualizado):
  1. Catálogo remoto, casando **pelo nome normalizado** (`TitleKey.of`); o número da Steam só volta quando a base o trouxer (Decisão 193);
  2. Metadados da loja (`GameInfo.modes`) quando já em cache ou com `artworkDownloadEnabled = true` (`DesktopGameInfo.service.resolve` envia só `appId` Steam / `PackageFamilyName` Xbox — nunca títulos livres — conforme Decisão 118); offline ou com download desligado e sem cache prévio, o jogo sem `info` cai em `GeneralConnectionOnly` (nunca entra como solo sem prova);
  3. Conexão geral (`GeneralConnectionOnly`). Estar fora do catálogo nunca torna um jogo solo.
- **Duelo e telemetria GA4:** só aceitam `diagnosticGameId` presente no catálogo remoto (ou `"generic-gaming"`), nunca título livre nem ID de loja de jogo fora do catálogo.

### 3. Escolha de servidor, localização e plataforma fallback

- **Decisão de região sem mexer no Android:** `RemoteRegionRule` e `RegionArea` já moram em `core:domain`. Criar coordenador puro em `core:session` (`RemoteRegionDecisionCoordinator`) recebendo callbacks de preferência e localização, coberto por `:core:session:test` e usado pelo `engine-host`. **`MainViewModel.kt` não é tocado.**
- **Localização aproximada (Decisão 177):** `IpLocationClient` no fluxo do `engine-host` passa a manter o resultado **apenas em memória** durante o processo (remove leitura/gravação de `approx-location.properties`, apagando arquivo legado se existir) e só consulta `GET /v1/approx-location` quando `approximateLocationEnabled == true`. Com o ajuste desligado ou em falha de rede, `nearArea = null` (o seletor abre quando não há região confirmada).
- **Jogos sem plataforma `pc`:** segue exatamente a regra do Android (`MainViewModel.preferredPlatformFor`): se `"pc"` consta em `platformKeys`, usa `Platform.PC`; caso contrário, cai para a primeira plataforma válida do jogo no catálogo (ex.: `"iphone"`/`"playstation"`/`"xbox"`), resolvendo o contexto de medição sem erro `UNSUPPORTED_GAME` e sinalizando `isEstimate = true` + texto claro de que é estimativa regional medida pelo PC.

### 4. Cabo 300 MB, Raio-X no cabo e fronteira do sensor Windows

- **Carga no cabo (Decisão 192):** adicionar `val isEthernet: Boolean = false` em `CheckEnvironment` (`CheckOrchestrator.kt`). `CheckOrchestrator` passa `useUnmeteredLoad = !env.isMetered && (env.isWiFi || env.isEthernet)` para `HttpLoadTransport.transfer` (renomeando o parâmetro de `isWiFi` para `unmetered` em `LoadTransfer` / `HttpLoadTransport`). Cabo e Wi-Fi sem limite usam até 300 MB / 10 s / 2 conexões; cabo limitado, Wi-Fi limitado ou celular usam até 50 MB / 1 conexão. Score, veredito, limiares e fluxo mobile não mudam.
- **Raio-X no cabo (Decisão 191):** `DiagnosticsProber.probeLocalNetwork` (`core:network`) e `GatewayProber.probeWithSamples` (`core:network`) recebem parâmetro opt-in `allowEthernet: Boolean = false` (padrão `false`, preservando 100% o Android). Quando `allowEthernet == true` e `transportType == ETHERNET`:
  - Se `gatewayAddress` for um IPv4 válido, executa as mesmas 5 sondas DNS UDP/53 (`UDP_DNS_LOCAL`), devolvendo apenas métricas observacionais (`p50Ms`, `p95Ms`, `minMs`, `maxMs`, `jitterMs`, `packetLossPercentage`), sem inferir Wi-Fi/rádio/banda e sem culpar o roteador;
  - Sem `gatewayAddress` válido, retorna `UNOBSERVABLE`.
- **Fronteira C# (sensor OS) → Kotlin (`engine-host`):**
  - O C# observa `NetworkInterface` / `NetworkInformation` (`ConnectionCost` para `isMetered`, `Ethernet` vs `WiFi` vs `Cellular` vs `Unknown`, `gatewayAddress`, `localIp`) e envia `environment` nos comandos `start` e `diagnostics.local.start`.
  - Se o Windows não informar o dado: `transportType = "unknown"`, `isMetered = false`, `gatewayAddress = null`, `localIp = null`. No motor, `"unknown"` **nunca presume Wi-Fi ou Ethernet** — usa o teto conservador de 50 MB e gateway fica `null`.
  - Troca de rede (`NetworkChange.NetworkAddressChanged` / `NetworkAvailabilityChanged` alterando interface ativa, IP ou gateway) ou suspensão do PC (`SystemEvents.PowerModeChanged` `Suspend`) dispara imediatamente `cancel` (`reason = "network_changed"` ou `"power_suspended"`) ou `diagnostics.cancel`; o `engine-host` cancela a coroutine e descarta amostras parciais.

### 5. Regras e dados movidos para Kotlin (`engine-host`)

Para que toda regra e persistência sejam testadas no Mac via Gradle, o `engine-host` passa a deter:
- **Histórico v2:** leitura/gravação atômica em `history-v2.json`, na mesma pasta do `history-v1.json`, com migração automática única de `history-v1.json` (se existir e `v2` ainda não). `SessionHistoryPersistence.cs` deixa de escrever; a UI apenas exibe o snapshot do host. Retenção: 90 dias e até 100 registros por jogo (como `HistoryRepository` do Android).
- **Estabilidade e comparação:** `history.stability` usa `LagCheckEngine.stabilitySummary` sobre o histórico persistido; `history.compare` calcula comparação no host. **`NetworkStabilitySummary.cs` é removido.**
- **Textos, achados e detalhes:** `ReadinessPresenter` + `ReadinessCopyTable` em `core:domain` entregam headline, subtítulo, peso principal, usos adequados, achados, recomendações, "o que prova / não prova" no idioma ativo (`settings.language`). **Removidos `Verdicts.cs` e limiares hardcoded (`45/90`, `8/20`, `15/40`, `0.5/2`) de `DiagnosticPage.cs`.**
- **Preferências e dados locais:** Acesso Rápido (máximo 3 vagas, Decisão 166), região lembrada por jogo, `manualRegionId`, `defaultCheckMode`, `language`, `gamerNick`, `onboardingCompleted`, lembrete (horário e jogo), além de alvos salvos e histórico do Raio-X (extração pura de `DiagnosticsRepository` por `File` em `core:session` / `engine-host`).
- **Duelo:** geração, leitura e resolução via `HostDuelPayload` e `HostDuelResolver` (`core:domain`).

### 6. Esquema fechado do protocolo `lagcheck-engine-v2`

**Transporte:** NDJSON UTF-8 sem BOM via `stdin`/`stdout` (1 objeto JSON por linha). Campos nulos são omitidos. Toda resposta de comando ecoa `requestId`; eventos de sessão levam `sessionId`. IDs aceitam `[A-Za-z0-9._-]{1,128}`.

#### Handshake e erros padrão
| Direção | `type` | Campos |
| --- | --- | --- |
| App → Host | `hello` | `requestId`, `clientVersion` (string) |
| Host → App | `hello` | `requestId`, `protocol` (`"lagcheck-engine-v2"`), `engine` (`"kotlin-jvm"`), `capabilities` (lista: `["catalog-v2","quick-check","xray-cable","history-v2","duel"]`) |
| Host → App | `error` | `requestId?`, `sessionId?`, `code`, `message` |

**Códigos de erro fechados (`error.code`):**
- Protocolo/sessão: `INVALID_JSON`, `UNKNOWN_COMMAND`, `INVALID_REQUEST`, `INVALID_SESSION_ID`, `SESSION_ACTIVE`, `SESSION_NOT_FOUND`, `CANCELLED`, `ENGINE_FAILURE`.
- Medição/catálogo/região: `CATALOG_UNAVAILABLE`, `CATALOG_STALE_EMPTY`, `UNSUPPORTED_GAME`, `NO_REGIONAL_CANDIDATES`, `NO_VIABLE_ROUTE`, `METERED_CONSENT_REQUIRED`, `INVALID_REGION_CHOICE`, `INVALID_ARTWORK_REQUEST`, `GAME_NOT_FOUND`.
- Raio-X/dados/duelo: `INVALID_TARGET`, `INVALID_SETTINGS`, `QUICK_ACCESS_FULL`, `HISTORY_ENTRY_NOT_FOUND`, `DUEL_INVALID_URI`, `DUEL_EXPIRED`, `DUEL_UNSUPPORTED_GAME`, `DUEL_INCONCLUSIVE_SOURCE`.

#### Comandos e eventos de catálogo e imagens
| Comando (`type`) | Entrada | Resposta / eventos |
| --- | --- | --- |
| `catalog.snapshot` | `requestId`, `offset?` (int, default `0`), `limit?` (int, default `100`, máx `600`) | `catalog.snapshot`: `status` (`"ready" \| "stale" \| "missing"`), `revision?` (long), `fetchedAtEpochMs?` (long), `ageSeconds?` (long), `totalGames` (int), `offset` (int), `games[]` (`id`, `igdbId`, `name`, `category`, `platformKeys[]`, `coverPath?`, `widePath?`, `coverCredit` `"IGDB"`, `confirmedRegions[]`, `suggestedRegions[]`, `manualRegion`, `isPcNative` bool), `regions[]` (`id`, `area`, `label` localizado no idioma ativo, `lat`, `lon`), `errorMessage?` |
| `catalog.refresh` | `requestId`, `force` (bool) | Responde `catalog.snapshot` atualizado (se falhar com cache existente, retorna `status: "stale"`; se falhar sem cache, erro `CATALOG_UNAVAILABLE`). Quando a lista muda, também emite push `library.snapshot` após reclassificar os instalados. |
| `catalog.search` | `requestId`, `query` (string), `platformKey?` (string), `onlyInstalled?` (bool), `sort?` (`"az" \| "za" \| "last_tested"`), `offset?`, `limit?` | `catalog.search`: `total` (int), `fromServer` (bool), `games[]` (mesmo formato de `catalog.snapshot`). |
| `catalog.artwork.resolve` | `requestId`, `ids[]` (`1..12` IDs do catálogo) | Emite `catalog.artwork.resolving` (`count`), zero ou mais `catalog.artwork` (`id`, `coverPath?`, `widePath?`) e terminal `catalog.artwork.resolved` (`count`, `available`). Se `artworkDownloadEnabled == false`, resolve só cache local sem rede. |

#### Biblioteca Neste PC e Acesso Rápido
| Comando (`type`) | Entrada | Resposta |
| --- | --- | --- |
| `library.snapshot` | `requestId` | `library.snapshot`: `snapshot` (`isScanning`, `hasScanned`, `heroGameId?`, `selectedGameId?`, `games[]` — igual ao v1 + `supportCase`: `"catalog" \| "general" \| "solo"`, `isEstimate` bool, `coverCredit?`) |
| `library.rescan` | `requestId` | `library.snapshot` imediato + push `library.snapshot` ao concluir |
| `library.favorite` | `requestId`, `id`, `favorite` (bool) | `library.snapshot` |
| `library.select` | `requestId`, `id` | `library.snapshot` |
| `library.launch` | `requestId`, `id` | `library.launch` (`started`, `message`, `snapshot`) |
| `library.artwork.refresh` | `requestId`, `id` | `library.artwork.refreshing` → `library.artwork` (`id`, `coverArtworkPath?`, `heroArtworkPath?`, `logoArtworkPath?`) |
| `library.artwork.resolve` | `requestId`, `ids[]` (`1..8`) | `library.artwork.resolving` → `library.artwork`* → `library.artwork.resolved` |
| `quick_access.list` | `requestId` | `quick_access.list`: `maxSlots` (`3`), `items[]` (`gameId`, `name`, `coverPath?`, `lastVerdict?`, `lastPingMs?`, `lastTestedEpochMs?`) |
| `quick_access.add` | `requestId`, `gameId` | `quick_access.list` (se já houver 3 itens, retorna erro `QUICK_ACCESS_FULL` com `items[]` na mensagem/payload para o usuário escolher qual substituir) |
| `quick_access.remove` | `requestId`, `gameId` | `quick_access.list` |
| `quick_access.replace` | `requestId`, `removeGameId`, `addGameId` | `quick_access.list` |

#### Região e Medição (Completo e Rápido)
- **`region.decide`** (`requestId`, `gameId?` — nulo/vazio = Teste Geral):
  - Resposta `region.decide`: `gameId`, `ask` (bool), `source` (`"test" \| "settings" \| "confirmed" \| "remembered" \| "nearby" \| "ask"`), `regionIds[]`, `manualRegion` (bool), `suggestedOption` (bool), `groups[]` (`area`, `name`, `regions[]` com `id`, `label`, `lat`, `lon`).
- **`region.remember`** (`requestId`, `gameId`, `choiceId` — regionId ou `"suggested"`):
  - Resposta `region.remember`: `gameId`, `choiceId`.
- **`start`** (`requestId`, `sessionId`, `gameId?`, `mode`: `"complete" \| "quick"`, `regionChoice?` (string), `rememberChoice?` (bool), `environment`: `{ transportType: "ethernet" \| "wifi" \| "cellular" \| "unknown", isMetered: bool, gatewayAddress?: string, localIp?: string, consentGiven: bool }`):
  - Valida `sessionId`, sessão única ativa e consentimento (`isMetered && mode == "complete" && !consentGiven` → `METERED_CONSENT_REQUIRED`).
  - Responde `started` (`protocol`, `mode`, `gameId`, `effectivePlatform`, `isEstimate`).
- **`cancel`** (`requestId`, `sessionId`, `reason?`: `"user_cancelled" \| "network_changed" \| "power_suspended" \| "region_changed"`):
  - Cancela a medição ativa, descarta amostras parciais e emite `cancelled` (`requestId`, `sessionId`, `reason`) + `error` (`code = "CANCELLED"`, `sessionId`) para encerrar a sessão.
- **Evento `progress`** (`sessionId`, `mode`):
  - Se `mode == "complete"`: `phase` (`"preread" \| "local" \| "rest" \| "load"`), `ratio` (`0.0..1.0`), `latestPingMs?`, `regionId?`, `regionLabel?`, `liveJitterMs?`, `liveLoadDeltaMs?`, `restBaseline?` (`{ p50Ms, jitterMs }`), `localReading?` (`CheckReadingResult`).
  - Se `mode == "quick"`: `stage` (`"regional" \| "wifi" \| "route"`), `ratio` (`0.0..1.0`), `latestPingMs?`, `regionId?`, `regionLabel?`, `wifiReading?` (`CheckReadingResult`).
- **Evento `result`** (`sessionId`, `mode`):
  - **`mode == "complete"`** (cobre tanto concluído quanto inconclusivo — `INCONCLUSIVE` deixa de virar `error`!):
    - `status`: `"completed" \| "inconclusive"`
    - `verdict`: `"ready" \| "caution" \| "not_ready" \| "inconclusive"`
    - `score?` (int, nulo se inconclusivo), `headline`, `subtitle`, `primaryWeight`, `suitableUses[]` (localizados no idioma ativo)
    - `gameId`, `gameTitle`, `effectivePlatform`, `isEstimate` (bool), `observedTransport` (`"ethernet" \| "wifi" \| "cellular" \| "unknown"`)
    - `regionId`, `regionLabel`, `regionSource`, `regionIsGameScope` (bool)
    - `plannedCount`, `validResponseCount`, `timeoutCount`, `invalidResponseCount`
    - `pingMs?`, `jitterMs?`, `packetLossPercentage?`, `worstSpikeMs?`, `p95Ms?`, `p99Ms?`, `outOfOrderCount`, `outOfOrderRatePercentage`, `spikePattern` (`"NONE" \| "ISOLATED" \| "RECURRING"`)
    - `loadMeasured` (bool), `loadTransfer` (`"MEASURED" \| "INSUFFICIENT_TRANSFER" \| "FAILED_NO_BYTES" \| "NOT_RUN"`), `loadDeltaMs?`, `loadTier?`, `bufferbloatGrade?`, `loadStartIndex?`
    - `latencySeries[]` (doubles), `findings[]` (`{ kind, severity, label, detail? }`), `recommendations[]` (strings localizadas), `primaryCause?`, `inconclusiveReason?`
    - `whatItProves[]`, `whatItDoesNotProve[]` (textos prontos no idioma ativo)
    - `ruleVersions` (mapa chave→versão), `capturedAtEpochMs` (long)
  - **`mode == "quick"`** (nunca tem `verdict`, `score`, `recommendations` nem vai ao Histórico):
    - `status`: `"completed" \| "insufficient_samples"`
    - `gameId`, `gameTitle`, `effectivePlatform`, `isEstimate`, `observedTransport`, `regionId?`, `regionLabel?`, `timedOut` (bool), `validRouteResponseCount` (int)
    - `routeReading?` (`{ p50Ms?, maxMs?, jitterMs?, validCount, plannedCount, sufficient }`)
    - `wifiReading?` (`{ p50Ms?, maxMs?, jitterMs?, validCount, plannedCount, sufficient }`)

#### Raio-X (`diagnostics.*`)
- **`diagnostics.server.start`** (`requestId`, `sessionId`, `host`, `port?`): valida alvo via `DiagnosticsTargetValidator`; se inválido retorna `INVALID_TARGET`.
- **`diagnostics.local.start`** (`requestId`, `sessionId`, `environment`: `{ transportType, gatewayAddress?, localIp? }`): em `WIFI` ou `ETHERNET` com `gatewayAddress` IPv4 válido sonda 5× DNS UDP/53 (`allowEthernet = true`); sem gateway ou em `CELLULAR`/`UNKNOWN` retorna `UNOBSERVABLE`.
- **`diagnostics.internet.start`** (`requestId`, `sessionId`, `regionId` — região GameLift ou `"closest"`).
- **`diagnostics.cancel`** (`requestId`, `sessionId`) → `diagnostics.cancelled` (`sessionId`, `reason`).
- **Evento `diagnostics.started`**: `sessionId`, `protocol`, `tab`.
- **Evento `diagnostics.progress`**: `sessionId`, `tab` (`"server" \| "local" \| "internet"`), `stage` (`"resolving_dns" \| "probing_udp_a2s" \| "probing_tcp_connect" \| "probing_gateway_dns" \| "selecting_region" \| "probing_gamelift"`), `completed`, `planned`, `latestPingMs?`, `resolvedIps[]` (`{ address, kind }`), `regionId?`, `regionLabel?`.
- **Evento `diagnostics.result`**: `sessionId`, `tab`, `targetKey?`, `host?`, `port?`, `usedIp?` (`{ address, kind }`), `resolvedIps[]`, `regionId?`, `regionLabel?`, `observedTransport`, `tcpAbortedAfter5Failures` (bool), `reading` (`DiagnosticsReadingResult`: `ruleVersion`, `protocol`, `status` `"COMPLETED" \| "INSUFFICIENT_SAMPLES" \| "NO_RESPONSE" \| "UNOBSERVABLE"`, `plannedCount`, `validCount`, `failureCount`, `timeoutCount`, `transportErrorCount`, `invalidResponseCount`, `p50Ms?`, `p95Ms?`, `minMs?`, `maxMs?`, `jitterMs?`, `packetLossPercentage?`).
- **Persistência DX-04:**
  - `diagnostics.targets.list` → `diagnostics.targets.list` (`targets[]`: `targetKey`, `host`, `port`, `kind`, `label?`, `savedAtEpochMs`)
  - `diagnostics.targets.save` (`host`, `port?`, `label?`) → `diagnostics.targets.list`
  - `diagnostics.targets.remove` (`targetKey`) → `diagnostics.targets.list`
  - `diagnostics.history.list` → `diagnostics.history.list` (`entries[]` com 90 dias / 100 por destino)
  - `diagnostics.history.clear` → `diagnostics.history.list`

#### Histórico v2, Comparação e Duelo
- **`history.snapshot`** (`requestId`) → `history.snapshot`: `entries[]` (`HistoryEntryV2`: `sessionId`, `capturedAtEpochMs`, `gameId?`, `gameTitle?`, `effectivePlatform`, `isEstimate`, `observedTransport`, `verdict`, `headline`, `subtitle`, `primaryWeight`, `score?`, `pingMs?`, `jitterMs?`, `packetLossPercentage?`, `worstSpikeMs?`, `p95Ms?`, `p99Ms?`, `validResponseCount?`, `plannedCount?`, `regionId?`, `regionLabel?`, `regionSource?`, `profileId?`, `loadMeasured`, `loadTransfer`, `loadDeltaMs?`, `bufferbloatGrade?`, `findings[]`, `recommendations[]`, `ruleVersions`).
- **`history.stability`** (`requestId`, `windowDays` `7 \| 14 \| 30`, `gameIdFilter?`, `networkFilter?`, `maxPoints?`): lê direto as entradas persistidas no host (ou `request` explícito) via `LagCheckEngine.stabilitySummary` → `history.stability` (`summary` completo, com `rings` e `headline` já localizados).
- **`history.compare`** (`requestId`, `sessionIdA`, `sessionIdB`) → `history.compare`: `comparable` (bool), `incompatibilityReason?`, `entryA`, `entryB`, `deltas` (`pingMs?`, `jitterMs?`, `packetLossPercentage?`, `loadDeltaMs?`), `summaryText`.
- **`history.clear`** (`requestId`) → `history.snapshot` (`entries: []`).
- **`duel.create`** (`requestId`, `sessionId`, `challengerNick?`) → `duel.create`: `webUrl`, `customSchemeUrl`, `discordText`, `expiresAtEpochMs`, `qr` (matriz do QR de `webUrl`).
- **`qr.encode`** (`requestId`, `content`) → `qr.encode`: `content`, `qr`; `content` vazio ou longo demais → `INVALID_REQUEST`.
- **`duel.parse`** (`requestId`, `uri`) → `duel.parse`: `challenger` (`gameId`, `gameName`, `regionId`, `regionLabel`, `p50Ms`, `packetLossPercent`, `jitterMs`, `verdict`, `timestamp`, `challengerNick`), `expired` (bool), `remainingSeconds` (long).
- **`duel.resolve`** (`requestId`, `challengerUri`, `opponentSessionId`) → `duel.resolve`: `winner` (`"CHALLENGER" \| "OPPONENT" \| "TIE"`), `deltaMs`, `headline`, `subheadline`, `challengerLead` (bool), `challenger`, `opponent`.

#### Ajustes, localização, atualização e analytics
- **`settings.get` / `settings.set`**: campos `reduceMotion` (bool), `artworkDownloadEnabled` (bool), `approximateLocationEnabled` (bool), `analyticsEnabled` (bool), `automaticUpdates` (bool), `language` (`"pt-BR" \| "en" \| "es"`), `defaultCheckMode` (`"complete" \| "quick"`), `manualRegionId` (string?, `null` ou `"automatic"` = automático), `onboardingCompleted` (bool), `gamerNick` (string), `reminderEnabled` (bool), `reminderHour` (int), `reminderMinute` (int), `reminderGameId` (string?).
- **`location.get` / `location.refresh`**: mesma resposta do v1 (`enabled`, `city?`, `country?`, `latitude?`, `longitude?`), agora só em memória.
- **`update.status` / `update.check`**: mesma resposta do v1 (`configured`, `lastCheckedEpochMs?`, `state`, `version?`).
- **`analytics.renew_id`**: igual ao v1.
- **`analytics.track`**: (`requestId`, `event`, `gameId?`, `resultClass?`, `channel?`) para eventos puramente de UI (`result_viewed`, `details_viewed`, `result_shared`, `retest_started`), validando que `gameId` pertence ao catálogo ou é `"generic-gaming"`. Responde `analytics.tracked` (`event`, `gameId`).

## Etapas

Ordem: primeiro tudo que é Kotlin e testável no Mac (Etapas 1 a 3); depois WinUI em fatias pequenas (Etapas 4A a 7). **Invariante:** durante as Etapas 1 a 3, `engine-host` mantém compatibilidade de resposta `v1` ao lado do `v2` para o WinUI atual não quebrar entre etapas.

| # | Entrega | Pastas editáveis | Critérios de aceite | Comando que prova |
| --- | --- | --- | --- | --- |
| **1A** | Cliente e cache do catálogo saem do app para `core:catalog`; o Android vira wrapper fino, **sem mudar comportamento** | `apps/android/core/catalog/`, `apps/android/app/src/main/kotlin/com/lagcheck/android/data/LagcheckCatalogRepository.kt` | `LagcheckCatalogRepositoryTest` passa sem alteração; 4 páginas iniciais, 2.000 jogos, `MainViewModel.kt` intacto; o cliente novo aceita todas as páginas, `pinned` vazio, só grava cache completo e só aceita `304` sobre cache completo, com testes | `./gradlew :core:catalog:test :app:testProductionDebugUnitTest` |
| **1B** | Aposentar o Compose Desktop (Decisão 194): só remoção; o módulo `:desktop` vira biblioteca | `apps/android/desktop/` | Sem interface Compose, capturas nem empacotamento; o que o `engine-host` usa e o que o WinUI copia continuam; testes da biblioteca passam | `./gradlew :engine-host:test :desktop:test` |
| **1C** | `engine-host` usa o catálogo remoto com capas IGDB, reclassifica os instalados, mantém `v1`, cai para a plataforma do jogo quando não há `pc`; sai todo jogo embutido (Decisão 193) | `apps/android/engine-host/`, `apps/android/desktop/`, `apps/android/core/catalog/`, `.github/workflows/windows-ci.yml` | Nenhum `catalog-base.json`, `game-server-regions.json` de app ou lista de jogos em código; `catalog.snapshot` `v1` devolve tudo; `library.snapshot` reclassificado | `./gradlew :core:catalog:test :engine-host:test :desktop:test :app:testProductionDebugUnitTest` |
| **2** | Coordenador de região em `core:session`, cabo 300 MB (`CheckEnvironment` + `HttpLoadTransport`), fallback sem `pc`, `QuickCheck`, Raio-X no cabo (`DiagnosticsProber`/`GatewayProber`), `IpLocationClient` em memória e cancelamento | `apps/android/core/session/`, `apps/android/core/network/`, `apps/android/desktop/src/main/kotlin/com/lagcheck/desktop/location/`, `apps/android/engine-host/` | Cabo sem limite transfere 300 MB e limitado/celular/unknown fica em 50 MB; Raio-X no cabo sonda DNS só com `allowEthernet = true` e `gatewayAddress` IPv4 (mobile intacto); jogo sem `pc` cai para primeira plataforma do jogo com `isEstimate = true`; localização não grava disco e respeita `approximateLocationEnabled`; testes de cancelamento descartam amostras | `./gradlew :core:domain:jvmTest :core:catalog:test :core:network:test :core:session:test :engine-host:test :desktop:test :app:testProductionDebugUnitTest` |
| **3** | Persistência e regras no `engine-host` + esquema completo `lagcheck-engine-v2` (migração `history-v1`→`v2`, `stabilitySummary`, `history.compare`, `ReadinessPresenter`, Acesso Rápido 3 slots, alvos/histórico DX-04, `HostDuel`, ajustes completos) | `apps/android/core/domain/` (só se faltar chave PT/EN/ES em `ReadinessCopyTable`), `apps/android/core/session/`, `apps/android/engine-host/` | Todos os comandos, eventos e erros do `lagcheck-engine-v2` cobertos por testes de contrato no `engine-host`; `INCONCLUSIVE` retorna `result`; migração `v1`→`v2` sem perda; Acesso Rápido bloqueia 4º item com `QUICK_ACCESS_FULL`; Duelo recusa jogo fora do catálogo; `v1` segue ativo até 4A | `./gradlew :core:domain:jvmTest :core:session:test :engine-host:test :app:testProductionDebugUnitTest` |
| **4A** | Cliente `lagcheck-engine-v2` em C#, sensor OS de rede/energia, navegação no topo sem sidebar e remoção de Galeria, widgets, notícias, capturas da loja, requisitos, ficha e atalhos soltos | `apps/windows/LagCheck.WinUI/`, `apps/windows/LagCheck.WinUI.Tests/` (removendo telas obsoletas e atualizando `DiagnosticEngineClient` + `ShellPage`) | Compila e passa testes C# no Windows; cliente fala `lagcheck-engine-v2`; mudança de rede/suspensão dispara `cancel`; navegação no topo acessível por teclado/Narrador; legado `v1` pode ser removido do `engine-host` ao final desta etapa | Windows: `dotnet test` + `dotnet build`; Mac: `./gradlew :engine-host:test` |
| **4B** | Telas `Início`, `Jogos` (catálogo remoto, crédito IGDB, busca/filtros/ordenação, Acesso Rápido 3 vagas) e `Neste PC` (os 3 casos: catálogo, conexão geral, solo sem teste) | `apps/windows/LagCheck.WinUI/` (`Home/`, `Catalog/`, `Library/`, `Controls/`), `apps/windows/LagCheck.WinUI.Tests/` | Os 3 casos de "Neste PC" visíveis e funcionais; capa IGDB com crédito; troca de 4º favorito pergunta qual remover; lista de 556+ jogos virtualizada sem travar | Windows: `dotnet test` + `dotnet build` |
| **4C** | Fluxo de teste: consentimento 50 MB, seletor "Escolha o servidor" com mapa interativo por continente, `Testando` (Rápido 20 s e Completo), `Resultado` (veredito, provas/limites, contagem de respostas, sem selo de confiança) e `Detalhes` via `ReadinessPresenter` | `apps/windows/LagCheck.WinUI/` (`Diagnostic/`, `Controls/`), `apps/windows/LagCheck.WinUI.Tests/` | Sem `Verdicts.cs` nem limiares hardcoded em `DiagnosticPage.cs`; troca de região em voo cancela e recomeça; Rápido não mostra nota nem grava histórico; estimativa em jogo sem `pc` aparece explícita | Windows: `dotnet test` + `dotnet build` |
| **5** | `Histórico` v2 (consumindo `history.snapshot`, `history.stability` e `history.compare`, removendo `NetworkStabilitySummary.cs` e escrita de `SessionHistoryPersistence.cs`), compartilhamento/PDF, `Ajustes`, boas-vindas e estados de erro/vazio | `apps/windows/LagCheck.WinUI/` (`History/`, `Settings/`, `Controls/`), `apps/windows/LagCheck.WinUI.Tests/` | Gráfico e 4 anéis idênticos ao motor KMP; histórico `v1` preservado; sem rede e sem cache mostra erro com "Tentar de novo"; PT-BR, EN e ES | Windows: `dotnet test` + `dotnet build` |
| **6** | Tela `Raio-X` (Servidor A2S/TCP com corte em 5 falhas, Minha rede com leitura de cabo, Internet, alvos salvos e histórico DX-04) | `apps/windows/LagCheck.WinUI/` (`Diagnostics/`, `Controls/`), `apps/windows/LagCheck.WinUI.Tests/` | IPs resolvidos e protocolo exibidos; cabo mede DNS só com gateway; alvos salvos e histórico sobrevivem a reinício; cancelar interrompe na hora | Windows: `dotnet test` + `dotnet build` |
| **7** | `Duelo de Host` (criar, receber `lagcheck://vs`), bandeja do sistema e lembrete antes da partida | `apps/windows/LagCheck.WinUI/` (`Duel/`, `Tray/`, `Notifications/`, `App.xaml.cs`), `apps/windows/LagCheck.WinUI.Tests/` | Duelo aceita só jogo do catálogo; expiração em 30 min; bandeja e lembrete local abrem o jogo/teste sem iniciar medição automática | Windows: `dotnet test` + `dotnet build` |

**Condições da etapa 3 (Mateus):** `hello` sem `clientVersion` continua respondendo `lagcheck-engine-v1`; com `clientVersion`, `v2`. Podem mudar em `core:domain`/`core:session`/`core:network`, sem mexer em score nem veredito: expor as coordenadas de `RegionArea`; textos de `whatItProves`/`whatItDoesNotProve`; expor `loadTransfer` (`NOT_RUN` × `FAILED_NO_BYTES`) e `tcpAbortedAfter5Failures` (etapa 2 ou 3); traduzir `stabilitySummary.headlineKey` no `engine-host`.

## Critérios de aceite

- [ ] Mesma entrada dá o mesmo veredito e a mesma nota do celular.
- [ ] Sem resposta suficiente, `result` vem como `status = "inconclusive"` com contagens e motivo, sem nota.
- [ ] Cabo sem limite transfere até 300 MB; cabo/Wi-Fi limitado, celular ou conexão desconhecida ficam em até 50 MB.
- [ ] Raio-X no cabo sonda gateway DNS apenas com `gatewayAddress` IPv4 válido, sem inventar Wi-Fi/rádio nem culpar roteador.
- [ ] Trocar de rede ou suspender o PC durante o teste cancela e descarta a leitura parcial.
- [ ] Nenhum nome ou ID de jogo instalado sai do PC (inclusive `pinned = emptySet()` no catálogo e Duelo restrito ao catálogo).
- [ ] Sem cache e sem internet, erro claro e nenhuma lista embutida: nenhum jogo vai dentro do app (Decisão 193).
- [ ] Jogos do catálogo sem plataforma `pc` medem pela plataforma fallback com aviso de estimativa regional.
- [ ] Os três casos de "Neste PC" funcionam.
- [ ] `MainViewModel.kt` intacto; `LagcheckCatalogRepositoryTest` e demais testes Android verdes.
- [ ] A lista com o catálogo inteiro rola sem travar.
- [ ] PT-BR e inglês (e suporte ES mantido); teclado e Narrador nas telas novas.

## Responsáveis

Execução no Antigravity, por pedido do Luiz (20/12/2026). Ordem: Mateus revisa este plano → Camillo implementa por etapa → Davi confere as telas → Renan tenta quebrar → Mateus confere a aderência → Lucas dá o sign-off. Quem faz não aprova: cada papel roda em uma conversa separada.

| Agente | Papel nesta demanda | Modelo / esforço | Motivo |
|---|---|---|---|
| Mateus | Revisa o plano antes do código e a aderência depois | Gemini Hydrogen · Alto (Antigravity) | muda contrato e toca o Android |
| Camillo | Implementa | Gemini Hydrogen · Alto (Antigravity) | motor e app |
| Davi | Confere as telas contra o canvas, lendo o código | Gemini Hydrogen · Alto (Antigravity) | tem tela |
| Renan | Tenta quebrar; só testes de código | Gemini Hydrogen · Alto (Antigravity) | rede e ciclo de vida |
| Lucas | Orquestra, roda os testes e dá o sign-off | sessão do Claude | continua dono da entrega |

**Sem Windows:** não há Windows nem .NET neste Mac. O C# do app não será compilado nem testado aqui; telas e ciclo de vida ficam como NOT VERIFIED até um PC ou o `windows-ci.yml`.

## Riscos e rollback

- **Riscos:**
  - `apps/android/core/catalog` e `core/session` atendem ao Android publicado; qualquer mudança exige rodar `:app:testProductionDebugUnitTest` e manter `.github/workflows/windows-ci.yml` observando `core/catalog`, `core/network` e `core/session`.
  - O WinUI não compila neste Mac; da etapa 4A em diante exige Windows real ou `windows-ci.yml` (só com push autorizado).
  - Jogo solo sem cache de loja fica como "Conexão geral" quando offline ou com `artworkDownloadEnabled = false` (nunca é marcado como solo sem evidência).
  - Sem número da Steam na base, instalado com nome diferente do catálogo cai em "Conexão geral" até a base trazer o número.
  - O catálogo `/v2/catalog` não se atualiza sozinho até o Worker do Gamecast ser publicado.
  - Confirmar que a autorização do IGDB vale para o Windows antes de distribuir (Decisão 190).
  - Assinatura do instalador segue pendente antes de qualquer distribuição.
- **Rollback:** trabalho em branch própria, nada publicado; a versão Windows atual continua como está, e as Etapas 1–3 mantêm compatibilidade `v1` para não quebrar o WinUI em andamento.

## Pendências

1. **Resolvida (Decisão 192):** no cabo sem limite de dados, até 300 MB; conexão limitada por dados (cabo ou Wi-Fi) e celular ficam em 50 MB.
2. **Luiz (em aberto; não implementado):** "Exportar PDF" no Windows. Recomendação: usar a impressão do Windows para salvar em PDF, sem biblioteca nova.
3. **Técnica:** receber um convite de duelo no Windows exige registrar `lagcheck://` no instalador. Criar o convite não exige.

## Evidências exigidas

- [x] Testes Kotlin (`:core:domain:jvmTest`, `:core:catalog:test`, `:core:network:test`, `:core:session:test`, `:engine-host:test`, `:desktop:test`) e Android (`:app:testProductionDebugUnitTest`) após cada etapa Kotlin.
- [x] `LagCheck.WinUI.Tests` e build `Release|x64` no Windows (etapas 4A–7).
- [ ] Teste em PC real no cabo e no Wi-Fi, com troca de rede e suspensão no meio. **Só o cabo foi testado.**
- [ ] Capturas com versão, commit e máquina. Capturas feitas durante a sessão, fora do repositório; faltam telas (ver abaixo).

## Registro

- **20/12/2026 · Lucas:** plano escrito a partir do código. `./gradlew :engine-host:test` passou antes de qualquer mudança. Não revisado.

- **20/12/2026 · Mateus (Antigravity, Gemini Hydrogen Alto): `BLOCKED`.** Somente leitura; não compilou. Seis bloqueios: contrato v2 incompleto; Raio-X no cabo recusado por `DiagnosticsProber` e `GatewayProber`; fronteira de detecção de rede no Windows indefinida; refatoração desnecessária no Android; jogo sem plataforma PC falha no motor; lógica demais em C# sem como compilar e etapa 3 grande demais. Lucas conferiu no código: o `engine-host` embute 124 jogos (não 54), o Ethernet é recusado e a carga usa `isWiFi && !isMetered`.

- **20/12/2026 · Camillo (Antigravity, Gemini Hydrogen Alto):** design doc reescrito após verificação de todos os bloqueios, afirmações erradas e riscos no código (somente leitura; sem comandos executados). Fechado o esquema completo do `lagcheck-engine-v2`; definido opt-in `allowEthernet` no Raio-X e `isEthernet` em `CheckEnvironment` (300 MB no cabo pela Decisão 192); mantido `MainViewModel.kt` intacto com wrapper fino em `LagcheckCatalogRepository` e novo coordenador de região em `core:session`; adotado fallback de plataforma igual ao Android; concentrada toda lógica/persistência em Kotlin no `engine-host` e fatiadas as etapas em 1–3 (Kotlin) e 4A–7 (WinUI) preservando `v1` durante a transição. Removida a Pendência 4 (Lucas corrigirá no canvas). Não verificados em runtime/compilação por ausência de terminal neste modo e ausência de Windows/.NET no Mac.

- **20/12/2026 · Lucas:** incluída no plano a Decisão 193 (Luiz): o Windows não leva jogo embutido. Ajustados escopo, catálogo, "Neste PC", etapa 1, aceite e riscos.

- **20/12/2026 · Mateus, 2ª revisão (Antigravity, Gemini Hydrogen Alto): `APPROVED WITH CONDITIONS`.** Os seis bloqueios resolvidos. Três condições para a etapa 1 e duas para a 2/3; somente leitura.
- **20/12/2026 · Lucas:** condições incorporadas ao plano; Compose Desktop aposentado (Decisão 194, Luiz); etapa 1 dividida em 1A e 1B.

- **20/12/2026 · Lucas:** etapa 1A escrita pelo Camillo e testada aqui: `:core:catalog:test` 79 testes e `:app:testProductionDebugUnitTest` 89 testes, sem falhas; `LagcheckCatalogRepositoryTest` sem alteração. Antes da mudança já falhava `UiStringsCompletenessTest` (`:core:session`, textos `LAGCHECK` nos widgets), sem relação com esta demanda. Restante da etapa 1 dividido em 1B e 1C.

- **20/12/2026 · Lucas:** etapa 1B feita pelo Camillo (a primeira execução parou sem editar, por não listar pastas; repetida com inventário). Lucas apagou a lista entregue e devolveu ao `build.gradle.kts` a configuração de telemetria, sem Compose (agora exige `-Plagcheck.packaged=true`). `:desktop:test` 137 testes (eram 145; saíram os 8 do mapa da interface) e `:engine-host:test` 6, sem falhas; distribuição sem jar de Compose. Já antes, o pacote do WinUI saía com a telemetria desligada. Falta atualizar as menções ao Compose em `AGENTS.md` e docs.

- **20/12/2026 · Lucas:** Decisão 195 (Luiz): telemetria do WinUI nasce ligada. A fazer, depois da 1C: tirar a exigência de `-Plagcheck.packaged=true` em `desktop/build.gradle.kts` e avisar no `package-winui.ps1` quando faltar ID ou segredo. Etapa 5: aviso curto nas boas-vindas e chave em Ajustes.

- **20/12/2026 · Lucas:** etapa 1C feita pelo Camillo. Lucas corrigiu três erros de compilação, um dado de teste e um erro de verdade: `catalog.snapshot` anunciava a região oficial do jogo e o teste media São Paulo (cerca de 200 jogos). Telemetria ligada por padrão no build (Decisão 195). Suíte: domain 259, catalog 77, network 98, desktop 135, engine-host 11, app 89, sem falhas; `core:session` 81 com a falha antiga dos widgets. No Mac, contra a base real: 556 jogos em 4,2 s (0,2 s com cache), capas IGDB baixadas e um teste completo do Fortnite (`ready`, 17 ms). Não verificado: WinUI, PowerShell e Windows.
- **Para a etapa 2:** a região medida ainda é sempre a referência (`sa-east-1`); a ordem de escolha da Decisão 177 entra agora.

- **20/12/2026 · Lucas:** etapa 2 feita pelo Camillo em módulos compartilhados (coordenador de região, `isEthernet`, Raio-X no cabo, localização só em memória). Corrigido um teste que esperava o valor que ele mesmo sobrescrevia.

- **20/12/2026 · Lucas:** etapa 3 feita pelo Camillo em três partes (núcleo do `v2`; histórico, acesso rápido e duelo; Raio-X). Testes: domain 259, catalog 77, network 101, session 87 (1 falha anterior: textos `LAGCHECK` nos widgets), engine-host 32, desktop 137, app 89. Conferido contra a base e a rede reais no Mac. Corrigido defeito que já existia no `DiagnosticsProber` (também usado pelo Android): endereço sem rota derrubava o teste de servidor em vez de tentar o próximo. Nomes de resposta adotados pelo Camillo por não estarem no esquema: `diagnostics.started`, `diagnostics.cancelled`, `analytics.tracked`. O histórico antigo do Windows é migrado sem apagar o arquivo; leituras com mais de 90 dias não aparecem.

- Revisão do Renan no motor (`lagcheck-engine-v2`): **BLOCKED**, 7 achados mais encerramento por EOF. Camillo corrigiu: cancelar e concluir viraram decisão atômica; rota ausente vira erro de transporte em vez de derrubar o host; `library.snapshot` só anuncia cidade que será medida; arquivo corrompido ou sem permissão não derruba o host; duas instâncias não sobrescrevem histórico. Testes locais: tudo passa, exceto `UiStringsCompletenessTest` (falha anterior, widget Android). Uma falha isolada em `loadPhaseSendsNothingWhenTheDownloadNeverStarts` não se repetiu em três rodadas. Falta o Renan reconferir as correções.

- **20/12/2026 · Lucas:** etapas 4A a 7 feitas pelo Camillo. Sem Windows aqui, a compilação foi feita pelo CI do PR #118; Lucas corrigiu os erros de compilação e de teste apontados.
- **20/12/2026 · revisões (Antigravity, só leitura):** Davi **reprovou** (idiomas, squad sem QR, teclado, movimento reduzido), Renan **bloqueou** o app (histórico apagado na troca da versão antiga, cancelamento, bandeja) e Mateus deu **DIVERGES** (sessão encerrada antes de gravar, capas sob demanda, eventos fora do contrato). Camillo corrigiu.
- **20/12/2026 · rechecagem:** Renan confirmou os sete bloqueios corrigidos; achou lote de capas acima do limite e corridas menores, que o Camillo corrigiu e o Renan aprovou por leitura. Davi manteve **reprovado** na rechecagem; os pontos dele foram corrigidos depois, menos o do Acesso Rápido (abaixo), e **não** foram reconferidos por ele, que só aprova o que vê rodando. O Mateus não reconferiu.
- **20/12/2026 · Lucas:** o desenho diz "Acesso rápido · testa em 1 clique", mas o protótipo abria a tela do jogo. Mantido o teste direto, como o texto promete. Luiz pode inverter.

- **20/12/2026 · primeira vez rodando (Claude Code, PC Windows 11 26300, cabo, 1920×1080, escala 100%, build local 0.4.0 de teste sobre `8d00dff` mais as correções deste registro; nada publicado):**
  - Corrigidos, vistos no app: queda do app ao abrir o Duelo (página sem XAML); lembrete antes da partida nunca chegava (faltava a DLL Insights no pacote); "Hong Kong · automático"; janela encolhia abaixo de 960×640; filtros do Histórico sem marcação; comparar abria par incompatível; texto do squad era o convite de duelo; voltar do seletor de servidor caía em tela sem saída; resultado salvo não trocava de idioma; resumo "Todos" do Histórico com nome errado; dicas "Esc"/"Ctrl+F" soltas; jitter "0 ms".
  - Corrigidos por revisão, só cobertos por teste ou leitura: corrida na troca de rede; corrida cancelar/concluir; bandeja; jars antigos na atualização; capa IGDB em "Neste PC" na mesma visita; comparador sem região; nome do filtro "Conexão geral"; frase final do squad ("Meu teste: …").
  - **Passou:** instalação limpa; reinstalar por cima mantendo histórico e preferências; teste completo (geral e Valorant) e rápido no cabo; novo teste logo após o resultado; trocar de servidor e cancelar no meio; Raio-X Internet, Minha rede (cabo) e Servidor; histórico e comparar; copiar imagem; QR exibido; link `lagcheck://` com o app aberto e placar; bandeja; reiniciar o Explorer (o processo segue vivo; o ícone não foi visto); lembrete entregue às 11:30:14 com o app na bandeja (registro do Windows; o aviso na tela não foi visto); capas nos 8 jogos de "Neste PC"; português, inglês e espanhol (telas principais); Tab com foco visível; 960×640 com rolagem.
  - **Não testado:** atualização a partir da 0.3.0 e da 0.1.0 (MSI); Wi-Fi; conexão limitada (50 MB); trocar de rede e suspender no meio; "Neste PC" com 9 jogos ou mais; salvar imagem em arquivo; conteúdo copiado de texto e link; QR lido por celular; clique no aviso do lembrete; Narrador; escala 125%–200%; primeira abertura sem internet; consumo de até 300 MB (não medido).
- **20/12/2026 · revisões:** **Davi** aprovou compartilhar, filtros, comparar e voltar do seletor. **Renan** liberou o commit no PR em rascunho, só por leitura de código. **Mateus** deu **DIVERGES** por um ponto (capa IGDB só aparecia ao reabrir a página); corrigido depois, sem nova conferência dele.
- **Divergências abertas em relação ao desenho (Davi), a resolver antes de sair do rascunho:** resultado instável sem a linha "Rede ocupada: +X ms" e com texto demais; detalhes sem os gráficos "Parado"/"Com a rede ocupada" e com textos do motor no idioma do dia do teste; Ajustes com mais linhas e jargão; Duelo sem "Compartilhar placar"; em 960×640, "Popular" quebra em segunda linha com nomes cortados.
- **Em aberto (Renan):** instalar por cima com o app na bandeja não provado; "Testar de novo" reaproveita o consentimento de dados (decisão de produto); histórico para de gravar sem aviso acima de 2 MiB; último disparo do lembrete não é persistido; o mínimo da janela usa a escala do monitor de abertura.
- **Para o Camillo:** um teste do Valorant deu "evitaria ranked" com a rede ocupada piorando só 3 ms; a causa provável (picos ou perda sob carga) não aparece na tela. Regra não alterada.
- **20/12/2026 · arte de fundo e Início (pedido do Luiz):** a arte passou a ser uma faixa no topo (Início e página do jogo), com os degradês do desenho e troca em fusão; o papel de parede fixo foi removido; a confirmação de teste mostra a arte do jogo escolhido; o teste e o resultado têm fundo liso, como no desenho; a arte do IGDB é baixada em 3840×2160; plataformas na ordem do desenho. Visto rodando: Início, confirmação, página do CS2 e Jogos (1920×1080, 100%). A arte do CS2 no catálogo é o logotipo do jogo; o Luiz decidiu manter: sendo a arte oficial, fica como está.

## Sign-off

- **Lucas:** PARCIAL — instalador, telas principais, medições no cabo, bandeja e lembrete vistos num PC com Windows; Wi-Fi, troca de rede, suspensão, atualização de versão antiga, Narrador e escalas não testados. Não liberado para publicação.
- **Luiz:** (release, publicação e produção)
- **20/12/2026 · publicação (pedido do Luiz):** `windows-v0.4.0` publicada como prévia a partir de a80c7b4, sem telemetria (sem ID e segredo no ambiente). Visto rodando: atualização da 0.3.0 com 5 leituras e preferências preservadas. Sem revisão nova do Renan nem do Davi nas últimas mudanças; a confirmação de que a autorização do IGDB cobre o Windows (Decisão 190) segue sem registro.
