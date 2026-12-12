# Missão D0 · Discovery do Lagcheck Diagnostics

**Data:** 12/12/2026  
**Base analisada:** `feature/diagnostics` (`cf2f0d7`, derivada de `feature/lagcheck-catalogo-remoto` com `android-play-alpha-2.0-b17`)  
**Worktree comparado (somente leitura):** `codex/paridade-android` (`/Users/giammattey/.codex/worktrees/paridade-android/Lagcheck`, base `8f040ad` + 58 itens não commitados)  
**Restrições consideradas:** custo recorrente zero; medição 100% no aparelho; sem fallback HTTP/ICMP disfarçado de UDP; sem acusar roteador ou operadora sem probe isolado; telemetria sem IP, host, gateway, SSID ou MAC; iOS 17+ e Android API 26+.

---

## 1. Matriz DX-01..DX-13 × Estado Atual

| ID | Capacidade | Estado | Prova no código (`feature/diagnostics` @ `cf2f0d7`) | Delta de `codex/paridade-android` |
| --- | --- | --- | --- | --- |
| **DX-01** | Servidor personalizado (IP/host, DNS, IPv4/IPv6, protocolo, cancelar/repetir/salvar) | **Ausente** | `UdpProbeTransport.kt` (`UdpProbeTransport`), `NWConnectionMeasurementTransport.swift` (`NWConnectionMeasurementTransport`), `CatalogModels.kt` (`ProbeProtocolKind`, `ProbeDestination`), `LagcheckCatalogMapping.kt` (`LagcheckCatalogMapping.payload` trava em `gamelift-ping.<region>.api.aws:7770`). Cancelar/repetir existe só para jogos (`CheckOrchestrator.kt`, `DeepCheckSessionCoordinator.swift`). | Sem alteração para DX-01. |
| **DX-02** | Minha rede (gateway, RTT, jitter, perda, picos; Wi-Fi/ethernet/móvel/VPN/permissão negada) | **Parcial** | **Existe:** `GatewayProber.kt` (`GatewayProber.probeWithSamples`, `UdpDnsGatewayExchange` UDP/53 com Bit QR), `WiFiLocalGatewayProber.swift` (`BSDWiFiLocalGatewayProber`), `CheckReading.kt` (`CheckReading.evaluate`), `AndroidRadioTelemetryProvider.kt` (Wi-Fi freq/RSSI/PHY, IPv4/gateway). **Falta:** perda/picos locais dedicados; **Ethernet e VPN-only são bloqueados** por `MainViewModel.kt` (`startCheck` → `Screen.ConnectionRequired`) e `DeepCheckSessionCoordinator.swift` (`requiresWiFi`); iOS `Info.plist` não declara `NSLocalNetworkUsageDescription`. | Traz `GatewayProber.probeWithSamples`, `CheckReading.kt` e `wifiReading` em `CheckOrchestrator.kt`, mas todos **já idênticos** em `cf2f0d7`. |
| **DX-03** | Internet (destinos externos de referência, P50, P95, máx, jitter, perda; sem Mbps) | **Parcial** | **Existe:** `QualityEvaluator.kt` (`QualityMetrics`: P50, P95, P99, jitter, perda, `worstSpikeMilliseconds`, `outOfOrderCount`), `CheckReading.kt` (`typical`, `minimum`, `peak`, `count`), 21 beacons AWS GameLift (`GlobalProbeRegions.kt`, `GlobalProbeRegistry.swift`) e `OfficialGameCatalog.genericGaming`. **Falta:** lista de referências externas fora do fluxo de jogo e sem veredito/score gamer. | Traz `CheckReading.kt` / `QuickResultScreen.kt` (já idênticos em `cf2f0d7`), ainda presos ao fluxo de jogo. |
| **DX-04** | Favoritos e histórico por destino | **Parcial** | **Existe por `gameId`:** `FavoriteGames.kt` (máx. 3 jogos, exclui `generic-gaming`), `FavoriteGamesStore.swift`, `HistoryRepository.kt` (JSON local, 90 dias / 100 por `gameId`), `SwiftDataMeasurementHistoryRepository.swift` (`StoredMeasurementRecord` por `gameID`), `StabilitySummaryEvaluator.kt`. **Falta:** favoritos e histórico por `targetKey` (host/IP/protocolo) isolados da curva de jogos. | `FavoriteGames.kt` (`MAX=3`), `HistoryScreen.kt` e `StabilityEvolutionSection.kt` já idênticos em `cf2f0d7`; diverge só em `PreferencesRepository.kt` (`migrateGameIds` ausente no worktree antigo). |
| **DX-05** | Diagnóstico correlacionado (gateway + externo + região + destino, hipótese e próxima ação determinística) | **Parcial** | **Existe:** `RootCauseEvaluator.kt` (`root-cause-v2`), `RootCauseIsolationModels.swift`, `RootCauseCoordinator.swift` (iOS, 800 ms, gateway + WAN + `PlatformHealth`), `GameReadinessEvaluator.kt` (`readiness-v3.0`). **Falta:** ligar destino personalizado + referências externas + regiões numa matriz determinística sem usar `GatewayProbeOutcome.Unobservable` fixo (`CheckOrchestrator.kt:175`). | Sem mudança em `RootCauseEvaluator`. |
| **DX-06** | Regiões (comparativo / multi-região) | **Parcial** | **Existe:** 21 regiões em `GlobalProbeRegions.kt` / `GlobalProbeRegistry.swift`, `RegionalPreReadCoordinator.kt` / `RegionalPreReadCoordinator.swift`, `RegionalSelectionRule.kt`, `RouteMeasurementMap.kt`. **Falta:** painel comparativo de todas as regiões medidas (hoje escolhe 1 vencedora ou abre `RegionSheet`). | Atrasado: não possui `RegionSheet`, `RemoteRegionRule` nem `RegionArea` (Decisão 177). |
| **DX-07** | Teste sob carga | **Existe** *(acoplado a jogo)* / **Parcial** *(para DX)* | `HttpLoadTransport.kt`, `URLSessionLoadTransport.swift`, `DeepCheckEvaluator.kt` (`deep-load-impact-v4`, `BufferbloatRuleV1` notas `A+`..`F`), Worker `GET /v1/load` (`apps/worker/src/index.js`), `CellularDataConsentSheet.swift`. Falta disparo isolado para destino DX. | Sem alteração estrutural na carga. |
| **DX-08** | Comparação | **Parcial** | `HistoryScreen.kt` (`CompareTestsBottomSheet`) e `StabilityEvolutionSection.swift` (`comparison`) comparam sessões do mesmo jogo/rede/região; `HostDuelModels.kt` compara 2 links 1v1. Falta comparar alvos diferentes (ex.: destino A × destino B ou Wi-Fi × 5G). | `HistoryScreen.kt` e `HostDuelModels.kt` já idênticos em `cf2f0d7`. |
| **DX-09** | Monitoramento contínuo | **Ausente** | Sessões finitas (`CheckOrchestrator.kt`, `QuickCheckOrchestrator.kt`, `DeepCheckSessionCoordinator.swift`). `PreMatchReminder.kt` é apenas lembrete diário; `NetworkPathWatcher.kt` e `NWPathMonitorNetworkPathObserver.swift` apenas cancelam sessão em troca de rede. | Ausente. |
| **DX-10** | Rota / traceroute | **Ausente** | Zero referências em `apps/ios/Sources`, `apps/android/core` e `apps/android/app/src/main` a `traceroute`, `IP_TTL`, `IPV6_UNICAST_HOPS` ou coleta salto-a-salto. | Ausente. |
| **DX-11** | DNS (diagnóstico de resolução e comparação de resolvedores) | **Ausente** | `UdpDnsGatewayExchange` (`GatewayProber.kt`) e `BSDWiFiLocalGatewayProber.probeHostDNSQuery` (`WiFiLocalGatewayProber.swift`) enviam só query hardcoded `"local"` na porta 53 do gateway para RTT; `UdpProbeTransport.kt` resolve host via `InetAddress.getByName` sem expor tempos nem registros A/AAAA. | Ausente. |
| **DX-12** | NAT | **Parcial** *(suspenso)* | Modelos e codecs existem (`NatModels.kt`, `NATTopologyModels.swift`, `StunPacketCodec.kt`, `StunPacketCodec.swift`, `UseCaseEvaluator.kt`), mas `StunTopologyProbe.kt:33` e `StunProbeClient.swift:57` estão suspensos retornando `INCONCLUSIVE` / `.inconclusive` por abrirem 1 socket por troca. | Não reativa NAT. |
| **DX-13** | Catálogo colaborativo | **Ausente** | Catálogo é somente leitura vindo de `/v2/catalog` (`LagcheckCatalogRepository.kt`, `LagcheckCatalogRepository.swift`, `RemoteCatalogV2.kt`). Sem envio, votação ou moderação de servidores. | Fluxo antigo (`catalog-v3` + IGDB), também sem colaboração. |

