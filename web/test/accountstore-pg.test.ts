import { PGlite } from "@electric-sql/pglite";
import { describe, expect, it, vi } from "vitest";

// Starting a PGlite database takes a few seconds while the other test files run.
vi.setConfig({ testTimeout: 30_000 });
import { memoryStore, sqlStore, type AccountStore, type Row } from "@/lib/accounts";

/**
 * Every account store call on a real Postgres (PGlite) as well as in memory, with real millisecond times, so a query
 * Postgres rejects (as the device "last used" update did on 2026-11-06) fails here and not on the website.
 */
const NOW = 1_793_968_645_412;

async function pgStore(): Promise<AccountStore> {
  const db = new PGlite();
  return sqlStore(async (text, params) => (await db.query<Row>(text, params)).rows);
}

describe.each([
  ["memory", async () => memoryStore()],
  ["Postgres", pgStore],
])("the account store (%s)", (_, make) => {
  it("accounts, invites and lockouts", async () => {
    const s = await make();
    const a = (await s.create("joel", "scrypt$x$y", true, NOW))!;
    expect(a).toMatchObject({ username: "joel", admin: true, createdAt: NOW });
    expect(await s.create("joel", "h", false, NOW)).toBeNull();
    expect(await s.count()).toBe(1);
    expect((await s.byName("joel"))?.passwordHash).toBe("scrypt$x$y");
    expect((await s.byId(a.id))?.username).toBe("joel");
    await s.setFailures(a.id, 8, NOW + 900_000);
    expect((await s.byName("joel"))?.lockedUntil).toBe(NOW + 900_000);
    await s.setPassword(a.id, "scrypt$a$b");
    expect(await s.byName("joel")).toMatchObject({ failures: 0, lockedUntil: 0, passwordHash: "scrypt$a$b" });
    await s.addInvite("ABCD-EFGH", a.id, NOW);
    expect(await s.useInvite("ABCD-EFGH", "kid", NOW + 1)).toBe(true);
    expect(await s.useInvite("ABCD-EFGH", "kid2", NOW + 2)).toBe(false);
    expect((await s.invites())[0]).toMatchObject({ code: "ABCD-EFGH", usedBy: "kid", usedAt: NOW + 1 });
    expect((await s.list()).map((x) => x.username)).toEqual(["joel"]);
  });

  it("devices", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    await s.addDevice("d1", a.id, "hash1", "App · Pixel", NOW);
    expect((await s.deviceByToken("hash1"))?.id).toBe("d1");
    await s.touchDevice("d1", NOW + 1000); // too soon: not written
    expect((await s.device("d1"))?.lastUsed).toBe(NOW);
    await s.touchDevice("d1", NOW + 3_600_000);
    expect((await s.device("d1"))?.lastUsed).toBe(NOW + 3_600_000);
    expect((await s.devices(a.id)).map((d) => d.id)).toEqual(["d1"]);
    await s.removeDevice("d1");
    expect(await s.device("d1")).toBeNull();
    await s.addDevice("d2", a.id, "hash2", "Website", NOW);
    await s.removeDevices(a.id);
    expect(await s.devices(a.id)).toEqual([]);
  });

  it("a device and its account in one lookup", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    await s.addDevice("d1", a.id, "hash1", "App · Pixel", NOW);
    expect(await s.deviceAccount("d1")).toEqual({
      device: { id: "d1", accountId: a.id, name: "App · Pixel", createdAt: NOW, lastUsed: NOW },
      account: { id: a.id, username: "joel", admin: true, createdAt: NOW },
    });
    expect(await s.deviceAccount("no-such-device")).toBeNull();
    await s.removeDevice("d1");
    expect(await s.deviceAccount("d1")).toBeNull();
  });

  it("the sync file, backups and the backup place", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    expect(await s.getSync(a.id)).toBeNull();
    expect(await s.syncVersion(a.id)).toBeNull();
    expect(await s.putSync(a.id, new Uint8Array([1, 2]), null, NOW)).toBe(1);
    expect(await s.syncVersion(a.id)).toBe(1);
    expect(await s.putSync(a.id, new Uint8Array([3]), null, NOW)).toBeNull();
    expect(await s.putSync(a.id, new Uint8Array([3]), 1, NOW + 5)).toBe(2);
    expect(await s.putSync(a.id, new Uint8Array([4]), 1, NOW + 6)).toBeNull();
    const got = (await s.getSync(a.id))!;
    expect([...got.bytes]).toEqual([3]);
    expect(got).toMatchObject({ version: 2, writtenAt: NOW + 5 });
    for (let d = 1; d <= 12; d++) await s.backupOnce(a.id, `2026-11-${String(d).padStart(2, "0")}`, new Uint8Array([d]), 10);
    expect(await s.backups(a.id)).toHaveLength(10);
    expect([...((await s.backup(a.id, "2026-11-12")) ?? [])]).toEqual([12]);
    const t = { server: "https://cloud.test", loginName: "joel", userId: "joel", sealedPassword: "x", folder: "MTG Trader" };
    await s.setBackupTarget(a.id, t);
    expect(await s.backupTarget(a.id)).toEqual(t);
    expect(await s.withBackupTargets()).toEqual([{ accountId: a.id, target: t }]);
    await s.setBackupTarget(a.id, null);
    expect(await s.backupTarget(a.id)).toBeNull();
  });

  it("an account's own AI key", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    const other = (await s.create("kid", "h", false, NOW))!;
    expect(await s.aiKey(a.id)).toBeNull();
    await s.setAiKey(a.id, { provider: "opencode-go", sealedKey: "sealed-1", savedAt: NOW });
    expect(await s.aiKey(a.id)).toEqual({ provider: "opencode-go", sealedKey: "sealed-1", savedAt: NOW });
    // Saving again replaces the key and the service it belongs to.
    await s.setAiKey(a.id, { provider: "openrouter", sealedKey: "sealed-2", savedAt: NOW + 1 });
    expect(await s.aiKey(a.id)).toEqual({ provider: "openrouter", sealedKey: "sealed-2", savedAt: NOW + 1 });
    await s.setAiKey(other.id, { provider: "openrouter", sealedKey: "sealed-3", savedAt: NOW });
    expect((await s.aiKey(other.id))!.sealedKey).toBe("sealed-3");
    await s.setAiKey(a.id, null);
    expect(await s.aiKey(a.id)).toBeNull();
    expect((await s.aiKey(other.id))!.sealedKey).toBe("sealed-3");
  });

  it("the auto categories table", async () => {
    const s = await make();
    expect(await s.tagCategoryStats()).toEqual({ cards: 0, updatedAt: null });
    expect((await s.tagCategories([])).size).toBe(0);
    await s.replaceTagCategories([{ key: "cultivate", categories: ["Ramp", "Tutor"] }, { key: "old card", categories: ["Draw"] }], NOW);
    // The next rebuild replaces everything: cards no longer tagged are gone.
    await s.replaceTagCategories([{ key: "cultivate", categories: ["Ramp", "Tutor"] }, { key: "counterspell", categories: ["Removal"] }], NOW + 1);
    const got = await s.tagCategories(["cultivate", "old card", "counterspell", "nope"]);
    expect(Object.fromEntries(got)).toEqual({ cultivate: ["Ramp", "Tutor"], counterspell: ["Removal"] });
    expect(await s.tagCategoryStats()).toEqual({ cards: 2, updatedAt: NOW + 1 });
  });

  it("the card facts table", async () => {
    const s = await make();
    expect(await s.cardFactStats()).toEqual({ cards: 0, updatedAt: null });
    expect((await s.cardFacts([])).size).toBe(0);
    await s.replaceCardFacts(
      [
        { key: "cultivate", fact: { tags: ["ramp", "tutor"], gameChanger: false, salt: 1.5 } },
        { key: "old card", fact: { tags: ["draw"], gameChanger: false, salt: null } },
      ],
      NOW,
    );
    // The next rebuild replaces everything: cards no longer tagged are gone.
    await s.replaceCardFacts(
      [
        { key: "cultivate", fact: { tags: ["ramp", "tutor"], gameChanger: false, salt: 1.5 } },
        { key: "rhystic study", fact: { tags: ["draw"], gameChanger: true, salt: 2.25 } },
      ],
      NOW + 1,
    );
    const got = await s.cardFacts(["cultivate", "old card", "rhystic study", "nope"]);
    expect(Object.fromEntries(got)).toEqual({
      cultivate: { tags: ["ramp", "tutor"], gameChanger: false, salt: 1.5 },
      "rhystic study": { tags: ["draw"], gameChanger: true, salt: 2.25 },
    });    expect(await s.cardFactStats()).toEqual({ cards: 2, updatedAt: NOW + 1 });
  });

  it("win turns and job locks", async () => {    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    expect(await s.claimJob("winturns:1", NOW, 60_000)).toBe(true);
    expect(await s.claimJob("winturns:1", NOW + 1000, 60_000)).toBe(false);
    expect(await s.claimJob("winturns:1", NOW + 61_000, 60_000)).toBe(true);
    await s.setJob("winturns:1", 0, { done: 1 });
    expect(await s.claimJob("winturns:1", NOW + 62_000, 60_000)).toBe(true);
    await s.putWinTurn(a.id, -1793996277123, { key: "13|abc", result: "null", at: NOW });
    await s.putWinTurn(a.id, 10710772, { key: "13|x", result: '{"label":"a"}', at: NOW });
    await s.putWinTurn(a.id, 10710772, { key: "13|y", result: '{"label":"b"}', at: NOW + 1 });
    expect(Object.fromEntries(await s.winTurns(a.id))).toEqual({
      "-1793996277123": { key: "13|abc", result: "null", at: NOW },
      "10710772": { key: "13|y", result: '{"label":"b"}', at: NOW + 1 },
    });
    await s.dropWinTurns(a.id, [10710772]);
    expect([...(await s.winTurns(a.id)).keys()]).toEqual([-1793996277123]);
    // A precon's win turn is kept once per file and replaced when its list changes.
    expect(await s.preconWinTurn("Blast from the Past.txt")).toBeNull();
    await s.putPreconWinTurn("Blast from the Past.txt", { key: "13|p1", result: "null", at: NOW });
    await s.putPreconWinTurn("Blast from the Past.txt", { key: "13|p2", result: '{"label":"p"}', at: NOW + 1 });
    expect(await s.preconWinTurn("Blast from the Past.txt")).toEqual({ key: "13|p2", result: '{"label":"p"}', at: NOW + 1 });
  });

  it("value history, alert levels, the alert history and job runs", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    await s.putValueDays(a.id, [{ day: "2026-11-05", cards: 10, values: { trend: 12.5, "b:B1:trend": 2.25, "b:B1:cards": 3 } }], true);
    // The phone's history sent once: days the website has are kept.
    await s.putValueDays(
      a.id,
      [
        { day: "2026-11-04", cards: 9, values: { trend: 11, "b:B1:trend": 2, "b:B1:cards": 2 } },
        { day: "2026-11-05", cards: 99, values: { trend: 99 } },
      ],
      false,
    );
    await s.putValueDays(a.id, [{ day: "2026-11-06", cards: 11, values: { trend: 13, low: 9 } }], true);
    expect(await s.valueDayCount(a.id)).toBe(3);
    expect(await s.valuePoints(a.id, "trend", null)).toEqual([
      { day: "2026-11-04", value: 11, cards: 9 },
      { day: "2026-11-05", value: 12.5, cards: 10 },
      { day: "2026-11-06", value: 13, cards: 11 },
    ]);
    expect(await s.valuePoints(a.id, "low", null)).toEqual([{ day: "2026-11-06", value: 9, cards: 11 }]);
    expect(await s.valuePoints(a.id, "trend", "B1")).toEqual([
      { day: "2026-11-04", value: 2, cards: 2 },
      { day: "2026-11-05", value: 2.25, cards: 3 },
    ]);

    await s.setAlertLevels(a.id, new Map([["w1", 12], ["w2", 3.5]]));
    await s.setAlertLevels(a.id, new Map([["w2", 4]]));
    expect(Object.fromEntries(await s.alertLevels(a.id))).toEqual({ w2: 4 });

    const ev = (at: number, wishUid = "w1") => ({ wishUid, cardName: "Cultivate", at, price: 0.4, level: 0.5, basis: "cardmarket:low", setCode: null });
    await s.addAlertEvents(a.id, [ev(NOW - 400 * 86_400_000), ev(NOW - 1000)], NOW);
    await s.addAlertEvents(a.id, [ev(NOW, "w2")], NOW);
    expect((await s.alertEvents(a.id)).map((e) => [e.wishUid, e.at])).toEqual([
      ["w2", NOW],
      ["w1", NOW - 1000],
    ]);

    expect(await s.job("nightly")).toBeNull();
    await s.setJob("nightly", NOW, { accounts: 1, alerts: 2 });
    await s.setJob("nightly", NOW + 1, { accounts: 2, alerts: 0 });
    expect(await s.job("nightly")).toEqual({ at: NOW + 1, info: { accounts: 2, alerts: 0 } });
  });
  it("shared links, card rules, the weekly email and daily card prices", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    const link = { code: "c".repeat(22), accountId: a.id, kind: "deck" as const, target: "-3", on: true, createdAt: NOW, opened: 0, lastOpened: null };
    expect(await s.addShare(link)).toEqual(link);
    expect(await s.addShare({ ...link, code: "d".repeat(22) })).toEqual(link);
    expect(await s.share(a.id, "deck", "-3")).toEqual(link);
    expect(await s.share(a.id, "deck", "-4")).toBeNull();
    expect(await s.setShareOn(a.id, link.code, false)).toBe(true);
    expect(await s.setShareOn(a.id + 1, link.code, true)).toBe(false);
    await s.openedShare(link.code, NOW + 5);
    expect(await s.shareByCode(link.code)).toEqual({ ...link, on: false, opened: 1, lastOpened: NOW + 5 });
    await s.addShare({ ...link, code: "e".repeat(22), kind: "collection", target: "", createdAt: NOW + 1 });
    expect((await s.shares(a.id)).map((l) => l.code)).toEqual(["e".repeat(22), link.code]);
    expect(await s.removeShare(a.id, link.code)).toBe(true);
    expect(await s.removeShare(a.id, link.code)).toBe(false);

    await s.putLegalRules([{ key: "sol ring", rule: '{"ci":""}' }, { key: "nothing", rule: null }], NOW);
    expect(await s.legalRules(["sol ring", "nothing", "other"])).toEqual(new Map([["sol ring", { rule: '{"ci":""}', at: NOW }], ["nothing", { rule: null, at: NOW }]]));
    expect(await s.legalRules([])).toEqual(new Map());

    const mail = { address: "a@b.c", confirmed: false, enabled: true, day: 2, confirmToken: "t1", stopToken: "s1", lastSent: null, state: { decks: { "1": ["sol ring"] } } };
    await s.setEmailSettings(a.id, mail);
    expect(await s.emailSettings(a.id)).toEqual(mail);
    expect(await s.emailByToken("confirm", "t1")).toEqual({ accountId: a.id, settings: mail });
    expect(await s.emailByToken("stop", "t1")).toBeNull();
    expect(await s.emailAccounts()).toEqual([]);
    await s.setEmailSettings(a.id, { ...mail, confirmed: true, confirmToken: null });
    expect((await s.emailAccounts()).map((x) => x.accountId)).toEqual([a.id]);
    expect(await s.emailByToken("stop", "s1")).toMatchObject({ accountId: a.id });
    await s.setEmailSettings(a.id, null);
    expect(await s.emailSettings(a.id)).toBeNull();

    // Older than a year goes; between 3 months and a year one day a week stays (2026-01-19 and -20 share a week).
    for (const [i, day] of ["2025-01-01", "2026-01-19", "2026-01-20", "2026-11-01", "2026-11-02"].entries()) await s.putPriceDay(a.id, day, { [`x|NONFOIL|NM`]: i + 0.5 });
    await s.putPriceDay(a.id, "2026-11-03", { "x|NONFOIL|NM": 9, "y|FOIL|NM": 2 });
    expect((await s.priceDays(a.id)).map((d) => d.day)).toEqual(["2026-01-19", "2026-11-01", "2026-11-02", "2026-11-03"]);
    expect(await s.priceDays(a.id, "2026-11-02")).toEqual([
      { day: "2026-11-02", prices: { "x|NONFOIL|NM": 4.5 } },
      { day: "2026-11-03", prices: { "x|NONFOIL|NM": 9, "y|FOIL|NM": 2 } },
    ]);
    expect(await s.priceHistory(a.id, "y|FOIL|NM")).toEqual([{ day: "2026-11-03", eur: 2 }]);
    expect((await s.priceHistory(a.id, "x|NONFOIL|NM")).map((p) => p.eur)).toEqual([1.5, 3.5, 4.5, 9]);
    expect(await s.priceDayStats()).toEqual({ oldest: "2026-01-19", newest: "2026-11-03", rows: 4 });

    expect(await s.savedViews(a.id)).toEqual([]);
    await s.setSavedViews(a.id, [{ id: "v1", name: "Trade fodder" }]);
    await s.setSavedViews(a.id, [{ id: "v1", name: "Renamed" }]);
    expect(await s.savedViews(a.id)).toEqual([{ id: "v1", name: "Renamed" }]);
    expect(await s.savedViewAccounts()).toBe(1);
    await s.setSavedViews(a.id, []);
    expect(await s.savedViewAccounts()).toBe(0);
  });

  it("two-step login", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    const other = (await s.create("kid", "h", false, NOW))!;
    expect(await s.twoFactor(a.id)).toBeNull();
    const tf = { sealedSecret: "sealed", enabled: true, recovery: ["r1", "r2"], lastStep: 61 };
    await s.setTwoFactor(a.id, tf);
    expect(await s.twoFactor(a.id)).toEqual(tf);
    await s.setTwoFactor(a.id, { ...tf, enabled: false, recovery: [], lastStep: 0 });
    expect(await s.twoFactor(a.id)).toEqual({ sealedSecret: "sealed", enabled: false, recovery: [], lastStep: 0 });
    await s.setTwoFactor(other.id, tf);
    // A code used once moves the step on.
    await s.setTwoFactor(a.id, { ...tf, lastStep: 62 });
    expect((await s.twoFactor(a.id))!.lastStep).toBe(62);
    expect((await s.twoFactor(other.id))!.lastStep).toBe(61);
    await s.setTwoFactor(a.id, null);
    expect(await s.twoFactor(a.id)).toBeNull();
    expect((await s.twoFactor(other.id))!.sealedSecret).toBe("sealed");
  });

  it("an account's email address: rows, finding it, and the reset links", async () => {
    const s = await make();
    const a = (await s.create("joel", "h", true, NOW))!;
    const other = (await s.create("kid", "h", false, NOW))!;
    const mail = (address: string, confirmed: boolean) => ({ address, confirmed, enabled: false, day: 0, confirmToken: "t", stopToken: "s", lastSent: null, state: {} });
    expect(await s.accountsByEmail("a@b.cc")).toEqual([]);
    await s.setEmailSettings(a.id, mail("Shared@Example.com", false));
    await s.setEmailSettings(other.id, mail("shared@example.com", true));
    // Only confirmed addresses are found, and the case doesn't matter.
    expect(await s.accountsByEmail("shared@EXAMPLE.com")).toEqual([other.id]);
    await s.setEmailSettings(a.id, mail("Shared@Example.com", true));
    expect(await s.accountsByEmail("shared@example.com")).toEqual([a.id, other.id]);
    expect(await s.accountsByEmail(" ")).toEqual([]);

    expect(await s.passwordResetCount(a.id, 0)).toBe(0);
    await s.addPasswordReset("h1", a.id, NOW);
    await s.addPasswordReset("h2", a.id, NOW + 1000);
    expect(await s.passwordResetCount(a.id, 0)).toBe(2);
    expect(await s.passwordResetCount(a.id, NOW + 1000)).toBe(1);
    expect(await s.usePasswordReset("h1", NOW + 2000, 3_600_000)).toBe(a.id);
    // Once only.
    expect(await s.usePasswordReset("h1", NOW + 3000, 3_600_000)).toBeNull();
    expect(await s.usePasswordReset("nope", NOW + 3000, 3_600_000)).toBeNull();
    // Too old for the hour.
    expect(await s.usePasswordReset("h2", NOW + 1000 + 3_600_001, 3_600_000)).toBeNull();
    expect(await s.usePasswordReset("h2", NOW + 1000 + 3_600_000, 3_600_000)).toBe(a.id);
    // A new link deletes the rows more than a day old (used or not); the new one always stays.
    await s.addPasswordReset("old1", a.id, NOW + 3001);
    await s.addPasswordReset("old2", a.id, NOW + 86_400_000 + 3000);
    // The two from before are more than a day older than the last link: gone; the used one is still within a day.
    expect(await s.passwordResetCount(a.id, 0)).toBe(2);
    await s.addPasswordReset("new", a.id, NOW + 86_400_000 + 3002);
    expect(await s.passwordResetCount(a.id, 0)).toBe(2);
    await s.usePasswordReset("new", NOW + 86_400_000 + 3002, 86_400_000);
    expect(await s.usePasswordReset("new", NOW + 86_400_000 + 3002, 86_400_000)).toBeNull();
  });
});

