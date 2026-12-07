// Decisão 159 — resolução de candidatos de arte oficial, ordem IGDB → Steam → Apple.
// O Worker só constrói e valida o FORMATO das URLs candidatas; a tentativa real de
// carregar cada uma e cair para a próxima em caso de falha é responsabilidade da UI
// (Fatia 5, Android/iOS) — repetir esse download aqui duplicaria rede sem ganho.

const IGDB_IMAGE_ID_PATTERN = /^[a-zA-Z0-9_-]+$/;
const STEAM_APP_ID_PATTERN = /^\d+$/;

function igdbCoverUrl(imageId) {
  if (typeof imageId !== "string" || !IGDB_IMAGE_ID_PATTERN.test(imageId)) return null;
  return `https://images.igdb.com/igdb/image/upload/t_cover_big/${imageId}.jpg`;
}

function steamAppIdFromExternalGames(externalGamesRaw) {
  const externalGames = Array.isArray(externalGamesRaw) ? externalGamesRaw : [];
  const steamEntry = externalGames.find(
    (entry) => (entry?.external_game_source === 1 || entry?.category === 1) &&
      STEAM_APP_ID_PATTERN.test(String(entry?.uid || ""))
  );
  return steamEntry ? String(steamEntry.uid) : null;
}

function steamCoverUrl(appId) {
  if (!STEAM_APP_ID_PATTERN.test(String(appId || ""))) return null;
  return `https://cdn.akamai.steamstatic.com/steam/apps/${appId}/library_600x900.jpg`;
}

/**
 * Candidatos de arte disponíveis a partir do payload IGDB, em ordem de
 * preferência (sem a fonte Apple, que depende de uma busca por nome e é
 * resolvida separadamente por `fetchAppleArtworkCandidate`).
 * Retorna sempre um array (pode ser vazio); nunca lança.
 */
export function resolveArtworkCandidates(raw) {
  const candidates = [];

  const igdbUrl = igdbCoverUrl(raw?.cover?.image_id);
  if (igdbUrl) candidates.push({ source: "igdb", url: igdbUrl });

  const steamAppId = steamAppIdFromExternalGames(raw?.external_games);
  const steamUrl = steamAppId ? steamCoverUrl(steamAppId) : null;
  if (steamUrl) candidates.push({ source: "steam", url: steamUrl, steamAppId });

  return candidates;
}

/**
 * Busca um candidato de arte oficial na App Store (iTunes Search API, gratuita,
 * sem credencial) quando IGDB e Steam não têm capa. `fetchImpl` é injetável para
 * teste; nunca propaga erro — falha de rede só significa "sem candidato Apple".
 */
export async function fetchAppleArtworkCandidate(name, { fetchImpl = fetch, country = "us", timeoutMs = 4000 } = {}) {
  const term = String(name || "").trim();
  if (!term) return null;

  const url = `https://itunes.apple.com/search?${new URLSearchParams({
    term,
    country,
    media: "software",
    entity: "software",
    limit: "1"
  }).toString()}`;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetchImpl(url, { signal: controller.signal });
    if (!response.ok) return null;
    const data = await response.json();
    const first = Array.isArray(data?.results) ? data.results[0] : null;
    const artworkUrl = first?.artworkUrl512 || first?.artworkUrl100 || null;
    if (!artworkUrl || !/^https:\/\//i.test(artworkUrl)) return null;
    return { source: "apple", url: artworkUrl, appStoreUrl: first?.trackViewUrl || null };
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}
