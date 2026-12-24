# Telemetria 2.2: inventário do que existe (iOS e Android)

**Autor:** Camillo. **Tipo:** Discovery (somente leitura do código). **Status:** para o Lucas decidir.

**Base:** branch `fix/ios-resultado-rapido`, `b503aa2`, **com alterações não commitadas** na árvore (inclui telas de resultado e de compartilhamento). Os números de linha valem para esse estado e podem deslocar.

**Nível de evidência:** tudo abaixo é `implementado` ou `ausente` por leitura de código. Nada foi compilado, testado, emitido ou visto no DebugView ou no GA4.

## Abreviações

| Sigla | Arquivo |
|---|---|
| `iEV` | `apps/ios/Sources/NolaggyApplication/Analytics/AnalyticsEvent.swift` |
| `iFB` | `apps/ios/Sources/NolaggyApp/Analytics/FirebaseAnalyticsTracker.swift` |
| `iPREF` | `apps/ios/Sources/NolaggyApplication/Analytics/AnalyticsCollectionPreference.swift` |
| `iDC` | `apps/ios/Sources/NolaggyApp/DeepCheckFeatureView.swift` |
| `iQC` | `apps/ios/Sources/NolaggyApp/QuickCheckFeatureView.swift` |
| `iRES` | `apps/ios/Sources/NolaggyApp/Features/Result/CheckCompletoResultView.swift` |
| `iSH` | `apps/ios/Sources/NolaggyApp/Share/ShareMediaSheet.swift` |
| `iDUEL` | `apps/ios/Sources/NolaggyApp/Features/HostDuel/HostDuelVersusView.swift` |
| `iDIAG` | `apps/ios/Sources/NolaggyApp/Features/Diagnostics/NetworkCockpitView.swift` |
| `aPA` / `aAJ` | `apps/android/app/src/main/kotlin/com/lagcheck/android/analytics/ProductAnalytics.kt` / `AnalyticsJourney.kt` |
| `aVM` / `aMA` | `.../android/ui/MainViewModel.kt` / `.../android/MainActivity.kt` |
| `aVS` / `aSH` / `aDUEL` | `.../android/ui/verdict/VerdictScreen.kt` / `.../android/share/ShareNetworkBar.kt` / `.../android/ui/duel/HostDuelVersusScreen.kt` |

Estados: **OK** (adequado no código), **LAC** (com lacuna), **AUS** (ausente), **n/a**.

## 1. Funil por tentativa

| Item | iOS | Android | Evidência e lacuna |
|---|---|---|---|
| `attempt_id` aleatório comum a início e desfecho | OK | OK | 16 hex, em memória (`iEV:309-314`, `374`, `389`; `aAJ:11-14`, `42`, `57`) |
| `lagcheck_started` | OK | OK | Completo `iDC:1011`, rápido `iDC:1447`; `aVM:1213`, `1531`, `1729` |
| No máximo um desfecho | OK | OK | `iDC:1354-1426`, `1457`, `1478`; `aVM:1732-1777`; segunda trava em `iEV:392` e `aAJ:66-67` |
| Desfecho em toda troca de tentativa | **LAC** | OK | iOS: trocar a região durante o teste (`chooseRegion` em `iDC`, perto de `1228`) cancela a sessão sem `lagcheck_cancelled`; a tentativa fica sem desfecho. Android registra `region_changed` (`aVM:1049`) |
| Motivo do cancelamento | **LAC** | OK | iOS envia `cancelled` genérico quando o coordenador interrompe, mesmo conhecendo o motivo (`iDC:1423`, `1078`). Android distingue `network_changed` e `background` (`aVM:1138-1142`, `1659`) |
| Mesma regra para "inconclusivo" | **LAC** (confirmar) | OK | iOS envia `lagcheck_completed` para qualquer `.completed` (`iDC:1354-1381`); Android envia `inconclusive` se o veredito for inconclusivo (`aVM:1350-1356`). Precisa de teste para saber se o caso ocorre no iOS |
| Sem desfecho (processo morto) | OK | OK | Nada é inventado |
| Novo id no reteste | OK | **LAC** | `retest_started` sai antes do início, com o id antigo (`iDC:1496`; `aVM:1727-1729`). Android: `nextStartIsRetest` (`aVM:1694`) só é consumido em `aVM:1068-1075`; se o início parar antes (consentimento, sem conexão), pode marcar como reteste um teste posterior (confirmar). Repetir pelo Histórico não marca reteste (`aMA:646-650`) |
| Sem duplicar em re-render ou retomada | OK | OK | `iDC:1008-1009`, `1540`; deduplicação de `result_viewed` em `iEV:385-389` e `aAJ:60-63`; tela só retrato (`AndroidManifest.xml:63`). A deduplicação some após `game_selected`, `history_check_opened` ou 30 min parado |
| Modo (`test_mode`) | OK | OK | `iFB:142-145`; `aPA:192` e `aAJ:59` |
| Plataforma e versão/build | OK | OK | Propriedades `app_platform`, `app_build`, `environment` (`iFB:45-53`; `aPA`, `setLagCheckUserProperties`); `game_platform` é a plataforma do jogo |
| Duração | OK | OK | `duration_ms` (`iEV:395`; `aAJ:68`), medido do `lagcheck_started`: não inclui a escolha de servidor. `duration_seconds` é decimal no iOS e inteiro no Android |
| Etapa | OK | OK | `cancellation_stage` (`iDC:1486`; `aVM:1761-1769`) |
| `outcome` | OK | OK | `valid`, `inconclusive`, `failure`, `cancelled`, `interrupted` (`iEV:343-366`; `aAJ:77-92`). "Concluído" do contrato = `valid` + `inconclusive` |
| Falha antes do início | OK | OK | `check_setup_inconclusive`, sem `attempt_id` de teste (`iDC:1555`; `aVM:1756`). Cancelar durante a pré-leitura não gera evento |

