// Decisão 159 — limitador simples por chave (IP), custo zero (sem KV pago),
// válido enquanto o isolate do Worker viver. Suficiente para proteger a rota
// de catálogo IGDB de abuso básico sem infraestrutura adicional.

export function createClientRateLimiter({ maxRequests = 20, windowMs = 10_000, now = () => Date.now() } = {}) {
  const hits = new Map();

  function check(key) {
    const nowMs = now();
    const windowStart = nowMs - windowMs;
    const timestamps = (hits.get(key) || []).filter((t) => t > windowStart);

    if (timestamps.length >= maxRequests) {
      const retryAfterSec = Math.max(1, Math.ceil((timestamps[0] + windowMs - nowMs) / 1000));
      hits.set(key, timestamps);
      return { allowed: false, retryAfterSec };
    }

    timestamps.push(nowMs);
    hits.set(key, timestamps);
    return { allowed: true, retryAfterSec: 0 };
  }

  return { check };
}
