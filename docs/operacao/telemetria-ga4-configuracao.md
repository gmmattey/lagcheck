# Lagcheck — Especificação de configuração do GA4 (para o agente executor)

Versão de 12/12/2026. Decisão 182. Documento autossuficiente: quem executa não precisa do repositório.

## 0. Missão e limites

**Faça:** configurar no GA4 as dimensões, métricas, eventos principais e explorações abaixo; depois, preencher o relatório da seção 10.

**Não faça sem um "sim" escrito do Luiz:**
- ligar exportação para BigQuery ou qualquer integração (Ads, AdMob, Signals);
- mudar retenção de dados, filtros de dados, consentimento, faturamento ou acessos;
- aceitar termos;
- arquivar, excluir ou renomear algo que já exista;
- publicar app ou site, ou alterar código.

**Nunca:** registrar `attempt_id`, `share_attempt_id`, `journey_id`, `destination_url`, `best_isp`, `worst_isp` ou `viewer_isp` como dimensão; digitar senha; criar dado pessoal.

Se uma tela divergir deste documento, pare naquele item e anote. Não improvise nome: os nomes diferenciam maiúsculas e precisam ser idênticos.

## 1. Contexto

Propriedade GA4 `560722409` (projeto Firebase `lagcheck-analytics`). Fluxos, segundo auditoria de 09/12 (**confirme antes de mexer**):

| Fluxo | ID | Observação |
|---|---|---|
| iOS | `16200647356` | bundle do app |
| Android | `16200773871` | `com.lagcheck.app` |
| Web | `16200914337` | filtrar hostname `lagcheck.signallq.com` |
| Windows | `16294202591` | tipo Web no GA4; **não somar ao site**; fora desta entrega |

**Estado importante:** o código novo está em branches locais, sem publicação. Parâmetros novos (`outcome`, `attempt_id`, `test_mode`, `duration_ms`, `app_build`, `environment` no iOS) só chegarão depois de builds distribuídos e do site publicado. Registrar agora é correto, porque dimensão personalizada não é retroativa. Ausência de dado hoje **não** é erro de configuração.

## 2. Dimensões personalizadas — escopo Evento

Administrador → Definições personalizadas → Criar dimensão. Antes, liste as existentes: não duplique um parâmetro já registrado. Limite da propriedade padrão: 50.

### Prioridade 0 (diagnóstico)

| Nome da dimensão | Parâmetro | Valores | Onde |
|---|---|---|---|
| Desfecho | `outcome` | `valid`, `partial` (só web), `inconclusive`, `failure`, `cancelled`, `interrupted` (só apps) | apps, web |
| Modo do teste | `test_mode` | `quick`, `complete` | apps |
| Jogo | `game_id` | id do catálogo | apps, web |
| Plataforma do jogo | `game_platform` | `mobile`, `playstation`, `xbox`, `pc`, `nintendo` | apps |
| Região de referência | `region_id` | ex.: `sa-east-1` | apps |
| Tipo de rede | `network_type` | nos testes por jogo, valor do app (ex.: `wifi`, `cellular`, `unknown`); no Raio-X, `wifi`, `cellular`, `other` | apps |
| Classe do resultado | `result_class` | classe ou veredito; `quick_reading`, `inconclusive` | apps |
| Motivo inconclusivo | `inconclusive_reason` | `insufficient_samples`, `insufficient_responses`, `poor_sample_quality`, `missing_result_class`, `no_samples`, `timeout`, `measurement_error` | apps |
| Motivo do cancelamento | `cancellation_reason` | `user_cancelled`, `background`, `network_changed`, `region_changed`, `cancelled`, `error` | apps |
| Etapa do cancelamento | `cancellation_stage` | `consent`, `preread`, `rest`, `load`, `unknown` | apps |
| Motivo antes do início | `reason` | `connection_required`, `regional_selection_inconclusive`, `catalog_unavailable`, `no_candidates` | apps |
| Raio-X: destino | `target_kind` | `my_network`, `internet_reference`, `custom_ipv4`, `custom_ipv6`, `custom_hostname` | apps |
| Raio-X: método usado | `protocol` | `udp_gamelift`, `udp_steam_a2s`, `udp_dns_local`, `tcp_connect`, `none` | apps |
| Raio-X: método pedido | `requested_protocol` | mesmos de `protocol` | apps |
| Raio-X: estado | `outcome_status` | `completed`, `insufficient_samples`, `no_response`, `unobservable`, `cancelled`, `dns_failed` | apps |
| Canal de compartilhamento | `share_channel` | web: `discord_copy`, `host_duel_copy`, `host_duel_open`, `copy`, `native`, `card_story`, `card_preview`, `video_tiktok`; apps: canal nativo | apps, web |
| Origem da entrada | `entry_origin` | `home`, `game`, `history`, `retest`, `widget`, `reminder`, `duel` | apps |
| Escolha da região | `region_selection` | `auto`, `manual`, `fallback` | apps |
| Origem do compartilhamento | `share_origin` | `result_network`, `result_pdf`, `card_preview`, `duel_versus`, `duel_invite` (iOS), `diagnostics_pdf` (iOS) | apps |
| Grupo do canal | `share_channel_group` | `message`, `social`, `copy`, `save`, `other`, `unknown` | apps |
| Etapa do compartilhamento | `share_stage` | `opened`, `finished` | apps |
| Desfecho do compartilhamento | `share_status` | `completed`, `cancelled`, `failed`, `not_observed` | apps |

