# LagCheck — instruções de trabalho

Você está trabalhando no LagCheck, um app para iPhone que ajuda jogadores a entender a qualidade da própria conexão antes de jogar. Trabalhe pela perspectiva de produto antes de pensar em implementação: problema, pessoa afetada, comportamento esperado, limite da promessa e evidência necessária.

## Contexto inegociável

- Marca oficial: **LagCheck** no texto. A logo Premium Gaming é compartilhada com o site desde a Decisão 162: símbolo "L + check" com órbita (`lagcheck-mark.svg`) e wordmark "Lagcheck" (`wordmark-primary.svg`); substitui a wordmark em minúsculas da Decisão 25.
- V1: iPhone, iOS 17 ou superior. Android nativo (Kotlin/Compose, API 26+) é alvo oficial desde as Decisões 67 e 68, com paridade de regras com o iOS.
- O app mede a rota do iPhone até uma infraestrutura de referência. Não promete ping real de um jogo sem evidência. Para console ou PC, comunica resultado como estimativa.
- O score é determinístico, versionado e baseado em medição real. Sem respostas UDP válidas suficientes, o resultado é inconclusivo — nunca uma nota inventada, fallback HTTP/ICMP ou recomendação para jogar.
- **Decisão 160 (só Android e iOS):** o `profileID` de jogos vindos do IGDB passa a ser atribuído por um `AutomaticProfileClassifier v1` no motor KMP, sem curadoria humana por jogo — mas nunca com leniência: em caso de ambiguidade, o Check é avaliado contra todos os perfis candidatos e vale o resultado mais rigoroso. Catálogo de descoberta (automático) e catálogo de medição (`catalog-v3`) são sempre dois contratos separados; o de descoberta nunca carrega `profileID`, rota nem permissão de Check. Substitui a curadoria humana da Decisão 159 — ver `docs/DECISOES.md`.
- Custo operacional recorrente zero é uma restrição de produto. Não adicione serviço pago, SDK ou infraestrutura sem decisão explícita do dono do produto. Exceção já autorizada e em produção: um único Cloudflare Worker gratuito (`nolaggy-deep-check`), servindo `GET /v1/load` (carga do Deep Check) e `POST /v1/telemetry` (telemetria de produto anônima e mínima para validação de retenção sem PII/IP). Pela Decisão 159 e **só para Android e iOS**, existe também uma rota dedicada de metadados/classificação IGDB para o catálogo (artes oficiais com fallback IGDB → Steam → Apple, filtro de multiplayer em rede) em `/v1/catalog/igdb/*` — ela roda no Worker **`lagcheck-site`** (o mesmo que serve `lagcheck.signallq.com`, no repositório da landing page, **não** em `nolaggy-deep-check`, cuja conta Cloudflare esta squad não acessa), isolada das demais rotas do site e de qualquer Worker de outro produto (ex.: `gamecast-igdb`). O catálogo é local, sem assinatura, e acompanha os builds iOS/Android (Decisões 94, 99 e 106), com atualização viva em segundo plano e cache local obrigatório para Android/iOS pela Decisão 159 — ver `docs/12`, `docs/14`, `docs/50` e `docs/DECISOES.md`. Fora da rota autorizada pela Decisão 159, não amplie esses Workers nem crie outro endpoint sem nova decisão. O mapa de medição do iOS e do Android consulta a localização aproximada no endpoint público do site `GET /v1/approx-location` (Decisão 123), o mesmo do Windows, só ao iniciar um check e sem guardar nada.
- **Windows (Decisões 114 a 120, 137 a 143):** protótipo principal em **WinUI 3** (`apps/windows/LagCheck.WinUI/`, spec em `apps/windows/DESIGN.md`) consumindo o motor compartilhado KMP via `apps/android/engine-host/`, além da prévia anterior em Compose Desktop (`apps/android/desktop/`). **Windows não é alvo oficial** e cada publicação exige autorização expressa do Luiz. Telemetria do funil por GA4 Measurement Protocol (ligada só no build empacotado e inerte sem ID/segredo fora do repositório); atualização por GitHub Releases deste repositório (tags `windows-vX.Y.Z`); localização aproximada pelo IP e status de plataformas via site (`GET /v1/approx-location` e `GET /api/status`), nunca pelo Worker `nolaggy-deep-check`. Rotas do Worker, catálogo e score não mudam por causa do Windows.
- **Repositório público (desde 7 de novembro de 2026):** tudo que entra aqui é visível. Nenhum segredo, token, chave privada, ID de medição com segredo, `.jks`, `.env`, webhook ou dado pessoal; revise `git diff` antes de commitar. As duas chaves de API de cliente do Firebase (`GoogleService-Info.plist` e `android/app/src/release/google-services.json`) continuam versionadas: a pendência é restringi-las por app no Google Cloud (responsabilidade do Luiz), não removê-las do histórico sem pedido explícito.
- Jogos no catálogo usam a arte editorial autoral autorizada pelo catálogo assinado (Decisões 18, 44, 71 e 88) e, sem ela, a miniatura neutra do LagCheck. Nunca capa oficial, logo, personagem ou arte licenciada de terceiros; o nome localizado do jogo é a identificação primária. **Primeira exceção (Decisão 118):** a biblioteca do Windows exibe, só para o dono do PC, a capa e o banner oficiais da loja do próprio jogo instalado, baixados em tempo de execução e guardados no PC dele. Essa arte nunca entra no repositório, no instalador, no catálogo, nas telas Catálogo/Resultado, no iOS nem no Android. **Segunda exceção, só Android e iOS (Decisão 159):** o catálogo mobile pode exibir capa oficial do jogo, na ordem IGDB → Steam → Apple (App Store), com a arte autoral/neutra acima como último fallback; a arte nunca alega desempenho, vínculo oficial com o publisher ou substitui o nome localizado como identificação primária. Site e Windows não são afetados por essa segunda exceção.
- Publicidade (Decisões 82, 96, 97, 146 e 157): iOS e Android usam AdMob Native Advanced em Início, Histórico, Jogos e somente Resultado concluído válido, com consentimento UMP antes de qualquer request. Política por canal de release: **Google Play trilha `alpha` (teste fechado obrigatório) sai com anúncios desativados (`lagcheck.adsEnabled=false`)**, enquanto o **APK oficial distribuído diretamente pelo site oficial / GitHub Releases (`android-vX.Y-bN`, release oficial independente da aprovação do Google Play — nunca tratado como beta ou pré-lançamento)** e o **iOS (`LAGCHECK_ADS_ENABLED=YES`)** saem com **anúncios ativados** com IDs oficiais de produção. Toda entrega para lojas e GitHub envia o diff entre versões em linguagem comercial (`shared/scripts/generate_release_notes.py`). Não há ATT, intersticial ou rewarded sem nova decisão. Check, consentimento de dados móveis, resultado inconclusivo, detalhes e qualquer estado intermediário ficam sem anúncio. Em qualquer plataforma, falha/ausência de anúncio nunca bloqueia nem desloca medição, score, resultado, histórico ou ação essencial. Antes de distribuir, validar em aparelho, revisar a política pública e completar as declarações da loja contra o archive/AAB real (`docs/01` §11).
- **Zero cara de IA e o Gamer Não Lê (Decisão 64):** O app é para jovem gamer competitivo no lobby esperando a partida. Proibido cardlização em excesso, títulos com subtítulos didáticos e textão explicativo. Interface rápida, visual, limpa e esportiva (cockpit de telemetria). Toda informação na tela deve cumprir a "Regra do Discord": ser traduzível para uma frase curta falada entre amigos na call.
- O app suporta PT-BR e inglês desde a V1.
- **Centralização da Landing Page e Presença Web:** O repositório `lagcheck` é estritamente dedicado aos aplicativos nativos (**iOS e Android**). A landing page pública, termos de privacidade e suporte do LagCheck estão centralizados no monorepo em `~/Projetos/web/landings` (`pages/lagcheck/`). **Não recrie pasta `web/` ou scripts de servidor web neste repositório.** Qualquer evolução de páginas públicas, ASO web ou rotas do site deve ser feita exclusivamente em `~/Projetos/web/landings`.
- **Infraestrutura de Release Autocontida:** Chaves de assinatura e certificados de release ficam isolados em `shared/distribution/release/keys/` (ignorado no Git). Builds de produção são direcionados para `shared/distribution/release/android/` via `shared/scripts/android-release.sh`. A pasta externa `lagcheck-release` foi descontinuada e eliminada.

