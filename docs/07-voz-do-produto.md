# Lagcheck — voz do produto

**Status:** regra de comunicação da V1  
**Idiomas:** PT-BR, inglês e espanhol
**Documentos relacionados:** [Funcional](./01-funcional.md) · [Sistema de design](./04-design-system.md) · [Governança](./05-governanca-e-fluxo-de-trabalho.md)

## 1. A voz do Lagcheck

Lagcheck fala de forma **direta, calma e precisa**. É um parceiro que entende que a pessoa quer jogar, traduz o que a rede mostrou e ajuda a decidir o próximo passo — sem dramatizar uma oscilação e sem inventar uma certeza.

Não fala como operadora de internet, streamer, gamer caricato ou painel técnico. Não precisa provar que é inteligente usando jargão. Sua credibilidade vem de dizer com clareza o que foi medido, o que isso pode significar na partida e o que vale fazer agora.

## 2. Princípios de escrita

1. **Comece pela conclusão.** Primeiro diga se a condição parece boa, instável, arriscada ou inconclusiva. Métricas entram como evidência em seguida.
2. **Fale da medição, não de uma promessa.** Use “nesta medição”, “pode causar”, “parece” e “estimativa” quando forem necessários. Não garanta desempenho em uma partida futura.
3. **Diga o que aconteceu, o que isso significa e o próximo passo.** Uma boa mensagem quase sempre resolve essas três perguntas em duas frases curtas.
4. **Seja otimista quando houver evidência.** Resultado saudável merece uma resposta positiva e simples: “Pronto para jogar.” Não transforme clareza em cautela vazia.
5. **Seja honesto no inconclusivo.** Dados insuficientes não são uma nota baixa e não recebem recomendação positiva. Explique o limite e ofereça uma ação possível.
6. **Traduza antes de detalhar.** “Sua conexão ficou instável” vem antes de “jitter alto”. Termos técnicos aparecem nos detalhes ou quando ajudam diretamente a agir.
7. **Use frases curtas e verbos ativos.** Prefira “Tente novamente” a “Uma nova tentativa poderá ser realizada”.
8. **Mantenha a mesma personalidade nos três idiomas.** Inglês e espanhol não são tradução palavra por palavra; precisam manter a mesma clareza, sobriedade e confiança.

### 2.1 Conversa no lobby (Decisão 64)

Aplique a Regra do Discord. Leia a frase como se estivesse na call, com a partida prestes a começar. “Meu ping ficou pulando” descreve uma oscilação observada. “O servidor tá quebrado” atribui uma causa que o teste pode desconhecer. Deixe a explicação técnica nos detalhes.

### 2.2 Humor por contexto

Davi escreve como o amigo que puxa a resenha e sabe quando falar sério. A brincadeira pode mirar a velha desculpa do lag ou a pressa da squad. Preserve a dignidade do jogador. Evite humilhar quem perdeu, exigir prova de masculinidade ou culpar alguém pela conexão.

| Momento | Tom e intenção | Exemplo para testar |
| --- | --- | --- |
| Campanha e compartilhamento voluntário | Provocação curta entre amigos. A pessoa escolhe o que envia. | “Foi lag ou foi falta de braço? Bora testar.” |
| Início, jogos e histórico | Cumplicidade no convite. Botão com verbo que prevê a ação. | “Vai jogar o quê?” · “Testar agora” |
| Medição | Mostre a etapa real, com economia de palavras. | “Testando a rota…” |
| Resultado e detalhes | Preserve o veredito oficial. Explique o sintoma observado e uma ação possível. | “O ping oscilou durante o teste. Teste de novo antes da ranked.” |
| Inconclusivo, erro ou interrupção | Explique o limite e facilite a recuperação, sem piada. | “Faltaram respostas pra concluir o teste.” · “Tentar de novo” |
| Consentimento e privacidade | Tom neutro, consequência clara e liberdade de escolha. | “Este teste usa dados móveis.” · “Continuar” · “Cancelar” |

Os exemplos orientam a redação. Mantenha os rótulos aprovados por estado e canal. A provocação de campanha nunca entra automaticamente no resultado de uma pessoa. Em inglês e espanhol, adapte a referência cultural e preserve a precisão. Se a graça depender de explicar a gíria, simplifique.

