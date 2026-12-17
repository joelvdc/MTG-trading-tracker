// Website accounts (step C): user names and passwords, invite codes, logged-in devices, and each account's sync file,
// in the Neon Postgres database (DATABASE_URL). DATABASE_URL=memory keeps everything in memory (tests, local checks).
import { createHash, randomBytes, randomInt, scrypt as scryptCb, timingSafeEqual } from "node:crypto";
import { promisify } from "node:util";
import { neon } from "@neondatabase/serverless";
import type { AiFeature, AiLimits } from "./ailimits";
import { effortOf, isAiFeature, type AiModelChoice } from "./aimodels";
import { isAiProvider } from "./aiprimershared";
import { daysToDrop, type PricePoint } from "./pricehistory";

const scrypt = promisify(scryptCb) as (password: string, salt: Buffer, keylen: number, options: { N: number; r: number; p: number; maxmem: number }) => Promise<Buffer>;

export interface UserAccount {
  id: number;
  username: string;
  admin: boolean;
  createdAt: number;
}

export interface Device {
  id: string;
  accountId: number;
  name: string;
  createdAt: number;
  lastUsed: number;
}

export interface Invite {
  code: string;
  createdAt: number;
  usedBy: string | null;
  usedAt: number | null;
}

/** An account's sync file: the same gzip bytes as sync.json.gz, and its version (what the ETag was on Nextcloud). */
export interface StoredSync {
  bytes: Uint8Array;
  version: number;
  writtenAt: number;
}

/**
 * One day's collection value, as the app keeps it (ValueSnapshot): the copies, and the values by the app's
 * ValueHistory keys ("trend", "low@tcgplayer", "pays@cardkingdom", "b:<binder uid>:trend"…; Unsorted is "~").
 */
export interface ValueDay {
  day: string;
  cards: number;
  values: Record<string, number>;
}

/** One point of the value chart. */
export interface ValuePoint {
  day: string;
  value: number;
  cards: number;
}

/** A wishlist price alert that was reached (the app's AlertEvent, without CardTrader). */
export interface AlertEvent {
  wishUid: string;
  cardName: string;
  at: number;
  /** The price in euros, and the alert level in euros at the time. */
  price: number;
  level: number;
  /** What the price was: "cardmarket:low" (PriceAlerts.basis). */
  basis: string;
  /** The printing's set, for "any printing" cards. */
  setCode: string | null;
}

/**
 * What the website knows about a card by name (the card_facts table, lib/cardfacts.ts): the Scryfall Tagger tags it has
 * (FACT_TAGS), whether it is a Game Changer, and its EDHREC salt score (null: unknown).
 */
export interface CardFact {
  tags: string[];
  gameChanger: boolean;
  salt: number | null;
}

/** Alert history lines are kept a year (plus a day) and at most this many per account. */
export const ALERT_KEEP_MS = 366 * 86_400_000;
export const ALERT_MAX_LINES = 500;

/** Where the account's file is copied at night (the Nextcloud login, its app password sealed with SESSION_SECRET). */
export interface BackupTarget {
  server: string;
  loginName: string;
  userId: string;
  sealedPassword: string;
  folder: string;
}

/** An account's own AI key: which service, the key sealed with SESSION_SECRET, and when it was saved. */
/** One kept rules chat as the rules_chats table holds it: its cards and messages as JSON (lib/ruleschatsync.ts). */
export interface RulesChatRow {
  id: string;
  created: number;
  updated: number;
  /** The chat's cards, as JSON. */
  cards: string;
  /** The chat's messages, as JSON ("[]" in a list, which doesn't read them). */
  messages: string;
}

export interface AiKey {
  provider: string;
  sealedKey: string;
  savedAt: number;
}

/** An account's two-step login (Settings → Two-step login), kept in one JSONB row. */
export interface TwoFactor {
  /** The base32 TOTP secret, sealed with SESSION_SECRET (like the AI keys). */
  sealedSecret: string;
  /** False while being set up (the first code not confirmed yet). */
  enabled: boolean;
  /** tokenHash() of each unused recovery code. */
  recovery: string[];
  /** The last TOTP time step accepted (a code works once). */
  lastStep: number;
}

