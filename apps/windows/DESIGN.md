# Lagcheck Windows — Adaptação Desktop (WinUI 3)

Este documento define **o que muda no Windows** em relação ao núcleo compartilhado em [shared/design-system/DESIGN.md](../../shared/design-system/DESIGN.md). Tudo o que é identidade de marca, paleta Dark Competitive, tríade tipográfica, mapa de medição, voz do produto e anti-padrões vale igual aqui e não é repetido neste arquivo.

- **Fonte viva dos tokens e fontes no WinUI 3:** [`Styles/Theme.xaml`](LagCheck.WinUI/Styles/Theme.xaml) e [`Controls/Typography.cs`](LagCheck.WinUI/Controls/Typography.cs) (em conflito, prevalece `docs/DECISOES.md`, depois `shared/design-system/`).
- **Motor compartilhado:** medições reais em UDP via `DiagnosticEngineClient`, `ILibraryBridge`, `ICatalogBridge` e protocolo `lagcheck-engine-v2` (Decisão 119 e Handoff Windows Redesenho). Nunca simular leitura, catálogo ou ranking.

---

## 1. O que é característico do Windows (sem descaracterizar o Lagcheck)

No PC, o Lagcheck segue a mesma jornada direta do mobile adaptada para janela larga, mouse e teclado, mantendo o veredito em destaque e a Regra do Discord:

- **Catálogo remoto unificado (Decisões 177 e 193):** nenhum jogo vem embutido no app. O catálogo remoto sai da API (`catalog.snapshot` / `catalog.search`) com cache local no motor e renovação em segundo plano. Jogos em `Populares` exibem os **6** principais títulos em destaque.
- **Artes no Windows (Decisões 118 e 190):** jogos do catálogo usam capas/artes enviadas pelo catálogo remoto (IGDB) cacheadas sob demanda para os cards visíveis; títulos instalados na aba **Neste PC** podem complementar a capa/banner a partir da CDN das lojas (Steam, Epic, Xbox) em tempo de execução, somente no PC do usuário.
- **Botão de jogar sempre acessível:** nenhuma medição bloqueia o início de um jogo instalado (`Abrir jogo`).
- **Regra única no motor:** cálculo de nota, veredito, comparação do Duelo de Host (`duel.resolve`), classificação de suporte e consentimento de uso de dados (`METERED_CONSENT_REQUIRED` para rede móvel ou conexão limitada no teste completo) pertencem exclusivamente ao host Kotlin / domínio KMP.
- **Evitar cardlização e contornos:** superfícies usam contraste e sombra (`Theme.xaml`), sem bordas de contorno em cards, busca, pílulas ou banners.
- **Somente o CTA principal leva o Roxo Gamer (`#7C3AED`):** ações secundárias e auxiliares usam superfícies neutras; Coral Solar (`#FF5A36`) fica restrito a atenção, erro e ações destrutivas.
- **Movimento único:** transições (`Fluid` / `Motion` / `Choreo`) respeitam a preferência de movimento reduzido do app e do Windows.

---

## 2. Navegação e Arquitetura de Telas

A navegação principal fica numa pílula central no topo com **4 destinos**: **Início**, **Jogos**, **Raio-X** e **Ajustes**. A palavra-marca oficial (`shared/design-system/assets/brand/wordmark-primary.svg`) à esquerda retorna ao Início, e o indicador à direita mostra a conexão observada. Atalhos de teclado: `Ctrl+F` (busca em Jogos), `Ctrl+H` (Histórico), `Ctrl+1..4`, `Esc`, `Alt+Seta` e `F11` (tela cheia).

| Tela | Papel no fluxo do Windows |
| --- | --- |
| **Início** (`HomePage`) | Entrada padrão com o último jogo testado (ou estado vazio honesto quando não há testes), **Acesso Rápido** (até 3 jogos em 1 clique), **Populares** (6 jogos do catálogo), cartão do **Último teste** e status pontual das plataformas (`/api/status`). |
| **Jogos** (`LibraryPage`) | Catálogo remoto virtualizado com busca, filtros (`Todos`, `Neste PC`, `PC e console`, `Mobile`), ordenação (`A–Z`, `Z–A`, `Último teste`), Acesso Rápido, recentes e aba **Neste PC** agrupada em `catalog`, `general` e `solo`. |
| **Detalhes do Jogo** (`GameDetailsPage`) | Cabeçalho com arte, crédito IGDB quando aplicável, `TESTAR AGORA`, `Abrir jogo` (se instalado), Acesso Rápido, últimos testes e evolução do ping (`history.stability`). |
| **Teste e Resultado** (`ConfirmTestDialog` / `DiagnosticPage`) | Confirmação de modo (**Completo até 35 s** / **Rápido 20 s**), seletor de servidor quando necessário (`region.decide`), progresso ao vivo por fases reais, resultado completo com veredito semântico, detalhes técnicos, envio ao squad e entrada para o **Duelo de Host**. |
| **Duelo de Host** (`DuelPage`) | Criação/leitura de convite (`duel.create` / `duel.parse`) via link `lagcheck://vs?...` ou web + QR Code, medição do desafiante/oponente e placar calculado exclusivamente por `duel.resolve`. |
| **Histórico** (`HistoryPage`) | Filtros por escopo e janela (`7`/`14`/`30` dias) + rede, resumo de estabilidade (`history.stability`), comparação lado a lado (`history.compare`) e compartilhamento com link + QR. |
| **Raio-X** (`XRayPage`) | Diagnóstico técnico em 3 abas (**Internet**, **Servidor** com UDP Steam A2S / fallback TCP e alvos salvos, e **Minha rede** via cabo/Wi-Fi até o gateway). |
| **Ajustes** (`SettingsPage`) | Modo padrão, servidor fixo/automático, lembrete pré-partida, bandeja/tela cheia, idioma (`Sistema`, `PT-BR`, `EN`, `ES`), download de capas, localização aproximada, telemetria anônima, limpeza de histórico, atualizações e QR para celular. |

---

## 3. Regra de manutenção deste arquivo

Para este documento não envelhecer a cada ajuste visual:
- **Entram aqui:** mudança de navegação, tela nova/removida, regra específica de desktop ou exceção em relação ao `shared/design-system/DESIGN.md`.
- **Não entram aqui:** códigos hex repetidos, número de versão estático, tamanhos em pixels ou inventário de botões — isso mora no próprio XAML e em `Theme.xaml`.