## 3. Vocabulário

### Preferir

| Contexto | Vocabulário preferido |
| --- | --- |
| Decisão | pronto para jogar, vale investigar, tente novamente |
| Medição | conexão, rede, região selecionada, medição, resultado |
| Impacto | pode causar lag, ficou instável, piorou durante o uso da rede |
| Ação | testar de novo, ver detalhes, fazer Teste Completo |
| Precisão | estimativa, região de referência, dados suficientes, não foi possível medir |

### Evitar

| Evitar | Por quê |
| --- | --- |
| “Zero lag”, “rede perfeita”, “garantido”, “nunca mais lag” | Promete algo que o produto não controla |
| “Sua internet está péssima”, “jogo impossível”, “crítico” sem contexto | É alarmista e não ajuda a agir |
| “Packet loss”, “throughput”, “handshake” sem tradução | Cria jargão sem ajudar a decisão |
| “Amassou”, “OP”, “GG easy” | Envelhece rápido e exclui parte do público |
| “Libere seu poder”, “domine o servidor”, “modo turbo” | Soa publicitário e contradiz a proposta confiável |
| “Ping do seu jogo” quando a rota é de referência | Induz precisão que a medição não tem |

## 4. Estrutura por estado (Ready for Ranked — Decisão 50)

O veredicto semântico é a manchete de maior hierarquia visual; o score numérico (0–100) e os números isolados deixam de ser protagonistas.

### Pronto para jogar (`.ready`)

**Estrutura:** Veredito afirmativo → resumo contextual de estabilidade → telemetria compacta.

> **● PRONTO PARA RANKED**  
> A conexão ficou estável até a região de referência.\
> `28 ms PING · 2 ms JITTER · 0% PERDA`  
> `Estabilidade ━━━━━━━━━━━━━━━━━━━●`  
> Nenhuma oscilação relevante foi encontrada durante o teste.

### Evitaria Ranked agora (`.notReady`)

**Estrutura:** Recomendação honesta sobre partida competitiva → sintoma prejudicial observado → telemetria compacta e achados.

> **▲ EU EVITARIA RANKED AGORA**  
> Detectamos perda de pacotes durante o teste.  
> `41 ms PING · 18 ms JITTER · 3,2% PERDA`  
> ▲ Perda de pacotes detectada  
> ▲ Picos de latência  
> ● Resposta do destino normal

Usamos deliberadamente **“Eu evitaria Ranked agora”** ou **“Condições ruins para Ranked”**, em vez de prometer que uma partida vai necessariamente funcionar ou falhar. Não decretamos o futuro; apontamos o risco concreto no jogo.

### Atenção / Condições instáveis (`.caution`)

**Estrutura:** Alerta de oscilação → causa de estresse observada → convite para entender o resultado.

> **▲ CONDIÇÕES INSTÁVEIS**  
> Sua conexão oscilou durante o teste ou piorou sob uso simultâneo da internet.  
> `Picos de latência detectados · Jitter elevado`

### Inconclusivo, cancelado ou indisponível (`.inconclusive`)

**Estrutura:** Limite claro sem emitir veredicto → orientação simples.

> **— INCONCLUSIVO**  
> Não recebemos respostas suficientes para avaliar sua rota com segurança. Tente novamente em instantes.

Nunca mostrar score, “pronto para jogar” ou recomendação de partida em um estado inconclusivo.

## 5. Biblioteca de microcopy

