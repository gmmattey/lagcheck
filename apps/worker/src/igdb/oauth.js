// Decisão 159 — autenticação client-credentials própria do Lagcheck junto ao
// IGDB (via Twitch), sem qualquer dependência do Worker de outro produto.

export class ConfigurationError extends Error {
  constructor(message) {
    super(message);
    this.name = "ConfigurationError";
    this.status = 503;
  }
}

export class IgdbAuthError extends Error {
  constructor(message, status = 502) {
    super(message);
    this.name = "IgdbAuthError";
    this.status = status;
  }
}

const DEFAULT_TWITCH_OAUTH_URL = "https://id.twitch.tv/oauth2/token";
const TOKEN_SAFETY_MARGIN_MS = 60_000;

export class IgdbOAuthManager {
  constructor({ fetchImpl = fetch, now = () => Date.now() } = {}) {
    this.fetchImpl = fetchImpl;
    this.now = now;
    this.cachedToken = null;
    this.cachedExpiryMs = 0;
  }

  hasCredentials(env) {
    return Boolean(env?.IGDB_CLIENT_ID && env?.IGDB_CLIENT_SECRET);
  }

  invalidate() {
    this.cachedToken = null;
    this.cachedExpiryMs = 0;
  }

  async getAccessToken(env, { forceRefresh = false } = {}) {
    if (!this.hasCredentials(env)) {
      throw new ConfigurationError("IGDB_CLIENT_ID/IGDB_CLIENT_SECRET não configurados neste ambiente.");
    }

    if (!forceRefresh && this.cachedToken && this.now() < this.cachedExpiryMs - TOKEN_SAFETY_MARGIN_MS) {
      return this.cachedToken;
    }

    const oauthUrl = env?.TWITCH_OAUTH_URL || DEFAULT_TWITCH_OAUTH_URL;
    const body = new URLSearchParams({
      client_id: env.IGDB_CLIENT_ID.trim(),
      client_secret: env.IGDB_CLIENT_SECRET.trim(),
      grant_type: "client_credentials"
    });

    let response;
    try {
      response = await this.fetchImpl(oauthUrl, { method: "POST", body });
    } catch {
      throw new IgdbAuthError("Não foi possível alcançar o Twitch OAuth para obter o token do IGDB.");
    }

    if (!response.ok) {
      throw new IgdbAuthError(`Twitch OAuth retornou HTTP ${response.status}.`);
    }

    const data = await response.json();
    if (!data?.access_token || typeof data.expires_in !== "number") {
      throw new IgdbAuthError("Resposta do Twitch OAuth sem access_token/expires_in válidos.");
    }

    this.cachedToken = data.access_token;
    this.cachedExpiryMs = this.now() + data.expires_in * 1000;
    return this.cachedToken;
  }
}
