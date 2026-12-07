// Decisão 159 — cliente mínimo do endpoint /games do IGDB, isolado e sem
// dependência de outro produto. Retorna linhas brutas; filtro/normalização
// ficam em filters.js / categoryMap.js / artwork.js.

import { ConfigurationError, IgdbAuthError } from "./oauth.js";

const DEFAULT_IGDB_API_BASE = "https://api.igdb.com/v4";
const DEFAULT_TIMEOUT_MS = 8000;

export const IGDB_SEARCH_FIELDS = [
  "id", "name", "slug", "category", "parent_game", "version_parent",
  "cover.image_id", "genres.name", "themes.name", "keywords.name",
  "game_modes.name", "multiplayer_modes.onlinecoop", "multiplayer_modes.onlinemax",
  "platforms.id", "platforms.name", "external_games.external_game_source",
  "external_games.category", "external_games.uid"
].join(",");

export class UpstreamAPIError extends Error {
  constructor(message, status = 502, retryAfterSec = null) {
    super(message);
    this.name = "UpstreamAPIError";
    this.status = status;
    this.retryAfterSec = retryAfterSec;
  }
}

export class ValidationError extends Error {
  constructor(message) {
    super(message);
    this.name = "ValidationError";
    this.status = 400;
  }
}

export function sanitizeSearchQuery(raw) {
  if (typeof raw !== "string") throw new ValidationError("Parâmetro 'q' é obrigatório.");
  const cleaned = raw.replace(/[\u0000-\u001F\u007F"\\;]/g, " ").replace(/\s+/g, " ").trim();
  if (!cleaned) throw new ValidationError("Parâmetro 'q' não pode ser vazio.");
  if (cleaned.length > 100) throw new ValidationError("Parâmetro 'q' excede 100 caracteres.");
  return cleaned;
}

export function clampLimit(raw, defaultValue = 10, maxValue = 25) {
  if (raw === null || raw === undefined || raw === "") return defaultValue;
  if (!/^\d+$/.test(String(raw))) throw new ValidationError("Parâmetro 'limit' deve ser inteiro positivo.");
  return Math.max(1, Math.min(Number.parseInt(String(raw), 10), maxValue));
}

export class IgdbClient {
  constructor({ oauthManager, fetchImpl = fetch, timeoutMs = DEFAULT_TIMEOUT_MS } = {}) {
    this.oauthManager = oauthManager;
    this.fetchImpl = fetchImpl;
    this.timeoutMs = timeoutMs;
  }

  async searchGames(env, rawQuery, rawLimit) {
    const query = sanitizeSearchQuery(rawQuery);
    const limit = clampLimit(rawLimit);
    const apicalypse = `search "${query}"; fields ${IGDB_SEARCH_FIELDS}; limit ${Math.min(limit * 3, 60)};`;
    return this.#queryGames(env, apicalypse);
  }

  async getGameById(env, igdbId) {
    if (!/^\d{1,12}$/.test(String(igdbId || ""))) {
      throw new ValidationError("Identificador IGDB inválido.");
    }
    const apicalypse = `fields ${IGDB_SEARCH_FIELDS}; where id = ${igdbId}; limit 1;`;
    const rows = await this.#queryGames(env, apicalypse);
    return rows[0] || null;
  }

  async #queryGames(env, apicalypseBody) {
    return this.#executeWithAuthRetry(env, apicalypseBody, true);
  }

  async #executeWithAuthRetry(env, apicalypseBody, allowAuthRetry) {
    const token = await this.oauthManager.getAccessToken(env);
    const apiBase = (env?.IGDB_API_BASE || DEFAULT_IGDB_API_BASE).replace(/\/+$/, "");
    const url = `${apiBase}/games`;

    const doFetch = async (bearerToken) => {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), this.timeoutMs);
      try {
        return await this.fetchImpl(url, {
          method: "POST",
          headers: {
            "Client-ID": env.IGDB_CLIENT_ID.trim(),
            "Authorization": `Bearer ${bearerToken}`,
            "Content-Type": "text/plain",
            "Accept": "application/json"
          },
          body: apicalypseBody,
          signal: controller.signal
        });
      } catch (err) {
        if (err?.name === "AbortError") throw new UpstreamAPIError("IGDB: tempo limite excedido.", 504);
        throw new UpstreamAPIError("IGDB: não foi possível alcançar a API.", 502);
      } finally {
        clearTimeout(timer);
      }
    };

    let response = await doFetch(token);

    if (response.status === 401 && allowAuthRetry) {
      this.oauthManager.invalidate();
      const freshToken = await this.oauthManager.getAccessToken(env, { forceRefresh: true });
      response = await doFetch(freshToken);
    }

    if (response.status === 401 || response.status === 403) {
      throw new IgdbAuthError("IGDB rejeitou as credenciais configuradas.", 502);
    }
    if (response.status === 429) {
      const retryAfterSec = Number.parseInt(response.headers.get("Retry-After") || "1", 10) || 1;
      throw new UpstreamAPIError("IGDB: limite de taxa upstream atingido.", 429, retryAfterSec);
    }
    if (!response.ok) {
      throw new UpstreamAPIError(`IGDB retornou HTTP ${response.status}.`, 502);
    }

    const data = await response.json();
    if (!Array.isArray(data)) throw new UpstreamAPIError("IGDB retornou payload malformado.", 502);
    return data;
  }
}

export { ConfigurationError };
