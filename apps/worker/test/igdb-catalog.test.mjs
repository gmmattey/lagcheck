import test from "node:test";
import assert from "node:assert/strict";
import { isBaseGame, hasNetworkMultiplayer, matchesAllowlist } from "../src/igdb/filters.js";
import { mapDiscoveryCategory } from "../src/igdb/categoryMap.js";
import { resolveArtworkCandidates, fetchAppleArtworkCandidate } from "../src/igdb/artwork.js";
import { normalizeIgdbCandidate } from "../src/igdb/normalize.js";
import { createIgdbCatalogRoute } from "../src/igdb/route.js";
import { handleRequest } from "../src/index.js";

// --- Filtro anti-DLC / jogo base --------------------------------------------------

test("isBaseGame aceita apenas category 0 (main_game) sem parent_game/version_parent", () => {
  assert.equal(isBaseGame({ id: 1, category: 0 }), true);
  assert.equal(isBaseGame({ id: 2, category: 1 }), false, "DLC/addon deve ser rejeitado");
  assert.equal(isBaseGame({ id: 3, category: 2 }), false, "expansão deve ser rejeitada");
  assert.equal(isBaseGame({ id: 4, category: 3 }), false, "bundle deve ser rejeitado");
  assert.equal(isBaseGame({ id: 5, category: 4 }), false, "expansão standalone deve ser rejeitada");
  assert.equal(isBaseGame({ id: 6, category: 0, parent_game: 1 }), false, "parent_game presente nunca é jogo base");
  assert.equal(isBaseGame({ id: 7, category: 0, version_parent: 1 }), false, "version_parent presente nunca é jogo base");
});

test("isBaseGame trata category ausente como main_game (IGDB omite category quando é 0)", () => {
  // Confirmado na API real do IGDB em 29/11/2026: Fortnite (id 1905) e outros jogos
  // base vêm sem a chave "category" no payload, nunca como "category: 0" explícito.
  assert.equal(isBaseGame({ id: 1905, name: "Fortnite" }), true);
  assert.equal(isBaseGame({ id: 8, parent_game: 1 }), false, "parent_game ainda bloqueia mesmo sem category");
  assert.equal(isBaseGame({ id: 9, version_parent: 1 }), false, "version_parent ainda bloqueia mesmo sem category");
});

test("allowlist de segurança sempre passa, mesmo com category de DLC", () => {
  assert.equal(isBaseGame({ id: 99, name: "Fortnite", slug: "fortnite", category: 1 }), true);
  assert.equal(matchesAllowlist({ name: "Call of Duty: Mobile" }), true);
  assert.equal(matchesAllowlist({ slug: "nao-existe-no-catalogo" }), false);
});

// --- Filtro multiplayer em rede ----------------------------------------------------

test("hasNetworkMultiplayer exige sinal online, nunca aceita só split screen/offline", () => {
  assert.equal(hasNetworkMultiplayer({ multiplayer_modes: [{ onlinemax: 8 }] }), true);
  assert.equal(hasNetworkMultiplayer({ multiplayer_modes: [{ onlinecoop: true }] }), true);
  assert.equal(hasNetworkMultiplayer({ game_modes: [{ name: "Multiplayer" }] }), true);
  assert.equal(hasNetworkMultiplayer({ game_modes: [{ name: "Battle Royale" }] }), true);
  assert.equal(hasNetworkMultiplayer({ game_modes: [{ name: "Split screen" }] }), false, "split screen local não é rede");
  assert.equal(hasNetworkMultiplayer({ game_modes: [{ name: "Single player" }] }), false);
  assert.equal(hasNetworkMultiplayer({ game_modes: [] }), false);
  assert.equal(hasNetworkMultiplayer({}), false);
});

// --- Mapeamento de categoria --------------------------------------------------------

test("mapDiscoveryCategory usa tema/keyword antes do gênero e cai no bucket genérico sem sinal", () => {
  assert.equal(mapDiscoveryCategory({ themes: [{ name: "Battle Royale" }], genres: [{ name: "Shooter" }] }), "Battle Royale");
  assert.equal(mapDiscoveryCategory({ genres: [{ name: "Shooter" }] }), "FPS Competitivo");
  assert.equal(mapDiscoveryCategory({ genres: [{ name: "Sport" }] }), "Esportes");
  assert.equal(mapDiscoveryCategory({ keywords: [{ name: "MOBA" }] }), "MOBA");
  assert.equal(mapDiscoveryCategory({}), "Competitivo");
});

// --- Fallback de arte ----------------------------------------------------------------

test("resolveArtworkCandidates segue a ordem IGDB antes de Steam e nunca lança", () => {
  const withCover = resolveArtworkCandidates({ cover: { image_id: "abc123" } });
  assert.deepEqual(withCover, [{ source: "igdb", url: "https://images.igdb.com/igdb/image/upload/t_cover_big/abc123.jpg" }]);

  const steamOnly = resolveArtworkCandidates({
    external_games: [{ external_game_source: 1, uid: "730" }]
  });
  assert.equal(steamOnly.length, 1);
  assert.equal(steamOnly[0].source, "steam");
  assert.match(steamOnly[0].url, /730\/library_600x900\.jpg$/);

  assert.deepEqual(resolveArtworkCandidates({}), []);
  assert.deepEqual(resolveArtworkCandidates(null), []);
});