export interface AccountStore {
  count(): Promise<number>;
  create(username: string, passwordHash: string, admin: boolean, now: number): Promise<UserAccount | null>;
  byName(username: string): Promise<(UserAccount & { passwordHash: string; failures: number; lockedUntil: number }) | null>;
  byId(id: number): Promise<UserAccount | null>;
  list(): Promise<UserAccount[]>;
  setPassword(id: number, passwordHash: string): Promise<void>;
  setFailures(id: number, failures: number, lockedUntil: number): Promise<void>;
  addInvite(code: string, createdBy: number, now: number): Promise<void>;
  invites(): Promise<Invite[]>;
  /** Marks an unused invite as used; false if it doesn't exist or was used already. */
  useInvite(code: string, username: string, now: number): Promise<boolean>;
  addDevice(id: string, accountId: number, tokenHash: string, name: string, now: number): Promise<void>;
  deviceByToken(tokenHash: string): Promise<Device | null>;
  device(id: string): Promise<Device | null>;
  /** A device together with its account, in one lookup; null when either is gone. */
  deviceAccount(deviceId: string): Promise<{ device: Device; account: UserAccount } | null>;
  devices(accountId: number): Promise<Device[]>;
  touchDevice(id: string, now: number): Promise<void>;
  removeDevice(id: string): Promise<void>;
  removeDevices(accountId: number): Promise<void>;
  getSync(accountId: number): Promise<StoredSync | null>;
  /** Only the sync file's version (null: none yet), without reading the file itself. */
  syncVersion(accountId: number): Promise<number | null>;
  /** Saves only if the stored version is still [ifVersion] (null: only if there is none yet); the new version, or null. */
  putSync(accountId: number, bytes: Uint8Array, ifVersion: number | null, now: number): Promise<number | null>;
  /** Keeps [bytes] as the day's backup unless that day has one; keeps the newest [keep]. */
  backupOnce(accountId: number, day: string, bytes: Uint8Array, keep: number): Promise<void>;
  backups(accountId: number): Promise<string[]>;
  backup(accountId: number, day: string): Promise<Uint8Array | null>;
  backupTarget(accountId: number): Promise<BackupTarget | null>;
  setBackupTarget(accountId: number, target: BackupTarget | null): Promise<void>;
  /** The account's own AI key for the AI primers; null when it has none. */
  /** The account's Claude connector key (lib/connector.ts): only its SHA-256 is kept; null when there is none. */
  connector(accountId: number): Promise<ConnectorKey | null>;
  /** Saves a new connector key's hash (replacing the old one), or deletes it with null. */
  setConnector(accountId: number, key: ConnectorKey | null): Promise<void>;
  /** The account a connector key's hash belongs to, or null. */
  connectorAccount(keyHash: string): Promise<number | null>;
  /** Counts one use of the connector. */
  usedConnector(keyHash: string, now: number): Promise<void>;
  aiKey(accountId: number): Promise<AiKey | null>;
  /** Saves or replaces the account's key; null removes it. */
  setAiKey(accountId: number, key: AiKey | null): Promise<void>;
  /** How many uses of each AI feature the account allows in a day; null when it never changed them. */
  aiLimits(accountId: number): Promise<AiLimits | null>;
  /** Saves (or replaces) the account's daily AI limits. */
  setAiLimits(accountId: number, limits: AiLimits): Promise<void>;
  /** The default AI model this account's features write with, by feature; none for a feature it never set one for. */
  aiModels(accountId: number): Promise<Partial<Record<AiFeature, AiModelChoice>>>;
  /** Saves (or replaces) one feature's default model; null deletes it (the feature goes back to the service's default). */
  setAiModel(accountId: number, feature: AiFeature, choice: AiModelChoice | null, now: number): Promise<void>;
  /** The account's kept rules chats, newest first, without their messages. */
  rulesChatList(accountId: number): Promise<RulesChatRow[]>;
  /** One kept rules chat with its messages; null when there is none with that id. */
  rulesChat(accountId: number, id: string): Promise<RulesChatRow | null>;
  /**
   * Keeps one rules chat (replacing the one with its id unless that one was spoken in later), then only the newest
   * [keep] of the account's chats.
   */
  saveRulesChat(accountId: number, chat: RulesChatRow, keep: number): Promise<void>;
  /** Forgets one kept rules chat. */
  deleteRulesChat(accountId: number, id: string): Promise<void>;
  /** Accounts with a backup target, for the nightly copy. */
  withBackupTargets(): Promise<{ accountId: number; target: BackupTarget }[]>;
  /** The automatic categories (lib/autocategories.ts) for these name keys, in order; shared by every account. */
  tagCategories(keys: string[]): Promise<Map<string, string[]>>;
  /** Replaces the whole table with [rows] (written at [now]). */
  replaceTagCategories(rows: { key: string; categories: string[] }[], now: number): Promise<void>;
  /** How many names the table has, and when it was last rebuilt (null: never). */
  tagCategoryStats(): Promise<{ cards: number; updatedAt: number | null }>;
  /** The card facts (lib/cardfacts.ts) for these name keys; shared by every account. */
  cardFacts(keys: string[]): Promise<Map<string, CardFact>>;
  /** Replaces the whole facts table with [rows] (written at [now]). */
  replaceCardFacts(rows: { key: string; fact: CardFact }[], now: number): Promise<void>;
  /** How many names the facts table has, and when it was last rebuilt (null: never). */
  cardFactStats(): Promise<{ cards: number; updatedAt: number | null }>;
  /** Saves a day's value; [replace] false keeps a day that is there already (the phone's history sent once). */
  putValueDays(accountId: number, days: ValueDay[], replace: boolean): Promise<void>;
  /** The chart for one key ("trend", "low@tcgplayer"…), for the whole collection or a [binder] uid ("~": Unsorted), oldest first. */
  valuePoints(accountId: number, key: string, binder: string | null): Promise<ValuePoint[]>;
  valueDayCount(accountId: number): Promise<number>;
  /** The alert levels the nightly check last reached, per wishlist uid (the app's WishPrice.alertedLevel). */
  alertLevels(accountId: number): Promise<Map<string, number>>;
  setAlertLevels(accountId: number, levels: Map<string, number>): Promise<void>;
  /** Adds lines to the alert history, then drops lines older than a year and beyond the newest 500. */
  addAlertEvents(accountId: number, events: AlertEvent[], now: number): Promise<void>;
  /** The alert history, newest first. */
  alertEvents(accountId: number): Promise<AlertEvent[]>;
  /** A website job's last run (the nightly job's counts, for /api/health). */
  setJob(name: string, at: number, info: Record<string, unknown>): Promise<void>;
  job(name: string): Promise<{ at: number; info: Record<string, unknown> } | null>;
  /** Takes the job [name] if nobody took it in the last [staleMs] (a lock for jobs that may start twice); true if taken. */
  claimJob(name: string, at: number, staleMs: number): Promise<boolean>;
  /** The decks' win turns worked out on the website (lib/winturns.ts), by deck id. */
  winTurns(accountId: number): Promise<Map<number, StoredWinTurn>>;
  putWinTurn(accountId: number, deckId: number, win: StoredWinTurn): Promise<void>;
  /** Forgets the win turns of decks that are gone. */
  dropWinTurns(accountId: number, deckIds: number[]): Promise<void>;
  /** A precon's win turn (lib/precondeck.ts), shared by every account because the cards are the same for everyone. */
  preconWinTurn(fileName: string): Promise<StoredWinTurn | null>;
  putPreconWinTurn(fileName: string, win: StoredWinTurn): Promise<void>;
  /** The account's link for this item, if it has one. */
  share(accountId: number, kind: ShareKind, target: string): Promise<ShareLink | null>;
  /** Adds a link; if the item has one already, that one is kept and answered. */
  addShare(link: ShareLink): Promise<ShareLink>;
  shareByCode(code: string): Promise<ShareLink | null>;
  /** The account's links, newest first. */
  shares(accountId: number): Promise<ShareLink[]>;
  /** False when the account has no such link. */
  setShareOn(accountId: number, code: string, on: boolean): Promise<boolean>;
  removeShare(accountId: number, code: string): Promise<boolean>;
  /** Counts an opening of a shared page. */
  openedShare(code: string, now: number): Promise<void>;
  /** The Commander rules of these cards (lib/legality.ts LegalRule as JSON; null: Scryfall doesn't know it), by name key. */
  legalRules(keys: string[]): Promise<Map<string, { rule: string | null; at: number }>>;
  putLegalRules(rows: { key: string; rule: string | null }[], now: number): Promise<void>;
  emailSettings(accountId: number): Promise<EmailSettings | null>;
  setEmailSettings(accountId: number, s: EmailSettings | null): Promise<void>;
  /** The account whose confirmation or stop link this is. */
  emailByToken(kind: "confirm" | "stop", token: string): Promise<{ accountId: number; settings: EmailSettings } | null>;
  /** Accounts with the weekly email on and confirmed. */
  emailAccounts(): Promise<{ accountId: number; settings: EmailSettings }[]>;
  /** Saves (or replaces) a day's pile prices, then thins out the older days (pricehistory.ts daysToDrop). */
  putPriceDay(accountId: number, day: string, prices: Record<string, number>): Promise<void>;
  /** The saved days from [since] on (all when null), oldest first. */
  priceDays(accountId: number, since?: string | null): Promise<PriceDay[]>;
  /** One pile's saved prices (key: weekly.ts pileKey), oldest first (the card window's chart). */
  priceHistory(accountId: number, key: string): Promise<PricePoint[]>;
  /** The oldest and newest saved day over every account, and how many days are saved (the health check). */
  priceDayStats(): Promise<{ oldest: string | null; newest: string | null; rows: number }>;
  /** The Collection page's saved views (lib/savedviews.ts; cleaned by the caller), empty when none. */
  savedViews(accountId: number): Promise<unknown[]>;
  setSavedViews(accountId: number, views: unknown[]): Promise<void>;
  /** How many accounts have saved views (the health check; also shows the table is there). */
  savedViewAccounts(): Promise<number>;
  /** The account's two-step login (an authenticator app); null when it has none. */
  twoFactor(accountId: number): Promise<TwoFactor | null>;
  /** Saves or replaces it; null removes it. */
  setTwoFactor(accountId: number, tf: TwoFactor | null): Promise<void>;
  /** Account ids whose email (email_settings) is [address], compared without case, and confirmed. */
  accountsByEmail(address: string): Promise<number[]>;
  /** A "Forgot password?" link (its token's hash); also deletes rows older than a day. */
  addPasswordReset(tokenHash: string, accountId: number, now: number): Promise<void>;
  /** How many reset links the account got since [since]. */
  passwordResetCount(accountId: number, since: number): Promise<number>;
  /** Marks the link used if it exists, is unused and newer than [maxAgeMs]; its account id, or null. One SQL UPDATE … RETURNING. */
  usePasswordReset(tokenHash: string, now: number, maxAgeMs: number): Promise<number | null>;
}

/** What a shared link opens (the share pages, /s/<code>). */
export type ShareKind = "deck" | "game" | "binder" | "collection" | "wishlist";

/** A Claude connector key (Settings → Claude connector): its hash, when it was made, how often and when last used. */
export interface ConnectorKey {
  keyHash: string;
  createdAt: number;
  uses: number;
  lastUsed: number | null;
}

/**
 * A shared link: a page anyone with the address can open without logging in. [target] is the deck id, the game uid,
 * the binder uid ("~": Unsorted) or "" for the whole collection. Switched off links keep their code, so switching one
 * on again brings the same address back.
 */
export interface ShareLink {
  code: string;
  accountId: number;
  kind: ShareKind;
  target: string;
  on: boolean;
  createdAt: number;
  opened: number;
  lastOpened: number | null;
}

type Json = null | boolean | number | string | Json[] | { [key: string]: Json };

/** The weekly email of an account (Settings → Weekly email). [day]: 0 Monday … 6 Sunday. */
export interface EmailSettings {
  address: string;
  confirmed: boolean;
  enabled: boolean;
  day: number;
  /** The token of the confirmation link (null once confirmed). */
  confirmToken: string | null;
  /** The token of every email's "Stop these emails" link. */
  stopToken: string;
  lastSent: number | null;
  /** What last week's email saw (the decks' game changers and problems), to tell what changed. */
  state: Record<string, Json>;
}

/** One day's price of every pile the account owns: "<scryfallId>|<finish>|<condition>" → one copy in euros. */
export interface PriceDay {
  day: string;
  prices: Record<string, number>;
}

/** A deck's win turn: [key] names the decklist it belongs to; [result] is the app's JSON answer ("null": none). */
export interface StoredWinTurn {
  key: string;
  result: string;
  at: number;
}

// ---- Passwords, tokens, codes ----

const SCRYPT = { N: 16384, r: 8, p: 1, maxmem: 64 * 1024 * 1024 };

export async function hashPassword(password: string): Promise<string> {
  const salt = randomBytes(16);
  const hash = await scrypt(password.normalize("NFC"), salt, 32, SCRYPT);
  return `scrypt$${salt.toString("base64")}$${hash.toString("base64")}`;
}

export async function checkPassword(password: string, stored: string): Promise<boolean> {
  const [kind, salt, hash] = stored.split("$");
  if (kind !== "scrypt" || !salt || !hash) return false;
  const want = Buffer.from(hash, "base64");
  const got = await scrypt(password.normalize("NFC"), Buffer.from(salt, "base64"), want.length, SCRYPT);
  return got.length === want.length && timingSafeEqual(got, want);
}

/** A device's login token (shown to it once) and the hash kept in the database. */
export function newToken(): { token: string; hash: string } {
  const token = randomBytes(32).toString("base64url");
  return { token, hash: tokenHash(token) };
}

export function tokenHash(token: string): string {
  return createHash("sha256").update(token, "utf8").digest("base64url");
}

export function newId(): string {
  return randomBytes(12).toString("base64url");
}

const CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

/** "K7QD-M2XP": easy to read out and type (no 0/O or 1/I). */
export function newCode(): string {
  const pick = () => Array.from({ length: 4 }, () => CODE_LETTERS[randomInt(CODE_LETTERS.length)]).join("");
  return `${pick()}-${pick()}`;
}

/** A one-time password for a reset: three code groups. */
export function newTempPassword(): string {
  return `${newCode()}-${newCode().slice(0, 4)}`;
}

export function normalizeCode(code: string): string {
  return code.trim().toUpperCase().replace(/[^A-Z0-9]/g, "").replace(/^(.{4})(.{4})$/, "$1-$2");
}

/** User names: 3–32 letters, digits, dots, dashes or underscores; compared without case. */
export function cleanUsername(name: string): string | null {
  const n = name.trim().toLowerCase();
  return /^[a-z0-9._-]{3,32}$/.test(n) ? n : null;
}

