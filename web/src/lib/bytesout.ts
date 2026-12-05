// How many bytes the website's server code sends out, per address and per day (2026-12-04). Vercel's free plan allows
// 10 GB a month of "Fast Origin Transfer" (everything the functions answer) and shows no breakdown per address, so the
// server counts it itself: instrumentation.ts wraps Node's response sending, each running copy adds the bytes up in
// memory and writes them to the jobs table [FLUSH_MS] after the first unsaved answer (Vercel keeps the copy running
// for that, and copies often live only a few minutes). /api/health shows today's and yesterday's
// totals with the heaviest addresses. Only a statistic: copies saving at the same moment may lose a few counts.
import { OutgoingMessage } from "node:http";
import { addToHistory, type History } from "./history30";

/** How long after an answer a running copy adds its counts to the database (a small read and write), so the answers
 * of one page visit are saved together. */
export const FLUSH_MS = 3_000;
/** The most addresses kept per day; the rest are added up under "other". */
export const MAX_PATHS = 150;

const JOB = "bytesout";

/** One address's day: bytes sent and answers. */
export interface PathBytes {
  b: number;
  n: number;
}

/** One UTC day's counts per address. */
export interface BytesDay {
  day: string;
  paths: Record<string, PathBytes>;
}

/** What the jobs table holds: today, and the day before (so a check on any hour sees a whole day), and the bytes of
 * each of the last 30 days (since 2026-12-05; Vercel's limit is per 30 days). */
export interface BytesRecord {
  today: BytesDay;
  previous: BytesDay | null;
  history?: History;
}

const dayBytes = (paths: Record<string, PathBytes> | undefined) => Object.values(paths ?? {}).reduce((s, v) => s + v.b, 0);

/**
 * The address an answer is counted under: no query, numbers and long ids turned into ":id" (one line per page, not per
 * deck).
 */
export function pathKey(url: string | undefined | null): string {
  if (!url) return "unknown";
  const path = url.split("?")[0].split("#")[0] || "/";
  const parts = path.split("/").map((s) => {
    if (/^\d+$/.test(s)) return ":id";
    if (/^[0-9a-f-]{16,}$/i.test(s)) return ":id";
    if (s.length >= 20 && /\d/.test(s) && /^[A-Za-z0-9_\-.%]+$/.test(s)) return ":id";
    return s;
  });
  const key = parts.join("/");
  return key.length > 120 ? key.slice(0, 120) : key;
}

/** Adds [add] to [into] (both one day's paths), keeping at most [MAX_PATHS] addresses. */
export function addPaths(into: Record<string, PathBytes>, add: Record<string, PathBytes>): Record<string, PathBytes> {
  for (const [p, v] of Object.entries(add)) {
    const key = p in into || Object.keys(into).length < MAX_PATHS ? p : "other";
    const old = into[key] ?? { b: 0, n: 0 };
    into[key] = { b: old.b + v.b, n: old.n + v.n };
  }
  return into;
}

/** The stored record with [add] counted on [day]: a new day moves today to previous. */
export function mergeRecord(old: BytesRecord | null | undefined, day: string, add: Record<string, PathBytes>): BytesRecord {
  const valid = old && old.today && typeof old.today.day === "string" && old.today.paths ? old : null;
  // Records from before the history: start it from the two days they hold.
  let seed: unknown = valid?.history;
  if (valid && !seed) {
    seed = {};
    if (valid.previous?.day) seed = addToHistory(seed, valid.previous.day, dayBytes(valid.previous.paths));
    seed = addToHistory(seed, valid.today.day, dayBytes(valid.today.paths));
  }
  const history = addToHistory(seed, day, dayBytes(add));
  if (valid && valid.today.day === day) return { today: { day, paths: addPaths({ ...valid.today.paths }, add) }, previous: valid.previous ?? null, history };
  const previous = valid ? (valid.today.day < day ? valid.today : valid.previous) : null;
  return { today: { day, paths: addPaths({}, add) }, previous: previous ?? null, history };
}

/** A day as /api/health shows it: megabytes, answers and the [top] heaviest addresses. */
export function summarise(d: BytesDay | null | undefined, top = 15) {
  if (!d) return null;
  const rows = Object.entries(d.paths).sort((a, b) => b[1].b - a[1].b);
  const mb = (b: number) => Math.round(b / 1_000) / 1_000;
  return {
    day: d.day,
    megabytes: mb(rows.reduce((s, [, v]) => s + v.b, 0)),
    requests: rows.reduce((s, [, v]) => s + v.n, 0),
    top: rows.slice(0, top).map(([path, v]) => ({ path, megabytes: mb(v.b), requests: v.n })),
  };
}

