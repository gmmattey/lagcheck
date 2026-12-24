# Lagcheck — Registro Canônico de Decisões

> **Autoridade:** Este é o **único documento oficial de decisões** de produto, arquitetura, design e infraestrutura do Lagcheck.
> **Regra de atualização:** Novas decisões não criam novos arquivos markdown soltos. Elas são registradas diretamente neste documento, em ordem cronológica crescente, após alinhamento entre Marco (estratégia e orquestração), Giam (Product Owner operacional), as frentes responsáveis (Renan, Rian, Iury, Breno, Camillo) e autorização do dono do produto (Luiz).
>
> **Relação de Precedência:** Decisões com ID numérico maior refinam, restringem ou **substituem** decisões anteriores quando houver conflito. A coluna "Status Atual" no índice e as notas em cada decisão sinalizam expressamente o que está ativo (**Vigente**) e o que foi **Superado / Substituído**.
> Os arquivos históricos originais pontuais encontram-se preservados em `docs/archive/decisoes/` para fins de auditoria.

---

## Índice Rápido de Decisões e Status de Vigência

| ID | Título da Decisão | Status Atual | Superada / Refinada por | Frente Principal |
| :--- | :--- | :--- | :--- | :--- |
| [08](#decisão-08) | Piloto vertical de Quick Check (Fortnite · BR · iPhone) | **Superada** | Decisões 43 e 50 (Jornada única com carga / Ready Check) | Marco / Iury |
| [09](#decisão-09) | Contrato de rede do piloto (UDP AWS GameLift `sa-east-1`) | **Superada em parte** | Decisões 28, 29 e 37 (Catálogo global e múltiplos backends) | Iury / Rian |
| [10](#decisão-10) | Experiência do piloto Quick Check e anel de score 160pt | **Superada** | Decisões 50, 51 e 56 (Veredito semântico protagonista; score rebaixado) | Renan / Marco |
| [11](#decisão-11) | Detalhes do resultado e Histórico local (snapshot SwiftData) | **Vigente** | Snapshot local imutável sem servidor | Rian / Marco |
| [12](#decisão-12) | Deep Check do piloto e Cloudflare Worker `/v1/load` | **Vigente** | Worker gratuito mantido sob custo zero | Iury / Rian |
| [13](#decisão-13) | Parecer de design para Deep Check, Histórico e Detalhes | **Superada** | Decisão 51 (Dark Competitive UI substituiu visual inicial) | Renan |
| [14](#decisão-14) | Catálogo remoto assinado em Debug (Ed25519, `/v1/catalog.json`) | **Superada** | Decisão 99 (envelope assinado empacotado no build; sem catálogo HTTP) | Iury / Renan |
| [15](#decisão-15) | Artes licenciadas para capas do catálogo | **Substituída** | Decisões 18 e 44 (Identidade neutra sem copyright) | Renan |
| [16](#decisão-16) | Seleção regional automática BR/EUA (`regional-selection-1`) | **Vigente** | Algoritmo determinístico de beacon de referência | Iury / Rian |
| [17](#decisão-17) | Navegação e Configurações da V1 (Home ⇄ Config ⇄ Histórico) | **Superada** | Decisões 24 e 51 (Substituída por 2 abas: `Início \| Jogos`) | Renan / Rian |
| [18](#decisão-18) | Identidade visual neutra dos jogos (sem capa/logo de terceiros) | **Vigente** | Miniaturas neutras e identificação tipográfica | Renan / Marco |
| [19](#decisão-19) | Exploração: adotar taxonomia "Modo gamer" do SignallQ | **Descartada** | Rascunho exploratório sem autorização de código | Marco |
| [20](#decisão-20) | Auditoria exploratória: revisão de nome, telas e monetização | **Descartada** | Rascunho exploratório rejeitado pelo posicionamento | Marco |
| [21](#decisão-21) | Nova direção visual, simples e leve | **Superada** | Decisão 51 (Dark Competitive UI substituiu o visual simples) | Renan |
| [22](#decisão-22) | Jornada com lista nativa e Quick Check em background | **Superada** | Decisões 43 e 50 (Medição sob demanda em 1 toque) | Marco / Renan |
| [23](#decisão-23) | Dicas de conexão com IA Gemini após Deep Check | **Suspensa por conflito** | Decisão 101 registra a chamada ainda presente no fonte, incompatível com a restrição vigente de infraestrutura/custo até resolução de Luiz | Marco / Iury |
| [24](#decisão-24) | Design System Apple Games Hub (SF Rounded, 4 abas, card soup) | **Superada** | Decisões 50, 51 e 53 (Substituído por Dark Competitive UI e 2 abas) | Renan |
| [25](#decisão-25) | Adoção da marca LagCheck e Pulse Gauge Coral Solar | **Histórica** | Grafia atual na Decisão 164 e identidade visual na 162 | Renan / Luiz |
| [26](#decisão-26) | Teto de plataformas de console no catálogo Debug | **Vigente** | Limitação de escopo em títulos piloto mantida | Marco / Iury |
| [27](#decisão-27) | Diagnóstico e recomendação de frequência Wi-Fi (2.4 vs 5 GHz) | **Vigente** | Recomendação acionável mantida sem culpar roteador sem prova | Iury / Rian |
| [28](#decisão-28) | Servidores de teste globais (AWS GameLift UDP Beacons) | **Vigente** | Infraestrutura distribuída a custo zero | Iury |
| [29](#decisão-29) | Infraestruturas de medição a custo zero (GameLift, PlayFab, Valve) | **Vigente** | Pilares fundamentais de rede a custo zero | Iury |
| [30](#decisão-30) | Status operacional de plataformas de console a custo zero | **Vigente** | Checagem de PSN e Xbox Live sem consumo de APIs pagas | Iury |
| [31](#decisão-31) | Catálogo editorial com notas oficiais e requisitos de rede | **Vigente** | Dados objetivos sem alucinação | Marco / Renan |
| [32](#decisão-32) | Diagnóstico de topologia de rede multiplayer (STUN RFC 5389) | **Vigente** | Identificação determinística de NAT, CGNAT e Duplo NAT | Iury |
| [33](#decisão-33) | Internacionalização multi-idiomas (pt-BR, en, es) | **Vigente** | Localização completa mantida | Marco / Renan |
| [34](#decisão-34) | Trilha Viva de Medição (`MeasurementLiveTrail`) e estresse sob carga | **Vigente** | Visualização da troca de pacotes UDP nos 3 nós | Renan / Rian |
| [35](#decisão-35) | Tela de Resultado HIG com Hero Editorial e Atestado de Rota | **Superada em parte** | Refinada pela Decisão 51/56 (Dark Competitive UI) | Renan / Rian |
| [36](#decisão-36) | Check Completo em Wi-Fi e celular com consentimento de dados | **Vigente** | Trava de segurança contra consumo indesejado de 4G/5G | Marco / Rian |
| [37](#decisão-37) | Catálogo editorial de contextos e rotas reais (Catálogo v3) | **Vigente** | Rotas oficiais por região | Iury / Renan |
| [38/39](#decisões-38-e-39) | Matriz de viabilização e seleção automática de rotas próprias | **Vigente** | Resolução dinâmica de rota de teste | Iury |
| [40](#decisão-40) | Assinatura Ed25519 do catálogo remoto v3 | **Vigente** | Verificação criptográfica no app | Iury / Rian |
| [41](#decisão-41) | Separação entre vínculo de console externo e rede do iPhone | **Vigente** | O app foca estritamente no que o hardware do iPhone mede | Iury / Rian |
| [42](#decisão-42) | Home orientada por estado da conexão e ação primária | **Vigente / Refinada** | Refinada pela Decisão 56 (Jornada 1 Toque) | Renan / Marco |
| [43](#decisão-43) | Jornada única de Deep Check (substitui Quick Check visível) | **Vigente** | Todo teste inclui estresse sob carga | Marco / Renan |
| [44](#decisão-44) | Identidade visual de capas geradas do catálogo | **Vigente** | Artes autorais do catálogo | Renan |
| [45](#decisão-45) | Exceção temporária Gemini Release 1.0.0 | **Suspensa por conflito** | Decisão 101; a exceção não prevalece sobre a restrição vigente sem nova autorização explícita de Luiz | Marco / Iury |
| [46](#decisão-46) | Reconciliação: Deep Check único e consentimento móvel | **Vigente** | Alinhamento de jornada e travas móveis | Marco / Rian |
| [47](#decisão-47) | Progressão visual com Pulse Gauge Coral Solar | **Superada** | Decisão 52 (Pulse Gauge substituído por Dual-Node Vector) | Renan |
| [48](#decisão-48) | Experiência visual de carregamento com IA (Dicas de Otimização) | **Vigente** | Shimmer e micro-copy na tela de transição | Renan / Marco |
| [49](#decisão-49) | Medição geral de conexão para jogos (rota regional de referência) | **Vigente** | Teste genérico para jogos não cadastrados | Iury / Marco |
| [50](#decisão-50) | Reposicionamento MVP — Ready for Ranked (`GameReadinessVerdict`) | **Vigente (Fundação)** | Jornada `Home → Jogo → Check → Veredito`, integridade diagnóstica | Marco / Squad |
| [51](#decisão-51) | Direção Visual Dark Competitive UI e Iniciativa Unificada | **Vigente (Design)** | Fundo `#0B0D10`, bordas 1px, 2 abas (viraram 4 destinos nas Decisões 80 e 98), sem card soup | Renan / Squad |
| [52](#decisão-52) | Marca: Dual-Node Vector e Wordmark Kinetic Speed Slant | **Vigente (Identidade)** | Substitui Pulse Gauge; dois nós conectados com velocidade | Renan / Luiz |
| [53](#decisão-53) | Tipografia Híbrida de Performance (Display pesado e cockpit mono) | **Vigente (Tipografia)** | Elimina SF Rounded; números monoespaçados estilo cockpit | Renan |
| [54](#decisão-54) | Pílula de telemetria local ao vivo na Home (`LiveNetworkSignalCapsule`) | **Vigente** | Latência instantânea e Wi-Fi 5GHz/5G no topo da Home | Renan / Rian |
| [55](#decisão-55) | Melhorias de Diagnóstico e Integridade de Rede (Grok: probe gateway) | **Vigente** | Probes locais determinísticos e descarte rigoroso | Iury |
| [56](#decisão-56) | Jornada Direta em 1 Toque, Cockpit de Rede e Otimizações de Setup | **Vigente** | Ação de 1 toque, Dados da Rede e setup por plataforma | Renan / Rian |
| [57](#decisão-57) | Hero Gauge Pulsante, Meus Favoritos, Export PDF e Otimização Única | **Vigente** | Testar Agora pulsante, até 4 favoritos, exportação PDF local | Renan / Squad |
| [58](#decisão-58) | Detecção de Pacotes Fora de Ordem (RFC 4737) e Modulação `.caution` | **Vigente** | Detecção de reordenação UDP; taxa > 1% modula veredito | Iury / Rian |
| [60](#decisão-60) | Corte do Atalho de Contexto de Rede para o candidato a TestFlight | **Vigente** | Dados 100% observados no iPhone para o release | Marco / Squad |
| [61](#decisão-61) | Website Oficial: Lançamento em Breve no iOS e Captura de Convites | **Vigente, com implementação de Worker em conflito** | Decisão 101 registra que as rotas de site ainda existem no mesmo Worker, fora do contrato autorizado aos apps | Marco / Renan |
| [62](#decisão-62) | Reconciliação documental e conformidade estrita com o gate de TestFlight | **Vigente** | Checklist pré-TestFlight e congelamento de escopo | Breno / Squad |
| [63](#decisão-63) | Adoção do Workflow e Governança Unificada Buildea (Paralelismo SignallQ) | **Vigente (Governança)** | Lanes, Breno (QA), Camillo (Arquiteto), Marco (Lead), DECISOES.md | Marco / Squad / Luiz |
| [64](#decisão-64) | Diretriz "Zero Cara de IA / Gamer Não Lê", Card Viral Discord e Dogfooding | **Vigente (Produto & Processo)** | Proibição de cardlização/textão, card pro Discord, dogfooding e skills de ação | Marco / Luiz / Squad |
| [65](#decisão-65) | Validação Científica (12s, 3 Fases), Fallback de Jogo, Cockpit e Blindagem Visual | **Vigente (Execução Total)** | 3 fases reais UDP/Bufferbloat, fallback jogos, 2 abas, anti-glitches visuais | Marco / Squad / Luiz |
| [66](#decisão-66) | Adoção do Design System LagCheck Canônico (Roxo Gamer Primário, Coral Solar para Atenção) | **Vigente (Design System Canônico)** | Roxo Gamer (#7C3AED), Coral Solar (#FF5A36) restrito a atenção/erro, 3 pilhas tipográficas, raios 8/13/17/26/999px | Renan / Squad / Luiz |
| [67](#decisão-67) | Expansão Multiplataforma: Rascunho Arquitetural e Telemetria Avançada de Rádio no Android | **Vigente (Expansão Android)** | Módulo de rádio (2.4G/5G/6G, RSSI, PHY speed, Gateway), paridade determinística e custo zero | Marco / Camillo / Iury / Luiz |
| [68](#decisão-68) | Port iOS → Android com paridade de regras (readiness-v2.0, catálogo v3 assinado, beacons) | **Vigente (Execução)** | Substitui a medição STUN e os thresholds fixos do protótipo Android; Android passa a ser alvo oficial | Marco / Camillo / Iury / Luiz |
| [69](#decisão-69) | Android: gateway no veredito, status de redes de console, favoritos e relatório em PDF | **Vigente (Execução)** | Refina o item 6 da Decisão 68: liga o gateway no veredito (autorizado pelo Luiz) e entrega o que tinha sido cortado por escopo | Marco / Iury / Luiz |
| [70](#decisão-70) | Expansão do catálogo: quatro jogos e artes autorais | **Superada em escopo pela Decisão 89** | Os quatro títulos integram o envelope local assinado de 48 jogos; distribuição continua pendente | Marco / Luiz |
| [71](#decisão-71) | Catálogo e artes remotos nos apps | **Superada em parte** | Decisão 99 elimina catálogo remoto; a política de arte editorial continua sujeita às Decisões 18 e 44 | Marco / Camillo / Luiz |
| [72](#decisão-72) | Unificação do Motor de Cálculo e Veredito (Fim das Divergências entre Score, Veredito e Detalhes) | **Vigente (Execução)** | Cálculo único em GameReadinessEvaluator, guardrail por veredito no score, consumo 1:1 na UI | Marco / Camillo / Iury / Rian / Renan / Luiz |
| [73](#decisão-73) | Indicador Visual Tático de Veredito (Substituição de Glifos Unicode por VerdictIndicatorBadge) | **Vigente (Design & UI)** | Substitui caracteres de texto cru (●/▲/—) por componente de cockpit com LED/Halo e ícones vetoriais acessíveis | Renan / Rian / Marco / Luiz |
| [74](#decisão-74) | Plano de Crescimento, Viralidade Discord e ASO da App Store (Fase 1: P0) | **Vigente (Aprovada)** | Aprovação do plano de 9 iniciativas: Card Viral Squad Pass, ASO e Bufferbloat Score | Marco / Squad / Luiz |
| [75](#decisão-75) | Fase 2 (P1) — Retenção & Diferenciação Técnica: Ping por Datacenter, Isolador de Causa Raiz e Widgets iOS 17 | **Vigente; widgets refinados pela Decisão 88** | A implementação existente permanece iOS; o recorte de widget por jogo e Android passa a ser o da Decisão 88 | Marco / Camillo / Iury / Rian / Renan / Breno / Luiz |
| [76](#decisão-76) | Fase 3 (P2) — Ecossistema & Fricção Zero: In-App Events, Spotlight Search & Siri Shortcuts, e App Clip Instantâneo | **Vigente (Em implementação)** | CoreSpotlight, App Shortcuts por voz/busca, deeplinks dinâmicos de jogo e App Clip leve (<15MB) | Marco / Camillo / Rian / Renan / Breno / Luiz |
| [77](#decisão-77) | Sistema Unificado de Avaliação In-App (StoreKit & Google Play In-App Review) | **Vigente (Execução)** | Gatilho de delight (3 checks .ready), cooldown de 90 dias, 1 por versão, sem pre-prompts | Marco / Rian / Camillo / Renan / Breno / Luiz |
| [78](#decisão-78) | Ativação de Probes Reais Homologados (Steam A2S & PlayFab QoS), Expansão Multirregional e Transparência de Precisão (Catálogo v4) | **Em homologação técnica** | Bancada de teste de pacotes UDP para A2S/PlayFab, sem rotas presumidas, integridade diagnóstica | Marco / Camillo / Iury / Rian / Renan / Breno / Luiz |
| [79](#decisão-79) | Pesquisa de Rede & Homologação Técnica do Protocolo Valve SDR para CS2 e Dota 2 | **Em homologação técnica** | Bancada de análise de framing SDR da Valve em SP (12-20ms) sem atalhos diagnósticos | Marco / Camillo / Iury / Rian / Breno / Luiz |
| [80](#decisão-80) | Protótipo Android canônico (One UI) e remoção da seleção de dispositivo no Android | **Vigente (Em implementação)** | `design-system/prototypes/android-reference/` é a referência visual do Android; o aparelho é sempre o celular, sem escolha de plataforma. iOS inalterado | Marco / Renan / Rian / Breno / Luiz |
| [90](#decisão-90) | Referência regional global por proximidade medida | **Vigente (implementado localmente; validação física pendente)** | Refina as Decisões 16, 78 e 89: sem fixação em São Paulo | Marco / Iury / Rian / Camillo / Breno / Luiz |
| [81](#decisão-81) | Compartilhamento do resultado no Android: cartões e vídeo gerados no aparelho | **Vigente (Em implementação)** | Porte do gerador do site (cartões 1200×630 e 1080×1920 e vídeo 9:16 de 14 s) com a identidade do LagCheck; só números medidos; sem rede | Marco / Rian / Renan / Breno / Luiz |
| [82](#decisão-82) | Anúncios no Android (AdMob, banner só em Home e Histórico), desligados no beta | **Refinada** | Decisão 96 amplia formato e superfícies; UMP e chave de build permanecem | Marco / Rian / Iury / Breno / Luiz |
| [83](#decisão-83) | Ícone do app com mascote no Android (Clássico, Joinha, Piscadinha, Comemorando) | **Vigente (Implementado)** | Um activity-alias por ícone, trocado em Configurações; sem reinstalar | Marco / Renan / Rian / Luiz |
| [84](#decisão-84) | Giam como Product Owner Operacional e Gate de Qualidade da Squad | **Vigente (Governança)** | Refina a divisão de papéis da Decisão 63: Giam enquadra e aceita missões; Marco lidera estratégia e orquestração | Giam / Marco / Luiz |
| [85](#decisão-85) | Retirada do gate entre MVP1 e MVP1.1 | **Vigente (Produto)** | Telemetria informa prioridade, mas não bloqueia escopo de retenção ou evolução aprovada | Luiz / Giam / Marco |
| [86](#decisão-86) | Ritual honesto do Histórico por jogo | **Refinada pela Decisão 143** | Resumo local comparável em 7/14/30 dias; evolução visual e 4 anéis definidos na Decisão 143 | Luiz / Giam / Marco / Squad |
| [87](#decisão-87) | Lembrete local pré-partida, configurado pela pessoa | **Vigente (implementado localmente; validação física pendente)** | Opt-in local, um horário diário e abertura do Check sem execução automática | Luiz / Giam / Marco / Rian / Renan / Breno |
| [88](#decisão-88) | Widget de prontidão por jogo — arte oficial por plataforma e Check direto | **Vigente (Implementado localmente; validação visual/física pendente)** | Refina a #49 e a Decisão 75: iOS e Android mostram a arte editorial do último Check válido e iniciam novo Check daquele contexto por toque explícito | Luiz / Giam / Marco / Camillo / Rian / Renan / Iury / Breno |
| [89](#decisão-89) | Ativação coordenada do catálogo de 48 jogos por referência regional | **Vigente (implementado localmente; distribuição pendente)** | Refina a Decisão 70: os 48 jogos entram no envelope assinado local, com referência AWS regional, nunca rota própria de jogo | Luiz / Giam / Marco / Iury / Rian / Breno |
| [91](#decisão-91) | Ícone do app modernizado (glifo com profundidade) em iOS e Android | **Vigente (Implementado localmente; validação em simulador, emulador e launchers pendente)** | Substitui o ícone chapado; iOS com Dark e Tinted, Android adaptativo dentro da zona segura de 66 dp com monocromático | Luiz / Giam / Marco / Renan / Rian / Breno |
| [92](#decisão-92) | Wordmark com o símbolo modernizado e mono refeito a partir do primary | **Vigente (Implementado localmente; validação visual pendente)** | Revisa o item 5 da Decisão 91: primary, mono claro/escuro e PNGs de app passam a usar o mesmo símbolo e as mesmas letras | Luiz / Giam / Renan / Rian / Breno |
| [93](#decisão-93) | AGENTS.md alinhado ao estado real de anúncios e arte de jogo | **Refinada** | Estado publicitário atualizado pelas Decisões 96 e 97; arte editorial autoral permanece | Luiz / Giam |
| [94](#decisão-94) | Resultado iOS alinhado à hierarquia Android e card compartilhável local | **Vigente (implementado localmente; validação física pendente)** | Refina a Decisão 80 no resultado iOS; preserva interações nativas e semântica de cada plataforma | Luiz / Giam / Marco / Renan / Rian / Breno |
| [95](#decisão-95) | Detalhes iOS na referência Android, com evidência diagnóstica preservada | **Vigente (implementado localmente; validação física pendente)** | Amplia a Decisão 94 para `TechnicalDetailsView`; restringe atribuições locais aos fatos observados | Luiz / Giam / Marco / Renan / Rian / Iury / Breno |
| [96](#decisão-96) | Anúncios nativos no Android em Home, Histórico, Jogos e Resultado | **Vigente (Implementado localmente; validação em aparelho pendente)** | Refina a Decisão 82: substitui banners adaptativos por Native Advanced nas quatro superfícies; recorte Android | Luiz / Giam / Marco / Renan / Rian / Breno |
| [97](#decisão-97) | AdMob Native Advanced também no iOS, com IDs de produção do app iOS | **Vigente (Implementado localmente; validação no Mac/iPhone pendente)** | Amplia a Decisão 96 ao iOS; Debug com IDs de teste, Release com App ID e quatro unidades iOS reais; sem distribuição implícita | Luiz / Giam / Marco / Camillo / Renan / Rian / Breno |
| [98](#decisão-98) | Quatro destinos iOS e Resultado/compartilhamento pela referência Android | **Vigente (implementado localmente; validação física pendente)** | Resolve a divergência de integração: Início, Jogos, Histórico e Ajustes são destinos iOS de primeira classe; Resultado e card Link seguem o acabamento mais recente aprovado | Luiz / Giam / Marco / Renan / Rian / Breno |
| [99](#decisão-99) | Catálogo global local nos clientes | **Vigente (implementação local; conformidade do Worker pendente)** | 48 jogos e referências AWS GameLift entram no build assinado; o Worker não distribui catálogo, mas o fonte ainda expõe rotas extras registradas na Decisão 101 | Luiz / Giam / Marco / Camillo / Iury / Rian / Breno |
| [100](#decisão-100) | Home imersiva por jogo e remoção do chrome redundante | **Vigente (implementado localmente; validação física pendente)** | A Home começa na arte editorial do jogo e mantém a decisão de Check em primeiro plano | Luiz / Giam / Marco / Renan / Rian / Breno |
| [101](#decisão-101) | Reconciliação do registro com o código em `main` | **Vigente (auditoria documental; correção sistêmica pendente)** | Separa fonte, contrato autorizado e evidência de runtime; expõe rotas extras do Worker e Gemini como conflitos | Giam / Marco / Camillo / Iury / Luiz |
| [102](#decisão-102) | Jogos: seleção direta, trilhos horizontais e contexto somente do iPhone | **Superada** | Decisão 107 abre a vitrine para todo contexto válido do catálogo | Luiz / Giam / Marco / Renan / Rian / Breno |
| [103](#decisão-103) | Paridade do motor de compartilhamento (Cards e Vídeo 14s) no iOS com App Store | **Vigente (implementado localmente e validado no simulador iOS)** | Paridade 1:1 com o motor Android (`ShareMediaScene`, `ShareCanvas`, `ShareMediaRenderer`, `ShareVideoRenderer`, `ShareMediaSheetView`) e QR Code da App Store | Luiz / Giam / Marco / Renan / Rian / Breno |
| [104](#decisão-104) | Compartilhamento direto por rede no Resultado (card e vídeo) | **Vigente (implementado localmente; validado em simulador iOS e build/testes unitários Android; sem aparelho físico)** | Refina a 103: substitui a folha "Compartilhar" por ícones sob o card; WhatsApp/Telegram/X/Discord recebem o card 1200×630, TikTok/Instagram o vídeo 14 s | Luiz / Giam / Marco / Renan / Rian / Breno |
| [105](#decisão-105) | Jogos: paridade visual e de interação entre iOS e Android | **Vigente (implementado localmente; runtime pendente)** | Refina a 102 e substitui o trilho de "Todos os jogos" por grade de 2 colunas; favoritar no card, busca sempre visível, card único, resultados em lista, limite de 4 favoritos | Luiz / Giam / Marco / Renan / Rian / Breno |
| [106](#decisão-106) | Catálogo embutido sem assinatura nem validade; EUA e artes autorais | **Vigente (implementado localmente; runtime pendente)** | Refina a 99 e substitui a assinatura Ed25519 do catálogo local; amplia o catálogo para 54 jogos | Luiz / Giam / Marco / Camillo / Iury / Rian / Breno |
| [107](#decisão-107) | Jogos: vitrine completa e contexto automático validado | **Vigente (implementado localmente; runtime pendente)** | Substitui o recorte iPhone-only da Decisão 102, sem mudar catálogo, medição ou regra de veredito | Luiz / Giam / Marco / Renan / Rian / Breno |
| [108](#decisão-108) | Analytics do funil iOS com Firebase, exclusão local e privacidade mínima | **Implementado; DebugView validado no simulador; aparelho físico pendente** | Mantém a telemetria do Worker; não amplia endpoints nem altera o diagnóstico | Marco / Camillo / Renan / Luiz |
| [109](#decisão-109) | Analytics do funil Android com Firebase, variante Debug preservada e exclusão local | **Em implementação; validação física e DebugView pendentes** | Firebase só no Release; Worker, Check, UMP e AdMob preservados | Marco / Camillo / Renan / Luiz |
| [110](#decisão-110) | Avaliação manual iniciada pela pessoa em Ajustes | **Vigente (implementado localmente; validação em aparelho pendente)** | Refina a Decisão 77 somente para o toque explícito em Ajustes; o gatilho automático não muda | Luiz / Marco / Camillo / Renan |
| [111](#decisão-111) | Versionamento de produto em `X.Y (build)` | **Vigente** | Substitui a regra `MAJOR.MINOR.PATCH` para novas versões; builds já atribuídos não são renumerados | Luiz / Marco / Camillo / Renan |
| [112](#decisão-112) | Duelo de Host: desafio 1v1 para Discord/WhatsApp, landing web e expiração de 30 min | **Vigente** | Custo zero, sem banco de dados; payload no link com TTL de 30 min | Luiz / Marcelo / Priscila / Camillo / Renan |
| [113](#decisão-113) | Home Cockpit com Gauge Circular e Check de Conexão Geral (Refinamento por Jogo em 1 Toque) | **Vigente** | Refina a Home das Decisões 50 e 56 (Check sem jogo obrigatório) | Luiz / Squad |
| [114](#decisão-114) | Protótipo interno Windows (Compose Desktop sobre o `core` do Android) | **Em avaliação** | Não altera produto, score nem lojas; Windows não é alvo oficial | Luiz / Squad |
| [115](#decisão-115) | Identidade visual do protótipo Windows com ativos editoriais locais aprovados | **Em avaliação** | Refina a aparência da Decisão 114; não cria ativos, downloads ou uma versão pública de Windows | Luiz / Squad |
| [116](#decisão-116) | Windows (protótipo Compose Desktop): acabamento premium, mapa de rota com ping animado, verificação de atualização e telemetria de funil | **Em avaliação (protótipo, não publicável)** | Refina as Decisões 114 e 115; libera uma única consulta de atualização, inerte sem fonte | Luiz / Marcelo / Priscila / Camillo / Renan |
| [117](#decisão-117) | Design system: mapa por plataforma e divergências abertas entre tokens, iOS, Android e Windows | **Vigente** | Mapa por plataforma; texto terciário, raios, espaçamento e cores fixas alinhados aos tokens | Priscila / Camillo |
| [118](#decisão-118) | Windows: Home vira biblioteca de jogos; diagnóstico contextual e não bloqueante | **Em implementação (protótipo, não publicável)** | Refina as Decisões 114 a 116: a Home deixa de ser painel de diagnóstico | Marcelo / Priscila / Camillo / Renan |
| [119](#decisão-119) | Windows: interface WinUI 3 com motor Kotlin compartilhado | **Em implementação (protótipo, não publicável)** | Substitui somente a apresentação Compose Desktop, preservando o núcleo de diagnóstico | Luiz / Squad |
| [120](#decisão-120) | Reorganização do repositório em camadas de produtos e pastas canônicas | **Vigente** | Isola `apps/`, `services/`, `shared/`, `distribution/`, `docs/`, `scripts/` | Luiz / Squad |
| [121](#decisão-121) | Verificação automática de versão e atualização transparente no Android (APK e Loja) | **Vigente** | Detecção de origem (Play Store vs sideload APK), diálogo Dark Competitive UI, download direto e Google Play In-App Updates | Luiz / Marcelo / Camillo / Priscila / Renan |
| [122](#decisão-122) | Windows (WinUI 3): suporte multi-idioma nativo (PT-BR, EN e ES) com detecção de sistema e seletor em Ajustes | **Vigente** | Internacionalização completa da interface WinUI 3 com chave PT-BR, fallback robusto e troca instantânea | Luiz / Squad |
| [123](#decisão-123) | Mapa de medição nativo igual ao site, localização aproximada por IP e pré-leitura regional em todo Check do iOS | **Vigente (implementado localmente; aparelho físico pendente)** | Refina as Decisões 50 e 90; usa o endpoint do site já usado pelo Windows (Decisão 116), sem Worker novo | Luiz / Camillo |
| [124](#decisão-124) | Nova logo (símbolo L + check e wordmark "Lagcheck") nos apps, ícones e lojas | **Vigente (implementado localmente; envio às lojas pendente)** | Substitui o símbolo da Decisão 91 e a grafia minúscula da wordmark da Decisão 25 | Luiz / Priscila |
| [125](#decisão-125) | Tipografia unificada com o site (Barlow, Barlow Semi Condensed e Chakra Petch) no Android e no iOS | **Vigente (implementado localmente)** | Unifica iOS e Android com a trinca do `DESIGN.md` do site; substitui Google Sans Flex no Android (Decisão 80) e SF no iOS | Luiz / Squad |
| [126](#decisão-126) | Raios de canto de CTAs e cards alinhados ao site (12 px) no Android e no iOS | **Vigente (implementado localmente)** | Passa `md` e `lg` (CTAs e cards) para `12`, tirando a pílula (`50%`) do `PrimaryButton` no Android e o `17pt` do iOS; mantém `sm = 8`, `xl = 26` e `pill = 999` | Luiz / Squad |
| [127](#decisão-127) | Home unificada 1:1 com Gauge limpo (sem arte de fundo) + Card do último check | **Vigente (implementado localmente)** | Remove o banner `HeroTopGames` atrás do gauge `TESTAR` e transforma o último resultado em um card clicável (`12px`, borda `1px`) com veredito e ping/jitter | Luiz / Squad |
| [128](#decisão-128) | Profundidade por camadas tonais e sombra em vez de linhas de contorno | **Vigente (implementado localmente)** | Remove bordas/contornos de cards, slots e botões secundários nas 4 telas principais de Android e iOS, usando `Surface`/`Panel` e sombra sutil | Luiz / Squad |
| [129](#decisão-129) | Gauge da Home como mostrador de telemetria (órbita fina + ticks + núcleo elevado) | **Superada pela 130** | Substituído pelo Hero retangular estilo site na Home | Luiz / Squad |
| [130](#decisão-130) | Home com Hero retangular estilo site (título + CTA `12 px` em Roxo Gamer), sem gauge circular | **Vigente (refinada pela 131)** | Remove o gauge circular da Home e adota card Hero `#15181E` com sombra, título `PRONTO PRA RANKED?` e botão `TESTAR AGORA` (`12 px`) | Luiz / Squad |
| [131](#decisão-131) | Home com busca em pílula, Hero unificado com último check, trilhos 3:4 (Favoritos + Populares) e tab bar em pílula no Android | **Vigente (refinada pela 132)** | Adiciona busca em pílula no topo, unifica pílula do último check dentro do Hero (`#1E232B`→`#15181E` + glow `#7C3AED`), adota trilhos horizontais 3:4 (`114x152`) para Favoritos e Populares, e tab bar flutuante em pílula no Android | Luiz / Squad |
| [132](#decisão-132) | Hero da Home em carrossel deslizante com arte de fundo e veredito limpo | **Vigente (implementado localmente)** | Sem jogos testados: arte padrão do site (`home_hero_default`) + `PRONTO PRA RANKED?`. Com 1 a 3+ jogos testados: carrossel com os últimos 3 jogos únicos testados, arte do jogo ao fundo, gradiente escuro, pílula só com o veredito (sem dados técnicos), nome do jogo e `TESTAR AGORA` | Luiz / Squad |
| [133](#decisão-133) | CTA do Hero da Home em pílula com anel externo translúcido e seta circular | **Superada pela Decisão 144** | Adapta o modelo de CTA em pílula com anel contornando para o Design System no botão `TESTAR AGORA` do Hero da Home (gradiente Roxo Gamer, anel externo sutil e seta branca circular à direita) | Luiz / Squad |
| [134](#decisão-134) | Motor diagnóstico único em Kotlin Multiplatform (iOS, Android, Windows e site) | **Em implementação** | Substitui o item 1 da Decisão 68 (“Swift é fonte de verdade”): o motor KMP vira a única implementação de regra; a cópia Swift e a cópia TypeScript do site deixam de calcular regra | Luiz / Camillo / Iury |
| [135](#decisão-135) | Correções da auditoria do motor: plano de 60 probes, carga contínua, carga v3, picos v2 e veredito v3 | **Em implementação (carga refinada pela 136)** | Refina as Decisões 55 e 69: versões `*-2026.11.14.1`, `readiness-v3.0`, `deep-load-impact-v3`, `spike-pattern-v2`, `sample-quality-v2`, `load-transfer-v2` | Luiz / Iury / Camillo |
| [136](#decisão-136) | Perda de pacotes calibrada por estatística: carga v4 e recomendação presa ao guardrail | **Em implementação** | Refina a Decisão 135: `deep-load-impact-v4` (perda sob carga em pacotes) e `recommendations-v2` (“evite ranked” usa o guardrail de perda do perfil) | Luiz / Iury / Camillo |
| [137](#decisão-137) | Windows: priorizar artes oficiais de maior resolução disponíveis | **Vigente** | Refina a ordem de fontes da Decisão 118 para capas e banners | Luiz / Squad |
| [138](#decisão-138) | Windows: fundos estruturais em preto total | **Vigente** | Refina os fundos Windows das Decisões 114 a 120 | Luiz / Squad |
| [139](#decisão-139) | CTA da Home WinUI adota o formato do Hero mobile | **Em revisão visual** | Refina a apresentação Windows da Decisão 133, sem alterar a ação de abrir o jogo instalado | Luiz / Priscila / Camillo / Renan |
| [140](#decisão-140) | CTAs principais WinUI compartilham o componente do Hero | **Vigente (implementado localmente; validação visual pendente)** | Estende o acabamento aprovado aos CTAs principais sem alterar comportamento ou ações secundárias | Luiz / Priscila / Camillo / Renan |
| [141](#decisão-141) | Home WinUI: status de plataformas primeiro e contexto do jogo depois | **Vigente (em implementação; validação em Windows pendente)** | Reordena a Home da Decisão 118 com widgets de dados locais reais e status pontual de `/api/status` | Luiz / Marcelo / Priscila / Camillo / Renan |
| [142](#decisão-142) | WinUI: `Este PC` como visão geral e navegação sem sidebar | **Vigente (em implementação; validação em Windows pendente)** | Refina a Decisão 141: visão geral do PC reúne status, histórico e atividade conhecida; contexto do jogo permanece disponível | Luiz / Marcelo / Priscila / Camillo / Renan |
| [143](#decisão-143) | Evolução da estabilidade de conexão no Histórico (regra única KMP, curva de ping e 4 anéis) | **Vigente (em implementação)** | Refina as Decisões 86, 134, 141 e 142: unifica no KMP a série de ping, filtro de rede, mínimo de 3 checks, inconclusivos separados e 4 anéis | Luiz / Marcelo / Priscila / Camillo / Renan |
| [144](#decisão-144) | Home edge-to-edge, CTA padrão no Hero, Populares 2×3 e anúncio compacto | **Vigente** | Substitui a Decisão 133 e refina Decisões 82 e 131: Hero full-bleed até o topo com fade contínuo, `PrimaryButton` compacto (`#7C3AED`), busca abaixo do Hero, grade 2×3 em Populares com instrução e anúncio em faixa horizontal compacta nas 4 telas | Luiz / Marcelo / Priscila / Camillo / Renan |
| [145](#decisão-145) | Aba Jogos em 3 colunas, barra de busca unificada com a Home e títulos em caixa alta | **Vigente** | Refina a Decisão 105 e complementa a 144: grade de 3 colunas (`3:4`) em Jogos, busca padronizada (`#15181E`, `12 px`, `minHeight 46`, sem contorno/sombra) em Início/Jogos/Favoritos e títulos de tela sempre em caixa alta | Luiz / Marcelo / Priscila / Camillo / Renan |
| [146](#decisão-146) | Política de anúncios AdMob por canal de distribuição mobile e diff comercial entre versões | **Vigente** | Google Play `alpha` com anúncios desativados (`ADS_ENABLED=false`), APK direto no GitHub com anúncios ativados (`ADS_ENABLED=true`), iOS com anúncios ativados (`LAGCHECK_ADS_ENABLED=YES`) e notas comerciais entre versões para lojas e GitHub | Luiz / Marcelo / Camillo / Renan |
| [147](#decisão-147) | Fim definitivo da seleção de plataforma no iOS, ícones de compartilhamento 1:1 e cabeçalhos colapsáveis Apple HIG / Material 3 | **Vigente** | Remove seleção de plataforma no iOS (medição sempre no iPhone, paridade com Decisão 80); alinha ícones vetoriais do `ShareNetworkBar` no iOS ao Android; padroniza exibição, posição e colapso ao rolar dos títulos | Luiz / Marcelo / Priscila / Camillo / Renan |
| [148](#decisão-148) | Integridade de medições incompletas e comparação de operadoras | **Vigente (em implementação)** | Não apresentar diagnóstico completo sem evidência; preservar o ranking com critérios internos e sem expor contagens ao jogador | Luiz / Marcelo / Camillo / Renan |
| [149](#decisão-149) | Missão 01 (Foundation): modelo operacional por missões, consolidação documental e roadmap 01–08 | **Vigente** | Formaliza fluxo de 9 etapas por missão, cria `docs/ROADMAP.md`, unifica `AGENTS.md`/`.agents/WORKFLOW.md` e atualiza Obsidian | Luiz / Marcelo / Squad |
| [150](#decisão-150) | Missão 02 (Integrity): remoção de `Secrets.plist` do bundle iOS, correção de telemetria Android, Check Geral, share e App Clip | **Vigente (implementado/testado; `GEMINI_API_KEY` revogada em 27/11/2026; homologação física pendente)** | Remove `Secrets.plist` do `project.yml`; chave Gemini revogada; `game_platform` Android usa `"mobile"`; Check Geral unificado; remove `LagCheckDiscordCardExporter.kt`; App Clip usa `"Lagcheck"` | Luiz / Marcelo / Priscila / Camillo / Renan |
| [151](#decisão-151) | Missão 03 (Cleanup): remoção da pilha Gemini Booster, telas mortas iOS/Android e rota `/v1/visit` do Worker | **Vigente (implementado/testado; deploy e homologação física pendentes)** | Remove 9 arquivos mortos iOS, 3 arquivos + 4 drawables Android, deps `ui.tooling` sem uso e `/v1/visit` do Worker; preserva `WAITLIST_KV` e `/v1/click` | Luiz / Marcelo / Priscila / Camillo / Renan |
| [152](#decisão-152) | Missão 04 (Reliability): smoke tests `androidTest`, CI Windows e estratégia de validação em 3 níveis | **Vigente (implementado/testado localmente; CI Windows sem execução remota e homologação física pendente)** | Cria `LagCheckAppSmokeTest` e `VerdictAndHistorySmokeTest` (`6/6` no emulador), `.github/workflows/windows-ci.yml` e níveis 1–3 em `.agents/WORKFLOW.md` | Luiz / Marcelo / Camillo / Renan |
| [153](#decisão-153) | Missão 05 (Experience): correção da fixture UI iOS, auditoria visual com capturas reais e proposta consolidada de evolução | **Vigente (auditoria e correções de teste concluídas; propostas de produto aguardando aprovação do Luiz)** | Corrige `UITestFixtures.validDeepResult` (`restSamples`/`loadSamples`); diagnostica paridade Home iOS×Android, 64s, catálogo 124 jogos (99,99 KiB), NAT e métricas | Luiz / Marcelo / Priscila / Camillo / Renan |
| [154](#decisão-154) | Missão 05A (Production Baseline): resolução da divergência de captura iOS e regra permanente de rastreabilidade de binários | **Vigente** | Comprova que `ios_home.png` veio de DerivedData antigo `1.0.3 (9)` (22/10/2026) vs produção `1.2` (19/11/2026); cancela item "Alinhar Home iOS" e exige rastreabilidade em toda captura | Luiz / Marcelo / Priscila / Camillo / Renan |
| [155](#decisão-155) | Missão 05B (Experience Refinement): compactação de Favoritos vazios no Android, correção de ANR no cold start, baseline progressivo na Fase 2, early-exit na pré-leitura, eventos de funil e correção do share preview iOS | **Vigente (implementado/testado; homologação física pendente)** | Preserva 100% a Home iOS; compacta `SEUS FAVORITOS` vazios no Android; move I/O de catálogo/histórico para `Dispatchers.IO`; exibe baseline de repouso na Fase 2 sem antecipar score; otimiza pré-leitura UDP; adiciona `cancellation_stage`, `details_viewed`, `recommendations_viewed` e `result_shared`; corrige `.task(id:)` do share preview iOS (`4/4` em `CheckCompletoResultUITests`) | Luiz / Marcelo / Priscila / Camillo / Renan |
| [156](#decisão-156) | Missão 06 (Release): envio de iOS `1.3 (16)` ao TestFlight e Android `1.4 (15)` ao Google Play Alpha, privacidade e gate de produção | **Vigente (homologação distribuída; publicação em produção pendente)** | Sincroniza `main`; envia `iOS 1.3 (16)` ao TestFlight e instala no iPhone 17 físico; envia `Android 1.4 (15)` ao Google Play `alpha` via `android-play-alpha.yml` (`46080863953`); define `1.4 (16)`/`1.4 (17)` para distribuição final; registra auditoria de privacidade e pendências técnicas | Luiz / Marcelo / Priscila / Camillo / Renan |
| [157](#decisão-157) | Ajuste da estratégia de distribuição Android: APK direto é Release Oficial independente do teste fechado do Google Play | **Vigente (APK oficial `1.4 (16)` preparado; homologação física e autorização de publicação pendentes)** | Reafirma APK direto do site/GitHub (`android-v1.4-b16`, `prerelease=false`) como Release Oficial com AdMob e GA4 de produção (reutilizando os IDs oficiais em `~/.gradle/gradle.properties`), independente do teste fechado no Google Play (`alpha`); atualiza `AGENTS.md`, `docs/06-fluxo-de-release.md`, `docs/ROADMAP.md`, Obsidian e comunicação do site | Luiz / Marcelo / Priscila / Camillo / Renan |
| [158](#decisão-158) | Encerramento operacional da Missão 06: secrets AdMob no GitHub, correção `android-release.sh`, deploy do site e diagnóstico do Worker | **Vigente (site em produção; Worker bloqueado por credencial Cloudflare; apps aguardando homologação física)** | Configura os 5 secrets `ADMOB_*` no GitHub; corrige `--artifact both` em `android-release.sh` (`a4fe8a7`); valida certificado idêntico `1.4 (16)` vs `1.3 (14)`; publica site atualizado (`657f361`, deploy `46084431255`) com privacidade PT/EN/ES e distinção APK oficial vs Play; registra bloqueio de conta Cloudflare `2b0fc4cc...` para deploy do Worker | Luiz / Marcelo / Priscila / Camillo / Renan |
| [159](#decisão-159) | Expansão do catálogo Android/iOS via IGDB: artes oficiais (IGDB → Steam → Apple), catálogo vivo com cache local e metadados na rota `/v1/catalog/igdb` do Worker `lagcheck-site` | **Vigente (publicada em produção no Worker `lagcheck-site`; validada por teste de fumaça real com dados do IGDB; nenhum app Android/iOS consome a rota ainda)** | Escopo exclusivo Android e iOS (site e Windows inalterados). Refina/substitui, só para esses dois apps, a origem de arte das Decisões 18, 44, 71 e 106 (autoriza capa oficial do IGDB, com fallback Steam e depois Apple/App Store, em vez de só arte autoral); refina a Decisão 106 (catálogo passa a ter atualização viva em segundo plano, com cache local obrigatório, mantendo o fallback embutido no build); **revisão de 29/11/2026:** a rota de metadados/classificação IGDB roda no Worker `lagcheck-site` (conta Cloudflare acessível pela squad), não mais em `nolaggy-deep-check` (conta Buildea Labs, sem acesso); isolada das rotas do site (`/api/catalog-v3.json`, `/v1/approx-location` etc.) e sem criar Worker novo nem depender do Worker de outro produto | Luiz / Marcelo / Priscila / Camillo / Renan |
| [160](#decisão-160) | IGDB como catálogo oficial de descoberta Android/iOS, com classificação de perfil 100% automática e avaliação conservadora por perfis candidatos (substitui a curadoria humana da Decisão 159) | **Vigente (em especificação; implementação por fatias pendente)** | Escopo exclusivo Android e iOS. Substitui o item 4 e o critério 5 da Decisão 159 ("profileID curado por pessoa") por `AutomaticProfileClassifier v1` no motor KMP: nenhum humano decide perfil jogo a jogo, mas ambiguidade nunca produz veredito permissivo — quando a classificação não é inequívoca, o Check é avaliado contra todos os perfis candidatos e vale o resultado mais rigoroso. **Corrigido em 29/11/2026:** não existe fila de validação humana nem catálogo de descoberta que bloqueie o Check — jogo elegível (base + multiplayer em rede comprovado) é medível imediatamente após a busca, sem segunda etapa. Corpus dos 54 jogos (gravado em 29/11/2026) vira vetor fixo de regressão: CS2, VALORANT e Rainbow Six Siege são casos obrigatórios de teste. Rejeita explicitamente usar telemetria/histórico de medição real para corrigir a classificação (evitaria um loop circular, já que o próprio perfil interpreta a medição) e não adota tags da Steam como fonte de classificação nesta versão (só como fallback de arte, já autorizado pela Decisão 159) | Luiz / Marcelo / Camillo / Renan |
| [161](#decisão-161) | Capas verticais do IGDB na biblioteca web | **Vigente para a prévia** | Refina o escopo de arte do site da Decisão 159 | Produto Web |
| [162](#decisão-162) | Símbolo e wordmark Premium Gaming no app e no site | **Vigente** | Refina o desenho da Decisão 124 | Luiz / Produto |
| [163](#decisão-163) | Quatro especialistas sob demanda e responsabilidades da pesquisa | **Vigente** | Organização da equipe | Luiz / Produto |
| [164](#decisão-164) | Grafia Lagcheck e consulta estratégica por tema | **Vigente** | Atualiza a grafia da 25 e complementa 162 e 163 | Luiz / Produto |
| [165](#decisão-165) | Bruno dirige a experiência, a voz gamer e a arte do Lagcheck | **Vigente** | Complementa 64, 163 e 164 | Luiz / Produto |
| [166](#decisão-166) | Jornada, navegação e voz comuns no iOS e Android | **Em implementação** | Complementa 64, 154, 159 e 165 | Luiz / Produto / Apps |
| [167](#decisão-167) | Histórico com evolução aberta e lista única | **Vigente** | Refina 143 e 166 | Luiz / Produto / Apps |
| [168](#decisão-168) | Leitura rápida de 20 s e teste completo | **Vigente** | Refina 43, 46, 135, 166 e 167 | Luiz / Produto / Apps |
| [169](#decisão-169) | Boas-vindas na atualização mobile | **Vigente** | Complementa 165 e 168 | Luiz / Produto / Apps |
| [170](#decisão-170) | Posição e frequência dos anúncios nativos | **Vigente** | Refina 96, 97 e 167 | Luiz / Produto / Apps |
| [171](#decisão-171) | Catálogo complementar IGDB para iOS e Android | **Vigente** | Complementa 159 e 160 | Luiz / Produto / Apps |
| [172](#decisão-172) | Jogos novos sem atualização obrigatória dos aplicativos | **Vigente** | Complementa 171 | Luiz / Produto / Apps |
| [173](#decisão-173) | Criativos da App Store 2.0 nos EUA | **Vigente** | Aprovação visual | Luiz / Produto / Design |
| [174](#decisão-174) | Histórico do teste do site em `/historico`, local ao navegador | **Em implementação (site; nada publicado)** | Refina a faixa de histórico do site; segue 143 e 167 para curva e inconclusivos | Luiz / Produto Web / Camillo / Bruno |
| [175](#decisão-175) | Região do servidor do jogo na referência de rota | **Alterada pela 177** | Refina a 90 e a 160; mantém `docs/01` §10.3 | Luiz / Produto / Camillo / Renan |
| [176](#decisão-176) | Squad reduzida a Marco, Bruno, Camillo e Renan; Marco assume produto e aceite | **Vigente** | Refina 163 e 165; substitui o mapeamento de pessoas do `docs/05` §2 | Luiz |
| [177](#decisão-177) | Catálogo 100% remoto a partir do banco do Gamecast, sem catálogo local nos apps | **Rota e banco no ar; apps não publicados** | Altera 18, 22, 44, 71, 88, 90, 106, 159, 160, 171, 172 e 175 | Luiz / Camillo / Renan |
| [178](#decisão-178) | Lagcheck Diagnostics D1 (Core): servidor personalizado, minha rede, internet e histórico por destino | **Aprovada; em implementação** | Refina 50, 64, 80, 98 e 166; não altera score nem veredito | Luiz / Bruno / Camillo / Renan |
| [179](#decisão-179) | Raio-X na barra e Histórico como atalho | **Vigente (na 2.1; validação física pendente)** | Refina 80, 98, 166 e 178 | Luiz / Produto / Apps |
| [180](#decisão-180) | Anúncio nativo no Raio-X | **Vigente (implementado localmente; secret do CI pendente)** | Amplia 82, 96, 97, 146 e 157 | Luiz / Produto / Apps |
| [181](#decisão-181) | Palavras-chave nos anúncios e teste no debug | **Vigente (na 2.1)** | Refina 82, 96 e 180 | Luiz / Produto / Apps |
| [182](#decisão-182) | Funil completo e correlação por jornada e tentativa | **Vigente (na 2.1; recebimento no GA4 não conferido)** | Complementa 108, 109 e 178 | Luiz / Produto / Apps |
| [183](#decisão-183) | Time único de agentes: Lucas, Davi, Camillo e Renan, com Mateus, Gui e Caio sob demanda | **Vigente** | Substitui a squad da 176 | Luiz |
| [184](#decisão-184) | Check Completo em ~42 s: 60 medições a cada 350 ms, com encerramento antecipado | **Vigente (em implementação)** | Refina 135 e 153; não muda nota, veredito nem limites | Luiz / Camillo / Renan |
| [185](#decisão-185) | Sob carga: medir só enquanto o download ocupa a rede, com 20 portas em paralelo | **Vigente (em implementação)** | Refina 136 e 184; não muda limites por perfil nem o teto de dados | Luiz / Camillo / Renan |
| [186](#decisão-186) | Sob carga: download de 10 s, até 300 MB no Wi-Fi e 50 MB no celular, com a barra até o fim | **Vigente (em implementação)** | Refina 135 (tetos), 136 e 185 | Luiz / Camillo / Renan |
| [187](#decisão-187) | Teste do site igual ao do app, exceto o protocolo | **Em implementação (nada publicado)** | Refina 177 e 184 a 186 no site; encerra o upload curto do site | Luiz / Produto / Engenharia |
| [188](#decisão-188) | Adotar "Teste" no lugar de "Check" em todo o produto | **Aprovada; entrega separada** | Refina 50, 64, 88, 166 e 168; preserva marca Lagcheck e IDs técnicos | Luiz / Davi / Lucas |
| [189](#decisão-189) | Widgets: correções de catálogo/expiração (Etapa 1) e redesign multi-tamanho (Etapa 2) | **Aprovada; Etapa 1 aberta** | Refina 75 e 88; mantém Live Activity/Dynamic Island/StandBy fora | Luiz / Davi / Camillo / Renan |
| [190](#decisão-190) | Windows usa a mesma arte do IGDB que o celular | **Aprovada; no código (PR #118), não homologada no Windows** | Refina 118, 159 e 177 só quanto à arte no Windows | Luiz |
| [191](#decisão-191) | Redesenho do Windows aprovado: mesma navegação, veredito e catálogo do celular | **Aprovada; no código (PR #118), não homologada no Windows** | Refina 118, 141 e 142; segue 190 | Luiz |
| [192](#decisão-192) | Windows no cabo pode usar até 300 MB no teste completo, como no Wi-Fi | **Aprovada; no código (PR #118), não homologada no Windows** | Completa 184 a 186 no Windows | Luiz |
| [193](#decisão-193) | Windows não leva jogos dentro do app: só o que vem da base pela API, como iOS e Android | **Aprovada; no código (PR #118), não homologada no Windows** | Estende a 177 ao Windows | Luiz |
| [194](#decisão-194) | Protótipo Compose Desktop do Windows aposentado; fica o WinUI | **Aprovada; no código (PR #118), não homologada no Windows** | Substitui o que as 114 a 116 mantinham para o Compose | Luiz |
| [195](#decisão-195) | Telemetria do Windows nasce ligada; só a pessoa desliga, em Ajustes | **Aprovada; no código (PR #118), não homologada no Windows** | Confirma a 116 para o WinUI | Luiz |
| [196](#decisão-196) | Login opcional com Google no site | **Aprovada; publicada no site** | Refina o “sem conta” do site; apps e telemetria não mudam | Luiz |
| [197](#decisão-197) | Resposta local do Wi-Fi consulta `localhost` | **Aprovada; falta prova em aparelho** | Corrige a sonda DNS das Decisões 69 e 168 em iOS e Android | Luiz |
| [198](#decisão-198) | Telemetria 2.2: correlação por tentativa, origem, região e compartilhamento | **No código, pendente de DebugView** | Refina a 182 | Luiz |



---

## Histórico Cronológico Detalhado

### Decisão 08
- **Título:** Início pelo piloto vertical de Quick Check (Fortnite · Brasil · iPhone).
- **Status Atual:** **Superada** pelas Decisões 43 e 50.
> [!NOTE]
> O conceito inicial de ter um "Quick Check" (teste rápido sem estresse de carga) foi superado na Decisão 43 (onde toda medição passou a ser unificada com carga) e na Decisão 50 (reposicionamento focado em *Ready for Ranked*).

### Decisão 09
- **Título:** Contrato de rede do piloto (UDP AWS GameLift `sa-east-1`).
- **Status Atual:** **Superada em parte** pelas Decisões 28, 29 e 37.
> [!NOTE]
> A rota de São Paulo (`sa-east-1`) permanece como rota de referência para o Brasil, mas a arquitetura de rede foi expandida para incluir Azure PlayFab, Valve A2S_INFO e múltiplos servidores globais.

### Decisão 10
- **Título:** Experiência do piloto Quick Check e anel de score de 160pt.
- **Status Atual:** **Superada** pelas Decisões 50, 51 e 56.
> [!NOTE]
> O anel de score numérico (0–100) como elemento visual primário foi superado: na iniciativa Dark Competitive UI, a manchete de maior hierarquia visual é o **Veredito Semântico Direto** (`● PRONTO PARA RANKED`, `▲ EU EVITARIA RANKED AGORA`), e o score numérico ficou subordinado a "Entender resultado / Detalhes".

### Decisão 11
- **Título:** Detalhes do resultado e Histórico local.
- **Status Atual:** **Vigente.**
- **Resumo:** Histórico persistido localmente via SwiftData através de snapshots imutáveis de medição, sem sincronização com servidor e com retenção transparente.

### Decisão 12
- **Título:** Deep Check do piloto e Cloudflare Worker `/v1/load`.
- **Status Atual:** **Vigente.**
- **Resumo:** Autorização de um único Cloudflare Worker gratuito (`nolaggy-deep-check`) para simular estresse de carga via endpoint `GET /v1/load`, assegurando custo operacional zero.

### Decisão 13
- **Título:** Parecer de design para Deep Check, Histórico e Detalhes.
- **Status Atual:** **Superada** pela Decisão 51 (Dark Competitive UI).
> [!NOTE]
> As diretrizes visuais iniciais com cartões soltos e gradientes suaves foram substituídas pelos painéis de 1px com visual escuro competitivo.

### Decisão 14
- **Título:** Catálogo remoto assinado em Debug (Ed25519, `/v1/catalog.json`).
- **Status Atual:** **Superada pela Decisão 99.**
- **Resumo:** A assinatura Ed25519 continua obrigatória, mas o catálogo não é mais entregue pelo Cloudflare Worker: o mesmo envelope assinado acompanha os builds iOS e Android.

### Decisão 15
- **Título:** Contrato de artes licenciadas para capas do catálogo.
- **Status Atual:** **Substituída** pela Decisão 18 e 44.
> [!WARNING]
> Substituída e proibida. Jogos no catálogo não utilizam capas, logos oficiais ou artes de terceiros por motivos de propriedade intelectual e custo. A identidade visual adotada é estritamente neutra.

### Decisão 16
- **Título:** Seleção regional automática BR/EUA (`regional-selection-1`).
- **Status Atual:** **Vigente.**
- **Resumo:** Algoritmo determinístico para detecção da região do jogador com base em beacons UDP em São Paulo e Virgínia.

### Decisão 17
- **Título:** Navegação e Configurações da V1.
- **Status Atual:** **Superada** pelas Decisões 24 e 51.
> [!NOTE]
> A navegação inicial baseada em telas sequenciais (Home ⇄ Configurações ⇄ Histórico) foi substituída pela TabView de 2 abas (`Início | Jogos`), com Histórico e Ajustes acessados contextualmente.

### Decisão 18
- **Título:** Identidade visual neutra dos jogos.
- **Status Atual:** **Vigente** (substitui Decisão 15).
- **Resumo:** Miniaturas neutras oficiais do LagCheck com tipografia de destaque para o nome do jogo, garantindo segurança jurídica total.

### Decisões 19 e 20
- **Título:** Exploração de taxonomia do SignallQ e revisão de produto/nome.
- **Status Atual:** **Descartadas (Rascunhos exploratórios).**
> [!NOTE]
> Conversas puramente conceituais que não geraram código. Decidiu-se manter o LagCheck como produto 100% autônomo, sem copiar termos residenciais do SignallQ.

### Decisão 21
- **Título:** Nova direção visual, simples e leve.
- **Status Atual:** **Superada** pelas Decisões 24 e 51.
> [!NOTE]
> Substituída em definitivo pelo Design System Dark Competitive UI.

### Decisão 22
- **Título:** Nova jornada com lista nativa e Quick Check em background.
- **Status Atual:** **Superada** pelas Decisões 43 e 50.
> [!NOTE]
> Checagens automáticas em background foram descartadas em favor da medição sob demanda com estresse sob carga para integridade dos dados observados.

### Decisão 23
- **Título:** Dicas de conexão com Gemini pós Deep Check.
- **Status Atual:** **Suspensa por conflito, conforme Decisão 101.**
- **Resumo:** O fonte ainda contém cliente direto do Gemini, mas isso não é compatível com a restrição vigente de não acrescentar SDK ou infraestrutura externa sem autorização explícita. Não é evidência de serviço autorizado, funcional ou distribuído.

### Decisão 24
- **Título:** Adoção do Design System Apple Games Editorial Hub.
- **Status Atual:** **Superada** pelas Decisões 50, 51 e 53.
> [!NOTE]
> O modelo de 4 abas, estilo editorial com "card soup" e fontes arredondadas (SF Rounded) foi totalmente superado pela **Dark Competitive UI** (2 abas, fundo `#0B0D10`, bordas de 1px e tipografia angular de performance).

### Decisão 25
- **Título:** Adoção da marca LagCheck e Pulse Gauge Coral Solar.
- **Status Atual:** **Vigente em Marca / Superada em Símbolo** (pela Decisão 52).
> [!NOTE]
> **Registro histórico. Para a marca atual, consulte as Decisões 162 e 164.** A marca oficial **LagCheck** (com `lagcheck` minúsculo na wordmark) e o acento Coral Solar (`#FF5A36`) são plenamente vigentes. O símbolo visual original ("Pulse Gauge") foi superado pelo "Dual-Node Vector" na Decisão 52.

### Decisões 26 a 33
- **Títulos:** Teto de consoles (26), Diagnóstico Wi-Fi 2.4/5GHz (27), Servidores globais GameLift (28), Infra a custo zero (29), Status consoles PSN/Xbox (30), Catálogo sem alucinação (31), Topologia STUN RFC 5389 (32) e Internacionalização multi-idiomas (33).
- **Status Atual:** **Todas Vigentes.**
- **Resumo:** Pilares técnicos do motor determinístico, cobertura de protocolos de rede e garantia irrestrita de custo recorrente zero.

### Decisão 34
- **Título:** Trilha Viva de Medição (`MeasurementLiveTrail`).
- **Status Atual:** **Vigente.**
- **Resumo:** Visualização em tempo real do tráfego UDP nos 3 nós: iPhone ⇄ Gateway ⇄ Servidor do Jogo.

### Decisão 35
- **Título:** Tela de Resultado HIG com Hero Editorial e Atestado de Rota.
- **Status Atual:** **Superada em parte / Refinada** pela Decisão 51/56.
> [!NOTE]
> O conceito de atestado de rota foi mantido, mas o layout foi refinado na Dark Competitive UI para dar protagonismo absoluto ao veredito da partida.

### Decisão 36
- **Título:** Check Completo em Wi-Fi e rede móvel com consentimento.
- **Status Atual:** **Vigente.**
- **Resumo:** Medição em redes celulares mediante consentimento explícito e cancelamento imediato em caso de troca de rede.

### Decisões 37 a 40
- **Títulos:** Rotas próprias, catálogo v3 e assinatura criptográfica Ed25519.
- **Status Atual:** **Todas Vigentes.**
- **Resumo:** Mecanismos de governança e segurança de rotas de rede sem intervenção de backend pago.

### Decisão 41
- **Título:** Separação entre vínculo externo e rede observada no iPhone.
- **Status Atual:** **Vigente.**
- **Resumo:** O app mede estritamente o ambiente observado no hardware do iPhone, sem deduções especulativas sobre cabos de consoles ou PCs externos.

### Decisão 42
- **Título:** Home orientada por estado da conexão e ação primária.
- **Status Atual:** **Vigente (Refinada pela Decisão 56).**
- **Resumo:** Ação direta de medição adaptável à conectividade observada.

### Decisão 43
- **Título:** Jornada única de Deep Check.
- **Status Atual:** **Vigente.**
- **Resumo:** Supera a divisão anterior de Quick Check; todo teste executa ciclo completo de repouso e carga.

### Decisão 44
- **Título:** Identidade visual de capas geradas do catálogo.
- **Status Atual:** **Vigente.**
- **Resumo:** Estilo visual padronizado e autoral para capas da biblioteca de jogos.

### Decisão 45 e 46
- **Títulos:** Exceção Gemini Release 1.0.0 e Reconciliação com consentimento móvel.
- **Status Atual:** **Decisão 45 suspensa por conflito; Decisão 46 vigente.** A suspensão da exceção Gemini segue a Decisão 101 e não altera o consentimento móvel.
- **Resumo:** O caminho Gemini permanece no fonte como implementação legada, sem autorização atual para chave, tráfego, distribuição ou serviço externo. A garantia de operação graciosa e o respeito ao tráfego da pessoa seguem vigentes.

### Decisão 47
- **Título:** Progressão visual com Pulse Gauge Coral Solar.
- **Status Atual:** **Superada** pela Decisão 52.
> [!NOTE]
> Animações e referências baseadas no formato Pulse Gauge foram ajustadas para o símbolo Dual-Node Vector.

### Decisão 48 e 49
- **Títulos:** Carregamento com IA e Medição Geral de Jogos.
- **Status Atual:** **Vigentes.**
- **Resumo:** Suporte a partidas de qualquer jogo e micro-interações de espera agradáveis.

### Decisão 50
- **Título:** Reposicionamento MVP — Ready for Ranked.
- **Status Atual:** **Vigente (Fundação Atual do Produto).**
- **Resumo:**
  1. Jornada direta: `Home → Jogo → Check → Veredito`;
  2. Contrato semântico `GameReadinessVerdict` (`.ready`, `.caution`, `.notReady`, `.inconclusive`);
  3. Integridade diagnóstica inegociável: proibição de presumir gateway `.1`, sem notas inventadas e descarte estrito quando amostras forem insuficientes;
  4. Telemetria anônima enxuta em `POST /v1/telemetry` para validação de retenção sem PII/IP.

### Decisão 51
- **Título:** Direção Visual Dark Competitive UI e Iniciativa Unificada.
- **Status Atual:** **Vigente (Direção Visual Vigente).**
- **Resumo:** Design system escuro de alta performance: fundo `#0B0D10`, superfícies grafite `#15181E`, painéis com borda de 1px, sem "card soup", 2 abas (`Início | Jogos`), telemetria viva compacta e Coral Solar `#FF5A36` de ação exclusiva.

### Decisão 52
- **Título:** Marca: Dual-Node Vector e Wordmark Kinetic Speed Slant.
- **Status Atual:** **Vigente (Identidade Visual Vigente).**
- **Resumo:** Substitui definitivamente o Pulse Gauge. Símbolo com dois nós em vetor de velocidade, transmitindo a conexão de baixa latência e precisão competitiva.

### Decisão 53
- **Título:** Tipografia Híbrida de Performance.
- **Status Atual:** **Vigente (Tipografia Vigente).**
- **Resumo:** Elimina qualquer traço arredondado (SF Rounded). Display pesado angular para títulos e números monoespaçados estilo cockpit para todas as métricas numéricas.

### Decisão 54
- **Título:** Pílula de telemetria local ao vivo na Home (`LiveNetworkSignalCapsule`).
- **Status Atual:** **Vigente.**
- **Resumo:** Micro-cockpit no topo da Home exibindo latência instantânea, jitter local e tecnologia da interface ativa (Wi-Fi 5GHz / 5G).

### Decisão 55
- **Título:** Especificação de Melhorias em Diagnóstico, Métricas e Integridade de Rede.
- **Status Atual:** **Vigente.**
- **Resumo:** Probes de gateway local com resolução correta de ARP/IP, bufferbloat multidimensional, qualidade amostral e descarte determinístico.

### Decisão 56
- **Título:** Jornada direta em 1 toque, Cockpit de Rede e Otimizações de Setup.
- **Status Atual:** **Vigente.**
- **Resumo:** Início com 1 toque no jogo protagonista, modal de dados técnicos profundos e guia de setup físico por plataforma (PC, Console, Mobile).

### Decisão 57
- **Título:** Hero Gauge Pulsante, Meus Favoritos (até 4) e Exportação de PDF.
- **Status Atual:** **Vigente.**
- **Resumo:** Ação central pulsante "Testar Agora", shelf de jogos favoritos fixados e exportação de PDF vetorizado local (`LagCheckPDFExporter`).

### Decisão 58
- **Título:** Detecção de Pacotes Fora de Ordem (RFC 4737) e Modulação `.caution`.
- **Status Atual:** **Vigente.**
- **Resumo:** Algoritmo determinístico no motor UDP para detectar pacotes que chegam fora de ordem. Se taxa > 1%, o veredito modula para `.caution` prevenindo stuttering.

### Decisão 60
- **Título:** Corte do Atalho de Contexto de Rede para o candidato a TestFlight.
- **Status Atual:** **Vigente.**
- **Resumo:** Corte de formulários manuais de contexto no release; medição opera com dados 100% observados pelo iPhone.

### Decisão 61
- **Título:** Website Oficial: Lançamento em Breve no iOS e Captura de Convites.
- **Status Atual:** **Vigente.**
- **Resumo:** Website em `web/` focado na lista de espera do TestFlight para iOS 17+.

### Decisão 62
- **Título:** Reconciliação documental e conformidade estrita com o gate de TestFlight.
- **Status Atual:** **Vigente.**
- **Resumo:** Validação dos checklists pré-TestFlight e congelamento de escopo.

### Decisão 63
- **Título:** Adoção do Workflow e Governança Unificada Buildea (Paralelismo SignallQ).
- **Status Atual:** **Vigente (Governança Vigente).**
- **Resumo:** Unificação da squad Buildea (Marco, Renan, Rian, Iury, Breno, Camillo, Luiz), 5 pistas de execução (Lanes), `.agents/WORKFLOW.md`, `.agents/architecture-plan.md` e consolidação de `docs/DECISOES.md` como documento único.

### Decisão 64
- **Título:** Diretriz "Zero Cara de IA / Gamer Não Lê", Card Viral para Discord, Dogfooding Obrigatório e Skills Operacionais de Ação.
- **Status Atual:** **Vigente (Produto & Processo).**
- **Frentes envolvidas:** Marco (Lead), Luiz (Dono do Produto), Renan (Design), Breno (QA), Rian (iOS), Iury (Rede).
- **Contexto, Problema e Decisão:**
  1. **Princípio "Zero Cara de IA / Gamer Não Lê" (Diretriz Inegociável do Luiz):**
     - O jovem gamer competitivo **NÃO LÊ**. Textões, blocos didáticos, frases polidas de IA, excesso de cartões soltos ("cardlização") e duplas de títulos com subtítulos explicativos estão **estritamente proibidos** na interface.
     - A UI deve ser visual, direta, limpa e com estética de cockpit/telemetria esportiva. Bateu o olho, entendeu em 1 segundo.
     - Nenhuma métrica ou aviso técnico entra na tela sem passar pela **"Regra do Discord"**: precisa ser traduzível para uma frase curta que o jogador falaria para os amigos na call ("Meu boneco tá sendo puxado pra trás", "Minha rota tá lisa").
  2. **Loop de Retenção e Compartilhamento Viral ("Atestado pro Discord"):**
     - Criação de componente de compartilhamento em 1 toque gerando card visual Dark Competitive UI com o veredito da rota (`● PRONTO PARA RANKED` / `▲ EU EVITARIA`) e o ping do jogo, otimizado para envio no Discord, WhatsApp e Stories.
  3. **Dogfooding Obrigatório e Redução de Atrito de Tempo:**
     - Todos os membros da squad devem rodar o build no iPhone físico antes de suas partidas reais diárias.
     - O Breno audita ativamente a percepção de tempo: o teste precisa ser rápido o bastante para não frustrar o jogador que já está no lobby esperando a fila puxar.
  4. **Skills Operacionais de Ação:**
     - Criação de skills procedimentais de ação direta (`testflight-gate` e `competitive-benchmark`), separando claramente manuais de personas de checklists executáveis.

### Decisão 65
- **Título:** Validação Científica Completa (12s, 3 Fases), Fallback de Jogo Não Listado, Cockpit Expandido e Blindagem Anti-Glitches Visuais.
- **Status Atual:** **Vigente (Execução Total).**
- **Frentes envolvidas:** Marco (Lead), Luiz (Dono do Produto), Renan (Design), Rian (iOS), Iury (Rede), Breno (QA), Camillo (Arquiteto).
- **Contexto, Problema e Decisão:**
  1. **Validação Matemática Real (Baseada no `lagcheck-deep-research-report.md`):**
     - Em conformidade com a determinação explícita do Luiz (*"Se tiver que demorar pra uma medição correta, eu prefiro a correta"*), o ciclo de teste é fixado em **10 a 12 segundos** para atender rigorosamente à física de rede.
     - **Fase 1 (0 a 4s - Baseline de Repouso):** Disparo de 30 a 40 datagramas UDP de 500-1200 bytes nos servidores oficiais do jogo. Cálculo de P50 e desvio padrão de Jitter sem ruído.
     - **Fase 2 (4 a 9s - Estresse de Bufferbloat sob Carga):** Carga contínua via Cloudflare Worker (`/v1/load`) para saturar a fila do roteador, acompanhada de feedback háptico no iPhone e exibição da variação de ping em tempo real.
     - **Fase 3 (9 a 11s - Auditoria de Integridade e Topologia):** Detecção determinística de pacotes fora de ordem (RFC 4737) e verificação de NAT/CGNAT (STUN RFC 5389).
     - **Segundo 12:** Veredito afirmativo `GameReadinessVerdict` cravado.
  2. **Tratamento de Jogos Não Listados (Fallback Universal):**
     - Toda busca sem correspondência exata gera com 1 toque a opção *"Medir Rota Geral para [Nome digitado]"*.
     - O perfil "Rota Geral Competitiva" fica permanentemente acessível na Home e no topo do Catálogo, testando contra os clusters de jogos mais robustos do país (AWS SP / Azure SP).
  3. **Arquitetura de Telas 360 Graus:**
     - Navegação estruturada em 2 abas (`Início | Jogos`), com acesso contextual a Histórico (topo direito) e Ajustes (topo esquerdo).
     - Painel técnico "Dados da Rede" acessível sob demanda no rodapé do resultado, sem poluir a visão do usuário comum.
  4. **Blindagem Anti-Glitches Visuais (Diretriz Inegociável do Luiz):**
     - **Zero telas sambando:** Uso de `ViewThatFits` e paddings de safe area responsivos de iPhone SE a Pro Max.
     - **Zero botões sobrepostos:** Hierarquia de camadas (Z-Index) e espaçamento de TabBar auditados.
     - **Zero contraste fraco:** Conformidade estrita WCAG AAA na Dark Competitive UI (fundo `#0B0D10`, cards `#15181E`, texto `#F4F5F7`, acento `#FF5A36`).
     - **Zero texto de IA:** Frases secas, objetivas e funcionais.

### Decisão 66
- **Título:** Adoção Integral do Design System LagCheck Canônico (Roxo Gamer Primário, Coral Solar para Atenção/Destrutivo, 3 Pilhas Tipográficas e Escala Geométrica Canônica).
- **Status Atual:** **Vigente (Design System Canônico).**
- **Frentes envolvidas:** Renan (Design), Rian (iOS), Marco (Lead), Luiz (Dono do Produto), Breno (QA).
- **Contexto, Problema e Decisão:**
  1. **Migração para o Design System LagCheck Canônico:**
     - Substituição integral de todos os tokens e componentes pelo sistema canônico localizado em Open Design (`e9c0abe1-0267-461b-8ee3-08ed90d3b70a`).
  2. **Papéis Estritos de Cor:**
     - **Roxo Gamer (`#7C3AED` / `oklch(0.585 0.214 299)`):** Cor primária de ação (`accentPrimary`), foco (`borderFocus`), seleção de plataforma/jogos, progresso de medição e links (`textLink`).
     - **Coral Solar (`#FF5A36` / `oklch(0.684 0.196 35)`):** Estritamente reservado para atenção, indicação de risco de lag, erros ou ações destrutivas (ex.: apagar histórico). Proibido usar Coral Solar para botões de ação ordinários ou seleções.
     - **Superfícies Escuras:** Fundo profundo (`#0B0D10`), superfícies (`#15181E`), painéis (`#1E232B`), bordas finas de 1px (`#262D38`).
  3. **3 Pilhas Tipográficas Fundamentais:**
     - **Display (`ui-rounded`, heavy/bold):** Manchetes de veredito (`NLTypography.verdictHeadline`), nomes de jogos e títulos hero.
     - **Corpo (`-apple-system`):** Textos descritivos, notas de contexto e botões de ação (`NLTypography.ctaButton`, 16pt heavy).
     - **Técnica (`ui-monospace`):** Leituras numéricas de latência, jitter, perda e evidências de rede (`NLTypography.metricsNumber`).
  4. **Escala Geométrica e Botão de Ação Primária:**
     - Raios padronizados: 8px (mídia/capas), 13px (cards/inputs/containers), 17px (botão/CTA), 26px (sheet/hero modal) e 999px (pills/chips).
     - Botão primário (`PrimaryButton`): Altura de 58px (`NLSizing.primaryButtonHeight`), largura mínima de 220px, raio de 17px e sombra de ação Roxo Gamer (`shadow.action`).
     - Apenas um CTA primário por viewport para a mesma ação.
  5. **Ativos Oficiais:**
     - Wordmark oficial: `wordmark-primary.svg` com símbolo e "Check" em Roxo Gamer, e "Lag" em branco.
     - Ícone do aplicativo: fonte `app-icon-source.svg` com gradiente roxo gamer (`#5B21B6` -> `#7C3AED` -> `#A78BFA`).

### Decisão 67
- **Título:** Expansão Multiplataforma: Especificação Técnica e Rascunho Arquitetural do LagCheck para Android com Telemetria Avançada de Rádio.
- **Status Atual:** **Vigente (Expansão Android).**
- **Frentes envolvidas:** Marco (Product Lead), Luiz (Dono do Produto), Camillo (Arquiteto Sistêmico), Iury (Engenheiro de Redes), Renan (Design System).
- **Contexto, Problema e Decisão:**
  1. **Abertura da Trilha Android:**
     - Autorizada pelo dono do produto (Luiz) a preparação da infraestrutura do repositório e elaboração da arquitetura técnica para suportar o LagCheck no ecossistema Android nativo (Kotlin / Jetpack Compose).
  2. **Diferencial Competitivo — Telemetria de Rádio Sem Sandbox Fechado:**
     - O Android expõe dados de hardware e rádio que a Apple bloqueia no iOS (`WifiInfo.getFrequency()`, `getRssi()`, `getTxLinkSpeedMbps()`, `getWifiStandard()`, `LinkProperties.getRoutes()`).
     - O LagCheck Android usará essas métricas para identificar instantaneamente se o jogador está conectado em Wi-Fi 2.4 GHz vs 5 GHz vs 6 GHz, o nível de sinal real em dBm, queda de velocidade PHY e perda física de pacotes no ar vs rota externa.
     - Cumpre a **Decisão 50 (Integridade Diagnóstica)** com dados empíricos de hardware e a **Decisão 64 (Regra do Discord)** com badges rápidas de telemetria sem textão explicativo.
  3. **Preservação de Custo Operacional Zero:**
     - O app Android consumirá os mesmos contratos e endpoints do Cloudflare Worker já existente (`nolaggy-deep-check`): `GET /v1/catalog.json` (assinado Ed25519), `GET /v1/load` (bufferbloat) e `POST /v1/telemetry` (retenção anônima). Zero custo adicional de backend ou serviços pagos.
  4. **Estrutura Modular e Paridade de Domínio:**
     - Repositório preparado com módulo Android limpo sob `android/`: `:core:domain` (puro Kotlin, port direto de `NolaggyDomain` com os mesmos vetores determinísticos), `:core:network` (STUN RFC 5389, RFC 4737 e bufferbloat), `:core:telemetry-radio` (APIs nativas de rede/rádio Android) e `:ui` (Dark Competitive UI com Roxo Gamer `#7C3AED` e tokens canônicos em Compose).
  5. **Política de Permissões e Degradação Graciosa:**
     - Se o usuário conceder permissões de rádio (`NEARBY_WIFI_DEVICES`), o app ativa a telemetria detalhada de rádio. Se negar, o teste de ping/jitter/loss UDP para os servidores de jogo ocorre normalmente com máxima privacidade.

### Decisão 68
- **Título:** Port iOS → Android com paridade de regras: readiness-v2.0, catálogo v3 assinado e beacons de jogo.
- **Status Atual:** **Vigente (Execução).** Refina a Decisão 67 e **substitui** a linha "somente iPhone / Android fora do escopo" do `AGENTS.md`.
- **Frentes envolvidas:** Marco, Luiz (autorizou "port completo, fim a fim"), Camillo, Iury, Rian (revisão de contrato), Breno (homologação).
- **Contexto e Problema:**
  1. O módulo Android da Decisão 67 era um protótipo: thresholds fixos, medição contra STUN do Google, catálogo hardcoded, fase de carga simulada partindo um único fluxo de probes e telemetria do Worker sem uso. Um mesmo jogador podia receber veredito diferente no iOS e no Android.
  2. As artes de jogo no Android (`res/drawable/game_*.jpg`) foram verificadas por SHA-256 contra `worker/catalog/artwork-manifest.json` (política `lagcheck-editorial-original-only`, status `approved`). Estão em conformidade com as Decisões 18/44.
- **Decisão:**
  1. O código Swift em `Sources/NolaggyDomain` e o catálogo v3 assinado são a fonte de verdade. O Kotlin é port 1:1 de `QualityEvaluator`, `SampleQualityEvaluator`, `SpikePatternEvaluator`, `DeepCheckEvaluator` (carga v2), `ResultInterpreter` e `GameReadinessEvaluator` (readiness-v2.0). Mantêm-se as versões de regra (`pilot-2026.09.08.1`, `mobile-realtime-2026.09.08.1`, `casual-realtime-2026.09.08.1`, `readiness-v2.0`, `spike-pattern-v1`, `sample-quality-v1`, `deep-load-impact-v2`).
  2. A medição usa os destinos do catálogo (`gameLiftPing`, `playFabQoS`, `steamA2S`), 30 probes a cada 500 ms, janela de fechamento de 17 s e resposta válida somente com correlação integral. STUN deixa de ser destino de medição.
  3. Repouso e carga são duas séries independentes. O veredito avalia o repouso e penaliza a degradação sob carga.
  4. O catálogo v3 é verificado com Ed25519 em Kotlin puro (sem SDK novo), com base embarcada e atualização diária.
  5. O contexto `iphone` do catálogo é usado como contexto de celular no Android até o catálogo ganhar `android` (exige nova assinatura do dono da chave).
  6. **Fase 2 (implementada):** banda Wi-Fi, qualidade de voz, NAT/STUN (CGNAT e NAT duplo), probe de gateway por DNS/UDP, recomendações por evidência e EN/ES na interface. Regras de segurança diagnóstica:
     - A frequência real do rádio (`WifiInfo.getFrequency()`) é a única evidência que confirma banda 2.4 ou 5/6 GHz. SSID, RTT e jitter nunca afirmam frequência (Decisão 50).
     - O probe de gateway mede e exibe (Cockpit, voz). **Superado pela Decisão 69:** ele agora também entra no veredito e nas recomendações.
     - Recomendação que atribui a causa à rota ou à operadora só sai com o primeiro salto comprovadamente limpo.
     - NAT só é medido em jogo P2P ou híbrido. IPs são guardados só mascarados.
     **Não implementado:** Connection Booster (chama a API do Gemini com chave embutida no binário: fere o custo recorrente zero e expõe segredo; só com nova decisão do dono do produto). PlatformHealth, favoritos e relatório em PDF foram cortados por escopo e entregues na Decisão 69.
  7. Custo recorrente zero preservado. Nenhum endpoint novo no Worker.
- **Critérios de validação e aceite:** ver `.agents/architecture-plan.md` §7.4. Estados reportados separadamente: documentado, implementado, testes JVM verdes, compilado, validado em aparelho.

### Decisão 69
- **Título:** Android: gateway no veredito, status de redes de console, favoritos e relatório em PDF.
- **Status Atual:** **Vigente (Execução).** Refina o item 6 da Decisão 68.
- **Frentes envolvidas:** Marco, Luiz (autorizou), Iury (regra de veredito), Rian (contrato), Breno (homologação em aparelho).
- **Contexto e Problema:** Na Fase 2 (Decisão 68) o gateway ficou fora do veredito e três itens foram cortados por escopo, sem decisão de produto. O Luiz pediu os três e a ligação do gateway.
- **Decisão:**
  1. **Gateway no veredito.** `LocalDiagnostics.gatewayInfluencesVerdict` passa a `true`. Risco aceito pelo dono do produto: o RTT vem de uma consulta DNS (RD=1) que o roteador pode encaminhar para fora e inflar o tempo, então um roteador lento a DNS pode rebaixar o veredito e disparar a recomendação "aproxime-se do roteador" sem que o Wi-Fi seja a causa. Mitigações mantidas: sem resposta continua `Unobservable` e nunca acusa o Wi-Fi; recomendação de rota ou operadora só com primeiro salto limpo (Decisão 50). **Divergência conhecida:** o iOS não usa o gateway no veredito, então o mesmo jogador, na mesma rede, pode ver veredito diferente entre iOS e Android. Pendente: validar em aparelhos e roteadores diferentes (Breno) e revisão de Iury; se o desvio aparecer, reverter é uma linha (default do flag).
  2. **Status das redes de console (PlatformHealth).** Port da Decisão 30: PSN, Xbox Live e Nintendo, consultados direto nos endpoints públicos das fabricantes (sem Worker, sem identificação, cache de 10 min, timeout de 3 s). Falha de rede, HTTP diferente de 200 ou formato inesperado = `Unknown`: o app não mostra nada, nunca inventa queda nem "operacional". Só avisa com problema reportado, na Home, com símbolo e selo (não depende só de cor). Celular e PC não consultam. **Não verificado:** os três endpoints não puderam ser acessados no ambiente de desenvolvimento; os parsers foram testados só com payloads copiados dos testes do iOS. Se um formato mudou, o efeito é o aviso não aparecer.
  3. **Favoritos.** Local, no aparelho, sem sincronização. Estrela em cada jogo; seção "FAVORITOS" no topo da lista. Ids que saem do catálogo são ignorados.
  4. **Relatório em PDF.** Geração local com `PdfDocument` do Android (A4, sem biblioteca, sem rede), compartilhado como `application/pdf`. O conteúdo vem de `RouteReport` (domínio): só o observado, campo sem leitura sai como "—", rodapé afirma que é estimativa da rota e não o ping real do jogo.
  5. Custo recorrente zero preservado. Nenhum endpoint novo no Worker, nenhum SDK novo.
- **Não implementado (continua dependendo de decisão):** Connection Booster.
- **Critérios de validação e aceite:** testes JVM (parsers, cache e fail-open do status; `RouteReport`; `FavoriteGames`; gateway ligado e desligado no orquestrador); varredura de tradução EN/ES. Estados: implementado e testado na JVM; type-check do app; **sem build AGP e sem aparelho**. O PDF nunca foi gerado de fato (`PdfDocument` só roda no Android).

---

### Decisão 70
- **Data:** 3 de outubro de 2026.
- **Título:** Inclusão de Dead by Daylight, For Honor, Borderlands 3 e New World: Aeternum.
- **Status Atual:** **Superada em escopo pela Decisão 89.** Os quatro jogos fazem parte do envelope local assinado de 48 jogos; build distribuído, aparelho e publicação continuam etapas separadas e pendentes.
- **Frentes envolvidas:** Luiz (solicitação explícita), Marco (escopo), design, catálogo iOS/Android.
- **Decisão:** Acrescentar os quatro jogos ao catálogo, com artes geradas originais semelhantes às existentes e inspiradas no gênero de cada jogo, sem copiar capas, logos ou personagens oficiais. Amplia a autorização da Decisão 44 apenas para estas quatro artes.
- **Plataformas:** Dead by Daylight e Borderlands 3: PC, PlayStation, Xbox, Nintendo; For Honor e New World: Aeternum: PC, PlayStation, Xbox. Não incluir versões mobile.
- **Medição:** Usar o contrato existente, perfil `CASUAL_REALTIME` e referência regional AWS São Paulo. Rota própria continua pendente. Nenhuma alteração de score, thresholds, versão de regra ou promessa de ping real. Uso de AWS pelo publisher não comprova equivalência da rota de partida.
- **Limites:** Nenhum deploy, upload, publicação, alteração de chaves ou endpoint. `catalog-v3.candidate.json` é o payload não assinado para revisão/assinatura externa. O envelope assinado vigente e os catálogos embarcados permanecem intactos; a apresentação Android dos novos jogos fica em `pendingExpansion` até ativação conjunta com o envelope novo.
- **Aceite:** Candidato com 26 IDs únicos, plataformas corretas, arte com SHA-256 e dimensões verificadas, cópias locais idênticas entre plataformas. Antes de ativar: assinatura Ed25519 com a chave vigente, atualização coordenada dos envelopes iOS/Android/Worker e prateleira Android, testes de resolução e QA visual em aparelhos.
- **Fontes de plataformas:** [Dead by Daylight](https://support.deadbydaylight.com/hc/en-us/articles/360047727671-Which-platforms-are-included-in-cross-play), [For Honor](https://www.ubisoft.com/en-us/company/about-us/our-brands/for-honor), [Borderlands](https://borderlands.2k.com/es-MX/buy/), [New World](https://www.newworld.com/en-us/game/faq).

### Decisão 71
- **Data:** 3 de outubro de 2026.
- **Título:** Catálogo e artes atualizados remotamente em iOS e Android.
- **Status Atual:** **Superada em parte pela Decisão 99.** O catálogo remoto, cache e atualização sem build não são mais o estado do código; o envelope assinado agora acompanha os dois clientes. O carregamento de arte remota ainda existe no fonte e permanece sujeito à política editorial das Decisões 18 e 44. Prova física e distribuição seguem pendentes.
- **Frentes envolvidas:** Marco, Camillo (plano e segunda opinião), implementação iOS/Android.
- **Decisão:** Luiz autorizou baixar catálogo e artes pelo Cloudflare. Preservar assinatura Ed25519 do catálogo e dispensar comparação do hash dos bytes das imagens. Refina Decisões 37/40/70 e o pipeline de assets da especificação técnica: SHA no schema 3 permanece para compatibilidade, sem impedir exibição quando os bytes diferirem. Não rotacionar chave.
- **Comportamento:** Catálogo validado determina descoberta e plataformas; novos jogos aparecem após publicação de envelope válido sem novas builds. Artes remotas com cache local e fallback empacotado/neutro. Uma build inicial é necessária em cada plataforma.
- **Limites:** Sem alteração de medição ou SDK, sem endpoint novo; downloads de arte não devem competir com Check. Preparação local não é assinatura, publicação, instalação nem prova em aparelho.
- **Aceite:** Testes de catálogo/cache e mapeamento dinâmico; bytes e dimensões limitados, HTTPS e cancelamento; validar compilação e aparelhos conforme ambiente. Expansão de 26 jogos ainda depende de envelope assinado pela chave vigente.

### Decisão 72
- **Data:** 4 de outubro de 2026.
- **Título:** Unificação do Motor de Cálculo e Veredito (Fim das Divergências entre Score, Veredito e Detalhes).
- **Status Atual:** **Vigente (Execução).**
- **Frentes envolvidas:** Marco (Product Lead), Camillo (Principal Engineer / Gate Arquitetural), Iury (Network & Edge Systems), Rian (iOS), Renan (Design System) e Luiz (autorização e diretriz).
- **Contexto e Problema:** Ao realizar um teste de conexão, a tela principal de resultado exibiu o veredito semântico `▲ CONDIÇÕES INSTÁVEIS` (Âmbar). Porém, ao abrir a folha secundária de "Entender conexão / Detalhes técnicos", a tela exibia `● MUITO BOM` (Verde), nota `88` e telemetria aparentemente estável. O diagnóstico revelou a existência de avaliadores paralelos no domínio: `QualityEvaluator` calculava o score (88) e a classe (`.great`) olhando apenas para o repouso; `GameReadinessEvaluator` rebaixava o veredito para `caution` ao detectar impacto sob carga (bufferbloat) ou dispersão de cauda, mas não recalculava nem limitava o score numérico; e `TechnicalDetailsView` consumia `result.restResult.resultClass` isolado. Essa discrepância destruía a percepção de confiabilidade do app.
- **Decisão:**
  1. **Motor Único de Domínio:** O `GameReadinessEvaluator` passa a ser o único avaliador canônico do teste, unificando o cálculo de veredito, score numérico integrado, estabilidade e achados em uma única passada determinística.
  2. **Acoplamento Matemático (Guardrail Estrutural por Veredito):** O score numérico passa a ter tetos rígidos vinculados ao veredito de prontidão:
     - `.ready`: score na faixa **75–100** (Pronto para ranked).
     - `.caution`: score obrigatoriamente limitado a **60–74** (Faixa instável; é matematicamente impossível um resultado instável pontuar 88).
     - `.notReady`: score obrigatoriamente limitado a **0–59** (Evitaria ranked / alto risco).
     - `.inconclusive`: score estritamente `nil` (exibido como `—`, sem notas inventadas).
  3. **Penalização Integrada de Carga:** O impacto sob carga (bufferbloat) reduz diretamente o score numérico e modula o veredito de forma simultânea.
  4. **Consumo 1:1 na Interface:** Extinção do `resultClass` e de classificações paralelas na apresentação. A folha de Detalhes Técnicos (`TechnicalDetailsView`) passa a consumir rigorosamente a mesma `GameReadinessEvaluation`, exibindo o mesmo símbolo, cor, veredito e score coerente.
  5. **Paridade Android:** A mesma regra de teto no score subordinado ao veredito é replicada no módulo `:core:domain` Kotlin.
- **Critérios de validação e aceite:** Testes unitários do domínio comprovando que testes com carga material produzem veredito `.caution` e score no intervalo `60..74`; testes de regressão verdes; ausência de qualquer texto "MUITO BOM" na tela de detalhes quando o veredito for de atenção.

### Decisão 73
- **Data:** 5 de outubro de 2026.
- **Título:** Indicador Visual Tático de Veredito (Substituição de Glifos Unicode por `VerdictIndicatorBadge`).
- **Status Atual:** **Vigente (Design & UI).**
- **Frentes envolvidas:** Marco (Product Lead), Renan (Design System), Rian (iOS), Equipe Android e Luiz (diretriz de refinamento).
- **Contexto e Problema:** Os símbolos geométricos de texto cru (`●`, `▲`, `—`) inseridos diretamente nas strings ou concatenados ao lado das manchetes de veredito davam um aspecto amador e de caracteres Unicode genéricos/antigos. Embora a diferenciação por forma seja um requisito inegociável de acessibilidade (WCAG/HIG para daltonismo), a forma de apresentação devia refletir a sofisticação da **Dark Competitive UI** e o clima de cockpit de telemetria esportiva.
- **Decisão:**
  1. **Substituição de Glifos por Componente Tático:** Fica abolido o uso de caracteres de texto soltos (`●` e `▲`) na apresentação do veredito. Em seu lugar, adota-se o componente nativo `VerdictIndicatorBadge` (SwiftUI e Jetpack Compose).
  2. **Anatomia Visual Cockpit/HUD:**
     - `.ready`: Dot de LED luminoso (12pt) com halo concêntrico sutil de emissão e anel externo em Verde Semântico (`#22C55E`), transmitindo sinal travado e conexão limpa.
     - `.caution`: Micro-badge tático angular / aviso em Âmbar/Laranja (`#F59E0B`), com ícone geométrico de alerta integrado para preservar diferenciação por formato independente de cor.
     - `.notReady`: Micro-badge de corte / atenção em Coral Solar (`#FF5A36`).
     - `.inconclusive`: Indicador tracejado / neutro em Slate (`#64748B`), simbolizando radar sem eco.
  3. **Manchetes Limpas:** O texto da headline (ex: `PRONTO PARA RANKED`, `EU EVITARIA RANKED AGORA`) torna-se tipograficamente puro, sem prefixos de texto misturados à tipografia.
- **Critérios de validação e aceite:** Remoção de strings de texto cru com `●` e `▲` das telas principais (`CheckCompletoResultView`, `TechnicalDetailsView`, `VerdictScreen`); renderização nítida dos novos indicadores; validação de contraste e compilação sem regressões.

### Decisão 74
- **Data:** 6 de outubro de 2026.
- **Título:** Plano de Crescimento, Viralidade Discord e ASO da App Store (Fase 1: P0).
- **Status Atual:** **Vigente (Aprovada).**
- **Frentes envolvidas:** Marco (Product Lead), Renan (Design), Rian (iOS), Iury (Network & Edge Systems), Camillo (Principal Engineer / Gate Arquitetural), Breno (QA & Reliability) e Luiz (aprovação).
- **Contexto e Problema:** Para transformar o LagCheck em um app popular com forte tração orgânica na App Store, o produto precisa se diferenciar radicalmente de utilitários genéricos de banda (Ookla/Fast.com) e de serviços pagos invasivos (ExitLag/NoPing). A squad desenvolveu e o dono do produto aprovou um plano com 9 iniciativas divididas em 3 fases, com início imediato pela Fase 1 (P0).
- **Decisão:**
  1. **Aprovação do Plano de Crescimento:** Fica aprovado o plano estruturado das 9 iniciativas (artefato canônico `plano-implementacao-crescimento-lagcheck.md`).
  2. **Início Imediato da Fase 1 (P0):**
     - **Item 2 (ASO Tático):** Metadados focados em busca de dor do jogador (`LagCheck — Teste de Rede Gamer`, subtítulo `Estabilidade e Rota de Conexão` e keywords de alto volume de intenção de busca).
     - **Item 1 (Card Viral "Squad Pass / Ready Check"):** Componente em `NolaggyDesign` renderizado via `ImageRenderer` nativo (iOS 16+), gerando imagem de cockpit esportivo Dark Competitive para cópia instantânea para a área de transferência (`UIPasteboard`) e envio em 1 toque para Discord, WhatsApp e Stories.
     - **Item 3 (Bufferbloat Score Tático):** Formalização no `NolaggyDomain` do cálculo de impacto sob estresse ($\Delta RTT = RTT_{carga} - RTT_{repouso}$) em notas objetivas de Bufferbloat (Grade A+ a F), sem alterar os guardrails matemáticos da Decisão 72.
  3. **Preservação de Guardrails:** Zero custo operacional recorrente, processamento 100% on-device no iPhone, estrita fidelidade à diretriz "Gamer Não Lê" (Decisão 64) e integridade diagnóstica (Decisão 50).

- **Adendo Técnico e Governança da Fase 1 (Revisão Iury — 06/10/2026):**
  - **Regra e Versão:** A escala de Bufferbloat é formalizada e versionada como `bufferbloat-grade-v1`, implementada com paridade 1:1 em Swift (`NolaggyDomain`) e Kotlin (`:core:domain`).
  - **Tabela Oficial de Limiares ($\Delta RTT$):**
    - **Grade A+:** $\le 2$ ms (Bufferbloat indetectável / excelente).
    - **Grade A:** $\le 5$ ms (Bufferbloat mínimo / ótimo).
    - **Grade B:** $\le 15$ ms (Sob controle / bom).
    - **Grade C:** $\le 35$ ms (Oscilação moderada sob estresse / cautela).
    - **Grade D:** $\le 60$ ms (Degradação perceptível sob carga / risco alto).
    - **Grade F:** $> 60$ ms (Saturação severa da fila).
  - **Conformidade Estrita de ASO:** Nenhuma marca de terceiro (ex: jogos ou provedores) compõe os metadados de submissão na App Store, eliminando qualquer risco de rejeição (Diretriz Apple 2.3.7) ou promessa falsa de ping de servidores específicos.
  - **Exportador do Card:** Mantém desenho determinístico em alta definição (`LagCheckDiscordCardExporter`), com token de cor semântica Coral Solar para D/F (Decisão 66), garantindo cópia instantânea sem custo de GPU.
  - **Compatibilidade de Persistência:** Payload legado decodifica com fallback automático derivando a nota do $\Delta RTT$ observado.
  - **Débito de QA (Breno):** Benchmark formal de tempo de renderização (<200ms) e validação tátil em iPhone físico alocados para o gate de release da Fase 1.

- **Critérios de validação e aceite:**
  - Metadados ASO prontos para submissão;
  - Card esportivo com renderização `< 200ms` sem travamento de UI;
  - Vetores unitários de Bufferbloat verdes em `NolaggyDomainTests`.

### Decisão 75

- **Data:** 6 de outubro de 2026.
- **Título:** Fase 2 (P1) — Retenção & Diferenciação Técnica: Ping Real por Datacenter, Isolador de Causa Raiz e Widgets Interativos iOS 17.
- **Status Atual:** **Vigente (Implementado localmente; validação visual pendente).**
- **Frentes envolvidas:** Marco (Product Lead), Camillo (Principal Engineer / Gate Arquitetural), Iury (Network & Edge Systems), Rian (iOS), Renan (Design System & Dark Competitive UI), Breno (QA & Reliability) e Luiz (aprovação).
- **Contexto e Problema:** Após a aprovação da Fase 1 (Card Viral Discord, ASO e Bufferbloat Score), o LagCheck inicia a **Fase 2 (P1)** focada em diferenciação técnica inatacável e retenção diária pré-jogo. A proposta resolve 3 dores centrais dos jogadores competitivos:
  1. *Onde o ping está sendo medido?* Provar rotas e datacenters reais (AWS GameLift, PlayFab QoS, Valve A2S e status oficial Riot) com total conformidade de termos de serviço, sem promessas não comprovadas de IPs de matchmaking fechado.
  2. *De quem é a culpa pelo lag?* Expor de forma limpa, esportiva e sem rodeios os 3 probes determinísticos (Gateway Local Wi-Fi, Rota da Operadora via Anycast neutro e Status de Plataforma do jogo), cumprindo estritamente a Decisão 50 (proibido acusar provedor ou Wi-Fi sem evidência comprovada).
  3. *Ritual diário pré-game:* Widgets interativos no iOS 17+ (Lock Screen e Home) lendo telemetria real do último snapshot via App Group compartilhado com ação em 1 toque, sem dados fictícios ou estáticos inventados ("Nunca uma nota inventada").
- **Decisão:**
  1. **Ping Real por Datacenter & Rotas Ativas (Item 4):**
     - O catálogo remoto assinado Ed25519 (`v3`) consolida clusters de alta fidelidade para as regiões ativas (ex: `sa-east-1` AWS, Azure PlayFab SP, Valve CS2 SP).
     - Rota própria com A2S ou PlayFab é selecionada quando há autorização e driver compatível no binário; quando não há, o app utiliza a rota de referência regional neutra da AWS e rotula claramente como *"rota de referência na região"* com confiança média, nunca mentindo que é o IP da partida.
  2. **Isolador de Causa Raiz ("De Quem é a Culpa?") (Item 5):**
     - Formalização do modelo imutável de domínio `RootCauseIsolationReport` com paridade 1:1 Swift/Kotlin.
     - **Critérios de Atribuição com Evidência:**
       - *Wi-Fi / Rede Local:* RTT medido até o gateway real da tabela de rotas do sistema $> 15\text{ ms}$ ou perda local de pacotes comprovada. Se o roteador não responde (firewall local), o status é estritamente `unobservable` e o app reporta *"Gateway não observável (sem evidência local)"*, jamais culpando o Wi-Fi.
       - *Operadora / WAN:* Gateway local excelente ($\le 5\text{ ms}$, zero perda), mas rota Anycast externa ou destino com jitter alto, perda ou oscilações severas.
       - *Servidores / Plataforma:* Resposta oficial degradada obtida em consulta direta e sem custo aos CDNs oficiais (PSN, Xbox Live, Nintendo, Riot Status).
       - *Tudo Limpo:* Todos os 3 probes verdes $\rightarrow$ Conexão pronta e liberada para Ranked.
  3. **Widgets Interativos & Lock Screen iOS 17+ (Item 6):**
     - Adição do target de extensão `LagCheckWidget` configurado com App Group `group.com.lagcheck.app`.
     - Compartilhamento seguro do último snapshot de medição (`WidgetTelemetrySnapshot`) gravado em UserDefaults compartilhado após cada medição real concluída.
     - **Regra "Zero Mock / Nunca uma Nota Inventada":** Se o widget não encontrar um snapshot válido no container ou se o snapshot tiver idade superior a 4 horas (expirado do ponto de vista competitivo), ele exibe o estado neutro de radar sem sinal com a mensagem *"Sem check recente"* e convite *"Toque para medir"*.
     - App Intent `RunQuickCheckIntent` para acionamento direto em 1 toque.
  4. **Paridade Multiplataforma (Decisões 67 e 68):**
     - Toda a lógica de classificação de causa raiz e regras de validação é portada para `:core:domain` no Android, mantendo suítes de testes unitários verdes em ambas as plataformas.
- **Critérios de validação e aceite:**
  - Architecture Plan de Camillo aprovado antes de alterar código dos targets;
  - Testes unitários puros no `NolaggyDomainTests` e `:core:domain:test` cobrindo todos os cenários da causa raiz;
  - Widget renderizando estados vazios, válidos e expirados sem dados estáticos inventados;
  - Build limpo e suítes de testes passando no Xcode e Gradle.

### Decisão 76

- **Data:** 7 de outubro de 2026.
- **Título:** Fase 3 (P2) — Ecossistema & Fricção Zero: In-App Events Sazonais, Spotlight Search, Siri Shortcuts e App Clip Instantâneo.
- **Status Atual:** **Vigente (Em implementação).**
- **Frentes envolvidas:** Marco (Product Lead), Camillo (Principal Engineer transversal / Gate Arquitetural), Rian (iOS / App Intents / App Clip), Renan (Product Designer / HIG & Dark Competitive UI), Breno (QA & Reliability) e Luiz (aprovação).
- **Contexto e Problema:**
  Concluídas a Fase 1 (Viralidade Discord, ASO e Bufferbloat Score) e a Fase 2 (Ping por Datacenter, Isolador de Causa Raiz e Widgets iOS 17), o LagCheck avança para a **Fase 3 (P2)** para transformar o app em um elemento onipresente do ecossistema do jogador e eliminar atrito na call do Discord/lobby:
  1. *Descoberta Sazonal & Editorial (Item 7):* Atração de tráfego orgânico na App Store via *In-App Events* sincronizados com os calendários das temporadas de Ranked dos principais jogos competitivos, sem infligir marcas de terceiros e a custo zero.
  2. *Acesso por Voz e Busca Nativa (Item 8):* Permitir que o jogador busque por "ping", "valorant", "lag", "ranked" no CoreSpotlight do iOS e execute comandos por voz na Siri (*"E aí Siri, testar conexão no LagCheck"*), acionando medições específicas ou atalhos para jogos específicos.
  3. *Fricção Zero na Call do Discord (Item 9):* Quando um jogador envia um link de teste na call (`lagcheck.signallq.com/check?game=valorant`), o amigo no iPhone não pode ter o atrito de baixar 30 MB da App Store. O link abre instantaneamente o **App Clip** (`LagCheckClip`), executando o teste de rota real em menos de 2 segundos, com banner nativo para o app completo.
- **Decisão:**
  1. **In-App Events Sazonais (Item 7):**
     - Estruturação do catálogo de eventos sazonais no App Store Connect sincronizados com seasons (ex: *"Nova Season de Ranked"*).
     - Artes autorais LagCheck (Dark Competitive UI), sem logotipos, capas ou personagens de terceiros (`docs/18`).
     - Deeplink canônico universal: `https://lagcheck.signallq.com/check?game={game_id}` mapeado para acionamento direto do jogo no app. Atualizado em 12 de outubro de 2026 por autorização explícita de Luiz; os hosts `lagcheck.app`, `www.lagcheck.app` e `check.lagcheck.app` deixam de ser aceitos como Universal Links.
     - Android declara as mesmas rotas com `android:autoVerify`; a associação do host será publicada somente com o SHA-256 do certificado de assinatura de produção do pacote `com.lagcheck.app` na Play Console.
  2. **CoreSpotlight & Siri Shortcuts (Item 8):**
     - `SpotlightIndexCoordinator` indexa os títulos do catálogo localmente com palavras-chave relevantes (`ping`, `lag`, `ranked`, `rotas`, nome do jogo).
     - Suporte a deep links parametrizados por jogo (`lagcheck://check?game={id}`) e tratamento gracioso quando o jogo não for encontrado (cai na Home).
     - Enriquecimento do `LagCheckShortcutsProvider` com frases adicionais em PT-BR, EN e ES.
  3. **App Clip Instantâneo (`LagCheckClip`) (Item 9):**
     - Criação do target `LagCheckClip` (tipo `app-clip`) vinculado aos módulos `NolaggyDomain`, `NolaggyInfrastructure` e `NolaggyDesign`.
     - Exclusão estrita do SwiftData do App Clip para manter binário ultraleve (< 15 MB descompactado, limite estrito Apple HIG).
     - Tela única e direta: abre, executa o check real UDP do jogo especificado na URL, exibe o veredito semântico e convida a instalar o app completo para histórico e widgets.
     - Suporte a `apple-app-site-association` em `lagcheck.signallq.com`, configurado para o App ID `2Z4T8228GR.com.lagcheck.app.Clip`.
  4. **Paridade & Integridade:**
     - A lógica de interpretação de URLs de jogos e modelos de indexação mantém paridade e regras determinísticas em pure domain.
- **Critérios de validação e aceite:**
  - Architecture Plan de Camillo assinado para o novo target `LagCheckClip` e entitlements de App Clip;
  - Indexação Spotlight funcionando e testes unitários verdes para indexação e parsing de links;
  - Deeplinks de jogos direcionando e acionando o teste correto;
  - Target `LagCheckClip` e `Nolaggy` compilando sem erros no Xcode;
  - Auditoria independente via Claude Code CLI aprovada antes do commit.

### Decisão 77

- **Data:** 7 de outubro de 2026.
- **Título:** Sistema Unificado de Avaliação In-App (Apple StoreKit & Google Play In-App Review) com Gatilho Determinístico de Delight e Paridade Multiplataforma.
- **Status Atual:** **Vigente (Execução).**
- **Frentes envolvidas:** Marco (Product Lead), Camillo (Principal Engineer transversal), Rian (iOS / StoreKit), Renan (Product Designer / HIG & UX), Breno (QA & Reliability) e Luiz (aprovação).
- **Contexto e Problema:**
  A avaliação nas lojas de aplicativos (App Store e Google Play) é peça fundamental para a estratégia de crescimento orgânico e ASO (Decisão 74). No entanto, o jogador competitivo em lobby de jogo tem tolerância zero para interrupções ou pop-ups invasivos. Se um prompt de avaliação for disparado após uma medição com rota instável (`.caution`), rota ruim (`.avoid`) ou falha inconclusiva, o usuário é induzido a registrar uma avaliação negativa de 1 estrela por frustração com sua própria operadora. Além disso, modais apelativos ("Você está gostando do app?") violam a diretriz de design *"Zero Cara de IA / Gamer Não Lê"* (Decisão 64) e as diretrizes oficiais de avaliação da Apple e Google.
- **Decisão:**
  1. **Política de Elegibilidade e Gatilho de Delight (`ReviewPromptPolicy`):**
     - O prompt só pode ser disparado quando o resultado da medição for estritamente **`● PRONTO PARA RANKED` (`.ready` / `READY_FOR_RANKED`)**.
     - É terminantemente proibido disparar ou computar elegibilidade em vereditos `.caution`, `.avoid` ou `.inconclusive`.
     - Exige acúmulo de pelo menos **3 medições completas com veredito positivo** (`.ready`).
     - Intervalo mínimo de cooldown de **90 dias** entre solicitações exibidas.
     - Limite de no máximo **1 solicitação por versão/build** do aplicativo.
  2. **Experiência Visual & Não Interrupção:**
     - Nenhum pre-prompt customizado ("Rate Us" / "Gostou do app?"). O app aciona exclusivamente a caixa de diálogo nativa oficial do sistema operacional.
     - Transição suave com debounce de 1.5s após a conclusão da medição e estabilização dos dados na tela de resultado.
  3. **Paridade Multiplataforma (iOS ⇄ Android):**
     - No iOS: `ReviewPromptPolicy` em `NolaggyDomain` (pure domain) e `ReviewPromptCoordinator` em `NolaggyApplication`, acionando `StoreKit` (`requestReview`) de forma idempotente em `DeepCheckFeatureView` com proteção de ciclo de vida (`scenePhase`). Excluído expressamente do `LagCheckClip` (App Clip).
     - No Android: `ReviewPromptPolicy` em `:core:domain`, `ReviewPromptCoordinator` em `:core:session` e acionador da Google Play In-App Review API (`ReviewManager`) em `:app` com canal de eventos buffered e guarda de contexto de tela (`Screen.Verdict`).
     - Persistência desacoplada dos contadores (`UserDefaults` no iOS, `SharedPreferences` no Android).
  4. **Critérios de Validação e Aceite:**
     - Testes unitários puros no iOS e Android validando os cenários: bloqueio com veredito ruim, bloqueio com menos de 3 checks, liberação no 3º check positivo, e bloqueio por cooldown/versão.
     - Paridade determinística mantida sem regressões nas suítes existentes.


#### Decisão 78

- **Data:** 7 de outubro de 2026.
- **Título:** Ativação de Probes Reais Homologados (Steam A2S & PlayFab QoS), Expansão Multirregional e Transparência de Precisão de Rota (Catálogo v4).
- **Status Atual:** **Em homologação técnica (Aprovada a estratégia pelo Luiz).**
- **Frentes envolvidas:** Marco (Product Lead), Camillo (Principal Engineer transversal / Gate Arquitetural), Iury (Network & Edge Systems Engineer), Rian (iOS / Transport & Catalog), Renan (Product Designer / Cockpit & Transparência), Breno (QA & Reliability) e Luiz (aprovação).
- **Contexto e Problema:**
  Até o Catálogo v3, os 22 jogos estavam configurados para usar a rota de referência regional da AWS GameLift (`gamelift-ping.sa-east-1.api.aws:7770`) em São Paulo, mantendo as rotas dedicadas (`dedicatedServer`) marcadas como `status: "pending"`.
  Embora os motores de protocolo UDP para Steam A2S e PlayFab QoS já estejam codificados no app, nenhum host foi ativado em produção sem comprovação empírica de resposta UDP.
  O dono do produto (Luiz) deliberou a ativação progressiva dos testes com servidores reais onde comprovadamente houver suporte técnico e captura real, com incremento do catálogo e transparência de precisão para o jogador.
- **Decisão:**
  1. **Evolução do Conteúdo do Catálogo (v4):**
     - O catálogo remoto avançará na sua versão de conteúdo (`catalogVersion`) assim que os endpoints forem capturados e validados em bancada de rede por Iury.
     - O **`schemaVersion` permanece estritamente em 3**, garantindo compatibilidade imediata com as regras de decodificação e verificação de integridade já em produção no iOS (`RemoteCatalog.swift`) e Android (`RemoteCatalogVerifier.kt`).
     - Preservação inegociável da assinatura criptográfica Ed25519 e custo operacional recorrente zero (Worker Cloudflare existente).
  2. **Critério Rígido de Integridade Diagnóstica para Destinos (Iury):**
     - Nenhuma rota dedicada será ativada como `status: "active"` sem evidência empírica de tráfego UDP em arquivo PCAP demonstrando resposta `A2S_INFO` válida com o desafio `0x41` tratado (Steam A2S), estruturada no formato estrito de `candidates` com `operatorEvidenceURL` e `expectedIdentity`.
     - Endpoints PlayFab QoS permanecem confinados à bancada exploratória de pesquisa de rede e não entram no `schemaVersion: 3`, evitando quebras de validação nos clientes.
     - Hosts presumidos sem teste real de captura permanecem como `pending`, garantindo que o jogador nunca receba falsa promessa de ping dedicado.
     - A rota de infraestrutura regional AWS GameLift permanece como referência neutra sólida e transparente.
  3. **Expansão Multirregional:**
     - Regiões candidatas: Virgínia (`us-east-1`), Oregon (`us-west-2`) e Frankfurt (`eu-central-1`) permanecem sob validação comparativa de latência antes de inclusão no envelope assinado.
  4. **Transparência de Precisão na UI (Cockpit):**
     - A UI continuará utilizando o `RouteTrailSummaryCard` existente para diferenciar `Servidor de Jogo` vs `Referência Regional`, derivada exclusivamente da rota que efetivamente respondeu, sem badges artificiais redundantes.
- **Critérios de Validação e Aceite:**
  - Architecture Plan documentado por Camillo em `.agents/architecture-plan.md` com plano anterior arquivado;
  - Captura real de pacotes UDP em PCAP e homologação de resposta de cada host por Iury;
  - Geração e assinatura Ed25519 do novo envelope com `schemaVersion: 3` compatível com os clientes;
  - Paridade estrita entre iOS e Android e testes unitários 100% verdes sem regressões no Xcode, Gradle e Worker.


#### Decisão 79

- **Data:** 8 de outubro de 2026.
- **Título:** Pesquisa de Rede & Homologação Técnica do Protocolo Valve SDR (Steam Datagram Relay) para CS2 e Dota 2.
- **Status Atual:** **Em homologação técnica (Aprovada a estratégia pelo Luiz).**
- **Frentes envolvidas:** Marco (Product Lead), Camillo (Principal Engineer transversal), Iury (Network & Edge Systems Engineer), Rian (iOS & Android Parity), Breno (QA & Reliability) e Luiz (aprovação).
- **Contexto e Problema:**
  A Valve migrou a infraestrutura de rede competitiva oficial de Counter-Strike 2 e Dota 2 para o Steam Datagram Relay (SDR), desativando queries públicas legadas A2S_INFO (`0xFFFFFFFF`) dos seus clusters oficiais de partida para proteção contra DDoS.
  Testes empíricos em bancada de rede conduzidos por Iury comprovaram que os gateways oficiais SDR da Valve em São Paulo (`155.133.227.35:27015`, POP `gru`) respondem ativamente com latência física de 12–20 ms via datagramas estruturados em Protobuf iniciados por tag de controle (`0x08 0x08 0x01 0x12`), retornando mensagens de controle de gateway.
- **Decisão:**
  1. **Integridade Diagnóstica Inegociável (Sem Hacks de Rede):**
     - O LagCheck **não** aceitará mensagens de erro de gateway ou prefixos genéricos de 4 bytes como substituto de probe de medição sem prova de identidade de jogo, preservando o valor inegociável de determinismo e honestidade diagnóstica (Decisão 50).
  2. **Bancada de Pesquisa de SDR (Iury & Camillo):**
     - O suporte nativo ao SDR da Valve avança em bancada de testes para modelar o framing completo do protocolo (`GameNetworkingSockets`), estabelecendo a correlação determinística de probe com timestamp/nonce antes de qualquer alteração no código de produção do app.
  3. **Manutenção da Referência Regional no Catálogo:**
     - Enquanto a homologação do protocolo SDR completo estiver em bancada, títulos Valve mantêm a rota de referência regional (AWS GameLift em São Paulo) como referência transparente, comunicada honestamente no atestado de rota como *Referência Regional*.
- **Critérios de Validação e Aceite:**
  - Especificação completa do framing do SDR validada em bancada por Iury;
  - Validador correlacionado com nonce/timestamp sem bypass de identidade;
  - Paridade sincronizada nos clientes iOS e Android com testes unitários puros;
  - Validação independente via Claude Code aprovada antes de qualquer merge de código de produção.

#### Decisão 80
- **Data:** 13 de outubro de 2026.
- **Título:** Protótipo Android canônico (One UI) e remoção da seleção de dispositivo no Android.
- **Status Atual:** **Vigente (Em implementação).**
- **Frentes envolvidas:** Marco (Product Lead), Renan (Product Designer), Rian (Android/iOS), Breno (QA) e Luiz (aprovação).
- **Contexto e Problema:**
  O design Android (22 telas, One UI) foi redesenhado no Claude Design e passa a divergir do protótipo iOS. A jornada também mudou: o Android mede a partir do próprio celular, então perguntar "onde você joga?" e "como o console está conectado?" deixou de fazer sentido.
- **Decisão:**
  1. `design-system/prototypes/android-reference/source/LagCheck Android.dc.html` é a referência visual canônica do **Android**. O iOS mantém `ios-reference/` e suas referências, sem alteração.
  2. **Sem seleção de dispositivo no Android:** tocar num jogo do catálogo o define como jogo atual e volta ao Início; "Checar agora" inicia o check. A plataforma de rota vem do catálogo (Mobile quando o jogo tem contexto Mobile; caso contrário, o primeiro contexto disponível). Não há vínculo declarado de equipamento externo.
  3. **Capas dos jogos:** as capas são arte autoral do dono do produto (Luiz) e **ficam** no app; a restrição a arte licenciada de terceiros do `docs/18` não se aplica a elas. As imagens do protótipo não são copiadas para o repositório.
  4. **Tipografia:** **Google Sans Flex** (OFL; o mesmo arquivo usado no SignallQ) é a única família do Android, em títulos, corpo e números (algarismos tabulares). Nunito, Roboto e fontes monoespaçadas saem do app.
  5. **Plataformas:** PlayStation, Xbox e Switch usam os logos oficiais (Simple Icons, CC0); celular e PC usam glifos genéricos, como no iOS.
  6. **Sem Quick vs. Deep:** há um único check (repouso + carga) e a UI não distingue modos. Identificadores internos versionados (`deep-load-impact-v2`, `DeepCheck*`) e o Worker `nolaggy-deep-check` não mudam.
  7. **Check Geral** permanece no fim da tela Jogos para quem não achar o jogo na lista (a lista nunca pode ser um beco sem saída). É um adendo ao protótipo, restilizado com os mesmos tokens; usa a rota regional de referência.
  8. **Barra inferior do Android com 4 abas:** Início · Jogos · Histórico · Configurações (determinação do Luiz). Isso **substitui, só no Android**, as 2 abas das Decisões 50/51 e do protótipo; o iOS mantém `Início | Jogos`. A tela Ajustes passa a se chamar Configurações.
  9. **Movimento e métricas One UI (Android):** transições de tela com curva suave (slide curto + fade para navegação hierárquica, fade-through entre abas) e gesto de voltar preditivo; texto mínimo de 12 sp, alvos de toque de 48 dp e margens laterais de 24 dp (grade de 8 dp). Isso ajusta o protótipo (10–11 sp, 44 dp, 22 dp), que foi desenhado fora dessas métricas.
  10. Mascote (`robot-*`), ícones alternativos e Plano de Anúncios ficam **fora** desta entrega: dependem de decisão própria. O MVP1 segue sem anúncios.
- **Critérios de validação e aceite:**
  - Telas Android alinhadas ao protótipo, sem mudar score, veredito, thresholds ou catálogo;
  - Validação em emulador ao final; hardware físico segue necessário para rede/ciclo de vida.

#### Decisão 81
- **Data:** 13 de outubro de 2026.
- **Título:** Compartilhamento do resultado no Android: cartões e vídeo gerados no aparelho.
- **Status Atual:** **Vigente (Em implementação).**
- **Frentes envolvidas:** Marco (Product Lead), Rian (Android), Renan (Design), Breno (QA) e Luiz (aprovação).
- **Contexto e Problema:**
  O resultado precisa ser compartilhável nas redes (Instagram, WhatsApp, Discord, TikTok) com imagem e vídeo, como no gerador do site (`gmmattey/sites`, `sites/signallq/src/lib/share` e `lib/video`).
- **Decisão:**
  1. A tela de resultado abre a folha "Cards e vídeo para as redes" com o card 1200×630 (link preview), o card 1080×1920 (Status, Stories, TikTok) e o vídeo 9:16 de 14 s (escolha do jogo, medição com as respostas reais, resultado).
  2. Tudo é gerado no aparelho e entregue ao seletor do sistema, sem rede e sem servidor; só números medidos aparecem, e resultado inconclusivo não gera arquivo.
  3. Identidade LagCheck: wordmark oficial, **Google Sans Flex**, rótulo "CHECK" (e não "Teste gamer", termo do SignallQ), selo do Google Play e QR da loja (ZXing core, Apache-2.0, só geração local).
  4. Os cartões mostram `lagcheck.signallq.com`; trocar pela URL oficial da loja quando houver publicação.
  5. PDF segue só no resultado; o "…" da Home e o PDF dos Dados da Rede saem.
  6. **Compartilhar por ícones (13/10/2026):** a tela de resultado mostra só os ícones oficiais de WhatsApp, Telegram, TikTok, X e Instagram (mais o PDF), sem botões de texto; o toque abre a folha com a rede em destaque, onde se escolhe Link, Stories ou Vídeo e o arquivo vai direto ao app da rede (ou ao seletor do sistema se não estiver instalado). Discord e WhatsApp em pílula saem.
  7. Home sem o ícone de Dados da Rede e sem o atalho duplicado de Histórico: a pílula de rede ("Wi-Fi · ms") abre os Dados da Rede.
  8. Histórico e catálogo mostram sempre o celular como aparelho; as linhas usam só uma linha fina embaixo (sem caixa em volta).
- **Critérios de validação e aceite:**
  - Emulador: card e vídeo (14 s, 1080×1920, 30 fps) gerados e abertos no seletor; fontes em Google Sans Flex;
  - Validar em aparelho físico e nos apps de destino (Instagram, WhatsApp, TikTok) antes de release.

#### Decisão 82
- **Data:** 13 de outubro de 2026.
- **Título:** Anúncios no Android (AdMob).
- **Status Atual:** **Vigente (Implementado, ligado).** Nasceu desligado no beta; em 13/10/2026 o Luiz mandou deixar ligado.
- **Frentes envolvidas:** Marco (Product Lead), Rian (Android), Iury (rede/telemetria), Breno (QA) e Luiz (autorização).
- **Contexto e Problema:**
  O plano "Anúncios no iOS e no Android" (MVP1.1) pede banner adaptativo do AdMob só na Home e no Histórico, com consentimento via UMP e sem ATT. O dono do produto autorizou implementar no Android, **desligado enquanto o app estiver em beta**. Isso suspende, só para o Android, a regra de manter SDK e IDs de anúncio fora do binário do MVP1.
- **Decisão:**
  1. **Chave de build:** `ADS_ENABLED` é verdadeiro por padrão e desliga com `-Plagcheck.adsEnabled=false`. Desligado, não há consentimento, inicialização, requisição nem espaço reservado. **Enquanto só houver IDs de teste, os anúncios exibidos são de teste do Google: trocar pelos IDs reais antes de qualquer distribuição.**
  2. **Regras que não mudam** (`AdPolicy`, JVM puro, testada): só Home e Histórico; nunca durante a medição (pré-leitura, repouso, carga, consentimento de dados móveis); nunca sem `canRequestAds`; fora de Resultado, Detalhes, Jogos e Configurações.
  3. **Banner** adaptativo ancorado acima da barra inferior, com altura reservada desde o primeiro render e rótulo "Anúncio / Ad"; falha de carga deixa a área vazia.
  4. **Consentimento:** UMP a cada abertura, na Home; "Opções de privacidade" aparece em Configurações quando o UMP exigir. Sem ATT.
  5. **IDs:** só os IDs de teste do Google até haver IDs reais; os reais entram por `lagcheck.admobAppId` e `lagcheck.admobBannerUnitId`, sem mudar código.
  6. **Custo e binário:** AdMob não tem custo recorrente; o APK de release fica em torno de 55 MB. O SDK 25.x exige `-Xskip-metadata-version-check` enquanto o Kotlin do projeto for o 2.0.20.
- **Pendências antes de ligar (release com anúncios):**
  - Listings dizem "Zero ads / Zero intrusive ads": reescrever;
  - `docs/03` e a política de privacidade (`web/privacy`) precisam citar AdMob, UMP e ID de publicidade;
  - Data safety e declaração do ID de publicidade no Play Console; permissão `AD_ID` já está no manifesto;
  - Criar o app e a unidade de banner no AdMob e conferir `app-ads.txt`;
  - Confirmar que nenhum dado de anúncio cruza com a telemetria do Worker;
  - Validar UMP por região (UE, EUA), TalkBack e anúncio que falha, em aparelho físico.
- **Critérios de validação e aceite:**
  - Desligado: nenhum log do SDK e nenhum espaço reservado (validado no emulador);
  - Ligado: banner de teste carrega em Home e Histórico e não aparece nas outras telas.

#### Decisão 83
- **Data:** 13 de outubro de 2026.
- **Título:** Ícone do app com mascote no Android.
- **Status Atual:** **Vigente (Implementado).** Substitui a exclusão do mascote registrada na Decisão 80 (item 10).
- **Frentes envolvidas:** Marco (Product Lead), Renan (Design), Rian (Android) e Luiz (aprovação).
- **Decisão:**
  1. Configurações → "Ícone do app" oferece Clássico (glifo roxo) e três ícones com o mascote: Joinha, Piscadinha e Comemorando.
  2. Cada opção é um `activity-alias` do launcher; só um fica habilitado e o sistema é a fonte da verdade. O Clássico é o padrão. A troca não reinstala o app, e o launcher atualiza em alguns segundos (alguns launchers fecham o app ao trocar).
  3. Os mascotes são ícones adaptativos (primeiro plano 432 px sobre fundo com brilho roxo), vindos do protótipo `Lagcheck - Prototipos.zip`.
- **Critérios de validação e aceite:** troca confirmada no emulador; validar nos launchers reais (Samsung One UI, Pixel) antes de release.

#### Decisão 84
- **Data:** 15 de outubro de 2026.
- **Título:** Giam como Product Owner Operacional e Gate de Qualidade da Squad.
- **Status Atual:** **Vigente (Governança).** Refina a divisão de papéis da Decisão 63.
- **Frentes envolvidas:** Giam (Product Owner Operacional), Marco (Estratégia de Produto e Orquestração), Luiz (dono do produto) e toda a squad.
- **Contexto e Problema:** O modelo anterior tratava Giam como uma revisão independente e opcional, enquanto Marco acumulava estratégia, enquadramento de missão e aceite operacional. Isso duplicava responsabilidade de produto e deixava o último aceite sem uma dona/o operacional claro.
- **Decisão:**
  1. Giam passa a exercer no LagCheck o mesmo papel que exerce no Linka: representa Luiz operacionalmente, abre ou aprova o Cartão de Missão, define comportamento observável e critérios de aceite, e encerra a entrega com o veredito interno `APROVADO`, `APROVADO COM RESSALVAS`, `REPROVADO` ou `NÃO VALIDADO`.
  2. Giam participa no começo e no fim de todo full flow, mudança sistêmica e candidato a release. Em fast lane, seu enquadramento e veredito são proporcionais ao risco; em hot lane, a restauração do caminho crítico vem primeiro e a revisão de Giam acontece após estabilização.
  3. Marco passa a se concentrar em estratégia, prioridade, trade-offs, integração entre frentes e escalonamento de decisões de negócio a Luiz. Marco não concorre com o aceite operacional de Giam.
  4. Breno mantém a validação técnica independente; Renan, Rian, Iury e Camillo mantêm autoridade em design, app mobile, integridade de rede e arquitetura. Giam consome essa evidência, sem dispensá-la ou inventar prova.
  5. Luiz preserva a autoridade exclusiva sobre negócio, marca, monetização, preço, envio externo, release e publicação. O parecer interno de Giam não autoriza ação externa.
- **Critérios de validação e aceite:**
  - `AGENTS.md`, `docs/05-governanca-e-fluxo-de-trabalho.md`, `.agents/WORKFLOW.md`, o Cartão de Missão e as skills/perfis de Marco e Giam descrevem uma mesma divisão de responsabilidades;
  - cada lane declara onde entra o aceite de Giam sem bloquear a estabilização de hot lane;
  - nenhum documento atribui a Giam autorização de negócio ou publicação, nem transfere a Marco o aceite operacional da missão.

#### Decisão 85
- **Data:** 15 de outubro de 2026.
- **Título:** Retirada do gate entre MVP1 e MVP1.1.
- **Status Atual:** **Vigente (Produto).** Substitui as travas de escopo pós-MVP1 descritas em `docs/01-funcional.md` §13.1 e `docs/05-governanca-e-fluxo-de-trabalho.md` §7.4.
- **Frentes envolvidas:** Luiz (dono do produto), Giam (Product Owner Operacional) e Marco (estratégia e priorização).
- **Contexto e Problema:** A separação por gate entre MVP1 e MVP1.1 atrasava iniciativas de evolução já coerentes com a proposta do LagCheck, mesmo quando fossem locais, de custo operacional zero e sem alterar a integridade da medição.
- **Decisão:**
  1. Não existe mais gate de produto que condicione a entrada de escopo de MVP1.1, retenção, compartilhamento ou mecanismo de retorno a um período mínimo em produção ou à revisão prévia de telemetria.
  2. Telemetria agregada e retenção continuam instrumentos de priorização e aprendizado, nunca autorização implícita para dados pessoais, novos endpoints, promessa diagnóstica ou publicação.
  3. Cada iniciativa continua exigindo decisão registrada quando alterar promessa, arquitetura, privacidade, custo, regras de medição ou escopo de plataforma; o Cartão de Missão, a lane aplicável e a evidência proporcional permanecem obrigatórios.

#### Decisão 86
- **Data:** 16 de outubro de 2026.
- **Título:** Ritual honesto do Histórico por jogo.
- **Status Atual:** **Vigente (Em implementação).**
- **Frentes envolvidas:** Luiz (aprovação), Giam (aceite operacional), Marco (priorização), Camillo (gate), Iury (contrato), Rian (clientes), Renan (UI) e Breno (QA).
- **Decisão:**
  1. O Histórico passa a oferecer, por jogo, janelas locais de 7, 14 e 30 dias com a frase factual `Pronto em X de Y checks comparáveis` e contagem separada de `Instável`, `Evitaria` e `Inconclusivo`.
  2. Um Check só participa da fração quando for válido e comparável: mesma combinação de jogo, plataforma, vínculo externo declarado, rede observada, região e versão de regra. Exige ao menos 3 Checks em 2 dias da janela. Inconclusivo não é falha e não entra no denominador. Se a sessão terminar normalmente por respostas UDP insuficientes, o Histórico preserva esse fato e suas métricas sem score nem causa; cancelamento, troca de rede e parcial continuam descartados.
  3. Ficam expressamente fora: melhor horário, previsão, média de score, comparação de jogos/contextos e atribuição a Wi-Fi, roteador, operadora ou qualquer causa. O resumo não substitui o Check atual antes da partida.
  4. Os dois clientes aplicam 90 dias e no máximo 100 registros por jogo. Snapshot Android legado sem os fatos de comparabilidade é preservado para consulta, mas não gera resumo até haver nova medição completa.
  5. Não há nova chamada de rede, Worker, telemetria, PII, SDK ou custo recorrente.
- **Critérios de validação e aceite:**
  - `docs/01-funcional.md` e `docs/05-governanca-e-fluxo-de-trabalho.md` deixam claro que dados de retenção informam prioridade, sem bloquear escopo;
  - nenhuma regra de integridade diagnóstica, custo operacional zero, consentimento ou autorização de publicação é removida.

#### Decisão 87

- **Data:** 16 de outubro de 2026.
- **Título:** Lembrete local pré-partida, configurado pela pessoa.
- **Status Atual:** **Vigente (implementado localmente; validação física pendente).**
- **Frentes envolvidas:** Luiz (autorização), Giam (aceite operacional), Marco (prioridade), Rian (iOS e Android), Renan (experiência) e Breno (QA).
- **Decisão:**
  1. O LagCheck oferece, somente após escolha explícita da pessoa, um lembrete local diário em um horário configurado. O recurso começa desligado, não observa outros apps, não aprende rotina, não usa push, não cria conta, não chama Worker nem envia telemetria.
  2. Só pode ser ativado quando houver um jogo selecionado. A notificação usa copy curta e abre o LagCheck no contexto desse jogo, pronto para a pessoa iniciar o Check; ela nunca dispara medição por conta própria.
  3. Há no máximo um lembrete por dia. A pessoa pode mudar o horário ou desligar o recurso nos Ajustes a qualquer momento; ao desligar, os agendamentos locais são removidos.
  4. A permissão do sistema é pedida somente pela ação de ativar. Se negada, o recurso permanece desligado, explica o estado sem culpa e oferece o caminho às Configurações do sistema; não há repetição automática do prompt.
  5. A implementação respeita as permissões e limites nativos de iOS e Android, além de PT-BR, inglês e espanhol. Não afirma que a rede está pronta e não substitui um Check atual.
- **Critérios de validação e aceite:**
  - teste de agendamento, remarcação, desligamento e abertura no jogo correto nos dois clientes;
  - validação em aparelhos iOS e Android do prompt, permissão negada, toque na notificação em app frio e em segundo plano, e cancelamento/retorno;
  - Dynamic Type/font scale, VoiceOver/TalkBack, contraste e alvo de 44 pt/dp na configuração;
  - nenhuma atividade de rede ou medição automática causada pelo lembrete.

#### Decisão 88

- **Data:** 16 de outubro de 2026.
- **Título:** Widget de prontidão por jogo — arte oficial por plataforma e Check direto.
- **Status Atual:** **Vigente (Implementado localmente; validação visual/física pendente).** Refina o item de widgets da Decisão 75 e substitui o recorte iOS-only/Live Activity proposto na issue #49.
- **Frentes envolvidas:** Luiz (autorização), Giam (aceite operacional), Marco (prioridade), Camillo (gate), Rian (iOS e Android), Renan (experiência), Iury (integridade) e Breno (QA).
- **Decisão:**
  1. A #49 passa a entregar widget de prontidão por jogo em iOS 17+ e Android API 26+. A Home Screen mostra a arte editorial autorizada do último Check válido, jogo, região, P50 e veredito; a Lock Screen iOS retangular usa miniatura. Formatos compactos preservam telemetria legível e não são obrigados a exibir capa.
  2. A fonte de arte é oficial **para a build e a plataforma em que o widget roda**: catálogo assinado válido mais cache/resource editorial do iOS para WidgetKit; catálogo assinado válido mais cache/resource editorial Android para o widget Android. Não há transferência de imagem, cache, captura ou URL de um cliente para o outro. Nunca usar capa, logo, personagem ou outro ativo oficial de terceiros.
  3. O toque é intenção explícita: abre o app e inicia um novo Check do jogo, plataforma e vínculo externo exibidos, depois de revalidar o contexto pelo catálogo local atual. iOS usa `lagcheck://check?game={id}`; Android usa Intent/deep link equivalente. O widget não mede, não baixa arte e não atualiza dados em background.
  4. Após quatro horas, em resultado inconclusivo, arte incompatível, catálogo inválido ou jogo removido, o widget não mostra P50 ou veredito antigo como atual. Mantém CTA contextual apenas se o jogo ainda puder ser resolvido; caso contrário, mostra identidade neutra do LagCheck. Nenhuma dessas situações inventa métrica ou diagnóstico.
  5. Live Activity, Dynamic Island, StandBy, leaderboard e superfície social ficam fora desta issue. Qualquer retorno dessas ideias exige decisão e missão próprias.
- **Critérios de validação e aceite:**
  - snapshot e miniatura só vêm da fonte oficial da plataforma e expiram/invalida de forma segura;
  - app frio e em segundo plano iniciam o Check do contexto correto por toque, sem segunda sessão;
  - arte, expiração, fallback e deep link/Intent são testados separadamente em iOS e Android;
  - Dynamic Type/VoiceOver e font scale/TalkBack, contraste, Lock/Home e redimensionamento aplicável têm prova em aparelhos físicos;
  - nenhuma chamada nova ao Worker, telemetria, PII, SDK, regra de score/veredito ou custo recorrente é adicionada.

#### Decisão 89

- **Data:** 16 de outubro de 2026.
- **Título:** Ativação coordenada do catálogo de 48 jogos por referência regional.
- **Status Atual:** **Vigente (implementado localmente; distribuição pendente).** O envelope Schema 3 com 48 jogos está assinado e acompanha o fonte; isso não comprova build distribuído, aparelho ou publicação. Refina o limite de ativação pendente da Decisão 70.
- **Frentes envolvidas:** Luiz (autorização), Giam (aceite operacional), Marco (prioridade), Iury (integridade do catálogo), Rian (clientes) e Breno (validação).
- **Contexto e Problema:** O catálogo v3 assinado em uso contém 22 jogos, mas há 26 títulos adicionais já preparados no candidato local, com artes autorais, plataformas e testes de consistência. Renovar somente os 22 preservaria a disponibilidade mínima, mas deixaria de fora jogos já autorizados sem um motivo de integridade.
- **Decisão:**
  1. O próximo envelope v3 assinado e as bases embarcadas iOS/Android passam a conter os 48 jogos do candidato local, com uma única versão coordenada.
  2. Os 26 títulos adicionados usam exclusivamente a rota `awsFallback` ativa de São Paulo como **referência regional**. A rota `gameOwned` de cada contexto continua `pending`; o produto não chama essa leitura de ping, rota ou servidor oficial do jogo.
  3. Não muda score, veredito, threshold, protocolo, endpoint, regra de seleção ou custo operacional. Não entra rota dedicada sem a evidência exigida pelas Decisões 37, 38/39 e 78.
  4. A ativação exige assinatura Ed25519 com a chave vigente, cópia byte-idêntica do envelope para Worker/iOS/Android, testes de validação/resolução e verificação do Worker público. Distribuição de app e prova física continuam etapas separadas.
- **Critérios de validação e aceite:**
  - envelope schema 3 válido com 48 IDs únicos, 22 títulos existentes preservados e 26 expansões com arte/sha e plataformas do candidato;
  - toda expansão resolve somente uma referência regional ativa e mantém rota própria pendente;
  - os dois clientes validam o mesmo envelope e não apresentam o resultado como servidor do jogo;
- publicação do Worker é confirmada pela versão, validade, assinatura e contagem pública; build, aparelho, TestFlight/Play e loja são reportados separadamente.

#### Decisão 90

- **Data:** 16 de outubro de 2026.
- **Título:** Referência regional global por proximidade medida.
- **Status Atual:** **Vigente (implementado localmente; validação física pendente).** A seleção por respostas UDP/P50 está no fonte dos dois clientes; sua qualidade em redes reais ainda não foi comprovada. Refina as Decisões 16, 78 e 89 no que conflitar.
- **Contexto e problema:** Um app multilíngue e distribuído globalmente não pode transformar São Paulo em destino obrigatório por uma limitação do catálogo. O jogador precisa receber a referência regional com menor latência observada entre os beacons autorizados, sem confundir a referência com o servidor oficial da partida.
- **Decisão:**
  1. O catálogo Schema 3 assinado lista todas as regiões AWS GameLift já homologadas no registro compartilhado iOS/Android. Nenhuma delas é apresentada como servidor do jogo.
  2. Para cada contexto disponível, a rota `awsFallback` continua sendo uma referência regional genérica, mas a pré-leitura mede todas as regiões assinadas e escolhe exclusivamente pela regra `regional-selection-1`: respostas UDP válidas, P50 observado, estabilidade e desempate determinístico. País, idioma, GPS ou ordem no catálogo não decidem a região.
  3. Preferência manual em Ajustes continua sendo um override explícito para uma região que esteja no mesmo catálogo assinado. Fora disso, o comportamento padrão é sempre automático.
  4. Rotas `gameOwned` permanecem `pending`; esta decisão não ativa endpoint de jogo, não altera score, veredito, thresholds, Worker, telemetria, custo ou schema.
- **Critérios de validação e aceite:**
  - iOS e Android recebem o mesmo envelope, com a mesma lista ordenada de beacons e cópia byte-idêntica nas três bases;
  - vetores dos dois clientes provam que a melhor P50 elegível vence, empate usa o desempate documentado e nenhuma resposta suficiente gera `inconclusivo`;
  - o caminho de medição usa a região vencedora, enquanto a UI a chama de `Referência regional`;
  - validação de rede em aparelho físico nas regiões acessíveis e publicação do Worker continuam provas separadas. Falha/ausência de resposta não cria fallback HTTP/ICMP nem resultado inventado.

#### Decisão 91

- **Data:** 16 de outubro de 2026.
- **Título:** Ícone do app modernizado em iOS e Android.
- **Status Atual:** **Vigente (Implementado localmente).** Substitui o ícone aprovado na V1 (glifo roxo chapado) e refina a Decisão 83 apenas no ícone Clássico.
- **Frentes envolvidas:** Luiz (aprovação), Giam (aceite), Marco e Renan (design), Rian (integração) e Breno (validação).
- **Contexto e problema:** O ícone chapado (uma cor sobre preto liso) parecia datado na loja, e o primeiro plano do Android estourava a zona segura de 66 dp (glifo a cerca de 36,5 dp do centro, limite 33 dp).
- **Decisão:**
  1. A versão modernizada do glifo (traço mais grosso, gradiente lilás para roxo, luz de borda, extrusão curta e brilho roxo na base do fundo) é o ícone oficial do LagCheck em iOS e Android. O joystick e as demais rotas exploradas ficam descartados.
  2. iOS: master 1024 sem alpha e sem cantos arredondados, com variantes Dark e Tinted no catálogo `AppIcon`.
  3. Android: ícone adaptativo com fundo e primeiro plano separados, glifo inteiro dentro da zona segura de 66 dp e camada monocromática para ícone temático. O Clássico do seletor da Decisão 83 passa a ser este ícone; os mascotes não mudam.
  4. O teste A/B de loja fica adiado: o volume atual de impressões não sustenta Product Page Optimization nem Store Listing Experiments.
  5. O wordmark e o símbolo compacto dentro dele **não** mudam nesta decisão. A diferença entre o glifo do ícone e o símbolo do wordmark fica como pendência de marca para o Luiz.
- **Critérios de validação e aceite:** build iOS no simulador com Default, Dark e Tinted; emulador Android API 26 e 34 com ícones temáticos ligados; launchers Pixel e Samsung One UI; seletor de ícones da Decisão 83 intacto; leitura em 29 e 60 px sem confundir com os numerais 6 e 9. Cada ambiente é prova separada.

#### Decisão 92

- **Data:** 16 de outubro de 2026.
- **Título:** Wordmark com o símbolo modernizado e mono refeito.
- **Status Atual:** **Vigente (Implementado localmente).** Revisa o item 5 da Decisão 91.
- **Frentes envolvidas:** Luiz (aprovação), Giam (aceite), Renan (design), Rian (integração) e Breno (validação).
- **Contexto e problema:** O símbolo do wordmark ainda era o desenho antigo, diferente do ícone. Os wordmarks mono (claro e escuro) nunca tiveram o mesmo símbolo nem as mesmas letras do primary: usavam um símbolo angular e uma tipografia blocky próprios. Isso já estava errado antes da Decisão 91 e não havia sido apontado.
- **Decisão:**
  1. O wordmark primary oficial é o aprovado pelo Luiz: símbolo modernizado, `lag` branco e `check` roxo (Decisão 66). As letras `lag` e `check` foram vetorizadas a partir do master aprovado (traçado sem o contorno escuro do raster), e o primary agora é vetor completo. O `check` mantém a cor aprovada `#7C34FD`, levemente mais viva que o token Roxo Gamer `#7C3AED`.
  2. Os wordmarks mono claro e escuro passam a ser vetores derivados das letras do primary, com o mesmo símbolo, em tinta sólida `#15181E` e `#F4F5F7`. O desenho angular antigo do mono sai de uso.
  3. Os PNGs de app (iOS, Android e Play) são regerados do novo primary, nos tamanhos que já existiam. `lagcheck-wordmark-light.svg` do design system deixa de apontar para um caminho inexistente.
  4. O traçado vem do raster aprovado, sem a fonte original do lettering. Se a fonte original aparecer, o redesenho com ela substitui este traçado.
- **Critérios de validação e aceite:** wordmark legível em 24 e 40 px de altura; iOS e Android exibem o primary novo; as páginas web e o protótipo carregam os SVGs sem quebra; cada ambiente é prova separada.

#### Decisão 93

- **Data:** 16 de outubro de 2026.
- **Título:** AGENTS.md alinhado ao estado real de anúncios e arte de jogo.
- **Status Atual:** **Vigente (Documentação).** Não altera produto: sincroniza instruções ao que as Decisões 18, 44, 71, 82 e 88 já estabeleceram.
- **Frentes envolvidas:** Luiz (confirmação) e Giam (registro).
- **Contexto e problema:** O `AGENTS.md` ainda dizia que publicidade não existe no MVP1 e que jogos não exibem arte. A Validação do ícone mostrou, na Home do Android Debug, a arte de jogo e o rótulo "Anúncio", e o Luiz confirmou que ambos fazem parte do app. As instruções contradiziam o código e as decisões vigentes.
- **Decisão:**
  1. Arte de jogo: vale a arte editorial autoral do catálogo assinado; a proibição de capa oficial, logo, personagem e arte licenciada de terceiros continua.
  2. Anúncios: Android com banner AdMob em Home e Histórico (Decisão 82), hoje com IDs de teste; iOS sem anúncios até decisão própria.
- **Confirmação do Luiz (16/10/2026):** toda a arte de jogo exibida no app é autoral. Não há pendência de arte de terceiros; o relato do Breno sobre a Home do Android Debug não é defeito.
- **Critérios de validação e aceite:** `AGENTS.md` e `docs/DECISOES.md` sem contradição entre si.

#### Decisão 94

- **Data:** 17 de outubro de 2026.
- **Título:** Resultado iOS alinhado à hierarquia Android e card compartilhável local.
- **Status Atual:** **Vigente (implementado localmente; validação física pendente).** O fonte em `CheckCompletoResultView` e no exportador de card recebeu o recorte; renderização, acessibilidade e compartilhamento nativo em aparelho continuam sem prova. Refina a Decisão 80 exclusivamente para a tela de resultado iOS e suas referências visuais.
- **Frentes envolvidas:** Luiz (autorização), Giam (aceite operacional), Marco (prioridade), Renan (especificação e QA visual), Rian (iOS) e Breno (QA independente).
- **Contexto e problema:** O resultado Android atingiu uma hierarquia mais direta e madura. No iOS, a jornada normal comprovada (`startCheckDirectly → openDeepCheck`) apresenta `CheckCompletoResultView`, que já usa o veredito canônico, mas mantém ações em ordem diversa. `ResultFeatureView` continua compilada como implementação legada e renderiza `presentation.result`, porém não há callsite comprovado de `startQuickCheck`. Sua composição ainda privilegia score, trilha e grade de métricas; se a missão incluir sua manutenção ou reentrada na jornada, ela precisa obedecer à mesma direção visual antes de ser exposta.
- **Decisão:**
  1. Android passa a ser a referência de **hierarquia e acabamento** para a tela de resultado iOS da jornada ativa. Paridade significa a mesma leitura do jogador, não cópia mecânica de Compose: iOS preserva Safe Area, navegação, `sheet` de compartilhamento, VoiceOver e demais interações nativas. Esta decisão não cria nem reativa callsite para o fluxo legado; se ele entrar no escopo de manutenção, recebe o mesmo alinhamento antes de voltar à jornada.
  2. A composição iOS de resultado usa, nesta ordem: contexto discreto monoespaçado; kicker; `VerdictIndicatorBadge` separado; manchete de veredito limpa e dominante, sem score; subtítulo curto; telemetria monoespaçada de ping, jitter e perda; e um único painel `O QUE MAIS PESOU`. Campo não observado aparece como `—`. O painel mostra somente um sintoma ou achado observado; não atribui culpa a Wi-Fi, destino ou operadora.
  3. `Testar novamente` é a ação primária roxa e vem antes de `Ver detalhes`. `Otimizar` sai da superfície principal. Compartilhamento e PDF são ações secundárias, disponíveis somente para resultado conclusivo e com alvo de toque mínimo de 44 pt no iOS.
  4. O iOS prepara localmente, depois do primeiro frame, uma prévia de card compartilhável na proporção 1200×630 para resultado conclusivo. A prévia não compete com o veredito. Falha de preparação não remove nem degrada o resultado, e oferece recuperação clara. Não entram vídeo, formatos adicionais, folha de compartilhamento, ícones de destinos, telemetria de rádio, navegação ou outros comportamentos exclusivos do Android.
  5. Esta decisão não altera `GameReadinessVerdict`, score, thresholds, motor UDP, Worker, SwiftData, catálogo, telemetria, privacidade, custo recorrente ou integridade diagnóstica. Resultado inconclusivo preserva o estado honesto, sem score, causa, PDF ou artefato de compartilhamento.
  6. Renan atualiza a referência iOS versionada antes de a nova composição virar padrão. O protótipo Android continua sendo referência do Android; nenhuma mudança nele é requerida por esta decisão.
- **Critérios de validação e aceite:**
  - a jornada iOS ativa apresenta os quatro estados (`ready`, `caution`, `notReady`, `inconclusive`) com a mesma semântica e hierarquia do Android, sem alterar os dados apresentados;
  - `ResultFeatureView` só exige o mesmo alinhamento visual quando for incluída na missão de manutenção; esta decisão não exige novo mapeamento de estado, nem cria callsite para ela;
  - comparação renderizada lado a lado em iPhone e Android para os quatro estados, documentando apenas diferenças nativas aprovadas;
  - card 1200×630 é preparado localmente após o primeiro frame para resultado conclusivo; erro de render permite recuperação e não bloqueia resultado, detalhes ou novo Check;
  - `Testar novamente`, `Ver detalhes`, compartilhamento e PDF funcionam nos estados permitidos, com retorno e foco corretos;
  - PT-BR e inglês, Dynamic Type AX1–AX5, VoiceOver, contraste e alvos de 44 pt passam em simulador e iPhone físico; build e regressão iOS são evidência separada da referência Android.

#### Decisão 95

- **Data:** 17 de outubro de 2026.
- **Título:** Detalhes iOS na referência Android, com evidência diagnóstica preservada.
- **Status Atual:** **Vigente (implementado localmente; validação física pendente).** O recorte está no fonte em `TechnicalDetailsView`; fidelidade visual, acessibilidade e retorno de foco em aparelho continuam sem prova. Amplia a Decisão 94 à transição `Resultado → Ver detalhes` da jornada iOS ativa.
- **Frentes envolvidas:** Luiz (autorização), Giam (aceite operacional), Marco (prioridade), Renan (especificação e QA visual), Rian (iOS), Iury (integridade diagnóstica) e Breno (QA independente).
- **Contexto e problema:** Luiz aprovou as três capturas Android como referência 1:1 de experiência, composição e hierarquia também para os Detalhes iOS. A referência não pode converter fatos específicos do Android em fatos do iPhone. Uma captura combina `Sinal bom` com `Instabilidade no Wi-Fi local`: sinal de rádio, primeiro salto e rota UDP são leituras distintas. RSSI -43 dBm, Wi-Fi 5 GHz e PHY 433 Mbps podem coexistir com resposta degradada do gateway, mas não provam que o roteador causou a instabilidade; a consulta DNS do gateway pode ser encaminhada e inflar o RTT. Perda UDP na rota de referência também não identifica, sozinha, uma falha local.
- **Decisão:**
  1. A tela iOS ativa de Detalhes recebe a composição, densidade, hierarquia e transição observadas nas capturas Android: resumo compacto do veredito, score e métricas subordinados, gráfico condicional de repouso e carga, origem da evidência, achados observados e ação de retorno nativa. O iOS conserva `sheet`, navegação, Safe Area, Dynamic Type e VoiceOver próprios.
  2. Resultado e Detalhes iOS consomem a mesma `GameReadinessEvaluation`. Detalhes não recalcula score, veredito, causa ou recomendação, e não introduz cópia livre, heurística ou estado paralelo.
  3. Telemetria de rádio Android (RSSI, banda, PHY), gateway, NAT e recomendações específicas do Android não são reproduzidos no iOS por paridade visual. Só aparecem no iOS se já forem observados pelo próprio cliente, tiverem contrato autorizado e forem apresentados com sua origem e limite.
  4. A origem da evidência permanece separada: sinal de rádio descreve apenas RF; primeiro salto só recebe estado quando houver probe isolado e correlacionado; ping, jitter, perda e impacto sob carga descrevem a rota UDP observada. Ausência de leitura aparece como `Não observável` ou `—`.
  5. Nenhuma tela iOS afirma `Instabilidade no Wi-Fi local`, culpa o roteador, a operadora ou o destino, nem recomenda aproximação do roteador sem a evidência isolada exigida pela Decisão 50. Quando dados distintos coexistirem, a UI os mostra como observações independentes, sem inferir causalidade.
  6. O escopo é a jornada ativa `CheckCompletoResultView → TechnicalDetailsView`. `ResultFeatureView` legado não é reativada, não ganha callsite e permanece fora desta extensão.
- **Critérios de validação e aceite:**
  - Resultado e Detalhes exibem o mesmo veredito, score quando aplicável, métricas e achados da mesma avaliação para os estados `ready`, `caution`, `notReady` e `inconclusive`;
  - gráfico, métricas de carga, origem da evidência e recomendações aparecem somente quando os respectivos fatos existem; ausência não fabrica zero, causa ou diagnóstico;
  - prova de que sinal de rádio, primeiro salto e rota UDP não são apresentados como uma única causa; em particular, nenhum texto local acusa Wi-Fi ou roteador sem probe isolado correlacionado;
  - comparação lado a lado das três capturas Android e da renderização iOS registra fidelidade de composição e as diferenças justificadas por Apple ou por ausência de evidência;
  - retorno de foco para Resultado, PT-BR e inglês, Dynamic Type AX1–AX5, VoiceOver, contraste e alvos de 44 pt têm prova em simulador e iPhone físico; build e testes iOS são evidência distinta das capturas Android.

#### Decisão 96

- **Data:** 17 de outubro de 2026.
- **Título:** Anúncios nativos no Android em Home, Histórico, Jogos e Resultado.
- **Status Atual:** **Vigente (implementado localmente; validação em aparelho pendente).** Refina a Decisão 82 somente no formato e nas superfícies Android.
- **Frentes envolvidas:** Luiz (decisão de monetização e escopo), Giam (aceite), Marco (coordenação), Renan (experiência), Rian (Android) e Breno (validação).
- **Contexto e problema:** Luiz relatou que os banners atuais têm apresentação ruim e pediu sua substituição por anúncios nativos. Confirmou explicitamente a inclusão de Jogos e Resultado. A captura do AdMob mostra quatro unidades Native Advanced configuradas; ela não comprova integração, entrega de campanhas ou funcionamento no app.
- **Decisão:**
  1. No Android, substituir os banners adaptativos por unidades Native Advanced específicas de Home, Histórico, Jogos e Resultado. Não exibir anúncio em Check, Detalhes ou Configurações. A extensão posterior ao iOS está na Decisão 97.
  2. O anúncio deve ser identificado inequivocamente como publicidade, manter os elementos e ações exigidos pelo SDK, ser acessível e não imitar veredito, recomendação técnica ou conteúdo editorial do LagCheck.
  3. No Resultado, o veredito, a explicação e as ações essenciais têm prioridade visual e de interação. Anúncios nunca cobrem, atrasam ou interrompem medição, score, resultado ou histórico.
  4. Preservar a chave `lagcheck.adsEnabled`, o gate UMP/`canRequestAds`, a ausência de requisição/espaço quando desligado e a separação da telemetria de produto. Sem mediação, novo SDK ou serviço pago.
  5. Luiz escolheu manter IDs de teste nesta implementação. IDs reais serão configurados por unidade e pelo app Android em etapa posterior; a correspondência dos IDs da captura com o app Android e a configuração de privacidade/loja precisam ser conferidas antes de distribuição.
- **Critérios de validação e aceite:** unidade correta em cada tela; sem anúncio durante Check nem em superfícies excluídas; carregamento/falha/navegação sem bloquear conteúdo; identificação publicitária e TalkBack em PT-BR e inglês; veredito e ações do Resultado acessíveis antes do anúncio; testes de política/build e validação visual em emulador e aparelho Android. Publicação e campanhas não fazem parte desta decisão.

#### Decisão 97

- **Data:** 17 de outubro de 2026.
- **Título:** AdMob Native Advanced também no iOS, com IDs de produção do app iOS.
- **Status Atual:** **Vigente (implementado localmente; validação no Mac/iPhone pendente).** Amplia ao iOS o formato e as quatro superfícies da Decisão 96. QA estática de Breno e revisão arquitetural de Camillo concluídas por inspeção; Giam mantém aceite funcional e distribuição não validados.
- **Frentes envolvidas:** Luiz (decisão de monetização), Giam (aceite), Marco (coordenação), Camillo (gate de SDK/privacidade), Renan (experiência), Rian (iOS) e Breno (QA).
- **Contexto e problema:** após autorizar Native Advanced no Android, Luiz pediu a mesma publicidade no iOS com IDs de produção. Na conta AdMob aberta, o app `LagCheck: Teste de Ping Gamer Gratuito | iOS` tem App ID `ca-app-pub-5542349230926522~8215990145`, associado ao App Store ID `6818706960`, e quatro unidades Native Advanced: Home `/4055030074`, Histórico `/4883886853`, Jogos `/2936380361` e Resultado `/7813302529`, todas sob `ca-app-pub-5542349230926522`. A página informa verificação do app não confirmada e aprovação que requer revisão; a existência das unidades não comprova veiculação.
- **Decisão:**
  1. Integrar AdMob Native Advanced e UMP somente no app iOS completo, em Home, Histórico, Jogos e Resultado. Widget, App Clip, Check, Detalhes e Configurações não carregam ou exibem anúncios.
  2. Configuração Debug usa exclusivamente App ID e unidade nativa de teste do Google; configuração Release usa o App ID e as quatro unidades de produção iOS confirmadas acima. Nenhum teste local gera impressões reais. Ausência ou placeholder em Release falha no build.
  3. O consentimento UMP é consultado a cada abertura; anúncios só são inicializados e solicitados quando `canRequestAds` permite. Opções de privacidade aparecem nas Configurações quando requeridas. Sem autorização, falha de carga ou flag de anúncios desligada, não há requisição nem espaço reservado.
  4. O anúncio é identificado como publicidade, mantém AdChoices e assets/CTA do SDK, é acessível em PT-BR e inglês e não imita recomendação ou veredito. No Resultado, aparece depois do veredito, métricas, explicação e ações essenciais. Nunca interfere na medição, score, histórico ou telemetria de produto.
  5. Esta decisão autoriza implementação local e configuração de IDs de produção. Não autoriza upload, TestFlight, App Store, publicação web ou alteração externa no AdMob.
- **Critérios de validação e aceite:** build e teste iOS; inspeção de Debug e Release para os IDs corretos; ausência total de anúncio quando desligado ou sem `canRequestAds`; funcionamento em iPhone físico de consentimento regional, carga/falha, AdChoices, CTA, VoiceOver, Dynamic Type, navegação e retorno do background; atualização de privacidade, App Privacy e mensagens públicas antes da distribuição. Sem essa evidência, o release permanece não validado.

#### Decisão 98

- **Data:** 17 de outubro de 2026.
- **Título:** Quatro destinos iOS e Resultado/compartilhamento pela referência Android.
- **Status Atual:** **Vigente (implementado localmente; validação física pendente).** Resolve a divergência de integração entre as linhas paralelas de trabalho e refina as Decisões 51, 80, 94 e 95 somente na navegação e composição iOS.
- **Frentes envolvidas:** Luiz (aprovação), Giam (aceite), Marco (orquestração), Renan (composição), Rian (iOS) e Breno (validação).
- **Contexto e problema:** Histórico e Ajustes precisam ser destinos iOS de primeira classe. O Resultado, o card Link e as ações sociais têm uma composição iOS mais recente, aprovada pelo Luiz, que se aproxima da leitura Android sem transformar SwiftUI em uma cópia de Compose.
- **Decisão:**
  1. O iOS expõe **Início, Jogos, Histórico e Ajustes** em `TabView` com tab bar e símbolos SF nativos. Histórico e Ajustes são raízes, sem volta artificial; Android não é alterado por esta decisão.
  2. Para Resultado, compartilhamento e ações sociais, prevalece a composição iOS mais recente: veredito primeiro, prévia Link local antes da telemetria, ações sociais secundárias e acabamento próximo ao Android. Ações, Safe Area, folha de compartilhamento, Dynamic Type e VoiceOver continuam nativos do iPhone.
  3. O card Link 1200×630 usa somente arte editorial autorizada ou fallback neutro, dados do snapshot concluído e a rota observada. Resultado inconclusivo não cria card, prévia, PDF ou ação de compartilhamento.
  4. A paridade é de ordem de leitura, profundidade e decisão; não autoriza copiar componentes Material, fatos de rádio Android, atribuição causal local, ping de servidor do jogo, QR ou URL de loja inexistente no iOS.
  5. Native Ads continuam regidos pelas Decisões 96 e 97: surgem somente nos destinos permitidos e nunca tomam precedência sobre veredito, métricas, ações essenciais, Check, Detalhes ou estado inconclusivo.
- **Critérios de validação e aceite:** as quatro abas iOS são navegáveis; Resultado conclusivo apresenta veredito antes de prévia, telemetria, ações e anúncio; o inconclusivo não prepara/compartilha artefato nem exibe anúncio; o JPEG preserva dados e arte autorizados; PT-BR/inglês, Dynamic Type, VoiceOver e alvos de 44 pt passam em simulador e iPhone físico. Build, teste, simulador e aparelho físico permanecem provas distintas.

#### Decisão 99

- **Data:** 17 de outubro de 2026.
- **Título:** Catálogo global local nos clientes.
- **Status Atual:** **Vigente (implementação local; conformidade do Worker pendente).** Substitui a distribuição remota do catálogo da Decisão 14, preservando a assinatura Ed25519 e o schema 3. A limitação de rotas do Worker ainda não está refletida integralmente no fonte e fica explicitada na Decisão 101.
- **Frentes envolvidas:** Luiz (decisão), Giam (aceite), Marco (produto), Camillo (gate), Iury (integridade de rede), Rian (clientes) e Breno (validação).
- **Decisão:**
  1. iOS e Android usam somente o mesmo envelope Ed25519 instalado no build, com 48 jogos e referências AWS GameLift globais autorizadas. O catálogo não é baixado, cacheado nem interpretado a partir do Worker.
  2. A referência continua regional AWS, nunca servidor oficial de jogo. A seleção automática compara beacons locais por resposta UDP/P50 e regras determinísticas; São Paulo não é default geográfico.
  3. O Worker não expõe `GET /v1/catalog.json`; `GET /v1/load` e `POST /v1/telemetry` são os únicos contratos autorizados.
- **Critérios de validação e aceite:** recursos iOS/Android byte-idênticos; envelope válido com 48 jogos e referências globais; vetores de seleção preservados; nenhuma dependência HTTP/cache de catálogo; Worker retorna 404 para `/v1/catalog.json` e mantém carga/telemetria. Build e aparelho são prova posterior e separada.

#### Decisão 100

- **Data:** 17 de outubro de 2026.
- **Título:** Home imersiva por jogo e remoção do chrome redundante.
- **Status Atual:** **Vigente (implementado localmente; validação física pendente).** Refina a composição de Home sem alterar navegação, medição ou catálogo.
- **Frentes envolvidas:** Luiz (autorização), Giam (aceite), Marco (orquestração), Renan (composição), Rian (clientes) e Breno (validação).
- **Decisão:**
  1. iOS e Android abrem a Home pela arte editorial autorizada do jogo, protegida por gradiente escuro para leitura do sistema e do conteúdo.
  2. Wordmark e menu saem somente da Home; Histórico e Ajustes permanecem destinos primários. A ação `Trocar jogo` abre Jogos e o Check continua a única ação primária.
  3. A implementação reutiliza somente a arte editorial aprovada ou fallback neutro. Não muda score, veredito, rádio, Worker, persistência, catálogo ou políticas de anúncio.
- **Critérios de validação e aceite:** Home começa visualmente pela arte do jogo sem chrome vazio; status e CTA continuam legíveis; `Trocar jogo` e a pílula de rede funcionam; títulos localizados e escala de texto não truncam ações. Build, revisão visual e aparelho físico são evidências separadas.

#### Decisão 101

- **Data:** 17 de outubro de 2026.
- **Título:** Reconciliação do registro canônico com o código em `main`.
- **Status Atual:** **Vigente (auditoria documental; correção sistêmica pendente).** Esta decisão não autoriza infraestrutura, SDK, tráfego, distribuição ou publicação. Ela corrige o registro para que ninguém confunda presença no fonte com contrato autorizado ou prova de runtime.
- **Frentes envolvidas:** Giam (aceite documental), Marco (prioridade e escalonamento), Camillo e Iury (próxima correção sistêmica), Rian (clientes), Breno (evidência) e Luiz (qualquer nova autorização de produto, custo, privacidade ou serviço externo).
- **Evidência de código no commit auditado `c540cf45`:**
  1. Os três envelopes `worker/catalog/catalog-v3.envelope.json`, `Sources/NolaggyInfrastructure/Resources/DebugCatalogBase.json` e `android/app/src/main/assets/catalog-base.json` são byte-idênticos (SHA-256 `ce74a79be75eb14d192aa1259736ca63d593a19a518492e1c42a705d6f0e4cdf`). Eles verificam como Schema 3, versão `catalog-v3-2026.10.17.3`, com 48 jogos, 121 contextos e 242 rotas. iOS usa `BundledCatalogRepository`; Android lê `catalog-base.json`. Não há cliente de catálogo HTTP.
  2. O estado implementado de Histórico, lembrete pré-partida, widgets, seleção regional, resultado/detalhes iOS, navegação iOS, Home e Native Ads foi atualizado para **implementado localmente** apenas onde o fonte correspondente existe. Nenhum desses estados equivale a simulador, aparelho, beta ou produção.
  3. `worker/src/index.js` retorna 404 para `/v1/catalog.json`, como exige a Decisão 99. Porém ele também declara rotas públicas para arte, visita, clique, relatório de teste e waitlist, além de tarefa agendada. Isso contradiz o contrato vigente que autoriza naquele Worker somente `GET /v1/load` e `POST /v1/telemetry`. O estado de deploy não foi consultado; o achado é estritamente do fonte.
  4. O iOS ainda instancia `GeminiConnectionBoosterService`, que chama diretamente a API Gemini. A presença desse caminho contradiz a restrição vigente de não acrescentar serviço/SDK externo sem nova decisão; por isso as Decisões 23 e 45 ficam suspensas, não "implementadas" nem aprovadas.
- **Validação executada nesta revisão:** `npm test` no Worker passou 60 testes, incluindo catálogo local, ausência de `/v1/catalog.json`, telemetria e as próprias rotas extras; `./gradlew :core:catalog:test :core:session:test` passou. Isso prova contratos locais, não deploy, aparelho, consentimento, acessibilidade ou distribuição.
- **Decisão operacional:**
  1. A Decisão 99 substitui de fato o catálogo HTTP da Decisão 14 e a parte de catálogo remoto da Decisão 71. O catálogo local assinado é o único estado de cliente que pode ser tratado como corrente.
  2. As rotas extras e o caminho Gemini são achados de não conformidade, não autorização retroativa. Nenhuma pessoa deve ativá-los, depender deles em release ou ampliar seu escopo.
  3. Antes de qualquer correção de Worker, Gemini, privacidade, telemetria ou persistência, abrir missão **Full flow sistêmica** e Architecture Plan de Camillo. Luiz decide se cada capacidade será removida ou receberá nova autorização explícita.

#### Decisão 102

- **Data:** 17 de outubro de 2026.
- **Título:** Jogos: seleção direta, trilhos horizontais e contexto somente do iPhone.
- **Status Atual:** **Superada pela Decisão 107.** Seu recorte de trilhos, busca, favoritos reais, anúncio e escolha em um toque permanece; a restrição da vitrine ao contexto iPhone não permanece.
- **Frentes envolvidas:** Luiz (direção de produto), Giam (aceite), Marco (orquestração), Renan (experiência), Rian (iOS e Android) e Breno (QA).
- **Decisão:**
  1. Na aba **Jogos**, a pessoa escolhe somente o jogo. Não há escolha, filtro, texto ou ícone de plataforma, nem pergunta sobre Wi-Fi/cabo de equipamento externo, antes do Check.
  2. Fora da busca, a vitrine usa três trilhos horizontais, nesta ordem: **Recentes** (somente histórico real), **Favoritos** (somente IDs escolhidos e persistidos pela pessoa) e **Todos os jogos** (catálogo válido em ordem alfabética pelo nome localizado). Se Recentes ou Favoritos não tiverem dados reais, o trilho correspondente não aparece.
  3. Cada card tem arte editorial autorizada, nome localizado e ação direta para o Check. A busca substitui os trilhos por resultados alfabéticos e, sem resultado, oferece o Check Geral honesto. O anúncio Native Advanced, quando consentido e carregado, só entra depois de todo conteúdo essencial e nunca na busca ou no vazio.
  4. A rota continua sendo a referência medida pelo iPhone; o iOS resolve e revalida o contexto iPhone pelo catálogo assinado antes da pré-leitura, como o Android já faz. Não há fallback silencioso para contexto de console/PC e os campos históricos existentes (`platform`, vínculo externo) não são apagados nem reinterpretados.
- **Critérios de aceite:** mesma promessa e mesma ordem de informação em iOS e Android; interação e navegação nativas; PT-BR e inglês; alvos de 44 pt/dp, VoiceOver/TalkBack; busca, estado vazio e anúncio sem deslocar a escolha. Testes, simulador/emulador e aparelhos físicos são evidências separadas.
- **Critérios de aceite desta reconciliação:** índice e texto não afirmam catálogo remoto, Gemini ou exclusividade de rotas que o fonte não sustenta; o registro preserva a diferença entre inspeção estática, testes, simulador, aparelho e distribuição; qualquer correção subsequente começa pelo gate arquitetural, sem mudança silenciosa de contrato.

#### Decisão 103

- **Data:** 18 de outubro de 2026.
- **Título:** Paridade do motor de compartilhamento (Cards e Vídeo 14s) no iOS com App Store.
- **Status Atual:** **Vigente (implementado localmente e validado no simulador iOS).** Substitui o exportador pontual preliminar e estabelece paridade 1:1 com a arquitetura Android (`com.lagcheck.android.share`).
- **Frentes envolvidas:** Luiz (direção de produto), Giam (aceite), Marco (orquestração), Renan (design system e fidelidade visual), Rian (Swift/AVFoundation) e Breno (QA e regressão).
- **Problema diagnosticado no iOS anterior:**
  1. O QR Code nos cards gerados estava invertido verticalmente (renderizado de cabeça para baixo devido a inversão de coordenadas Quartz CoreGraphics em contexto UIKit).
  2. O QR Code apontava para `https://lagcheck.signallq.com` em vez da URL oficial da App Store (`https://apps.apple.com/app/id6818706960`).
  3. Não havia suporte aos formatos Stories (1080×1920) nem Vídeo MP4 (14s a 30fps em 1080×1920), presentes no Android.
  4. O selo da loja desenhava a wordmark duplicada sobre o texto inferior em vez do selo vetorial oficial da App Store.
  5. A prévia no resultado falhava silenciosamente quando `result` era nulo em fixtures de teste ou previews.
- **Decisão:**
  1. Adotar no iOS a mesma arquitetura modular e determinística do motor Android (`Sources/NolaggyApp/Share/`):
     - `ShareMediaScene`: modelo de dados puro e imutável, com formatação por locale (vírgula em pt-BR/es, ponto em en, sem zeros desnecessários). Inconclusivo não gera cena nem card (Decisões 50 e 64).
     - `ShareCanvas`: primitivas gráficas CoreGraphics/UIKit com tokens Dark Competitive UI (`#0B0D10`, `#F4F5F7`, `#8A93A0`, `#A78BFA`, `#7C3AED`, `#22C55E`, `#F59E0B`, `#FF5A36`). Desenho de QR Code nítido, sem inversão e com cantos arredondados no container. Selo vetorial oficial da App Store.
     - `ShareMediaImages`: carregamento seguro de imagens autorais, com `STORE_URL = "https://apps.apple.com/app/id6818706960"`.
     - `ShareMediaRenderer`: renderização de JPEG em 1200×630 (Link/Discord/WhatsApp) e 1080×1920 (Stories).
     - `ShareVideoTimeline` & `ShareVideoRenderer`: timeline de 14s (420 frames a 30fps) e pipeline de codificação MP4/H.264 via `AVAssetWriter`, reproduzindo fielmente as 3 cenas do Android (scanner de grade, contagem ao vivo da telemetria e revelação do veredito).
     - `PreparedShareCard`: cache efêmero baseado em SHA-256 e gravação atômica em disco temporário.
     - `ShareMediaSheetView`: modal com seletor segmentado de formato (Link, Stories, Vídeo), prévia dinâmica, progresso ao vivo e compartilhamento nativo para WhatsApp, Telegram, TikTok, X, Instagram, Discord, Mais e PDF.
  2. Preservar compatibilidade de API com a interface legada `LagCheckDiscordCardExporter` e acessibilidade (`check-completo-share-preview`, `check-completo-discord-share`, `check-completo-whatsapp-share`, `check-completo-export-pdf`).
- **Critérios de validação e aceite:**
  - Build limpo do target `Nolaggy` no Xcode/iOS Simulator.
  - Testes de UI (`CheckCompletoResultUITests`) passam 100%, incluindo interações do modal de compartilhamento, validação de estados inconclusivo e conclusivo em PT-BR e EN.
  - QR Code escaneável apontando para a App Store (`https://apps.apple.com/app/id6818706960`).
  - Zero dependência externa, SDK pago ou custo de infraestrutura.

#### Decisão 104

- **Data:** 18 de outubro de 2026.
- **Título:** Compartilhamento direto por rede no Resultado (card e vídeo).
- **Status Atual:** **Vigente (implementado localmente).** Refina a Decisão 103: a folha modal "Compartilhar" com abas Link/Stories/Vídeo sai do Resultado.
- **Decisão:**
  1. Ícones das redes ficam logo abaixo do card, no iOS e no Android: WhatsApp, Telegram, X, TikTok, Instagram e Discord. A concorrente do Discord pedida pelo dono do produto fica para decisão futura (rede ainda não definida).
  2. WhatsApp, Telegram, X e Discord enviam o card horizontal 1200×630, já preparado antes do toque; os ícones só habilitam quando o card está pronto. Legenda sem hashtags.
  3. TikTok e Instagram enviam o vídeo vertical de 14 s. O toque abre um pop-up com a porcentagem de geração e botão Cancelar; ao concluir, o app abre o destino. No iOS o destino é o menu nativo de compartilhamento (o sistema não permite escolher o app e o TikTok direto exigiria SDK, vedado pela regra de custo/SDK zero); no Android abre direto o app da rede, com seletor do sistema como alternativa. O vídeo gerado é reaproveitado enquanto a medição for a mesma.
  4. Legenda e hashtags do vídeo (`#LagCheck #Gamer #Ping #Lag #<Jogo>`) são copiadas para a área de transferência ao concluir, com aviso curto, porque Instagram e TikTok ignoram o texto enviado junto do arquivo. Nada é desenhado no vídeo além do já existente.
  5. Tocar no próprio card abre o menu do sistema com o card.
  6. Correção associada: o gradiente de escurecimento dos cards iOS sobrescrevia o alpha dos stops e cobria a arte do jogo; agora o alpha do stop é preservado.
- **Não-escopo:** SDK de TikTok/Instagram, ATT, novo endpoint, serviço pago.
- **Pendências:** validar em iPhone e aparelho Android físicos o abrir-app e a área de transferência; definir a concorrente do Discord; `UiStringsCompletenessTest` já falhava antes (strings da tela de Jogos) e não foi alterado aqui.

#### Decisão 105

- **Data:** 18 de outubro de 2026.
- **Título:** Jogos: paridade visual e de interação entre iOS e Android.
- **Status Atual:** **Vigente (implementado localmente; runtime pendente).** Refina a Decisão 102 sem mudar catálogo, histórico, medição, widgets, deep links ou o contrato dos trilhos.
- **Frentes envolvidas:** Luiz (direção de produto), Giam (aceite), Marco (orquestração), Renan (experiência), Rian (iOS e Android) e Breno (QA).
- **Problema:** a crítica de UI/UX da tela Jogos achou divergências que mudavam o que a pessoa conseguia fazer (favoritar só no Android), copy diferente ("Usados recentemente" vs "Recentes"), busca com regra e forma diferentes, card com moldura e tamanho diferentes, nome truncado no Android, valores tipográficos soltos e contraste insuficiente no rótulo dos trilhos do iOS.
- **Decisão:**
  1. **Favoritar** é uma estrela no canto da arte do card, nos dois clientes, com alvo de 44 pt/dp separado do alvo de iniciar o Check. O limite é de **4 favoritos** nos dois; o mais novo entra primeiro e, ao passar do limite, o mais antigo sai (toque nunca fica sem efeito).
  2. **Card único:** arte 4:3 de 140 pt/dp, sem moldura de superfície, nome em largura total e sem corte de linhas. Rótulos dos trilhos em caixa alta, fonte mono e cor secundária (contraste ≥ 4,5:1): `RECENTES`, `FAVORITOS`, `TODOS OS JOGOS A–Z`.
  3. **Busca** sempre visível abaixo do título, em pílula com borda de 1 px (foco em Roxo Gamer) e botão limpar de 44 pt/dp. Filtra somente pelo nome localizado, nos dois clientes. Enquanto há texto, os trilhos somem e os resultados aparecem em **lista vertical A–Z** (`RESULTADOS (n)`) com a mesma estrela.
  4. **Vazio:** título curto e o botão `Fazer Check Geral` (ação primária), sem ícone decorativo, sem texto explicativo e sem cartão.
  5. Cabeçalho idêntico: voltar (quando existir), wordmark centralizada e título `Jogos`; margem lateral de 24.
  6. **Todos os jogos A–Z** passa de trilho horizontal para **grade vertical de 2 colunas**, nos dois clientes: mostra mais jogos por tela e usa a rolagem que a tela já tem. Recentes e Favoritos (no máximo 4) continuam em trilho. Isso **substitui** o item 2 da Decisão 102 apenas quanto ao formato de "Todos os jogos"; ordem, fontes de dados e anúncio ao final seguem iguais.
- **Não-escopo:** catálogo, arte, regra de veredito, persistência além do limite de favoritos, anúncios.
- **Critérios de aceite:** testes de favoritos (limite, ordem, remoção) nos dois clientes; build iOS e Android; strings PT-BR/EN/ES completas; validação em simulador/emulador, VoiceOver/TalkBack, escala de texto e aparelho físico seguem como evidências separadas e pendentes.

#### Decisão 106

- **Data:** 18 de outubro de 2026.
- **Título:** Catálogo embutido sem assinatura nem validade; EUA e artes autorais.
- **Status Atual:** **Vigente (implementado localmente; runtime pendente).** Refina a Decisão 99 e **substitui** dela somente a exigência de assinatura Ed25519 e de validade de 30 dias.
- **Frentes envolvidas:** Luiz (decisão), Giam (aceite), Marco (orquestração), Camillo (gate), Iury (integridade do catálogo), Rian (clientes) e Breno (QA).
- **Problema:** o envelope assinado foi desenhado para catálogo baixado da rede. Com o catálogo dentro do build, a assinatura só adicionava custo: dependência de uma chave privada guardada em um único Keychain e envelope que expira em até 30 dias. O envelope então embutido vencia em 2026-11-16 e, depois disso, todo build instalado recusaria o catálogo e mostraria "Games unavailable right now". Em paralelo, 8 dos 16 primeiros downloads vieram dos EUA e várias artes do catálogo eram material de terceiros.
- **Decisão:**
  1. iOS e Android carregam o catálogo embutido como **payload JSON puro**, sem `signatureBase64`, `issuedAt` nem `expiresAt`. A integridade vem da assinatura de código da Apple e do Google; o catálogo não é baixado nem cacheado.
  2. O leitor (`RemoteCatalogVerifier.decodeBundled`, iOS e Android) valida somente tamanho (≤ 128 KiB), schema 3 e regras de negócio (regiões AWS GameLift permitidas, rotas, perfis, ids, artes). `verifyAndDecode` permanece apenas como legado de testes.
  3. A fonte única é `worker/catalog/catalog-v3.canonical.js`; `catalog-v3.candidate.json`, `DebugCatalogBase.json` e `catalog-base.json` são idênticos byte a byte, garantido por teste do Worker. Não há mais passo externo de assinatura.
  4. O catálogo passa a ter **54 jogos** (`catalog-v3-2026.10.18.1`), com Clash Royale, Pokémon UNITE, Genshin Impact, Mobile Legends: Bang Bang, Delta Force e Standoff 2 para o mercado dos EUA. A referência continua regional AWS; a baliza é escolhida pela menor latência UDP entre todas as regiões (Decisão 90), nunca pelo país.
  5. Artes que reproduziam material de terceiros foram substituídas por artes originais do LagCheck (15 imagens, 1376×768): Marvel Snap, Squid Game: Unleashed, Tacticool (capa de álbum de outra franquia), Roblox (logo), Star Wars: Hunters, Overwatch 2, Super Mega Baseball 4, Legacy: Steel & Sorcery e Dungeons & Dragons: Dark Alliance, além das seis dos jogos novos. Nenhuma arte tem texto, logo ou personagem de franquia.
- **Não-escopo:** Worker (nenhum endpoint novo), score, veredito, motor UDP, publicação, upload de loja e o site `web/`.
- **Pendências:** reimplantar o Worker para parar de servir as artes antigas; o site `web/` ainda usa `roblox.jpg` e outras imagens próprias; remover `verifyAndDecode` e as telas mortas de resultado (`resultView(result:)` e `DeepCheckResultView`) em limpeza futura; validar em aparelho, em rede dos EUA, o veredito e a escolha da baliza. Testes de schema 2 do catálogo, um teste de DeepCheck e os testes de UI de localização já falhavam antes desta decisão.
- **Critérios de aceite:** catálogo carregado sem data de validade em qualquer data; Worker, iOS e Android byte-idênticos; testes de catálogo, Worker e Android verdes; build iOS verde.

#### Decisão 107

- **Data:** 21 de outubro de 2026.
- **Título:** Jogos: vitrine completa e contexto automático validado.
- **Status Atual:** **Vigente (implementado localmente; runtime pendente).** Substitui da Decisão 102 somente o recorte que escondia jogos sem contexto iPhone.
- **Frentes envolvidas:** Luiz (decisão), Giam (aceite), Marco (orquestração), Renan (experiência), Rian (clientes) e Breno (validação).
- **Problema:** o catálogo embutido já validava 54 jogos, mas a vitrine mostrava somente os 23 que tinham contexto iPhone. Para quem sabe que o LagCheck mede a rota pelo telefone, a lista parcial reduz descoberta sem tornar a promessa mais clara.
- **Decisão:**
  1. A aba **Jogos** mostra todo jogo com ao menos um contexto disponível no mercado resolvido pelo catálogo; não filtra a descoberta por plataforma.
  2. Um toque continua sem seletor intermediário. O cliente resolve somente um contexto publicado e disponível: plataforma preferida válida, iPhone quando disponível ou, sem ele, a plataforma válida do catálogo. Não inventa uma rota, não converte console/PC em iPhone e não cai silenciosamente em outro jogo.
  3. Quando o contexto resolvido for externo ao iPhone, a jornada e o resultado mantêm a plataforma visível e identificam a leitura como estimativa feita pelo iPhone naquela rede. Não assumem que o equipamento usa Wi-Fi ou cabo, nem chamam a métrica de ping real do jogo.
  4. A mudança preserva JSON, schema, arte editorial, regiões, rotas, score, veredito, histórico, Worker, telemetria, anúncios e ações nativas. iOS e Android usam seus resolvedores já validados; não há endpoint, persistência nem alteração de regra.
- **Critérios de aceite:** os 54 jogos válidos aparecem em Jogos no mercado BR/US correspondente; busca encontra um título sem contexto mobile e seu toque abre Check com a plataforma resolvida; títulos com iPhone continuam usando-o; resultado externo traz plataforma e aviso de estimativa; PT-BR e inglês, busca, favoritos, anúncio e alvos de toque não regressam. Build/teste, simulador/emulador e aparelho físico permanecem evidências distintas.

#### Decisão 108

- **Data:** 25 de outubro de 2026.
- **Título:** Analytics do funil iOS com Firebase, exclusão local e privacidade mínima.
- **Status Atual:** **Implementado; DebugView validado no simulador; aparelho físico pendente.** Em 25 de outubro de 2026, o filtro de tráfego de desenvolvedor foi ativado no GA4 e o DebugView recebeu `game_selected`; `first_open`, `session_start` e `user_engagement` vieram do SDK. O simulador não executa o Check, portanto não prova os eventos de início e desfecho do diagnóstico.
- **Frentes envolvidas:** Luiz (autorização), Marco (produto), Camillo (arquitetura), Renan (prova) e Giam (aceite).
- **Decisão:** o app iOS principal passa a enviar ao Firebase somente os eventos do funil `game_selected`, `lagcheck_started`, `lagcheck_completed`, `lagcheck_inconclusive`, `lagcheck_cancelled`, `result_viewed` e `retest_started`. Os únicos parâmetros são jogo, plataforma, região, tipo de rede, classe do resultado, duração e motivo terminal quando existir; IP, SSID, BSSID, identificadores de hardware, endereços de destino e amostras brutas seguem proibidos. Eventos automáticos do Firebase não são replicados pelo app. A telemetria atual do Worker permanece sem mudança e continua sujeita ao seu contrato; Firebase não cria endpoint, banco nem serviço próprio do LagCheck.
- **Exclusão de testes:** Debug não coleta por padrão. A validação deliberada no DebugView depende de argumentos de execução e de filtro de tráfego de desenvolvedor no GA4. Uma chave persistente, local à instalação e sem login desliga todos os destinos de analytics para o aparelho do proprietário; ela é acionada por deep link interno e não aparece na interface pública. A coleta começa desativada no plist e só é habilitada depois que a preferência local é lida, reduzindo a janela do primeiro evento. A exclusão acionada pela primeira vez em uma instalação já aberta não apaga nenhum evento que ela possa ter enviado antes.
- **Privacidade e limites:** sem ATT, IDFA, personalização de anúncios, user ID, vinculação entre apps ou alteração de UMP. Antes de distribuição, política pública e App Privacy do App Store Connect devem refletir o archive real e a coleta efetiva do Firebase e do AdMob/UMP.
- **Critérios de aceite:** build iOS resolve Firebase Core/Analytics somente no app principal; testes automatizados não enviam eventos; a exclusão persiste após reinício; cada diagnóstico gera no máximo um evento terminal; DebugView prova cada caminho do funil em iPhone; o console GA4 tem os parâmetros personalizados registrados e o filtro de tráfego de desenvolvedor ativo.

#### Decisão 109

- **Data:** 25 de outubro de 2026.
- **Título:** Analytics do funil Android com Firebase, variante Debug preservada e exclusão local.
- **Status Atual:** **Em implementação; validação física e DebugView pendentes.**
- **Decisão:** o Release Android envia ao Firebase `game_selected`, `lagcheck_started`, `lagcheck_completed`, `lagcheck_inconclusive`, `lagcheck_cancelled`, `result_viewed` e `retest_started`, com os mesmos parâmetros canônicos do iOS. O início só ocorre quando a medição UDP começa; cada medição tem no máximo um desfecho; resultado visto nasce após a tela aparecer. O Firebase não recebe IP, SSID, BSSID, MAC, localização, destino ou amostra bruta. Eventos automáticos do SDK não são duplicados e o Worker atual não é alterado.
- **Variants e exclusão:** `com.lagcheck.app` usa a configuração do projeto `lagcheck-analytics` apenas no Release. `com.lagcheck.app.debug` continua sem cadastro Firebase, compila sem `google-services.json` e fica com coleta desligada. A coleta do Release começa bloqueada no manifest e só é habilitada depois de ler a chave local persistente. Em Ajustes, a pessoa pode excluir ou reativar manualmente a própria instalação; não há deep link, conta ou parâmetro externo que altere a escolha. A exclusão não controla AdMob/UMP.
- **Privacidade e limites:** Firebase Analytics não coleta Advertising ID nem emite sinal padrão de personalização de anúncios. A integração não adiciona Auth, banco, Crashlytics, endpoint, dashboard ou infraestrutura paga. UMP e os anúncios continuam independentes; antes de publicar, Segurança de Dados da Play e política pública precisam ser confrontadas com o AAB real e a configuração final do GA4/AdMob.
- **Critérios de aceite:** `assembleDebug` continua passando sem um segundo cadastro Firebase; Release resolve o JSON de `com.lagcheck.app`; testes não enviam eventos; uma instalação excluída permanece excluída após reiniciar; cada caminho terminal gera um único evento; DebugView em aparelho Release e o filtro de desenvolvedor no GA4 comprovam o funil antes da publicação.

#### Decisão 110

- **Data:** 1º de novembro de 2026.
- **Título:** Avaliação manual iniciada pela pessoa em Ajustes.
- **Status Atual:** **Vigente (implementado localmente; validação em aparelho pendente).** Refina somente o gatilho manual da Decisão 77.
- **Contexto e decisão:** a linha `Avaliar o LagCheck` em Ajustes existia, mas só mostrava um aviso sem iniciar nenhuma ação. Quando a pessoa a toca, o esperado é abrir a solicitação nativa da loja. No iOS, esse toque passa a chamar diretamente o pedido do StoreKit, sem tela intermediária, texto persuasivo ou coleta adicional. Esta exceção é estritamente iniciada pela pessoa: o gatilho automático permanece idêntico ao da Decisão 77 — terceiro Check `PRONTO PARA RANKED`, espera de 1,5 s, uma solicitação por versão e cooldown de 90 dias.
- **Limites:** a Apple decide se exibe o diálogo naquele momento. O app nunca afirma que a avaliação foi mostrada nem grava esse toque como uma exibição do gatilho automático. Não há alteração no Android, em score, Check, anúncios, telemetria, Worker ou privacidade.
- **Critérios de aceite:** em iPhone físico, tocar em `Avaliar o LagCheck` abre a solicitação nativa quando o sistema a disponibilizar, sem toast enganoso e sem modal próprio; o fluxo automático continua coberto pelos testes de política e coordenação.

#### Decisão 111

- **Data:** 1º de novembro de 2026.
- **Título:** Versionamento de produto em `X.Y (build)`.
- **Status Atual:** **Vigente.** Substitui a convenção `MAJOR.MINOR.PATCH` para toda nova atribuição de versão.
- **Decisão:** a versão de produto passa a ter duas partes, `MAJOR.MINOR`, e o build inteiro crescente aparece sempre separado, no formato `X.Y (build)`. O `MINOR` avança a cada nova versão liberada, incluindo correções; o `MAJOR` fica reservado para uma mudança incompatível de promessa ou contrato. Tags passam a usar `vX.Y`; arquivos Android aceitam somente `versionName` com duas partes. Quando o release for disparado no GitHub, o build vem de `run_number + offset`: o offset inicial é 11, último build já atribuído, para que a primeira execução produza 12. Número de PR, hash de merge e tag permanecem como rastreio do código, não como versão enviada à loja.
- **Limite:** versões já atribuídas a builds não são renumeradas, para não comprometer o histórico da App Store, TestFlight ou Play. A regra vale na próxima definição de versão e build. Em Ajustes, iOS e Android mostram sempre o identificador completo disponível no binário.
- **Critérios de aceite:** documentação, scripts e defaults novos rejeitam ou não instruem `X.Y.Z`; a tela Ajustes mostra a versão e o build entre parênteses; a próxima versão destinada às lojas usa o formato novo sem reaproveitar build.

#### Decisão 112

- **Data:** 5 de novembro de 2026.
- **Título:** Duelo de Host: desafio 1v1 para Discord/WhatsApp, landing web de onboarding e expiração de 30 min.
- **Status Atual:** **Aprovada (em implementação).**
- **Frentes envolvidas:** Luiz (aprovação), Marcelo (produto), Priscila (design/UX), Camillo (arquitetura/implementação) e Renan (QA/prova real).
- **Contexto e problema:** Para acelerar a aquisição orgânica de jogadores competitivos e criar um ritual de lobby no Discord ("quem cria a sala?"), o LagCheck introduz o **Duelo de Host**. O jogador que concluiu um Check em um jogo pode desafiar um amigo diretamente via link/texto compartilhado.
- **Decisão e arquitetura (Custo Zero e Paridade Nativa):**
  1. **Domínio Canônico e Compartilhamento:** O domínio oficial do link é `https://lagcheck.signallq.com/vs`. Todos os dados do desafio (jogo, ping, perda de pacotes, jitter, veredito, timestamp e nick opcional) trafegam codificados no próprio link (`base64` / URL segura). Zero servidores ou bancos de dados adicionais.
  2. **TTL e expiração de 30 minutos:** O desafio é válido por exatamente 30 minutos a partir do timestamp de medição. Passado esse intervalo, o link é considerado expirado no app e na web.
  3. **Regra de Gatilho e Vitória:** Ação disponível em qualquer resultado conclusivo (`Pronto`, `Evitaria` ou `Instável`). O critério de vitória é: 1º Veredito (estabilidade e perda sob carga superam ping bruto); 2º Menor latência P50 em caso de empate.
  4. **Paridade Nativa iOS e Android:** Implementado com contratos espelhados no iOS (SwiftUI, SwiftData/UserDefaults) e no Android (Kotlin, Jetpack Compose, DataStore/Room). Em ambos, abrir o link exibe confirmação em 1 toque ("Aceitar e Medir") e histórico registra o badge de duelo. Exportação suporta texto formatado pro Discord e imagem gerada do card de placar.
  5. **Jornada de onboarding (sem o app instalado):** Na web em `lagcheck.signallq.com/vs`, exibe a tela de confronto em Dark Competitive UI, botão direto para baixar nas lojas (App Store e Play Store) e resposta de W.O. para colar na call.
- **Limites e privacidade:** Sem conta, sem login e sem rastreamento de IP ou dados pessoais; cumprimento estrito da regra do custo zero; sem anúncios extras fora das superfícies autorizadas.
- **Critérios de aceite:** O link gera o payload correto sob `lagcheck.signallq.com/vs`; suites de teste iOS (`swift test`) e Android (`./gradlew test`) cobrem codificação, expiração de 30 min e resolução de vitória; UI em SwiftUI e Compose respeita o design system sem bordas em cards.

#### Decisão 113

- **Data:** 5 de novembro de 2026.
- **Título:** Home Cockpit com Gauge Circular e Check de Conexão Geral (Refinamento por Jogo em 1 Toque).
- **Status Atual:** **Vigente (Aprovada por Luiz).** Refina a jornada das Decisões 50 e 56.
- **Frentes envolvidas:** Luiz (aprovação), Marcelo (produto), Priscila (design/UX), Camillo (arquitetura/implementação) e Renan (QA/prova real).
- **Contexto e problema:** A jornada atual do LagCheck exige obrigatoriamente a seleção de um jogo para realizar uma medição. No entanto, muitos jogadores abrem o app no lobby apenas para responder à pergunta fundamental: *"como está a minha conexão agora pra jogar online?"*. Exigir um jogo como protagonista na Home criava fricção desnecessária.
- **Decisão e experiência:**
  1. **Gauge Circular Protagonista no centro da Home:** A Home adota o componente oficial `HomeCircularPulseGaugeHero` (arco em Roxo Gamer `#7C3AED` e ondas dinâmicas de pulso esportivo). O centro do gauge é estritamente minimalista, contendo apenas a ação **"TESTAR"** em destaque, sem poluição de kickers ou rótulos secundários didáticos.
  2. **Check de Conexão Geral:** Tocar no Gauge inicia imediatamente o diagnóstico de Conexão Geral, medindo repouso e carga UDP para a infraestrutura de referência regional mais próxima de menor latência e maior estabilidade (`sa-east-1` em SP para o Brasil).
  3. **Preservação da Atmosfera e DNA do App:** A pílula de rádio local (`Wi-Fi 5 GHz · 18 ms`) permanece no topo e a linha de último resultado verificado (`● PRONTO PARA RANKED · há X min`) fica logo abaixo do gauge, mantendo 100% da identidade Dark Competitive UI.
  4. **Refinamento por Jogo em 1 Toque:** Na seção inferior da Home, um carrossel horizontal compacto (`TESTAR POR JOGO`) exibe os títulos favoritos e recentes. Tocar no card de um jogo dispara instantaneamente a medição direcionada para os servidores daquele jogo específico (zero fricção no lobby).
  5. **Histórico e Duelo de Host:** O resultado do Check Geral é registrado no histórico local como "Conexão Geral" e suporta a criação de "Duelo de Host" 1v1 para comparar a rota pura entre amigos na call.
  6. **Paridade Nativa Obrigatória:** Implementação espelhada em SwiftUI (iOS 17+) e Jetpack Compose (Android API 26+).
- **Critérios de aceite:** No iOS e no Android, a Home renderiza o Gauge Circular com "TESTAR" no centro; tocar no gauge dispara o Check Geral na rota regional de referência; tocar em um jogo no carrossel mede o jogo específico; o resultado do Check Geral aparece no histórico e gera link de Duelo de Host válido; testes de unidade e compilação passam 100%.

#### Decisão 114

- **Data:** 7 de novembro de 2026.
- **Título:** Protótipo interno Windows (Compose Desktop sobre o `core` do Android).
- **Status Atual:** **Em avaliação (protótipo, não publicável).** Windows **não** é alvo oficial; não há loja, anúncio, telemetria nem release.
- **Frentes envolvidas:** Luiz (aprovação do protótipo), Marcelo (produto), Camillo (implementação).
- **Contexto e problema:** Jogador de PC hoje usa o celular como estimativa. Medir do próprio PC removeria essa margem, mas muda a promessa e a regra de score para PC.
- **Decisão:** Criar `android/desktop/` (Kotlin JVM + Compose Desktop) que reaproveita `core:session`, `core:network`, `core:catalog` e `core:domain` sem duplicar regra. Mede a região genérica do catálogo embarcado com `Platform.PC`. Sem anúncio, histórico, widget, Wi-Fi/rádio e telemetria.
- **Fora de escopo:** publicação (Microsoft Store/MSI assinado), taxa de loja ou certificado, receita, regra de score específica para PC, mudança no Worker.
- **Design system e navegação do protótipo:** documentados em [`docs/09-design-system-windows.md`](./09-design-system-windows.md). Tokens idênticos à Dark Competitive UI; navegação por barra lateral (Início, Jogos, Histórico, Ajustes), adaptação desktop da tab bar de 2 abas do mobile. Telas: Início (anel "TESTAR"), Jogos (busca), Check, Resultado, Histórico (só na sessão), Ajustes e galeria de componentes (`--ds`).
- **Pendências de decisão antes de virar produto:** público (lobby vs. jogador de PC), receita sem AdMob, custo único da Microsoft Store, nova regra/versão de score para PC com vetores e revisão de Iury.
- **Evidência:** compila; `./gradlew :desktop:runCli` executou 60 probes UDP + carga HTTP reais num Mac e devolveu `READY`, ping ~19 ms, perda 0%. **Não validado em Windows** (firewall, VPN, múltiplos adaptadores) nem a janela desktop foi inspecionada visualmente.

#### Decisão 115

- **Data:** 7 de novembro de 2026.
- **Título:** Identidade visual do protótipo Windows com ativos editoriais locais aprovados.
- **Status Atual:** **Em avaliação (protótipo, não publicável).** Refina somente a apresentação da Decisão 114; Windows continua fora do alvo oficial.
- **Frentes envolvidas:** Luiz (direção), Marcelo (produto), Priscila (fidelidade visual), Camillo (implementação) e Renan (prova).
- **Contexto e problema:** a primeira adaptação desktop preservou cor e anel, mas continuou distante do Android por trocar a wordmark por texto, usar glifos genéricos na navegação e omitir as artes editoriais que dão contexto aos jogos.
- **Decisão:** o desktop passa a empacotar e exibir somente os ativos locais já aprovados no Android: wordmark oficial, artes editoriais autorais de jogos e a linguagem dos ícones de navegação. A Home usa a arte editorial como atmosfera e nos atalhos de jogos; Jogos e Histórico usam miniatura quando ela estiver disponível. Ícones da barra lateral seguem o desenho da navegação Android, não caracteres Unicode.
- **Guardrails:** nenhuma arte, logo, personagem ou capa de terceiro é criada ou baixada; não há URL, refresh remoto, Worker, telemetria, anúncio ou custo novo. Se faltar um ativo local compatível, a tela mantém o fallback neutro do LagCheck. A UI não inventa leitura de rádio, Wi-Fi, adaptador ou métrica.
- **Critérios de aceite:** a wordmark renderizada é o ativo oficial, cada arte exibida corresponde ao recurso editorial local aprovado, a navegação não usa glifos tipográficos genéricos, Home/Jogos/Histórico mantêm leitura e foco por teclado, e build/capturas passam sem alterar Check, score ou veredito.

#### Decisão 116

- **Data:** 7 de novembro de 2026.
- **Título:** Windows (protótipo Compose Desktop): acabamento premium, mapa de rota com ping animado e verificação de atualização.
- **Status Atual:** **Em avaliação (protótipo, não publicável).** Refina as Decisões 114 e 115; Windows continua fora do alvo oficial e não há loja, release, anúncio nem telemetria. Autorizada por Luiz em conversa.
- **Publicação (7 de novembro de 2026):** por pedido expresso de Luiz, a prévia **`windows-v0.1.0`** foi publicada em https://github.com/gmmattey/lagcheck/releases/tag/windows-v0.1.0 (instalador `.exe`, `.msi` e checksums; sem assinatura de código; não marcada como prerelease nem como "latest" para não competir com iOS e Android), o `lagcheck-site` foi publicado com a página `/windows/` e o endpoint `GET /v1/approx-location`, e o repositório está público. Windows continua **fora do alvo oficial**.
- **Frentes envolvidas:** Luiz (direção), Marcelo (produto), Priscila (fidelidade visual), Camillo (implementação e Gate do atualizador), Renan (prova visual), Breno (validação).
- **Contexto:** o protótipo `android/desktop/` já existe e usa as artes editoriais do Android (Decisão 115). Luiz quer visual premium dentro do design system do Android (inspiração NVIDIA App e Razer Synapse, sem fugir da Dark Competitive UI), a fonte Google Sans Flex, sem pills clássicas, o mapa de detecção de região com ping animado e a verificação de atualização na abertura. A especificação visual é o protótipo HTML `design-system/prototypes/windows-premium/` (apenas referência; código de produto é Compose Desktop).
- **Decisão (visual):** tipografia Google Sans Flex embarcada (corpo e títulos), mono do sistema para métricas; estado e veredito como marcador com barra lateral colorida e texto mono, **sem pill arredondada**; seções separadas por linha fina, sem card por bloco, sem vidro; tiles de jogo com a arte editorial já embalada (as 51 artes do Android; nenhuma arte nova) e degradê de leitura; microinterações de 150 a 250 ms com `cubic-bezier(.2,0,0,1)`, hover e foco completos, transições de tela, indicador de navegação animado; respeitar Reduzir movimento. Sombra só no botão principal e no toast. Nenhuma mudança em Check, score, veredito ou regras do `core`.
- **Decisão (mapa):** mapa de pontos desenhado em Compose (grade pré-gerada do Natural Earth 110m, domínio público, embarcada) mostrando "Você" até a região medida, com pacotes animados **somente durante a medição real**, refletindo as sondas reais (enviada, voltou com RTT, perdida). Posição do usuário: cidade aproximada **pelo IP**, obtida pelo endpoint do `lagcheck-site` (ver abaixo), nunca GPS. Sem reserva por fuso: se a consulta falhar, estiver desligada em Ajustes ou o endpoint do site ainda não estiver publicado, o mapa mostra só a região medida, sem o pino "Você". A fase de "testar várias regiões" só aparece se o `core` realmente medir várias regiões; sem isso, o mapa mostra apenas a região selecionada. Nada é simulado como medição.
- **Decisão (atualização):** única exceção aos guardrails de rede da Decisão 115: uma consulta HTTPS por abertura (no máximo uma a cada 6 horas) a um manifesto ou API pública de releases, sem login, sem identificação do usuário, sem telemetria e sem custo. A fonte fica numa constante **vazia por padrão**: sem fonte, o recurso é inerte e a UI não promete atualização. Modo semiautomático (padrão): faixa "Nova versão X.Y" com Atualizar agora e Depois; baixa o instalador, confere SHA-256 (e só executa se bater) e abre o instalador. Modo automático (opt-in): baixa e confere em segundo plano e instala somente ao fechar o app, com aviso, nunca durante um check. Apenas HTTPS, lista fechada de hosts, sem downgrade, sem elevação silenciosa; falha de rede nunca aparece como erro nem trava a abertura. A UI diz "verificado por checksum", não "assinado". Por decisão de Luiz (7 de novembro de 2026), a fonte é **GitHub Releases do próprio repositório `gmmattey/lagcheck`, tornado público nessa data**, consultado sem login em `GET /repos/gmmattey/lagcheck/releases`, filtrando as tags `windows-vX.Y.Z` (o repositório também tem releases de iOS e Android); o instalador esperado é o asset `LagCheck-Windows-{versão}-x64-setup.exe` com o SHA-256 no campo `digest` do asset ou em um arquivo `.sha256` da mesma release. Antes de abrir o repositório foi feita varredura de segredos (nenhum token, chave privada, webhook ou keystore no histórico); permanecem versionadas as duas chaves de API de cliente do Firebase (iOS e Android), que devem ser restringidas por pacote/bundle no Google Cloud. Publicar uma release do Windows continua exigindo autorização expressa de Luiz.
- **Decisão (localização por IP, endpoint do site):** por escolha de Luiz, a posição vem de **um único endpoint novo no `lagcheck-site`** (o Worker da landing em `lagcheck.signallq.com`, repositório `gmmattey/sites`, pasta `sites/lagcheck/`): `GET /v1/approx-location`, que devolve apenas cidade, país e latitude/longitude **arredondadas a 0,5°** (cerca de 50 km), derivadas dos dados que a própria Cloudflare já entrega no pedido (`request.cf`), sem custo e sem terceiro. O **Worker `nolaggy-deep-check` não é alterado** (Luiz decidiu não publicar nele). O endpoint **não grava, não registra e não repassa** IP nem localização, não usa cookie, responde `Cache-Control: no-store` e `404` sem corpo quando a Cloudflare não informar a posição; não interfere em `/v1/click`, `/v1/visit`, `/v1/waitlist` nem nas demais rotas `/v1/*`. O cliente guarda a cidade em cache local por 24 h, mostra o ajuste "Localização aproximada" em Ajustes (desligá-lo remove o pino "Você" e nenhuma consulta é feita) e nunca envia a posição a lugar nenhum. A mudança é só código no repositório do site: **publicar o site é uma etapa separada, feita por Luiz**; enquanto não publicado, o cliente trata a ausência como "sem localização" e o mapa mostra só a região medida.
- **Decisão (telemetria):** por escolha de Luiz, o Windows passa a enviar o **mesmo funil** do Firebase do iOS e do Android (Decisões 108 e 109): `game_selected`, `lagcheck_started`, `lagcheck_completed`, `lagcheck_inconclusive`, `lagcheck_cancelled`, `result_viewed` e `retest_started`, com os mesmos parâmetros canônicos (jogo, plataforma, região, tipo de rede, classe do resultado, duração e motivo terminal) definidos em `android/app/src/main/kotlin/com/lagcheck/android/analytics/ProductAnalytics.kt`. Os dados vão para o **mesmo projeto Firebase/GA4 `lagcheck-analytics`** (que já cobre iOS, Android e web), em **mais um stream dedicado ao Windows** (tipo web, para obter ID de medição `G-...`; nome sugerido `lagcheck-windows`), para segmentar o Windows sem poluir os streams existentes. O app só lê o ID e o segredo por configuração de build. Como o SDK do Firebase Analytics não tem versão para JVM/desktop, o envio é pelo **GA4 Measurement Protocol** (HTTPS `POST` a `www.google-analytics.com/mp/collect`), a partir do próprio app, sem passar pelo Worker e sem alterá-lo. `client_id` é um UUID aleatório local da instalação, sem conta, sem `user_id`, sem Advertising ID, sem personalização de anúncios; o IP é visto pelo Google como em qualquer pedido HTTP, como já ocorre no Firebase dos apps móveis. Nunca vão IP, SSID, BSSID, MAC, localização, destino, amostra bruta, nome do PC ou do usuário. Cada medição gera no máximo um evento de desfecho; o início só ocorre quando a medição UDP realmente começa; `result_viewed` só depois da tela aparecer. Windows reporta `platform=pc` junto às demais checagens de PC (sem campo novo de origem; a separação por plataforma é a do stream do GA4).
- **Telemetria: padrão e controle.** Em build empacotado a coleta fica **ligada por padrão**, com aviso curto na primeira abertura, chave "Enviar dados de uso anônimos" em Ajustes (desligar interrompe tudo imediatamente e persiste) e botão para gerar um novo ID de instalação. Builds de desenvolvimento (`gradlew run`, `shots`, testes) **não coletam**. O ID de medição e o segredo da API do GA4 **não ficam no repositório**: entram por propriedade de build ou variável de ambiente e, **sem eles, a telemetria é inerte** (nenhuma chamada). Criar o stream do GA4 e o segredo é ação de Luiz; antes de qualquer distribuição, a política de privacidade e o texto de dados coletados precisam refletir o Windows. Falha, timeout (3 s) ou ausência de rede nunca bloqueia medição, score, resultado nem histórico, e nunca aparece como erro.
- **Limites:** continuam proibidos publicar (inclusive o site), criar release, qualquer mudança no Worker `nolaggy-deep-check`, GPS, telemetria fora desta decisão, anúncio e custo novo. Windows não vira alvo oficial por esta decisão.
- **Critérios de aceite:** `./gradlew :desktop:compileKotlin` e testes do módulo verdes; capturas (`:desktop:shots`) das telas Início, Jogos, Check (com o mapa), Resultado, Histórico e Ajustes; teste do comparador de versão, do filtro de tags/manifesto, de resposta malformada e rede ausente sem travar, de checksum divergente que bloqueia a execução, e de fonte vazia que não chama a rede; Reduzir movimento remove pacotes e pulsos; telemetria: payload canônico por evento, um único desfecho por medição, nenhum evento com a coleta desligada, em build de desenvolvimento ou sem ID/segredo, nenhuma chamada nos testes, exclusão persistente após reiniciar, e ausência de IP/SSID/localização/destino no payload; testes do endpoint do site (cidade e coordenadas arredondadas, ausência de `cf`, sem log nem corpo extra, regressão de `/v1/click` e das demais rotas `/v1/*`); nenhuma chamada fora da lista de hosts; as artes exibidas são as já aprovadas (Decisão 44).

#### Decisão 117

- **Data:** 7 de novembro de 2026.
- **Título:** Design system: mapa por plataforma e divergências abertas entre tokens, iOS, Android e Windows.
- **Status Atual:** **Vigente.** Documenta o que o código faz e aplica os alinhamentos aprovados por Luiz em 7 e 8 de novembro de 2026: texto terciário `#606873`, `LagCheckRadius`, `LagCheckSpacing` e cores fixas. Validado por compilação e testes unitários; sem conferência visual em aparelho.
- **Frentes envolvidas:** Luiz (direção), Priscila (fidelidade visual), Camillo (código) e Renan (conferência).
- **Contexto e problema:** `design-system/tokens/` e `DESIGN.md` eram de 27 de setembro e não cobriam Android nem Windows. Uma comparação com o código em 7 de novembro mostrou cores, espaçamento e raio alinhados no iOS, e divergências nos outros dois.
- **Decisão:** `design-system/tokens/platforms.json`, `design-system/DESIGN.md` (seção Plataformas) e `design-system/components.md` (mapa por plataforma) passam a registrar como cada plataforma implementa os tokens. Em conflito vale, nesta ordem: decisão registrada, `tokens/*.json`, código.
- **Divergências (todas resolvidas em 7 e 8 de novembro de 2026):** (1) ~~texto terciário~~ **resolvida em 7 de novembro de 2026**: Luiz aprovou `#606873` nas três plataformas; `tokens/colors.json` e `NLColor.swift` passaram de `#555E6C` para `#606873` (contraste 3,45:1 sobre o fundo; continua abaixo de 4,5:1 e fica restrito a metadados); (2) ~~raios do Android~~ **resolvidos em 8 de novembro de 2026**: Luiz aprovou alinhar ao token mais próximo. Novo `LagCheckRadius` (`xs` 4, `sm` 8, `md` 13, `lg` 17, `xl` 26, `pill`), 67 usos trocados em 18 arquivos; os raios de 2 e 4 dp viram `xs`, 6, 9 e 10 viram `sm`, 12 e 14 viram `md`, 18 e 20 viram `lg`, 22 e 24 viram `xl`. Maior mudança visual: 4 dp. (3b) ~~espaçamento e cores fixas~~ **resolvidos em 8 de novembro de 2026**: Luiz aprovou estender a escala. `LagCheckSpacing` no Android (meios passos 6, 10, 14 e 18, mais 36 e 40; valores soltos foram para o degrau mais próximo), 297 usos trocados em 22 arquivos. Cores: `Border`, `Panel` e `Good` no lugar de literais; verde dos gráficos de Detalhes de `#34D399` para `#22C55E`; 'Não pronto' do PDF do iOS de `#EF4444` para o Coral Solar `#FF5A36`; marcas de terceiros em `LagCheckBrandColors` e `NLBrandColor`; paleta do `ShareCanvas` e sombra de ação derivadas de `NLColor`; (3) ~~fonte do Android~~ **resolvida em 8 de novembro de 2026**: já estava decidida na Decisão 80 (Google Sans Flex como única família, algarismos tabulares); faltava o design system registrar, e `tokens/typography.json` e `DESIGN.md` agora mostram a fonte de cada plataforma; (4) ~~navegação~~ **resolvida em 7 de novembro de 2026**: o código estava certo. As Decisões 80 (Android) e 98 (iOS) já definiam 4 destinos, e o Windows usa barra lateral (Decisão 116). Foram corrigidos `AGENTS.md` (e o `CLAUDE.md`, que aponta para ele), `docs/01`, `docs/05`, `docs/09` e `docs/README.md`; (5) ~~cores fixas no iOS~~ **resolvidas** junto com o item 3b. Exceções que ficam: 16 tons de cinza do `LagCheckPDFExporter` e `Color.white`/`Color.black` do sistema. Com isso todas as divergências da Decisão 117 estão resolvidas.
- **Guardrails:** novas mudanças de valor visual em app exigem aprovação e comparação com o protótipo. Cor de terceiros só entra por `LagCheckBrandColors` (Android) ou `NLBrandColor` (iOS).
- **Critérios de aceite:** `platforms.json` é JSON válido e cada divergência cita o arquivo de origem; os links do `design-system/` e de `docs/` não quebram.

#### Decisão 118

- **Data:** 11 de novembro de 2026.
- **Título:** Windows: a Home passa a ser a biblioteca de jogos instalados; o diagnóstico acompanha o jogo e nunca o bloqueia.
- **Status Atual:** **Em implementação (protótipo, não publicável).** Refina as Decisões 114, 115 e 116. Windows continua fora do alvo oficial; nenhuma publicação, release ou instalador sem autorização expressa de Luiz.
- **Frentes envolvidas:** Luiz (direção), Marcelo (produto), Priscila (experiência), Camillo (implementação) e Renan (prova).
- **Contexto e problema:** a Home do protótipo abria como painel de diagnóstico. Na prática o jogador abre o app para achar e iniciar o jogo; a checagem de rede é um complemento. Além disso, a primeira versão da biblioteca (com nome interno ORBIT) trazia jogos de demonstração misturados aos instalados, um Hero fixo em um jogo que a pessoa pode nem ter, verde-lima fora do design system e nenhum sistema de imagens.
- **Decisão (produto):**
  1. A Home mostra os jogos realmente instalados no computador, com o jogo em destaque (Hero), busca, filtros, favoritos e recentes. Sem jogo instalado, estado vazio. **Nenhum jogo fictício ou de demonstração aparece na biblioteca de produção.**
  2. O nome do produto é **Lagcheck**. O nome interno anterior não aparece em interface, documentação vigente, tokens, classes ou arquivos novos. O único vestígio permitido é o nome do arquivo antigo de preferências, lido para migrar favoritos sem perda.
  3. Prioridade do Hero: último jogo iniciado pelo Lagcheck, depois último executado (só com dado confiável do launcher), depois instalado mais recentemente (quando a data existe), depois o primeiro por título. Considera apenas jogos instalados. Escolha manual do usuário prevalece.
  4. A ação primária (Jogar) usa o Roxo Gamer do design system. O verde-lima foi removido.
  5. Navegação mantida: Biblioteca, Catálogo, Histórico e Ajustes. Não se cria a aba "Ferramentas" (otimização de driver, NVIDIA e overclock estão fora do escopo).
- **Decisão (diagnóstico contextual, a implementar na Etapa 4):** o jogo sempre abre primeiro e sem esperar o diagnóstico. Preferência de três estados: automático ao clicar em Jogar (mediante consentimento explícito), somente manual (padrão) e desligado. O diagnóstico automático mede **só o repouso** (latência, jitter e perda UDP), em segundo plano, sem fase de carga e sem teste de velocidade, para não disputar banda com o jogo. Regras de compatibilidade: jogo com endpoint homologado recebe diagnóstico específico; jogo online sem endpoint recebe apenas o diagnóstico geral, identificado como tal; jogo offline não recebe diagnóstico. Nada roda por apenas selecionar ou visualizar um jogo. O motor de medição, o score e o veredito **não mudam**; muda apenas qual sessão (só repouso) o app pede ao motor.
- **Decisão (dados da biblioteca):** favoritos, último iniciado e jogos conhecidos ficam em arquivo local próprio, separado do resultado do scan. Launcher inacessível nunca apaga dado do usuário. Identificadores de jogo são estáveis (`steam_<appid>`, `epic_<AppName>`).
- **Decisão (imagens, a implementar na Etapa 3):** `GameArtworkResolver` independente de interface, com capa vertical, imagem horizontal e ícone. Fontes em ordem: plataforma original (quando acessível e permitido), cache local dos launchers, SteamGridDB como complemento opcional e **adiado**, e por fim a miniatura neutra do Lagcheck com o nome do jogo. Nunca imagem gerada por IA. Cache em disco e memória com limite, download assíncrono, falha de rede sem efeito sobre a biblioteca. Nenhuma chave de serviço externo entra no repositório. Esta decisão **amplia** os guardrails da Decisão 115 (sem URL nem download) apenas para o download de arte oficial dos launchers, uma vez por imagem, sem enviar dado pessoal. Confirmada por Luiz em 11 de novembro de 2026 (opção de baixar as imagens, com o cache do cliente Steam como primeira tentativa).
- **Guardrails:** sem fork do Playnite; sem backend de biblioteca, conta nova, otimização de driver ou overclock; sem Worker novo nem custo recorrente; o motor UDP e o catálogo local não são alterados; nenhuma coleta nova de telemetria.
- **Critérios de aceite:** biblioteca vazia mostra estado vazio; nenhum jogo de demonstração em produção; favoritos e último iniciado sobrevivem a fechar e abrir o app; migração dos favoritos antigos sem perda; Hero obedece à prioridade; testes unitários da biblioteca verdes; capturas das telas atualizadas. Diferenciar sempre o que foi executado do que depende de Windows físico (scan com launchers reais, lançamento, DPI, desempenho com biblioteca grande).
- **Andamento:** Etapas 0 e 1 (renome, remoção dos jogos de demonstração, biblioteca vazia, Hero por prioridade, persistência) e Etapa 2 (reconciliação do scan, jogos conhecidos, deduplicação, suporte de rede pelo catálogo) implementadas, com 51 testes unitários da lógica verdes em 11 de novembro de 2026. Etapa 3 (imagens) implementada, com 88 testes unitários da lógica verdes. Etapas 4 a 6 pendentes.
- **Regras das imagens (Etapa 3):** ordem de busca: cache do app, cache do cliente Steam neste PC (`appcache/librarycache`, formato antigo e novo) e, só então, a imagem oficial no CDN da Steam (`cdn.cloudflare.steamstatic.com` e `shared.fastly.steamstatic.com`), tentando capa vertical (`library_600x900`) e banner (`library_hero`). Epic, Xbox e jogos manuais não têm endereço público previsível e ficam com o cache local ou a miniatura neutra com o nome do jogo; SteamGridDB segue adiado. Segurança do download: só HTTPS, só os dois hosts acima, sem seguir redirecionamento, sem cookie, User-Agent genérico (`LagCheck`), 8 s de limite, 5 MB por imagem, conferência do cabeçalho do arquivo (JPEG, PNG ou WebP), no máximo 3 downloads simultâneos e um só pedido por imagem mesmo que várias telas peçam ao mesmo tempo. Cache em disco com teto de 200 MB (remove as menos usadas) e decodificadas em memória com teto de ~96 MB. Imagem que não existe é lembrada por 7 dias; falha passageira por 15 minutos; nada disso trava a biblioteca. Controles do usuário em Ajustes ("Baixar imagens dos jogos", ligado por padrão; desligado, só usa o que já está no PC) e "Atualizar imagem" no destaque de cada jogo. Nenhuma imagem é gerada por IA.
- **Regras da reconciliação (Etapa 2):** só varredura bem-sucedida de um launcher pode marcar jogo como não instalado; launcher não encontrado, disco com biblioteca desconectada, manifesto ilegível e varredura incompleta preservam o jogo como estava. Jogo sumido continua conhecido (com favorito e histórico) e não pode ser iniciado. A Home abre no filtro "Instalados". Cópias do mesmo jogo em plataformas diferentes (mesmo título normalizado ou mesma pasta) aparecem uma vez, com preferência Steam, Epic, Xbox, manual. O diagnóstico de um jogo vem do catálogo local por casamento exato (id de loja verificado ou nome), nunca por trecho de título; o que não casa recebe só diagnóstico geral. Isso corrige o mapeamento anterior, que tratava qualquer título com "call of duty" como Warzone e qualquer título contendo "rust" como Rust.

#### Decisão 119

- **Data:** 11 de novembro de 2026.
- **Título:** Windows: interface WinUI 3 e motor de diagnóstico compartilhado.
- **Status Atual:** **Em implementação (protótipo, não publicável).** A interface Windows será migrada integralmente para WinUI 3 a pedido de Luiz; não transforma Windows em alvo oficial nem autoriza distribuição.
- **Decisão:** preservar o motor Kotlin/JVM compartilhado com Android como fonte única para sessão, catálogo, rede, score e veredito. A interface Windows consome esse motor por uma fronteira local versionada, sem duplicar regras de diagnóstico, sem novo serviço de rede e sem Worker adicional. A implementação Swift atual do iOS permanece como está; sua eventual unificação é trabalho separado, não implícito nesta migração.
- **Escopo:** manter Biblioteca, Catálogo, Histórico, Ajustes, Check e Resultado, o comportamento e os dados existentes, as regras da Decisão 118, os tokens e a acessibilidade. A interface anterior permanece preservada até a nova passar pelos gates. Sem alteração de score, protocolo UDP, catálogo, políticas ou custos.
- **Aceite:** compilação e testes do núcleo e da ponte; provas de versão, cancelamento, erro e sessão única; capturas e interação real de todas as telas; comparação de resultados do motor, dados e funcionalidades existentes; validação em Windows de escala, teclado, jogos reais, instalação e atualização antes de qualquer distribuição. Não confundir implantação local com publicação.

#### Decisão 120

- **Data:** 12 de novembro de 2026.
- **Título:** Reorganização estrutural do repositório em camadas de produtos e pastas canônicas.
- **Status Atual:** **Vigente.** Aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (aprovação), Marcelo (enquadramento e orquestração), Camillo (migração e automações) e Renan (testes e conformidade).
- **Contexto e problema:** o repositório possuía uma assimetria estrutural na raiz: o código do iOS (`Sources/`, `Tests/`, `project.yml`, `Nolaggy.xcodeproj`, `Secrets/`) ficava esparramado na raiz, enquanto Android e Windows possuíam diretórios próprios (`android/`, `windows/`). Pastas de marketing, store, release e design-system também competiam na raiz com documentação e scripts, gerando desorganização visual e arquitetural.
- **Decisão:** migrar o repositório para uma estrutura monorepo minimalista por camadas de produto (mantendo na raiz apenas `apps/`, `shared/`, `docs/`, `AGENTS.md` e `README.md`):
  - `apps/`:
    - `ios/`: código nativo Swift, testes, projeto Xcode e manifesto `project.yml` (XcodeGen).
    - `android/`: código nativo Kotlin/Compose e protótipo desktop.
    - `windows/`: protótipo WinUI 3 (C#).
    - `worker/`: Cloudflare Worker `nolaggy-deep-check` (/v1/load e /v1/telemetry).
  - `shared/`:
    - `design-system/`: Dark Competitive UI, tokens de cor, tipografia e assets.
    - `distribution/`: `store/` (metadados App Store e Google Play), `marketing/` e `release/` (chaves de upload locais e bundles).
    - `scripts/`: automações de release e validação.
  - `docs/`: documentação técnica, especificações e `NOTICE.md`.
  - `.github/`: acolhe os markdowns de governança comunitária (`CONTRIBUTING.md`, `SECURITY.md`).
- **Guardrails:** nenhuma funcionalidade de rede, catálogo, score ou veredito foi alterada; os scripts de release e validação continuam funcionando sem quebrar CI/CD ou compilação local.
- **Critérios de aceite:** `xcodegen generate` e build iOS bem-sucedidos em `apps/ios/`, suíte do worker com 59/59 testes passando, testes do Android `:core:domain:test` verdes, script `validate_store_assets.py discover` detectando plataformas corretamente.

#### Decisão 121

- **Data:** 12 de novembro de 2026.
- **Título:** Verificação automática de versão e atualização transparente no Android (APK direto e Loja).
- **Status Atual:** **Vigente.** Solicitada e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (direção), Marcelo (produto e aceite), Camillo (arquitetura e implementação), Priscila (experiência e Dark Competitive UI) e Renan (testes e conformidade).
- **Contexto e problema:** Jogadores no Android frequentemente obtêm o app por sideload/download direto de APKs gerados nos releases do GitHub, além dos que instalam via Google Play Store. Sem mecanismo de auto-update, quem usa o APK fica com versões defasadas e sem as melhorias contínuas de diagnóstico de rota.
- **Decisão (arquitetura e fluxos):**
  1. **Detecção da Origem de Instalação (`InstallerDetector`):**
     - O app identifica se a instalação veio da Google Play Store (`com.android.vending`) ou de sideload/APK direto (instalador nulo, gerenciador de pacotes, navegador ou adb).
  2. **Fluxo de APK Direto / Sideload (`GitHubReleaseFeed` + `ApkDownloader` + `ApkInstaller`):**
     - Consulta automática de versão contra os releases públicos do GitHub (`gmmattey/lagcheck`) ao abrir o app (com debounce de 1h) ou manual em Ajustes/Configurações.
     - Comparação semântica de versões (`VersionComparer` suportando `major.minor.patch` e `-b<buildNumber>`).
     - Pop-up nativo (`UpdateDialog`) em **Dark Competitive UI** apresentando a nova versão, tamanho e notas.
     - Ao autorizar ("ATUALIZAR AGORA"), o download do APK é realizado de forma transparente em segundo plano com indicador de progresso e salvo no cache (`updates/lagcheck-update.apk`).
     - Ao concluir, invoca a instalação nativa do sistema via `FileProvider` (`ACTION_VIEW`). Caso a permissão `REQUEST_INSTALL_PACKAGES` ainda não tenha sido concedida pelo usuário nas configurações do Android, direciona com 1 toque para autorização antes de prosseguir e retoma a instalação ao retornar ao app (`ON_RESUME`). **Isolamento de manifest (atualizado em `v1.3-b14`):** `REQUEST_INSTALL_PACKAGES` é declarada apenas em `src/debug/AndroidManifest.xml` e `src/directApk/AndroidManifest.xml` (ativada somente quando `shared/scripts/android-release.sh` gera APK direto com `-Plagcheck.allowApkSelfUpdate=true`), mantendo o `.aab` da Google Play sem a permissão; `ApkInstaller.canInstallPackages` trata `SecurityException` sem fechar o app.
     - Contingência com link direto para download via navegador caso o usuário prefira.
  3. **Fluxo de Loja / Google Play Store (`PlayStoreUpdateManager`):**
     - Integração com a API oficial Google Play In-App Updates (`com.google.android.play:app-update-ktx:2.1.0`).
     - Suporte a download transparente / flexível do Google Play e contingência com redirecionamento para a página oficial do app (`market://details?id=com.lagcheck.app` / fallback web).
  4. **Proteção da Experiência Gamer:**
     - O pop-up de atualização nunca interrompe uma medição ativa (`Screen.Measurement` ou `Screen.RegionalSelection`); aguarda a conclusão ou cancelamento do teste.
     - Botão "Verificar atualizações" disponível em Ajustes com texto localizado em PT-BR, EN e ES.
- **Critérios de validação e aceite:**
  - Testes unitários puros cobrindo parser de releases, comparador de versões, detecção de instalador e máquina de estados (`VersionComparerTest`, `GitHubReleaseParserTest`, `InstallerDetectorTest`, `AppUpdateCoordinatorTest`).
  - Suíte completa `:app:testProductionDebugUnitTest` e `:app:testValidationReleaseUnitTest` passando sem falhas.
  - Conformidade visual com os tokens da Dark Competitive UI e textos registrados em `UiStrings.kt`/`ScreenStrings.kt`.

#### Decisão 122

- **Data:** 12 de novembro de 2026.
- **Título:** Windows (WinUI 3): suporte multi-idioma nativo (PT-BR, EN e ES) com detecção de sistema e seletor em Ajustes.
- **Status Atual:** **Vigente.** Solicitada e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (aprovação), Marcelo (enquadramento e aceite), Camillo (arquitetura e implementação), Priscila (copy gamer e tom de produto) e Renan (testes e conformidade).
- **Contexto e problema:** O app no Windows está migrando para WinUI 3 (Decisão 119) e o Compose Desktop será descontinuado. A nova interface em WinUI 3 precisava de suporte nativo a múltiplos idiomas (Português do Brasil, Inglês e Espanhol), respeitando a identidade do produto (`docs/07-voz-do-produto.md`) e a Decisão 64 ("O Gamer Não Lê"), sem exibir chaves técnicas vazias nem travar a interface.
- **Decisão (arquitetura e internacionalização):**
  1. **Serviço Central de Localização (`LocalizationService` e `Strings`):**
     - Chave canônica baseada no texto em PT-BR (mesmo padrão adotado com sucesso no Android via `UiStrings.kt`).
     - Fallback seguro para PT-BR em chaves desconhecidas ou não traduzidas (garantia de zero tela em branco e zero chaves técnicas expostas).
     - Detecção automática da cultura do sistema operacional (`CultureInfo.CurrentUICulture` mapeando `pt` para PT-BR, `en` para EN, `es` para ES e outras línguas para PT-BR).
     - Persistência da preferência manual em `%LOCALAPPDATA%/LagCheck/ui_settings.json` (independente e desacoplado do protocolo de motor backend).
     - Evento reativo `LanguageChanged` que notifica todas as páginas ativas e a Shell para re-renderização instantânea.
  2. **Card de Idioma em Ajustes (`SettingsPage`):**
     - Seletor em ComboBox com 4 opções: Sistema (Padrão), Português (Brasil), English e Español.
     - Troca em tempo real de toda a interface sem necessidade de reiniciar o executável.
  3. **Cobertura 100% das Telas do WinUI 3:**
     - `ShellPage`: sidebar retrátil, barra superior, rodapé de hardware e tooltips.
     - `HomePage`: cockpit hero, vereditos semânticos, estados vazios e ações rápidas.
     - `LibraryPage`: contagem de jogos, busca, ordenações, pílulas de filtros e cards.
     - `DiagnosticPage`: estágios de medição, telemetria ao vivo, coluna de resultado e seções de voz, streaming e NAT.
     - `HistoryPage`: registros de sessões, filtros e avisos locais.
     - `GameDetailsPage`, `CatalogPage`, `UnavailableLibraryPage` e `DiagnosticUnavailablePage`.
- **Critérios de validação e aceite:**
  - Testes unitários puros em `LagCheck.WinUI.Tests/LocalizationTests.cs` cobrindo completude das chaves (208 entradas traduzidas), integridade dos placeholders (`{0}`), fallbacks e mapeamento de culturas.
  - Testes de domínio `:core:domain:test` verdes (100% de sucesso).
  - Testes do Cloudflare Worker com 59/59 asserções verdes.
  - Zero dependência quebrada ou impacto no motor de medição de rede e rotas.

#### Decisão 123

- **Data:** 13 de novembro de 2026.
- **Título:** Mapa de medição nativo igual ao site, localização aproximada por IP e pré-leitura regional em todo Check do iOS.
- **Status Atual:** **Vigente (implementado localmente; validado em simulador iOS e emulador Android com rede real; aparelho físico pendente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Camillo (implementação), Priscila (fidelidade visual), Renan (testes).
- **Decisão:**
  1. `RouteMapController` (iOS `NolaggyDesign`, Android `core:designsystem`) é porta direta de `RouteMap` do site (`pages/lagcheck/src/lib/map/route-map.ts`): varredura dos servidores candidatos, câmera com suavização exponencial (`k = 1 - exp(-dt·3,2)`) que sai da visão geral e se aproxima da região escolhida (zoom ≤ 3,4), uma sonda por resposta UDP real (ida 420 ms, volta `clamp(RTT·8, 300, 700)` ms, até 6 em voo), rótulos sem sobreposição e quadros só enquanto há movimento. A varredura usa os envios e respostas reais da pré-leitura regional; nada se move sem evento do motor.
  2. Telas: escolha do servidor e medição (proporção 4:3) e resultado (16:10, câmera se aproximando da rota, sem sondas porque a medição terminou; inconclusivo não ganha mapa). Raio 13, borda de 1 px, fundo `#0B0D10`.
  3. "Você" vem da localização aproximada pelo IP no endpoint público do site `GET https://lagcheck.signallq.com/v1/approx-location` (o mesmo do site e do Windows; cidade e coordenadas arredondadas a 0,5°, cerca de 50 km). Consulta só ao iniciar um check, sem cookies, sem cache HTTP, sem cabeçalho de identificação, limite de 3 s e resultado mantido só em memória. Se falhar, usa o país configurado no aparelho; sem país conhecido, mostra "Localização aproximada indisponível". Nenhum Worker, endpoint ou serviço novo; o Worker `nolaggy-deep-check` não muda.
  4. iOS: todo Check (Home, Jogos, deep link, detalhes do jogo, duelo, repetir) passa pela pré-leitura regional dentro da própria tela do Check, como o Android já fazia, cumprindo a Decisão 90 (referência pela menor latência UDP). Antes, esses caminhos mediam direto a região padrão do catálogo. Sem rede real (fixtures e testes de interface no simulador; desde 12/12/2026 o simulador em DEBUG usa a rede do Mac por padrão) o Check mede direto, como antes.
  5. Correção: `fitCamera` passa a dividir os dois eixos pela largura, como o site.
- **Pendências:** validar em iPhone e Android físicos; revisar as declarações de privacidade das lojas (o IP chega ao servidor do site para devolver a localização aproximada, que não é guardada nem vinculada ao usuário).
- **Critérios de aceite:** testes do controlador (iOS 23, Android 18), do cliente de localização (3 + 3) e suítes completas verdes nas duas plataformas; protótipo Windows compilando.

#### Decisão 124

- **Data:** 13 de novembro de 2026.
- **Título:** Nova logo nos apps, ícones e lojas.
- **Status Atual:** **Vigente (implementado localmente; envio às lojas pendente).** Pedida pelo Luiz.
- **Decisão:** a logo oficial passa a ser a publicada no site em 10 de novembro de 2026: símbolo "L + check" com órbita (`shared/design-system/assets/brand/lagcheck-mark.svg`) e wordmark "Lagcheck" (`wordmark-primary.svg`), copiados sem alteração de `gmmattey/landings/pages/lagcheck/src/assets/brand/`. Substitui o símbolo da Decisão 91 e a regra de wordmark em minúsculas da Decisão 25 (o nome do produto continua LagCheck no texto).
- **Aplicação:** ícone do app iOS (claro, escuro e tingido), App Clip, ícone adaptativo Android (fundo, frente na zona segura de 66 dp, monocromático e legado redondo), wordmark nas telas iOS/Android e nos cards de compartilhamento, ícones de loja (`shared/distribution/store/app-store/icon-1024.png` sem alfa e `shared/distribution/store/google-play/icon-512.png`) e ativos do design system. O ícone só posiciona o símbolo oficial sobre o fundo grafite do ícone anterior; tudo é gerado por `shared/scripts/generate-brand-icons.py`.
- **Fora do escopo / pendências:** ícones alternativos do Android com mascote (`ic_launcher_cheer/thumbs/wink`), wordmarks monocromáticas, favicon e apple-touch-icon do site (ainda com o símbolo anterior, no repositório `landings`), screenshots e feature graphic das lojas, protótipo Windows. Envio às lojas exige autorização explícita.

#### Decisão 125

- **Data:** 13 de novembro de 2026.
- **Título:** Tipografia unificada com o site (Barlow, Barlow Semi Condensed e Chakra Petch) no Android e no iOS.
- **Status Atual:** **Vigente (implementado localmente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** iOS e Android passam a usar a mesma trinca tipográfica definida no `DESIGN.md` do site (`lagcheck.signallq.com`):
  1. **Títulos e vereditos:** **Barlow Semi Condensed** (Bold 700 / ExtraBold 800).
  2. **Corpo, botões, listas e navegação:** **Barlow** (Regular 400 / Medium 500 / SemiBold 600), aplicada também como família padrão do tema no Android para evitar fallback em Roboto.
  3. **Métricas, números de telemetria e rótulos técnicos:** **Chakra Petch** (SemiBold 600, com algarismos tabulares).
- **Substituições:** substitui a exceção de Google Sans Flex no Android (Decisão 80) e as fontes nativas SF no iOS. As fontes e licenças OFL são empacotadas nos módulos de design system das duas plataformas (`apps/android/core/designsystem` e `apps/ios/Sources/NolaggyDesign`).
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, com conferência visual das telas no emulador Android e no simulador iOS.

#### Decisão 126

- **Data:** 13 de novembro de 2026.
- **Título:** Raios de canto de CTAs e cards alinhados ao site (`12 px`) no Android e no iOS.
- **Status Atual:** **Vigente (implementado localmente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** os tokens de raio em `shared/design-system/tokens/radius.json`, `LagCheckRadius` (Android) e `NLRadius` (iOS) passam a seguir a escala do CSS do site (`global.css`):
  - `sm = 8`: miniaturas, capas e métricas;
  - `md = 12`: cards e campos (antes `13`);
  - `lg = 12`: botões de ação primária / CTAs (antes `17`, e no Android `PrimaryButton` usava `percent = 50` em formato de pílula);
  - `xl = 26`: bottom sheets;
  - `pill = 999`: pílulas de status e veredito.
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 127

- **Data:** 13 de novembro de 2026.
- **Título:** Home unificada 1:1 com Gauge limpo (sem arte de fundo) + Card do último check.
- **Status Atual:** **Vigente (implementado localmente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** remove o banner ilustrado `HeroTopGames` do topo da Home no Android e no iOS, deixando o gauge circular `TESTAR` sobre o fundo puro `#0B0D10`. Logo abaixo do gauge, a linha solta do último resultado passa a ser um **card clicável** (`12 px`, borda `1 px`, fundo `Surface`) com o veredito, tempo relativo e métricas de ping/jitter em Chakra Petch (ou estado vazio discreto quando não há check), seguido pelos Favoritos (teto de 4 + `+ Adicionar`).
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 128

- **Data:** 13 de novembro de 2026.
- **Título:** Profundidade por camadas tonais e sombra em vez de linhas de contorno.
- **Status Atual:** **Vigente (implementado localmente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** substitui linhas de contorno (`border`/`stroke`) em cards, slots, filtros e botões secundários das 4 telas principais (Início, Jogos, Histórico e Ajustes/Configurações) por hierarquia de profundidade tonal (`#0B0D10` fundo → `#15181E` Surface → `#1E232B` Panel) e sombra suave no Android e no iOS.
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 129

- **Data:** 13 de novembro de 2026.
- **Título:** Gauge da Home como mostrador de telemetria (órbita fina + ticks + núcleo elevado).
- **Status Atual:** **Superada pela Decisão 130.**

#### Decisão 130

- **Data:** 13 de novembro de 2026.
- **Título:** Home com Hero retangular estilo site (título + CTA `12 px` em Roxo Gamer), sem gauge circular.
- **Status Atual:** **Vigente (refinada pela Decisão 131).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** remove o gauge circular da Home no Android e no iOS e adota a mesma linguagem direta do site: card Hero em `#15181E` (`12 px`, profundidade por sombra, sem contorno) com título `PRONTO PRA RANKED?` em Barlow Semi Condensed ExtraBold e botão primário retangular `TESTAR AGORA` (`12 px`) em Roxo Gamer `#7C3AED`, seguido pelo card do último check e pelos Favoritos.
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 131

- **Data:** 13 de novembro de 2026.
- **Título:** Home com busca em pílula, Hero unificado com último check, trilhos 3:4 (Favoritos + Populares) e tab bar em pílula no Android.
- **Status Atual:** **Vigente (refinada pela Decisão 132).** Aprovada pelo Luiz a partir do plano inspirado na referência visual enviada.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** evolui a Home no Android e no iOS em paridade 1:1 com: (1) barra de busca flutuante em pílula no topo que abre o catálogo de Jogos; (2) card Hero unificado (`12 px`, gradiente `#1E232B`→`#15181E` com glow sutil `#7C3AED` e sombra, zero contorno) contendo a pílula clicável do último check em **Chakra Petch**, título `PRONTO PRA RANKED?` e botão `TESTAR AGORA`; (3) dois trilhos horizontais de pôsteres verticais `3:4` (`114 x 152`, raio `12 px`, sombra) para **Seus Favoritos** (`Ver todos ›`) e **Populares** (`Ver todos ›`, até 6 jogos do catálogo excluindo `generic_gaming` e favoritos); e (4) tab bar flutuante em pílula (`#15181E` com sombra e item ativo em `#7C3AED` branco) no Android, mantendo a `TabView` nativa no iOS.
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 132

- **Data:** 13 de novembro de 2026.
- **Título:** Hero da Home em carrossel deslizante com arte de fundo e veredito limpo (sem dados técnicos).
- **Status Atual:** **Vigente (implementado localmente).** Aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** transforma o Hero da Home no Android e no iOS em um carrossel horizontal com arte de fundo e gradiente escuro para legibilidade: (1) sem jogos específicos testados no histórico, exibe slide único com a arte da home do site (`home_hero_default`), título `PRONTO PRA RANKED?` e CTA `TESTAR AGORA`; (2) com 1 a 3+ jogos testados, exibe os últimos até 3 jogos únicos testados como slides deslizantes (com troca automática a cada 5 segundos quando houver 2 ou mais jogos, pausando/reiniciando na interação manual), cada um com sua arte editorial ao fundo, o nome do jogo em destaque, botão `TESTAR AGORA` para retestar aquele jogo e pílula superior clicável mostrando **somente o veredito** do último teste daquele jogo (sem ping, jitter ou métricas técnicas).
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 133

- **Data:** 13 de novembro de 2026.
- **Título:** CTA do Hero da Home em pílula com anel externo translúcido e seta circular.
- **Status Atual:** **Superada pela Decisão 144.** Pedida e aprovada originalmente pelo Luiz; substituída pelo `PrimaryButton` compacto sólido em `#7C3AED` (`12 dp/pt`).
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação Android/iOS), Renan (validação).
- **Decisão:** adapta o CTA `TESTAR AGORA` do card Hero da Home no Android e no iOS para o formato em pílula com gradiente Roxo Gamer (`#8B5CF6` → `#7C3AED` → `#6D28D9`), brilho/sombra luminosa, ícone circular branco com seta `→` em `#7C3AED` à direita e um anel externo fino translúcido (`4 px` de respiro) contornando o botão. Os demais `PrimaryButton` do app seguem em `12 px`.
- **Critérios de aceite:** builds e testes unitários passando no Android e no iOS, e conferência visual no emulador/simulador.

#### Decisão 134

- **Data:** 14 de novembro de 2026.
- **Título:** Motor diagnóstico único em Kotlin Multiplatform para iOS, Android, Windows e site.
- **Status Atual:** **Em implementação.** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Camillo (engenharia), Iury (regra), Renan (validação).
- **Contexto:** a auditoria de 14/11/2026 encontrou três implementações da mesma regra (Swift no iOS, Kotlin no Android/desktop/Windows e TypeScript em `@sites/speedtest` no site), já divergentes entre si (vereditos diferentes para a mesma amostra, versão `readiness-v2.1` existente só no site).
- **Decisão:**
  1. O módulo `apps/android/core/domain` vira Kotlin Multiplatform (`commonMain`) com alvos `jvm` (Android, desktop e `engine-host` do Windows), `iosArm64` + `iosSimulatorArm64` (XCFramework `LagCheckEngine`) e `js` (pacote ES module com tipos TypeScript para o site). É a **única** implementação de score, veredito, causas, recomendações, padrões de pico, carga, watchdog de amostra, seleção regional e Wi-Fi/gateway.
  2. iOS: `NolaggyDomain` mantém os tipos Swift públicos (persistência SwiftData/Codable e UI não mudam), mas cada avaliador passa a ser fachada fina que chama o XCFramework. Nenhuma regra numérica fica em Swift.
  3. Windows: o WinUI continua consumindo o motor pelo `engine-host` (JVM). Nada muda no C#.
  4. Site: consome o pacote JS gerado (copiado para o monorepo do site por script, sem registro npm público). `@sites/speedtest` deixa de conter regra. Medição vinda do site (HTTPS no navegador) entra no motor como fonte `WEB_HTTPS`, e o motor **não calcula nada que dependa de UDP** para essa fonte: sem LagCheck Score, sem perda de pacotes, sem pacotes fora de ordem e sem gateway. Latência, jitter, picos e carga usam os mesmos limites do perfil e o resultado é sempre estimativa. O NAT medido pelo navegador entra como `NatSource.BROWSER_ESTIMATE` e só é exibido como estimativa, como o site já faz. O site continua dizendo que o teste UDP existe só nos apps.
  5. Transporte (sockets UDP, HTTP de carga, gateway, rádio) continua nativo em cada plataforma. O motor só recebe amostras.
  6. Paridade é garantida por vetores normativos em `commonTest` (`apps/android/core/domain/src/commonTest/kotlin/com/lagcheck/domain/vectors/`), executados no `jvmTest`, no `iosSimulatorArm64Test` e no `jsTest`.
  7. **Casos de uso (`use-cases-v1`):** voz e chamadas, streaming ao vivo, cloud gaming e as categorias de jogo (FPS, BR, MOBA, luta, casual) que hoje vivem em `pages/lagcheck/src/lib/lagcheck/categories.ts` e `media.ts` do site passam para o motor, **com os números atuais do site sem alteração**. Entradas: P50, jitter, Δ sob carga, `uploadMbps` opcional, NAT opcional com origem e fonte da medição. Upload continua medido nativamente (hoje só no site, por HTTP); sem upload, streaming sai como "upload não medido". Medir upload nos apps exige nova rota no Worker e nova decisão. A leitura de voz pelo gateway (`VoiceChatSuitabilityEvaluator`) fica como complemento local quando houver gateway observável. **Pendente com o Iury:** harmonizar os limites das categorias com os perfis do score (hoje "BR" tem duas réguas).
- **Não escopo:** mudar o protocolo UDP, o catálogo, o Worker, as rotas, as políticas de anúncio ou publicar qualquer build.
- **Critérios de aceite:** `:core:domain:allTests` verde nos três alvos; Android, desktop e `engine-host` compilando; iOS compilando e com `NolaggyDomainTests` verde contra o XCFramework; site com `vitest` verde usando o pacote gerado; nenhuma regra numérica restante em Swift ou TypeScript.

#### Decisão 135

- **Data:** 14 de novembro de 2026.
- **Título:** Correções da auditoria do motor: plano de 60 probes, carga contínua, carga v3, picos v2 e veredito v3.
- **Status Atual:** **Em implementação.** Revisão de regra feita no PR #99 (aprovada com ressalvas; números de carga refinados pela Decisão 136). Teste em aparelho real pendente: os apps não são distribuídos antes dele. O site (medição do navegador, sem UDP) pode ir ao ar antes.
- **Frentes envolvidas:** Luiz (decisão), Iury (regra), Camillo (engenharia), Renan (validação).
- **Contexto:** auditoria de 14/11/2026. Com 30 probes, 1 pacote perdido virava 3,33% e derrubava para `EU EVITARIA RANKED AGORA`; conexão que desabava sob carga saía `PRONTO PARA RANKED` com nota 100; a carga era um único download de 10 MB; picos isolados derrubavam o veredito contra a spec 6.2; limites de carga do código e da spec divergiam; o watchdog do iOS nunca recebia timeouts.
- **Decisão (escolhas do Luiz):**
  1. **Plano de amostragem v2 (`sample-quality-v2`):** 60 probes por fase, 1 a cada 500 ms (último envio aos 29,5 s), timeout individual de 2 s, drenagem até 32 s. Mínimo de **20** respostas válidas por fase (mesma proporção de 1/3). Perda = `timeouts / 60 × 100` (1 pacote = 1,67%). Watchdog: 4 timeouts seguidos nos 6 primeiros probes; ≥ 70% de perda nos 10 primeiros; 6 timeouts seguidos em qualquer ponto depois. Os timeouts vencidos alimentam o watchdog em tempo real nas duas plataformas.
  2. **Perfis:** pesos, faixas e guardrails do score não mudam; a nova semântica de amostra gera as versões `pilot-2026.11.14.1`, `mobile-realtime-2026.11.14.1` e `casual-realtime-2026.11.14.1`. O motor aceita a versão anterior (`*-2026.09.08.1`) vinda do catálogo empacotado ou remoto só como compatibilidade, sempre avalia com a regra atual e grava a versão atual no histórico. Catálogo e Worker não mudam.
  3. **Conexão que desaba sob carga = inconclusivo:** se a carga HTTP transferiu bytes e a série UDP sob carga tem menos de 20 respostas válidas, ou o watchdog aborta na carga, o check inteiro é `INCONCLUSIVO` (`poorSampleQuality`), sem nota. Se o HTTP falhou sem transferir nada, vale o repouso, sem conclusão sobre carga (spec 5.3).
  4. **Carga contínua (`load-transfer-v2`):** a carga dura a janela de envio da fase (30 s). Em Wi-Fi, 2 downloads paralelos de `/v1/load` (10 MB cada), reiniciados até a janela fechar, com teto de 6 requisições e 60 MB por check. Em rede móvel, 1 download com teto de 10 MB (o mesmo texto do consentimento). Chegar ao prazo com bytes recebidos conta como carga medida; “indisponível” só quando nenhum byte chegou.
  5. **Carga v3 (`deep-load-impact-v3`), código e spec convergidos** (os números normativos da Decisão 55 valem; lacunas preenchidas com os valores que estavam no código). Comparações sempre `≥`. Δ = carga − repouso, mínimo 0.

     | Perfil | Leve | Material | Severo |
     | --- | --- | --- | --- |
     | Battle Royale | ΔP50 ≥ 5 ms | ΔP50 ≥ 15 ms, ou Δjitter ≥ 10 ms, ou Δperda > 0%, ou Δspikes ≥ 2 | ΔP50 ≥ 35 ms, ou Δjitter ≥ 20 ms, ou Δperda ≥ 2%, ou Δspikes ≥ 4 |
     | Mobile realtime | ΔP50 ≥ 5 ms | ΔP50 ≥ 25 ms, ou Δjitter ≥ 15 ms, ou Δperda > 0%, ou Δspikes ≥ 2 | ΔP50 ≥ 50 ms, ou Δjitter ≥ 25 ms, ou Δperda ≥ 3%, ou Δspikes ≥ 5 |
     | Casual realtime | ΔP50 ≥ 5 ms | ΔP50 ≥ 40 ms, ou Δjitter ≥ 20 ms, ou Δperda ≥ 2%, ou Δspikes ≥ 2 | ΔP50 ≥ 80 ms, ou Δjitter ≥ 35 ms, ou Δperda ≥ 5% |

     Toda a UI (trilha, achados, recomendações) usa só o tier v3; o corte fixo de +20 ms (`deep-load-impact-v1`) deixa de decidir qualquer coisa e só alimenta a nota de bufferbloat descritiva.
  6. **Picos v2 (`spike-pattern-v2`):** calculado pelo motor em toda avaliação, na ordem de envio, com os limites de spike do próprio perfil. Recorrente = ≥ 3 spikes ou 2 spikes numa janela de 5 probes consecutivos. Spike severo isolado nunca leva a `EU EVITARIA RANKED AGORA`: no máximo `CONDIÇÕES INSTÁVEIS` (coerente com o guardrail de nota 74). `EU EVITARIA` por picos só com padrão recorrente e ≥ 2 severos.
  7. **Veredito v3 (`readiness-v3.0`):** um único caminho de avaliação para tela, histórico, Home e widget em todas as plataformas, com as mesmas entradas. Margem de confiança: não aplicada no veredito (é o comportamento que já estava na tela do iOS e no Android); a confiança média continua só como rótulo de estimativa. Cauda elevada exige razão ≥ 1,8, P95 − P50 ≥ 20 ms e P95 > 45 ms em todo lugar (veredito e causas). Recomendação que atribui o problema à rota/operadora exige gateway comprovadamente estável; com gateway não observável, o texto fala de “rota até o destino”, sem culpar operadora (Decisão 50).
  8. **Gateway:** precisa de ≥ 3 respostas válidas em 5 para virar `Stable` ou `Degraded` (spec 5.2.2); abaixo disso é `Unobservable`.
  9. **iOS sem gateway não deduz o Wi-Fi:** a trilha mostra o Wi-Fi como ativo, nunca como “instável” inferido da rota remota.
- **Risco conhecido:** o check passa de ~34 s para ~64 s. Um tempo maior pode reduzir a conclusão do check; medir no funil depois do lançamento.
- **Critérios de aceite:** vetores normativos (incluindo DLI2-01 a DLI2-06, um pacote perdido em 60, carga que desaba, dois picos severos isolados, P50 95 ms) passando nos alvos JVM, iOS e JS; teste de aparelho do Renan em Wi-Fi e rede móvel antes de qualquer distribuição.

#### Decisão 136

- **Data:** 14 de novembro de 2026.
- **Título:** Perda de pacotes calibrada por estatística: carga v4 e recomendação presa ao guardrail.
- **Status Atual:** **Em implementação.** Definida a pedido do Luiz (“usar as métricas ideais; pesquise e defina”) após a revisão de regra do PR #99.
- **Frentes envolvidas:** Luiz (pedido e delegação), Iury (regra), Camillo (engenharia).
- **Contexto:** com 60 probes, a revisão do PR #99 achou dois problemas. (1) A recomendação “evite ranked” disparava com perda > 1%, então 1 pacote perdido (1,67%) saía como `PRONTO PARA RANKED` nota 92 junto de “evite ranked”, nos três perfis. (2) Na carga, `Δperda > 0%` fazia 1 único timeout em 30 s rebaixar uma conexão perfeita para nota 74.
- **Evidência:**
  - **Estatística (binomial, n = 60):** uma conexão boa, com 0,5% de perda aleatória, perde ≥ 1 pacote em 26,0% dos checks, ≥ 2 em 3,7% e ≥ 3 em 0,3%. Com 1% de perda real: 45,3%, 12,1% e 2,2%. Uma perda real de 5% gera ≥ 2 pacotes em 81% dos checks e ≥ 3 em 58%; de 8%, ≥ 3 em 87%. Portanto 1 pacote não distingue ruído de problema; 2 pacotes separam bem; 3 só aparecem por acaso em menos de 1 a cada 300 checks bons.
  - **Referências públicas:** o Cloudflare AIM (score de jogos do speed.cloudflare.com) dá nota cheia com perda < 1%, metade de 1% a 5% e zero acima de 5% (segundo fonte secundária; o código do score não foi lido). O bufferbloat.net trata como sob controle o aumento de latência sob carga abaixo de 15–25 ms e como bufferbloat acima de 50 ms, o que confirma os cortes de ΔP50 já vigentes (material 15 ms e severo 35 ms no BR). O estudo do WPI com Unreal Tournament 2003 achou que perdas nos níveis comuns da internet não afetam o desempenho de forma mensurável, enquanto a latência afeta. Não há norma única de perda para jogos competitivos: os guias variam de < 0,1% a 2%.
- **Decisão:**
  1. **`deep-load-impact-v4`:** a perda sob carga passa a ser contada em pacotes a mais que o repouso, no plano de 60 (`round(Δperda × 60 / 100)`). Material = **2 pacotes** (3,33%) em todos os perfis. Severo = **3 pacotes** (5%, a linha de nota zero do AIM) no Battle Royale; **4 pacotes** (6,67%) no mobile e no casual, que toleram mais. ΔP50, Δjitter e Δspikes não mudam.
  2. **Picos no casual:** o severo ganha `Δspikes ≥ 6`, mantendo a ordem de tolerância entre os perfis (BR 4, mobile 5, casual 6). Antes, o casual não tinha critério de picos no severo.
  3. **`recommendations-v2`:** `AVOID_RANKED` usa o mesmo guardrail de perda do perfil que derruba o veredito (BR 3%, mobile 5%, casual 3%), vindo do motor via `policy().lossGuardrailPercentage`. Veredito e recomendação nunca se contradizem.
  4. **Repouso sem mudança:** os guardrails de perda do score continuam. No BR, 2 pacotes perdidos (3,33%) levam a `EU EVITARIA RANKED AGORA`: perda nessa faixa só ocorre por acaso em 3,7% das conexões boas, e o perfil é competitivo.
- **Critérios de aceite:** vetores `V135-02`, `REC-01` a `REC-03`, `DLI3-07` e `DLI4-01` a `DLI4-06` passando por JVM, iOS e JS, verificando juntos veredito, nota, tier e recomendações. Teste de aparelho do Renan em Wi-Fi e rede móvel antes de distribuir.

#### Decisão 137

- **Data:** 14 de novembro de 2026.
- **Título:** Windows: priorizar artes oficiais de maior resolução disponíveis.
- **Decisão:** para capas e banners dos jogos instalados, priorizar a imagem oficial compatível de maior resolução disponível entre as fontes suportadas da própria loja e os arquivos locais. A preferência de Luiz refina a ordem fixa de fontes da Decisão 118: com downloads habilitados, uma imagem local válida pode ser comparada às alternativas oficiais remotas antes da seleção.
- **Limites:** respeitar a opção de downloads desligados, os limites de rede e cache e a miniatura neutra em caso de falha. A arte permanece local ao PC do usuário e não é incluída no repositório ou instalador. Formatos cuja resolução não possa ser identificada só podem ser usados como alternativa; não se presume que todas as lojas forneçam variantes maiores.
- **Evidência:** implementação e validação dependem dos testes e de verificação em execução; esta decisão não autoriza publicação.

#### Decisão 138

- **Data:** 14 de novembro de 2026.
- **Decisão:** a pedido de Luiz, os fundos estruturais escuros das telas do Windows passam a preto total (`#000000`), refinando a cor de fundo anterior para essa plataforma.
- **Limites:** preservar contraste, foco e diferenciação dos painéis e controles. As artes dos jogos na Home continuam sem filtro ou escurecimento, conforme a orientação de Luiz. Esta decisão não altera iOS, Android, score ou publicação.

#### Decisão 139

- **Data:** 14 de novembro de 2026.
- **Título:** CTA principal da Home WinUI no formato do Hero Android/iOS.
- **Status Atual:** **Em revisão visual.** O formato foi pedido por Luiz; o acabamento apresentado foi reprovado e precisa de nova revisão.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação WinUI), Renan (validação).
- **Decisão:** a ação principal do Hero da Home WinUI passa a usar pílula de 48 px, com 4 px de respiro dentro de anel translúcido, gradiente Roxo Gamer (`#8B5CF6` → `#7C3AED` → `#6D28D9`), brilho e seta roxa em círculo branco à direita, como Android e iOS. Ela mantém o rótulo localizado `JOGAR AGORA` e continua somente abrindo o jogo instalado; `Checar conexão`, demais CTAs, imagens, diagnóstico e navegação não mudam.
- **Critérios de validação e aceite:** o CTA preserva clique, estado desabilitado, foco de teclado, nome acessível e traduções PT-BR/EN/ES; build e testes WinUI passam; conferência visual em Windows garante o anel, seta e contraste sobre a arte da Home.

#### Decisão 140

- **Data:** 14 de novembro de 2026.
- **Título:** Componente único para CTAs principais do WinUI.
- **Status Atual:** **Vigente (implementado localmente; validação visual pendente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Priscila (design system), Camillo (implementação WinUI), Renan (validação).
- **Decisão:** o componente visual aprovado no Hero da Home é reutilizado somente em `JOGAR AGORA` de Detalhes, `TESTE AGORA` do diagnóstico e `TESTAR NOVAMENTE` do resultado: gradiente Roxo Gamer, anel de 1 px com 4 px de respiro, seta em círculo branco, foco visível e estados habilitado/desabilitado. O clique, os rótulos localizados e a lógica de cada ação permanecem os existentes. Catálogo, estado vazio, ações secundárias e destrutivas não recebem o componente.
- **Critérios de validação e aceite:** os quatro CTAs mantêm navegação e ação original, texto PT-BR/EN/ES, foco de teclado, estado desabilitado e contraste; refresh da Home não remove hover enquanto o ponteiro continua sobre o botão; build e testes WinUI passam e a revisão em Windows cobre 100%, 125%, 150% e 200% de escala.

#### Decisão 141

- **Data:** 14 de novembro de 2026.
- **Título:** Home WinUI: status de plataformas primeiro e contexto do jogo depois.
- **Status Atual:** **Vigente (em implementação; validação em Windows pendente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Priscila (design system), Camillo (implementação WinUI) e Renan (validação).
- **Contexto e decisão:** a Home WinUI deixa de concentrar a tela no Hero de um único jogo. Inspirada no ritmo de navegação de consoles, sem copiar interface, ícones, linguagem ou composição proprietária, ela passa a mostrar no topo os jogos instalados e as ações imediatas. A leitura seguinte é o status geral dos serviços das plataformas, vindo da mesma fonte do site (`/api/status`), antes do contexto do jogo selecionado.
- **Dados e ordem da tela:** o status de plataformas é uma consulta pontual ao abrir ou atualizar a Home; não há monitoramento contínuo, polling ou estado presumido. Até resposta válida, o widget informa que está consultando ou indisponível, sem chamar serviço de estável, online ou normal. Depois do status geral, a Home pode mostrar apenas widgets sustentados por dados locais reais: galeria de capturas do próprio usuário expostas pelo launcher, calendário da atividade que o launcher de fato informar e o gráfico `HISTÓRICO DE CHECKS` do jogo selecionado. O calendário não coleta atividade adicional e ausência de dado nunca significa dia sem jogo. Para o gráfico sobreviver ao uso do app, cada Check válido passa a gerar uma entrada local mínima vinculada ao id estável do jogo, com o horário e os valores já medidos necessários para a leitura. Não são coletados dados sensíveis extras, não há envio novo nem recuperação retroativa de sessões anteriores. O gráfico usa somente essas entradas válidas do jogo selecionado; com poucas entradas, mostra apenas a última medição, sem unir pontos ou criar tendência. Não há datas, médias, previsão ou leitura de estabilidade inventadas. Ausência de dado remove ou torna o widget indisponível; não cria capturas, atividade ou tendência fictícias.
- **Limites:** a arte do Hero continua sem gradiente, véu ou escurecimento, como definido para a Home Windows. `JOGAR AGORA` segue abrindo o jogo instalado e nunca espera uma consulta ou um Check. O diagnóstico continua manual e contextual, conforme a Decisão 118. O gráfico não cria score, veredito, coleta sensível, envio, monitoramento contínuo ou histórico retroativo. A Home não altera score, veredito, motor UDP, catálogo, Worker, telemetria, permissões, arte no repositório nem o status de protótipo não publicável do Windows.
- **Organização dos widgets:** a pedido de Luiz, ficam à direita das informações do jogo em uma grade horizontal com até duas linhas; um widget pode ocupar duas linhas ou até duas colunas. Em largura reduzida, a grade passa abaixo do jogo, sem sobrepor o nome nem as ações.
- **Critérios de validação e aceite:** a ordem visual prioriza jogos, ações e status geral, com contexto por jogo abaixo; a ausência, demora ou falha de `/api/status` não trava a Home nem inventa estado; `HISTÓRICO DE CHECKS` rejeita entradas inválidas ou de outro jogo, mantém os Checks válidos após fechar e abrir o app e mostra só a última medição quando não houver pontos suficientes para o gráfico; não há dado retroativo; cada widget só apresenta o dado disponível e textos PT-BR/EN/ES; build e testes WinUI passam; conferência em Windows cobre estado com e sem jogos, resposta disponível, indisponível e atrasada, além de 100%, 125%, 150% e 200% de escala.

#### Decisão 142

- **Data:** 14 de novembro de 2026.
- **Título:** WinUI: `Este PC` como visão geral e navegação sem sidebar.
- **Status Atual:** **Vigente (em implementação; validação em Windows pendente).** Pedida e aprovada pelo Luiz.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Priscila (design system), Camillo (implementação WinUI) e Renan (validação).
- **Decisão:** a barra lateral deixa de fazer parte da janela WinUI. O primeiro destino da navegação passa a ser `Este PC`, uma visão geral do computador com arte própria autorizada por Luiz, mantida em Downloads até a integração. A tela reúne o status de Steam, Epic Games e Xbox vindo de `/api/status`, o histórico de todas as medições válidas locais e a atividade conhecida de todos os jogos encontrados pelos launchers. A ausência, a demora ou a falha de uma fonte aparece como tal e nunca bloqueia a tela.
- **Contexto por jogo:** selecionar um jogo continua levando ao contexto daquele título, com suas ações, arte, atividade conhecida e histórico de Checks próprio. A visão geral do PC não substitui nem mistura dados de um jogo em outro.
- **Integridade dos dados:** o status de cada plataforma continua consulta pontual, sem polling ou monitoramento contínuo. O histórico geral usa somente Checks válidos persistidos localmente; atividade só aparece quando o launcher a informou. A tela não cria atividade, datas, screenshots, disponibilidade de serviço, score, veredito, média, tendência ou diagnóstico. Sem dado, apresenta estado vazio ou indisponível.
- **Limites:** esta mudança não altera o motor UDP, score, veredito, catálogo, Worker, telemetria, permissões, fontes de arte dos jogos ou o status de protótipo não publicável do Windows. A arte própria de `Este PC` não autoriza reutilizar arte de terceiros nem incluir dados pessoais.
- **Critérios de validação e aceite:** a navegação sem sidebar mantém todos os destinos acessíveis por teclado e leitor de tela; `Este PC` abre primeiro e exibe separadamente Steam, Epic Games e Xbox, histórico de Checks válidos e atividade conhecida; estado com dados ausentes, resposta atrasada e falha é honesto e não impede abrir ou jogar; a seleção de jogo preserva seu contexto próprio; textos PT-BR/EN/ES, build e testes WinUI passam; a revisão em Windows cobre 100%, 125%, 150% e 200% de escala.

#### Decisão 143

- **Data:** 15 de novembro de 2026.
- **Título:** Evolução da estabilidade de conexão no Histórico (regra única KMP, curva de ping e 4 anéis).
- **Status Atual:** **Vigente (em implementação).** Aprovada por Luiz após revisão conjunta da squad (`/grill-me`). Refina as Decisões 86, 134, 141 e 142.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Priscila (design system), Camillo (motor KMP e clientes) e Renan (validação).
- **Contexto e decisão:**
  1. **Escopo e telas:** iOS, Android e Windows passam a compartilhar a mesma regra determinística de evolução da conexão no **Histórico** (Visão geral e por jogo). A Home mobile permanece focada no Check; o Windows mantém também o bloco em Detalhes do Jogo e nos widgets da Home alinhados à mesma regra.
  2. **Separação de contextos:** por jogo compara apenas medições comparáveis (mesmo `gameId`, rede observada, região, plataforma, vínculo externo e versão de regra). Na Visão geral, o usuário pode filtrar por rede (`Tudo`, `Wi-Fi`, `Dados móveis` / `Cabo`) e a curva **nunca une com linha contínua** pontos de redes ou regiões distintas.
  3. **Janelas, mínimo e inconclusivos:** janelas de `7`, `14` (padrão) e `30` dias. A curva de ping (com pontos coloridos pelo veredito: verde, âmbar ou coral) só traça linha com `>= 3` checks válidos e comparáveis no mesmo segmento; com `1–2` checks válidos exibe apenas os pontos/última leitura, sem linha nem tendência. Inconclusivos nunca entram na curva nem nos anéis; aparecem apenas na contagem separada.
  4. **Resumo e 4 anéis autorizados:** autoriza exibir os 4 anéis médios (`Ping méd`, `Jitter`, `Perda` e `Sob carga` — exibindo `—` quando ausente, como em medições sem fase de carga) junto ao resumo factual (`Pronto em X de Y checks`, faixa `min–max ms`, instáveis, evitaria e inconclusivos) calculados estritamente sobre checks válidos e comparáveis do mesmo contexto, com cortes alinhados ao perfil competitivo (`Ping`: verde `<= 45 ms`, âmbar `<= 90 ms`; `Jitter`: verde `<= 12 ms`, âmbar `<= 25 ms`; `Perda`: verde `<= 1%`, âmbar `<= 3%`; `Sob carga`: verde `<= 15 ms`, âmbar `<= 40 ms`). Continua proibido calcular média de score ou prever qualidade futura. O tom vermelho (`Rede instável`) exige ao menos um check `Evitaria` (`NOT_READY`), e o título do bloco nunca nomeia uma causa que os 4 anéis não mostram (adotando `"Instável em todos os checks"` quando `ready == 0` e `bad == 0`, e `"Condições instáveis"` nos demais casos em tom âmbar).
  5. **Visual (`DESIGN.md`):** bloco único com profundidade sutil sem linhas de contorno e sem card dentro de card (removendo `GlassCardStyle` com borda e contornos de chips no Windows e evitando cardlização no mobile); gráfico acima e 4 anéis abaixo no mobile (ao lado no desktop); filtros em superfície elevada com cantos contidos (`8–10 px`) e sem `#7C3AED`; `#7C3AED` fica restrito ao CTA principal da tela.
  6. **Arquitetura (`stability-summary-v2`):** a lógica pura de filtragem, segmentação, métricas dos 4 anéis e estado da curva mora no motor compartilhado KMP (`core:domain`), consumida por Android, iOS (`LagCheckEngine`) e WinUI (`engine-host`), preservando a persistência local de cada plataforma.
- **Critérios de validação e aceite:** testes unitários em `core:domain` cobrindo `0`, `1–2` e `3+` checks, quebra de linha entre redes/regiões distintas, isolamento de inconclusivos e ausência de `loadDeltaMs`; entrega em WIP = 1 na ordem `KMP → Android → iOS → Windows`, com conferência visual de contraste, ausência de contornos, acessibilidade e escala.

#### Decisão 144

- **Data:** 15 de novembro de 2026.
- **Título:** Home edge-to-edge, CTA padrão no Hero, Populares 2×3 e anúncio compacto.
- **Status Atual:** **Vigente.** Aprovada por Luiz (`/grill-me`). Substitui a Decisão 133 e refina as Decisões 82 e 131.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Priscila (design system), Camillo (iOS e Android) e Renan (validação).
- **Decisão:**
  1. **Hero full-bleed até o topo (`Início`):** no Android e no iOS, a arte do Hero ocupa toda a largura da tela (sem margem lateral ou borda arredondada) e sobe até a borda superior atrás da barra de status, mantendo a base na mesma posição anterior (~`288–290` dp/pt abaixo da status bar) com gradiente contínuo direto para `#0B0D10` e proteção de contraste para os ícones do sistema na rolagem.
  2. **CTA padronizado (`TESTAR AGORA`):** sai o botão em pílula com halo duplo da Decisão 133 e entra o `PrimaryButton` oficial sólido em `#7C3AED` com altura compacta (`46` dp/pt) e cantos contidos (`12` dp/pt, sem contornos extras).
  3. **Busca abaixo da capa:** o atalho `"Buscar jogo..."` sai do topo e passa para logo abaixo do Hero (entre a capa principal e `SEUS FAVORITOS`), com cantos `12` dp/pt e superfície `#15181E` sem contorno.
  4. **Populares em grade 2×3 e micro-instrução:** a seção `POPULARES` troca a rolagem horizontal por grade fixa **2 linhas × 3 colunas** (`3:4`) ocupando a largura útil (até 6 jogos), com a linha `"Toque no jogo para iniciar o teste"` (`PT-BR` / `EN` / `ES`) logo abaixo do título.
  5. **Anúncio nativo em faixa horizontal compacta (`NativeAdSlot`):** remove o bloco grande de `MediaView` e textos secundários e elimina linhas de contorno nas 4 telas autorizadas (`Início`, `Jogos`, `Histórico`, `Resultado`), exibindo apenas faixa horizontal (~`88–96` dp/pt) com selo `Anúncio`, anunciante opcional, ícone, título em até 2 linhas e botão discreto à direita (`>= 44` dp/pt de alvo).
- **Critérios de validação e aceite:** build e testes unitários em Android e iOS; verificação visual ao vivo no emulador Android e simulador iOS em rolagem (sem sobrepor status bar, títulos de jogos legíveis, faixa compacta de anúncio funcional e preservando acessibilidade).

#### Decisão 145

- **Data:** 15 de novembro de 2026.
- **Título:** Aba Jogos em 3 colunas, barra de busca unificada com a Home e títulos em caixa alta.
- **Status Atual:** **Vigente.** Pedida e aprovada por Luiz. Refina a Decisão 105 e complementa a Decisão 144.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Priscila (design system), Camillo (iOS e Android) e Renan (validação).
- **Decisão:**
  1. **Grade de 3 colunas na aba `Jogos`:** o catálogo principal no Android e no iOS passa de 2 para **3 colunas** (`3:4`), na mesma proporção dos `Populares` na Home (`Início`).
  2. **Barra de busca unificada com a Home:** a aba `Jogos` e a folha de seleção de favoritos no iOS passam a usar exatamente o mesmo campo da Home — superfície `#15181E`, cantos `12 dp/pt` (`LagCheckRadius.md` / `NLRadius.md`), altura mínima `46 dp/pt`, preenchimento horizontal `16 dp/pt` e vertical `12 dp/pt`, sem contorno/borda, sem sombra e placeholder `"Buscar jogo..."` (Android) / localizado.
  3. **Títulos de tela sempre em caixa alta:** os cabeçalhos das telas principais e secundárias no Android e no iOS exibem títulos em maiúsculas (`JOGOS`, `HISTÓRICO`, `CONFIGURAÇÕES` / `AJUSTES`, `DETALHES`, `DETALHES TÉCNICOS`, `DADOS DA REDE`), preservando a capitalização normal na barra inferior (`Início`, `Jogos`, `Histórico`, `Configurações` / `Ajustes`).
- **Critérios de validação e aceite:** testes unitários em Android e `NolaggyUnitTests` no iOS aprovados; verificação visual ao vivo no emulador Android e simulador iOS confirmando `JOGOS`, `HISTÓRICO`, busca padronizada e grade 3 colunas.

#### Decisão 146

- **Data:** 15 de novembro de 2026.
- **Título:** Política de anúncios AdMob por canal de distribuição mobile e diff comercial entre versões.
- **Status Atual:** **Vigente.** Pedida e aprovada por Luiz. Refina o fluxo operacional das Decisões 82, 96 e 97.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Camillo (automação CI/CD Android/iOS) e Renan (validação).
- **Contexto e problema:** O workflow da Google Play (`android-play-alpha.yml`) ainda injetava IDs de produção de AdMob sem desligar `lagcheck.adsEnabled` na trilha `alpha`, não havia automação dedicada para APK direto no GitHub nem para notas iOS, e as notas geradas para a Play Console expunham mensagens cruas de commit técnico para o jogador.
- **Decisão:**
  1. **Android — trilha `alpha` na Google Play (`android-play-alpha.yml`):** anúncios obrigatoriamente **desativados** (`lagcheck.adsEnabled=false`, `BuildConfig.ADS_ENABLED = false`), sem injetar IDs de produção AdMob nem inicializar UMP/MobileAds nessa trilha.
  2. **Android — APK direto no GitHub (`android-github-apk.yml`, canal `production`, tag `android-vX.Y-bN`):** anúncios obrigatoriamente **ativados** (`lagcheck.adsEnabled=true`, `BuildConfig.ADS_ENABLED = true`) com os IDs reais do AdMob Android via Secrets do repositório, asset assinado `LagCheck-Android-<versão>-b<build>.apk` e checksum `SHA256SUMS.txt` compatíveis com o auto-updater da Decisão 121 e com `lagcheck.signallq.com/apps/`.
  3. **iOS (`ios-release.sh` / `ios-release.yml`):** anúncios obrigatoriamente **ativados** (`LAGCHECK_ADS_ENABLED=YES`, `LagCheckAdsEnabled=YES`), mantendo IDs de teste apenas em `Debug` e os IDs reais do AdMob iOS em `Release` (`apps/ios/project.yml`).
  4. **Diff comercial entre versões para lojas e GitHub:** toda publicação em loja (`whatsnew` na Google Play em `pt-BR`, `en-US` e `es-ES` até 500 caracteres; App Store Connect até 4000 caracteres) e todo GitHub Release enviam o comparativo desde a versão anterior em **linguagem comercial clara para quem joga** (`shared/scripts/generate_release_notes.py`), filtrando commits internos, de documentação, CI ou de outras plataformas (como Windows).
- **Critérios de validação e aceite:** testes unitários em `shared/scripts/tests/test_generate_release_notes.py`, validação sintática dos scripts (`android-release.sh`, `ios-release.sh`) e dos workflows YAML (`android-play-alpha.yml`, `android-github-apk.yml`, `ios-release.yml`), além da conferência automática de `BuildConfig.ADS_ENABLED` (Android) e `Info.plist` `LagCheckAdsEnabled` (iOS) em cada build.

#### Decisão 147

- **Data:** 15 de novembro de 2026.
- **Título:** Fim definitivo da seleção de plataforma no iOS, ícones de compartilhamento 1:1 e cabeçalhos colapsáveis Apple HIG / Material 3.
- **Status Atual:** **Vigente.** Pedida e aprovada por Luiz. Estende a Decisão 80 ao iOS e complementa as Decisões 104 e 145.
- **Frentes envolvidas:** Luiz (decisão), Marcelo (produto), Priscila (design system), Camillo (iOS e Android) e Renan (validação).
- **Decisão:**
  1. **Sem seleção de plataforma no iOS:** o iOS passa a operar exclusivamente a partir do próprio `iPhone` (assim como `Mobile` no Android), removendo a preferência persistida `user_default_platform`, o seletor de plataforma/conexão externa em `GameDetailView`, o menu de plataforma de otimização em `CheckCompletoResultView` e os fluxos órfãos de seleção (`PlatformSelectionSheet` / `PlatformSelectorRow`). Quando um jogo do catálogo não possui entrada específica de `iphone`, o motor resolve a rota disponível do jogo, mas a UI do iOS exibe sempre `iPhone` no topo do Resultado (nunca `PlayStation`, `Xbox`, `PC` ou `Switch` sem escolha do usuário) e no Android exibe sempre `Mobile` (inclusive em `TechnicalDetailsScreen`).
  2. **Ícones de compartilhamento no Resultado (iOS 1:1 com Android):** `ShareNetworkBar` no iOS passa a renderizar os mesmos vetores oficiais (Simple Icons `viewBox 24x24`, branco, círculo de `48 pt` sem linha de contorno) usados no Android para WhatsApp, Telegram, X, TikTok, Instagram e Discord, além da largura máxima padronizada de `360 pt/dp` e espaçamento único acima do card de link.
  3. **Exibição, posição e efeitos de título conforme Apple HIG (iOS) e Google Material 3 (Android):**
     - Nenhuma tela exibe barra superior vazia de `52 pt/dp` quando não há botão voltar nem ação à direita (eliminando o vão morto acima do título em `AJUSTES`/`CONFIGURAÇÕES` e `JOGOS` via aba).
     - **iOS (Apple HIG):** cabeçalho fixo acima da rolagem com título grande à esquerda em repouso (`31 pt` Barlow Semi Condensed CAIXA ALTA) que recolhe suavemente ao rolar para uma barra compacta com fundo translúcido escuro e título **centralizado** (`17 pt` CAIXA ALTA), incluindo `DETALHES TÉCNICOS` em `DeepCheckDetailsView`.
     - **Android (Material 3):** cabeçalho fixo acima da rolagem com título grande à esquerda em repouso (`31 sp` Barlow Semi Condensed CAIXA ALTA) que recolhe suavemente ao rolar para uma barra compacta (`56 dp`) com título **alinhado à esquerda** (`20 sp` CAIXA ALTA) e elevação sutil de superfície, unificando `JOGOS`, `HISTÓRICO`, `CONFIGURAÇÕES`, `DETALHES` e `DETALHES TÉCNICOS`.
- **Critérios de validação e aceite:** testes unitários e build do app no Android e no iOS aprovados; verificação de que `PlayStation` não aparece sem escolha no topo do Resultado iOS nem em `TechnicalDetailsScreen` no Android; conferência visual da barra de ícones sociais no iOS e do efeito de recolhimento de título nas duas plataformas.

#### Decisão 148

- **Data:** 21 de novembro de 2026.
- **Título:** Integridade de medições incompletas e comparação de operadoras.
- **Status Atual:** **Vigente (em implementação).** Solicitada por Luiz após auditoria; refina as decisões anteriores onde permitiam conclusões sem evidência suficiente, inclusive a observação de DNS do gateway da Decisão 69.
- **Decisão:** medições incompletas não devem produzir veredito ou ação que as apresente como um check completo. Leituras efetivamente obtidas podem ser preservadas com seu estado parcial ou inconclusivo. Ausência de amostras não é evidência de estabilidade; agregados antigos não são convertidos em amostras simuladas.
- **Rede e NAT:** resposta DNS do gateway não comprova o trecho local nem permite atribuir a causa ao roteador. Respostas STUN insuficientes ou obtidas de modo que não isole o mapeamento não comprovam tipo de NAT, CGNAT ou duplo NAT e não justificam recomendar UPnP.
- **Operadoras no site:** o ranking permanece disponível com critérios internos mais exigentes e comparação entre testes do mesmo jogo e destino, dentro do recorte geográfico. A interface não mostra quantidades de testes, limiares nem explicações técnicas da régua; não afirma que a comparação representa uma verdade geral sobre a operadora.
- **Validação:** cobrir carga ausente ou insuficiente, dados legados sem amostras, NAT inconclusivo e comparações com dados insuficientes ou contextos distintos. Distinguir testes automatizados e simulador de prova em aparelhos reais antes da distribuição.

#### Decisão 149

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 01 (Foundation): modelo operacional por missões, consolidação documental e roadmap 01–08.
- **Status Atual:** **Vigente.** Executada em Goal Mode após a auditoria da Missão 00.
- **Frentes envolvidas:** Marcelo (Produto/Orquestração), Priscila (Design), Camillo (Arquitetura), Renan (QA) e Luiz (aprovação das próximas missões).
- **Contexto e limitação registrada:** O projeto Gamecast não está acessível no ambiente local (`~/Projetos`, `~/Obsidian`, `~/Documents`, `~/Desktop`). A adaptação do modelo operacional utilizou a estrutura de missões definida nas instruções das Missões 00 e 01 combinada ao fluxo ágil já existente no LagCheck (`AGENTS.md` e `.agents/WORKFLOW.md`).
- **Decisão:**
  1. Adotar o fluxo operacional por missões em 9 etapas (objetivo → reconhecimento → reuso → implementação incremental → testes → validação funcional → registro de decisões → atualização de status → entrega de evidências) integrado ao ciclo de 3 passos da squad (`Enquadramento → Construção & Auto-Teste → Prova de Fogo`) e WIP = 1.
  2. Centralizar o estado atual por plataforma (Implementado × Testado × Homologado × Publicado), a estratégia de testes, o roadmap oficial (Missões 01–08) e o backlog priorizado em [`docs/ROADMAP.md`](ROADMAP.md), mantendo [`docs/README.md`](README.md) como índice único.
  3. Atualizar `Obsidian/GMMATTEY/Lagcheck/` como visão executiva sem duplicar especificações técnicas do repositório.
  4. Classificar riscos de segurança/privacidade não explorados em runtime como hipóteses no backlog até comprovação.
- **Critérios de aceite:** Documentação coerente com a Missão 00, instruções centralizadas, Obsidian atualizado, histórico de decisões preservado (08–148 intactas) e zero alteração em código funcional, KMP, Worker ou dependências.

#### Decisão 150

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 02 (Integrity): segurança de `Secrets.plist`, telemetria Android, Check Geral, compartilhamento e App Clip.
- **Status Atual:** **Vigente (implementado e testado em suítes unitárias/simulador; homologação física pendente).**
- **Frentes envolvidas:** Marcelo (Produto), Priscila (Design), Camillo (Engenharia), Renan (QA) e Luiz (rotação de chave e autorização de próxima missão).
- **Evidências e decisões:**
  1. **Segurança (`Secrets.plist` / Gemini Booster):** Confirmado que `apps/ios/Secrets/Secrets.plist` (ignorado no Git) continha uma chave de API e foi empacotado nos arquivos `.xcarchive` (`1.0.3-10` até `1.2-14`). Removido de `apps/ios/project.yml` e regenerado `Nolaggy.xcodeproj` (validado em build sem `Secrets.plist`). **Atualização (27/11/2026):** `GEMINI_API_KEY` revogada pelo responsável do produto (Luiz), sem geração de nova chave.
  2. **Privacidade Worker (`WAITLIST_KV`):** Confirmado que `apps/worker/src/index.js` armazena e-mail (`lead:<email>`), plataforma, idioma e UTM em `WAITLIST_KV`, além de `/v1/click` ainda chamado por `web/landings/pages/lagcheck/src/scripts/site.ts`. Nenhum dado ou ambiente de produção foi alterado; saneamento coordenado fica para a Missão 03.
  3. **Telemetria Android (`game_platform`):** `analyticsGamePlatform` (`ProductAnalytics.kt` / `MainViewModel.kt`) passa a mapear `Platform.MOBILE` para `"mobile"` (em vez de `"iphone"`), diferenciando plataforma do jogo do SO do dispositivo sem alterar o Worker `/v1/telemetry`.
  4. **Check Geral Android:** `GameSelectionScreen` (`MainActivity.kt`) passa a chamar `viewModel.startGeneralCheck()` (`OfficialGameCatalog.genericGaming`), eliminando a cópia indevida de `"fortnite"`.
  5. **Compartilhamento Android:** Removidas as funções mortas `shareToDiscord`/`shareToWhatsApp` de `VerdictScreen.kt` e excluído `LagCheckDiscordCardExporter.kt` (zero consumidores ativos; 100% consolidado em `ShareMediaRenderer`).
  6. **App Clip iOS:** `LagCheckClip.swift` atualizado para a wordmark oficial `"Lagcheck"` (`NLTypography.wordmark`).
- **Critérios de aceite:** Suítes Android (`:core:domain:jvmTest`, `:core:catalog:test`, `:core:network:test`, `:core:session:test`, `:app:testProductionDebugUnitTest`) e iOS (`NolaggyUnitTests` + build `Nolaggy` com `LagCheckClip`) aprovadas; homologação em aparelho físico registrada como pendente.

#### Decisão 151

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 03 (Cleanup): eliminação de código morto iOS/Android, remoção de `/v1/visit` no Worker e mapeamento do catálogo.
- **Status Atual:** **Vigente (implementado e testado localmente; deploy Worker e homologação física pendentes).**
- **Frentes envolvidas:** Marcelo (Produto), Priscila (Design), Camillo (Engenharia), Renan (QA) e Luiz.
- **Decisões e ações:**
  1. **iOS:** Removida integralmente a pilha descontinuada do Gemini Booster (`GeminiConnectionBoosterService.swift`, `ConnectionBoosterCoordinator.swift`, `ConnectionBoosterModels.swift`, `ConnectionBoosterSheet.swift`, `BoosterComponents.swift`, `ConnectionBoosterTests.swift`, `showingBooster`/`showBooster` e `VocabularyGuardrail.sanitize(items:)`), além das views mortas `DeepCheckResultView.swift`, `DeepCheckDetailsView.swift`, `LagCheckDiscordCardExporter.swift` e do stub `startBackgroundQuickCheck()`. Preservados `QuickCheckPresentation`, `QuickCheckOrchestration` e `ResultFeatureView` (consumidores ativos).
  2. **Android:** Removidos o fluxo inalcançável `Screen.NetworkCockpit` (`NetworkCockpitScreen.kt`, `NetworkReportPdfExporter.kt`), composables sem uso (`HomeTopBar`, `SecondaryScreenHeader`, `GameArtworkView`), `setSelectedConnectionType`, `reminderEnabled()`, drawables obsoletos (`hero_top_games.jpg`, `wordmark_primary.png`) e dependências `ui.tooling`/`ui.tooling.preview` sem `@Preview`.
  3. **Worker:** Removida apenas a rota legada `POST /v1/visit` (`handleVisit`, já no-op sem consumidores). Preservados `/v1/load`, `/v1/telemetry`, `/v1/click` (consumido por `site.ts`), `/artwork/games/*` (consumido por `desktop`/`engine-host`), cron diário/Workers AI, `WAITLIST_KV` (dados históricos preservados) e `/v1/waitlist` (até atualização coordenada de `privacy/index.astro` no site).
  4. **Catálogo:** Fontes mapeadas sem alteração de regras ou endpoints; consolidação estrutural planejada para a Missão 05.
- **Critérios de aceite:** Suítes iOS (`NolaggyUnitTests` + build `Nolaggy` com `LagCheckClip`), Android (`:core:*` + `:app:testProductionDebugUnitTest` + `:app:assembleProductionDebug`) e Worker (`58/58` `node --test`) aprovadas sem referências residuais.

#### Decisão 152

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 04 (Reliability): testes instrumentados Android (`androidTest`), CI Windows e estratégia de validação em 3 níveis.
- **Status Atual:** **Vigente (implementado e validado localmente; CI Windows configurado sem execução remota; homologação física pendente).**
- **Frentes envolvidas:** Marcelo (Produto), Camillo (Engenharia), Renan (QA) e Luiz.
- **Decisões e entregas:**
  1. **Android (`androidTest`):** Adicionados `LagCheckAppSmokeTest.kt` e `VerdictAndHistorySmokeTest.kt` com `ui-test-junit4` / `ui-test-manifest` (`compose-bom`), cobrindo inicialização, 4 abas, busca de jogos, Check Geral + cancelamento, Veredito (`READY` e `INCONCLUSIVE`) e Histórico sem chamadas de rede externa. Validado em `production` e `validation` na compilação e executado com `6/6` passando no emulador `signallq_validacao` (API 36).
  2. **Windows CI:** Criado `.github/workflows/windows-ci.yml` (`windows-latest`) executando `LagCheck.WinUI.Tests`, build `LagCheck.WinUI` (`Release|x64`) e `./gradlew :engine-host:test :desktop:test`, com filtro de caminhos e sem credenciais de produção ou publicação automática.
  3. **KMP e iOS:** Validado `:core:domain:allTests` (JVM, iOS Simulator Arm64, JS Browser e JS Node) + `:engine-host:test` + `:desktop:test`; `NolaggyUnitTests` aprovado; `CheckCompletoResultUITests` (pré-existente) falhou no simulador e entra como insumo para a Missão 05.
  4. **Estratégia de Validação Rápida:** Documentados os 3 níveis (Desenvolvimento, Integração e Release) em `.agents/WORKFLOW.md`.
- **Critérios de aceite:** `androidTest` `6/6` verde no emulador, `:core:domain:allTests` verde, workflow Windows criado e homologação física preservada como gate pendente.

#### Decisão 153

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 05 (Experience): correção de `UITestFixtures`, auditoria visual iOS/Android e proposta consolidada de evolução.
- **Status Atual:** **Vigente (correções pontuais de teste aplicadas; propostas de experiência, catálogo e métricas aguardando aprovação do Luiz).**
- **Frentes envolvidas:** Marcelo (Produto), Priscila (Design), Camillo (Engenharia), Renan (QA) e Luiz.
- **Achados e entregas:**
  1. **Correção de testes iOS (`CheckCompletoResultUITests`):** `UITestFixtures.validDeepResult` não fornecia `restSamples` nem `loadSamples` (60 amostras), fazendo o motor avaliar a fixture como `.inconclusive` após a Decisão 148; além disso, `testValidResultScreenInEnglish` esperava `"AVOID RANKED FOR NOW"` em vez da cópia real `"I'D AVOID RANKED NOW"`. Ambos corrigidos: `testValidResultScreenInPortuguese`, `testValidResultScreenInEnglish` e `testInconclusiveResultScreenHasNoScoreAndOnlyRetestAction` passaram; `testShareNetworkBarInteractions` segue falhando na etapa de vídeo no simulador (linha 182).
  2. **Auditoria visual real (iOS × Android):** Capturas reais no simulador iOS (`ios_home.png`) e emulador Android (`android_home.png`, `android_games.png`) evidenciaram: (a) iOS `HomeFeatureView` rodando a Home antiga (`Trocar jogo` / `Checar agora`) enquanto Android já exibe Hero full-bleed + Busca + Favoritos + Populares 2×3; (b) pílula de status no topo colada na barra de status em ambos; (c) card `+ Adicionar` em Favoritos vazios no Android empurrando a 2ª linha de Populares abaixo da dobra; (d) ANR observado no emulador Android (`signallq_validacao` com `-gpu swiftshader_indirect`) logo após冷start.
  3. **Duração do Check (~68s total / ~64s Rest+Load):** Sem reduzir os 60 probes ou alterar regras KMP, identificadas oportunidades de percepção de valor: eliminar o sleep incondicional de 2s na pré-leitura regional quando todos respondem, encerrar a drenagem após o probe 59 quando todos os 60 já responderam, paralelizar pré-leitura de gateway/A2S e exibir o baseline de repouso aos ~32s enquanto a carga executa.
  4. **Catálogo canônico:** `catalog-v3.json` do site (124 jogos, 21 regiões) pesa **102.390 bytes (~99,99 KiB)** — abaixo do teto de 128 KiB — e é compatível com `RemoteCatalogVerifier` de iOS e Android.
  5. **NAT (`natEvaluated = false`):** Recomendado **ocultar a representação indisponível** na UI de compatibilidade até haver sonda STUN em socket único homologada (Decisão 148).
  6. **Métricas:** Propostos eventos para abandono por etapa, visualização de detalhes/recomendações, compartilhamento nativo e atribuição site→instalação.

#### Decisão 154

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 05A (Production Baseline): resolução da divergência de captura iOS e regra permanente de rastreabilidade.
- **Status Atual:** **Vigente.** Executada após reprovação parcial da auditoria visual da Missão 05.
- **Frentes envolvidas:** Luiz (validação de produção), Marcelo (Produto), Priscila (Design), Camillo (Engenharia), Renan (QA).
- **Causa comprovada:**
  1. A versão publicada na App Store é a **1.2** (`com.lagcheck.app`, lançada em `2026-11-19T17:14:29Z` via `itunes.apple.com/lookup`; archives `1.2 (13)` de `ios-v1.2-b13` = `d59a3600` e `1.2 (14)` de `16/11/2026`). Em `project.yml`, a base permanece `1.1 (12)` porque `shared/scripts/ios-release.sh` injeta `MARKETING_VERSION` e `CURRENT_PROJECT_VERSION` no archive.
  2. A captura `ios_home.png` da Missão 05 foi gerada selecionando o primeiro diretório alfabético em `DerivedData`: `Nolaggy-adyshbrrzhdfvwdajpktecgzgpar` (**`1.0.3 (9)` de 22/10/2026**), e não o build atual.
  3. Reconstruído o build atual em `-derivedDataPath /tmp/lagcheck-m05a-dd` (zero fixtures): a Home local (`ios_m05a_home.png`) já exibe `PRONTO PRA RANKED?`, `TESTAR AGORA`, `Buscar jogos`, `SEUS JOGOS` e `MAIS POPULARES`, alinhada à produção `1.2`.
- **Reconciliação e regra permanente:**
  - Cancelada a recomendação da Missão 05 de "Alinhar Home iOS ao Android" e o falso alarme da pílula na Dynamic Island do iOS. Preservadas todas as implementações válidas das Missões 01–05.
  - **Regra permanente (`AGENTS.md` e `.agents/WORKFLOW.md`):** toda auditoria visual deve informar versão/build, commit, scheme, dispositivo, configuração e origem do binário, usando `-derivedDataPath` isolado e diferenciando Produção, TestFlight, Desenvolvimento local, Simulador, Fixtures e Protótipos.

#### Decisão 155

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 05B (Experience Refinement): evolução incremental preservando Home iOS e regras KMP.
- **Status Atual:** **Vigente (implementado e testado localmente; homologação física pendente).**
- **Frentes envolvidas:** Marcelo (Produto), Priscila (Design), Camillo (Engenharia), Renan (QA).
- **Decisões e entregas:**
  1. **Home iOS preservada:** Nenhuma alteração feita em `HomeFeatureView.swift` (já alinhada à produção `1.2`).
  2. **Android Home & Cold Start (ANR):** Estado vazio de `SEUS FAVORITOS` compactado para linha horizontal de `48.dp` (`Adicionar favorito` em `#15181E`, mantendo `POPULARES` 2×3 acima da dobra, validado em `android_home_after.png`); pílula de status confirmada com `.statusBarsPadding()`. Leitura síncrona de `catalog-base.json` (`MainViewModel`) e `loadHistoryFromDisk()` (`HistoryRepository`) movidas para `Dispatchers.IO`.
  3. **Diagnóstico Progressivo (Fase 2 · Carga):** `CheckCockpitScreen` (Android) e `DeepCheckFeatureView` (iOS) exibem o baseline observado em repouso (`p50 ms · jitter ms`) durante a fase de carga sem antecipar score, veredito ou causa raiz e sem alterar os 60 probes ou `:core:domain`.
  4. **Pré-leitura UDP (`RegionalPreReadCollector`):** Adicionado `earlyExitWhenAllResolved = true` em `UdpProbeTransport` apenas para a pré-leitura de 3 probes (encerrando a espera de fechamento assim que todos os probes planejados forem resolvidos, mantendo intacto o Check de 60 probes).
  5. **NAT e Catálogo:** Confirmado que `SessionCompatibilityStrip` não possui chamadores ativos na tela de resultado iOS e `natEvaluated = false` não exibe indicador de NAT indisponível; catálogo canônico `catalog-v3.json` (124 jogos, 21 regiões, 102.390 bytes < 128 KiB) preservado em iOS/Android e documentado para a Missão 07 no Windows.
  6. **Firebase Analytics & Docs:** Adicionado `cancellation_stage` (`consent`, `preread`, `rest`, `load`, `unknown`) em `lagcheck_cancelled` e os eventos `details_viewed`, `recommendations_viewed` e `result_shared` em Android e iOS, com testes unitários e atualização de `docs/analytics/firebase-analytics-{android,ios}.md`.
  7. **Correção do Share UI Test iOS (`CheckCompletoResultUITests.testShareNetworkBarInteractions`):** Identificado que `Task.detached(priority: .utility)` + codificação JSON sem `.sortedKeys` em `CheckCompletoResultView` impediam a conclusão do preview do card; ajustado para `.userInitiated` + `.sortedKeys` e espera explícita de `isEnabled == true` no teste (`4/4` passando em `CheckCompletoResultUITests`).
- **Critérios de validação e aceite:** `:core:domain:allTests`, `:core:catalog:test`, `:core:network:test`, `:core:session:test`, `:app:testProductionDebugUnitTest`, `:app:assembleProductionDebug`, `:app:connectedProductionDebugAndroidTest` (`8/8`), `NolaggyUnitTests` (`73` testes em `NolaggyInfrastructureTests` e demais suítes sem falhas), `CheckCompletoResultUITests` (`4/4`) e build de `LagCheckClip` aprovados. Homologação em aparelho físico segue como gate obrigatório antes da Missão 06.

#### Decisão 156

- **Data:** 27 de novembro de 2026.
- **Título:** Missão 06 (Release): preparação de Release Candidates iOS `1.3 (15)` e Android `1.4 (15)` e gate de homologação física.
- **Status Atual:** **Vigente (Release Candidates gerados; homologação física e publicação pendentes).**
- **Frentes envolvidas:** Marcelo (Produto), Priscila (Design), Camillo (Engenharia), Renan (QA).
- **Entregas e verificações:**
  1. **Consolidação Git & Estabilidade:** Commit `94b88d3` consolidando a Missão 05B + sincronização por `historyLock` em `HistoryRepository.kt` (eliminando corrida entre `init` em `Dispatchers.IO` e `recordCheck`/`clearAll`) + teste `earlyExitWhenAllResolvedFinishesPromptlyAndKeepsDroppedProbesAsTimeout` em `UdpProbeTransportTest.kt`. Workflows de release verificados (`workflow_dispatch` apenas).
  2. **Versionamento e envios para homologação:**
     - **iOS `1.3 (16)` (TestFlight):** Identificado no iPhone 17 físico que o build `15` já estava em uso (`1.2 (15)`). Gerado novo RC `1.3 (16)` (`Nolaggy.ipa`, `SHA-256`: `4b97ac7b3fbbd2565778156077b326ed2c8bac635d71a5421be3171ba5705e39`) com `LagCheckAdsEnabled=YES`, `GADApplicationIdentifier=ca-app-pub-5542349230926522~8215990145`, `LagCheckClip.app`, `LagCheckWidget.appex`, `GoogleService-Info.plist` e ausência de `Secrets.plist`; **enviado ao App Store Connect / TestFlight** (`Upload succeeded`, sem submissão à revisão da App Store) e **instalado no iPhone 17 físico** (`B11EDE50-C255-55F2-BE55-CCC90E0F1E37`).
     - **Android `1.4 (15)` (Google Play Alpha):** Enviado via workflow `android-play-alpha.yml` (run `#7`, ID `46080863953`, `success`) com `ValidationRelease`, `ADS_ENABLED=false`, `ANALYTICS_ENVIRONMENT=testing`. Estratégia definitiva sem colisão de `versionCode`: `ValidationRelease` (Play `alpha`) em `1.4 (15)`, reservando `1.4 (16)` para `ProductionRelease` (Play `production`, com secrets `ADMOB_*`) e `1.4 (17)` para o APK direto do GitHub.
  3. **Suítes pós-`94b88d3` e CI:** KMP `:core:domain:allTests`, `:core:catalog:test`, `:core:network:test`, `:core:session:test`, `:app:testProductionDebugUnitTest`, `:app:connectedProductionDebugAndroidTest` (`8/8`), `NolaggyUnitTests` (`228 + 24 + 60 + 73 = 385` testes, `0` falhas), `CheckCompletoResultUITests` (`4/4`) e build `LagCheckClip` aprovados. No GitHub, `Lagcheck Web & Worker CI` (`46080661677`) passou; `Lagcheck Windows CI` (`46080661765`) falhou em `DiagnosticEngineClient.cs(252,64)` (registrado no backlog).
  4. **Privacidade & Pendências:** `~/Projetos/web/landings/pages/lagcheck/src/pages/privacy/index.astro` (e `[locale]/privacy/index.astro`) ainda mantém a seção "Teste fechado no Android" / lista de espera com retenção de IP por 15 min e cita apenas armazenamento local no iPhone (`SwiftData`); requer atualização coordenada futura no repositório `landings`. Ambos os canais recebem **NO-GO para produção** até a conclusão do roteiro manual de homologação física pelo Luiz.

#### Decisão 157

- **Data:** 27 de novembro de 2026.
- **Título:** Ajuste da estratégia de distribuição Android: APK oficial independente do Google Play.
- **Status Atual:** **Vigente (APK oficial `1.4 (16)` preparado para homologação física; sem publicação automática).**
- **Frentes envolvidas:** Luiz (dono do produto), Marcelo, Priscila, Camillo e Renan.
- **Decisões e ações:**
  1. **Separação de canais:** O Google Play permanece em teste fechado obrigatório (`alpha`, `1.4 (15)`, sem anúncios). O **APK distribuído diretamente pelo site oficial / GitHub Releases (`android-v1.4-b16`) é uma versão RELEASE OFICIAL**, independente da aprovação do Google Play — nunca tratado como beta, acesso antecipado ou pré-lançamento (`prerelease: false`).
  2. **AdMob de produção reutilizado:** Localizados os identificadores oficiais de produção do Android em `~/.gradle/gradle.properties` (`ca-app-pub-5542349230926522~8042300561` e unidades Home `/7140282438`, Histórico `/4981022952`, Jogos `/6481806881` e Resultado `/3201037427`), sem criar novos blocos e preservando consentimento UMP.
  3. **APK Oficial `1.4 (16)` preparado:** `ProductionRelease` (`ADS_ENABLED=true`, `ANALYTICS_ENVIRONMENT="production"`, `allowApkSelfUpdate=true`, assinado com `lagcheck-upload.jks`), pronto para homologação física antes da publicação no GitHub Releases. (Para rodar via `android-github-apk.yml` no GitHub Actions, os 5 secrets `ADMOB_*` precisam estar cadastrados no repositório.)
  4. **Site & Governança:** Atualizados `AGENTS.md`, `docs/06-fluxo-de-release.md`, `docs/ROADMAP.md`, Obsidian e os componentes `Apps.astro`, `AndroidLanding.astro` e `HowItWorksLocalized.astro` em `~/Projetos/web/landings/pages/lagcheck/src/components/` (sem deploy) para distinguir claramente o APK oficial do teste fechado do Google Play.

#### Decisão 158

- **Data:** 27 de novembro de 2026.
- **Título:** Encerramento operacional da Missão 06: pipeline Android, site/privacidade em produção e auditoria do Worker.
- **Status Atual:** **Vigente (site publicado em `https://lagcheck.signallq.com`; apps aguardando homologação física; deploy do Worker bloqueado por credencial Cloudflare da conta `Buildea Labs`).**
- **Frentes envolvidas:** Marcelo, Priscila, Camillo e Renan.
- **Entregas e fatos verificados:**
  1. **Pipeline Android & Certificados:** Configurados os 5 secrets `ADMOB_*` no GitHub Actions (`gh secret list` confirmado); corrigido `--artifact both` em `shared/scripts/android-release.sh` (`a4fe8a7`, `bash -n` e `unittest` `5/5 OK`); confirmada identidade idêntica do certificado (`SHA-256: 3a6bdcc35a702519af0579c68670625b22a881d81e75abcee34ef12e2581cfa5`) entre `LagCheck-Android-1.4-b16.apk` e `LagCheck-Android-1.3-b14.apk`; preservado `LagCheck-Android-1.4-b16.apk` (`SHA-256: c32b99e5961f3fd0102205604ad6ff59b38b09c4a49077e8006e39cd126d520a`). Auto-update (`ReleaseFeed.kt`) validado para ignorar `draft`, `windows-` e tags sem `android-`/`.apk` (melhoria futura: filtrar `prerelease: true` explicitamente).
  2. **Site & Privacidade em Produção:** Commit `657f361` em `gmmattey/landings` (`main`), validado por `astro check`, `node --test`, `vitest run` e `check-site.mjs` (`442` páginas, `31.345` verificações, `0` falhas), publicado via `deploy-lagcheck.yml` (`46084431255`) e verificado ao vivo em `https://lagcheck.signallq.com` (Home, `/apps/`, `/android/`, `/privacy/` em PT-BR/EN/ES).
  3. **Worker `nolaggy-deep-check`:** Suíte `apps/worker` (`58/58` `node --test`) verde; em produção (`nolaggy-deep-check.buildealabs.workers.dev`), `POST /v1/visit` ainda responde `200` (versão anterior à remoção da rota na Missão 03). Deploy bloqueado neste ambiente porque o OAuth do `wrangler` está na conta `2f38f735...` (`Giammattey, Luiz F.`), sem acesso à conta `2b0fc4cc...` (`Buildea Labs`).

#### Decisão 159

- **Data:** 29 de novembro de 2026.
- **Título:** Expansão do catálogo Android/iOS via IGDB — artes oficiais com fallback, catálogo vivo com cache local e metadados no Worker único.
- **Status Atual:** **Vigente (publicada em produção no Worker `lagcheck-site`, validada por teste de fumaça real com dados do IGDB — ver Nota de revisão). Nenhum app Android/iOS consome a rota ainda.**
- **Frentes envolvidas:** Luiz (dono do produto), Marcelo, Priscila, Camillo e Renan.
- **Escopo explícito:** Esta decisão aplica-se **somente aos apps Android (`apps/android/app`) e iOS (`apps/ios`)**. O site (`~/Projetos/web/landings`) e o protótipo Windows (`apps/windows`, `apps/android/desktop`) **não são afetados** e continuam com suas regras atuais de catálogo, arte e consumo do Worker.
- **Contexto e problema:** O catálogo mobile hoje tem 56 jogos mantidos manualmente em `apps/android/core/domain/src/commonMain/kotlin/com/lagcheck/domain/model/CatalogGame.kt` (categoria em texto livre) mais o envelope assinado Schema 2/3 em `apps/worker/catalog/` (`profileID` fechado em `BATTLE_ROYALE_COMPETITIVE`/`MOBILE_REALTIME`/`CASUAL_REALTIME`). Expandir esse catálogo manualmente não escala, e as Decisões 18/44/71/106 restringiam a arte à ilustração autoral do LagCheck, sem capa oficial de terceiros. O IGDB oferece metadados estruturados (gêneros, temas, modos de jogo, plataformas, capas) que podem acelerar a curadoria sem violar os princípios de honestidade diagnóstica e custo zero do produto.
- **Decisões tomadas:**
  1. **Artes oficiais com ordem de fallback (substitui, só em Android/iOS, a regra de arte autoral exclusiva das Decisões 18, 44, 71 e 106):** o catálogo mobile passa a poder exibir capa oficial do jogo, nesta ordem de preferência: **IGDB → Steam → Apple (App Store)**. Sem nenhuma das três disponível, mantém-se a arte autoral/neutra do LagCheck como último fallback (a regra de identidade visual neutra das Decisões 18/44 continua vigente como piso de segurança, não é removida). Essa arte identifica o jogo; não pode ser usada para alegar desempenho, vínculo oficial com o publisher ou qualquer promessa de resultado. A exceção da Decisão 118 (Windows, capa baixada em runtime só para o dono do PC) não muda e não se confunde com esta.
  2. **Catálogo vivo com cache local (refina a Decisão 106):** o catálogo Android/iOS passa a ter busca/atualização viva em segundo plano (expandindo o mecanismo de atualização por `ETag` já citado em `AGENTS.md`), nunca a cada abertura do app — o dispositivo mantém cache local válido entre sincronizações. O envelope local embutido no build continua obrigatório como fallback imediato e offline; nenhuma medição, score ou veredito pode depender de uma chamada de rede ao catálogo acontecer a tempo. Mudança de catálogo nunca altera regra de score/veredito do motor KMP.
  3. **Worker isolado do Gamecast, na conta Cloudflare acessível à squad (amplia a exceção de Worker único de `AGENTS.md`):** a rota dedicada de metadados/classificação IGDB (`/v1/catalog/igdb/search` e `/v1/catalog/igdb/game/:id`) roda isolada das demais rotas, sem depender do Worker `gamecast-igdb` de outro produto; credenciais de IGDB usadas pelo LagCheck são próprias do LagCheck, sem acoplamento a outro produto. Nenhum novo serviço pago entra em cena — mesma infraestrutura gratuita. **Revisão de 29/11/2026:** a rota original desta decisão amplia `nolaggy-deep-check` (`apps/worker/`), mas esse Worker vive na conta Cloudflare "Buildea Labs", à qual a squad não tem acesso para cadastrar secrets nem fazer deploy — ver Nota de revisão abaixo para a correção adotada.
  4. **Classificação dentro das categorias atuais, sem decisão automática de perfil de rede:** os metadados do IGDB (gêneros, temas, palavras-chave, modos de jogo) alimentam a categoria de descoberta já usada no catálogo e o filtro de elegibilidade "somente multiplayer em rede" (critério primário: sinal de multiplayer online do IGDB, não apenas `game_modes` textual, para não confundir cooperativo/split-screen local com rede real). O `profileID` (`BATTLE_ROYALE_COMPETITIVE`/`MOBILE_REALTIME`/`CASUAL_REALTIME`), que decide os guardrails de score, continua sendo decisão curada por pessoa antes de publicar — o IGDB nunca atribui perfil de rede automaticamente.
- **Atualiza/Substitui (governança explícita):**
  - **Decisões 18 e 44** (identidade visual neutra dos jogos): permanecem **vigentes como regra geral e como fallback final de arte**; para Android e iOS, são **refinadas** por esta decisão, que autoriza capa oficial via IGDB/Steam/Apple antes desse fallback.
  - **Decisão 71** (catálogo e artes remotos nos apps — já "superada em parte" pela Decisão 99): a parte de **origem de arte** é **refinada** por esta decisão para Android/iOS; a parte de ausência de catálogo pelo Worker é alterada pelo item 3 acima.
  - **Decisão 106** (catálogo embutido sem assinatura; artes autorais): **refinada** por esta decisão — a garantia de fallback local/offline embutido no build **continua vigente e obrigatória**; a parte de "artes autorais" e de "sem atualização viva nova" passa a admitir capa oficial (ordem IGDB → Steam → Apple) e busca viva com cache, só em Android/iOS.
  - **Restrição de Worker único de `AGENTS.md`** ("não amplie esse Worker... sem nova decisão"): esta é a decisão explícita que autoriza a rota de metadados/catálogo IGDB descrita no item 3, e nenhuma outra. Qualquer ampliação adicional continua exigindo nova decisão.
  - Site e Windows **não são tocados** por nenhum dos pontos acima; suas decisões de catálogo/arte/Worker permanecem como estão.
- **Nota de revisão (29 de novembro de 2026) — Worker correto da rota IGDB:** ao tentar configurar os secrets de produção, confirmou-se (via `wrangler whoami`/`secret list` e a API de Cloudflare) que `nolaggy-deep-check` vive na conta "Buildea Labs" (`2b0fc4cc...`), inacessível a esta squad, enquanto o Worker `lagcheck-site` (que já serve `lagcheck.signallq.com`, incluindo `/api/catalog-v3.json`, `/v1/approx-location` e `/api/status`) está na conta Cloudflare da própria squad (`2f38f735...`, "Giammattey, Luiz F."). A rota `/v1/catalog/igdb/{search|game/:id}` foi portada para `lagcheck-site` — código-fonte Astro/TypeScript em `~/Projetos/Compartilhados/Landings/pages/lagcheck/src/lib/igdb-catalog/` e `.../src/pages/v1/catalog/igdb/` (repositório separado do LagCheck, o mesmo que já hospeda a landing page) — como arquivos novos e isolados do roteador existente (`src/pages/v1/[...path].ts`, que continua proxyando todo `/v1/*` não reconhecido para `nolaggy-deep-check`, incluindo `/v1/load` e `/v1/telemetry`, sem alteração). A cópia original em `apps/worker/src/igdb/` (Fatia 1) permanece no repositório do LagCheck como histórico — nunca recebe secrets reais e nunca é chamada em produção; não decide mais nada. Os secrets `IGDB_CLIENT_ID`/`IGDB_CLIENT_SECRET` foram cadastrados via `wrangler secret put --name lagcheck-site` (conta acessível). **Atualização (29/11/2026, mesmo dia):** o `lagcheck-site` foi publicado (`wrangler deploy`, versão 100% do tráfego) e o teste de fumaça em produção revelou um bug real: `GET /v1/catalog/igdb/*` respondia `502 upstream_auth_failed` em toda chamada. Causa isolada com `wrangler tail`: `TypeError: Illegal invocation` — `this.fetchImpl(...)` chamava o `fetch` nativo do Workers com `this` apontando para a instância da classe (`IgdbOAuthManager`/`IgdbClient`), e o runtime rejeita isso. Corrigido envolvendo `fetchImpl` num wrapper de função solta no construtor de ambas as classes (`src/lib/igdb-catalog/oauth.ts` e `.../client.ts`); sem mudança de contrato ou de teste. Redeployado; novo teste de fumaça confirmou `200 OK` com dados reais do IGDB (ex.: Fortnite, `igdbId 1905`, categoria "Battle Royale", `allowlisted: true`) em `/v1/catalog/igdb/search` e `/v1/catalog/igdb/game/:id`, sem regressão em `/v1/approx-location`, `/api/catalog-v3.json` nem `/api/status`.
- **Critérios de validação e aceite:**
  1. O app nunca fica sem catálogo utilizável por falha de rede — o envelope local embutido no build continua suficiente por si só.
  2. Nenhuma medição, score ou veredito de rede depende de uma chamada de catálogo ter sucesso ou estar em cache atualizado.
  3. Não há chamada de catálogo a cada abertura do app — só em sincronização de segundo plano com cache local válido.
  4. A rota IGDB é testável isoladamente (`vitest`/`node --test` no repositório do site), não altera `/api/catalog-v3.json`, `/v1/approx-location`, `/v1/load` nem `/v1/telemetry`, e não depende de nenhum serviço ou credencial do Gamecast.
  5. Nenhum jogo é adicionado ao catálogo sem um `profileID` validado por pessoa; o filtro "multiplayer em rede" é auditável (não é alegação do LagCheck sem evidência do IGDB).
  6. A arte exibida sempre identifica a fonte quando oficial (IGDB/Steam/Apple), sem alegar exclusividade, desempenho ou endosso do publisher.

#### Decisão 160

- **Data:** 29 de novembro de 2026.
- **Título:** IGDB como catálogo oficial de descoberta Android/iOS — classificação de perfil 100% automática, sem aprovação humana, com avaliação conservadora por perfis candidatos.
- **Status Atual:** **Vigente (em especificação; implementação por fatias pendente).**
- **Frentes envolvidas:** Luiz (dono do produto), Marcelo, Camillo e Renan.
- **Escopo explícito:** Esta decisão aplica-se **somente aos apps Android (`apps/android/`) e iOS (`apps/ios/`)**. Site e Windows não são afetados. Não altera regras de score/UDP/carga/telemetria do motor KMP além do necessário para o item 2 abaixo, e não altera `QualityProfileId` (continua com os mesmos 3 valores).
- **Contexto e problema:** A Decisão 159 exigia curadoria humana por jogo para o `profileID`, o que não escala. Luiz pediu explicitamente para crescer o catálogo via IGDB **sem trabalho manual por jogo**, já que o app não tem página dedicada por jogo (só card/lista). Um corpus fixo com os 54 jogos do catálogo canônico, consultado na API real do IGDB em 29/11/2026, mostrou que uma regra simples de mapeamento sinal→perfil bate com o perfil atual em só 25/53 casos (47%) — shooters táticos competitivos (CS2, VALORANT, Rainbow Six Siege, Rainbow Six Mobile, Call of Duty Mobile, Tacticool, Standoff 2) caem para perfis mais leves, e vários jogos reais (Minecraft, Wild Rift, Overwatch 2, Genshin Impact, For Honor, Predecessor, Rust, Ghost Recon Breakpoint) ficariam inelegíveis. Luiz, após ver essa taxa de erro, pediu explicitamente para remover qualquer aprovação humana do caminho — a solução precisa ser 100% automática mesmo assim.
- **Decisões tomadas:**
  1. **Jogo elegível é medível na hora — sem fila de validação humana nem limbo de "perfil em validação":**
     - Busca/descoberta (nome, arte, categoria, plataformas, `igdbId`, slug) é só a etapa de encontrar o jogo — **não é um estado de produto separado que bloqueia o Check.** O usuário busca o jogo, o IGDB devolve os metadados, o `AutomaticProfileClassifier v1` (item 2) classifica, e se o resultado for `eligible = true`, o jogo já pode rodar Check imediatamente. Não existe aprovação humana, nem uma segunda tela ou estado intermediário esperando curadoria antes do CTA de Check aparecer.
     - **Nota de revisão (29/11/2026):** a versão anterior deste item previa um "catálogo de descoberta" que nunca liberava Check — um jogo buscado ficaria preso como candidato sem poder medir. Isso foi um erro de registro desta decisão, apontado pelo Luiz: não tem lógica o usuário achar o jogo que queria testar e o app dizer que ainda não sabe classificar. Corrigido: elegibilidade (item 2) é o único portão, e quando a classificação é ambígua o Check roda e usa o resultado mais rigoroso entre os perfis candidatos (item 2, regra de segurança) — a ambiguidade nunca bloqueia a medição, só deixa o veredito mais cauteloso.
     - `catalog-v3` continua existindo como o catálogo curado/assinado anterior à Decisão 159, e um jogo automático via IGDB não precisa passar por ele para ser medido — o `AutomaticProfileClassifier` já produz tudo que o motor precisa (perfil(is) candidato(s), confiança, versão, digest) direto da busca.
  2. **`AutomaticProfileClassifier v1` no motor KMP (`apps/android/core/domain`), puro e versionado — substitui a curadoria humana por jogo:**
     - Filtro de elegibilidade: jogo base (sem `parent_game`/`version_parent`, sem ser DLC/expansão/bundle) **e** multiplayer online comprovado — exige `multiplayer_modes.onlinemax >= 2` ou `multiplayer_modes.onlinecoop == true` explícito do IGDB; `game_modes: "Multiplayer"` sozinho não basta para liberar medição (fica só como pista de descoberta).
     - Para cada jogo elegível, produz: perfil principal, lista de perfis candidatos, confiança da classificação, versão da regra e digest da evidência usada — nunca decide perfil único sem esses campos registrados.
     - **Regra de confiança por sinal:** sinal explícito do perfil = peso 50; confirmação em campo independente = peso 25; perspectiva/plataforma coerente = peso 10; franquia coerente = peso 5 (nunca decide perfil sozinha). Perfil único só é atribuído com confiança ≥75, vantagem mínima de 25 sobre o segundo colocado e nenhum conflito duro entre sinais.
     - **Regra de segurança (o que torna isso seguro sem humano no loop):** quando a classificação não atinge esse limiar, o Check é avaliado contra **todos** os perfis candidatos e o motor usa o resultado mais rigoroso entre eles — se qualquer perfil candidato indicaria `EU EVITARIA RANKED AGORA`/`CONDIÇÕES INSTÁVEIS`, o veredito nunca sai como `PRONTO PARA RANKED`. Um jogo tolerante pode, nesse caso, receber um veredito mais cauteloso do que precisaria; o inverso (leniência indevida) é a hipótese proibida.
  3. **Fontes de sinal autorizadas para classificação (não para arte, que segue a cascata da Decisão 159):** campos do IGDB já citados (`genres`, `themes`, `keywords`, `game_modes`, `multiplayer_modes` completo, `player_perspectives`, `platforms`, `franchises`, IDs externos). **Tags da comunidade Steam não entram como fonte de classificação nesta versão** — são votadas por jogador e servem à loja, não a guardrail de score; qualquer uso futuro exige nova decisão e só pode aumentar confiança, nunca afrouxar o resultado.
  4. **Proibido usar telemetria/histórico de medição real para corrigir a classificação do jogo.** O Check mede a rota do aparelho até uma referência regional — o resultado já é interpretado *através* do perfil; usar esse resultado para trocar o perfil é um loop circular. A telemetria remota mínima (Decisão 50) continua sem amostra de rede nem perfil, só funil anônimo, e isso não muda.
  5. **Rota de medição não muda:** todo jogo automático usa exclusivamente a referência regional já homologada no catálogo local (`genericRegion`, confiança média, `regionalReference`). O IGDB nunca fornece host, porta nem servidor de probe. A linguagem na UI precisa ser franca: estimativa regional conservadora para aquele jogo, nunca ping do servidor real.
  6. **Reavaliação automática:** se os sinais do IGDB mudarem para um jogo já publicado no catálogo de medição, ele é reclassificado pelo mesmo classificador na próxima atualização de catálogo — nunca mantém perfil antigo por conveniência quando a evidência que o sustentava já não existe mais.
- **Atualiza/Substitui (governança explícita):**
  - **Decisão 159, item 4** ("os metadados do IGDB... alimentam... o `profileID`... continua sendo decisão curada por pessoa antes de publicar — o IGDB nunca atribui perfil de rede automaticamente"): **substituído.** O IGDB passa a alimentar o `profileID` através do `AutomaticProfileClassifier v1`, sem curadoria humana, sob as regras de confiança e avaliação conservadora acima.
  - **Decisão 159, critério de aceite 5** ("Nenhum jogo é adicionado ao catálogo sem um `profileID` validado por pessoa"): **substituído** por "nenhum jogo recebe perfil de medição sem passar pelo `AutomaticProfileClassifier v1` versionado, com confiança registrada e avaliação conservadora quando ambíguo".
  - Os demais itens da Decisão 159 (artes IGDB→Steam→Apple, cache local, Worker `lagcheck-site`, isolamento do Gamecast) **permanecem vigentes sem alteração**.
- **O que foi explicitamente rejeitado, com o motivo técnico registrado:**
  - Um 4º perfil "genérico conservador" para casos ambíguos — ainda poderia produzir `PRONTO PARA RANKED` para um jogo de perfil real desconhecido; seria troca de um chute por outro com cara de certeza.
  - Reclassificar via telemetria/histórico de medição (item 4 acima).
  - Tags da comunidade Steam como fonte de classificação nesta versão (item 3 acima).
- **Critérios de validação e aceite:**
  1. Nenhum jogo do catálogo de descoberta chega a gerar `GameContext`, rota ou Check sem primeiro entrar no catálogo de medição via `AutomaticProfileClassifier v1`.
  2. O corpus dos 54 jogos (29/11/2026) é vetor de regressão obrigatório; CS2, VALORANT e Rainbow Six Siege são casos de teste nominais — o perfil real precisa sempre estar entre os perfis candidatos retornados pelo classificador, mesmo quando não vence como perfil único.
  3. Em qualquer caso de ambiguidade (confiança <75 ou conflito duro), o veredito do Check é demonstravelmente o mais conservador entre os perfis candidatos — nunca o mais leniente.
  4. Nenhuma amostra de rede ou histórico de medição é usada como entrada do classificador.
  5. A UI nunca atribui veredito, score ou histórico ao nome de um jogo que está só no catálogo de descoberta (candidato).
  6. Cache de descoberta e cache de medição falham de forma independente — falha de um nunca impede o outro nem remove jogos já medíveis.
- **Nota de revisão (29/11/2026, após 2ª rodada de QA do Renan):** a implementação da Fatia 1 do `AutomaticProfileClassifier v1` ainda tinha um caminho que devolvia `CASUAL_REALTIME` como candidato único quando nenhum sinal competitivo/MOBA era detectado — a mesma leniência proibida pelo item 2 acima, só que disfarçada de "não tem outro perfil pra oferecer". Corrigido: **não existe mais nenhum caminho em que `CASUAL_REALTIME` seja candidato único.** Sem sinal classificável, o classificador devolve os três perfis (`BATTLE_ROYALE_COMPETITIVE`, `MOBILE_REALTIME`, `CASUAL_REALTIME`) como candidatos, confiança 0 e `singleProfile = null` — mais cauteloso do que o estritamente necessário, o que esta decisão já aceitava no item 3 dos critérios de aceite. Também corrigido nessa rodada: a confirmação de peso 25 do `MOBILE_REALTIME` exigia vir de um **campo independente** do sinal explícito (tema/keyword de "esports"/"competitivo"), e não mais de outro gênero (`strategy` confirmando `moba`, ambos do campo `genres`), o que não cumpria a regra de confiança por sinal do item 2. **Peso de franquia (+5) formalmente deferido para fatia futura:** a Fatia 1 não implementa o `+5` de franquia citado no item 2 — não existe hoje uma fonte confiável de "franquia conhecida → perfil" sem curadoria (o nome de uma franquia, por si só, não indica gênero de forma determinística), e simular essa confirmação com uma lista hardcoded seria o mesmo problema de confiança fabricada que esta decisão existe para evitar. O campo `franchises` continua sendo aceito e entra no digest de evidência (muda quando o IGDB atualiza a franquia de um jogo), mas contribui 0 ao score até que uma fatia futura traga um mapa curado franquia→perfil com evidência própria, registrado como nova decisão quando isso acontecer. **Nota de revisão adicional (29/11/2026, 3ª rodada do Renan):** a correção da confirmação independente acima ainda deixava `keywords` (ou `themes`) confirmar a si mesmo quando tanto o sinal explícito de MOBA quanto o termo de confirmação vinham do mesmo campo (ex.: `keywords = ["moba", "esports"]`). Corrigido restringindo o sinal explícito de MOBA a `genres` apenas — é o campo onde o IGDB publica isso na prática (Wild Rift, Dota 2, League of Legends) — de modo que a confirmação em `themes`/`keywords` seja sempre um campo genuinamente diferente do sinal explícito, nunca o mesmo campo se autoconfirmando.

#### Decisão 161

**Biblioteca web · capas verticais do IGDB (05/12/2026).** Luiz escolheu a capa de cada jogo no IGDB para a grade da biblioteca web e para a fileira “Mais testados” dentro dela. A prévia deve mostrar a arte inteira na proporção fornecida pelo IGDB, inclusive nas versões em inglês e espanhol. A seleção considera a edição e a plataforma do jogo. O aceite visual ocorre no desktop e no celular antes da publicação.

#### Decisão 162

**Símbolo e wordmark Premium Gaming.** Luiz aprovou a proposta com o L inclinado, check branco, arco único e a escrita “Lagcheck” em branco e roxo sólido. O desenho substitui os rastros, nós luminosos e sublinhado da Decisão 124. A mesma geometria serve à assinatura do site, à marca dentro do app e aos ícones derivados. A validação compara as silhuetas com a proposta aprovada e confere a assinatura em tamanho de uso e o símbolo nas máscaras dos ícones.

#### Decisão 163

**Equipe do LagCheck (06/12/2026).** A pedido de Luiz, os quatro perfis são masculinos. Bruno assume design e pesquisa com jogadores. Marco conduz a conversa e chama apenas os especialistas necessários para evitar trabalho repetido. Marcelo responde por produto, dados, aquisição e sustentabilidade, Camillo por engenharia e metodologia de medição, Renan por auditoria independente, segurança e privacidade. Os registros anteriores preservam a autoria original.

**Aplicação da pesquisa de mercado, produto, aquisição e sustentabilidade de 05/12/2026.** Diretrizes adaptadas às responsabilidades da equipe. O relatório não teve acesso às métricas internas. Marcelo verifica retorno com dados autorizados e Bruno investiga compreensão diretamente com jogadores. A conclusão de um Check por si só não demonstra entendimento. Camillo e Renan verificam protocolo, rota e suficiência da amostra para evitar extrapolar observações do site aos apps. Duração ideal, preço e expansão do Windows seguem como hipóteses que exigem evidência e decisão própria.

#### Decisão 164

**Grafia e consulta estratégica (06/12/2026).** Luiz definiu **Lagcheck** como grafia oficial em texto, inclusive em “Lagcheck Score”. Identificadores técnicos, nomes de arquivos e registros históricos conservam a grafia de origem.

Luiz aprovou a [síntese da pesquisa por tema](INTELIGENCIA-DE-PRODUTO.md) para os quatro especialistas e as sete skills. Marco seleciona o trecho necessário e reaproveita a leitura entre agentes. As propostas comerciais, técnicas e de calendário da pesquisa seguem em avaliação. A aprovação de cada mudança de produto exige decisão própria neste registro.

#### Decisão 165

**Experiência e personalidade do Lagcheck (06/12/2026).** Luiz aprovou ampliar o papel de Bruno nos quatro perfis e sete skills existentes. Bruno decide a proposta de jornada, interação, acessibilidade, linguagem e direção de arte, inclusive em campanhas e lojas. Marcelo define objetivos, público, canais, SEO/ASO, métricas e aceite de produto. Camillo implementa e testa. Renan verifica a entrega, a acessibilidade e a fidelidade das promessas ao build. A equipe reutiliza a mesma evidência e consulta só a especialidade necessária.

O tom de resenha entre amigos tem mais espaço na divulgação e no compartilhamento voluntário. Diagnóstico, confiança e consentimento seguem o [guia de voz](07-voz-do-produto.md#22-humor-por-contexto). A persona é uma hipótese de criação. A avaliação distingue observação, hipótese e teste com jogadores.

Para avaliar toque, adote 44 × 44 pt no iOS e 48 × 48 dp no Android, incluindo a área interativa de controles visualmente menores. Referências de [botões da Apple](https://developer.apple.com/design/human-interface-guidelines/buttons) e [acessibilidade no Compose](https://developer.android.com/develop/ui/compose/accessibility/api-defaults). A aprovação dessas diretrizes orienta o trabalho futuro. Mudanças de telas, vereditos, marca e publicação seguem o fluxo vigente.

#### Decisão 166

**Jornada, navegação e voz comuns no iOS e Android** · 06/12/2026 · Em implementação · Luiz, Produto, Experiência, Engenharia e QA.

Luiz autorizou seis entregas de paridade após a auditoria mobile. A interface deve proteger o toque com teclado ou anúncio tardio, manter a identidade e a navegação entre Início, Jogos, Histórico e Ajustes, separar favorito de medição, explicar a espera e as interrupções, ligar o veredito à evidência e à próxima ação e facilitar a consulta ao histórico e às preferências. A voz é comum aos dois apps, com controles nativos e acessíveis. Por orientação do Luiz, o compartilhamento do resultado usa a mesma capa do IGDB que identifica o jogo no catálogo mobile. Se indisponível, usa a marca neutra. Nenhuma capa é incorporada ao binário.

Luiz relatou que toques acidentais em cartões iniciam testes. A escolha deve permitir sair antes de medir e antes de registrar início ou cancelamento de teste. O Acesso Rápido tem três lugares fixos, sem rolagem lateral. Ao tentar incluir um quarto jogo, a pessoa escolhe qual remover antes de adicionar outro. Só os atalhos do Início iniciam o teste com um toque. Populares, busca e toda a aba Jogos, inclusive seu Acesso Rápido, pedem confirmação. O botão “+” adiciona e o “✓” remove, sem iniciar teste. Essa regra substitui a estrela e a troca automática do quarto jogo. Ações explícitas de teste e reteste continuam diretas, respeitando o consentimento de dados móveis. Não há mudança de score, rotas, política de anúncios ou autorização de publicação.

Conforme a [anotação sobre a aba Jogos](https://app.notion.com/p/42e8625a5671813ea46fc5e7eeb4de2c) e o recorte de Luiz, a ordem é Acesso Rápido, Recentes sem os atalhos já mostrados e catálogo completo. Busca, plataforma disponível (Mobile ou PC e consoles) e histórico pessoal são combináveis. Ordenação por nome A–Z ou Z–A ou último teste pessoal, com jogos sem teste no final. Gênero e ranking da comunidade ficam fora desta rodada.

O banner do Início mantém o mapa ao fundo mesmo com jogo selecionado, como no iOS. As capas de Acesso Rápido, Populares, Recentes e catálogo usam proporção vertical 3:4 e o nome abaixo. A busca usa miniatura de 48 × 64 e o banner usa 92 × 122 em unidades de cada plataforma.

A [pesquisa de 05/12](https://app.notion.com/p/42d8625a567181cebdd3e3fce973e569) recomenda o registro automático e propõe comparar medições com o padrão pessoal. A auditoria encontrou o gráfico sem dados suficientes antes da lista e um anúncio que deslocava a linha do jogo. A adaptação mostra primeiro os testes recentes, com detalhes por toque e comparação de estabilidade acessível sob demanda. A ordem é uma hipótese de experiência. A pesquisa não mediu retenção por composição de tela.

O aceite compara os dois apps com origem identificada, incluindo busca, favorito, desistência, consentimento, medição, resultado e retorno. Separar provas de simulador, emulador e aparelhos físicos.

#### Decisão 167

**Histórico com evolução aberta e lista única** · 06/12/2026 · Vigente · iOS e Android.

Luiz aprovou a proposta de Bruno para comparar a conexão com o próprio histórico. Até dois testes comparáveis, destacar a última medição, explicar o que pesou e mostrar o ping durante aquele teste somente com amostras disponíveis. Indicar quantos testes comparáveis faltam. Com três ou mais, abrir a evolução no topo, com contexto, resumo, gráfico de ping por teste e comparação. Usar o motor de estabilidade vigente, sem recalcular o veredito. Não ligar contextos incompatíveis. Inconclusivos ficam consultáveis e fora da tendência.

Períodos de 7, 14 e 30 dias, padrão de 14. Uma lista cronológica filtrável por jogo substitui as seções repetidas. Mostrar nome e veredito completos, abrir detalhes sem iniciar teste e oferecer todos os testes. Limpeza no menu com confirmação. Anúncio após o conteúdo, nunca no vazio. Usar os três idiomas e permitir leitura acessível. A validação compara os estados vazio, medição única, inconclusivo, histórico suficiente e troca de filtro. O gráfico de uma sessão e a curva entre sessões precisam de títulos distintos.

O recorte inicial acompanha o jogo mais recente. O filtro de jogo ou rede muda o conjunto exibido. O nome da região vem do registro da medição. Uma região desconhecida recebe um rótulo genérico no idioma do app. Não mostrar chaves de tradução, identificadores de região ou versões de regra. O gráfico só une testes comparáveis.

#### Decisão 168

**Leitura rápida de 20 segundos e teste completo** · 06/12/2026 · Vigente para iOS e Android.

Luiz aprovou dois modos, mapa nos dois, leitura de Wi-Fi e preferência persistente em Ajustes. O Completo é o padrão inicial. Alterar o modo na confirmação de um jogo vale só para aquele teste. Testar agora e os três atalhos do Início respeitam o padrão. Jogos, busca e Populares continuam exigindo confirmação. A preferência nunca substitui o consentimento para a carga de até 10 MB em dados móveis. O Rápido usa apenas sondas leves, sem a transferência de carga.

O Rápido tem orçamento de 20 segundos desde o início autorizado, incluindo preparação da rota. A janela usa respostas UDP aceitas em repouso, com pelo menos 20 respostas válidas, e descreve ping típico e maior resposta observada. Sem base suficiente, informar que não foi possível medir. Nunca emitir nota, recomendação para ranked, evolução, anúncio ou registro de Histórico no Rápido. Oferecer iniciar um Completo, que mede as duas fases inteiras em sessão própria. Cancelamento, troca de rede e segundo plano descartam a sessão parcial. A regra de veredito do Completo permanece intacta.

A etapa se chama Wi-Fi. Mostrar a variação observada nas consultas locais, separada do ping da rota, sem afirmar potência de sinal ou atribuir causa. Se faltarem respostas, informar a limitação. Manter o mapa e a leitura local na mesma jornada sem espera artificial. A pesquisa §09–10 e a comparação local de janelas demonstraram que a leitura curta pode omitir picos tardios e piora sob carga. Validar janelas, navegação, preferências, tempo e isolamento do Histórico. Prova física de rede e rádio pendente.

A medição usa uma única tela desde a busca da rota. Modo, duração, etapa e contexto vêm antes do mapa. O ping, a barra de progresso e a lista de etapas ficam abaixo. A referência durante a carga é o ping típico em repouso. O ping aparece direto no fundo nos dois modos, sem card, faixa, contorno ou sombra. A tipografia e a barra de progresso dão destaque ao número. Cancelar permanece no rodapé.

#### Decisão 169

**Boas-vindas para quem instala ou atualiza** · 06/12/2026 · iOS e Android.

Na primeira abertura desta atualização, apresentar três etapas curtas a todos, inclusive a quem já tem histórico. Apresentar o app, comparar Rápido e Completo e mostrar como adicionar até três jogos no Acesso Rápido pelo + da capa. Explicar que o teste mede a rota até um servidor de referência para jogos e que a partida pode usar outra rota. A ilustração é local, sem leitura de posição ou resultado simulado. Não pedir permissões, mostrar publicidade ou iniciar medições nessa tela.

Pular fica visível em todas as etapas. Avançar e voltar não concluem a apresentação. Tanto Pular quanto Entendi dispensam a apresentação e salvam a escolha localmente, sem alterar jogos, preferências ou histórico. O marcador é próprio desta apresentação e independe da versão do aplicativo. Conferir ambos os botões, nova abertura, entradas por link, três idiomas e texto ampliado.

#### Decisão 170

**Posição e frequência dos anúncios nativos** · 06/12/2026 · iOS e Android.

Manter um único Native Advanced compacto após o conteúdo de cada tela autorizada. No Início, depois de Populares. Em Jogos, ao final do catálogo normal, fora de pesquisa, filtros e estados vazios. No Histórico com dados, depois da nota de armazenamento. No Resultado válido do Completo, após as ações e o mapa. Permanecem as restrições de consentimento, canal e telas sem anúncios.

Reservar espaço sem interação durante a solicitação. Liberar a reserva se a carga falhar, se faltar consentimento ou se a solicitação for suprimida. Manter o anúncio enquanto a tela estiver viva e elegível. Dentro do mesmo processo, aguardar pelo menos cinco minutos desde a última solicitação para pedir outro anúncio na mesma posição, inclusive após falha. Trocar de aba não reinicia esse intervalo. Não há atualização automática por tempo nem garantia de variedade entre posições. Conferir retornos rápidos, limite de cinco minutos, posições independentes, histórico vazio e consentimento.

#### Decisão 171

**06/12/2026 · Implementada localmente · iOS e Android.** Luiz autorizou a expansão independente pelo IGDB, preservando os 124 jogos do catálogo público, o motor, as rotas e custo recorrente zero. A prova encontrou 2.541 candidatos após triagem, inclusive jogos com classificação ambígua. A presença de serviços encerrados entre os registros com sinal online impede promover o lote inteiro automaticamente. A recomendação foi adaptada para exigir evidência por plataforma e confirmação de disponibilidade antes da inclusão. A verificação de disponibilidade é separada da classificação automática da Decisão 160.

Distribuir uma cópia complementar local versionada e atualizável por arquivo estático, com última versão válida e falha isolada. Usar ID numérico do IGDB para novas entradas, preservar identidades atuais e impedir sobreposição de edições. Buscar e filtrar na mesma biblioteca. Reutilizar Histórico, Acesso Rápido, confirmação e modos de medição. Exibir apenas plataformas comprovadas, com referência regional. Sem consulta ao Gamecast, alteração no motor ou publicação nesta etapa.

O aceite exige os mesmos IDs e plataformas nas duas cópias, rejeição de dados inválidos, preservação da base, testes de busca e medição e conferência nos dois apps. A publicação depende de autorização separada e da verificação das condições comerciais e de atribuição do IGDB.

A revisão 2 empacota 89 novos jogos com disponibilidade documentada por plataforma. Os 89 passaram pelo classificador existente. Em 83 casos o motor conservou os três perfis candidatos. A [rotina de atualização](../shared/catalog/README.md) usa o IGDB diretamente e prepara o arquivo estático sem deploy automático.

#### Decisão 172

**06/12/2026 · iOS e Android.** A inclusão de jogos compatíveis com o contrato atual precisa chegar a clientes já instalados sem nova versão nas lojas. Luiz autorizou a segunda leva por popularidade e relevância competitiva e a preparação do iOS 2.0. O número da versão do aplicativo é independente da revisão do catálogo.

Priorizar partidas sensíveis a atraso, confirmar a oferta online de cada plataforma e manter o classificador intacto. A rotina [somente site](../shared/catalog/README.md) grava um arquivo estático cumulativo de revisão maior. No aplicativo, usar a última revisão local válida e consultar novidades ao abrir ou retornar ao primeiro plano, com intervalo mínimo de seis horas. Uma atualização normal dos binários pode trazer uma cópia offline mais atual. Nenhum acesso ao Gamecast ou custo recorrente adicional.

A primeira versão compatível e o arquivo público precisam estar disponíveis para o recurso funcionar em produção. A 1.2 publicada não inclui esse leitor. O aceite local verifica a atualização de uma instalação anterior, a reabertura sem rede, a rejeição de revisões inválidas ou antigas e a preservação dos jogos existentes. Publicações permanecem separadas.

A revisão 3 preserva os 213 títulos e soma 20 jogos. A triagem confrontou popularidade, oferta nas lojas, modalidade online e relevância para latência. A seleção favoreceu 17 jogos para PC, dois para Xbox One e um para iOS e Android. Os 109 jogos do complemento foram aceitos pelo classificador existente. A validação local simulou respostas de rede nos dois leitores e conferiu o arquivo servido pelo site em ambiente local. Sem prova de disponibilidade de cada partida ou de entrega em produção.

#### Decisão 173

**06/12/2026 · Vigente · Produto e Design.** Luiz aprovou a segunda proposta visual da App Store 2.0 em inglês americano. A sequência abre com o veredito positivo da capa A, mostra o Rápido até a Virgínia do Norte e traz uma ação prática no Completo. Jogos e Histórico fecham a série. As cinco peças usam a moldura oficial do iPhone 17 Pro prateado. A capa B permanece como alternativa.

A aprovação cobre a direção visual. Antes de publicar, conferir as [capturas e os direitos de uso](lojas/listing-app-store.md) e obter autorização para o envio.

#### Decisão 174

**11/12/2026 · Em implementação · Site.** Para o jogador voltar, o site ganha uma tela própria com os checks feitos nele: `/historico/` (também em `/en/historico/` e `/es/historico/`, mesmo nome de rota nos três idiomas, `noindex`, fora do sitemap). Antes só havia uma faixa com as quatro últimas leituras dentro do resultado.

- **Fica só neste navegador.** `localStorage`, sem conta, sem sincronização, sem Worker ou endpoint novo e sem custo. O histórico nunca entra em evento de analytics nem se mistura com o dos apps. A política de privacidade ganha a seção "Histórico neste navegador" nos três idiomas.
- **Formato v2** (`lagcheck_web_history_v2`), com migração da v1 e limite de 100 checks ou 90 dias. Cada leitura tem estado: válida, parcial (sem carga validada) ou inconclusiva. A inconclusiva guarda só data, jogo e região, sem números.
- **Regras de leitura** (Decisões 143 e 167): a curva só aparece com 3 ou mais checks válidos da mesma região e do mesmo estado, e nunca liga regiões diferentes. Parcial e inconclusivo ficam fora da curva e das médias. A média passa a comparar só região e estado iguais. Medição pelo navegador é estimativa: sem Score, sem perda de pacotes e sem causa.
- **Entradas:** a linha "último check" (que vira link), o resultado, o menu e a home para quem já testou. Sem notificação, e-mail, sequência ou ranking.
- **Controle do usuário:** apagar tudo, com confirmação, e apagar um item. Exportar CSV fica para a fase 2.
- **Retorno medido sem inflar:** `days_since_last_check` em faixas (0, 1, 2–7, 8 ou mais) e os eventos `history_viewed` e `history_cleared`, sem valores. A sessão separa reteste imediato de retorno em outro dia.

Publicar o site continua exigindo pedido expresso de Luiz. Antes de publicar, o texto da política precisa cobrir também o envio de amostra por operadora (`/api/isp-sample`), que hoje não consta na política; a revisão cabe a Renan e Luiz. Aceite: testes do motor de histórico (migração v1→v2, JSON corrompido, limite e idade, inconclusivo fora das médias, regiões separadas, curva com 3 ou mais, storage que falha, duas abas, apagar), `astro check`, build do site e conferência das três rotas em celular, com teclado e leitor de tela.

#### Decisão 175

**11/12/2026 · Alterada pela Decisão 177 · iOS, Android e site.** Um jogador do Rio testou um jogo sem servidor no Brasil e o app e o site mostraram "São Paulo". Causa: a pré-leitura da Decisão 90 mede todas as regiões AWS e vence a de menor latência, sem saber onde o jogo roda; a tela mostrava só o nome da cidade, o que lê como "o jogo roda em SP". Luiz escolheu corrigir direto pela região real do jogo.

- **Escopo regional por jogo** (`game-region-scope-1`, no motor KMP, no espelho do iOS e no site). Uma lista local, versionada e curada de jogos com **fonte oficial** e data de conferência, que diz em quais regiões o servidor do jogador no Brasil roda. Jogo com escopo: a pré-leitura mede só essas regiões (cruzadas com as homologadas) e o resultado mostra a mais próxima onde o jogo roda, como estimativa ("região do jogo"). Sem Brasil na lista, a latência maior aparece como ela é.
- **Jogo sem escopo** (todo o lote IGDB e qualquer jogo sem fonte oficial): nada muda na medição, mas a tela nunca diz que aquela região é o jogo. O texto é "rota de referência", sempre com a ressalva.
- **Sem invenção.** Entrada sem fonte oficial não entra na lista. Escopo com localização exata não publicada pelo jogo usa o grupo da região (ex.: América do Norte) e a pré-leitura escolhe a mais próxima do grupo. Escopo que não cruze com nenhuma região homologada é ignorado, e vale o caso sem escopo. Poucas respostas válidas continuam dando inconclusivo, sem trocar de região em silêncio.
- **Não muda:** score, veredito, thresholds, `regional-selection-1`, Worker, telemetria, catálogo assinado (`catalog-v3`) e custo. A lista é um arquivo do build, não do envelope assinado. A versão do escopo vai no resultado para o histórico não misturar leituras de antes e de depois.
- **Efeito esperado:** o mesmo jogador pode ver latência e veredito piores em jogos sem servidor no Brasil. É o que ele vive na partida.
- **Lista inicial** (fonte oficial, conferida em 11/12/2026): Fortnite (Epic: região Brasil, subregião São Paulo), VALORANT (Riot: São Paulo no Server Select), League of Legends (Riot: hospedado em São Paulo) e Genshin Impact (HoYoverse: servidores América, Europa, Ásia e TW/HK/MO, nenhum na América do Sul; localização da América não publicada, então grupo América do Norte). Os demais jogos ficam sem escopo até Luiz e Renan aprovarem fonte.
- **Fora desta entrega (pendente):** a tela do iOS ganhou o texto de região do jogo no commit `7042563`. Textos antigos do iOS com "São Paulo" fixo (`quick_check.context.reference_compact`, `quick_check.measuring.region`, `deep_check.measurement.context`) não são usados no código e ficam para limpeza.
- **Aceite:** vetores iguais no Kotlin, no Swift e no TypeScript (jogo com Brasil, jogo sem Brasil, jogo sem escopo, escopo sem cruzamento, resposta insuficiente); texto em PT-BR, EN e ES; sem alegar servidor do jogo quando não há escopo. Conferência em aparelho no Rio e publicação seguem como provas separadas.

#### Decisão 176

**11/12/2026 · Vigente · Governança.** Luiz pediu a redução da squad. O `docs/05` §2 ainda listava Giam, Iury, Rian, Breno e Nico e atribuía a Giam o papel de product owner e o veredito final pelas sete perguntas, enquanto o `AGENTS.md` e as Decisões 163 e 165 nomeavam Marcelo para o aceite. Havia dois donos para a mesma função e nenhum para a regra de veredito.

- **Equipe:** Marco, Bruno, Camillo e Renan. Marcelo sai da squad e o seu perfil (`.codex/agents/marcelo.toml` e `.agents/agents/marcelo.md`) é removido. Giam, Iury, Rian, Breno e Nico continuam apenas como histórico.
- **Marco** conduz a conversa com Luiz e assume o que era de Marcelo: público, estratégia, o que medir em SEO/ASO, retenção, receita e o aceite pelas sete perguntas (skill `product-acceptance-review`). Marco não tem perfil próprio: é a sessão principal.
- **Luiz** decide negócio, publicação, preço, marca, promessa pública e mudança de escopo.
- **Camillo** responde pela regra de veredito e de score, além da engenharia e dos testes. Mudança que altere a promessa ao jogador precisa da aprovação de Luiz.
- **Bruno** e **Renan** não mudam: experiência, voz e arte; auditoria independente do build, segurança e privacidade. A revisão independente de Renan segue obrigatória em diagnóstico, rede, dados, anúncios, integrações, fluxos críticos e distribuição.
- As Decisões anteriores que citam Marcelo, Priscila ou as pessoas do `docs/05` preservam a autoria original.

Aceite: `AGENTS.md`, `.agents/WORKFLOW.md`, as skills e `docs/05` e `docs/07` sem referência a Marcelo como responsável vigente, e só quatro perfis em `.codex/agents/` e `.agents/agents/`.

#### Decisão 177

**12/12/2026 · Aprovada por Luiz · Rota e banco no ar em 12/12/2026; apps e leitura pelo site não publicados · Android, iOS e site.** Nenhum app tem catálogo local. O catálogo do Lagcheck é remoto e vem do banco usado pelo Gamecast. Substitui o mapa de região embutido que esta decisão registrava em 11/12/2026 (commit `7042563`, não publicado).

- **Texto anterior.** Este texto substitui a primeira redação da 177 (mapa de região embutido, `game-region-scope-2`), preservada no commit `7042563`.
- **Fonte.** D1 `gamecast-catalogo-lab`, em tabelas `lagcheck_*` acrescentadas sem tocar nas linhas do Gamecast. A carga de multiplayer do Lagcheck tem prioridade. Banco verificado em 12/12/2026 com 19% do catálogo importado.
- **Rota.** `/v2/catalog` no Worker `lagcheck-site`, só leitura, sem Worker novo.
- **Cache.** Persistido no aparelho, renovado a cada 24 h. Vencido e sem internet, vale o antigo. Primeira abertura sem internet: estado de erro existente e tentar de novo.
- **Elegibilidade.** Só jogo principal, remake ou remaster com multiplayer online comprovado: `multiplayer_modes` do IGDB, modo MMO ou Battle Royale, ou categoria online da Steam. Sem prova, o jogo não aparece.
- **Aprovados pelo produto.** Em 12/12/2026 Luiz mandou entrar Roblox, Clash Royale, Wild Rift, Minecraft e COD Mobile, mesmo sem prova na IGDB ou classificados como port. Em seguida mandou entrar **todos os jogos que já estão no Lagcheck** e manter neles o perfil de hoje. Ficam numa lista no banco (`lagcheck_overrides`), que vale acima da regra. A prova de online e a classificação nova valem só para jogos novos.
- **Lista.** Populares em páginas e busca no servidor.
- **Arte.** Capa e arte do IGDB no maior tamanho do formato que cada espaço já usa, com atribuição visível. Luiz declarou ter autorização da IGDB. Sem redesenho.
- **Perfil.** Classificação automática pelo tema ou modo principal. O que não encaixa usa `CASUAL_REALTIME` como perfil genérico. Score, veredito e limites não mudam.
- **Região.** Só fonte oficial é região confirmada: o Check mede as confirmadas e vale a mais próxima. Sem confirmada, um seletor aparece antes do teste (ver o início direto abaixo), com a estimativa sugerida. A pessoa pode trocar a região durante o teste: o teste corrente é cancelado e outro começa. A escolha é lembrada por jogo quando Ajustes está em Automático. Região fixa em Ajustes continua mandando.
- **Início direto para quem está onde o jogo tem servidor (12/12/2026, Luiz).** Regra `game-region-scope-4`: sem região confirmada, quem está num continente com região conhecida do jogo começa o teste direto nela; os demais veem o seletor. O continente vem da localização aproximada pelo IP, consultada só nesse caso e sem guardar nada (novo uso em relação à Decisão 123, que a usava no mapa).
- **Seletor manual em quatro jogos.** Apex Legends, Call of Duty: Warzone, Call of Duty: Mobile e League of Legends: Wild Rift não têm fonte oficial de onde ficam os servidores. A estimativa de América do Norte vale só para quem está lá; para os demais o seletor abre sem sugestão e sem nada marcado (`manualRegion` na lista aprovada).
- **Seletor com mapa (12/12/2026, Luiz).** Título "Escolha o servidor". O mapa de medição fica no topo e reage: o continente tocado é aproximado e a folha desliza para o lado com as cidades; a cidade escolhida ganha a rota a partir de "Você" antes de a folha fechar. Android, iOS e App Clip.
- **Versões antigas.** `/api/catalog-v3.json` não muda. Falta `expanded-v1.json` voltar a responder.
- **Atualização do banco.** A carga de 12/12/2026 foi única (919 jogos, 556 visíveis). A atualização automática só começa quando o Worker do Gamecast for publicado com `LAGCHECK_SYNC=enabled`.
- **Altera:** 106 (catálogo embutido), 159 (isolamento do Gamecast), 160 (perfil mais rigoroso na dúvida), 171 e 172 (arquivo complementar), 18, 44, 71 e 88 (arte autoral como principal), 175 (mapa embutido), 22 e 90 (teste começa sozinho sem região confirmada).
- **Parada obrigatória:** antes de tirar o catálogo local dos apps, Luiz aprova o relatório dos jogos que sumiriam e dos que mudam de perfil.
- **Limites conhecidos:** região automática só existe para jogos da Valve; cidade sem ponto de medição AWS é medida pela mais próxima; o plano grátis do D1 limita tamanho e gravações diárias, divididos com o Gamecast; a categoria online da Steam vem de um endpoint sem contrato.
- **Aceite:** instalação limpa com e sem internet, cache vencido, jogo sem região, troca durante o teste, região fixa em Ajustes, versão antiga funcionando, rotas do Gamecast iguais antes e depois.

#### Decisão 178

**12/12/2026 · Aprovada por Luiz · Em implementação · iOS e Android.** O jogador quer medir a conexão sem depender do catálogo: um servidor que ele conhece, a própria rede ou a internet. Base: PRD "Lagcheck | Diagnostics" no Notion e Discovery em `docs/auditorias/diagnostics-d0-discovery.md`.

- **Leitura neutra.** Contrato `diagnostics-reading-v1` no motor KMP: mediana, p95, mínimo, máximo, jitter, perda e protocolo medido. Sem nota 0–100 e sem veredito de ranked. Não entra na curva `stability-summary-v2` nem no score de jogo.
- **Servidor personalizado (DX-01).** IP ou hostname e porta, com os IPs resolvidos (IPv4/IPv6) à vista. Mede primeiro por UDP (Steam A2S). Se o destino não responder por UDP, cai para TCP Connect, e a tela diz "conexão TCP, não mede a perda do jogo". O protocolo usado sempre aparece. Sem varredura de portas. Cancelar, repetir e salvar.
- **Minha rede (DX-02).** Só Wi-Fi e dados móveis: o app mobile não mede Ethernet. VPN segue como hoje. iOS declara `NSLocalNetworkUsageDescription`. Gateway é leitura observacional: sem resposta vira "não observável", nunca culpa do roteador.
- **Internet (DX-03).** Referências regionais com os beacons AWS GameLift já usados pelo app. Sem medidor de Mbps, sem proxy de ping no backend, custo zero.
- **Favoritos e histórico (DX-04).** Locais, por destino, separados do Acesso Rápido de jogos (Decisão 166).
- **Entrada (Bruno, `ux-design-audit`).** No Início, uma linha `#15181E` abaixo da grade POPULARES e antes do anúncio nativo, sem card e sem roxo. "Raio-X da conexão" / "Connection X-ray" (nome escolhido por Luiz em 12/12/2026), apoio "IP, minha rede ou internet". As 4 abas não mudam.
- **Privacidade.** Telemetria só categórica (`target_kind`, `protocol`, `network_type`, `outcome_status`). Proibido enviar IP, hostname, porta, gateway, SSID ou MAC. Sem anúncio nas telas do diagnóstico. Worker `nolaggy-deep-check` não muda.
- **Fora do D1:** diagnóstico correlacionado (D2), regiões, carga e comparação (D3), monitoramento e rota (D4), DNS, NAT e catálogo colaborativo (D5), ICMP nativo.
- **Aceite:** vetores de teste de `diagnostics-reading-v1` no `:core:domain`; testes de unidade e UI nas duas plataformas; prova em iPhone físico (com Rede Local negada) e Android físico (Wi-Fi, dados móveis, VPN, permissão negada); destino sem UDP caindo para TCP com o rótulo certo; host inválido não inicia; revisão do Renan para privacidade e integridade diagnóstica.

## Como Registrar Novas Decisões

1. Adicione a linha correspondente no [Índice Rápido](#índice-rápido-de-decisões-e-status-de-vigência) marcando o status como `Vigente` (ou indicando se substitui alguma decisão anterior);
2. Adicione uma nova subseção numerada ao final deste documento detalhando:
   * **Título**
   * **Status Atual** (`Vigente`, `Superada por X` ou `Em implementação`)
   * **Frentes envolvidas**
   * **Contexto, Problema e Decisão Tomada**
   * **Critérios de validação e aceite**
3. Nunca crie arquivos separados de decisão.

**Ajuste (12/12/2026, pedido por Luiz):** no teste de servidor, se as 5 primeiras tentativas de conexão TCP falharem sem nenhuma resposta, o app encerra e mostra "Sem resposta", sem completar as 20. Se qualquer uma responder, a série segue até o fim.

## Decisão 179

**Raio-X na barra e Histórico como atalho** (12/12/2026, aprovada por Luiz; refina as Decisões 80, 98, 166 e 178).

- **Barra:** `Início`, `Jogos`, `Raio-X` e `Ajustes` (`Configurações` no Android). O título da tela segue "Raio-X da conexão". Sai a linha de entrada do Raio-X no Início.
- **Histórico:** deixa de ser aba e vira tela empilhada, com voltar. Entradas: card "Último teste" no Início, abaixo de `Populares`; ícone no canto superior direito de `Jogos`; e os atalhos que já existiam (detalhe do jogo e Ajustes no Android).
- **Card "Último teste":** jogo, veredito e quando. Não aparece sem teste salvo.
- **Anúncio do Início:** passa a ficar entre `Acesso rápido` e `Populares`. Regras de consentimento e frequência das Decisões 82 a 157 não mudam.
- **A observar:** se a falha de carregamento do anúncio desloca `Populares` de forma perceptível e se o histórico continua sendo encontrado. Sem dado de uso ainda.

## Decisão 180

**Anúncio nativo no Raio-X** (12/12/2026, aprovada por Luiz; amplia as Decisões 82, 96, 97, 146 e 157).

- O Raio-X passa a ser a quinta superfície com Native Advanced, **somente com resultado concluído na aba em vista**, no fim da tela.
- Sem anúncio antes de medir, medindo, em falha, cancelamento, amostras insuficientes ou sem resposta, e com o teclado aberto.
- Consentimento UMP e janela de frequência seguem as regras existentes.
- **Blocos próprios (criados por Luiz):** Android `ca-app-pub-5542349230926522/7441677486` e iOS `ca-app-pub-5542349230926522/4595701498`. No Android o ID entra pelo release (`lagcheck.admobNativeXrayUnitId`; secret `ADMOB_NATIVE_XRAY_UNIT_ID` no CI).
- **Antes de publicar:** criar o secret no GitHub e revisar a política pública e as declarações das lojas.

## Decisão 181

**Palavras-chave nos anúncios e AdMob de teste no debug** (12/12/2026, aprovada por Luiz; refina as Decisões 82, 96 e 180).

- Todo pedido de anúncio leva palavras fixas sobre provedor, internet, roteador, rede doméstica e jogos online, mais o endereço público do site como contexto (ampliado a pedido de Luiz para atrair ofertas de rede no lugar de anúncios genéricos). Nenhum dado da pessoa, do jogo escolhido ou da medição vai junto. Não há garantia de anúncio de jogo.
- Builds de debug usam somente os IDs de teste do Google, no Android e no iOS, mesmo que a máquina tenha IDs reais configurados.
- Sem ATT e sem mediação.

## Decisão 182

**Funil completo e correlação por jornada e tentativa** (12/12/2026, aprovada por Luiz; complementa as Decisões 108, 109 e 178). Só Android e iOS.

- O usuário é o identificador anônimo de instalação que o Firebase já usa. Nenhum identificador permanente, conta ou dado pessoal novo.
- Todo evento leva `journey_id`, aleatório, só em memória, renovado após 30 minutos sem eventos.
- Cada tentativa de teste leva `attempt_id` do início ao resultado, detalhes, compartilhamento e reteste, além de `test_mode` (`quick` ou `complete`) e `duration_ms` no desfecho. Uma tentativa tem no máximo um desfecho.
- Todo desfecho leva `outcome`: `valid`, `inconclusive`, `failure`, `cancelled` (só ação explícita) ou `interrupted` (segundo plano, troca de rede ou de região). `result_viewed` conta uma vez por tentativa.
- Ambiente: `environment` (`production` ou `testing`) e `app_build` como propriedades do usuário. No Raio-X, o iOS passa a enviar os mesmos valores do Android.
- O funil mínimo do Worker (`/v1/telemetry`) continua contando só o teste completo.
- O modo Rápido entra no funil (`lagcheck_started`, `completed` com `result_class = quick_reading`, `inconclusive`, `cancelled`).
- No iOS, sair no meio do teste (segundo plano ou fechar) passa a registrar o cancelamento, inclusive no Raio-X.
- `journey_id` e `attempt_id` não devem virar dimensão personalizada no GA4 (cardinalidade alta). Analisar jornada por jornada exige exportar para o BigQuery, ação de console ainda não decidida.
- A opção de excluir a coleta continua valendo, e nada de IP, SSID ou endereço de servidor é enviado.

## Decisão 183

**Time único de agentes** (19/12/2026, aprovada por Luiz; substitui a composição das Decisões 165 e 176).

- O time é o mesmo em todos os projetos e vem do repositório `gmmattey/time-agentes`. Não se edita o agente aqui.
- Lucas substitui Marco na conversa, no produto e no aceite. Davi assume experiência, voz e arte no produto, e Gui as campanhas e peças de loja, no lugar de Bruno. Camillo e Renan permanecem.
- Mateus (arquitetura), Gui e Caio (negócio) entram sob demanda.
- Passa a valer o Handoff em `.agents/handoffs/`, sem segredo ou dado pessoal, por o repositório ser público.

## Decisão 184

- **Data:** 14 de dezembro de 2026.
- **Título:** Check Completo em cerca de 42 segundos.
- **Status Atual:** **Vigente (em implementação).** Sem distribuição antes de teste em iPhone e Android físicos, em Wi-Fi e rede móvel.
- **Frentes envolvidas:** Luiz (decisão), Camillo (regra e engenharia), Renan (validação).
- **Contexto:** o Check levava cerca de 64 s (Decisão 135): 60 medições por fase, uma a cada 500 ms, em repouso e sob carga. Luiz pediu para reduzir sem perder qualidade e escolheu a opção de 42 s.
- **Decisão:**
  1. **`sample-quality-v3`:** as mesmas 60 medições por fase, agora uma a cada **350 ms** (janela de envio de 21 s, fechamento em 23 s). Timeout de 2 s, mínimo de 20 respostas e perda por pacote (1,67%) não mudam.
  2. **Encerramento antecipado:** a fase termina assim que os 60 envios têm um desfecho (resposta ou timeout vencido). No Android, com perda, espera até o fechamento; no iOS pode encerrar até 1 s antes, depois do último timeout.
  3. **Desistência antecipada com o mesmo tempo de antes:** 6 sem resposta nos 9 primeiros envios (eram 4 em 6); 70% de perda entre o 9º e o 14º (eram 6º a 10º); 9 sem resposta seguidas depois (eram 6).
  4. **`spike-pattern-v3`:** dois picos viram padrão recorrente numa janela de **7** medições (eram 5), para manter cerca de 2,5 s.
  5. **Sem mudança:** nota, veredito, limites por perfil, versões de perfil, `deep-load-impact-v4`, teto de dados, catálogo e Worker. O Rápido segue com 20 s.
  6. **Site:** o teste do navegador mantém 30 medições por fase e passa a usar 350 ms. A configuração é só do Lagcheck; o executor compartilhado com o SignallQ não muda. Como a fase de carga encurta, o mínimo de dados para ela valer no site passa de 5 para 3,5 MB, mantendo a mesma velocidade mínima.
- **Limite do servidor:** os beacons da AWS aceitam 3 envios por segundo por IP e porta. O ritmo novo usa 2,86. O ritmo não pode subir sem nova decisão.
- **Evidência:** três rodadas de 60 envios por ritmo (500, 400 e 350 ms) contra `sa-east-1`, de um Mac, só em repouso: nenhuma perda em nenhuma rodada e diferença de P50 entre ritmos dentro da variação entre rodadas. Não foi medido sob carga, em aparelho nem em rede móvel.
- **Troca aceita:** cada fase observa 21 s em vez de 30 s; um problema raro tem menos chance de aparecer.
- **Pendência, fora desta decisão:** a carga para ao atingir o teto de dados. Medido em 14/12/2026 a 220 Mbps, os 60 MB do Wi-Fi terminam em cerca de 2 s; o resto da fase "sob carga" mede a conexão parada e a mediana quase não sobe (ping de 14 ms em repouso, 21 a 26 ms com a carga ativa, cerca de 15 ms no resto). Corrigir exige mais dados ou outro método de medição e precisa de decisão de Luiz.
- **Critérios de aceite:** testes do motor, do iOS, do Android e do site passando; aparelho real em Wi-Fi e rede móvel sem perda nova em relação à versão atual.

## Decisão 185

- **Data:** 14 de dezembro de 2026.
- **Título:** A leitura sob carga mede só a rede ocupada.
- **Autorização:** Luiz pediu a correção ("corrija a medição sob carga").
- **Problema:** o teto de 60 MB no Wi-Fi (10 MB no celular) acaba em cerca de 2 s numa conexão de 220 Mbps. O resto da fase media a rede parada, e a mediana quase não subia. Medição de 14/12: ping de 14 ms parado, 21 a 26 ms durante o download, 15 ms no resto da fase.
- **Método (Android e iOS):**
  - A fase de carga começa a enviar no primeiro byte recebido e para quando o download termina (no máximo 21 s).
  - Os envios saem por **20 portas UDP**, cada uma a cada 350 ms, escalonadas (um envio a cada 17,5 ms no total). Cada porta respeita o limite de 3 envios por segundo da AWS.
  - **Mínimo de 30 envios:** se o download acabar antes, completa até 30 no mesmo ritmo.
  - Só rotas GameLift usam várias portas; as demais seguem com uma.
  - O vigia de conexão morta (`sample-quality-v3`) e a leitura ao vivo na tela olham só a primeira porta, que tem o mesmo ritmo de antes.
- **Regra (`deep-load-impact-v5`):** como a série de carga passa a ter de 30 a cerca de 1.200 envios:
  - picos sob carga são convertidos para "a cada 60 envios" quando há mais de 60;
  - pacotes perdidos a mais usam como base o número de envios, limitado a 60 (abaixo de 60, conta pacotes reais; acima, vale a taxa);
  - o jitter compara só respostas consecutivas **da mesma porta**: portas diferentes podem pegar caminhos diferentes, e isso não é jitter da conexão.
- **Histórico (iOS):** a série sob carga é gravada compacta; registros antigos continuam abrindo.
- **Não muda:** limites por perfil, nota de repouso, fase de repouso, teto de dados e consentimento, catálogo, Worker. O site já mantinha o download durante toda a fase e não muda.
- **Duração:** em conexão rápida a carga passa a durar poucos segundos, e o teste completo pode cair para cerca de 30 s. O texto passa a dizer "até 45 s".
- **Limites conhecidos:**
  - acima de cerca de 1 Gbps no Wi-Fi ou 200 Mbps no celular, o download dura menos que os 30 envios, e a leitura volta a pegar rede parada;
  - em rotas sem GameLift (uma porta) os 30 envios levam cerca de 10 s, e o limite passa a valer acima de cerca de 50 Mbps no Wi-Fi ou 8 Mbps no celular (nenhuma rota assim no catálogo embutido hoje);
  - o gráfico mostra no máximo 60 pontos da carga e pode não desenhar todo pico que pesou no veredito;
  - os envios densos acordam mais o rádio que os do repouso, o que pode esconder alguns milissegundos de piora;
  - a perda medida com 20 portas ficou em até 1% no Mac, com e sem download. Falta medir em iPhone e Android, em Wi-Fi e rede móvel.
- **Antes de distribuir:** prova em aparelho real, como na Decisão 184.

## Decisão 186

- **Data:** 14 de dezembro de 2026.
- **Título:** A rede ocupada dura o bastante para medir e a barra termina.
- **Autorização:** Luiz ("o download deve durar tempo suficiente para medir") e escolha dos tetos: **300 MB no Wi-Fi e 50 MB no celular**.
- **Problema:** com 60 MB no Wi-Fi e 10 MB no celular, o download acabava em 1 a 3 s. Depois da Decisão 185 a sondagem parava junto, a barra ficava no meio e o resultado entrava de repente, parecendo falha.
- **Regra (`load-transfer-v4`):**
  - O download da fase de carga dura **10 s**, como no site.
  - Teto por teste: **300 MB no Wi-Fi** e **50 MB no celular** (o consentimento passa a dizer 50 MB). Pedidos de 10 MB ao Worker; um pedido sem nenhum byte encerra aquela fila.
  - A barra da fase segue o download (tempo ou volume, o que estiver mais adiantado) e chega ao fim antes do resultado.
  - Wi-Fi que gasta franquia (roteado do celular, limitado ou em Modo de Poucos Dados) vale como dados móveis: consentimento e teto de 50 MB. No Android isso inclui VPN que o sistema marque como limitada.
  - No iOS, teste iniciado no Wi-Fi não faz pedido pela rede móvel. No Android, cancelar (botão, segundo plano ou troca de rede) fecha o download na hora.
- **Duração:** o teste completo passa a dizer "até 35 s".
- **Limites conhecidos:**
  - os 10 s valem até cerca de 250 Mbps no Wi-Fi e 40 Mbps no celular; acima disso o teto encerra antes (cerca de 5 s a 500 Mbps), e a barra acompanha;
  - no plano gratuito do Worker (100 mil pedidos por dia), um teste no Wi-Fi rápido usa até 30 pedidos, o que dá cerca de 3 mil testes por dia; antes eram cerca de 16 mil. Acompanhar o uso;
  - o consumo de dados no celular sobe de 10 para até 50 MB por teste completo.
  - o protótipo Windows não informa o tipo de rede ao motor e usa o teto de 50 MB (antes, 10 MB);
  - os textos do site sobre consumo de dados (FAQ e política de privacidade, no branch do site) só podem ir ao ar junto com o app.
- **Não muda:** limites por perfil, nota de repouso, rotas do Worker (sem novo deploy), catálogo, site.
- **Antes de distribuir:** prova em aparelho real (Wi-Fi e rede móvel), revisar a política pública e a ficha das lojas quanto ao consumo de dados.

## Decisão 187

- **Data:** 14 de dezembro de 2026.
- **Título:** O site mede e escolhe o servidor como o app, exceto no protocolo.
- **Autorização:** Luiz ("equalize os dois, com exceção do UDP").
- **Problema:** o site media 30 vezes em repouso, baixava sem limite, pulava a rede ocupada nos dados móveis, media upload e testava a região mais próxima qualquer que fosse o jogo.
- **Decisão:**
  1. **Escolha de servidor:** `game-region-scope-4` e catálogo `/v2/catalog`, com o mesmo seletor "Escolha o servidor", a troca durante o teste e a escolha lembrada por jogo no navegador. A região mais próxima sai da mesma `regional-selection-1`.
  2. **Repouso:** 60 medições a cada 350 ms e a mesma desistência antecipada (`sample-quality-v3`).
  3. **Rede ocupada:** download de 10 s, até 300 MB no Wi-Fi (2 conexões) e 50 MB nos dados móveis (1 conexão); mínimo de 30 medições, a primeira só depois do primeiro byte. Nos dados móveis, economia de dados ou celular sem tipo de rede informado pelo navegador, pede consentimento antes.
  4. **Upload:** o site deixa de medir, porque o app não mede.
- **O que continua diferente, por causa do protocolo ou do navegador:**
  - HTTPS em vez de UDP: não mede perda de pacotes nem dá LagCheck Score, e o resultado é estimativa;
  - a rede ocupada usa uma linha de medição, não as 20 portas do app. Se o download bate no teto antes dos 10 s (acima de uns 250 Mbps no Wi-Fi ou 40 Mbps no celular), parte das 30 medições pega a rede já parada e o site pode mostrar menos piora do que o app;
  - há uma medição de aquecimento para abrir a conexão;
  - o download vem da Cloudflare, não do Worker do app;
  - o navegador nem sempre informa o tipo de rede; no iPhone o site pergunta antes.
- **Antes de publicar:** revisão independente, prova no celular (Wi-Fi e dados móveis) e pedido expresso de Luiz.

## Decisão 188

- **Data:** 20 de dezembro de 2026.
- **Título:** Adotar "Teste" no lugar de "Check" em todo o produto.
- **Autorização:** Luiz ("Aprovado o design. Só trocaria o Check por Teste" e "1. Em tudo / 2. Separados").
- **Problema:** o termo "Check" aparece em telas, widgets, lembretes e documentação de voz (`DESIGN.md`, `07-voz-do-produto.md`), enquanto o usuário comum entende "Teste" mais rápido.
- **Decisão:**
  1. Substituir "Check" por **"Teste"** nos textos voltados ao usuário em todo o produto (widgets, telas do iOS/Android/Windows, histórico, lembretes e documentação de voz/design) — por exemplo: `Teste Rápido`, `Teste Completo`, `Teste Geral`, `Sem teste recente`, `Teste expirado`, `Fazer teste`.
  2. **Não muda:** o nome da marca (**Lagcheck**), identificadores internos de código, rotas/deep links existentes (`lagcheck://check`), chaves de analytics/telemetria e dados históricos já gravados, para não quebrar compatibilidade nem séries históricas.
  3. **Execução separada:** a Etapa 1 do widget já nasce com "Teste" nos textos do widget; a troca global nas demais telas do app e guias entra em entrega própria seguinte (respeitando WIP = 1).

## Decisão 189

- **Data:** 20 de dezembro de 2026.
- **Título:** Evolução dos Widgets em duas etapas: confiabilidade (Etapa 1) e redesign multi-tamanho (Etapa 2).
- **Autorização:** Luiz aprovou a especificação visual do Davi (com "Teste" no lugar de "Check") e escolheu entregas separadas.
- **Contexto:** hoje o widget descarta resultados válidos de jogos do catálogo remoto (Decisão 177) ou Teste Geral quando não há arte local embutida; pode exibir ping > 4 h se o sistema adiar o refresh; no iOS `DeepCheckFeatureView` grava `platform: .iphone` fixo; no Android o widget vazio diz para testar mas só abre a Home, além de usar drawables de até 2,9 MB direto em `RemoteViews`.
- **Decisão:**
  1. **Etapa 1 — Confiabilidade e dados reais (sem redesign estrutural ainda):**
     - Desacoplar o snapshot do widget da obrigatoriedade de arte local embutida: usar miniatura leve da capa já em cache (respeitando a política de cada plataforma e sem download pelo widget) ou **fallback sem imagem / placa neutra** para jogos novos do catálogo remoto e Teste Geral — nunca descartar um resultado conclusivo por falta de imagem.
     - Expiração pontual em **4 h**: iOS agenda entrada neutra em `capturedAt + 4 h` na timeline; Android agenda expiração local sem acordar rede.
     - Corrigir gravação de `platform` e `declaredExternalLink` reais no Deep Test do iOS e registrar evento de analytics de abertura pelo widget no iOS.
     - Corrigir toque no Android vazio/expirado para iniciar o teste (ou fluxo equivalente), resolver Teste Geral e catálogo ainda carregando em `startCheckFromWidget`, e garantir downscale seguro de imagem para `RemoteViews`.
     - Atualizar textos do widget para "Teste" (conforme Decisão 188).
  2. **Etapa 2 — Redesign Dark Competitive UI e novos tamanhos (entrega separada após Etapa 1):**
     - **iOS (iPhone):** `systemSmall`, `systemMedium`, `systemLarge` + Lock Screen (`accessoryCircular`, `accessoryRectangular`, `accessoryInline`). `.systemExtraLarge` (iPadOS), Live Activity, Dynamic Island e StandBy seguem fora (Decisão 88).
     - **Android (Jetpack Glance `SizeMode.Responsive`):** `2×1`, `2×2`, `4×1`, `4×2`, `4×3` e `4×4`, com scrim direcional, `VerdictIndicatorBadge` por forma+cor, tipografia oficial (`Barlow Semi Condensed`, `Barlow`, `Chakra Petch`), idade relativa (`há X min`), símbolo `lagcheck-mark.svg` no estado neutro/vazio/expirado, e pílula `#1E232B` `↻ Testar` nos pequenos (`systemSmall`, `2×2`, `4×1`) / chip `↻` no `2×1` mantendo o widget inteiro como alvo único de toque.
- **Antes de distribuir:** revisão independente (Mateus e Renan) e validação em iPhone e Android físicos.

#### Decisão 190

**20/12/2026 · Aprovada por Luiz · No código (PR #118), não homologada no Windows · Windows.** O Windows usa a mesma arte do IGDB que o celular, vinda do catálogo `/v2/catalog` (Decisão 177), para o mesmo jogo ter a mesma capa nas duas plataformas.

- **Onde vale.** Todas as telas do Windows que mostram arte de jogo, com crédito visível ao IGDB.
- **Fora do catálogo.** Jogo instalado que não está no catálogo mantém a imagem da loja da Decisão 118, guardada só no PC. Sem nenhuma das duas, miniatura neutra com o nome.
- **Sem mudança.** A arte oficial continua fora do repositório e do instalador. Não muda rota, score, veredito nem Android e iOS. O Windows segue fora dos alvos oficiais e cada publicação exige autorização de Luiz.
- **Altera:** 118 (arte oficial só na biblioteca) e 159 (Windows não afetado), só quanto à arte no Windows.
- **Antes de distribuir:** confirmar que a autorização do IGDB declarada na Decisão 177 cobre o Windows.

#### Decisão 191

**20/12/2026 · Aprovada por Luiz · No código (PR #118), não homologada no Windows · Windows.** Vale o desenho do canvas “Lagcheck Windows — redesenho” (25 telas).

- **Mesmo ecossistema.** Início, Jogos, Raio-X e Ajustes numa barra no topo, sem menu lateral, com o mesmo veredito, os três números e a ordem de ações do celular.
- **Só no PC.** Jogos instalados, abrir o jogo, bandeja, lembrete antes da partida e leitura de cabo no Raio-X.
- **Jogos neste PC.** Três casos, sempre com Jogar: jogo do catálogo tem Testar; jogo fora do catálogo tem só o teste de conexão geral, avisando que mede a conexão e não o servidor do jogo; jogo solo confirmado não tem teste. Estar fora do catálogo não torna um jogo solo.
- **Resultado.** Diz o que o teste prova e não prova e quantas respostas chegaram. Sem selo de confiança.
- **Sem escolha de plataforma.** Como no celular (Decisões 80 e 147), o teste vale para o aparelho que mede: o PC. A conexão detectada aparece como informação, sem seletor. Os filtros do catálogo não mudam.
- **Sai.** Galeria de capturas, grade de widgets da tela inicial, notícias, capturas da loja, requisitos, ficha técnica e atalhos soltos no canto.
- **Piloto.** A sessão de jogo segue como hipótese, com viabilidade não confirmada.
- **Altera:** 118, 141 e 142 no que conflitar com o desenho. Não muda motor, score, veredito, rotas nem Android e iOS.
- **Antes de implementar:** plano técnico para o catálogo remoto (Decisão 177) no Windows e para o que o motor ainda não entrega a ele. O Windows segue fora dos alvos oficiais e cada publicação exige autorização de Luiz.

#### Decisão 192

**20/12/2026 · Aprovada por Luiz · No código (PR #118), não homologada no Windows · Windows.** No cabo, o teste completo usa o mesmo teto de carga do Wi-Fi: 10 s e até 300 MB. Conexão marcada como limitada por dados (cabo ou Wi-Fi) e rede celular ficam em até 50 MB. Não muda score, veredito nem limiares, e não muda Android e iOS.

#### Decisão 193

**20/12/2026 · Aprovada por Luiz · No código (PR #118), não homologada no Windows · Windows.** O Windows não leva jogo nenhum embutido. A lista, os perfis, as regiões e a arte vêm só da base, pela API, como no iOS e no Android (Decisão 177), com o cache persistido. Sem cache e sem internet, a tela mostra erro e “Tentar de novo”. Vale para o app WinUI, para o motor (`engine-host`) e para o protótipo Compose Desktop: saem o `catalog-base.json`, o `game-server-regions.json` e as tabelas de jogos escritas no código. O que a loja do próprio PC informa sobre um jogo instalado continua valendo (Decisão 118). O reconhecimento dos instalados passa a ser por nome até a base trazer o número da loja.

#### Decisão 194

**20/12/2026 · Aprovada por Luiz · No código (PR #118), não homologada no Windows · Windows.** O protótipo Compose Desktop está aposentado: o WinUI é o único app do Windows. Saem a interface, as capturas, o empacotamento e o catálogo embutido do Compose. O que o `engine-host` usa de `apps/android/desktop` (leitura dos jogos instalados, dados da loja, localização e atualização) continua até ter outro lugar, assim como o mapa e as fontes que o WinUI copia dali. A adaptação do Compose à base, prevista na Decisão 193, deixa de existir.

#### Decisão 195

**20/12/2026 · Aprovada por Luiz · No código (PR #118), não homologada no Windows · Windows.** No WinUI a telemetria nasce ligada e só é desligada por escolha da pessoa, em Ajustes. Confirma a Decisão 116, que o pacote do WinUI não cumpria: saía sempre desligada. Todo pacote gerado com o ID e o segredo leva a coleta ligada, sem opção extra de build. ID e segredo continuam vindo de fora do repositório; sem eles nada é enviado. O aviso curto da primeira abertura, previsto na 116 e ainda ausente no WinUI, entra na tela de boas-vindas e não muda o padrão.

#### Decisão 196

**22/12/2026 · Aprovada por Luiz · Publicada no site em 22/12/2026 · Site.** O site passa a ter login opcional com Google, pelo Firebase Authentication do projeto `lagcheck-analytics`, o mesmo dos apps.

- **Para quê.** Guardar o histórico de medição sem depender do navegador e, depois, recursos como sugerir servidores para os jogos do catálogo.
- **Opcional.** Nada exige login. Sem conta, o site funciona como antes, com o histórico só no navegador.
- **Dados.** Nome, e-mail, foto, identificador da conta e datas de acesso ficam no Firebase Authentication. Nada disso vai para analytics nem telemetria, que seguem sem identificar a pessoa. A pessoa exclui a conta por um botão na tela de conta, confirmando com o Google; o suporte ajuda quando preciso.
- **Chave da conta.** Todo dado futuro por conta usa o `uid` do Firebase, igual em web, Android e iOS. Nunca o e-mail.
- **Próxima etapa, não implementada.** Histórico no site atrelado à conta. Quem está logado não depende do navegador e, quando os apps tiverem login, vê também as medições feitas no Android e no iOS. Onde guardar, retenção, exclusão e custo zero são decididos antes dessa etapa.
- **Publicação.** Só com autorização expressa do Luiz. Textos de privacidade aprovados e publicação autorizada por ele em 22/12/2026. Falta conferir no Safari e no iPhone.

#### Decisão 197

**23/12/2026 · Aprovada por Luiz · Android e iOS.** A sonda da "resposta local" do Wi-Fi passa a consultar o nome `localhost` no roteador, no lugar de `local`.

- **Problema.** O roteador não conhece `local` e encaminha a consulta à internet. Num Mac, na mesma sonda: ping ao roteador de 3 a 7 ms, `local` de 62 a 117 ms, `localhost` de 3 a 11 ms.
- **Limite.** Continua sendo uma resposta DNS do roteador: não comprova o trecho Wi-Fi nem permite atribuir causa (Decisão 148). Nem todo roteador responde `localhost` sozinho.
- **Alcance.** O motor do Windows usa a mesma sonda (`core:network`), então também passa a consultar `localhost`.
- **Antes de distribuir.** Prova em iPhone e Android físicos e no Windows, em mais de um roteador.

#### Decisão 198

**23/12/2026 · Incluída na 2.2 a pedido do Luiz; detalhes definidos pela squad · No código, pendente de DebugView · Android e iOS.** Fecha na 2.2 as lacunas do funil. Refina a 182 sem mudar consentimento, gatilho nem `share_channel` de `result_shared`.

- **Rápido → Completo** conta como reteste (`retest_started`, `entry_origin=retest`) nas duas plataformas. Preparação inconclusiva não herda a tentativa anterior.
- **Funil.** `lagcheck_started` e `check_setup_inconclusive` levam `entry_origin` (`home`, `game`, `history`, `retest`, `widget`, `reminder`, `duel`). O início e os três desfechos levam `region_selection` (`auto`, `manual`, `fallback`). `fallback` é uma região salva que não pôde ser usada. No iOS, trocar a região durante o teste encerra a tentativa com `region_changed`, e o cancelamento envia o motivo real.
- **Resultado.** Detalhes, compartilhamento e reteste usam o `attempt_id` do resultado exibido, mesmo depois de outro jogo ou de pausa longa. O confronto do duelo conta `result_viewed` no Android.
- **Compartilhamento.** `result_shared` segue só nas redes e no PDF do resultado e ganha `share_attempt_id`, `share_origin` e `share_channel_group`. O evento novo `share_flow` cobre redes, PDF, prévia do cartão, duelo e PDF do Diagnóstico (só iOS), com `share_stage` (`opened`, `finished`) e `share_status` (`completed`, `cancelled`, `failed`, `not_observed`). Status só quando o sistema informa; `completed` não comprova publicação. O PDF do Diagnóstico não leva jogo nem `attempt_id`.
- **Privacidade.** Os ids são aleatórios e só existem em memória. O identificador do app de destino nunca é enviado, só o grupo (`message`, `social`, `copy`, `save`, `other`, `unknown`).
- **Android.** A telemetria própria (Worker) passa a respeitar a exclusão e fica desligada em Debug. Início pela Home e pelo Histórico registra `game_selected`.
- **Séries.** `game_selected` e `result_viewed` sobem no Android; `cancellation_reason` muda de distribuição no iOS; os eventos do Worker caem no Android. Comparar a partir do build de corte.
- **Adiado.** Guardar o `attempt_id` no Histórico.

## Decisão 199

- **Data:** 24 de dezembro de 2026.
- **Título:** Achados do teste da 2.2.
- **Autorização:** Luiz (relato do teste no iPhone e no Android).
- **Porta do servidor (refina a DX-01):** a porta é opcional. Em branco, hostname usa 443 e IP usa 27015.
- **Tela de resultado:** não mostra a plataforma de nenhum jogo, nas duas plataformas.
- **Wi-Fi com franquia (Decisão 186):** o consentimento continua, mas diz que o Wi-Fi está limitado em vez de falar só em dados móveis.
- **Verificar atualização (Android):** a consulta manual sempre responde: há versão nova, já está atualizado ou não deu para verificar.
- **Plataforma (complemento):** a pessoa não escolhe plataforma, então ela não aparece em nenhum lugar: resultado, detalhes, histórico, filtro de jogos, início, widgets e PDF. Fica só como critério interno de busca e medição.
- **Anúncio do Raio-X:** o anúncio pedido fica guardado e aparece em qualquer aba com resultado, sem pedidos a mais (um a cada 5 minutos).
- **VPN no Raio-X (iOS):** o selo só aparece quando há túnel na configuração de rede do sistema; interfaces internas do iOS deixam de contar como VPN.