test("fetchAppleArtworkCandidate nunca lança e ignora resposta sem artwork válido", async () => {
  const ok = await fetchAppleArtworkCandidate("Marvel Snap", {
    fetchImpl: async () => new Response(JSON.stringify({
      results: [{ artworkUrl512: "https://is1-ssl.mzstatic.com/image/thumb/x.png", trackViewUrl: "https://apps.apple.com/app/x" }]
    }), { status: 200 })
  });
  assert.equal(ok.source, "apple");
  assert.equal(ok.url, "https://is1-ssl.mzstatic.com/image/thumb/x.png");

  const networkFailure = await fetchAppleArtworkCandidate("Qualquer Jogo", {
    fetchImpl: async () => { throw new Error("network down"); }
  });
  assert.equal(networkFailure, null);

  const empty = await fetchAppleArtworkCandidate("", { fetchImpl: async () => { throw new Error("não deve chamar"); } });
  assert.equal(empty, null);
});

// --- Normalização ponta a ponta -------------------------------------------------------

test("normalizeIgdbCandidate descarta DLC e jogo sem rede, aceita jogo base multiplayer", () => {
  const dlc = normalizeIgdbCandidate({ id: 1, name: "Expansion Pack", category: 1, game_modes: [{ name: "Multiplayer" }] });
  assert.equal(dlc, null);

  const singlePlayerOnly = normalizeIgdbCandidate({ id: 2, name: "Solo Adventure", category: 0, game_modes: [{ name: "Single player" }] });
  assert.equal(singlePlayerOnly, null);

  const eligible = normalizeIgdbCandidate({
    id: 3, name: "Arena Clash", category: 0, slug: "arena-clash",
    themes: [{ name: "Battle Royale" }], game_modes: [{ name: "Battle Royale" }],
    cover: { image_id: "xyz789" }
  });
  assert.ok(eligible);
  assert.equal(eligible.category, "Battle Royale");
  assert.equal(eligible.isBaseGame, true);
  assert.equal(eligible.networkMultiplayer, true);
  assert.equal(eligible.allowlisted, false);
  assert.equal(eligible.artworkCandidates[0].source, "igdb");
});

// --- Rota HTTP, dependências injetadas (sem rede real) --------------------------------

function fakeFetchFactory() {
  return async (input) => {
    const url = typeof input === "string" ? input : input.url;
    if (url.includes("id.twitch.tv/oauth2/token")) {
      return new Response(JSON.stringify({ access_token: "fake-token", expires_in: 3600 }), { status: 200 });
    }
    if (url.includes("api.igdb.com/v4/games")) {
      return new Response(JSON.stringify([
        { id: 10, name: "Allowlisted Base Game", slug: "fortnite", category: 0, game_modes: [{ name: "Battle Royale" }] },
        { id: 11, name: "DLC do Jogo X", category: 1, game_modes: [{ name: "Multiplayer" }] },
        { id: 12, name: "Solo Puzzle", category: 0, game_modes: [{ name: "Single player" }] }
      ]), { status: 200 });
    }
    throw new Error(`fetch não esperado em teste: ${url}`);
  };
}

test("rota /v1/catalog/igdb/search filtra DLC e single-player, mantendo apenas elegíveis", async () => {
  const route = createIgdbCatalogRoute({ fetchImpl: fakeFetchFactory(), cache: null });
  const response = await route.handle(
    new Request("https://example.workers.dev/v1/catalog/igdb/search?q=fortnite"),
    { IGDB_CLIENT_ID: "id", IGDB_CLIENT_SECRET: "secret" }
  );
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(payload.ok, true);
  assert.equal(payload.count, 1);
  assert.equal(payload.results[0].name, "Allowlisted Base Game");
  assert.equal(payload.results[0].category, "Battle Royale");
});

test("rota IGDB responde 503 sem credenciais e não interfere nas rotas legadas", async () => {
  const response = await handleRequest(new Request("https://example.workers.dev/v1/catalog/igdb/search?q=x"));
  assert.equal(response.status, 503);
  const payload = await response.json();
  assert.equal(payload.error.code, "service_unconfigured");

  // Isolamento: /v1/load continua intacto depois de a rota IGDB existir.
  const loadResponse = await handleRequest(new Request("https://example.workers.dev/v1/load"));
  assert.equal(loadResponse.status, 200);
  assert.equal((await loadResponse.arrayBuffer()).byteLength, 10 * 1024 * 1024);
});

test("rota IGDB aplica rate limit por IP", async () => {
  const route = createIgdbCatalogRoute({ fetchImpl: fakeFetchFactory(), cache: null });
  const env = { IGDB_CLIENT_ID: "id", IGDB_CLIENT_SECRET: "secret" };
  const makeRequest = () => new Request("https://example.workers.dev/v1/catalog/igdb/search?q=x", {
    headers: { "CF-Connecting-IP": "1.2.3.4" }
  });

  let lastStatus = 200;
  for (let i = 0; i < 25; i++) {
    lastStatus = (await route.handle(makeRequest(), env)).status;
  }
  assert.equal(lastStatus, 429);
});
