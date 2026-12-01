import { beforeEach, describe, expect, it, vi } from "vitest";

// The website's /api/account/email as a logged-in account (the session cookie is faked below).

const NOW = Date.UTC(2026, 11, 4, 10);
let cookie: string | undefined;

vi.mock("next/headers", () => ({ cookies: async () => ({ get: (n: string) => (n === "mtgt_session" && cookie ? { value: cookie } : undefined) }) }));

import { accountStore, resetMemoryStore } from "@/lib/accounts";
import { seal, type UserSession } from "@/lib/session";
import { addDevice, createFromNextcloud } from "@/lib/users";
import { POST } from "@/app/api/account/email/route";

/** A save as the Email panel sends it (with the header only the website's own pages can send). */
const save = (body: Record<string, unknown>) =>
  POST(
    new Request("https://mtgtrader.vercel.app/api/account/email", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-Requested-With": "mtgtrader" },
      body: JSON.stringify(body),
    }),
  );

/** The email settings the store kept for the logged-in account. */
async function stored() {
  const s = accountStore()!;
  const a = (await s.byName("joel"))!;
  return s.emailSettings(a.id);
}

beforeEach(async () => {
  process.env.DATABASE_URL = "memory";
  delete process.env.SESSION_SECRET;
  resetMemoryStore();
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  // Email isn't set up in the tests: an address is kept without a confirmation mail going out.
  delete process.env.RESEND_API_KEY;
  delete process.env.EMAIL_FROM;
  const store = accountStore()!;
  const account = await createFromNextcloud(store, "joel", "a long password", NOW);
  const device = await addDevice(store, account, "Website", NOW);
  const session: UserSession = { kind: "user", accountId: account.id, username: "joel", admin: true, device: device.id };
  cookie = seal(session, 30 * 86_400_000);
});

describe("/api/account/email", () => {
  it("changes nothing without the account's password when the address is new", async () => {
    const r = await save({ action: "save", address: "joel@example.com", day: 0, enabled: true });
    expect(r.status).toBe(400);
    expect(await r.json()).toEqual({ error: "The current password is wrong.", needPassword: true });
    expect(await stored()).toBeNull();
  });

  it("refuses a wrong password, and saves the address with the right one", async () => {
    const wrong = await save({ action: "save", address: "joel@example.com", day: 3, enabled: true, password: "not the password" });
    expect(wrong.status).toBe(400);
    expect(await wrong.json()).toMatchObject({ needPassword: true });
    expect(await stored()).toBeNull();
    const ok = await save({ action: "save", address: "joel@example.com", day: 3, enabled: true, password: "a long password" });
    expect(ok.status).toBe(200);
    expect(await stored()).toMatchObject({ address: "joel@example.com", confirmed: false, day: 3, enabled: true });
  });

  it("keeps the same address with a new day (or off) without asking for the password", async () => {
    expect((await save({ action: "save", address: "joel@example.com", day: 3, enabled: true, password: "a long password" })).status).toBe(200);
    // The same address, even in another case: no password needed.
    const r = await save({ action: "save", address: "JOEL@example.com", day: 5, enabled: false });
    expect(r.status).toBe(200);
    expect(await stored()).toMatchObject({ address: "JOEL@example.com", day: 5, enabled: false });
  });
});
