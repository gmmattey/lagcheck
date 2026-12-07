---
name: app-store-optimization
description: Revise metadados, capturas de tela, declarações de privacidade e notas de versão para App Store e Google Play.
---

# Skill: app-store-optimization

Use só a parte da demanda. Reaproveite a captura identificada e o objetivo já definido.

- **Estratégia · Marcelo.** Define público, busca, canal, benefício a testar e métrica de conversão por país e versão. Analisa o resultado do experimento.
- **Criação · Bruno.** Escreve a copy e dirige arte, sequência e composição. Proponha uma variação por hipótese, isolando título, imagem ou ordem para facilitar a comparação. Se a demanda for só criativa, entregue a peça ou especificação e encerre.
- **Verificação · Renan.** Confere cada tela e afirmação contra o build oferecido, idioma, disponibilidade do recurso e privacidade. Identifique divergências reproduzíveis antes da distribuição.

## 1. Metadados e Posicionamento (ASO)
- **Título & Subtítulo:** Diretos, informativos e com as palavras-chave prioritárias de busca sem parecer spam.
- **Campo de Palavras-Chave (iOS):** 100 caracteres sem espaços após vírgulas, sem plurais repetidos ou termos já presentes no título.
- **Descrição Curta e Longa:** Foco nas três primeiras linhas (antes do "Ver mais"). Destaque para o problema real resolvido e os diferenciais.

## 2. Criativos e Screenshots
- Use imagens autorizadas do app em uso. A primeira captura deve mostrar uma decisão real do jogador. As seguintes mostram evidência e ação útil. Teste a leitura em miniatura e o corte em cada idioma.
- Use o guia de voz da marca. Uma provocação pode abrir a sequência desde que a imagem sustente o benefício anunciado.
- Sem mockups de aparelhos com proporções distorcidas ou elementos gráficos que violem diretrizes da loja.

## 3. Compliance com Diretrizes de Revisão
- Declarações de privacidade alinhadas exatamente com os dados coletados (App Privacy Details / Data Safety).
- Se houver compras in-app ou publicidade, consentimento UMP/ATT e termos de uso claros.

## 4. Notas de Versão e Diff Comercial (Lojas e GitHub)
- Toda atualização enviada para Google Play (`whatsnew`), App Store Connect ("Novidades da versão") e GitHub Releases usa **linguagem comercial voltada ao jogador**, destacando o que melhorou desde a versão anterior.
- Use `shared/scripts/generate_release_notes.py` (ou os workflows em `.github/workflows/`) para transformar o histórico desde a última versão em bullets limpos em PT-BR, EN e ES — nunca copie mensagens cruas de commit, nomes de arquivo, IDs internos ou notas de outras plataformas (como Windows).
- Política de anúncios AdMob por canal (Decisão 146): Android Play `alpha` = **desativado**; APK direto no GitHub = **ativado**; iOS (TestFlight/App Store) = **ativado**.
