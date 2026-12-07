# Catálogo complementar do Lagcheck

A [Decisão 171](../../docs/DECISOES.md#decisão-171) separa o catálogo principal de medição do arquivo de descoberta. A revisão 2 do complemento inclui 89 jogos. O arquivo de disponibilidade associa o ID do IGDB a uma fonte de disponibilidade por plataforma, com data de consulta. Uma página de loja ou do fabricante confirma a oferta documentada. Ela não prova que uma partida entrou no ar.

## Novos jogos sem atualizar o aplicativo

A partir dos clientes com suporte à Decisão 171, cada leva pode sair apenas no site. O mesmo endereço atende iOS e Android. A primeira distribuição do cliente compatível ainda é necessária para quem está na 1.2 pública. A publicação do site exige autorização própria.

1. Mantenha a lista cumulativa de evidências. Gere uma revisão maior que as cópias embarcadas e que o arquivo vigente do site. Compare com a revisão pública antes de publicar. Uma reversão de conteúdo também precisa de número maior.
2. Use o comando abaixo no checkout dedicado do site. O comando escreve apenas o arquivo estático. As cópias embarcadas continuam disponíveis para a primeira abertura offline e podem ser atualizadas em uma futura versão normal dos apps.
3. Valide o arquivo no build local do site, compare os IDs da versão anterior, os resultados do classificador e as plataformas. Após a publicação autorizada, confira HTTP 200, tipo JSON, revisão e conteúdo no endereço público. Não é preciso subir binários para as lojas.
4. Os apps consultam o arquivo na abertura ou ao retornar ao primeiro plano, com intervalo mínimo de seis horas entre tentativas. Rede indisponível, revisão antiga e conteúdo inválido preservam o catálogo local. O intervalo não garante atualização em seis horas se o app ficar fechado.

```sh
python3 shared/scripts/expanded_catalog.py --input /tmp/lagcheck-igdb.json --revision "$REVISAO" --site-web "$LANDINGS/pages/lagcheck/web" --site-only --apply
```

## Atualizar também a cópia offline durante a preparação de um build

Execute a partir da raiz do Lagcheck. Configure IGDB_CLIENT_ID e IGDB_CLIENT_SECRET no ambiente local do Lagcheck. Nunca envie esses dados ao app. Não há dependência de banco compartilhado.

1. Baixe as fichas de candidatos com sinal online para um arquivo temporário fora do Git. A opção de descoberta não escreve nos apps.

   ```sh
   python3 shared/scripts/expanded_catalog.py --discover /tmp/lagcheck-igdb.json
   ```

2. Confira disponibilidade, região, edição e relevância da latência. Para Steam, verifique a edição do jogo na loja brasileira e a indicação de cooperativo ou PvP online. Para mobile, confira ambas as lojas. Confira consoles no site do fabricante ou da plataforma. Atualize `availability.json` com o título exato, data e URLs. Os IDs das plataformas constam em `PLATFORMS` no gerador. Para títulos mobile desta primeira versão, só inclua Android e iOS juntos quando houver prova nas duas plataformas. Inclua encerramentos em `reserved.json` e remova as respectivas entradas de disponibilidade. O conjunto reservado inclui também os 123 IDs IGDB conhecidos do catálogo principal. A comparação por nome e slug protege os demais casos. Revise homônimos e edições individualmente.
3. Simule e depois gere com uma revisão superior à publicada. Sem `--input`, a atualização consulta só os IDs com disponibilidade registrada. Use um checkout independente do site. O exemplo pressupõe que `LANDINGS` aponta para a raiz desse checkout.

   ```sh
   python3 shared/scripts/expanded_catalog.py --input /tmp/lagcheck-igdb.json --revision 3
   python3 shared/scripts/expanded_catalog.py --input /tmp/lagcheck-igdb.json --revision 3 --apply --site-web "$LANDINGS/pages/lagcheck/web"
   python3 -m unittest discover -s shared/scripts/tests
   cmp apps/android/app/src/main/assets/expanded-v1.json "$LANDINGS/pages/lagcheck/web/v1/catalog/igdb/expanded-v1.json"
   ```

4. Verifique os testes nativos e o build local da página do Lagcheck. O preparo de arquivos estáticos copia o suplemento para o caminho consumido pelos apps. A entrega pública é uma operação separada. Um rollback deve republicar o conteúdo válido com revisão maior, para que o cache dos aparelhos aceite a correção.

A verificação de disponibilidade precede a classificação. O gerador não atribui perfil, servidor nem nota. Cada app chama o classificador KMP e usa o catálogo principal para as regiões. Falhas de rede preservam a última revisão válida. A consulta dos apps ao arquivo estático tem intervalo de seis horas. A atualização da fonte é editorial e a distribuição não requer processo agendado, banco de dados ou serviço pago.