## 2. Região

| Item | iOS | Android | Evidência e lacuna |
|---|---|---|---|
| Região efetivamente usada | OK | OK | `region_id` já é a região resolvida (`iDC:1003`, `1015`; `aVM:1217`, `1535`). Reaproveitar; não criar `server_region` |
| `region_selection` auto/manual/fallback | AUS | AUS | Android já calcula a origem (`RemoteRegionRule.kt:14-50`), mas não a envia; `SUGGESTED` é automática e escolha salva indisponível cai em silêncio para a regra seguinte (precisa de sinal de fallback). iOS: o fallback existe em `manualCandidateNotAllowed` (`iDC`, `runRegionalPreRead`) sem registro |
| Jogo e região no início e no desfecho | OK | OK | `iFB:222-229`; `aPA:135-140` |
| Sem IP ou dado pessoal | OK | OK | Nenhum parâmetro de IP, SSID ou apelido; Raio-X é categórico (`aPA`, `DxAnalyticsSchema`) |

## 3. Aquisição e origem

| Etapa | iOS | Android | Evidência e lacuna |
|---|---|---|---|
| `first_open` | OK (confirmar) | OK (confirmar) | Automático do SDK; a coleta começa desligada e é ligada em execução (`Info.plist:32`; `AndroidManifest.xml:47-49`). Momento só se confirma no DebugView |
| Abertura | OK | OK | `session_start` e `screen_view` automáticos ou manuais; o `app_open` próprio não vai ao Firebase (`iFB`, `case .appOpen: return nil`) |
| `game_selected` | OK | **LAC** | iOS em todo início direto (`iQC:867`, `889`, `916`). Android só em `chooseGame` (`aVM:686-689`): início pela Home não registra (`aMA:426`, `429`) |
| `lagcheck_started` / concluído | OK | OK | Ver seção 1 |
| `result_viewed` | OK | **LAC** | `iDC:544`, `771`, `815`; `aMA:535`, `582`. Android: quando o teste responde a um duelo, abre o confronto sem `result_viewed` (`aVM:1372`; `aMA:600-608`) |
| `result_shared` | LAC | LAC | Ver seção 4 |
| `retest_started` | LAC | LAC | Só o botão de repetir do resultado; Histórico fora |
| Origem de entrada (home/jogo/histórico/reteste/widget) | AUS | AUS | Só há sinais indiretos: `widget_opened`, `widget_check_started` (`iQC:541`, `870`; `aVM:769`, `834`), `pre_match_reminder_triggered`. Atalhos/App Intents não são atribuídos |
| `game_id` ou "sem jogo" | OK | OK | Teste geral usa o id genérico; eventos fora de teste não levam `game_id`. Não criar valor artificial |
| App Clip | AUS | n/a | `LagCheckClip.swift` não tem analytics |