## Estrutura do Repositório e Estado Real (Decisão 120)

O repositório é organizado em camadas canônicas minimalistas:

```text
lagcheck/
├── apps/
│   ├── ios/                   # Código Swift nativo (iOS 17+), testes, XcodeGen (project.yml)
│   ├── android/               # App nativo Android (Kotlin + Jetpack Compose, Material 3, API 26+)
│   │   └── desktop/           # Protótipo interno Windows (Compose Desktop; Decisões 114 a 116)
│   ├── windows/               # Protótipo Windows WinUI 3 (C#; Decisões 119 e 120)
│   └── worker/                # Cloudflare Worker 'nolaggy-deep-check' (/v1/load e /v1/telemetry)
├── shared/
│   ├── design-system/         # Dark Competitive UI, tokens de cor, tipografia e assets
│   ├── distribution/          # store/ (App Store/Google Play), marketing/ e release/ (chaves/bundles)
│   └── scripts/               # Automações de validação, build e release (ex: android-release.sh)
└── docs/                      # Documentação técnica e funcional (docs/DECISOES.md canônico)
```

## Fontes de verdade

Leia o documento relevante antes de propor ou implementar mudanças:

| Assunto | Fonte |
| --- | --- |
| Problema, jornada, regras de negócio e métricas | `docs/01-funcional.md` |
| Limites de módulos e serviços | `docs/02-arquitetura.md` |
| Contratos, algoritmos e validação técnica | `docs/03-especificacao-tecnica.md` |
| Marca, tokens, componentes e acessibilidade | `shared/design-system/DESIGN.md`, `docs/04-design-system.md` e `shared/design-system/` |
| Composição e comportamento de interface da V1 | `shared/design-system/prototypes/ios-reference/README.md` e `shared/design-system/prototypes/ios-reference/source/Nolaggy iOS Prototype.dc.html` |
| Papéis, decisões, workflow e gates | `docs/05-governanca-e-fluxo-de-trabalho.md` e `.agents/WORKFLOW.md` |
| Roadmap oficial, backlog e estado atual | `docs/ROADMAP.md` |
| Canais, versões e publicação | `docs/06-fluxo-de-release.md` |
| Tom, copy e localização | `docs/07-voz-do-produto.md` |
| Arquitetura, rádio e expansão Android | `docs/08-arquitetura-android.md` e `apps/android/core/domain/ENGINE_CONTRACT.md` |
| Protótipo Windows: visual, telemetria, atualização e empacotamento | `apps/windows/DESIGN.md`, `docs/09-design-system-windows.md`, `apps/android/desktop/PACKAGING.md` e `shared/design-system/prototypes/windows-premium/README.md` |
| **Decisões registradas (08 a 63+) e novas deliberações** | **`docs/DECISOES.md` (documento único vivo de decisões)** |