### Prioridade 1 (jornada e web)

| Nome da dimensão | Parâmetro | Onde |
|---|---|---|
| Tela | `screen_name` | apps (se o GA4 já oferecer "Nome da tela" preenchido, não criar) |
| Aba | `tab_name` | apps |
| Ação | `action` | apps (consentimento, lembrete), web (duelo) |
| Tipo de filtro | `filter_type` | apps |
| Valor do filtro | `filter_value` | apps |
| Idioma escolhido | `language_code` | apps |
| Favorito | `is_favorite` | apps |
| Loja | `store` | web |
| Plataforma de destino | `destination_platform` | web |
| Posição do CTA | `cta_position` | web |
| Posicionamento | `placement` | web |
| Idioma da página | `locale` | web |
| Plataforma informada (web) | `platform` | web — **não** é a plataforma do app; às vezes é tipo de visitante |
| Veredito (web) | `verdict` | web |
| Origem da seleção | `selection_source` | web: `grid`, `genre`, `inline`, `search` |
| Tipo de erro | `error_kind` | web |
| Origem do link | `link_source` | web |
| Varejista | `retailer` | web |
| Produto afiliado | `product_id` | web |
| Fonte de status | `source_id` | web |
| Status do jogo | `overall_status` | web |

## 3. Métricas personalizadas — escopo Evento

| Nome | Parâmetro | Unidade |
|---|---|---|
| Duração do teste (ms) | `duration_ms` | Milissegundos |
| Duração do teste concluído (s) | `duration_seconds` | Segundos |
| Recomendações | `recommendation_count` | Padrão |
| Itens no histórico apagado | `entry_count` | Padrão |
| Tamanho da busca | `query_length` | Padrão |
| Tamanho do squad | `squad_size` | Padrão |
| Fontes de status | `source_count` | Padrão |

## 4. Dimensões — escopo Usuário

| Nome | Propriedade | Valores | Onde |
|---|---|---|---|
| Ambiente | `environment` | `production`, `testing` | apps |
| Build do app | `app_build` | número | apps |
| Plataforma do app | `app_platform` | `ios`, `android` | apps |
| Origem da instalação | `install_source` | `google_play`, `direct_apk`, `unknown` | Android |
| Canal de distribuição | `distribution_channel` | `app_store`, `testflight`, `debug` | iOS |
| Tipo de visitante | `visitor_type` | valor do site | web |

## 5. Eventos principais

Marcar como evento principal: `lagcheck_completed`, `result_viewed`, `dx_check_completed`, `web_test_completed`, `store_cta_click`.

Ressalvas para os relatórios: `lagcheck_completed` é sempre `valid`; `web_test_completed` inclui `partial` e `inconclusive` (filtrar por `outcome`); `dx_check_completed` inclui falhas e cancelamentos (filtrar por `outcome`).

Se o evento ainda não aparecer na lista, criar o evento principal pelo nome.

## 6. Matriz de eventos

Apps: todo evento leva `journey_id`; os de um teste levam `attempt_id`.

### 6.1 Teste por jogo (iOS e Android)