---

## 2. Viabilidade iOS 17+ e Android API 26+

### A medição UDP atual pode ser apontada para destino arbitrário?
**Não diretamente.** `UdpProbeTransport` (Android) e `NWConnectionMeasurementTransport` (iOS) validam resposta estrita de protocolo (`PingBeaconCodec` `NLPG` 33 B, `PlayFabQosCodec` `0xFFFF P 0x01`, `SteamQueryA2sCodec` `A2S_INFO`). Um servidor arbitrário (VPS, site, roteador ou servidor de jogo sem query pública) não ecoará esses pacotes, resultando em `TIMEOUT` / `INCONCLUSIVE`.

Para destino arbitrário sem backend/proxy e sem root:
1. **Protocolos compatíveis explícitos:** `Steam A2S` (quando o usuário informar porta de query de servidor Source/Steam), `DNS UDP/53` (para resolvedores DNS) e `STUN Binding` (para servidores STUN).
2. **TCP Connect RTT:** `NWConnection(.tcp)` (iOS) e `SocketChannel`/`Socket.connect` (Android) funcionam sem privilégio para qualquer `host:porta` TCP aberta; medem RTT de handshake e falha/timeout de conexão. **Deve ser rotulado explicitamente como `TCP`** (nunca como UDP nem alimentando `readiness-v3.0`).
3. **ICMP Echo (Ping):**
   - **iOS 17+:** `NWConnection` não suporta ICMP, mas BSD `socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP)` / `IPPROTO_ICMPV6` (padrão `SimplePing`) funciona sem root nem entitlement especial.
   - **Android API 26+:** `java.net.DatagramSocket` não expõe `IPPROTO_ICMP` e `InetAddress.isReachable()` cai em TCP porta 7 quando sem permissão. ICMP real exige **JNI/NDK** (`socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP)`, sujeito à política `ping_group_range` do kernel em alguns aparelhos) ou execução de `/system/bin/ping` (saída varia por OEM e sujeita a restrições SELinux/execução).

