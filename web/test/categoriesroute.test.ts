import { beforeEach, describe, expect, it } from "vitest";
import { accountStore, resetMemoryStore } from "@/lib/accounts";
import { resetTagCategoriesBuilt } from "@/lib/autocategories";
import { POST } from "@/app/api/cards/categories/route";

// The public /api/cards/categories the phone app asks for auto categories: no login, a limit per visitor's address.

const NOW = 1_793_968_645_412;

const ask = (from: string, names: unknown = ["Sol Ring"]) =>
  POST(
    new Request("https://mtgtrader.vercel.app/api/cards/categories", {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-forwarded-for": from },
      body: JSON.stringify({ names }),
    }),
  );

beforeEach(async () => {
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  resetTagCategoriesBuilt();
  await accountStore()!.replaceTagCategories([{ key: "sol ring", categories: ["Ramp"] }], NOW);
});

describe("/api/cards/categories", () => {
  it("answers the categories of the names asked", async () => {
    const r = await ask("1.1.1.1");
    expect(r.status).toBe(200);
    expect(((await r.json()) as { categories: Record<string, string[]> }).categories).toEqual({ "Sol Ring": ["Ramp"] });
  });

  it("says the table isn't built yet rather than that a card has no categories", async () => {
    await accountStore()!.replaceTagCategories([], NOW);
    resetTagCategoriesBuilt();
    const r = await ask("2.2.2.2");
    expect(r.status).toBe(503);
  });

  it("answers 429 after 60 calls from one address, and still lets another address through", async () => {
    for (let i = 0; i < 60; i++) expect((await ask("3.3.3.3")).status).toBe(200);
    const over = await ask("3.3.3.3");
    expect(over.status).toBe(429);
    expect(over.headers.get("retry-after")).toBe("60");
    expect(((await over.json()) as { error: string }).error).toBe("Too many requests; try again in a minute.");
    expect((await ask("4.4.4.4")).status).toBe(200);
  });
});