export function passwordProblem(password: string): string | null {
  if (password.length < 10) return "The password needs at least 10 characters.";
  if (password.length > 200) return "That password is too long.";
  return null;
}

// ---- In memory ----

export function memoryStore(): AccountStore {
  const accounts: (UserAccount & { passwordHash: string; failures: number; lockedUntil: number })[] = [];
  const invites: (Invite & { createdBy: number })[] = [];
  const devices: (Device & { tokenHash: string })[] = [];
  const syncs = new Map<number, StoredSync>();
  const backups = new Map<number, Map<string, Uint8Array>>();
  const targets = new Map<number, BackupTarget>();
  const aiKeys = new Map<number, AiKey>();
  const connectors = new Map<number, ConnectorKey>();
  const limitRows = new Map<number, AiLimits>();
  const modelRows = new Map<number, Map<AiFeature, AiModelChoice>>();
  const chatRows = new Map<number, Map<string, RulesChatRow>>();
  let tags = new Map<string, string[]>();
  let tagsAt: number | null = null;
  let facts = new Map<string, CardFact>();
  let factsAt: number | null = null;
  const valueDays = new Map<number, Map<string, ValueDay>>();
  const levels = new Map<number, Map<string, number>>();
  const alerts = new Map<number, AlertEvent[]>();
  const jobs = new Map<string, { at: number; info: Record<string, unknown> }>();
  const wins = new Map<number, Map<number, StoredWinTurn>>();
  const preconWins = new Map<string, StoredWinTurn>();
  const shareList: ShareLink[] = [];
  const rules = new Map<string, { rule: string | null; at: number }>();
  const emails = new Map<number, EmailSettings>();
  const priceDays = new Map<number, Map<string, Record<string, number>>>();
  const views = new Map<number, unknown[]>();
  const twoFactors = new Map<number, TwoFactor>();
  const resets = new Map<string, { accountId: number; createdAt: number; usedAt: number | null }>();
  const copy2fa = (t: TwoFactor): TwoFactor => ({ ...t, recovery: [...t.recovery] });
  const copyEmail = (s: EmailSettings): EmailSettings => ({ ...s, state: JSON.parse(JSON.stringify(s.state)) });
  const plain = (a: UserAccount): UserAccount => ({ id: a.id, username: a.username, admin: a.admin, createdAt: a.createdAt });
  const dev = (d: Device & { tokenHash: string }): Device => ({ id: d.id, accountId: d.accountId, name: d.name, createdAt: d.createdAt, lastUsed: d.lastUsed });
  return {
    count: async () => accounts.length,
    create: async (username, passwordHash, admin, now) => {
      if (accounts.some((a) => a.username === username)) return null;
      const a = { id: accounts.length + 1, username, admin, createdAt: now, passwordHash, failures: 0, lockedUntil: 0 };
      accounts.push(a);
      return { ...a };
    },
    byName: async (username) => {
      const a = accounts.find((x) => x.username === username);
      return a ? { ...a } : null;
    },
    byId: async (id) => {
      const a = accounts.find((x) => x.id === id);
      return a ? plain(a) : null;
    },
    list: async () => accounts.map(plain),
    setPassword: async (id, hash) => {
      const a = accounts.find((x) => x.id === id);
      if (a) Object.assign(a, { passwordHash: hash, failures: 0, lockedUntil: 0 });
    },
    setFailures: async (id, failures, lockedUntil) => {
      const a = accounts.find((x) => x.id === id);
      if (a) Object.assign(a, { failures, lockedUntil });
    },
    addInvite: async (code, createdBy, now) => {
      invites.push({ code, createdBy, createdAt: now, usedBy: null, usedAt: null });
    },
    invites: async () => invites.map(({ code, createdAt, usedBy, usedAt }) => ({ code, createdAt, usedBy, usedAt })),
    useInvite: async (code, username, now) => {
      const i = invites.find((x) => x.code === code && x.usedBy === null);
      if (!i) return false;
      Object.assign(i, { usedBy: username, usedAt: now });
      return true;
    },
    addDevice: async (id, accountId, tokenHash, name, now) => {
      devices.push({ id, accountId, tokenHash, name, createdAt: now, lastUsed: now });
    },
    deviceByToken: async (hash) => {
      const d = devices.find((x) => x.tokenHash === hash);
      return d ? dev(d) : null;
    },
    device: async (id) => {
      const d = devices.find((x) => x.id === id);
      return d ? dev(d) : null;
    },
    deviceAccount: async (deviceId) => {
      const d = devices.find((x) => x.id === deviceId);
      if (!d) return null;
      const a = accounts.find((x) => x.id === d.accountId);
      return a ? { device: dev(d), account: plain(a) } : null;
    },
    devices: async (accountId) => devices.filter((d) => d.accountId === accountId).map(dev),
    touchDevice: async (id, now) => {
      const d = devices.find((x) => x.id === id);
      // Like the database: written at most every 10 minutes.
      if (d && d.lastUsed < now - 600_000) d.lastUsed = now;
    },
    removeDevice: async (id) => {
      const i = devices.findIndex((x) => x.id === id);
      if (i >= 0) devices.splice(i, 1);
    },
    removeDevices: async (accountId) => {
      for (let i = devices.length - 1; i >= 0; i--) if (devices[i].accountId === accountId) devices.splice(i, 1);
    },
    getSync: async (id) => syncs.get(id) ?? null,
    syncVersion: async (id) => syncs.get(id)?.version ?? null,
    putSync: async (id, bytes, ifVersion, now) => {
      const cur = syncs.get(id);
      if ((cur?.version ?? null) !== ifVersion) return null;
      const version = (cur?.version ?? 0) + 1;
      syncs.set(id, { bytes, version, writtenAt: now });
      return version;
    },
    backupOnce: async (id, day, bytes, keep) => {
      const m = backups.get(id) ?? new Map<string, Uint8Array>();
      backups.set(id, m);
      if (m.has(day)) return;
      m.set(day, bytes);
      const days = [...m.keys()].sort();
      for (const old of days.slice(0, Math.max(0, days.length - keep))) m.delete(old);
    },
    backups: async (id) => [...(backups.get(id)?.keys() ?? [])].sort().reverse(),
    backup: async (id, day) => backups.get(id)?.get(day) ?? null,
    backupTarget: async (id) => targets.get(id) ?? null,
    setBackupTarget: async (id, t) => {
      if (t) targets.set(id, t);
      else targets.delete(id);
    },
    connector: async (id) => {
      const k = connectors.get(id);
      return k ? { ...k } : null;
    },
    setConnector: async (id, k) => {
      if (k) connectors.set(id, { ...k });
      else connectors.delete(id);
    },
    connectorAccount: async (hash) => [...connectors.entries()].find(([, k]) => k.keyHash === hash)?.[0] ?? null,
    usedConnector: async (hash, now) => {
      for (const k of connectors.values()) if (k.keyHash === hash) Object.assign(k, { uses: k.uses + 1, lastUsed: now });
    },
    aiKey: async (id) => aiKeys.get(id) ?? null,
    setAiKey: async (id, k) => {
      if (k) aiKeys.set(id, k);
      else aiKeys.delete(id);
    },
    aiLimits: async (id) => {
      const l = limitRows.get(id);
      return l ? { ...l } : null;
    },
    setAiLimits: async (id, l) => void limitRows.set(id, { ...l }),
    aiModels: async (id) => Object.fromEntries([...(modelRows.get(id) ?? [])].map(([feature, choice]) => [feature, { ...choice }])),
    setAiModel: async (id, feature, choice, _now) => {
      const saved = modelRows.get(id) ?? new Map<AiFeature, AiModelChoice>();
      if (choice) saved.set(feature, { ...choice });
      else saved.delete(feature);
      // Nothing is kept for a feature that has no model of its own.
      if (saved.size > 0) modelRows.set(id, saved);
      else modelRows.delete(id);
    },
    rulesChatList: async (id) =>
      [...(chatRows.get(id)?.values() ?? [])].sort((a, b) => b.updated - a.updated).map((r) => ({ ...r, messages: "[]" })),
    rulesChat: async (id, chatId) => {
      const r = chatRows.get(id)?.get(chatId);
      return r ? { ...r } : null;
    },
    saveRulesChat: async (id, chat, keep) => {
      const rows = chatRows.get(id) ?? new Map<string, RulesChatRow>();
      const old = rows.get(chat.id);
      if (!old || old.updated <= chat.updated) rows.set(chat.id, { ...chat });
      const kept = [...rows.values()].sort((a, b) => b.updated - a.updated).slice(0, keep);
      chatRows.set(id, new Map(kept.map((r) => [r.id, r])));
    },
    deleteRulesChat: async (id, chatId) => void chatRows.get(id)?.delete(chatId),
    withBackupTargets: async () => [...targets.entries()].map(([accountId, target]) => ({ accountId, target })),
    tagCategories: async (keys) => new Map(keys.flatMap((k) => (tags.has(k) ? [[k, [...tags.get(k)!]] as [string, string[]]] : []))),
    replaceTagCategories: async (rows, now) => {
      tags = new Map(rows.map((r) => [r.key, [...r.categories]]));
      tagsAt = now;
    },
    tagCategoryStats: async () => ({ cards: tags.size, updatedAt: tags.size ? tagsAt : null }),
    cardFacts: async (keys) => new Map(keys.flatMap((k) => (facts.has(k) ? [[k, { ...facts.get(k)!, tags: [...facts.get(k)!.tags] }] as [string, CardFact]] : []))),
    replaceCardFacts: async (rows, now) => {
      facts = new Map(rows.map((r) => [r.key, { ...r.fact, tags: [...r.fact.tags] }]));
      factsAt = now;
    },
    cardFactStats: async () => ({ cards: facts.size, updatedAt: facts.size ? factsAt : null }),
    putValueDays: async (id, days, replace) => {
      const m = valueDays.get(id) ?? new Map<string, ValueDay>();
      valueDays.set(id, m);
      for (const d of days) if (replace || !m.has(d.day)) m.set(d.day, { day: d.day, cards: d.cards, values: { ...d.values } });
    },
    valuePoints: async (id, key, binder) =>
      [...(valueDays.get(id)?.values() ?? [])]
        .sort((a, b) => a.day.localeCompare(b.day))
        .flatMap((d) => {
          const v = d.values[binder === null ? key : `b:${binder}:${key}`];
          if (v === undefined) return [];
          return [{ day: d.day, value: v, cards: binder === null ? d.cards : (d.values[`b:${binder}:cards`] ?? 0) }];
        }),
    valueDayCount: async (id) => valueDays.get(id)?.size ?? 0,
    alertLevels: async (id) => new Map(levels.get(id) ?? []),
    setAlertLevels: async (id, l) => void levels.set(id, new Map(l)),
    addAlertEvents: async (id, events, now) => {
      const all = [...events, ...(alerts.get(id) ?? [])].filter((e) => now - e.at <= ALERT_KEEP_MS).sort((a, b) => b.at - a.at);
      alerts.set(id, all.slice(0, ALERT_MAX_LINES));
    },
    alertEvents: async (id) => [...(alerts.get(id) ?? [])],
    setJob: async (name, at, info) => void jobs.set(name, { at, info }),
    job: async (name) => jobs.get(name) ?? null,
    claimJob: async (name, at, staleMs) => {
      const j = jobs.get(name);
      if (j && j.at > at - staleMs) return false;
      jobs.set(name, { at, info: {} });
      return true;
    },
    winTurns: async (id) => new Map(wins.get(id) ?? []),
    putWinTurn: async (id, deckId, w) => {
      if (!wins.has(id)) wins.set(id, new Map());
      wins.get(id)!.set(deckId, { ...w });
    },
    dropWinTurns: async (id, deckIds) => deckIds.forEach((d) => wins.get(id)?.delete(d)),
    preconWinTurn: async (fileName) => {
      const w = preconWins.get(fileName);
      return w ? { ...w } : null;
    },
    putPreconWinTurn: async (fileName, w) => void preconWins.set(fileName, { ...w }),
    share: async (id, kind, target) => {
      const l = shareList.find((x) => x.accountId === id && x.kind === kind && x.target === target);
      return l ? { ...l } : null;
    },
    addShare: async (link) => {
      const had = shareList.find((x) => x.accountId === link.accountId && x.kind === link.kind && x.target === link.target);
      if (had) return { ...had };
      shareList.push({ ...link });
      return { ...link };
    },
    shareByCode: async (code) => {
      const l = shareList.find((x) => x.code === code);
      return l ? { ...l } : null;
    },
    shares: async (id) => shareList.filter((x) => x.accountId === id).sort((a, b) => b.createdAt - a.createdAt).map((x) => ({ ...x })),
    setShareOn: async (id, code, on) => {
      const l = shareList.find((x) => x.accountId === id && x.code === code);
      if (l) l.on = on;
      return !!l;
    },
    removeShare: async (id, code) => {
      const i = shareList.findIndex((x) => x.accountId === id && x.code === code);
      if (i >= 0) shareList.splice(i, 1);
      return i >= 0;
    },
    openedShare: async (code, now) => {
      const l = shareList.find((x) => x.code === code);
      if (l) Object.assign(l, { opened: l.opened + 1, lastOpened: now });
    },
    legalRules: async (keys) => new Map(keys.flatMap((k) => (rules.has(k) ? [[k, { ...rules.get(k)! }] as [string, { rule: string | null; at: number }]] : []))),
    putLegalRules: async (rows, now) => rows.forEach((r) => rules.set(r.key, { rule: r.rule, at: now })),
    emailSettings: async (id) => (emails.has(id) ? copyEmail(emails.get(id)!) : null),
    setEmailSettings: async (id, s) => void (s ? emails.set(id, copyEmail(s)) : emails.delete(id)),
    emailByToken: async (kind, token) => {
      for (const [accountId, s] of emails) if (token && (kind === "confirm" ? s.confirmToken : s.stopToken) === token) return { accountId, settings: copyEmail(s) };
      return null;
    },
    emailAccounts: async () => [...emails.entries()].filter(([, s]) => s.enabled && s.confirmed).map(([accountId, s]) => ({ accountId, settings: copyEmail(s) })),
    putPriceDay: async (id, day, prices) => {
      const m = priceDays.get(id) ?? new Map<string, Record<string, number>>();
      priceDays.set(id, m);
      m.set(day, { ...prices });
      for (const old of daysToDrop([...m.keys()], day)) m.delete(old);
    },
    priceDays: async (id, since) =>
      [...(priceDays.get(id)?.entries() ?? [])]
        .filter(([day]) => !since || day >= since)
        .sort((a, b) => a[0].localeCompare(b[0]))
        .map(([day, prices]) => ({ day, prices: { ...prices } })),
    priceHistory: async (id, key) =>
      [...(priceDays.get(id)?.entries() ?? [])]
        .filter(([, p]) => p[key] != null)
        .sort((a, b) => a[0].localeCompare(b[0]))
        .map(([day, p]) => ({ day, eur: p[key] })),
    savedViews: async (id) => JSON.parse(JSON.stringify(views.get(id) ?? [])),
    setSavedViews: async (id, v) => void (v.length ? views.set(id, JSON.parse(JSON.stringify(v))) : views.delete(id)),
    savedViewAccounts: async () => views.size,
    twoFactor: async (id) => {
      const t = twoFactors.get(id);
      return t ? copy2fa(t) : null;
    },
    setTwoFactor: async (id, tf) => {
      if (tf) twoFactors.set(id, copy2fa(tf));
      else twoFactors.delete(id);
    },
    accountsByEmail: async (address) => {
      const want = address.trim().toLowerCase();
      if (!want) return [];
      return [...emails.entries()].filter(([, s]) => s.confirmed && s.address.trim().toLowerCase() === want).map(([accountId]) => accountId);
    },
    addPasswordReset: async (hash, accountId, now) => {
      for (const [k, r] of resets) if (r.createdAt < now - 86_400_000) resets.delete(k);
      resets.set(hash, { accountId, createdAt: now, usedAt: null });
    },
    passwordResetCount: async (id, since) => [...resets.values()].filter((r) => r.accountId === id && r.createdAt >= since).length,
    usePasswordReset: async (hash, now, maxAgeMs) => {
      const r = resets.get(hash);
      if (!r || r.usedAt !== null || r.createdAt < now - maxAgeMs) return null;
      r.usedAt = now;
      return r.accountId;
    },
    priceDayStats: async () => {
      const days = [...priceDays.values()].flatMap((m) => [...m.keys()]).sort();
      return { oldest: days[0] ?? null, newest: days[days.length - 1] ?? null, rows: days.length };
    },
  };
}

