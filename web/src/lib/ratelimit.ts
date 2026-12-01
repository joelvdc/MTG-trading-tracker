// A cheap guard for the public routes (no login), so one visitor calling in a loop can't spend the database's monthly
// allowance: at most a few calls a minute each, counted in this instance's memory. Vercel may run several instances
// and starts them afresh now and then, so it is a guard, not an exact quota.

/** The map is tidied once it holds more keys than this. */
const KEEP_KEYS = 10_000;

/** At most [limit] calls per [windowMs] per key, counted per server instance (a cheap guard, not an exact quota). */
export function makeLimiter(limit: number, windowMs: number, now: () => number = Date.now): (key: string) => boolean {
  // Each key's window: when it started, and how many calls it has had in it.
  const counted = new Map<string, { start: number; calls: number }>();
  return (key) => {
    const at = now();
    if (counted.size > KEEP_KEYS) {
      // Drop the windows that have ended; if that isn't enough (a flood of new keys), start over.
      for (const [k, w] of counted) if (at - w.start >= windowMs) counted.delete(k);
      if (counted.size > KEEP_KEYS) counted.clear();
    }
    const w = counted.get(key);
    if (!w || at - w.start >= windowMs) {
      counted.set(key, { start: at, calls: 1 });
      return true;
    }
    w.calls += 1;
    return w.calls <= limit;
  };
}