## 4. Compartilhamento

| Ponto de ação | iOS | Android | Evidência |
|---|---|---|---|
| Ícone de rede | OK | OK | `iSH:141-145` → `iDC:761-766`; `aSH:125-163` → `aMA:572-574` |
| Exportar PDF do resultado | OK | OK | `iRES:732-733`; `aVS:200-201` |
| Toque na prévia do cartão | **AUS** | **AUS** | `iRES:601-606`; `aVS:267-269` → `aSH:216-225` (lacuna confirmada) |
| Duelo: copiar e compartilhar (host) | **AUS** | **AUS** | `iDUEL:146-171`, `246-272`; `aDUEL:75-99` (lacuna confirmada) |
| Duelo: convite a partir do resultado | **AUS** | n/a | `iRES:769-788`; no Android não há chamada a `HostDuelNickSheet` |
| PDF do Diagnóstico | **AUS** | n/a | `iDIAG:680-695`; Android sem compartilhamento no Raio-X |
| Copiar relatório ou dado de rede | AUS | n/a | `iDIAG:706-721`. Se medir, nunca enviar o conteúdo |
| Compartilhar do Histórico | n/a | n/a | Não existe hoje |

| Parâmetro do contrato | Estado (ambos) | Observação |
|---|---|---|
| `share_channel` | OK com ressalva | `whatsapp`, `telegram`, `x`, `tiktok`, `instagram`, `discord`, `pdf` (`iSH:8-14`; `aSH:127`, `134`, `150`) |
| Canal estável (mensagem, social, copiar, salvar, outro, desconhecido) | AUS | |
| `share_attempt_id` | AUS | |
| Id da tentativa original | **LAC** | `attempt_id` vem do estado global da jornada, não do resultado exibido: some após `game_selected` (inclusive widget), `history_check_opened`, 30 min parado ou morte do processo (`iEV:381-388`; `aAJ:36-52`). O Histórico não guarda o id |
| Origem, estágio, status | AUS | |

**Semântica atual de `result_shared` (difere entre plataformas; não mudar sem decisão):**
- iOS dispara no toque da rede, mesmo que o cartão falhe ou o vídeo seja cancelado (`iSH:141-145`).
- Android dispara só com o cartão pronto e, no vídeo, depois de renderizado (`aSH:126-127`, `150`): cancelamento não conta.
- O PDF dispara antes de o arquivo ser gerado, nas duas (`iRES:733`; `aVS:201`).

## 5. Consentimento, fixtures e cardinalidade

| Item | iOS | Android | Evidência e lacuna |
|---|---|---|---|
| Firebase respeita a exclusão | OK | OK | `iPREF:28-33`, `60-72`; `aPA`, `CollectionGatedProductAnalyticsTracker` |
| Telemetria própria (Worker) respeita a exclusão | OK | **LAC (grave)** | iOS passa pelo mesmo filtro (`NolaggyApp.swift:55-61`). Android cria o `TelemetryReporter` sem filtro (`aVM:237`) e envia abertura, início, reteste e veredito (`aVM:494`, `1077`, `1357`) mesmo com coleta desligada e em Debug |
| Desligado em Debug e testes | OK | LAC | iOS: Debug, XCTest e `-ui-fixture` (`iPREF:44-54`). Android: Firebase desligado em Debug (`build.gradle.kts:103`), Worker não |
| Controle para a pessoa | LAC | OK | Android tem chave nos Ajustes; no iOS só há o link interno (`NolaggyApp.swift:108-125`) |
| Ids fora das dimensões do GA4 | OK (documentado) | OK | `docs/operacao/telemetria-ga4-configuracao.md:16`. Acrescentar `share_attempt_id` à lista. A propriedade real não foi consultada |

## 6. Mudanças mínimas propostas

Tempo = execução por agente, com build e testes; não inclui revisão nem validação em aparelho.

