import { describe, expect, it } from "vitest";
import { makeLimiter } from "@/lib/ratelimit";

// The per-visitor limit in front of the public routes (lib/ratelimit.ts): counted in memory, per server instance.

describe("makeLimiter", () => {
  it("allows limit calls in a window, refuses the next, and allows again once the window has ended", () => {
    let at = 1_000;
    const allow = makeLimiter(3, 60_000, () => at);
    expect([allow("a"), allow("a"), allow("a")]).toEqual([true, true, true]);
    expect(allow("a")).toBe(false);
    at += 59_999;
    expect(allow("a")).toBe(false);
    at += 1; // the minute is over: a fresh window starts
    expect(allow("a")).toBe(true);
    expect([allow("a"), allow("a")]).toEqual([true, true]);
    expect(allow("a")).toBe(false);
  });

  it("counts each key on its own", () => {
    let at = 1_000;
    const allow = makeLimiter(1, 60_000, () => at);
    expect(allow("a")).toBe(true);
    expect(allow("a")).toBe(false);
    expect(allow("b")).toBe(true);
    expect(allow("b")).toBe(false);
    expect(allow("a")).toBe(false);
  });

  it("stays small: past 10,000 keys the windows that have ended are forgotten", () => {
    let at = 0;
    const allow = makeLimiter(1, 1_000, () => at);
    expect(allow("first")).toBe(true);
    expect(allow("first")).toBe(false);
    for (let i = 0; i < 10_001; i++) allow(`key ${i}`); // fills the map, which tidies itself
    at = 2_000; // every window above has ended
    expect(allow("first")).toBe(true);
  });
});
