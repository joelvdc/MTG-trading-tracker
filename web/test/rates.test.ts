import { beforeEach, describe, expect, it, vi } from "vitest";

// Browse cards needs only the exchange rates: they come from the database copy, never the 2 MB price file from Blob.

const blobGet = vi.fn();
vi.mock("@vercel/blob", () => ({ get: (...a: unknown[]) => blobGet(...a), head: vi.fn(async () => null), put: vi.fn() }));

import { accountStore, resetMemoryStore } from "@/lib/accounts";
import { loadRates, resetRates } from "@/lib/pricestore";

beforeEach(() => {
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  resetRates();
  blobGet.mockReset();
});

describe("loadRates", () => {
  it("reads the rates kept in the database without touching Blob", async () => {
    const rates = { date: "2026-12-05", perEuro: { DKK: 7.46, USD: 1.05 } };
    await accountStore()!.setJob("rates", Date.now(), { rates });
    expect(await loadRates()).toEqual(rates);
    expect(blobGet).not.toHaveBeenCalled();
  });

  it("with no copy yet, reads the price file once and keeps its rates", async () => {
    blobGet.mockResolvedValue(null);
    expect(await loadRates()).toBeNull();
    expect(blobGet).toHaveBeenCalledTimes(1);
  });
});