| # | Mudança | Plataforma | Tempo |
|---|---|---|---|
| M1 | Worker respeita a exclusão e fica desligado em Debug | Android | 10 min |
| M2 | `lagcheck_cancelled` (`region_changed`) ao trocar de região; enviar o motivo real no lugar de `cancelled` | iOS | 15 min |
| M3 | `region_selection` (`auto`, `manual`, `fallback`) no início e nos três desfechos | ambas | 30 min |
| M4 | `entry_origin` (`home`, `game`, `history`, `retest`, `widget`, `reminder`, `duel`) em `lagcheck_started` e `check_setup_inconclusive`; registrar `game_selected` nos inícios pela Home; corrigir a marca de reteste | ambas | 30 min |
| M5 | `result_viewed` no confronto do duelo | Android | 10 min |
| M6 | O resultado guarda o próprio `attempt_id` e o repassa a detalhes e compartilhamento, sem ser sobrescrito pela jornada | ambas | 25 min |
| M7 | `share_attempt_id`, `share_origin` e `share_channel_group` em `result_shared`, sem mudar gatilho nem `share_channel` | ambas | 20 min |
| M8 | Evento novo `share_flow` (`share_stage` = `opened`/`finished`, `share_status`) cobrindo prévia, duelo, PDF do Diagnóstico e as redes | ambas | 45 min |
| M9 | `attempt_id` salvo no Histórico e enviado em `history_check_opened` (exige decisão, ver abaixo) | ambas | 30 min |
| M10 | Atualizar docs de analytics e guia do GA4 (`firebase-analytics-ios.md` ainda cita `platform`); testes da correlação | docs e testes | 20 min |

**Total:** cerca de 4 h de execução por agente. À parte, cerca de meio dia de uma pessoa no DebugView, mais o design doc e a revisão se o Lucas marcar arquitetura.

**Valores de `share_origin`:** `result_network`, `result_pdf`, `card_preview`, `duel_versus`, `duel_invite`, `diagnostics_pdf`.

**Agrupamento de canal:** `whatsapp`, `telegram`, `discord` = `message`; `x`, `tiktok`, `instagram` = `social`; área de transferência = `copy`; salvar em arquivos ou fotos = `save`; `pdf` e demais = `other`; sem informação = `unknown`.

**Status de compartilhamento:**
- iOS: `completionWithItemsHandler` no `ShareSheet` (`LagCheckPDFExporter.swift:450-473`) dá `completed` ou `cancelled` e o tipo de atividade, sem permissão. `completed` não prova publicação. Converter o tipo para o grupo; nunca enviar o identificador bruto.
- Android: `createChooser` com `IntentSender` informa o app escolhido, não o desfecho; sem permissão extra. O status fica `unknown`, inclusive no envio direto por `setPackage` (`aSH:117-122`).

### Decisões do Lucas / Luiz
1. **Novos pontos entram em `result_shared`?** Recomendo **não** (só `share_flow`), para preservar a série. Alternativa: entram com `share_origin`, e o relatório filtra por origem.
2. **M9 persiste um id**, o que contraria "só existem em memória" (Decisão 182) e pede revisão do texto de privacidade. Recomendo adiar: não há compartilhamento pelo Histórico hoje, então M6 cobre o essencial.
3. **Toggle de exclusão no iOS** é produto e tela; fica fora deste pacote salvo pedido.

## 7. O que depende de DebugView ou aparelho

- Momento de `first_open`, `session_start` e `screen_view` com a coleta ligada em execução.
- Um início e no máximo um desfecho em: sucesso, inconclusivo, falha, cancelamento, segundo plano, troca de rede, troca de região, recusa de dados móveis e reteste.
- `onDisappear` do iOS não gerar `interrupted` indevido ao abrir detalhes ou compartilhamento.
- Callbacks reais de compartilhamento (iOS por app de destino; Android por fabricante) e o toque de widget.
- Android: DebugView só com build release.
- Registro e contagem real de dimensões na propriedade.

## 8. Riscos para a série histórica

- M1 reduz os eventos do Worker no Android (deixa de contar excluídos e Debug).
- M2 e a correção de motivo mudam a distribuição de `cancellation_reason` e reduzem tentativas sem desfecho no iOS.
- M4 aumenta `game_selected` no Android e pode reduzir `retest_started`.
- M5 aumenta `result_viewed` no Android.
- Colocar prévia ou duelo em `result_shared` infla o evento; é o maior risco.
- Parâmetros e dimensões novos não são retroativos: anotar versão e build de corte e registrar as dimensões antes da publicação.
- A diferença iOS/Android no gatilho de `result_shared` permanece; comparar plataformas só com essa ressalva.