### Viabilidade e permissões por item

| Item | iOS 17+ (API, permissão e limite) | Android API 26+ (API, permissão e limite) |
| --- | --- | --- |
| **DX-01** | `NWBrowser`/`getaddrinfo` ou `NWEndpoint.hostPort` para DNS A/AAAA; `NWConnection(.tcp)` e BSD `SOCK_DGRAM`/`IPPROTO_ICMP`; UDP só com codec explícito. Proibir host inválido/loopback não intencional. | `InetAddress.getAllByName` (IPv4/IPv6); `Socket` TCP; UDP `DatagramSocket` para codecs suportados; ICMP via NDK `SOCK_DGRAM` (sujeito ao kernel) ou diferido pós-D1. Só precisa de `INTERNET`. |
| **DX-02** | **Crítico:** `Info.plist` hoje **não declara `NSLocalNetworkUsageDescription`**. Sem ela e tratamento de permissão negada (`.waiting` / `POSIXError`), sondas LAN/gateway falham em silêncio. `NWPathWiFiAvailability` precisa aceitar `.wiredEthernet` e detectar interface `utun`/VPN sem confundir com ausência de rede. Rádio Wi-Fi (RSSI/banda) permanece indisponível sem entitlement restrito. | `ConnectivityManager.getLinkProperties()` entrega gateway, DNS do sistema e IP local apenas com `ACCESS_NETWORK_STATE`. `AndroidRadioTelemetryProvider` já lê Wi-Fi (opcional: `NEARBY_WIFI_DEVICES` API 33+, `ACCESS_FINE_LOCATION` <=32). Negar permissão de rádio não bloqueia probe local. Liberar `TRANSPORT_ETHERNET` e `TRANSPORT_VPN` em `MainViewModel.startCheck`. |
| **DX-03** | Totalmente viável com `NWConnectionMeasurementTransport` contra os beacons GameLift + TCP/ICMP se habilitados. Sem mudança de permissão. | Totalmente viável com `UdpProbeTransport` contra os beacons GameLift + TCP Connect. Sem permissão adicional. |
| **DX-04** | SwiftData (`StoredMeasurementRecord`) migrado com chave composta (`targetKind` + `targetKey`) ou tabela separada; UserDefaults/SwiftData para destinos salvos. | `HistoryRepository` (`measurement_history.json`) ou store separado para `diagnostics_history.json` + `SharedPreferences` para destinos favoritos. |
| **DX-05** | Motor puro em KMP (`LagCheckEngine` XCFramework); iOS só coleta observações isoladas (gateway, externo, destino) e passa ao motor. | Mesmo motor KMP direto em `:core:domain`; paridade 1:1. |
| **DX-06** | `NWRegionalPreReadCollector` já sonda múltiplas regiões em paralelo; falta expor tabela com P50/perda/jitter de todas em vez de só a vencedora. | `RegionalPreReadCoordinator` já sonda regiões em paralelo (`async/awaitAll`); basta retornar lista completa ao domínio/UI. |
| **DX-07** | `URLSessionLoadTransport` já existe; exigir consentimento explícito em `.cellular` (Decisão 36). | `HttpLoadTransport` já existe; exigir consentimento em `TRANSPORT_CELLULAR`. |
| **DX-08** | UI SwiftUI sobre entradas históricas ou duas execuções sequenciais; cálculo comparativo no KMP. | UI Compose sobre entradas históricas ou duas execuções sequenciais; mesmo cálculo no KMP. |
| **DX-09** | **Limitação forte:** iOS encerra sockets/tarefas de rede em segundos ao ir para background; viável apenas com tela ativa (foreground) e `UIApplication.isIdleTimerDisabled` opcional. | Viável em foreground; se precisar rodar com tela apagada exige `ForegroundService` + notificação persistente (não recomendado no corte inicial). |
| **DX-10** | **Restrição de sandbox:** Darwin não expõe `IP_RECVERR` para sockets UDP sem root; requer `SOCK_DGRAM` `IPPROTO_ICMP` com `IP_TTL`/`IPV6_UNICAST_HOPS` lendo respostas ICMP `Time Exceeded` (validação física obrigatória em iOS 17+). | Sem root em Java puro não há `IP_TTL` + `IP_RECVERR`; requer NDK/C (`setsockopt(IP_TTL)` + `IP_RECVERR` ou `IPPROTO_ICMP`) ou parser de `/system/bin/ping -t <ttl>`. |
| **DX-11** | `NWConnection` UDP/53 e DoH (`URLSession` HTTPS) funcionam sem permissão; **limitação:** ler os DNS configurados pelo sistema/VPN no iOS público via `res_ninit` nem sempre reflete DoH/VPN do sistema. | `LinkProperties.dnsServers` dá os DNS ativos nativamente (`ACCESS_NETWORK_STATE`); UDP/53 e DoH (`HttpURLConnection`) funcionam sem restrição. |
| **DX-12** | Exige socket UDP único (BSD `sendto`/`recvfrom` ou `NWParameters.requiredLocalEndpoint`) consultando 2 alvos. **Limitação:** `stun.l.google.com:19302` não suporta RFC 5780 `CHANGE-REQUEST` (só prova IP público/CGNAT provável e consistência de mapeamento, não Cone completo). | `DatagramSocket` sem `connect()` permite enviar da mesma porta local para 2 servidores STUN. Mesma limitação de servidor RFC 5780 a custo zero. |
| **DX-13** | Inviável a custo zero sem moderação/backend próprio e sem violar o isolamento de `nolaggy-deep-check` / `lagcheck-site`. | Idem iOS. |