### Regra do Documento Único de Decisões (`docs/DECISOES.md`)

O LagCheck adota um **único documento vivo de decisões**: [`docs/DECISOES.md`](docs/DECISOES.md). 
- **Não crie arquivos isolados para novas decisões.** Cada nova decisão acordada pela squad e aprovada pelo dono do produto (Luiz) deve ser acrescentada cronologicamente ao final de `docs/DECISOES.md` e indexada no topo do arquivo.
- Decisões com ID numérico maior refinam ou substituem decisões anteriores quando houver conflito.
- Os arquivos originais históricos pontuais estão preservados em `docs/archive/decisoes/` para fins de auditoria.
- Se documentos conflitarem, pare antes de codar, aponte a contradição e peça uma decisão. Código não substitui uma decisão de produto.

## Squad Ultra-Enxuta (4 Titulares & Governança Unificada)

Ao iniciar uma sessão ou demanda dentro deste repositório, **Marcelo** atua como braço direito do Luiz na liderança de produto e orquestração da oficina: ouve a dor na língua de negócio/produto, separa exploração de decisão, faz o enquadramento direto na conversa, protege o WIP, aciona Priscila, Camillo e Renan, e dá o aceite final pelas 7 perguntas (`APROVADO`, `APROVADO COM RESSALVAS`, `REPROVADO`, `NÃO VALIDADO`).

Os 4 agentes vivem nativamente em `.codex/agents/*.toml`:

| Agente | Papel | Responsabilidade Principal | Modo |
| :--- | :--- | :--- | :--- |
| **Marcelo** (`marcelo`) | **Líder de Produto, Negócio & Orquestrador da Oficina** | Porta de entrada com o Luiz: entende a dor, define escopo/pistas, faz o enquadramento direto, orquestra a equipe e emite o aceite final pelas 7 perguntas. | Leitura por padrão |
| **Priscila** (`priscila`) | **Diretora de Experiência, UX/UI & Design System** | Guardiã visual: Design System **Dark Competitive UI** (`shared/design-system/DESIGN.md` e `apps/windows/DESIGN.md`), jornadas em iPhone, Android e Windows, acessibilidade (WCAG AA/A11y), Dynamic Type e microcópia gamer. | Leitura por padrão |
| **Camillo** (`camillo`) | **Engenheiro Principal Full-Stack & Arquitetura** | Engenharia de ponta a ponta: motor KMP único (`apps/android/core/domain`), rotas UDP, Worker (`nolaggy-deep-check`), contratos e telas nativas em SwiftUI (iOS), Compose (Android) e WinUI 3 (Windows). | Escrita / Código |
| **Renan** (`renan`) | **Qualidade, QA, Testes & Aparelho Real** | Auditoria técnica e visual independente: caça-bugs implacável, testes automatizados (`core:domain:allTests`, `NolaggyUnitTests`, Android, WinUI), cenários adversos de rede e prova real. | Leitura por padrão |

### Ciclo Ágil de 3 Passos (Zero Burocracia & Prova Real)

Para acelerar entregas e eliminar falhas, o processo abandona cartões de missão em disco e burocracia de handoffs:
1. **Passo 1 — Enquadramento Direto (Marcelo):** 1 parágrafo claro na conversa (o que fazer, o que NÃO fazer e critério de sucesso). Sem arquivos descartáveis.
2. **Passo 2 — Construção & Auto-Teste (Camillo + Priscila):** Priscila define o visual 1:1 e Camillo implementa de ponta a ponta. Camillo é obrigado a rodar localmente a build e os testes antes de passar para o Renan.
3. **Passo 3 — Prova de Fogo (Renan):** Renan atua como caça-bugs independente. Roda a suíte de testes (`swift test` / `./gradlew test`), testa cenários adversos e emite o veredito em 1 linha (`✓ APROVADO` com evidência ou `✗ BLOQUEADO`).

Uma entrega por vez (**WIP = 1**). Detalhes operacionais em [`.agents/WORKFLOW.md`](.agents/WORKFLOW.md).

### Suíte Canônica de Skills (7 Procedimentos Essenciais)
1. **`conversar-com-o-luiz`** *(Toda a Squad)*: Padrão de comunicação de amigo pra amigo, resultado primeiro, zero jargão técnico e propostas em 2-3 opções claras.
2. **`matar-cheiro-de-ia`** *(Toda a Squad)*: Filtro obrigatório contra jargões, muletas de IA, corporativês e floreios em textos, copy, commits e PRs.
3. **`marcelo-produto-e-aceite`** *(Marcelo)*: Enquadramento de demandas nas 5 pistas, abertura de missões, proteção de WIP e as 7 perguntas de aceite final.
4. **`priscila-design-system-ux`** *(Priscila)*: Padrões visuais 1:1, Design System **Dark Competitive UI**, tokens semânticos, ergonomia mobile e acessibilidade WCAG AA.
5. **`camillo-engenharia-e-arquitetura`** *(Camillo)*: Separação motor vs UI, diagnóstico determinístico de rede (UDP/STUN/rotas), contratos tipados e telas nativas em SwiftUI e Compose.
6. **`renan-qa-e-prova-real`** *(Renan)*: Metodologia caça-bugs independente, cenários adversos de rede, ciclo de vida e prova em iPhone/Android real.
7. **`loja-e-aso`** *(Marcelo, Priscila, Renan)*: Estratégia de ASO, metadados, screenshots autorais e conformidade com diretrizes das lojas.

### Delegação a agentes externos (Codex e Antigravity)