| Situação | PT-BR | Inglês | Espanhol |
| --- | --- | --- | --- |
| Home (Headline) | PRONTO PRA JOGAR? | READY TO PLAY? | ¿LISTO PARA JUGAR? |
| CTA Principal (Teste) | FAZER TESTE | RUN TEST | HACER PRUEBA |
| Teste em andamento | VERIFICANDO SUA ROTA | CHECKING YOUR ROUTE | COMPROBANDO TU RUTA |
| Micro-telemetria 1 | Verificando estabilidade… | Checking stability… | Verificando estabilidad… |
| Micro-telemetria 2 | Procurando perda de pacotes… | Looking for packet loss… | Buscando pérdida de paquetes… |
| Micro-telemetria 3 | Testando a conexão sob uso… | Testing connection under load… | Probando conexión bajo uso… |
| Micro-telemetria 4 | Comparando com o perfil do jogo… | Comparing with game profile… | Comparando con el perfil del juego… |
| Veredito Ready | ● PRONTO PARA RANKED | ● READY FOR RANKED | ● LISTO PARA RANKED |
| Veredito Not Ready | ▲ EU EVITARIA RANKED AGORA | ▲ I'D AVOID RANKED RIGHT NOW | ▲ EVITARÍA RANKED AHORA |
| Veredito Caution | ▲ CONDIÇÕES INSTÁVEIS | ▲ UNSTABLE CONDITIONS | ▲ CONDICIONES INESTABLES |
| Veredito Inconclusivo | — INCONCLUSIVO | — INCONCLUSIVE | — INCONCLUSO |
| Reteste | TESTAR NOVAMENTE | RETEST | PROBAR DE NUEVO |
| Entender conexão (Ready) | Entender minha conexão > | Understand my connection > | Entender mi conexión > |
| Entender problema (Not Ready) | Entender o problema > | Understand the problem > | Entender el problema > |
| Fallback busca vazia | Não encontrou seu jogo? Fazer Teste Geral | Didn’t find your game? Run General Test | ¿No encontraste tu juego? Hacer Prueba General |
| Histórico contextual | Último teste | Recent test | Última prueba |
| Trilho rápido | SEUS JOGOS | YOUR GAMES | TUS JUEGOS |
| Widget sem leitura atual | FAÇA UM TESTE | RUN A TEST | HAZ UNA PRUEBA |
| Widget sem jogo/arte válida | SEM TESTE RECENTE | NO RECENT TEST | SIN PRUEBA RECIENTE |
| Ação de atalho do widget | MEDIR [JOGO] | TEST [GAME] | MEDIR [JUEGO] |

## 6. Regras de localização

- PT-BR é a referência de intenção e precisa soar natural no Brasil; inglês e espanhol são escritos para soar naturais, não espelhados literalmente. O espanhol é pan-hispânico, claro e formal sem rigidez.
- O idioma efetivo é o idioma do sistema, salvo escolha explícita e ativa da pessoa no Lagcheck. Nenhum texto apresentado, inclusive VoiceOver, erro, formatação textual e retorno da IA, pode consultar outro locale.
- Nome de produto permanece: `Lagcheck Score`. Na copy, a medição é **teste** (em inglês *test*, em espanhol *prueba*): `Teste Rápido`, `Teste Completo`, `Teste Geral` (Decisão 188). `Check`, `Quick Check` e `Deep Check` existem só como nomes técnicos internos. Em inglês, *check* como verbo comum (“Check your connection”) continua valendo.
- Unidade e número seguem a localidade do sistema quando aplicável. Siglas técnicas, como `ms` e `%`, permanecem estáveis.
- Texto de ação é curto. A interface deve acomodar PT-BR como caso de expansão, mas a copy não pode depender de truncamento.
- Davi define o texto. Se mudar o sentido de uma conclusão, risco, recomendação, consentimento ou promessa, Lucas avalia o impacto de produto e Renan verifica a correspondência com o comportamento entregue.
- No widget, a capa identifica o contexto do jogo; ela nunca substitui a frase de veredito e não autoriza copy como “ping do jogo”. Para leitura vencida, a copy pede novo teste, sem sugerir que a condição antiga ainda vale.

## 7. Checklist de aprovação de copy

Antes de publicar um texto novo, confirme:

1. A mensagem deixa claro o que foi observado?
2. Ela explica a consequência para a partida sem prometer demais?
3. Há uma próxima ação quando a pessoa precisa agir?
4. O texto continua verdadeiro em console/PC, região de referência e resultado inconclusivo?
5. PT-BR, inglês e espanhol mantêm a mesma intenção e cabem no componente?
6. Ele pode ser entendido sem conhecer jargão de rede?