---

## 3. Endpoints de Referência Existentes (Sem Infraestrutura Nova)

| Recurso | Local / Contrato | Serve para DX-03 / DX-06? | Limite / Restrição |
| --- | --- | --- | --- |
| **21 Beacons AWS GameLift** | `GlobalProbeRegions.kt`, `GlobalProbeRegistry.swift`, `/v2/catalog` (`beacons`), porta UDP `7770`, protocolo `NLPG` (33 B) | **Sim (direto).** Zero infraestrutura, baixa latência, eco UDP determinístico com nonce/sequência e cobertura global (Américas, Europa, Ásia/Pacífico, Oriente Médio/África). | Mede rota até borda AWS (referência em nuvem), nunca "internet genérica" sem rótulo da região AWS. |
| **Worker `nolaggy-deep-check` (`GET /v1/load`)** | `apps/worker/src/index.js`, `WorkerEndpoints.kt` | **Não para DX-03/DX-06.** Serve só para carga HTTP em **DX-07** (stream de 10 MB `no-store`). | É HTTP/TCP na borda Cloudflare (não UDP) e a squad não acessa a conta Cloudflare para alterá-lo (Decisão 158). |
| **Worker `nolaggy-deep-check` (`POST /v1/telemetry`)** | `apps/worker/src/index.js`, `TelemetryClient.kt`, `CloudflareWorkerAnalyticsTracker.swift` | **Não para medições;** aceita apenas 4 eventos fixos de jogo (`app_open`, `check_started`, `verdict_viewed`, `retest_started`). | Eventos DX categóricos devem ir pelo Firebase Analytics (`ProductAnalytics.kt` / `AnalyticsEvent.swift`), não por alteração desse Worker. |
| **Site `lagcheck-site` (`/v2/catalog`, `/v1/approx-location`, `/api/status`)** | `LagcheckCatalogRepository.kt`, `ApproxLocationClient.swift`, `DirectPlatformHealthClient.swift` | **Apoio.** `/v2/catalog` já entrega a lista viva dos 21 `beacons`; `/v1/approx-location` posiciona o mapa; `/api/status` alimenta DX-05 (plataforma). | Não é alvo de probe UDP; manter somente leitura. |
| **STUN público (`stun.l.google.com:19302`, `stun1...`)** | `StunTopologyProbe.kt`, `StunProbeClient.swift` | **Não para DX-03/DX-06.** Já proibido para medir qualidade pela Decisão 68. | Útil apenas para futuro **DX-12** (IP reflexivo / detecção parcial de CGNAT e mapeamento no mesmo socket). |

---

## 4. Esforço Estimado e Dependências

Legenda: **P** (1–3 dias), **M** (4–8 dias), **G** (9+ dias).