| Evento | Quando dispara | Parâmetros |
|---|---|---|
| `game_selected` | jogo escolhido | `game_id` |
| `mobile_data_consent_shown` | aviso de dados móveis exibido | `game_id`, `game_platform` |
| `mobile_data_consent_action` | aceitou ou recusou | `game_id`, `game_platform`, `action` |
| `check_setup_inconclusive` | não chegou a iniciar | `game_id`, `game_platform`, `reason`, `entry_origin` |
| `lagcheck_started` | medição começa | `game_id`, `game_platform`, `network_type`, `region_id`, `test_mode`, `entry_origin`, `region_selection` |
| `lagcheck_completed` | resultado válido | contexto do início, `result_class`, `test_mode`, `region_selection`, `duration_seconds`, `duration_ms`, `outcome` |
| `lagcheck_inconclusive` | sem dados suficientes ou erro | contexto, `inconclusive_reason`, `test_mode`, `region_selection`, `duration_ms`, `outcome` |
| `lagcheck_cancelled` | cancelado ou interrompido | contexto, `cancellation_reason`, `cancellation_stage`, `test_mode`, `region_selection`, `duration_ms`, `outcome` |
| `result_viewed` | resultado na tela (1 por tentativa) | `game_id`, `game_platform`, `result_class`, `test_mode` |
| `details_viewed` | detalhes abertos | `game_id`, `game_platform` (`result_class` só Android) |
| `recommendations_viewed` | recomendações exibidas | `game_id`, `game_platform`, `recommendation_count` |
| `result_shared` | **intenção** de compartilhar (redes e PDF do resultado) | `game_id`, `game_platform`, `share_channel`, `share_attempt_id`, `share_origin`, `share_channel_group` |
| `share_flow` | toque e desfecho de qualquer compartilhamento | `game_id`, `game_platform` (fora do PDF do Diagnóstico), `share_channel` (quando há), `share_attempt_id`, `share_origin`, `share_channel_group`, `share_stage`, `share_status` |
| `retest_started` | repetir teste | `game_id`, `game_platform` |

### 6.2 Raio-X (iOS e Android)

| Evento | Quando dispara | Parâmetros |
|---|---|---|
| `dx_check_started` | começa a medir | `target_kind`, `protocol`, `network_type` |
| `dx_check_completed` | termina ou é cancelado | `target_kind`, `protocol`, `requested_protocol`, `network_type`, `outcome_status`, `outcome`, `duration_ms` |
| `dx_target_saved` | destino salvo | `target_kind`, `protocol`, `network_type` |

### 6.3 Navegação e engajamento (iOS e Android)

| Evento | Parâmetros |
|---|---|
| `screen_view` | `screen_name` |
| `navigation_tab_selected` | `tab_name` |
| `game_search_started` | `query_length` |
| `favorite_changed` | `game_id`, `is_favorite` |
| `history_filter_changed` | `filter_type`, `filter_value` |
| `history_group_toggled` | `game_id`, `is_expanded` |
| `history_check_opened` | `game_id`, `game_platform`, `result_class` |
| `history_cleared` | `entry_count` |
| `language_changed` | `language_code` |
| `reference_region_changed` | `region_id` |
| `pre_match_reminder_changed` | `action`, `game_id` |
| `pre_match_reminder_triggered` | `game_id` |
| `review_prompt_requested`, `review_prompt_launched` | — |
| `widget_opened` (Android) | — |
| `widget_check_started` (Android) | `game_id`, `game_platform` |

`platform_selected` (iOS) existe no código, mas sem chamada: não esperar dados. Busca sem resultado, comparação e acesso rápido não têm evento.

### 6.4 Site

| Evento | Parâmetros (os condicionais podem faltar) |
|---|---|
| `page_view` | `page_path`, `locale` |
| `game_page_viewed` | `game_id`, `locale`, `page_path` |
| `game_selected` | `game_id`, `game_name`, `selection_source`, `locale`, `page_path` |
| `web_test_started` | `game_id`, `game_name`, `locale`, `page_path`, `attempt_id` |
| `web_test_completed` e `result_viewed` | `game`, `game_id`, `game_name`, `platform`, `verdict`, `locale`, `is_returning_checker`, `is_prime_time`, `attempt_id`, `duration_ms`, `outcome` |
| `web_test_cancelled` | `game_id`, `game_name`, `locale`, `attempt_id`, `duration_ms`, `outcome` |
| `web_test_failed` | os do cancelado + `error_kind` |
| `retest_started` | `game_id`, `game_name`, `locale`, `page_path`, `attempt_id` |
| `result_shared` | `share_channel`, `game_id`, `game_name`, `verdict`, `locale` |
| `store_cta_click` | `store`, `destination_platform`, `cta_position`, `game_id`, `locale`, `destination_url`, `placement`, `platform`, `verdict`, `link_source` |
| `affiliate_click` | `retailer`, `product_id`, `cta_position`, `locale`, `destination_url`, `placement`, `platform` |
| `beta_group_click` | `game`, `platform`, `placement`, `locale` |
| `ad_request` | `placement`, `locale`, `page_path` — pedido, **não** é impressão nem receita |
| `host_duel_viewed`, `host_duel_action` | `action`, `game_id`, `origin`, `verdict`, `is_expired`, `squad_size`, `locale` |
| `game_status_checked` | `game_id`, `overall_status`, `source_count`, `locale` |
| `game_status_official_click` | `game_id`, `source_id`, `locale` |
| `isp_ranking_viewed` | `game_id`, `has_quorum`, provedores (não registrar), `locale` |