// ---- Postgres (Neon) ----

const SCHEMA = [
  `CREATE TABLE IF NOT EXISTS accounts (
     id SERIAL PRIMARY KEY,
     username TEXT NOT NULL UNIQUE,
     password_hash TEXT NOT NULL,
     admin BOOLEAN NOT NULL DEFAULT FALSE,
     failures INTEGER NOT NULL DEFAULT 0,
     locked_until BIGINT NOT NULL DEFAULT 0,
     created_at BIGINT NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS invites (
     code TEXT PRIMARY KEY,
     created_by INTEGER NOT NULL REFERENCES accounts(id),
     created_at BIGINT NOT NULL,
     used_by TEXT,
     used_at BIGINT)`,
  `CREATE TABLE IF NOT EXISTS devices (
     id TEXT PRIMARY KEY,
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     token_hash TEXT NOT NULL UNIQUE,
     name TEXT NOT NULL,
     created_at BIGINT NOT NULL,
     last_used BIGINT NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS sync_files (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     body TEXT NOT NULL,
     version BIGINT NOT NULL,
     written_at BIGINT NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS backups (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     day TEXT NOT NULL,
     body TEXT NOT NULL,
     PRIMARY KEY (account_id, day))`,
  `CREATE TABLE IF NOT EXISTS backup_targets (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     target JSONB NOT NULL)`,
  // card_categories held Archidekt's answers for a few hours on 2026-11-06; replaced by card_tags (Scryfall only).
  `DROP TABLE IF EXISTS card_categories`,
  `CREATE TABLE IF NOT EXISTS card_tags (
     name_key TEXT PRIMARY KEY,
     categories TEXT NOT NULL,
     updated_at BIGINT NOT NULL)`,
  // 2026-11-23: card facts by name (Tagger tags, Game Changers, EDHREC salt) for the website's deck rating (lib/cardfacts.ts).
  `CREATE TABLE IF NOT EXISTS card_facts (
     name_key TEXT PRIMARY KEY,
     tags TEXT NOT NULL,
     game_changer BOOLEAN NOT NULL,
     salt REAL,
     updated_at BIGINT NOT NULL)`,
  // Step D (2026-11-06): the value over time, price alerts reached at night, and the website jobs' last runs.
  `CREATE TABLE IF NOT EXISTS value_history (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     day TEXT NOT NULL,
     cards INTEGER NOT NULL,
     vals JSONB NOT NULL,
     PRIMARY KEY (account_id, day))`,
  `CREATE TABLE IF NOT EXISTS alert_levels (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     wish_uid TEXT NOT NULL,
     level DOUBLE PRECISION NOT NULL,
     PRIMARY KEY (account_id, wish_uid))`,
  `CREATE TABLE IF NOT EXISTS alert_events (
     id BIGSERIAL PRIMARY KEY,
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     at BIGINT NOT NULL,
     event JSONB NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS jobs (
     name TEXT PRIMARY KEY,
     at BIGINT NOT NULL,
     info JSONB NOT NULL)`,
  // 2026-11-07: decks' win turns, worked out on the website without opening the deck.
  `CREATE TABLE IF NOT EXISTS win_turns (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     deck_id BIGINT NOT NULL,
     list_key TEXT NOT NULL,
     result TEXT NOT NULL,
     at BIGINT NOT NULL,
     PRIMARY KEY (account_id, deck_id))`,
  // 2026-11-17: each precon's win turn, worked out on its deck page (the cards are the same for every account).
  `CREATE TABLE IF NOT EXISTS precon_win_turns (
     file_name TEXT PRIMARY KEY,
     list_key TEXT NOT NULL,
     result TEXT NOT NULL,
     at BIGINT NOT NULL)`,
  // 2026-11-12: shared links, the cards' Commander rules, the weekly email and the daily card prices behind it.
  `CREATE TABLE IF NOT EXISTS share_links (
     code TEXT PRIMARY KEY,
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     kind TEXT NOT NULL,
     target TEXT NOT NULL,
     is_on BOOLEAN NOT NULL,
     created_at BIGINT NOT NULL,
     opened INTEGER NOT NULL DEFAULT 0,
     last_opened BIGINT,
     UNIQUE (account_id, kind, target))`,
  `CREATE TABLE IF NOT EXISTS legal_rules (
     name_key TEXT PRIMARY KEY,
     rule TEXT,
     at BIGINT NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS email_settings (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     settings JSONB NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS saved_views (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     views JSONB NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS card_price_days (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     day TEXT NOT NULL,
     prices JSONB NOT NULL,
     PRIMARY KEY (account_id, day))`,
  // 2026-12-05: each account's Claude connector key (lib/connector.ts), only its SHA-256.
  `CREATE TABLE IF NOT EXISTS connector_keys (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     key_hash TEXT NOT NULL UNIQUE,
     created_at BIGINT NOT NULL,
     uses INTEGER NOT NULL DEFAULT 0,
     last_used BIGINT)`,
  // 2026-11-18: each account's own AI key (sealed with SESSION_SECRET), for the AI deck primers.
  `CREATE TABLE IF NOT EXISTS ai_keys (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     provider TEXT NOT NULL,
     sealed_key TEXT NOT NULL,
     saved_at BIGINT NOT NULL)`,
  // 2026-12-01: how many AI requests each account allows itself per feature and day (lib/ailimits.ts).
  `CREATE TABLE IF NOT EXISTS ai_limits (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     primer INTEGER NOT NULL,
     rules INTEGER NOT NULL,
     upgrades INTEGER NOT NULL,
     saved_at BIGINT NOT NULL)`,
  // 2026-12-02: the default AI model each feature writes with, per account (lib/aimodels.ts, Settings → AI key).
  `CREATE TABLE IF NOT EXISTS ai_models (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     feature TEXT NOT NULL,
     provider TEXT NOT NULL,
     model TEXT NOT NULL,
     saved_at BIGINT NOT NULL,
     PRIMARY KEY (account_id, feature))`,
  // 2026-12-02: the kept rules chats an account shares between its phones and the website (lib/ruleschatsync.ts), at
  // most 50 per account; cards and messages as JSON.
  `CREATE TABLE IF NOT EXISTS rules_chats (
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     id TEXT NOT NULL,
     created BIGINT NOT NULL,
     updated BIGINT NOT NULL,
     cards TEXT NOT NULL,
     messages TEXT NOT NULL,
     PRIMARY KEY (account_id, id))`,
  // 2026-11-22: optional two-step login (an authenticator app; the secret sealed with SESSION_SECRET) and the
  // "Forgot password?" links (one use, an hour).
  `CREATE TABLE IF NOT EXISTS two_factor (
     account_id INTEGER PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
     data JSONB NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS password_resets (
     token_hash TEXT PRIMARY KEY,
     account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
     created_at BIGINT NOT NULL,
     used_at BIGINT)`,
  // 2026-12-17 (app 1.136): the thinking level each feature last asked for beside its model (lib/aimodels.ts); empty
  // in older rows, which then think at the feature's own default.
  `ALTER TABLE ai_models ADD COLUMN IF NOT EXISTS effort TEXT`,
];