| Item | Motor KMP | Android | iOS | Dependências |
| --- | --- | --- | --- | --- |
| **DX-01** Servidor personalizado (TCP + UDP suportados + DNS básico) | **P** | **M** | **M** | Base de transporte multi-protocolo explícito; avaliador neutro (sem `readiness-v3.0`). |
| **DX-02** Minha rede (gateway, VPN/Ethernet, Local Network iOS) | **P** | **M** | **M** | Declaração `NSLocalNetworkUsageDescription` (iOS) e desbloqueio de Ethernet/VPN nos coordenadores. |
| **DX-03** Internet (destinos externos de referência) | **P** | **P** | **P** | Reutiliza 21 beacons GameLift + novo avaliador neutro KMP (compartilhado com DX-01). |
| **DX-04** Favoritos e histórico por destino | **P** | **M** | **M** | Depende do schema de alvo (`targetKey`, `protocol`) de DX-01/DX-03; isolado da curva de jogos. |
| **DX-05** Diagnóstico correlacionado | **M** | **P** | **P** | Depende de DX-01 + DX-02 + DX-03 + DX-06 (coleta padronizada de cada camada). |
| **DX-06** Regiões (visão comparativa multi-região) | **P** | **P** | **P** | Usa `RegionalPreReadCoordinator` já existente; precisa apenas modelo comparativo e tela. |
| **DX-07** Teste sob carga (em modo DX) | **P** | **P** | **P** | Reutiliza `HttpLoadTransport`/`URLSessionLoadTransport` + fluxo de consentimento móvel; depende de DX-01/DX-03. |
| **DX-08** Comparação (entre alvos/redes) | **P** | **M** | **M** | Depende de DX-04 (entradas comparáveis salvas) ou executor paralelo/sequencial de 2 alvos. |
| **DX-09** Monitoramento contínuo | **P** | **M** | **M** | Depende de DX-01/DX-02/DX-03; no iOS limitado a foreground ativo. |
| **DX-10** Rota / traceroute | **P** | **G** *(NDK/ICMP)* | **G** *(BSD ICMP + device)* | Independente de D1; requer prova física obrigatória em iOS 17 e múltiplos Androids. |
| **DX-11** DNS (resolução + comparativo de resolvedores) | **P** | **P** | **M** | Parcialmente independente; compartilha parsing de host/IP de DX-01. |
| **DX-12** NAT (socket único + CGNAT/mapeamento) | **P** | **M** | **M** | Requer refactor de `StunTopologyProbe` / `StunProbeClient` + definição de servidor STUN RFC 5780 ou escopo reduzido. |
| **DX-13** Catálogo colaborativo | **—** | **M** | **M** | Bloqueado por ausência de backend/moderação a custo zero; depende de decisão de infra. |

---

## 5. Proposta de Corte do D1 (Menor Core Útil)

O objetivo do **D1 · Core** é entregar diagnóstico independente de jogos nos dois apps usando 100% da infraestrutura já existente, **sem depender de NDK/ICMP customizado no dia 1** e **sem misturar métricas de diagnóstico com o veredito de jogos (`readiness-v3.0`)**.

### O que entra no D1
1. **Motor KMP (`apps/android/core/domain`):**
   - Contrato neutro `DiagnosticsReading` (`diagnostics-reading-v1`), independente de perfil gamer: recebe amostras e entrega **mediana (P50), P95, máximo, mínimo, jitter médio, perda (%) e contagem de válidas/falhas**, além do **protocolo efetivamente medido** (`UDP_GAMELIFT`, `UDP_STEAM_A2S`, `UDP_DNS_LOCAL`, `TCP_CONNECT`). **Nunca emite score 0–100 nem `GameReadinessVerdict`.**
   - Validador/normalizador puro de alvo personalizado (`host`/`IP`, porta válida `1..65535`, protocolo).
2. **DX-01 · Servidor personalizado:**
   - Campo de IP ou hostname + porta (padrão `443` para `TCP Connect`, ou porta explícita para `Steam A2S`).
   - Resolução DNS exibindo os IPs resolvidos (IPv4/IPv6) antes/durante a leitura e qual IP respondeu.
   - Seleção explícita do protocolo (`TCP Connect` ou `UDP Steam A2S`); sem fallback silencioso entre protocolos.
   - Orçamento fixo curto (ex.: 15–20 sondas em ~10–15 s), botões **Cancelar**, **Repetir** e **Salvar destino**.
3. **DX-02 · Minha rede:**
   - Desbloqueio de **Ethernet** e **VPN ativa** no início da sessão (removendo o bloqueio atual de `ConnectionRequired`/`requiresWiFi` quando houver interface `satisfied` no sistema).
   - Leitura do gateway local (UDP/53 com validação TxID + QR) quando em Wi-Fi/Ethernet com gateway IPv4, exibindo: interface ativa (`Wi-Fi` / `Dados móveis` / `Ethernet` + flag `VPN ativa`), RTT mediana, P95, máximo, jitter, perda local e estado explícito quando o roteador não responder (`Não observável`) ou quando a permissão for negada.
   - iOS: adicionar `NSLocalNetworkUsageDescription` no `Info.plist` e tratar recusa de Rede Local sem travar medição externa. Android: manter rádio Wi-Fi (`AndroidRadioTelemetryProvider`) opcional.