## 9. Limites do GA4

- 25 parâmetros por evento: hoje o maior é `lagcheck_completed`, com 11 (`game_id`, `game_platform`, `network_type`, `region_id`, `result_class`, `duration_seconds`, `journey_id`, `attempt_id`, `test_mode`, `duration_ms`, `outcome`). Com M3 e M4, até 13. `result_shared` passa de 6 para 9; `share_flow`, cerca de 10. Há folga.
- 50 dimensões de evento na propriedade padrão: o guia lista cerca de 37. Somar `region_selection`, `entry_origin`, `share_origin`, `share_channel_group`, `share_stage`, `share_status` leva a cerca de 43. Conferir na propriedade.
- Valores novos são listas fechadas e curtas. `journey_id`, `attempt_id` e `share_attempt_id` nunca viram dimensão; o pareamento por tentativa só é consultável com exportação dos eventos.

## Nota sobre Windows

Fora do contrato. Há cliente próprio (`apps/android/desktop/.../analytics/Ga4Client.kt`, `result_shared` em `:43`) e ponte no host (`AnalyticsBridge.kt:105`), sem a correlação por jornada/tentativa descrita aqui. Não foi inventariado em detalhe.

## 10. Implementação (23/12/2026, Decisão 198)

As seções 1 a 9 descrevem o estado anterior. Nada foi visto no DebugView. Sem commit.

| Lacuna | iOS | Android |
|---|---|---|
| M1 Worker respeita a exclusão | n/a | feito |
| M2 troca de região e motivo real | feito | já existia |
| M3 `region_selection` | feito | feito |
| M4 `entry_origin`, `game_selected`, marca de reteste | feito | feito |
| M5 `result_viewed` no duelo | já existia | feito |
| M6 `attempt_id` preso ao resultado | feito | feito |
| M7 parâmetros de share em `result_shared` | feito | feito |
| M8 `share_flow` | feito | feito |
| M9 id no Histórico | adiado | adiado |
| M10 docs e testes | feito | feito |

| Evento | Parâmetros novos | iOS | Android |
|---|---|---|---|
| `lagcheck_started` | `entry_origin`, `region_selection` | sim | sim |
| `lagcheck_completed` / `_inconclusive` / `_cancelled` | `region_selection` | sim | sim |
| `lagcheck_cancelled` | `cancellation_reason` real; `region_changed` | sim | já existia |
| `check_setup_inconclusive` | `entry_origin` | sim | sim |
| `game_selected` | (inícios pela Home e Histórico) | já existia | sim |
| `result_viewed` | (confronto do duelo) | já existia | sim |
| `result_shared` | `share_attempt_id`, `share_origin`, `share_channel_group` | sim | sim |
| `share_flow` `opened` | os de share, `share_stage`, `share_status` = `not_observed` | sim | sim |
| `share_flow` `finished`, redes | `share_status` | `completed`, `cancelled`, `failed` | só `cancelled` (vídeo) e `failed` |
| `share_flow`, PDF do resultado | | `opened` e `finished` | `opened`; `finished` só em falha |
| `share_flow`, prévia do cartão | | `opened` e `finished` | só `opened` |
| `share_flow`, duelo (copiar/compartilhar) | | `opened` e `finished` | cópia: os dois; compartilhar: só `opened` |
| `share_flow`, convite de duelo | | sim | n/a (ponto não existe) |
| `share_flow`, PDF do Diagnóstico | sem jogo e sem `attempt_id` | sim | n/a |

**Fora:** M9; chave de exclusão na tela do iOS; copiar relatório de rede; App Clip; Windows; `IntentSender` do seletor no Android.

**Ressalvas:** `result_shared` mantém gatilhos diferentes entre as plataformas; o resultado rápido do Android não tem compartilhamento. `region_selection` = `fallback` só cobre escolha salva indisponível. Um lembrete sem teste em seguida pode marcar como `reminder` o próximo início do mesmo jogo.

