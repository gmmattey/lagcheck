# Trabalho sob demanda no Lagcheck

## 1. Escolha de especialistas

Marco conduz a conversa, preserva o trabalho existente e mantém uma entrega por vez. Uma pergunta exploratória pode ser respondida diretamente. Compartilhe apenas a questão em aberto, os arquivos relevantes e os achados já disponíveis. Cada especialista devolve conclusão, evidência e pendência relevante. Sem reuniões simuladas ou cartões em disco.

- Marcelo avalia valor, dados, aquisição, receita e aceite de produto.
- Bruno investiga compreensão e revisa a experiência quando a interface entra no escopo.
- Camillo assume arquitetura, medições, implementação, build e testes.
- Renan revisa de forma independente mudanças de diagnóstico, rede, dados, anúncios, integrações, fluxos críticos e distribuição. Pode ser chamado para investigar qualquer falha.

## 2. Execução

Combine o comportamento esperado e a prova necessária. Reutilize o que existe. Registre decisões aprovadas em `docs/DECISOES.md`. Camillo verifica o diff, compila e testa antes da auditoria. Preserve os requisitos de prova física e rastreabilidade do AGENTS.md. Quando houver aceite de produto, Marcelo aplica as sete perguntas. Marco comunica o que foi implementado, testado, homologado e publicado e cuida dos registros da missão no roadmap e no Obsidian.

## 3. Estratégia de Validação Rápida (3 Níveis) e Comandos Canônicos

Para evitar burocracia e saber exatamente o que rodar após cada alteração:

| Nível | Quando usar | Objetivo |
| :--- | :--- | :--- |
| **Nível 1 — Desenvolvimento** | Durante edições locais | Feedback rápido de compilação e regras puras (`jvmTest`, `NolaggyUnitTests`, `node --test`, `dotnet test`) |
| **Nível 2 — Integração** | Antes de fechar a missão | Suítes completas por plataforma, contratos KMP (`allTests`), builds (`assembleProductionDebug`, `Nolaggy` + `LagCheckClip`, `LagCheck.WinUI`) e `androidTest` em emulador |
| **Nível 3 — Release** | Antes de TestFlight / Play / Produção | Homologação em **aparelho físico** (roteiro da Missão 02: Wi-Fi, 4G/5G, carga, troca de rede, cancelamento, ciclo de vida, AdMob/UMP, telemetria, share), notas comerciais e aprovação explícita do Luiz |

| Plataforma | Nível 1 (Desenvolvimento) | Nível 2 (Integração) |
| :--- | :--- | :--- |
| **KMP (`:core:domain`)** | `./gradlew :core:domain:jvmTest` (em `apps/android/`) | `./gradlew :core:domain:allTests` (JVM + iOS Simulator + JS) |
| **Android (`apps/android/`)** | `./gradlew :app:testProductionDebugUnitTest` | `./gradlew :core:domain:allTests :core:catalog:test :core:network:test :core:session:test :app:testProductionDebugUnitTest :app:assembleProductionDebug :app:connectedProductionDebugAndroidTest` |
| **iOS (`apps/ios/`)** | `xcodebuild test -project Nolaggy.xcodeproj -scheme NolaggyUnitTests -destination "id=$SIM_ID"` | `xcodebuild test -scheme NolaggyUnitTests` + `xcodebuild build -scheme Nolaggy` (inclui `LagCheckWidget` e `LagCheckClip`) |
| **Windows (`apps/windows/`)** | `dotnet test apps/windows/LagCheck.WinUI.Tests/LagCheck.WinUI.Tests.csproj` | `.github/workflows/windows-ci.yml`: `LagCheck.WinUI.Tests` + `dotnet build LagCheck.WinUI.csproj -c Release -p:Platform=x64` + `./gradlew :engine-host:test :desktop:test` |
| **Worker (`apps/worker/`)** | `npm test --prefix apps/worker` | `.github/workflows/analytics-ci.yml` (`npm test --prefix apps/worker` + `python3 -m unittest discover -s shared/scripts/tests -v`) |

---

## 4. As 3 Regras Inegociáveis de Qualidade

1. **Compilou não é funcionou:** Código só é entregue após prova de comportamento no cenário feliz e no cenário de erro.
2. **Honestidade de dados:** Erro, timeout ou falta de dado **NUNCA** viram zero nem sucesso inventado.
3. **Mudança cirúrgica:** Não toque em arquivos fora do escopo combinado. Menos linhas alteradas = menor chance de quebra.
4. **Rastreabilidade visual obrigatória:** Antes de capturar telas no simulador/emulador, compile em `-derivedDataPath` isolado (ou valide `Info.plist` + data do binário), desinstale builds antigos e registre plataforma, versão/build, commit, scheme e ausência de fixtures. Nunca use `find DerivedData/... | head -n1`.

---

## 5. Delegação a Codex e Antigravity

O Luiz pode pedir que Marco delegue partes da missão a agentes externos. O orquestrador divide por especialidade, mantém **donos de pasta disjuntos** e continua responsável pela entrega.

1. **Brief curto e fechado** por agente: objetivo, leitura obrigatória, pastas permitidas e proibidas, contrato público entre as partes, critérios de aceite, formato do relatório (verificado × não verificado). Briefs são temporários e **não entram no repositório**.
2. **Regras fixas:** sem `commit`, `branch`, `push`, deploy, instalação ou segredo; trabalho alheio no working tree é preservado.
3. **Compilar e testar é do orquestrador:** o Codex não roda Gradle/`dotnet` no sandbox. Quem orquestra roda a build e os testes por fora, corrige erros pequenos e devolve os maiores. Só depois disso a entrega vai ao Renan.
4. **Outro repositório = `git worktree`** em branch própria saindo da `main` (o deploy do site é manual e só da `main`).
5. **Conferência:** `git status`, diff de cada agente e capturas (`:desktop:shots`) contra a especificação visual. Entrega que não compila ou que escreveu fora da pasta dele volta para o agente.
6. **Ações externas** (deploy, release, repositório público, console de terceiros, aceite de termos) só com pedido explícito do Luiz, uma a uma.
