import { createServer, type Server } from "node:http";
import type { AddressInfo } from "node:net";
import { afterAll, beforeEach, describe, expect, it, vi } from "vitest";
import { resetMemoryStore } from "@/lib/accounts";
import {
  FLUSH_MS,
  MAX_PATHS,
  addPaths,
  bytesOut,
  flush,
  installByteCounter,
  mergeRecord,
  pathKey,
  record,
  resetPending,
  summarise,
} from "@/lib/bytesout";

describe("bytes sent per address (2026-12-04)", () => {
  beforeEach(() => {
    process.env.DATABASE_URL = "memory";
    resetMemoryStore();
    resetPending();
  });

  it("counts an address once per page, without query or ids", () => {
    expect(pathKey("/decks/123?_rsc=abc")).toBe("/decks/:id");
    expect(pathKey("/s/0f8fad5b-d9cb-469f-a165-70867728950e")).toBe("/s/:id");
    expect(pathKey("/api/app/prices")).toBe("/api/app/prices");
    expect(pathKey("/")).toBe("/");
    expect(pathKey("")).toBe("unknown");
    expect(pathKey(undefined)).toBe("unknown");
  });

  it("keeps at most MAX_PATHS addresses, the rest under other", () => {
    const into: Record<string, { b: number; n: number }> = {};
    for (let i = 0; i < MAX_PATHS + 5; i++) addPaths(into, { [`/p${"x".repeat(i)}`]: { b: 10, n: 1 } });
    expect(Object.keys(into)).toHaveLength(MAX_PATHS + 1);
    expect(into.other).toEqual({ b: 50, n: 5 });
  });

  it("adds to today and moves today to yesterday on a new day", () => {
    let r = mergeRecord(null, "2026-12-04", { "/a": { b: 100, n: 1 } });
    r = mergeRecord(r, "2026-12-04", { "/a": { b: 50, n: 2 }, "/b": { b: 7, n: 1 } });
    expect(r.today.paths).toEqual({ "/a": { b: 150, n: 3 }, "/b": { b: 7, n: 1 } });
    expect(r.previous).toBeNull();
    r = mergeRecord(r, "2026-12-05", { "/c": { b: 1, n: 1 } });
    expect(r.today).toEqual({ day: "2026-12-05", paths: { "/c": { b: 1, n: 1 } } });
    expect(r.previous?.day).toBe("2026-12-04");
    // Garbage in the table starts over.
    expect(mergeRecord({} as never, "2026-12-05", {}).today).toEqual({ day: "2026-12-05", paths: {} });
  });

  it("summarises a day heaviest first", () => {
    const s = summarise({ day: "2026-12-04", paths: { "/a": { b: 1_000_000, n: 2 }, "/b": { b: 3_000_000, n: 1 } } }, 1);
    expect(s).toEqual({ day: "2026-12-04", megabytes: 4, requests: 3, top: [{ path: "/b", megabytes: 3, requests: 1 }] });
    expect(summarise(null)).toBeNull();
  });

  it("saves to the database FLUSH_MS after the first unsaved answer, all answers together", async () => {
    vi.useFakeTimers();
    try {
      record("/a", 100);
      record("/a", 200);
      record("/b", 5);
      record("/_vercel/ping", 0); // Vercel's pings aren't counted
      expect(await bytesOut()).toBeNull();
      await vi.advanceTimersByTimeAsync(FLUSH_MS);
      await flush(); // waits for the save the timer started
      expect((await bytesOut())?.today.paths).toEqual({ "/a": { b: 300, n: 2 }, "/b": { b: 5, n: 1 } });
    } finally {
      vi.useRealTimers();
    }
  });

  describe("counting real answers", () => {
    let server: Server;
    afterAll(() => server?.close());

    it("counts the body bytes of write and end under the address", async () => {
      installByteCounter();
      installByteCounter(); // twice: still counted once
      server = createServer((req, res) => {
        res.setHeader("Content-Length", "10"); // not chunked: exactly the body bytes
        res.write("12345");
        res.write(Buffer.from("678"));
        res.end("é"); // two bytes in UTF-8
      });
      await new Promise<void>((ok) => server.listen(0, "127.0.0.1", ok));
      const { port } = server.address() as AddressInfo;
      resetPending();
      expect(await (await fetch(`http://127.0.0.1:${port}/decks/42?x=1`)).text()).toBe("12345678é");
      await flush();
      const r = await bytesOut();
      expect(r?.today.paths["/decks/:id"]).toEqual({ b: 10, n: 1 });
    });
  });
});
