// Decisão 159 — rota dedicada de catálogo/metadados IGDB para Android e iOS,
// isolada de /v1/load e /v1/telemetry e sem dependência do Worker de outro
// produto. Nenhuma lógica aqui decide score, veredito ou profileID.

import { IgdbOAuthManager, ConfigurationError, IgdbAuthError } from "./oauth.js";
import { IgdbClient, UpstreamAPIError, ValidationError } from "./client.js";
import { createClientRateLimiter } from "./rateLimit.js";
import { normalizeIgdbCandidate } from "./normalize.js";
import { fetchAppleArtworkCandidate } from "./artwork.js";

const CACHE_TTL_SECONDS = { search: 300, game: 1800 };

function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return Response.json(payload, {
    status,
    headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...extraHeaders }
  });
}

function errorResponse(status, code, message, extraHeaders = {}) {
  return jsonResponse({ ok: false, error: { code, message } }, status, extraHeaders);
}

function clientKey(request) {
  return request.headers.get("CF-Connecting-IP") || request.headers.get("X-Forwarded-For") || "local";
}

async function appendAppleFallback(entry, { fetchImpl }) {
  if (entry.artworkCandidates.length > 0) return entry;
  const apple = await fetchAppleArtworkCandidate(entry.name, { fetchImpl });
  if (apple) entry.artworkCandidates.push(apple);
  return entry;
}

/**
 * Cria o handler da rota `/v1/catalog/igdb/*`. Todas as dependências de rede
 * são injetáveis para permitir teste determinístico sem chamadas reais.
 */
export function createIgdbCatalogRoute({
  fetchImpl = fetch,
  now = () => Date.now(),
  cache = typeof caches !== "undefined" ? caches.default : null,
  allowlist
} = {}) {
  const oauthManager = new IgdbOAuthManager({ fetchImpl, now });
  const igdbClient = new IgdbClient({ oauthManager, fetchImpl });
  const rateLimiter = createClientRateLimiter({ maxRequests: 20, windowMs: 10_000, now });

  async function withEdgeCache(request, ttlSeconds, producer) {
    if (!cache) {
      const data = await producer();
      return jsonResponse(data, 200, { "Cache-Control": `public, max-age=${ttlSeconds}`, "X-Cache": "BYPASS" });
    }
    const cacheKey = new Request(request.url, { method: "GET" });
    const cached = await cache.match(cacheKey);
    if (cached) {
      const headers = new Headers(cached.headers);
      headers.set("X-Cache", "HIT");
      return new Response(cached.body, { status: cached.status, headers });
    }
    const data = await producer();
    const response = jsonResponse(data, 200, { "Cache-Control": `public, max-age=${ttlSeconds}`, "X-Cache": "MISS" });
    await cache.put(cacheKey, response.clone());
    return response;
  }

  async function handle(request, env = {}) {
    if (request.method !== "GET") {
      return errorResponse(405, "method_not_allowed", "Apenas GET é suportado.", { Allow: "GET" });
    }

    if (!oauthManager.hasCredentials(env)) {
      return errorResponse(503, "service_unconfigured", "IGDB_CLIENT_ID/IGDB_CLIENT_SECRET não configurados.");
    }

    const rate = rateLimiter.check(clientKey(request));
    if (!rate.allowed) {
      return errorResponse(429, "client_rate_limited", "Muitas requisições. Tente novamente em breve.", {
        "Retry-After": String(rate.retryAfterSec)
      });
    }

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "");

    try {
      if (path === "/v1/catalog/igdb/search") {
        const query = url.searchParams.get("q");
        const limit = url.searchParams.get("limit");
        return await withEdgeCache(request, CACHE_TTL_SECONDS.search, async () => {
          const rows = await igdbClient.searchGames(env, query, limit);
          const entries = [];
          for (const row of rows) {
            const entry = normalizeIgdbCandidate(row, { allowlist });
            if (entry) entries.push(await appendAppleFallback(entry, { fetchImpl }));
          }
          return { ok: true, query: query?.trim() || "", count: entries.length, results: entries };
        });
      }

      if (path.startsWith("/v1/catalog/igdb/game/")) {
        const igdbId = decodeURIComponent(path.slice("/v1/catalog/igdb/game/".length));
        return await withEdgeCache(request, CACHE_TTL_SECONDS.game, async () => {
          const row = await igdbClient.getGameById(env, igdbId);
          if (!row) {
            const notFound = new Error("not_found");
            notFound.name = "GameNotFoundError";
            throw notFound;
          }
          const entry = normalizeIgdbCandidate(row, { allowlist });
          if (!entry) {
            const ineligible = new Error("ineligible");
            ineligible.name = "GameIneligibleError";
            throw ineligible;
          }
          return { ok: true, game: await appendAppleFallback(entry, { fetchImpl }) };
        });
      }

      return errorResponse(404, "not_found", "Rota de catálogo IGDB não encontrada.");
    } catch (err) {
      if (err instanceof ValidationError) return errorResponse(400, "invalid_parameter", err.message);
      if (err?.name === "GameNotFoundError") return errorResponse(404, "game_not_found", "Nenhum jogo IGDB encontrado para este id.");
      if (err?.name === "GameIneligibleError") {
        return errorResponse(422, "game_ineligible", "Jogo não é um título base multiplayer em rede elegível.");
      }
      if (err instanceof ConfigurationError) return errorResponse(503, "service_unconfigured", err.message);
      if (err instanceof IgdbAuthError) return errorResponse(err.status, "upstream_auth_failed", err.message);
      if (err instanceof UpstreamAPIError) {
        const headers = err.retryAfterSec ? { "Retry-After": String(err.retryAfterSec) } : {};
        return errorResponse(err.status, "upstream_error", err.message, headers);
      }
      return errorResponse(500, "internal_error", "Erro interno inesperado.");
    }
  }

  return { handle, oauthManager, igdbClient };
}
