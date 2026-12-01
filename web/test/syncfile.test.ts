import { readFileSync } from "node:fs";
import path from "node:path";
import { gzipSync } from "node:zlib";
import { describe, expect, it } from "vitest";
import { MAX_SYNC_BYTES, SyncFormatError, decode, encode, parse } from "@/lib/syncfile";

// The app's Nextcloud sync file: reading it back the way the phones write it, and refusing a file that unpacks to
// gigabytes.

const fixture = () => parse(readFileSync(path.join(__dirname, "fixtures", "app-sync.json"), "utf8"));

describe("the sync file (the app's Sync.kt)", () => {
  it("reads back what it writes", () => {
    const file = fixture();
    const back = decode(encode(file));
    expect(back).toEqual(file);
    expect(back.format).toBe(file.format);
  });

  it("refuses a file that unpacks past the limit", () => {
    const big = gzipSync(Buffer.alloc(MAX_SYNC_BYTES + 1024 * 1024, 0x20));
    expect(() => decode(big)).toThrow(SyncFormatError);
  });

  it("leaves other broken files to their own error", () => {
    let thrown: unknown;
    try {
      decode(Buffer.from("not a sync file at all", "utf8"));
    } catch (e) {
      thrown = e;
    }
    expect(thrown).toBeInstanceOf(Error);
    expect(thrown).not.toBeInstanceOf(SyncFormatError);
  });
});
