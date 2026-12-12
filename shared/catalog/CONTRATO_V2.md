# Contrato do catálogo remoto (Decisão 177)

Fonte: tabelas `lagcheck_*` do D1 usado pelo Gamecast (`workers/gamecast-igdb/migrations/0007_lagcheck_catalog.sql`, repositório Gamecast).
Rota: Worker `lagcheck-site`, binding `CATALOG_DB`, somente `SELECT`.

## Rotas

- `GET /v2/catalog/games?cursor=&limit=` · elegíveis por popularidade. `limit` 1 a 50, padrão 50.
- `GET /v2/catalog/search?q=&limit=` · busca FTS em `lagcheck_terms`, só elegíveis. `q` de 2 a 60 caracteres.
- `GET /v2/catalog/games/{id}` · um jogo. `{id}` é o `id` do corpo (`fortnite` ou `igdb-1905`).

Respostas com `ETag` e `Cache-Control: public, max-age=86400`. `304` quando o `ETag` confere. Entrada inválida: `400`. Jogo inexistente ou não elegível: `404`. Banco indisponível: `503` com `Retry-After`, sem inventar lista.

## Corpo

```json
{
  "schemaVersion": 4,
  "revision": 1797036606,
  "beacons": [{ "id": "sa-east-1", "label": { "pt-BR": "São Paulo", "en": "São Paulo", "es": "São Paulo" }, "probe": {} }],
  "profiles": [{ "id": "CASUAL_REALTIME", "ruleVersion": "1" }],
  "games": [{
    "id": "fortnite",
    "igdbId": 1905,
    "name": "Fortnite",
    "platforms": ["pc (microsoft windows)", "android"],
    "artwork": { "cover": "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/coda0c.jpg", "wide": null },
    "isBaseGame": true,
    "networkMultiplayer": true,
    "onlineProof": "igdb_mmo_battle_royale",
    "profiles": null,
    "classification": { "genres": [], "themes": [], "keywords": [], "gameModes": [], "playerPerspectives": [], "franchises": [], "onlineMax": null, "onlineCoop": null },
    "regions": { "confirmed": ["sa-east-1"], "suggested": [] }
  }],
  "nextCursor": null
}
```

- `id`: `legacy_id` quando existe, senão `igdb-<igdbId>`.
- `games[].profiles`: `lagcheck_overrides.profiles` quando houver (jogos atuais mantêm o perfil de hoje); senão `null` e o app classifica com a regra v2. Com mais de um perfil vale o mais rigoroso.
- `beacons` e `profiles` (do topo): os mesmos objetos que o `catalog-v3` atual do site já publica em `regions` e `profiles`. Não redigitar.
- `artwork.cover`: `t_cover_big_2x` (retrato). `artwork.wide`: `t_1080p` da arte horizontal. Sem imagem, `null`.
- `regions.confirmed`: linhas `official`. `regions.suggested`: linhas `estimate`, só quando não há `official`.
- `regions.manual` (opcional, `true`): o seletor é manual. A estimativa não é sugerida a ninguém.
- Regra `game-region-scope-4`: sem confirmada, quem está num continente com região estimada começa direto nela; os demais escolhem. O continente vem da localização aproximada pelo IP (`/v1/approx-location`), consultada só nesse caso e sem guardar nada.
- Cursor opaco sobre `(popularity DESC, id)`.

## Classificador v2 (motor KMP)

- `onlineProof`: `igdb_multiplayer_modes`, `igdb_mmo_battle_royale`, `steam_category` ou `product_approval` (lista aprovada pelo dono do produto; vem com `isBaseGame: true`).
- Elegível = `isBaseGame` e `onlineProof` presente (ou o sinal atual `onlineMax >= 2` / `onlineCoop`).
- Um único perfil, pelo tema ou modo principal, nesta ordem: Battle Royale ou shooter competitivo/tático → `BATTLE_ROYALE_COMPETITIVE`; MOBA ou jogo em tempo real só de iOS/Android → `MOBILE_REALTIME`; o resto → `CASUAL_REALTIME` (genérico).
- Puro e determinístico. Versão `igdb-auto-classifier-v2`. A v1 continua existindo até os apps migrarem.
- Score, veredito e limites não mudam.
