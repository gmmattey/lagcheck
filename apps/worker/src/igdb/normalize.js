// Decisão 159 — normaliza uma linha bruta do IGDB para a forma enxuta que o
// catálogo Android/iOS consome (metadados; nunca `profileID`, que é curadoria
// humana — ver ENGINE_CONTRACT.md e QualityProfileId).

import { isBaseGame, hasNetworkMultiplayer, matchesAllowlist } from "./filters.js";
import { mapDiscoveryCategory } from "./categoryMap.js";
import { resolveArtworkCandidates } from "./artwork.js";

/**
 * Retorna a entrada normalizada ou `null` quando o jogo não passa pelos
 * filtros de elegibilidade (não é jogo base, ou não tem multiplayer em rede).
 */
export function normalizeIgdbCandidate(raw, { allowlist } = {}) {
  if (!raw || typeof raw.id !== "number" || !raw.name) return null;

  const allowlisted = matchesAllowlist(raw, allowlist);
  if (!isBaseGame(raw, { allowlist }) || !hasNetworkMultiplayer(raw, { allowlist })) {
    return null;
  }

  return {
    igdbId: raw.id,
    slug: raw.slug || null,
    name: raw.name,
    category: mapDiscoveryCategory(raw),
    isBaseGame: true,
    networkMultiplayer: true,
    allowlisted,
    platforms: Array.isArray(raw.platforms)
      ? raw.platforms.map((p) => p?.name).filter(Boolean)
      : [],
    artworkCandidates: resolveArtworkCandidates(raw),
    source: "igdb"
  };
}
