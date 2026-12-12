# Lagcheck — Telemetria R1: matriz, dicionário e consultas

Atualizado em 12/12/2026. Decisão 182. Apps: branch `feature/telemetria-funil` (versão 2.1, builds ainda não gerados). Site: `gmmattey/landings`, branch `feature/lagcheck-telemetria-r1`. Nada publicado.

## Estados de prova

`implementado` (no código) → `emitido` (visto saindo em teste) → `recebido` (DebugView/GA4) → `consultável` (relatório ou SQL rodado). **Nenhum evento desta entrega passou de `implementado`.** Há teste unitário só da lógica de correlação (Android, iOS) e do fechamento de tentativa (site); os pontos de disparo nas telas não foram exercitados. O build de debug do Android nunca coleta.

## Matriz LC-T01 a T09

| Item | Situação | O que há | O que falta |
|---|---|---|---|
| T01 início e desfecho | implementado, não validado | Rápido e Completo, iOS e Android: modo, jogo, `game_platform`, região usada, rede, duração, etapa e motivo | Prova em aparelho |
| T02 desfechos separados | implementado, não validado | `outcome`; um desfecho e um `result_viewed` por tentativa; recusa de dados móveis não inicia; site com válido, parcial, inconclusivo, falha, cancelado | Apps não têm estado parcial; prova em aparelho e no site |
| T03 ID e separação QA | parcial | `attempt_id` e `journey_id` efêmeros; `environment`, `app_build`; opt-out mantido; canal (`install_source`, `distribution_channel`) | Sem exportação aprovada, o pareamento por tentativa **não é consultável em produção**. Site não marca QA além do opt-out e `debug_mode` |
| T04 16 cancelamentos | parcial (não reproduzido) | Ver abaixo | Recorte no GA4 por build, aparelho, etapa |
| T05 relatório | parcial | Definições e consultas abaixo | Nenhuma rodada; dependem da exportação |
| T06 CTA, share, reteste web | já implementado, não validado | `store_cta_click`, `result_shared`, `retest_started` | `result_shared` é intenção, não publicação confirmada |
| T07 Crashlytics/Performance | ausente | — | Decisão do Luiz (SDK novo e consentimento) |
| T08 aquisição (GSC, lojas, APK) | fora desta entrega | Medição separada | Acesso ASC/Play e janelas comparáveis |
| T09 Windows e extras | fora desta entrega | Sete eventos preservados | — |

Cobertura parcial no inventário: busca sem resultado, comparação e acesso rápido não têm evento próprio; `platform_selected` no iOS segue sem chamada.

## Dicionário

Em todo evento dos apps: `journey_id` (só em memória, renovado após 30 min sem eventos). Propriedades do usuário: `app_platform`, `environment`, `app_build`, `install_source` (Android) ou `distribution_channel` (iOS). Usuário = `user_pseudo_id` do Firebase.

| Evento | Disparo exato | Parâmetros além de `journey_id` |
|---|---|---|
| `lagcheck_started` | Completo: Android ao iniciar a sonda após escolher a região; iOS após abrir a sessão. Rápido: Android após escolher a região; iOS ao iniciar a leitura | `game_id`, `game_platform`, `network_type`, `region_id`, `test_mode`, `attempt_id` |
| `lagcheck_completed` | Resultado calculado | anteriores + `result_class` (`quick_reading` no Rápido), `duration_seconds`, `duration_ms`, `outcome=valid` |
| `lagcheck_inconclusive` | Amostra insuficiente, sem resposta ou erro de medição | `inconclusive_reason`, `duration_ms`, `outcome` (`failure` se `measurement_error`) |
| `lagcheck_cancelled` | Fechar/cancelar, segundo plano, troca de rede ou região | `cancellation_reason`, `cancellation_stage`, `duration_ms`, `outcome` |
| `result_viewed` | Tela de resultado exibida | `game_id`, `game_platform`, `result_class`, `attempt_id`, `test_mode` |
| `retest_started` | Antes do novo início; `attempt_id` é o da tentativa repetida | `game_id`, `game_platform` |
| `check_setup_inconclusive` | Teste não chegou a iniciar | `game_id`, `game_platform`, `reason` |
| `dx_check_started` | Raio-X começa a medir | `target_kind`, `protocol` (pedido), `network_type`, `attempt_id` |
| `dx_check_completed` | Raio-X termina ou é cancelado | `protocol` (efetivo, inclusive TCP), `requested_protocol`, `outcome_status`, `outcome`, `duration_ms` |

O Raio-X não entra no funil `lagcheck_*`. Nenhum IP, hostname, gateway, SSID, MAC ou texto digitado é enviado.

Site: `web_test_started`, `web_test_completed` (`outcome` = `valid`, `partial` ou `inconclusive`), `web_test_failed`, `web_test_cancelled`, `result_viewed`, `retest_started`, com `attempt_id` e `duration_ms` (ms). Sair da página não gera cancelamento.

## Cancelamentos do Android 2.0

Dado conhecido: 16 de 20 cancelamentos do recorte de 11/11 a 08/12, concentrados em 07/12; 21 inícios para 7 escolhas de jogo na 2.0. **Hipótese não comprovada:** 07/12 é o dia do envio à trilha alpha do Google Play, que roda testes automáticos (relatório pré-lançamento) capazes de gerar esses eventos. Conferir no GA4 por modelo de aparelho, país e hora. Não corrigir antes de reproduzir.

## Para ficar consultável (ações de console, não feitas)

1. Registrar como dimensões: `outcome`, `test_mode`, `game_platform`, `cancellation_stage`, `target_kind`, `protocol`; métrica: `duration_ms`; propriedades `environment` e `app_build`. **Não** registrar `attempt_id` nem `journey_id`.
2. Decidir exportação para BigQuery (custo, região, retenção).

