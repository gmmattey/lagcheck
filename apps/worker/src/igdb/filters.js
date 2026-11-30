// Decisão 159 — filtros determinísticos de elegibilidade do catálogo IGDB.
// Escopo: Android e iOS apenas. Nenhuma regra aqui decide score, veredito ou profileID.

// Enum oficial de "category" do IGDB (endpoint /games).
export const IGDB_GAME_CATEGORY = Object.freeze({
  MAIN_GAME: 0,
  DLC_ADDON: 1,
  EXPANSION: 2,
  BUNDLE: 3,
  STANDALONE_EXPANSION: 4,
  MOD: 5,
  EPISODE: 6,
  SEASON: 7,
  REMAKE: 8,
  REMASTER: 9,
  EXPANDED_GAME: 10,
  PORT: 11,
  FORK: 12,
  PACK: 13,
  UPDATE: 14
});

// Allowlist de segurança: ids/slugs já presentes no catálogo atual do Lagcheck
// (apps/android/core/domain/.../CatalogGame.kt). Mantenha sincronizado manualmente
// — nunca remova um id de produção sem decisão explícita, pois isso evita falso
// negativo de um jogo já medido hoje ser descartado por metadado IGDB incompleto.
export const ALLOWLIST_GAME_IDS = Object.freeze([
  "fortnite", "valorant", "warzone", "cs2", "league-of-legends", "apex-legends",
  "rainbow-six", "rocket-league", "dota2", "free-fire", "call-of-duty-mobile",
  "brawl-stars", "blood-strike", "pubg-mobile", "wild-rift", "roblox", "minecraft",
  "eafc", "rust", "palworld", "rainbow-six-mobile", "rocket-league-sideswipe",
  "dead-by-daylight", "for-honor", "borderlands-3", "new-world",
  "squid-game-unleashed", "warhammer-darktide", "marvel-snap", "the-outlast-trials",
  "tribes-of-midgard", "crossfar", "lost-rift", "star-wars-hunters", "rematch",
  "predecessor", "super-mega-baseball-4", "marauders", "legacy-steel-and-sorcery",
  "ninjala", "roller-champions", "ghost-recon-breakpoint", "dark-alliance",
  "wolcen-lords-of-mayhem", "streamline", "tacticool", "ghost-war", "overwatch-2",
  "clash-royale", "pokemon-unite", "genshin-impact", "mobile-legends",
  "delta-force", "standoff-2"
]);

function normalizeSlugLike(value) {
  return String(value || "")
    .toLowerCase()
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}

/**
 * true se o jogo IGDB (por slug ou nome normalizado) já está no catálogo
 * de produção do Lagcheck — nesse caso os filtros abaixo nunca o descartam.
 */
export function matchesAllowlist(raw, allowlist = ALLOWLIST_GAME_IDS) {
  const candidates = [normalizeSlugLike(raw?.slug), normalizeSlugLike(raw?.name)].filter(Boolean);
  return allowlist.some((id) => candidates.includes(id));
}

/**
 * Somente jogo base: category === 0 (main_game) e sem parent_game/version_parent.
 * Descarta DLC, expansão, bundle, expansão standalone, mod, episódio, temporada
 * e demais edições derivadas (Decisão 159, regra 1).
 *
 * Bug corrigido em 29/11/2026: o IGDB omite o campo `category` da resposta
 * quando o valor é 0 (main_game) — não manda `category: 0`, manda a chave
 * ausente. `raw.category === 0` sozinho rejeitava jogo base de verdade (ex.:
 * Fortnite, Minecraft, CS2) fora da allowlist. Confirmado consultando a API
 * real do IGDB para os 54 jogos do catálogo canônico.
 */
export function isBaseGame(raw, { allowlist = ALLOWLIST_GAME_IDS } = {}) {
  if (matchesAllowlist(raw, allowlist)) return true;
  if (raw?.parent_game != null || raw?.version_parent != null) return false;
  return raw?.category === IGDB_GAME_CATEGORY.MAIN_GAME || raw?.category === undefined;
}

const LOCAL_ONLY_MODES = new Set(["split screen", "offline co-op"]);

/**
 * true se houver evidência de multiplayer *em rede* (não local).
 * Prioriza `multiplayer_modes` (onlinecoop/onlinemax), que é o sinal mais
 * confiável do IGDB; usa `game_modes` apenas como apoio e nunca aceita um
 * jogo cujos únicos modos sejam locais (split screen / single player).
 */
export function hasNetworkMultiplayer(raw, { allowlist = ALLOWLIST_GAME_IDS } = {}) {
  if (matchesAllowlist(raw, allowlist)) return true;

  const multiplayerModes = Array.isArray(raw?.multiplayer_modes) ? raw.multiplayer_modes : [];
  for (const mode of multiplayerModes) {
    if (mode?.onlinecoop === true) return true;
    if (typeof mode?.onlinemax === "number" && mode.onlinemax > 1) return true;
  }

  const gameModeNames = Array.isArray(raw?.game_modes)
    ? raw.game_modes.map((m) => String(m?.name || "").trim().toLowerCase()).filter(Boolean)
    : [];
  if (gameModeNames.length === 0) return false;

  const hasOnlineSignal = gameModeNames.some((name) =>
    name === "multiplayer" || name === "massively multiplayer online (mmo)" || name === "battle royale"
  );
  if (!hasOnlineSignal) return false;

  // Se o único sinal "online" vier junto de modos exclusivamente locais e nada mais
  // específico, ainda confiamos no sinal textual de multiplayer/MMO/battle royale
  // acima — a exclusão abaixo só protege contra o caso oposto: nenhum modo online
  // e apenas split-screen/offline, que nunca deve passar.
  const onlyLocalModes = gameModeNames.every((name) => LOCAL_ONLY_MODES.has(name));
  return !onlyLocalModes;
}
