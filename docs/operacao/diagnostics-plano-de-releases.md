# Lagcheck Diagnostics — plano de entrega por release

Fonte: PRD no Notion "Lagcheck | Diagnostics — PRD de testes independentes de jogos" (12/12/2026, em avaliação).
Gerência: Claude Code (orquestrador). Fornecedor: Antigravity (`agy`, `gemini-4-hydrogen-high`, `--effort high`, permissões liberadas).

## Regras de controle

- O PRD não autoriza implementação. Cada release só começa com o gate anterior aprovado pelo Luiz e decisão registrada em `docs/DECISOES.md`.
- Antigravity nunca faz commit, push, troca de branch, deploy, release ou alteração em console. O orquestrador confere build, testes e diff antes de dizer que algo está pronto.
- Plataformas oficiais: iOS e Android, com paridade de regras no motor KMP. Windows fica fora (manutenção).
- Medição sempre no aparelho. Nada de proxy de ping no backend, nada de serviço pago, nada de IP/host/gateway/SSID na telemetria.

## Releases

| Release | Escopo | Gate de saída | Status |
| --- | --- | --- | --- |
| D0 · Discovery | Matriz existente/parcial/ausente para DX-01 a DX-13, viabilidade iOS/Android, esforço, riscos, proposta de decisão | Luiz aprova escopo do D1 e decisão nova | Concluído (Decisão 178) |
| D1 · Core | DX-01 servidor personalizado, DX-02 minha rede, DX-03 internet, DX-04 favoritos/histórico, entrada simples, telemetria categórica | Testes no motor KMP, build iOS e Android, prova em aparelho, revisão Renan | Código pronto; falta aparelho físico e revisão do Renan |
| D2 · Smart | DX-05 diagnóstico correlacionado, regras determinísticas de próxima ação | Cenários controlados com vetores de teste, sem IA nova | Bloqueado por D1 |
| D3 · Lab | DX-06 regiões, DX-07 carga, DX-08 comparação, só lacunas reais | Metodologia comparável e sinal de demanda do D1 | Bloqueado por D2 |
| D4 · Live | DX-09 monitoramento, DX-10 rota | Decisão de Windows e sinal de retenção | Bloqueado |
| D5 · Avaliação | DX-11 DNS, DX-12 NAT, DX-13 catálogo colaborativo | Decisão de descongelamento | Congelado |

## Registro de execução

- 12/12/2026 · D0 disparado no Antigravity. Saída esperada: `docs/auditorias/diagnostics-d0-discovery.md`.
- 12/12/2026 · D0.5 concluído (paridade do Codex integrada).
- 12/12/2026 · D1 implementado. Android: 495 testes passam e APK monta. iOS: compila; falhas restantes são testes de UI que já falhavam na base ou procuram um botão inexistente (`home-circular-gauge-hero`). Pendentes: aparelho físico, revisão do Renan, `docs/ROADMAP.md`.