4. **DX-03 · Internet (Referências externas):**
   - Presets prontos usando **apenas os beacons AWS GameLift UDP já homologados** (ex.: referência mais próxima medida pela pré-leitura + 3–4 regiões-chave selecionáveis, ex.: São Paulo, Virgínia, Frankfurt, Tóquio), exibindo P50, P95, máximo, jitter e perda com protocolo `UDP_GAMELIFT` explícito e sem medidor de Mbps.
5. **DX-04 · Favoritos e histórico por destino:**
   - Persistência local dedicada para alvos salvos (favoritos de diagnóstico separados dos 3 atalhos de jogos da Decisão 166) e histórico local por `targetKey` (retenção 90 dias / 100 por destino), sem entrar na curva `stability-summary-v2` de jogos.
6. **Entrada simples e telemetria categórica:**
   - Ponto de entrada discreto na interface atual (sem criar 5ª aba na barra inferior) — ex.: atalho "Diagnóstico de rede" em `Início` ou `Ajustes`, com 3 segmentos internos (`Minha rede` / `Internet` / `Servidor`).
   - Telemetria somente via Firebase Analytics com campos estritamente categóricos (`dx_check_started`, `dx_check_completed`, `dx_target_saved` contendo `target_kind`, `protocol`, `network_type`, `outcome_status`; **nunca** `host`, IP, porta, gateway, SSID ou MAC).

### O que fica FORA do D1
- Correlação automática de causa raiz em alvos livres (**DX-05 → D2**), comparativo multi-região completo (**DX-06 → D3**), estresse sob carga no Diagnostics (**DX-07 → D3**), comparação lado a lado (**DX-08 → D3**), monitoramento contínuo (**DX-09 → D4**), traceroute (**DX-10 → D4**), ICMP nativo via NDK no Android (fica como evolução D1.1/D2 caso TCP + A2S não baste), DNS benchmark (**DX-11 → D5**), NAT (**DX-12 → D5**) e catálogo colaborativo (**DX-13 → D5**).

### Texto sugerido para nova decisão em `docs/DECISOES.md` (não gravado)

> #### Decisão 178 *(Proposta para aprovação de Luiz)*
>
> - **Título:** Lagcheck Diagnostics — Corte D1 (Core: Servidor personalizado, Minha rede, Internet e Histórico por destino) no iOS e Android.
> - **Status Atual:** **Proposta (aguardando aprovação do dono do produto).**
> - **Frentes envolvidas:** Luiz (dono do produto), Marco, Bruno, Camillo e Renan.
> - **Contexto e Problema:** Hoje o app só mede rotas fixas de jogos (`gamelift-ping.*.api.aws` / catálogo remoto) e bloqueia conexões Ethernet ou VPN-only antes da medição. Jogadores que querem testar um servidor específico (IP/hostname), checar a própria rede local ou medir referências externas sem contexto de jogo não têm fluxo dedicado.
> - **Decisão:**
>   1. **Contrato neutro no motor KMP (`diagnostics-reading-v1`):** cria avaliação separada de `readiness-v3.0`, entregando P50, P95, máximo, mínimo, jitter, perda (%) e protocolo explícito (`UDP_GAMELIFT`, `UDP_STEAM_A2S`, `UDP_DNS_LOCAL`, `TCP_CONNECT`), **sem nota 0–100 e sem veredito de Ranked**.
>   2. **Protocolo explícito e zero fallback oculto:** DX-01 suporta resolução DNS (IPv4/IPv6 visíveis), `TCP Connect` e `UDP Steam A2S` na porta informada, sem disfarçar TCP/HTTP/ICMP como UDP.
>   3. **Minha rede (DX-02) sem falsas acusações:** libera execução em Wi-Fi, Celular, Ethernet e VPN ativa; declara `NSLocalNetworkUsageDescription` no iOS; gateway UDP/53 permanece leitura observacional (sem resposta = `Não observável`, sem culpar roteador).
>   4. **Internet (DX-03) a custo zero:** usa exclusivamente os beacons AWS GameLift já homologados como referências regionais identificadas, sem medidor de Mbps e sem proxy de backend.
>   5. **Favoritos/Histórico isolados (DX-04) e entrada sem 5ª aba:** histórico e favoritos de destinos ficam separados do Acesso Rápido (Decisão 166) e da curva de jogos; entrada única sem alterar as 4 abas principais.
>   6. **Telemetria estritamente categórica:** eventos no Firebase carregam apenas `target_kind`, `protocol`, `network_type` e `outcome_status`; **proibido** enviar IP, hostname, porta, gateway, SSID ou MAC. Sem alteração do Worker `nolaggy-deep-check` e sem anúncios nas telas de medição DX.
> - **Critérios de validação e aceite:** vetores unitários `diagnostics-reading-v1` no `:core:domain`; testes de unidade e UI em iOS e Android; prova em iPhone físico (incluindo negação de Rede Local) e Android físico (Wi-Fi, 4G/5G, VPN e permissão de rádio negada); revisão independente de Renan (privacidade, ausência de PII na telemetria e integridade diagnóstica).