## Definições

- DAU, WAU, MAU: `user_pseudo_id` distintos no dia, em 7 e em 30 dias; nunca somar DAUs.
- Novo: primeiro `first_open` na janela. Recorrente: os demais.
- Retenção Dn: instalações com `first_open` há pelo menos n dias completos que voltaram no dia n (D1, D7, D14, D30).
- Retenção de valor: o mesmo, contando só quem teve `outcome=valid` no dia n.
- Sempre mostrar N, denominador e data de corte; janelas de 7, 14, 30 e 90 dias; antes e depois da 2.1 separados.

## Consultas (BigQuery, não executadas)

Trocar `PROJETO.analytics_ID` e as datas.

```sql
-- Base: produção, um registro por evento
CREATE TEMP TABLE ev AS
SELECT user_pseudo_id AS u, PARSE_DATE('%Y%m%d', event_date) AS d, event_timestamp AS ts, event_name AS e, platform,
  (SELECT value.string_value FROM UNNEST(event_params) WHERE key='attempt_id') AS attempt,
  (SELECT value.string_value FROM UNNEST(event_params) WHERE key='test_mode') AS mode,
  (SELECT value.string_value FROM UNNEST(event_params) WHERE key='outcome') AS outcome,
  (SELECT value.int_value FROM UNNEST(event_params) WHERE key='duration_ms') AS ms,
  (SELECT COALESCE((SELECT value.string_value FROM UNNEST(event_params) WHERE key IN ('cancellation_reason','inconclusive_reason') LIMIT 1), '')) AS reason,
  (SELECT value.string_value FROM UNNEST(user_properties) WHERE key='app_build') AS build
FROM `PROJETO.analytics_ID.events_*`
WHERE _TABLE_SUFFIX BETWEEN '20261213' AND '20270112'
  AND (SELECT value.string_value FROM UNNEST(user_properties) WHERE key='environment')='production';

-- Desfechos por tentativa, duração e motivo
SELECT platform, build, mode, IFNULL(t.outcome,'sem_desfecho') AS outcome, t.reason,
  COUNT(*) AS tentativas, APPROX_QUANTILES(t.ms,2)[OFFSET(1)] AS mediana_ms
FROM (SELECT platform, build, attempt, mode FROM ev WHERE e='lagcheck_started') s
LEFT JOIN (SELECT attempt, outcome, reason, ms FROM ev WHERE e IN ('lagcheck_completed','lagcheck_inconclusive','lagcheck_cancelled')) t USING (attempt)
GROUP BY 1,2,3,4,5;

-- Funil do novo usuário, em ordem
WITH n AS (SELECT u, MIN(ts) AS t0 FROM ev WHERE e='first_open' GROUP BY u),
g AS (SELECT n.u, MIN(IF(ev.e='game_selected', ev.ts, NULL)) AS jogo, MIN(IF(ev.e='lagcheck_started', ev.ts, NULL)) AS inicio
      FROM n JOIN ev ON ev.u=n.u AND ev.ts>=n.t0 GROUP BY n.u),
v AS (SELECT u, MIN(ts) AS valido, MIN(d) AS dia FROM ev WHERE e='lagcheck_completed' AND outcome='valid' GROUP BY u)
SELECT COUNT(*) AS novos, COUNTIF(jogo IS NOT NULL) AS escolheram, COUNTIF(inicio>=jogo) AS iniciaram,
  COUNTIF(v.valido>=inicio) AS validos,
  COUNTIF(EXISTS(SELECT 1 FROM ev x WHERE x.u=g.u AND x.e='result_viewed' AND x.ts>=v.valido)) AS viram,
  COUNTIF(EXISTS(SELECT 1 FROM ev x WHERE x.u=g.u AND x.e='lagcheck_completed' AND x.outcome='valid' AND x.d>v.dia)) AS voltaram_outro_dia
FROM g LEFT JOIN v USING (u);

-- Retenção Dn e de valor
DECLARE corte DATE DEFAULT DATE '2027-01-12';
WITH c AS (SELECT u, MIN(d) AS d0 FROM ev WHERE e='first_open' GROUP BY u)
SELECT n, COUNT(DISTINCT c.u) AS elegiveis, COUNT(DISTINCT ev.u) AS retidos,
  COUNT(DISTINCT IF(ev.outcome='valid', ev.u, NULL)) AS retidos_com_valor
FROM c CROSS JOIN UNNEST([1,7,14,30]) AS n
LEFT JOIN ev ON ev.u=c.u AND ev.d=DATE_ADD(c.d0, INTERVAL n DAY)
WHERE DATE_ADD(c.d0, INTERVAL n DAY) < corte
GROUP BY n ORDER BY n;

-- DAU, WAU, MAU e sessões
DECLARE fim DATE DEFAULT DATE '2027-01-12';
SELECT platform,
  COUNT(DISTINCT IF(d=fim, u, NULL)) AS dau,
  COUNT(DISTINCT IF(d>DATE_SUB(fim, INTERVAL 7 DAY), u, NULL)) AS wau,
  COUNT(DISTINCT IF(d>DATE_SUB(fim, INTERVAL 30 DAY), u, NULL)) AS mau,
  COUNTIF(e='session_start') AS sessoes
FROM ev WHERE d<=fim GROUP BY platform;
```

## Gate de aceite (pendente)

Em iPhone, Android e site: sucesso, parcial (site), inconclusivo, falha, cancelamento, recusa de consentimento e reteste, em Rápido e Completo. Para cada um: um início, no máximo um desfecho, campos obrigatórios, `environment=testing`, nada coletado com opt-out. Depois, conferir um dia consolidado.
