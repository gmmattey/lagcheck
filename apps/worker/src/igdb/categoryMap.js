// Decisão 159 — mapeamento determinístico de metadados IGDB para as categorias
// de descoberta já usadas no catálogo do Lagcheck (texto exibido na UI/busca,
// nunca usado para decidir score/guardrail — isso é só o `profileID`, curado
// por pessoa em apps/android/core/domain/.../CatalogGame.kt).

// Sinais fortes (tema/palavra-chave) resolvidos antes do gênero, porque o IGDB
// não tem "Battle Royale" ou "MOBA" como gênero de topo — eles aparecem em
// themes/keywords/game_modes.
const SIGNAL_CATEGORY_MAP = [
  { match: ["battle royale"], category: "Battle Royale" },
  { match: ["moba", "multiplayer online battle arena"], category: "MOBA" },
  { match: ["survival"], category: "Sobrevivência" },
  { match: ["extraction"], category: "FPS / Extração" },
  { match: ["sandbox"], category: "Sandbox" }
];

// Gêneros IGDB (campo `genres.name`) para categoria de descoberta do Lagcheck.
// Nomes exatamente como o IGDB publica, em inglês.
const GENRE_CATEGORY_MAP = {
  "shooter": "FPS Competitivo",
  "tactical": "FPS Tático",
  "sport": "Esportes",
  "racing": "Esportes",
  "fighting": "Combate Medieval",
  "role-playing (rpg)": "RPG / Ação",
  "hack and slash/beat 'em up": "Ação Competitiva",
  "strategy": "Cartas / Estratégia",
  "card & board game": "Cartas / Estratégia",
  "mmo": "MMORPG"
};

function normalizeTag(value) {
  return String(value || "").trim().toLowerCase();
}

function collectTagNames(raw, field) {
  return Array.isArray(raw?.[field])
    ? raw[field].map((item) => normalizeTag(item?.name)).filter(Boolean)
    : [];
}

/**
 * Mapeia um jogo IGDB normalizado para uma categoria de descoberta do Lagcheck.
 * Determinístico: mesma entrada sempre produz a mesma categoria. Sem fonte
 * reconhecida, cai no bucket genérico já usado hoje no catálogo ("Competitivo"),
 * nunca inventa um rótulo novo fora da tabela.
 */
export function mapDiscoveryCategory(raw) {
  const themes = collectTagNames(raw, "themes");
  const keywords = collectTagNames(raw, "keywords");
  const gameModes = collectTagNames(raw, "game_modes");
  const signalPool = [...themes, ...keywords, ...gameModes];

  for (const signal of SIGNAL_CATEGORY_MAP) {
    if (signal.match.some((needle) => signalPool.includes(needle))) {
      return signal.category;
    }
  }

  const genres = collectTagNames(raw, "genres");
  for (const genre of genres) {
    if (GENRE_CATEGORY_MAP[genre]) {
      return GENRE_CATEGORY_MAP[genre];
    }
  }

  return "Competitivo";
}
