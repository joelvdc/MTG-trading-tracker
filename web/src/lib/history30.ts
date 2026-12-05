// Bytes per UTC day for the last [DAYS] days (2026-12-05), kept next to the website's own transfer counts (bytesout.ts,
// blobcache.ts). Vercel's free plan limits are per 30 days (10 GB of Fast Origin Transfer, 10 GB of Blob transfer), so
// /api/health also shows the 30-day total and the weekly health check warns before it runs out. No node imports: the
// collection page loads blobcache.ts in the browser.

export const DAYS = 30;

/** Bytes per day, "YYYY-MM-DD" → bytes. */
export type History = Record<string, number>;

/** The first day still inside the 30 days that end on [day]. */
function firstDay(day: string): string {
  return new Date(Date.parse(`${day}T00:00:00Z`) - (DAYS - 1) * 86_400_000).toISOString().slice(0, 10);
}

/** [history] with [bytes] added on [day], days before the window dropped (a new object; garbage starts over). */
export function addToHistory(history: unknown, day: string, bytes: number): History {
  const from = firstDay(day);
  const out: History = {};
  if (history && typeof history === "object") {
    for (const [d, b] of Object.entries(history as Record<string, unknown>)) {
      if (/^\d{4}-\d{2}-\d{2}$/.test(d) && d >= from && typeof b === "number" && Number.isFinite(b)) out[d] = b;
    }
  }
  out[day] = (out[day] ?? 0) + bytes;
  return out;
}

/** The 30 days ending on [today] as /api/health shows them: gigabytes, the first counted day and how many days. */
export function last30(history: History | null | undefined, today: string) {
  const from = firstDay(today);
  const days = Object.entries(history ?? {}).filter(([d]) => d >= from && d <= today);
  const bytes = days.reduce((s, [, b]) => s + b, 0);
  return {
    gigabytes: Math.round(bytes / 10_000_000) / 100,
    since: days.length ? days.map(([d]) => d).sort()[0] : null,
    days: days.length,
  };
}