/**
 * Neon's free plan allows 5 GB out of the database a month, and on 2026-11-28 it ran out: every phone check read the
 * whole sync file and every win turn result. Two stores on one database stand for two website instances here; each
 * keeps copies and reads the big columns again only when they changed.
 */
describe("the Postgres store reads big columns only when they changed", () => {
  async function twoInstances() {
    const db = new PGlite();
    const reads: string[] = [];
    const make = () =>
      sqlStore(async (text, params) => {
        if (/SELECT[^;]*\b(body|result|categories|tags)\b/.test(text) && !/^\s*(INSERT|CREATE|UPDATE)/.test(text)) reads.push(text);
        return (await db.query<Row>(text, params)).rows;
      });
    return { one: make(), two: make(), reads };
  }

  it("the sync file", async () => {
    const { one, two, reads } = await twoInstances();
    const a = (await one.create("joel", "h", true, NOW))!;
    await one.putSync(a.id, new Uint8Array([1]), null, NOW);
    expect([...(await one.getSync(a.id))!.bytes]).toEqual([1]); // the instance that saved it keeps it
    expect(reads).toHaveLength(0);
    expect([...(await two.getSync(a.id))!.bytes]).toEqual([1]);
    expect([...(await two.getSync(a.id))!.bytes]).toEqual([1]);
    expect(reads).toHaveLength(1);
    await one.putSync(a.id, new Uint8Array([2]), 1, NOW + 1);
    expect(await two.syncVersion(a.id)).toBe(2);
    expect(reads).toHaveLength(1);
    expect(await two.getSync(a.id)).toMatchObject({ version: 2, writtenAt: NOW + 1 }); // changed: read again
    expect([...(await two.getSync(a.id))!.bytes]).toEqual([2]);
    expect(reads).toHaveLength(2);
  });

  it("win turns", async () => {
    const { one, two, reads } = await twoInstances();
    const a = (await one.create("joel", "h", true, NOW))!;
    await one.putWinTurn(a.id, 1, { key: "k1", result: '{"a":1}', at: NOW });
    await one.putWinTurn(a.id, 2, { key: "k2", result: '{"b":2}', at: NOW });
    expect((await two.winTurns(a.id)).size).toBe(2);
    expect((await two.winTurns(a.id)).get(1)?.result).toBe('{"a":1}');
    expect(reads).toHaveLength(1);
    await one.putWinTurn(a.id, 2, { key: "k3", result: '{"c":3}', at: NOW + 1 });
    await one.dropWinTurns(a.id, [1]);
    expect(Object.fromEntries(await two.winTurns(a.id))).toEqual({ "2": { key: "k3", result: '{"c":3}', at: NOW + 1 } });
    expect(reads).toHaveLength(2);
    // The caller may change what it gets without changing the copy.
    (await two.winTurns(a.id)).get(2)!.result = "x";
    expect((await two.winTurns(a.id)).get(2)?.result).toBe('{"c":3}');
  });

  it("the shared card tables, until rebuilt", async () => {
    const { one, reads } = await twoInstances();
    await one.replaceTagCategories([{ key: "sol ring", categories: ["Ramp"] }], NOW);
    await one.replaceCardFacts([{ key: "sol ring", fact: { tags: ["ramp"], gameChanger: true, salt: 1.5 } }], NOW);
    expect(Object.fromEntries(await one.tagCategories(["sol ring", "nope"]))).toEqual({ "sol ring": ["Ramp"] });
    expect(Object.fromEntries(await one.tagCategories(["nope", "sol ring"]))).toEqual({ "sol ring": ["Ramp"] });
    expect((await one.cardFacts(["sol ring", "nope"])).size).toBe(1);
    expect((await one.cardFacts(["sol ring"])).get("sol ring")?.gameChanger).toBe(true);
    expect(reads).toHaveLength(2);
    await one.replaceTagCategories([{ key: "sol ring", categories: ["Mana"] }], NOW + 1);
    expect((await one.tagCategories(["sol ring"])).get("sol ring")).toEqual(["Mana"]);
    expect(reads).toHaveLength(3);
  });
});
