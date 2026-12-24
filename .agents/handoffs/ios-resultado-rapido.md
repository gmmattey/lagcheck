# Handoff — Resultado do Rápido com a mesma cara do Completo (iOS)

**Status:** In progress
**Tipo:** Delivery
**Trilha:** Standard
**Architecture review:** não — só interface iOS; motor, contrato, persistência e regra intactos.

## Objetivo

A tela de resultado do teste Rápido usa a mesma estrutura visual da tela do Completo, mostrando apenas o que o Rápido mede.

## Escopo

- **Dentro:** `quickReadingResultView` (com dado e sem dado), componentes visuais compartilhados com `CheckCompletoResultView`, textos pt-BR/en/es, testes de UI do Rápido.
- **Fora:** Android, Windows, motor/score/veredito, tela de medição, visual do Completo (não pode mudar), publicação.

## Regras que continuam valendo (Decisão 168)

No Rápido: sem nota, sem recomendação para ranked, sem evolução, sem anúncio, sem registro no Histórico. Sem base suficiente, informar que não foi possível medir. Nunca inventar jitter ou perda. Mapa nos dois modos. Wi-Fi separado do ping da rota.

## Critérios de aceite

- [ ] Mesmo cabeçalho, alinhamento, hierarquia, métricas grandes, linha do Wi-Fi, card do limite, botões e mapa do Completo.
- [ ] Nada que sugira veredito (sem "pronto para ranked", sem cor de status que pareça nota).
- [ ] Botão principal leva ao teste completo; há como repetir o Rápido e sair.
- [ ] Sem dado mostra "—", nunca 0.
- [ ] Completo sem diferença visual.
- [ ] pt-BR, en, es; alvos ≥ 44 pt; texto ampliado; VoiceOver.

## Responsáveis

| Agente | Papel | Modelo / esforço | Motivo |
|---|---|---|---|
| Davi | Especificação da tela | Padrão / médio | UX comum |
| Camillo | Implementação e testes | Padrão / médio | Interface localizada |
| Renan | Auditoria | Padrão / médio | Honestidade do resultado curto |

## Riscos e rollback

- **Riscos:** o Rápido parecer um veredito; regressão visual no Completo.
- **Rollback:** descartar a branch `fix/ios-resultado-rapido`.

## Evidências exigidas

- [x] Build e testes no simulador.
- [x] Capturas Rápido e Completo (versão, commit, simulador).

## Registro

- 2026-12-23 · Camillo: Rápido (com e sem dado) na estrutura do Completo; 2.1 (1) Debug, base b503aa2 + alterações sem commit, iPhone 17 Pro (iOS 27.2), Simulador/fixtures. Build ok; unitários sem falha; 3 testes do Rápido passam; 21 testes de UI antigos falham igual na base b503aa2. Completo igual antes/depois fora da área do mapa. VoiceOver não ouvido. Há mudanças em apps/android e docs/DECISOES.md na árvore que não são desta entrega iOS.
- 2026-12-23 · Lucas: incluídos a pedido do Luiz a consulta `localhost` (Decisão 197) e a tela acesa só durante a medição, em iOS e Android. Depois das três mudanças: 91 unitários iOS, 15 testes de idioma e testProductionDebugUnitTest sem falha.
- 2026-12-23 · Renan: reprovou pela tela presa acesa no Android; corrigido e **aprovado no código**. NOT VERIFIED: aparelho físico (tela e roteadores reais, inclusive Windows), VoiceOver, 21 testes de UI antigos na base b503aa2. Follow-up: tela acesa no App Clip; validação e teste dos bytes DNS no iOS.
- 2026-12-23 · Camillo: paridade no Android, a pedido do Luiz (amplia o escopo): Rápido (com e sem dado) na estrutura do Completo, com peças compartilhadas em `ResultComponents.kt`, "Testar de novo" repetindo em modo Rápido como reteste, mesmos textos do iOS (Wi-Fi usa o card do Completo Android). Emulador, 1.0 (1) productionDebug, fixtures, árvore sem commit. app 94 unitários, core/domain 436 e VerdictAndHistorySmokeTest 7 sem falha; core/session 86/87 (falha em `LagCheckGlanceWidget.kt`, arquivo não alterado). Completo antes/depois: diferença de pixel só na área do mapa. TalkBack, aparelho físico, en/es na tela e eventos de telemetria do reteste não verificados. Sem commit.

## Sign-off

- **Lucas:** aceite local em 2026-12-23, com ressalva: falta prova em aparelho antes de distribuir. Sem commit.
- **Luiz:** (release, publicação e produção)