---

## 6. Riscos e Conflitos

### A) Conflitos / tensões com decisões vigentes
- **Decisões 43, 50, 134, 135 e 168 (Veredito e Score):** impedir que DX-01/DX-02/DX-03 emitam score 0–100 ou veredito `PRONTO PARA RANKED`, e impedir que testes DX poluam `StabilitySummaryEvaluator` (Decisão 143/167).
- **Decisões 50, 55, 69 e 135 (Integridade do Gateway):** como o probe do gateway usa UDP/53 (DNS) e pode ser encaminhado pelo roteador, qualquer lentidão nele não pode acusar Wi-Fi nem operadora sem prova isolada.
- **Decisões 50, 108 e 109 (Privacidade da Telemetria):** em DX-01 o usuário digita IP/hostname livre. Nunca passar o texto digitado para `game_id` ou parâmetros de analytics (risco direto de vazar IP/host privado para GA4/Firebase).
- **Decisões 12, 101 e 158 (Worker `nolaggy-deep-check`):** não ampliar o Worker nem contar com deploy nele (conta inacessível à squad).
- **Decisões 80, 98, 145 e 166 (Navegação e Acesso Rápido):** manter exatamente 4 abas (`Início`, `Jogos`, `Histórico`, `Ajustes`) e 3 favoritos de jogos sem auto-substituição; favoritos de DX-04 precisam de espaço próprio fora do Acesso Rápido.
- **Decisões 36 e 168 (Dados móveis e carga):** se DX-07 for usado depois, continua obrigatório consentimento explícito em rede móvel antes de qualquer carga HTTP.
- **Decisões 82, 96, 97 e 170 (Anúncios):** não exibir AdMob em telas de entrada/medição/erro/detalhes DX.
- **Decisão 177 (Catálogo remoto):** `LagcheckCatalogMapping` hoje bloqueia qualquer destino fora dos 21 hosts GameLift. Fluxo DX deve consumir um resolvedor de alvo próprio, sem quebrar a trava do catálogo de jogos.

### B) Conflitos prováveis entre `codex/paridade-android` (não commitado) e a base `feature/diagnostics` (`cf2f0d7`)
Dos 58 itens modificados ou novos em `codex/paridade-android`, **28 já estão integrados e idênticos** em `cf2f0d7` (incluindo `CheckReading.kt`, `QuickCheckOrchestrator.kt`, `QuickResultScreen.kt`, `GatewayProber.kt`, `CheckOrchestrator.kt`, `HistoryScreen.kt`, `StabilityEvolutionSection.kt`, `HistoryPresentationState.kt`, `FavoriteGames.kt`, `HostDuelModels.kt`, `HomeScreen.kt`, `SettingsScreen.kt` e `ENGINE_CONTRACT.md`).

Os **30 arquivos restantes divergem** porque `codex/paridade-android` foi baseado antes das Decisões 169–177 e causariam regressão ou conflito direto se mesclados sem descarte seletivo:
1. **Catálogo remoto v2 (Decisão 177) vs catálogo embutido + IGDB ao vivo:** `MainViewModel.kt`, `GameSelectionScreen.kt`, `GameCover.kt`, `GameCoverTest.kt` e `LagCheckEngine.kt` em `paridade-android` ainda usam `catalog-base.json` (`RemoteCatalogSyncRepository`), `IgdbCatalogClient` e mapa estático de capas, conflitando diretamente com `LagcheckCatalogRepository` (`/v2/catalog`), `RemoteCatalogV2` e `coverUrl` remoto de `cf2f0d7`.
2. **Seletor de região e região do jogo (Decisões 175 e 177):** `RegionalSelectionScreen.kt`, `CheckCockpitScreen.kt`, `VerdictScreen.kt`, `TechnicalDetailsScreen.kt`, `CheckHistoryItemDetailsScreen.kt` e `ScreenStrings.kt` em `cf2f0d7` adicionaram `RegionSheet`, `changeRegionDuringTest`, `regionChoices` e `regionIsGameScope`, ausentes em `paridade-android`.
3. **Boas-vindas e migração de IDs (Decisão 169):** `MainActivity.kt`, `PreferencesRepository.kt`, `LagCheckAppSmokeTest.kt` e `PreferencesRepositoryCheckModeTest.kt` divergem porque `GamingOnboardingScreen`, `onboardingCompleted` e `migrateGameIds` só existem em `cf2f0d7`.
4. **Mapa e compartilhamento:** `RouteMeasurementMap.kt` (`focusIds` e ocultação de rótulo fora do enquadramento) e `ShareMediaScene.kt` (`artworkUrl` remoto em `cf2f0d7` vs `null` em `paridade-android`).
5. **`docs/DECISOES.md`:** `paridade-android` acrescenta as Decisões 166–168 ao final do arquivo, onde `cf2f0d7` já registrou até a Decisão 177.