export type Row = Record<string, unknown>;
const num = (v: unknown) => Number(v);
const b64 = (bytes: Uint8Array) => Buffer.from(bytes).toString("base64");
const unb64 = (s: unknown) => new Uint8Array(Buffer.from(String(s), "base64"));

export function postgresStore(url: string): AccountStore {
  const sql = neon(url);
  return sqlStore(async (text, params) => (await sql.query(text, params)) as Row[]);
}

/** The store on any Postgres: [run] sends one query with $1… parameters (Neon on Vercel, PGlite in the tests). */
export function sqlStore(run: (text: string, params: unknown[]) => Promise<Row[]>): AccountStore {
  let ready: Promise<void> | null = null;
  const q = async (text: string, params: unknown[] = []): Promise<Row[]> => {
    ready ??= (async () => {
      for (const s of SCHEMA) await run(s, []);
    })().catch((e) => {
      ready = null;
      throw e;
    });
    await ready;
    return run(text, params);
  };
  // This instance's copies of what is read often but changes rarely, so the same bytes aren't sent out of the database
  // again and again (Neon's free plan allows 5 GB out a month; it ran out on 2026-11-28, mostly from phones fetching
  // the whole sync file every few seconds). The account's copies are checked against a small query first; the shared
  // card tables (rebuilt nightly) are kept for an hour.
  const syncCopies = new Map<number, StoredSync>();
  const winCopies = new Map<number, Map<number, StoredWinTurn>>();
  let tagCopies = { at: 0, map: new Map<string, string[] | null>() };
  let factCopies = { at: 0, map: new Map<string, CardFact | null>() };
  const SHARED_MS = 60 * 60_000;
  /** The shared copies for [keys]: fetches only the keys this instance hasn't looked up in the last hour. */
  const shared = async <T>(
    copies: { at: number; map: Map<string, T | null> },
    keys: string[],
    fetch: (missing: string[]) => Promise<[string, T][]>,
  ): Promise<Map<string, T>> => {
    const missing = [...new Set(keys)].filter((k) => !copies.map.has(k));
    if (missing.length) {
      const found = await fetch(missing);
      for (const k of missing) copies.map.set(k, null);
      for (const [k, v] of found) copies.map.set(k, v);
    }
    return new Map(keys.flatMap((k) => {
      const v = copies.map.get(k);
      return v === null || v === undefined ? [] : [[k, v] as [string, T]];
    }));
  };
  const freshTags = () => (Date.now() - tagCopies.at > SHARED_MS ? (tagCopies = { at: Date.now(), map: new Map() }) : tagCopies);
  const freshFacts = () => (Date.now() - factCopies.at > SHARED_MS ? (factCopies = { at: Date.now(), map: new Map() }) : factCopies);
  const acc = (r: Row): UserAccount => ({ id: num(r.id), username: String(r.username), admin: Boolean(r.admin), createdAt: num(r.created_at) });
  const dev = (r: Row): Device => ({ id: String(r.id), accountId: num(r.account_id), name: String(r.name), createdAt: num(r.created_at), lastUsed: num(r.last_used) });
  return {
    count: async () => num((await q("SELECT COUNT(*) AS n FROM accounts"))[0].n),
    create: async (username, hash, admin, now) => {
      const r = await q("INSERT INTO accounts (username, password_hash, admin, created_at) VALUES ($1, $2, $3, $4) ON CONFLICT (username) DO NOTHING RETURNING *", [username, hash, admin, now]);
      return r[0] ? acc(r[0]) : null;
    },
    byName: async (username) => {
      const r = (await q("SELECT * FROM accounts WHERE username = $1", [username]))[0];
      return r ? { ...acc(r), passwordHash: String(r.password_hash), failures: num(r.failures), lockedUntil: num(r.locked_until) } : null;
    },
    byId: async (id) => {
      const r = (await q("SELECT * FROM accounts WHERE id = $1", [id]))[0];
      return r ? acc(r) : null;
    },
    list: async () => (await q("SELECT * FROM accounts ORDER BY id")).map(acc),
    setPassword: async (id, hash) => void (await q("UPDATE accounts SET password_hash = $2, failures = 0, locked_until = 0 WHERE id = $1", [id, hash])),
    setFailures: async (id, failures, lockedUntil) => void (await q("UPDATE accounts SET failures = $2, locked_until = $3 WHERE id = $1", [id, failures, lockedUntil])),
    addInvite: async (code, createdBy, now) => void (await q("INSERT INTO invites (code, created_by, created_at) VALUES ($1, $2, $3)", [code, createdBy, now])),
    invites: async () =>
      (await q("SELECT * FROM invites ORDER BY created_at DESC")).map((r) => ({
        code: String(r.code),
        createdAt: num(r.created_at),
        usedBy: r.used_by === null ? null : String(r.used_by),
        usedAt: r.used_at === null ? null : num(r.used_at),
      })),
    useInvite: async (code, username, now) => (await q("UPDATE invites SET used_by = $2, used_at = $3 WHERE code = $1 AND used_by IS NULL RETURNING code", [code, username, now])).length === 1,
    addDevice: async (id, accountId, hash, name, now) =>
      void (await q("INSERT INTO devices (id, account_id, token_hash, name, created_at, last_used) VALUES ($1, $2, $3, $4, $5, $5)", [id, accountId, hash, name, now])),
    deviceByToken: async (hash) => {
      const r = (await q("SELECT * FROM devices WHERE token_hash = $1", [hash]))[0];
      return r ? dev(r) : null;
    },
    device: async (id) => {
      const r = (await q("SELECT * FROM devices WHERE id = $1", [id]))[0];
      return r ? dev(r) : null;
    },
    deviceAccount: async (deviceId) => {
      const r = (
        await q(
          `SELECT d.id AS d_id, d.account_id, d.name, d.created_at AS d_created_at, d.last_used,
                  a.id AS a_id, a.username, a.admin, a.created_at AS a_created_at
           FROM devices d JOIN accounts a ON a.id = d.account_id WHERE d.id = $1`,
          [deviceId],
        )
      )[0];
      if (!r) return null;
      const device: Device = {
        id: String(r.d_id),
        accountId: num(r.account_id),
        name: String(r.name),
        createdAt: num(r.d_created_at),
        lastUsed: num(r.last_used),
      };
      const account: UserAccount = { id: num(r.a_id), username: String(r.username), admin: Boolean(r.admin), createdAt: num(r.a_created_at) };
      return { device, account };
    },
    devices: async (accountId) => (await q("SELECT * FROM devices WHERE account_id = $1 ORDER BY last_used DESC", [accountId])).map(dev),
    touchDevice: async (id, now) => void (await q("UPDATE devices SET last_used = $2::bigint WHERE id = $1 AND last_used < $2::bigint - 600000", [id, now])),
    removeDevice: async (id) => void (await q("DELETE FROM devices WHERE id = $1", [id])),
    removeDevices: async (accountId) => void (await q("DELETE FROM devices WHERE account_id = $1", [accountId])),
    getSync: async (id) => {
      const head = (await q("SELECT version, written_at FROM sync_files WHERE account_id = $1", [id]))[0];
      if (!head) {
        syncCopies.delete(id);
        return null;
      }
      const copy = syncCopies.get(id);
      if (copy && copy.version === num(head.version) && copy.writtenAt === num(head.written_at)) return copy;
      const r = (await q("SELECT body, version, written_at FROM sync_files WHERE account_id = $1", [id]))[0];
      if (!r) return null;
      const got = { bytes: unb64(r.body), version: num(r.version), writtenAt: num(r.written_at) };
      syncCopies.set(id, got);
      return got;
    },
    syncVersion: async (id) => {
      const r = (await q("SELECT version FROM sync_files WHERE account_id = $1", [id]))[0];
      return r ? num(r.version) : null;
    },
    putSync: async (id, bytes, ifVersion, now) => {
      const r =
        ifVersion === null
          ? await q("INSERT INTO sync_files (account_id, body, version, written_at) VALUES ($1, $2, 1, $3) ON CONFLICT (account_id) DO NOTHING RETURNING version", [id, b64(bytes), now])
          : await q("UPDATE sync_files SET body = $2, version = version + 1, written_at = $4 WHERE account_id = $1 AND version = $3 RETURNING version", [id, b64(bytes), ifVersion, now]);
      if (!r[0]) return null;
      const version = num(r[0].version);
      syncCopies.set(id, { bytes, version, writtenAt: now });
      return version;
    },
    backupOnce: async (id, day, bytes, keep) => {
      await q("INSERT INTO backups (account_id, day, body) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING", [id, day, b64(bytes)]);
      await q("DELETE FROM backups WHERE account_id = $1 AND day NOT IN (SELECT day FROM backups WHERE account_id = $1 ORDER BY day DESC LIMIT $2)", [id, keep]);
    },
    backups: async (id) => (await q("SELECT day FROM backups WHERE account_id = $1 ORDER BY day DESC", [id])).map((r) => String(r.day)),
    backup: async (id, day) => {
      const r = (await q("SELECT body FROM backups WHERE account_id = $1 AND day = $2", [id, day]))[0];
      return r ? unb64(r.body) : null;
    },
    backupTarget: async (id) => {
      const r = (await q("SELECT target FROM backup_targets WHERE account_id = $1", [id]))[0];
      return r ? (r.target as BackupTarget) : null;
    },
    setBackupTarget: async (id, t) =>
      void (t
        ? await q("INSERT INTO backup_targets (account_id, target) VALUES ($1, $2) ON CONFLICT (account_id) DO UPDATE SET target = EXCLUDED.target", [id, JSON.stringify(t)])
        : await q("DELETE FROM backup_targets WHERE account_id = $1", [id])),
    withBackupTargets: async () => (await q("SELECT account_id, target FROM backup_targets")).map((r) => ({ accountId: num(r.account_id), target: r.target as BackupTarget })),
    connector: async (id) => {
      const r = (await q("SELECT * FROM connector_keys WHERE account_id = $1", [id]))[0];
      return r ? { keyHash: String(r.key_hash), createdAt: num(r.created_at), uses: num(r.uses), lastUsed: r.last_used == null ? null : num(r.last_used) } : null;
    },
    setConnector: async (id, k) =>
      void (k
        ? await q(
            `INSERT INTO connector_keys (account_id, key_hash, created_at, uses, last_used) VALUES ($1, $2, $3, $4, $5)
             ON CONFLICT (account_id) DO UPDATE SET key_hash = EXCLUDED.key_hash, created_at = EXCLUDED.created_at, uses = EXCLUDED.uses, last_used = EXCLUDED.last_used`,
            [id, k.keyHash, k.createdAt, k.uses, k.lastUsed],
          )
        : await q("DELETE FROM connector_keys WHERE account_id = $1", [id])),
    connectorAccount: async (hash) => {
      const r = (await q("SELECT account_id FROM connector_keys WHERE key_hash = $1", [hash]))[0];
      return r ? num(r.account_id) : null;
    },
    usedConnector: async (hash, now) => void (await q("UPDATE connector_keys SET uses = uses + 1, last_used = $2 WHERE key_hash = $1", [hash, now])),
    aiKey: async (id) => {
      const r = (await q("SELECT * FROM ai_keys WHERE account_id = $1", [id]))[0];
      return r ? { provider: String(r.provider), sealedKey: String(r.sealed_key), savedAt: num(r.saved_at) } : null;
    },
    setAiKey: async (id, k) =>
      void (k
        ? await q(
            `INSERT INTO ai_keys (account_id, provider, sealed_key, saved_at) VALUES ($1, $2, $3, $4)
             ON CONFLICT (account_id) DO UPDATE SET provider = EXCLUDED.provider, sealed_key = EXCLUDED.sealed_key, saved_at = EXCLUDED.saved_at`,
            [id, k.provider, k.sealedKey, k.savedAt],
          )
        : await q("DELETE FROM ai_keys WHERE account_id = $1", [id])),
    aiLimits: async (id) => {
      const r = (await q("SELECT primer, rules, upgrades FROM ai_limits WHERE account_id = $1", [id]))[0];
      return r ? { primer: num(r.primer), rules: num(r.rules), upgrades: num(r.upgrades) } : null;
    },
    setAiLimits: async (id, l) =>
      void (await q(
        `INSERT INTO ai_limits (account_id, primer, rules, upgrades, saved_at) VALUES ($1, $2, $3, $4, $5)
         ON CONFLICT (account_id) DO UPDATE SET primer = EXCLUDED.primer, rules = EXCLUDED.rules, upgrades = EXCLUDED.upgrades, saved_at = EXCLUDED.saved_at`,
        [id, l.primer, l.rules, l.upgrades, Date.now()],
      )),
    aiModels: async (id) => {
      const out: Partial<Record<AiFeature, AiModelChoice>> = {};
      // A row of a service or a feature this website no longer knows is left out: nothing can write with it.
      for (const r of await q("SELECT feature, provider, model, effort FROM ai_models WHERE account_id = $1", [id])) {
        if (!isAiFeature(r.feature) || !isAiProvider(r.provider)) continue;
        const effort = effortOf(r.effort);
        out[r.feature] = { provider: r.provider, model: String(r.model), ...(effort ? { effort } : {}) };
      }
      return out;
    },
    setAiModel: async (id, feature, choice, now) =>
      void (choice
        ? await q(
            `INSERT INTO ai_models (account_id, feature, provider, model, effort, saved_at) VALUES ($1, $2, $3, $4, $5, $6)
             ON CONFLICT (account_id, feature) DO UPDATE SET provider = EXCLUDED.provider, model = EXCLUDED.model, effort = EXCLUDED.effort, saved_at = EXCLUDED.saved_at`,
            [id, feature, choice.provider, choice.model, choice.effort ?? null, now],
          )
        : await q("DELETE FROM ai_models WHERE account_id = $1 AND feature = $2", [id, feature])),
    rulesChatList: async (id) =>
      (await q("SELECT id, created, updated, cards FROM rules_chats WHERE account_id = $1 ORDER BY updated DESC", [id])).map((r) => ({
        id: String(r.id),
        created: Number(r.created),
        updated: Number(r.updated),
        cards: String(r.cards),
        messages: "[]",
      })),
    rulesChat: async (id, chatId) => {
      const [r] = await q("SELECT id, created, updated, cards, messages FROM rules_chats WHERE account_id = $1 AND id = $2", [id, chatId]);
      return r ? { id: String(r.id), created: Number(r.created), updated: Number(r.updated), cards: String(r.cards), messages: String(r.messages) } : null;
    },
    saveRulesChat: async (id, chat, keep) => {
      // A copy older than the one kept (a phone that was offline, or a first move) leaves the newer one as it is.
      await q(
        `INSERT INTO rules_chats (account_id, id, created, updated, cards, messages) VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (account_id, id) DO UPDATE SET created = EXCLUDED.created, updated = EXCLUDED.updated, cards = EXCLUDED.cards,
           messages = EXCLUDED.messages WHERE rules_chats.updated <= EXCLUDED.updated`,
        [id, chat.id, chat.created, chat.updated, chat.cards, chat.messages],
      );
      await q(
        `DELETE FROM rules_chats WHERE account_id = $1 AND id NOT IN
           (SELECT id FROM rules_chats WHERE account_id = $1 ORDER BY updated DESC, id LIMIT $2)`,
        [id, keep],
      );
    },
    deleteRulesChat: async (id, chatId) => void (await q("DELETE FROM rules_chats WHERE account_id = $1 AND id = $2", [id, chatId])),
    tagCategories: async (keys) => {
      const found = await shared(freshTags(), keys, async (missing) =>
        (await q("SELECT name_key, categories FROM card_tags WHERE name_key = ANY($1::text[])", [missing])).map(
          (r) => [String(r.name_key), String(r.categories).split("\n").filter(Boolean)] as [string, string[]],
        ),
      );
      return new Map([...found].map(([k, v]) => [k, [...v]]));
    },
    replaceTagCategories: async (rows, now) => {
      tagCopies = { at: 0, map: new Map() };
      for (let i = 0; i < rows.length; i += 2000) {
        const part = rows.slice(i, i + 2000);
        await q(
          `INSERT INTO card_tags (name_key, categories, updated_at)
           SELECT k, c, $3::bigint FROM unnest($1::text[], $2::text[]) AS t(k, c)
           ON CONFLICT (name_key) DO UPDATE SET categories = EXCLUDED.categories, updated_at = EXCLUDED.updated_at`,
          [part.map((r) => r.key), part.map((r) => r.categories.join("\n")), now],
        );
      }
      await q("DELETE FROM card_tags WHERE updated_at < $1::bigint", [now]);
    },
    tagCategoryStats: async () => {
      const r = (await q("SELECT COUNT(*) AS n, MAX(updated_at) AS at FROM card_tags"))[0];
      return { cards: num(r.n), updatedAt: r.at === null ? null : num(r.at) };
    },
    cardFacts: async (keys) => {
      const found = await shared(freshFacts(), keys, async (missing) =>
        (await q("SELECT name_key, tags, game_changer, salt FROM card_facts WHERE name_key = ANY($1::text[])", [missing])).map(
          (r) =>
            [
              String(r.name_key),
              {
                tags: String(r.tags).split(",").filter(Boolean),
                gameChanger: Boolean(r.game_changer),
                salt: r.salt === null || r.salt === undefined ? null : num(r.salt),
              } as CardFact,
            ] as [string, CardFact],
        ),
      );
      return new Map([...found].map(([k, v]) => [k, { ...v, tags: [...v.tags] }]));
    },
    // One statement for the whole table, so it is replaced in one go (no reader sees half a rebuild). The old rows
    // are deleted by a data-modifying CTE, and the insert must read that CTE's result (the WHERE below) for Postgres
    // to run it first: a CTE nothing reads may run after the insert, and then a row of the same name clashes.
    replaceCardFacts: async (rows, now) => {
      factCopies = { at: 0, map: new Map() };
      await q(
        `WITH gone AS (DELETE FROM card_facts RETURNING name_key)
         INSERT INTO card_facts (name_key, tags, game_changer, salt, updated_at)
         SELECT k, t, g, s, $5::bigint
         FROM unnest($1::text[], $2::text[], $3::boolean[], $4::float8[]) AS u(k, t, g, s)
         WHERE (SELECT COUNT(*) FROM gone) >= 0`,
        [
          rows.map((r) => r.key),
          rows.map((r) => r.fact.tags.join(",")),
          rows.map((r) => r.fact.gameChanger),
          rows.map((r) => r.fact.salt),
          now,
        ],
      );
    },
    cardFactStats: async () => {
      const r = (await q("SELECT COUNT(*) AS n, MAX(updated_at) AS at FROM card_facts"))[0];
      return { cards: num(r.n), updatedAt: r.at === null ? null : num(r.at) };
    },
    putValueDays: async (id, days, replace) => {
      for (let i = 0; i < days.length; i += 500) {
        const part = days.slice(i, i + 500);
        await q(
          `INSERT INTO value_history (account_id, day, cards, vals)
           SELECT $1::int, d, c, v::jsonb FROM unnest($2::text[], $3::int[], $4::text[]) AS t(d, c, v)
           ON CONFLICT (account_id, day) DO ${replace ? "UPDATE SET cards = EXCLUDED.cards, vals = EXCLUDED.vals" : "NOTHING"}`,
          [id, part.map((d) => d.day), part.map((d) => Math.round(d.cards)), part.map((d) => JSON.stringify(d.values))],
        );
      }
    },
    valuePoints: async (id, key, binder) => {
      const k = binder === null ? key : `b:${binder}:${key}`;
      const rows = await q(
        `SELECT day, cards, (vals->>$2)::float8 AS v, (vals->>$3)::float8 AS c FROM value_history
         WHERE account_id = $1 AND vals->>$2 IS NOT NULL ORDER BY day`,
        [id, k, binder === null ? "-" : `b:${binder}:cards`],
      );
      return rows.map((r) => ({ day: String(r.day), value: num(r.v), cards: binder === null ? num(r.cards) : r.c === null ? 0 : num(r.c) }));
    },
    valueDayCount: async (id) => num((await q("SELECT COUNT(*) AS n FROM value_history WHERE account_id = $1", [id]))[0].n),
    alertLevels: async (id) => new Map((await q("SELECT wish_uid, level FROM alert_levels WHERE account_id = $1", [id])).map((r) => [String(r.wish_uid), num(r.level)])),
    setAlertLevels: async (id, l) => {
      await q("DELETE FROM alert_levels WHERE account_id = $1", [id]);
      if (l.size)
        await q("INSERT INTO alert_levels (account_id, wish_uid, level) SELECT $1::int, u, v FROM unnest($2::text[], $3::float8[]) AS t(u, v)", [id, [...l.keys()], [...l.values()]]);
    },
    addAlertEvents: async (id, events, now) => {
      if (events.length)
        await q("INSERT INTO alert_events (account_id, at, event) SELECT $1::int, a, e::jsonb FROM unnest($2::bigint[], $3::text[]) AS t(a, e)", [
          id,
          events.map((e) => e.at),
          events.map((e) => JSON.stringify(e)),
        ]);
      await q(
        `DELETE FROM alert_events WHERE account_id = $1 AND (at < $2::bigint
           OR id NOT IN (SELECT id FROM alert_events WHERE account_id = $1 ORDER BY at DESC, id DESC LIMIT $3))`,
        [id, now - ALERT_KEEP_MS, ALERT_MAX_LINES],
      );
    },
    alertEvents: async (id) => (await q("SELECT event FROM alert_events WHERE account_id = $1 ORDER BY at DESC, id DESC", [id])).map((r) => r.event as AlertEvent),
    setJob: async (name, at, info) =>
      void (await q("INSERT INTO jobs (name, at, info) VALUES ($1, $2, $3::jsonb) ON CONFLICT (name) DO UPDATE SET at = EXCLUDED.at, info = EXCLUDED.info", [name, at, JSON.stringify(info)])),
    job: async (name) => {
      const r = (await q("SELECT at, info FROM jobs WHERE name = $1", [name]))[0];
      return r ? { at: num(r.at), info: r.info as Record<string, unknown> } : null;
    },
    claimJob: async (name, at, staleMs) =>
      (
        await q(
          "INSERT INTO jobs (name, at, info) VALUES ($1, $2::bigint, '{}'::jsonb) ON CONFLICT (name) DO UPDATE SET at = EXCLUDED.at, info = EXCLUDED.info WHERE jobs.at <= $2::bigint - $3::bigint RETURNING name",
          [name, at, staleMs],
        )
      ).length === 1,
    // The results (up to ~100 KB each) are fetched only for decks whose list or time changed since this instance's copy.
    winTurns: async (id) => {
      const old = winCopies.get(id) ?? new Map<number, StoredWinTurn>();
      const now = new Map<number, StoredWinTurn>();
      const need: number[] = [];
      for (const h of await q("SELECT deck_id, list_key, at FROM win_turns WHERE account_id = $1", [id])) {
        const deck = num(h.deck_id);
        const c = old.get(deck);
        if (c && c.key === String(h.list_key) && c.at === num(h.at)) now.set(deck, c);
        else need.push(deck);
      }
      if (need.length)
        for (const r of await q("SELECT deck_id, list_key, result, at FROM win_turns WHERE account_id = $1 AND deck_id = ANY($2::bigint[])", [id, need]))
          now.set(num(r.deck_id), { key: String(r.list_key), result: String(r.result), at: num(r.at) });
      winCopies.set(id, now);
      return new Map([...now].map(([k, v]) => [k, { ...v }]));
    },
    putWinTurn: async (id, deckId, w) => {
      await q(
        "INSERT INTO win_turns (account_id, deck_id, list_key, result, at) VALUES ($1, $2, $3, $4, $5) ON CONFLICT (account_id, deck_id) DO UPDATE SET list_key = EXCLUDED.list_key, result = EXCLUDED.result, at = EXCLUDED.at",
        [id, deckId, w.key, w.result, w.at],
      );
      winCopies.get(id)?.set(deckId, { ...w });
    },
    dropWinTurns: async (id, deckIds) => {
      if (deckIds.length) await q("DELETE FROM win_turns WHERE account_id = $1 AND deck_id = ANY($2::bigint[])", [id, deckIds]);
    },
    preconWinTurn: async (fileName) => {
      const r = (await q("SELECT list_key, result, at FROM precon_win_turns WHERE file_name = $1", [fileName]))[0];
      return r ? { key: String(r.list_key), result: String(r.result), at: num(r.at) } : null;
    },
    putPreconWinTurn: async (fileName, w) =>
      void (await q(
        "INSERT INTO precon_win_turns (file_name, list_key, result, at) VALUES ($1, $2, $3, $4) ON CONFLICT (file_name) DO UPDATE SET list_key = EXCLUDED.list_key, result = EXCLUDED.result, at = EXCLUDED.at",
        [fileName, w.key, w.result, w.at],
      )),
    share: async (id, kind, target) => {
      const r = (await q("SELECT * FROM share_links WHERE account_id = $1 AND kind = $2 AND target = $3", [id, kind, target]))[0];
      return r ? shareRow(r) : null;
    },
    addShare: async (l) => {
      await q(
        "INSERT INTO share_links (code, account_id, kind, target, is_on, created_at) VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT (account_id, kind, target) DO NOTHING",
        [l.code, l.accountId, l.kind, l.target, l.on, l.createdAt],
      );
      return shareRow((await q("SELECT * FROM share_links WHERE account_id = $1 AND kind = $2 AND target = $3", [l.accountId, l.kind, l.target]))[0]);
    },
    shareByCode: async (code) => {
      const r = (await q("SELECT * FROM share_links WHERE code = $1", [code]))[0];
      return r ? shareRow(r) : null;
    },
    shares: async (id) => (await q("SELECT * FROM share_links WHERE account_id = $1 ORDER BY created_at DESC", [id])).map(shareRow),
    setShareOn: async (id, code, on) => (await q("UPDATE share_links SET is_on = $3 WHERE account_id = $1 AND code = $2 RETURNING code", [id, code, on])).length === 1,
    removeShare: async (id, code) => (await q("DELETE FROM share_links WHERE account_id = $1 AND code = $2 RETURNING code", [id, code])).length === 1,
    openedShare: async (code, now) => void (await q("UPDATE share_links SET opened = opened + 1, last_opened = $2 WHERE code = $1", [code, now])),
    legalRules: async (keys) =>
      new Map(
        keys.length === 0
          ? []
          : (await q("SELECT name_key, rule, at FROM legal_rules WHERE name_key = ANY($1::text[])", [keys])).map((r) => [
              String(r.name_key),
              { rule: r.rule === null ? null : String(r.rule), at: num(r.at) },
            ]),
      ),
    putLegalRules: async (rows, now) => {
      for (let i = 0; i < rows.length; i += 1000) {
        const part = rows.slice(i, i + 1000);
        await q(
          `INSERT INTO legal_rules (name_key, rule, at) SELECT k, r, $3::bigint FROM unnest($1::text[], $2::text[]) AS t(k, r)
           ON CONFLICT (name_key) DO UPDATE SET rule = EXCLUDED.rule, at = EXCLUDED.at`,
          [part.map((r) => r.key), part.map((r) => r.rule), now],
        );
      }
    },
    emailSettings: async (id) => {
      const r = (await q("SELECT settings FROM email_settings WHERE account_id = $1", [id]))[0];
      return r ? (r.settings as EmailSettings) : null;
    },
    setEmailSettings: async (id, s) =>
      void (s
        ? await q("INSERT INTO email_settings (account_id, settings) VALUES ($1, $2::jsonb) ON CONFLICT (account_id) DO UPDATE SET settings = EXCLUDED.settings", [id, JSON.stringify(s)])
        : await q("DELETE FROM email_settings WHERE account_id = $1", [id])),
    emailByToken: async (kind, token) => {
      if (!token) return null;
      const r = (await q("SELECT account_id, settings FROM email_settings WHERE settings->>$1 = $2", [kind === "confirm" ? "confirmToken" : "stopToken", token]))[0];
      return r ? { accountId: num(r.account_id), settings: r.settings as EmailSettings } : null;
    },
    emailAccounts: async () =>
      (await q("SELECT account_id, settings FROM email_settings WHERE (settings->>'enabled')::boolean AND (settings->>'confirmed')::boolean ORDER BY account_id")).map((r) => ({
        accountId: num(r.account_id),
        settings: r.settings as EmailSettings,
      })),
    putPriceDay: async (id, day, prices) => {
      await q("INSERT INTO card_price_days (account_id, day, prices) VALUES ($1, $2, $3::jsonb) ON CONFLICT (account_id, day) DO UPDATE SET prices = EXCLUDED.prices", [id, day, JSON.stringify(prices)]);
      const days = (await q("SELECT day FROM card_price_days WHERE account_id = $1", [id])).map((r) => String(r.day));
      const drop = daysToDrop(days, day);
      if (drop.length) await q("DELETE FROM card_price_days WHERE account_id = $1 AND day = ANY($2::text[])", [id, drop]);
    },
    priceDays: async (id, since) =>
      (await q("SELECT day, prices FROM card_price_days WHERE account_id = $1 AND day >= $2 ORDER BY day", [id, since ?? ""])).map((r) => ({
        day: String(r.day),
        prices: r.prices as Record<string, number>,
      })),
    priceHistory: async (id, key) =>
      (await q("SELECT day, prices->>$2 AS eur FROM card_price_days WHERE account_id = $1 AND prices->>$2 IS NOT NULL ORDER BY day", [id, key])).map((r) => ({
        day: String(r.day),
        eur: Number(r.eur),
      })),
    savedViews: async (id) => {
      const r = (await q("SELECT views FROM saved_views WHERE account_id = $1", [id]))[0];
      return Array.isArray(r?.views) ? (r.views as unknown[]) : [];
    },
    setSavedViews: async (id, v) => {
      if (v.length === 0) await q("DELETE FROM saved_views WHERE account_id = $1", [id]);
      else await q("INSERT INTO saved_views (account_id, views) VALUES ($1, $2::jsonb) ON CONFLICT (account_id) DO UPDATE SET views = EXCLUDED.views", [id, JSON.stringify(v)]);
    },
    savedViewAccounts: async () => num((await q("SELECT COUNT(*) AS n FROM saved_views"))[0].n),
    twoFactor: async (id) => {
      const r = (await q("SELECT data FROM two_factor WHERE account_id = $1", [id]))[0];
      return r ? (r.data as TwoFactor) : null;
    },
    setTwoFactor: async (id, tf) =>
      void (tf
        ? await q("INSERT INTO two_factor (account_id, data) VALUES ($1, $2::jsonb) ON CONFLICT (account_id) DO UPDATE SET data = EXCLUDED.data", [id, JSON.stringify(tf)])
        : await q("DELETE FROM two_factor WHERE account_id = $1", [id])),
    accountsByEmail: async (address) => {
      const want = address.trim().toLowerCase();
      if (!want) return [];
      return (await q("SELECT account_id FROM email_settings WHERE lower(settings->>'address') = $1 AND (settings->>'confirmed')::boolean ORDER BY account_id", [want])).map((r) =>
        num(r.account_id),
      );
    },
    addPasswordReset: async (hash, accountId, now) => {
      await q("INSERT INTO password_resets (token_hash, account_id, created_at) VALUES ($1, $2, $3)", [hash, accountId, now]);
      await q("DELETE FROM password_resets WHERE created_at < $1::bigint", [now - 86_400_000]);
    },
    passwordResetCount: async (id, since) => num((await q("SELECT COUNT(*) AS n FROM password_resets WHERE account_id = $1 AND created_at >= $2", [id, since]))[0].n),
    usePasswordReset: async (hash, now, maxAgeMs) => {
      const r = (
        await q("UPDATE password_resets SET used_at = $2 WHERE token_hash = $1 AND used_at IS NULL AND created_at >= $2::bigint - $3::bigint RETURNING account_id", [hash, now, maxAgeMs])
      )[0];
      return r ? num(r.account_id) : null;
    },
    priceDayStats: async () => {
      const r = (await q("SELECT MIN(day) AS oldest, MAX(day) AS newest, COUNT(*) AS n FROM card_price_days"))[0];
      return { oldest: r.oldest == null ? null : String(r.oldest), newest: r.newest == null ? null : String(r.newest), rows: num(r.n) };
    },
  };
}

const shareRow = (r: Row): ShareLink => ({
  code: String(r.code),
  accountId: num(r.account_id),
  kind: String(r.kind) as ShareKind,
  target: String(r.target),
  on: Boolean(r.is_on),
  createdAt: num(r.created_at),
  opened: num(r.opened),
  lastOpened: r.last_opened === null || r.last_opened === undefined ? null : num(r.last_opened),
});

let store: AccountStore | null = null;

/** The account store for DATABASE_URL (null while the website has no database). */
export function accountStore(): AccountStore | null {
  const url = (process.env.DATABASE_URL ?? "").trim();
  if (!url) return null;
  store ??= url === "memory" ? memoryStore() : postgresStore(url);
  return store;
}

/** For tests: start again with an empty memory store. */
export function resetMemoryStore(): void {
  store = null;
}