## 7. Explorações a criar

Em todas: comparar por plataforma, `app_build` e `test_mode`; apps filtrados por Ambiente = `production`; mostrar usuários e eventos; nomear com o prefixo `LC R1 ·`.

1. **Funil do diagnóstico (apps), aberto, por usuário:** `first_open` → `game_selected` → `lagcheck_started` → `lagcheck_completed` → `result_viewed` → `retest_started`.
2. **Desfechos:** tabela livre; linhas Desfecho, motivo e etapa; colunas plataforma e modo; valores contagem de eventos e duração média. Separar `lagcheck_*` de `dx_*`.
3. **Retenção por coorte:** inclusão `first_open`; retorno por qualquer evento; diária, D1/D7/D14/D30. Segunda versão com retorno = `lagcheck_completed` (retenção de valor).
4. **Ativos e frequência:** usuários ativos em 1, 7 e 30 dias, sessões, sessões por usuário, engajamento; novos × recorrentes.
5. **Funil do site:** `session_start` → `web_test_started` → `web_test_completed` → `store_cta_click`, filtrando hostname `lagcheck.signallq.com`, por origem/meio, país, idioma, dispositivo e página de entrada.
6. **Cancelamentos Android 2.0 (investigação):** `lagcheck_cancelled` entre 05/12 e 10/12/2026, por modelo do aparelho, país, cidade, hora e versão. Só relatar. Hipótese a confirmar: testes automáticos do Google Play em 07/12.

Janelas: 7, 14, 30 e 90 dias. Sempre informar N, denominador e data de corte. Conclusão ÷ início agregado **não** é taxa por tentativa.

## 8. Decisões que dependem do Luiz (perguntar, não executar)

| Tema | Recomendação | Por quê |
|---|---|---|
| BigQuery | decidir custo, região e retenção | sem exportação não há pareamento por tentativa nem leitura por jornada |
| Retenção de dados do GA4 | subir para 14 meses | o padrão de 2 meses limita as explorações |
| Filtro de tráfego de desenvolvedor | avaliar | filtro de dados altera o que é guardado |
| Crashlytics e Performance | decidir à parte | exige SDK novo e consentimento |

## 9. Validação (depois de builds e site publicados)

Exige aparelho e uma pessoa. No Administrador → DebugView:

- Android (release `com.lagcheck.app`; o debug não coleta): `adb shell setprop debug.firebase.analytics.app com.lagcheck.app`, e `.none.` para desligar.
- iOS: executar pelo Xcode com o argumento `-FIRDebugEnabled` (marca `environment=testing`).
- Site: abrir com `?analytics_debug=1`. Opt-out: `?analytics=off`.

Cenários em iOS e Android, nos modos Rápido e Completo quando existir: sucesso, inconclusivo, falha, cancelamento, ida ao segundo plano, recusa de dados móveis (só Completo) e reteste. No site: sucesso, parcial, inconclusivo, falha, cancelamento e reteste.

Passa se cada tentativa tiver um início e no máximo um desfecho, os campos obrigatórios, um só `result_viewed`, e nada for coletado com opt-out.

## 10. Relatório que o executor devolve

Uma linha por item das seções 2 a 7:

| Item | Já existia | Criado agora | Não feito (motivo) | Recebendo dados (sim/não/aguarda publicação) |
|---|---|---|---|---|

Ao final: total de dimensões e métricas usadas do limite, divergências encontradas e as perguntas da seção 8 sem resposta.