// This copy's counts not yet saved, the save under way, and the timer of the next save.
// Kept on globalThis: Next bundles this file once for instrumentation.ts and again for the routes, and both must share
// the same counts.
interface CounterState {
  pending: Record<string, PathBytes>;
  saving: Promise<void>;
  timer: ReturnType<typeof setTimeout> | null;
}
const STATE = Symbol.for("mtgtrader.bytesState");
const g = globalThis as unknown as Record<symbol, CounterState | undefined>;
const state: CounterState = (g[STATE] ??= { pending: {}, saving: Promise.resolve(), timer: null });

/** Asks Vercel to keep the copy running until [p] is done (its request context, as @vercel/functions does). */
function keepAlive(p: Promise<void>): void {
  try {
    const ctx = (globalThis as Record<symbol, { get?: () => { waitUntil?: (p: Promise<unknown>) => void } } | undefined>)[
      Symbol.for("@vercel/request-context")
    ]?.get?.();
    ctx?.waitUntil?.(p);
  } catch {
    // Not on Vercel (tests, next dev).
  }
}

/** Counts one answer of [bytes] for [url] in memory; the counts are saved [FLUSH_MS] later. */
export function record(url: string | undefined | null, bytes: number): void {
  const key = pathKey(url);
  // Vercel's own health pings: no body, many a minute; counting them would only cost database writes.
  if (key.startsWith("/_vercel/")) return;
  addPaths(state.pending, { [key]: { b: bytes, n: 1 } });
  if (state.timer) return;
  keepAlive(
    new Promise<void>((done) => {
      state.timer = setTimeout(() => {
        state.timer = null;
        flush().then(done, done);
      }, FLUSH_MS);
    }),
  );
}

/** Adds this copy's counts to the database (one after the other, never failing a page). */
export function flush(now = Date.now()): Promise<void> {
  const add = state.pending;
  state.pending = {};
  if (Object.keys(add).length === 0) return state.saving;
  state.saving = state.saving.then(async () => {
    try {
      const { accountStore } = await import("./accounts");
      const store = accountStore();
      if (!store) return;
      const day = new Date(now).toISOString().slice(0, 10);
      const old = (await store.job(JOB))?.info as unknown as BytesRecord | undefined;
      await store.setJob(JOB, now, mergeRecord(old, day, add) as unknown as Record<string, unknown>);
    } catch {
      // Only a statistic.
    }
  });
  return state.saving;
}

/** The stored counts (null without a database). */
export async function bytesOut(): Promise<BytesRecord | null> {
  const { accountStore } = await import("./accounts");
  const store = accountStore();
  if (!store) return null;
  return ((await store.job(JOB).catch(() => null))?.info as unknown as BytesRecord | undefined) ?? null;
}

/** Forgets the unsaved counts and the planned save (tests). */
export function resetPending(): void {
  if (state.timer) clearTimeout(state.timer);
  state.timer = null;
  state.pending = {};
}

/** Byte length of one chunk handed to write or end. */
function chunkBytes(chunk: unknown, encoding: unknown): number {
  if (chunk == null || typeof chunk === "function") return 0;
  if (typeof chunk === "string") return Buffer.byteLength(chunk, typeof encoding === "string" ? (encoding as BufferEncoding) : "utf8");
  if (chunk instanceof Uint8Array) return chunk.byteLength;
  return 0;
}

const SENT = Symbol.for("mtgtrader.bytesSent");
const INSTALLED = Symbol.for("mtgtrader.bytesCounter");

/**
 * Wraps Node's internal send step of every HTTP answer once (OutgoingMessage._send, which write and end both go
 * through), so each answer's bytes are counted under its address when it finishes. Chunked answers include Node's few
 * framing bytes per piece, as they really go out.
 */
export function installByteCounter(): void {
  const proto = OutgoingMessage.prototype as unknown as Record<PropertyKey, unknown> & { _send?: (...a: unknown[]) => unknown };
  if (proto[INSTALLED] || typeof proto._send !== "function") return;
  proto[INSTALLED] = true;
  const send = proto._send;
  type Res = OutgoingMessage & { [SENT]?: number; req?: { url?: string } };
  proto._send = function (this: Res, data: unknown, encoding: unknown, ...rest: unknown[]) {
    try {
      if (this[SENT] === undefined) {
        this[SENT] = 0;
        this.once("finish", () => {
          try {
            record(this.req?.url, this[SENT] ?? 0);
          } catch {
            // Never fail an answer over a statistic.
          }
        });
      }
      this[SENT] = (this[SENT] ?? 0) + chunkBytes(data, encoding);
    } catch {
      // Never fail an answer over a statistic.
    }
    return send.apply(this, [data, encoding, ...rest]);
  };
}
