# Lagcheck — Ficha e Configuração Oficial: Apple App Store

Preparação local para revisão. Os campos de cadastro e privacidade abaixo precisam ser confirmados no App Store Connect antes do envio.

---

## 1. Dados Técnicos de Registro (Apple Developer Portal & App Store Connect)

| Campo | Valor Exato | Observações |
| :--- | :--- | :--- |
| **Nome da Ficha** | `Lagcheck: Teste de Ping Gamer` | 29 / 30 caracteres. |
| **Plataformas** | `iOS` | iPhone (iOS 17+). |
| **Idioma Principal** | `Português (Brasil)` | Primary Language padrão. |
| **Bundle ID** | `com.lagcheck.app` | Registrado em *Certificates, Identifiers & Profiles*. |
| **SKU** | `com.lagcheck.app` | Identificador interno único de catálogo. |
| **Acesso de Usuário** | `Acesso Total` | Full Access. |
| **Categoria Primária** | `Utilitários` (Utilities) | Enquadramento técnico correto. |
| **Categoria Secundária** | `Jogos` (Games) ou `Entretenimento` | Contexto de uso. |
| **Classificação etária da 1.2** | Brasil A12, EUA e Espanha 4+ | Valores públicos por território em 06/12/2026. Conferir o questionário da 2.0. |
| **URL de Suporte** | `https://lagcheck.signallq.com/support/` | E-mail: `suporte@signallq.com`. |
| **URL de Privacidade** | `https://lagcheck.signallq.com/privacy/` | Obrigatória para submissão. |

---

## 2. Fichas para revisão da versão 2.0 (1)

A versão iOS **2.0 (Build 1)** foi enviada para revisão da Apple em **06/12/2026 às 20:56 BRT** (`Aguardando revisão`, lançamento automático após aprovação). Os textos promocional, descrição e novidades foram salvos nos três idiomas; nome, subtítulo e palavras-chave dos EUA foram preservados, no Brasil as palavras-chave existentes foram mantidas com o vídeo antigo (`lagcheck-preview-6.3.mp4`) removido, e o campo privado de palavras-chave fica no App Store Connect e no pacote local de distribuição (`pt-BR.json` usa `keyword_strategy`; `es-ES.json` traz o conjunto completo revisado). O **Clipe de app** (`com.lagcheck.app.Clip`) foi configurado nos três idiomas com o cartão `1800 × 1200` atualizado pela marca oficial da Decisão 162 e ação `Abrir`.