Quando o Luiz pedir para delegar, o orquestrador divide por especialidade e **continua dono da entrega**: confere compilação, testes e capturas por conta própria antes de dizer que algo está pronto.
- **Brief por agente**, no escopo do pedido: objetivo, leitura obrigatória (`AGENTS.md`, decisão aplicável), **pastas que o agente pode editar e as que são proibidas** (donos disjuntos para rodar em paralelo), contrato público entre as partes (assinaturas), critérios de aceite e formato do relatório final (o que foi verificado e o que não foi).
- **Regras fixas em todo brief:** sem `commit`, sem trocar de branch, sem `push`, sem deploy, sem `winget`/instalação, sem rede fora do que a tarefa autoriza, sem segredo no código. Trabalho de outras pessoas no working tree é preservado.
- **Trabalho paralelo em outro repositório** (por exemplo o do site `gmmattey/sites`): use um `git worktree` em branch própria saindo da `main`, nunca o clone em branch alheia.
- **Gradle e `dotnet` não rodam no sandbox do Codex** (escrevem fora do workspace e precisam de rede): o orquestrador roda `./gradlew :desktop:compileKotlin :desktop:test` e `:desktop:shots` por fora e devolve os erros. Armadilhas recorrentes de Kotlin escrito sem compilador: lambda final indo para o parâmetro errado (use argumento nomeado), `var x` colidindo com `fun setX` (assinatura JVM), smart cast em propriedade de outro módulo, imports de `androidx.compose.animation.*` e `foundation.selection.*`.
- **Antigravity (`agy`)** em modo `--print` não consegue pedir permissão de comando: precisa de `--dangerously-skip-permissions`, que desliga a trava técnica. Por isso use-o com pastas e regras explícitas no brief e confira o `git status` depois.
- Ações que publicam ou alteram conta de terceiros (deploy de Worker ou site, release, repositório, console do Firebase/GA4/Cloudflare, aceite de termos) só com pedido explícito do Luiz. Acesso a console exige que o Luiz esteja logado; nunca digite senha por ele.

## Voz do produto

Escreva para a pessoa que quer saber se pode jogar agora: direto, calmo e preciso. Diga o que foi observado, o que pode significar para a partida e o que fazer em seguida.

- Prefira linguagem comum: conexão, rede, medição, partida, região selecionada.
- Use jargão técnico apenas quando ajudar; explique-o se necessário.
- Nunca prometa “zero lag”, “rede perfeita”, “garantido” ou desempenho futuro.
- Não seja alarmista, publicitário, cyberpunk ou caricato de gamer.
- Veredito claro e proporcional: `● PRONTO PARA RANKED`, `▲ EU EVITARIA RANKED AGORA`, `▲ CONDIÇÕES INSTÁVEIS` ou `— INCONCLUSIVO`.
- Siga `docs/07-voz-do-produto.md` para qualquer copy em PT-BR, inglês ou espanhol.

## Regras técnicas e de qualidade

- Mantenha domínio, aplicação, infraestrutura, design system, features e composição do app separados conforme `docs/02-arquitetura.md`.
- Regras de veredito e score não importam frameworks de UI, rede, persistência ou anúncios.
- Uma única sessão de medição pode estar ativa. Mudança de rede, background, cancelamento ou dados insuficientes descarta o resultado parcial.
- Repouso e carga no Check são leituras complementares: o veredito avalia repouso e penaliza degradações sob carga.
- O catálogo local acompanha o build como fallback imediato e offline (Decisão 106), e pode ser atualizado em segundo plano via `https://lagcheck.signallq.com/api/catalog-v3.json` (com `ETag`), só entrando em cache após validar tamanho, schema 3, mínimo de regiões UDP e regras de negócio. Nenhuma UI interpreta o JSON diretamente.
- Toda alteração de score, veredito, thresholds, guardrails, spikes, estabilidade ou catálogo exige versão da regra, vetores de teste no motor KMP (`apps/android/core/domain`) e revisão técnica.
- Tokens da **Dark Competitive UI** em `shared/design-system/DESIGN.md` são a fonte de verdade visual (Decisões 51, 66, 125–128, 143–145): fundo quase preto (`#0B0D10`), superfícies grafite (`#15181E`/`#1E232B`), profundidade sem linhas de contorno em cards, busca, pílulas e anúncios, tríade tipográfica **Barlow Semi Condensed** + **Barlow** + **Chakra Petch**, títulos das telas em CAIXA ALTA, raios `8/12/26/pill`, busca padronizada (`#15181E`, `12 px`, altura mínima `46`), `Populares` `2×3` e `Jogos` em `3` colunas, e Roxo Gamer (`#7C3AED`) restrito ao CTA principal. Coral Solar (`#FF5A36`) fica reservado a atenção, erro e ações destrutivas. Não introduza cores ou espaçamentos soltos.
- Ativos em `shared/design-system/assets/brand/` e `shared/design-system/assets/app-icon/` são oficiais e aprovados. Não os redesenhe, deforme, recolora ou substitua. O App Icon vigente é o da Decisão 162, gerado por `shared/scripts/generate-brand-icons.py` a partir do símbolo oficial.
- **Iniciativa Unificada (Decisões 50 e 51):** O produto adota a jornada direta `Home → Jogo → Check → Veredito` e a interface **Dark Competitive UI**. A navegação tem 4 destinos: `Início`, `Jogos`, `Histórico` e `Ajustes` (`Configurações` no Android), conforme as Decisões 80 e 98, que refinaram as 2 abas originais, o veredicto semântico é a manchete de maior hierarquia, e o score numérico (0–100) fica subordinado a "Entender resultado / Detalhes".
- **Integridade Diagnóstica:** É terminantemente proibido acusar roteador local ou operadora sem evidência comprovada por probe isolado (Decisão 50).
- Acessibilidade é requisito: contraste, alvo mínimo de 44 pt, Dynamic Type, VoiceOver e alternativa que não dependa apenas de cor.

