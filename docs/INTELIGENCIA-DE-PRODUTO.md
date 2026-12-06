# Lagcheck — inteligência de produto

Síntese da pesquisa de 05/12/2026. Cada seção reúne hipóteses para avaliar. As regras vigentes estão em [Decisões](DECISOES.md#decisão-164) e as entregas em [Roadmap](ROADMAP.md). A fonte e as limitações estão em §13.

## 01 Tese e parecer

**GO CONDICIONAL.** Vale investigar se o jogador consegue decidir antes da partida, agir quando a rede oscila e voltar espontaneamente. O estudo encontrou relatos de dificuldade para interpretar problemas de conexão. Faltavam dados internos para estimar recorrência e demanda paga. Antes de ampliar o produto, identifique qual dessas dúvidas a proposta resolve e o que faria a equipe desistir dela.

## 02 Público e situações de uso

- Antes da ranked, o jogador competitivo precisa decidir se entra agora. Observe se consegue decidir sem interpretar gráficos.
- Depois de travadas, quem joga no PC quer localizar o momento do problema. Investigue se um registro da sessão ajuda a comparar episódios.
- No console, a pessoa pode testar pelo celular. Peça que explique qual aparelho e qual caminho foram medidos. A rede compartilhada permite uma estimativa limitada.
- No celular, compare a experiência em Wi-Fi e dados móveis. Observe espera, custo de dados e cancelamento por tipo de conexão.

**Hipótese criativa a validar.** Imagine um homem que joga ranked com amigos, tira sarro das próprias derrotas na call e quer testar antes que o grupo entre na fila. Experimente um convite com resenha e outro direto, mantendo arte e ação iguais. Pergunte o que ele espera ao tocar e em qual versão confiaria após uma derrota. Compare também com quem joga sozinho. Um clique a mais pode esconder perda de confiança. Essa persona vem da direção criativa de Luiz, sem inferência demográfica sobre a base.

## 03 Posicionamento e compreensão

Teste a pergunta “Dá pra jogar agora?” junto de uma ação que a evidência permita recomendar. Exiba primeiro o veredito. Depois explique o que foi observado, o impacto possível e o que testar em seguida. Em um inconclusivo, deixe claro qual evidência faltou.

Peça ao jogador que explique o resultado sem ajuda. Observe se ele confunde região de referência com servidor da partida ou se espera que o app altere a rota. Compare a interpretação com e sem o nome do jogo e registre as confusões, mesmo quando houve clique.

## 04 Concorrentes e substitutos

Compare a mesma tarefa nas alternativas citadas pelo estudo. Confirme a versão atual antes de usar a comparação em uma decisão.

| Necessidade | Alternativas da pesquisa | Pergunta para o Lagcheck |
| --- | --- | --- |
| Verificar qualidade rapidamente | Speedtest, FAST, Cloudflare | A orientação muda a decisão de jogar? |
| Investigar travadas | PingPlotter, MTR, dados do próprio jogo | O jogador identifica o episódio e consegue explicar a evidência? |
| Conferir região ou queda de serviço | GamingServerPing, Downdetector, status oficial | Ele distingue uma falha coletiva de um problema na rota medida? |
| Tentar alterar o caminho do tráfego | ExitLag, WTFast, NoPing | Ele entende os limites do diagnóstico? Preços de roteamento têm outra proposta de valor. |

## 05 Papel de cada plataforma

Hipóteses a confrontar com dados por canal. iOS e Android são alvos oficiais e compartilham as regras do motor. Windows segue como protótipo. A presença web pertence ao projeto de páginas públicas.

- **Web.** Testar aquisição por busca e utilidade imediata. Uma sessão resolvida ali já pode ter valor.
- **Windows.** Investigar se observar a própria sessão de jogo, com autorização e privacidade, gera retorno em partidas distintas. Confirmar viabilidade antes de prometer identificação de servidor.
- **Android.** Avaliar a utilidade de diagnóstico sob demanda, dados locais disponíveis e reteste ao mudar de ambiente.
- **iOS.** Avaliar clareza do resultado, histórico e facilidade de repetir o Check. Verificar restrições de execução em segundo plano.

Exija um benefício observável antes de replicar uma funcionalidade em outra plataforma.

## 06 Aquisição, SEO, ASO e idiomas

Separe impressões, cliques, início e conclusão por origem, idioma, país e dispositivo. Use consultas reais para escolher problemas e jogos. Se há impressões e poucos cliques, revise a promessa. Se há visitas e poucos testes, investigue a entrada no Check.

Uma página por jogo precisa oferecer informação própria, como região explicada, status verificável e ação contextual. Compare o convite ao app depois de um resultado útil com o convite inicial. Registre separadamente clique, instalação e primeiro Check quando houver atribuição autorizada.

Nas lojas, confronte a promessa com capturas do build identificado. Teste termos locais em português, inglês e espanhol conforme o mercado. Verifique disponibilidade e avaliações por loja antes de extrapolar conclusões.

## 07 Ativação e retorno

A hipótese de ativação é o **primeiro resultado conclusivo compreendido**. Conte conclusão com dados autorizados. Verifique compreensão com o jogador. Uma ação na tela é um indício indireto.

Separe início, abandono, inconclusivo, conclusão e próxima ação. Distinga reteste na mesma sessão de retorno voluntário em outro dia. Compare grupos com a mesma janela de observação, plataforma e versão. Informe denominador e perdas de cobertura. Para investigar retorno em 30 dias, use apenas grupos com 30 dias completos e dados que permitam a comparação.

Teste se comparar o resultado com o histórico pessoal ajuda a decidir o que mudou. Uma nova medição logo após uma falha pode indicar frustração.

## 08 Monetização e sustentabilidade

O estudo propõe preservar o diagnóstico básico gratuito e testar interesse em acompanhamento recorrente ou histórico avançado entre quem já voltou. Diferencie interesse declarado, intenção de compra e pagamento efetivo. Compare receita líquida, custos e impacto em confiança, conclusão e retorno por canal.

Investigue se anúncios atrapalham o uso nos canais autorizados. Respeite consentimento, posições permitidas e custo recorrente aprovado. Preços ilustrativos, novos formatos e assinatura dependem de evidência e decisão de Luiz.

## 09 Confiança e metodologia

A classificação A–D é uma proposta para auditar a promessa sobre o destino. A qualidade da amostra precisa de avaliação própria.

| Classe proposta | Evidência do destino | Limite da afirmação |
| --- | --- | --- |
| A | Servidor confirmado da sessão | Caminho observado durante aquela janela |
| B | Alvo de teste oficial da plataforma ou publicadora | Aproximação da infraestrutura oficial |
| C | Região ou datacenter com associação pública documentada | Rota regional de referência |
| D | Região geográfica genérica | Condição geral naquela direção |

Registre dispositivo, destino, protocolo, duração, envios, respostas válidas e condições de carga. Verifique o vínculo do alvo antes de classificá-lo. Zero perdas observadas depende da amostra. Sem UDP válido suficiente, o Check dos apps é inconclusivo. HTTP na web ou sob carga tem finalidade própria. Atribuir causa local ou à operadora exige medição isolada.

Para estudar uma leitura progressiva, compare janelas da mesma série com a janela completa por perfil. Inclua rajadas tardias, degradação sob carga e falhas de destino. Verifique também a experiência da partida quando houver observação autorizada. Uma leitura parcial não libera ranked.

## 10 Experimentos e critérios

Escolha uma hipótese por vez. Defina população, versão, comparação, janela e critério de interrupção antes de observar os resultados. Os limites numéricos sugeridos no relatório precisam de validação local.

| Hipótese | Menor comparação útil | Sinal para rever |
| --- | --- | --- |
| O Check pode entregar valor mais cedo | Medir abandono por segundo e comparar janelas nas mesmas amostras | Mais falsos sinais de prontidão ou perda de picos |
| Uma orientação concreta melhora o entendimento | Comparar duas apresentações com o mesmo diagnóstico e pedir explicação livre | Mais toques sem compreensão ou ação adequada |
| A web leva a uso recorrente do app | Comparar convites por origem até o primeiro Check e o retorno | Cliques sem uso posterior ou prejuízo ao resultado web |
| Monitoramento no PC cria hábito | Em piloto autorizado, contar sessões distintas por participante durante um mês | Uso concentrado na primeira sessão |
| Há valor pago recorrente | Entrevistar quem voltou e testar uma proposta explícita de acompanhamento | Curiosidade sem disposição de pagar |

## 11 O que evitar

O estudo recomenda adiar gamificação, comunidade, sobreposições avançadas no PC e IA ampla até que resolvam uma dificuldade observada. Para comparar operadoras, exija volume, representatividade, controle de vieses e privacidade. Verifique se regras simples já explicam o caso antes de propor IA. Prometer redução de ping exige uma intervenção comprovada.

## 12 Continuidade e mudança de direção

Horizontes sugeridos a partir de um experimento aprovado. O calendário real depende do [roadmap](ROADMAP.md).

- **30 dias.** Conferir promessas, qualidade dos dados, abandono e compreensão antes de ampliar funcionalidades.
- **90 dias.** Comparar aquisição útil na web, entrevistas após problemas reais e repetição de uso em eventual piloto Windows.
- **180 dias.** Se houver retorno consistente, investigar acompanhamento e histórico avançado. Se retorno, conversão web para app e interesse pago forem baixos em conjunto, com amostra estável, levar a Luiz a alternativa de concentrar o produto na ferramenta web gratuita. Com dados insuficientes, registrar a lacuna.
- **12 meses.** Reavaliar comparações regionais e usos comerciais agregados somente com amostra e retenção adequadas.

## 13 Fonte e limites

[Pesquisa de mercado, produto, aquisição e sustentabilidade no Notion, 05/12/2026](https://app.notion.com/p/42d8625a567181cebdd3e3fce973e569). O relatório reúne relatos qualitativos, análise pública e propostas. Faltaram métricas internas e acesso à ficha Android de produção. Consulte a seção original para fontes, hipóteses quantitativas ou divergências. Confira dados atuais por versão e canal antes de decidir. Registre aprovações em [DECISOES.md](DECISOES.md).