| Loja | Página pública em 06/12/2026 | Rascunho local |
| --- | --- | --- |
| Brasil | [Teste de Ping Gamer](https://apps.apple.com/br/app/id6818706960) | [Português do Brasil](../../shared/distribution/store/app-store/2.0/pt-BR.json) |
| EUA | [Game Ping Test](https://apps.apple.com/us/app/id6818706960) | [Inglês americano](../../shared/distribution/store/app-store/2.0/en-US.json) |
| Espanha | [Test de Ping Gamer](https://apps.apple.com/es/app/id6818706960) | [Espanhol da Espanha](../../shared/distribution/store/app-store/2.0/es-ES.json) |

### Visibilidade

Os três nomes já identificam a busca por ping e o público gamer. Manter esse ponto de entrada e corrigir a caixa de Lagcheck em espanhol. O subtítulo brasileiro fala em rota, o americano já fala em ranked e o espanhol concentra três termos técnicos. No Brasil, a proposta combina Wi-Fi e ranked para fazer a pergunta que o jogador quer responder. Dados móveis continuam disponíveis. Preservar o subtítulo americano como referência ao avaliar a mudança. Os termos sugeridos são hipóteses de intenção, sem dados de volume ou posição por termo.

[Ping](https://apps.apple.com/br/app/ping-teste-de-lat%C3%AAncia/id6837923586) dá destaque à latência, [Lampo](https://apps.apple.com/br/app/lampo-teste-de-velocidade/id6832780161) à velocidade e [Network Tools](https://apps.apple.com/us/app/ping-network-tools/id6745189969) ao monitoramento e aos registros. Nas duas primeiras imagens, o primeiro pede um IP, o segundo começa pela velocidade e passa ao diagnóstico, e o terceiro exibe métricas e registros. A oportunidade do Lagcheck é mostrar como uma leitura muda a decisão de entrar na fila. Não usar marcas de terceiros como palavras-chave.

### Conversão

As cinco capturas da ficha brasileira da 1.2 deixam o resultado para o quarto lugar. A primeira sugere evitar derrotas, a segunda fala em servidores específicos e a terceira apresenta a medição antiga. O início da descrição em português sugere certeza demais. A ficha dos EUA detalha UDP e a espanhola destaca uma referência específica de CS2. As três versões da 2.0 deixam claro que a rota da partida pode mudar e que PC e console usam estimativas. O Rápido observa ping e picos. A recomendação de ranked fica no Completo.

A consulta pública da Apple devolveu uma avaliação no Brasil e nenhuma nos EUA e na Espanha. A amostra não permite atribuir resultados à página. Sem relatório de aquisição por origem e território, não há uma taxa de conversão comprovada.

## 3. Capturas da App Store

**en-US · Proposta 2 aprovada em 06/12/2026 · [Decisão 173](../DECISOES.md#decisão-173) (com 4ª captura atualizada sem contagem fixa por autorização de Luiz em 06/12/2026).** Ordem aprovada com a capa A — “Ready for ranked?”, “Spot ping spikes in 20 seconds”, “Lagging? Know what to try”, “Find your game before you queue” e “Track your ping over time”.

**pt-BR e es-ES · Localização completa em 06/12/2026.** Sequência e composição idênticas em `1260 × 2736` (`large`) e `1206 × 2622` (`medium`) com o bezel oficial do iPhone 17 Pro prateado, salvas em [v2.0-b1/appstore](../../shared/distribution/release/ios/v2.0-b1/appstore) e carregadas no App Store Connect (30 capturas, `0 de 3 prévias do app`):
- **pt-BR (`sa-east-1` · São Paulo):** “Dá pra ir de ranked?”, “Veja seu ping em 20 segundos”, “Travou? Veja o que tentar”, “Busque seu jogo antes da fila”, “Seu ping melhorou?”.
- **es-ES (`eu-west-3` · París):** “¿Listo para una ranked?”, “Mide tu ping en 20 segundos”, “¿Tienes lag? Mira qué probar”, “Busca tu juego antes de la cola”, “¿Ha mejorado tu ping?”.

**Cabeçalho e resultados de busca (06/12/2026):**
- **Cabeçalho (`3840 × 1646`, PNG RGB sem canal alpha, área segura `1646 × 661`):** arte perene com a marca oficial da Decisão 162, sem mockup de aparelho nem números de versão, salva em [headers](../../shared/distribution/release/ios/v2.0-b1/appstore/headers) e carregada nos 3 idiomas (`Teste seu ping / antes da ranked`, `Check your ping / before ranked`, `Prueba tu ping / antes de ranked`), com enquadramento conferido na `Prévia` da Apple.
- **Resultados da busca:** removidos nos 3 idiomas (`0 de 1 ativo`) por decisão de Luiz para exibir as capturas reais do app na busca.

Prévia local 2.0 (22), base `4f09085` com alterações locais, scheme Nolaggy, Debug, simulador iPhone 17 Pro com iOS 27.2. As três primeiras telas vieram de uma cópia de desenvolvimento com cenários controlados. O mapa usa rede real do Rio de Janeiro à Virgínia do Norte. Os vereditos e o Histórico usam dados de demonstração. O pacote interno `Lagcheck-2.0-en-US-aprovados.zip` fica fora do repositório público. SHA-256 `e01606b18c39ffb4e132e05952a13848f3c315975aa0138363116adf1fc45b97`.

Usar o app da 2.0 com dados verificáveis no idioma da ficha. Identificar build, origem, dispositivo e cenário ao exportar. Não reaproveitar os criativos antigos, simular uma partida nem publicar dados de teste como prova de desempenho.

| Ordem | Tela a mostrar | O que precisa estar legível na miniatura |
| --- | --- | --- |
| 1 | Resultado de um Completo válido | Veredito e um motivo que ajude a decidir |
| 2 | Rápido em andamento | Mapa, ping e indicação dos 20 segundos |
| 3 | Completo | Efeito do uso simultâneo da rede e ação sugerida |
| 4 | Jogos | Busca, plataformas e acesso aos jogos, com artes autorizadas |
| 5 | Histórico | Tendência e comparação de medições equivalentes |

Antes de publicar, revisar direitos de arte em materiais promocionais, consentimento, rótulos, URLs de suporte e privacidade, capturas finais em cada idioma e elegibilidade do build. O material de teste do simulador serve para revisão interna. A publicação do complemento no site é independente dos binários.

## 4. Como medir

Guardar os 28 dias anteriores à 2.0 por território e fonte. Acompanhar impressões únicas, visitas únicas, primeiros downloads e a conversão definida pela Apple. Downloads podem acontecer diretamente na busca. Não dividir todos os downloads por visitas à ficha. Comparar também a conclusão do primeiro teste quando houver atribuição disponível e consentida.

Após a estabilização da versão, usar [Product Page Optimization](https://developer.apple.com/app-store/product-page-optimization/) para comparar duas sequências novas. A abre com o resultado e B com o Rápido. Trocar só a ordem dessas duas capturas. Manter texto, público e demais imagens iguais. Dividir a exposição igualmente e acompanhar conversão e confiança no painel da Apple. Cobrir pelo menos dois ciclos semanais e aguardar evidência suficiente antes de escolher. Se o tráfego for baixo, registrar como inconclusivo. A comparação antes e depois do lançamento serve de contexto, pois o produto também mudou.

## 5. Rótulos de Privacidade (App Privacy Nutrition Labels) e Classificação Etária

As páginas públicas de suporte e privacidade responderam HTTP 200 em 06/12/2026 (`https://lagcheck.signallq.com/privacy`). A política menciona anúncios e localização aproximada; revisar oportunamente a descrição dos acessos externos para buscar capas do IGDB/Steam/Apple e alternativas.

Em 06/12/2026, o painel **Privacidade do app** no App Store Connect foi atualizado e publicado com **8 tipos de dados** (sem rastreamento entre apps/sites, alinhado à ausência de ATT no binário `2.0 (1)` — conferido nos 16 manifestos `PrivacyInfo.xcprivacy` e `Info.plist` do [Lagcheck-2.0-1.ipa](../../shared/distribution/release/ios/v2.0-b1/Lagcheck-2.0-1.ipa)):

- **Não vinculados à identidade do usuário:** `ID de usuário` (`Análise`), `Dados de falhas` (`Análise`), `Dados de desempenho` (`Análise`, `Funcionalidade do app`, `Publicidade ou marketing do desenvolvedor`, `Publicidade de terceiros`) e `Outros dados de diagnóstico` (`Análise`, `Publicidade ou marketing do desenvolvedor`, `Publicidade de terceiros`).
- **Vinculados à identidade (sem tracking):** `Localização aproximada` (`Funcionalidade do app`, `Análise`, `Publicidade ou marketing do desenvolvedor`, `Publicidade de terceiros`), `ID do dispositivo` (`Análise`, `Publicidade ou marketing do desenvolvedor`, `Publicidade de terceiros`), `Interações com o produto` (`Funcionalidade do app`, `Análise`, `Publicidade ou marketing do desenvolvedor`, `Publicidade de terceiros`) e `Dados de publicidade` (`Análise`, `Publicidade ou marketing do desenvolvedor`, `Publicidade de terceiros`).
- **Não enviados no payload próprio:** nome, e-mail, telefone, localização precisa (GPS), histórico de navegação, amostras brutas de rede, SSID, BSSID ou IDFA.
- **Classificação etária (2.0):** ficha atual com `4+` (172 territórios), `A12` (Brasil), `TODOS` (Coreia do Sul) e `00+` (Vietnã). Antes de publicar, confirmar que o teto de conteúdo dos anúncios no painel do AdMob respeita essa faixa e se miniaturas do catálogo expandido (ex.: `Diablo IV`, `7 Days to Die`) exigem ajuste no questionário da Apple.
- **Transporte:** o payload próprio do Lagcheck não envia IP; metadados de rede necessários à entrega e proteção podem ser processados pela infraestrutura e pelo SDK de publicidade conforme suas políticas.
