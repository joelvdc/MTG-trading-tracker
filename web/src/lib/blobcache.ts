// The gzipped JSON files in Vercel Blob that the pages read (prices, card details, the precon index), kept in memory
// and downloaded again only when they changed (2026-11-27). Until then every running copy of the website downloaded
// each file again every 10 minutes although they change about once a day, which used most of the free plan's Blob
// transfer. Now a copy asks for the file's version (a "head", a few bytes) at most every [CHECK_MS] and downloads it
// only when that changed. Each real download is counted per day ([blobDownloads], shown by /api/health).
import { gunzipSync } from "node:zlib";
import { get, head } from "@vercel/blob";
import { addToHistory, type History } from "./history30";
// The accounts database is loaded only when a download is counted (on the server): carddetails.ts imports this file
// and the collection page runs part of carddetails.ts in the browser, where the database code can't load (2026-11-27).
const accounts = () => import("./accounts").then((m) => m.accountStore());

/** How long a kept file is used before its version is checked again. */
export const CHECK_MS = 10 * 60 * 1000;

/** Whether two ETags name the same version (ignoring quotes and a weak "W/" mark). */
export function sameEtag(a: string | null | undefined, b: string | null | undefined): boolean {
  const norm = (e: string) => e.trim().replace(/^W\//, "").replace(/^"|"$/g, "");
  return !!a && !!b && norm(a) === norm(b);
}

/** An ETag as the phones get it: quoted, without a weak mark. */
export const quotedEtag = (etag: string) => `"${etag.replace(/^W\//, "").replace(/^"|"$/g, "")}"`;

export interface BlobCache<T> {
  /** The file, or null when there's none (or it can't be read and none is kept); [fresh] checks its version now. */
  load(fresh?: boolean, now?: number): Promise<T | null>;
  /** Keeps [file] as version [etag], right after saving it. */
  keep(file: T, etag: string | null, now?: number): void;
  /** The file kept in memory, without asking Blob anything (null when none is kept). */
  peek(): T | null;
  /** Forgets the kept file (tests). */
  reset(): void;
}

export function blobCache<T>(path: string): BlobCache<T> {
  let kept: { file: T; etag: string | null; checked: number } | null = null;
  return {
    async load(fresh = false, now = Date.now()) {
      if (!fresh && kept && now - kept.checked < CHECK_MS) return kept.file;
      try {
        if (kept?.etag) {
          const h = await head(path).catch(() => null);
          if (h && sameEtag(h.etag, kept.etag)) {
            kept.checked = now;
            return kept.file;
          }
        }
        const res = await get(path, { access: "private", useCache: false });
        if (!res || !res.stream) return kept?.file ?? null;
        const gz = Buffer.from(await new Response(res.stream).arrayBuffer());
        const file = JSON.parse(gunzipSync(gz).toString("utf8")) as T;
        kept = { file, etag: res.blob?.etag ?? null, checked: now };
        void countDownload(path, gz.length, now);
        return file;
      } catch {
        return kept?.file ?? null;
      }
    },
    keep(file, etag, now = Date.now()) {
      kept = { file, etag, checked: now };
    },
    peek() {
      return kept?.file ?? null;
    },
    reset() {
      kept = null;
    },
  };
}

/** The day's Blob downloads by the pages and the phones: how many, how many bytes, and per file; and the bytes of each
 * of the last 30 days (since 2026-12-05; Vercel's limit is per 30 days). */
export interface BlobDownloads {
  day: string;
  count: number;
  bytes: number;
  files: Record<string, number>;
  history?: History;
}

const JOB = "blobdownloads";

// Counts made at the same time (a page reading four files) would overwrite each other: one after the other.
let counting: Promise<void> = Promise.resolve();

/** Counts one download of [path] ([bytes]) for today; never fails the page. */
export function countDownload(path: string, bytes: number, now = Date.now()): Promise<void> {
  counting = counting.then(() => addDownload(path, bytes, now));
  return counting;
}

async function addDownload(path: string, bytes: number, now: number): Promise<void> {
  try {
    const store = await accounts();
    if (!store) return;
    const day = new Date(now).toISOString().slice(0, 10);
    const old = (await store.job(JOB))?.info as unknown as BlobDownloads | undefined;
    // Records from before the history: start it from the day they hold.
    const seed = old?.history ?? (old?.day ? addToHistory({}, old.day, old.bytes ?? 0) : {});
    const d: BlobDownloads = old?.day === day ? old : { day, count: 0, bytes: 0, files: {} };
    d.history = addToHistory(seed, day, bytes);
    d.count++;
    d.bytes += bytes;
    d.files[path] = (d.files[path] ?? 0) + 1;
    await store.setJob(JOB, now, d as unknown as Record<string, unknown>);
  } catch {
    // Only a statistic.
  }
}

/** Today's downloads so far (none yet today: zero). */
export async function blobDownloads(now = Date.now()): Promise<BlobDownloads | null> {
  const store = await accounts();
  if (!store) return null;
  const day = new Date(now).toISOString().slice(0, 10);
  const d = (await store.job(JOB).catch(() => null))?.info as unknown as BlobDownloads | undefined;
  return d?.day === day ? d : { day, count: 0, bytes: 0, files: {}, history: d?.history ?? (d?.day ? { [d.day]: d.bytes ?? 0 } : {}) };
}