**Recomendação de integração:** não fazer merge/cherry-pick cego de `codex/paridade-android` para `feature/diagnostics`; os componentes de núcleo das Decisões 166–168 que importam para Diagnostics (`CheckReading`, `QuickCheckOrchestrator`, `GatewayProber.probeWithSamples`) **já estão presentes em `cf2f0d7`**.

---

## 7. Verificado × Não Verificado

### Verificado diretamente no repositório (leitura estática e `git`/`diff`)
- Leitura de código-fonte e contratos em `apps/android/core/domain` (`LagCheckEngine.kt`, `QualityEvaluator.kt`, `DeepCheckEvaluator.kt`, `GameReadinessEvaluator.kt`, `RootCauseEvaluator.kt`, `StabilitySummaryEvaluator.kt`, `RegionalSelectionRule.kt`, `CheckReading.kt`, `FavoriteGames.kt`, `ProbeSample.kt`, `NatModels.kt`, `RemoteCatalogV2.kt`, `RouteReport.kt`), `apps/android/core/catalog` (`CatalogModels.kt`, `GlobalProbeRegions.kt`, `LagcheckCatalogMapping.kt`), `apps/android/core/network` (`UdpProbeTransport.kt`, `ProbeLedger.kt`, `GatewayProber.kt`, `StunTopologyProbe.kt`, `StunPacketCodec.kt`, `HttpLoadTransport.kt`, `TelemetryClient.kt`, `WorkerEndpoints.kt`, `PlatformHealthClient.kt`, codecs), `apps/android/core/session` (`CheckOrchestrator.kt`, `QuickCheckOrchestrator.kt`, `LocalNetworkReport.kt`, `TelemetryReporter.kt`, `RegionalPreReadCoordinator.kt`), `apps/android/core/telemetry-radio` (`AndroidRadioTelemetryProvider.kt`) e `apps/android/app` (`AndroidManifest.xml`, `MainActivity.kt`, `MainViewModel.kt`, `HistoryRepository.kt`, `LagcheckCatalogRepository.kt`, `ProductAnalytics.kt`, `NetworkPathWatcher.kt`, `HistoryScreen.kt`, `CheckCockpitScreen.kt`).
- Leitura de código-fonte iOS em `apps/ios/Sources` (`Info.plist`, `Nolaggy.entitlements`, `AppNavigation.swift`, `NWConnectionMeasurementTransport.swift`, `WiFiLocalGatewayProber.swift`, `BSDGatewayProbingAdapter.swift`, `StunProbeClient.swift`, `LocalNetworkTelemetrySnapshot.swift`, `LocalInterfaceAddressResolver.swift`, `NWPathWiFiAvailability.swift`, `NWPathMonitorNetworkPathObserver.swift`, `DeepCheckSessionCoordinator.swift`, `MeasurementSessionCoordinator.swift`, `RootCauseCoordinator.swift`, `SwiftDataMeasurementHistoryRepository.swift`, `CloudflareWorkerAnalyticsTracker.swift`, `ApproxLocationClient.swift`, `DirectPlatformHealthClient.swift`, `LagcheckCatalogMapping.swift`, `PilotCatalog.swift`, `RemoteCatalog.swift`, `GlobalProbeRegistry.swift`, `MeasurementModels.swift`, `GatewayProbeModels.swift`, `RootCauseIsolationModels.swift`, `MeasurementHistoryEntry.swift`, `DeepCheckFeatureView.swift`, `QuickCheckOrchestration.swift`, `QuickCheckFeatureView.swift`, `HistoryFeatureView.swift`, `StabilityEvolutionSection.swift`, `NetworkCockpitView.swift`).
- Leitura de `apps/worker/src/index.js`, `apps/worker/wrangler.jsonc`, `docs/ROADMAP.md`, `docs/02-arquitetura.md`, `apps/android/core/domain/ENGINE_CONTRACT.md`, `docs/DECISOES.md` e `docs/operacao/diagnostics-plano-de-releases.md`.
- Comparação estática completa dos 58 arquivos modificados/novos de `/Users/giammattey/.codex/worktrees/paridade-android/Lagcheck` contra `feature/diagnostics` (`cf2f0d7`).

### Não verificado (fora do escopo de D0 / proibido nesta missão)
- Compilação Gradle, Xcode ou execução de suítes de teste (`./gradlew`, `xcodebuild`, `npm test`) não foram executadas.
- Comportamento em aparelho físico iOS 17+ (fluxo real do prompt de Local Network com `NSLocalNetworkUsageDescription`, permissões negadas e sockets `SOCK_DGRAM` `IPPROTO_ICMP` com `IP_TTL` para traceroute).
- Comportamento em aparelhos Android físicos API 26+ (suporte do kernel a `ping_group_range` para ICMP não-privilegiado via NDK, comportamento de `LinkProperties` sob VPNs comerciais e Ethernet USB-C).
- Disponibilidade e respostas em tempo real de rede externa para os 21 beacons AWS GameLift, Worker `nolaggy-deep-check`, `/v2/catalog` e servidores STUN públicos.