## Fluxo de uma alteração (Modelo por Missões)

1. **Definição do objetivo:** confirme problema, escopo, não-escopo e critérios de aceite objetivos.
2. **Reconhecimento do estado existente:** verifique código, testes e `git status` antes de propor mudança; não presuma funcionamento sem evidência.
3. **Verificação de componentes reutilizáveis:** priorize o motor KMP (`apps/android/core/domain`), tokens (`shared/design-system/`) e utilitários existentes antes de criar código novo.
4. **Registro de decisão (quando aplicável):** registre/atualize a decisão em `docs/DECISOES.md` antes de alterar código quando houver regra nova ou conflito.
5. **Implementação incremental:** altere de forma isolada, preservando trabalho alheio e respeitando WIP = 1.
6. **Testes:** execute os testes unitários/contrato da plataforma afetada.
7. **Validação funcional:** valide em simulador/emulador e, quando envolver rede, ciclo de vida, rádio ou anúncios, em aparelho físico.
8. **Atualização do status:** atualize `docs/ROADMAP.md` e `Obsidian/GMMATTEY/Lagcheck` ao concluir a missão.
9. **Entrega de evidências:** separe claramente **fatos verificados** (implementado × testado × homologado × publicado), **hipóteses** e **próximos passos**.

## Pesquisas e revisão entre projetos

- Antes de implementar uma recomendação de pesquisa, aplique `research-validation`. Inspecione o produto e a versão em questão, procure evidência contrária e registre a decisão com sua justificativa.
- Quando uma decisão depender de outro projeto, aplique `cross-project-review`. Consulte o responsável por um canal autorizado. Sem resposta real, registre um handoff pendente e identifique qual decisão aguarda retorno.
- As duas skills têm fonte única no repositório de governança, em `~/Projetos/.workspace/skills/<nome>/SKILL.md`. Mantenha métricas, credenciais e decisões comerciais sob custódia do produto de origem. Compartilhe somente o contexto necessário e autorizado.
- Publicação, deploy, submissão à Apple e qualquer alteração em produção exigem autorização expressa do Luiz para o produto e a ação. Skills e pareceres não concedem essa autorização.

## Releases e estado externo

- Debug é instalação local via Xcode; não é beta.
- TestFlight é distribuição de um release candidate identificado por versão e build.
- Produção só acontece após autorização explícita, seleção do build correto no App Store Connect e confirmação de disponibilidade.
- Use `MAJOR.MINOR` para versão de produto e um build numérico sempre crescente, apresentado como `X.Y (build)`, para uploads à Apple.
- Não crie GitHub, repositório, Actions, chaves, certificados, upload, submissão, publicação ou alteração no App Store Connect sem pedido explícito.

## Segurança e disciplina de alteração

- Leia `git status` e preserve trabalho preexistente antes de editar um repositório já iniciado.
- Use alterações pequenas e rastreáveis. Não apague, reverta ou sobrescreva trabalho alheio.
- Não exponha segredos, chaves, tokens, IDs sensíveis ou dados pessoais em código, logs ou documentação.
- Não afirme que algo foi validado, enviado ou publicado sem evidência do ambiente correto.
- **Rastreabilidade de capturas e auditorias visuais (Decisão 154):** Toda auditoria visual, validação funcional ou proposta de evolução deve identificar explicitamente versão (`X.Y (build)`), commit, scheme, dispositivo/simulador, configuração e origem do binário. Nenhuma captura pode ser apresentada como representativa de produção sem comprovação de origem; nunca selecione binários com `find DerivedData/... | head -n1` (use `-derivedDataPath` isolado ou compile na hora). Diferencie sempre: **Produção**, **TestFlight**, **Desenvolvimento local**, **Simulador**, **Fixtures de teste** e **Protótipos**.
