// The Claude connector (Settings → Claude connector): a read-only MCP server at /api/mcp/<key> that lets Claude (claude.ai,
// the Claude apps, Claude Code) read an account's collection, decks and wishlist from its sync file. It never changes
// anything. The key is 32 random bytes; only its SHA-256 is kept (table connector_keys).
import { createHash, randomBytes } from "node:crypto";
import { deckOwner, groupOf, ownedByName, syncDecks } from "./decks";
import { bracketName, deckBracket, isBasicName, type SyncDeck } from "./deckshared";
import { binders, collection, wishlist, type SyncFile } from "./syncfile";

export const newConnectorKey = (): string => randomBytes(32).toString("base64url");
export const connectorHash = (key: string): string => createHash("sha256").update(key).digest("hex");
export const validConnectorKey = (key: string): boolean => /^[A-Za-z0-9_-]{43}$/.test(key);

type Args = Record<string, unknown>;

export interface ConnectorTool {
  name: string;
  title: string;
  description: string;
  inputSchema: { type: "object"; properties: Record<string, unknown>; required?: string[] };
  run: (file: SyncFile, args: Args) => string;
}

const str = (v: unknown, max = 200): string => (typeof v === "string" ? v.trim().slice(0, max) : "");
const int = (v: unknown, dflt: number, lo: number, hi: number): number => {
  const n = typeof v === "number" ? v : typeof v === "string" ? Number(v) : NaN;
  return Number.isFinite(n) ? Math.max(lo, Math.min(hi, Math.floor(n))) : dflt;
};
const day = (ms: number | null | undefined): string => (ms ? new Date(ms).toISOString().slice(0, 10) : "");
const finishOf = (foil: boolean, etched: boolean) => (etched ? "etched" : foil ? "foil" : "nonfoil");

/**
 * Whose a deck is, as the website's Decks page groups them (decks.groupOf), leaving retired aside: the user's own
 * Archidekt deck, a local one, another player's Archidekt deck, or ARCHIDEKT when no own Archidekt username is set (then
 * every Archidekt deck counts as the user's, as before).
 */
type Whose = "OWN" | "LOCAL" | "OTHERS" | "ARCHIDEKT";
function whoseOf(d: SyncDeck, owner: string | null): Whose {
  const g = groupOf({ ...d.deck, retired: false }, owner);
  return g === "OTHERS" && !owner ? "ARCHIDEKT" : (g as Whose);
}
const isMine = (w: Whose) => w !== "OTHERS";

/** The user's active decks first, then other players', then retired ones, each by name; the last two only when asked for. */
function decksOf(file: SyncFile, opts: { retired?: boolean; others?: boolean } = {}): SyncDeck[] {
  const owner = deckOwner(file);
  const rank = (d: SyncDeck) => (d.deck.retired ? 2 : isMine(whoseOf(d, owner)) ? 0 : 1);
  return syncDecks(file)
    .filter((d) => (opts.retired || !d.deck.retired) && (opts.others || !!d.deck.retired || isMine(whoseOf(d, owner))))
    .sort((a, b) => rank(a) - rank(b) || a.deck.name.localeCompare(b.deck.name));
}

function whoseLabel(d: SyncDeck, owner: string | null): string {
  switch (whoseOf(d, owner)) {
    case "OWN":
      return "your deck (Archidekt)";
    case "LOCAL":
      return "your deck (local)";
    case "OTHERS":
      return `another player's deck (Archidekt user ${d.deck.owner || "unknown"})`;
    default:
      return "from Archidekt";
  }
}

function findDeck(file: SyncFile, which: string): SyncDeck | string {
  const all = syncDecks(file);
  const id = Number(which);
  const byId = Number.isInteger(id) ? all.find((d) => d.deck.archidektId === id) : undefined;
  if (byId) return byId;
  const w = which.toLowerCase();
  const exact = all.filter((d) => d.deck.name.toLowerCase() === w);
  if (exact.length === 1) return exact[0];
  const part = all.filter((d) => d.deck.name.toLowerCase().includes(w) || d.deck.commanders.toLowerCase().includes(w));
  if (part.length === 1) return part[0];
  if (part.length === 0) return `No deck matches "${which}". Use list_decks to see the decks.`;
  return `Several decks match "${which}": ${part.map((d) => `${d.deck.name} (id ${d.deck.archidektId})`).join(", ")}. Ask again with the id.`;
}

function deckHeader(d: SyncDeck, owner: string | null): string {
  const main = d.cards.filter((c) => !c.maybeboard);
  const count = main.reduce((n, c) => n + c.quantity, 0);
  const b = deckBracket(d.deck);
  return [
    `${d.deck.name} (id ${d.deck.archidektId})`,
    d.deck.commanders ? `commander: ${d.deck.commanders}` : "",
    d.deck.colorIdentity ? `colours: ${d.deck.colorIdentity}` : "colours: colourless",
    `${count} cards`,
    b ? `bracket ${b} (${bracketName(b)}, website estimate)` : "",
    d.deck.archetype ? `archetype: ${d.deck.archetype}` : "",
    whoseLabel(d, owner),
    d.deck.folderName ? `folder: ${d.deck.folderName}` : "",
    d.deck.retired ? "RETIRED" : "",
  ]
    .filter(Boolean)
    .join(" · ");
}

function deckCounts(decks: SyncDeck[], owner: string | null): string {
  const live = decks.filter((d) => !d.deck.retired);
  const n = (w: Whose) => live.filter((d) => whoseOf(d, owner) === w).length;
  const retired = decks.length - live.length;
  return owner
    ? `Decks: ${n("OWN") + n("LOCAL")} active of the user's own (${n("OWN")} Archidekt, ${n("LOCAL")} local), ${n("OTHERS")} from other players, ${retired} retired.`
    : `Decks: ${live.length} active (${n("ARCHIDEKT")} Archidekt, ${n("LOCAL")} local), ${retired} retired.`;
}

export const CONNECTOR_TOOLS: ConnectorTool[] = [
  {
    name: "overview",
    title: "Collection and decks overview",
    description: "Totals of the user's Magic: The Gathering collection (cards, copies, binders), how many decks and wishlist cards there are. Start here.",
    inputSchema: { type: "object", properties: {} },
    run: (file) => {
      const piles = collection(file);
      const copies = piles.reduce((n, s) => n + s.item.quantity, 0);
      const names = ownedByName(file).size;
      const perBinder = new Map<string, number>();
      for (const s of piles) perBinder.set(s.binder ?? "Unsorted", (perBinder.get(s.binder ?? "Unsorted") ?? 0) + s.item.quantity);
      const byUid = new Map(binders(file).map((b) => [b.uid ?? "", b.name]));
      const decks = syncDecks(file);
      const wants = wishlist(file).filter((w) => w.receivedAt == null);
      return [
        `Collection: ${copies} copies of ${names} different cards in ${piles.length} piles.`,
        `Binders: ${[...perBinder.entries()].map(([k, n]) => `${byUid.get(k) ?? k} ${n}`).join(", ") || "none"}.`,
        deckCounts(decks, deckOwner(file)),
        `Wishlist: ${wants.length} cards still wanted.`,
        `Sync file written ${new Date(file.writtenAt).toISOString().slice(0, 16).replace("T", " ")} UTC by ${file.writtenBy}.`,
      ].join("\n");
    },
  },
  {
    name: "list_decks",
    title: "List decks",
    description:
      "The user's active decks (their own Archidekt decks and their local decks, not retired): id, name, commander, colour identity, card count (maybeboard not counted), bracket estimate, archetype, whose deck it is. Other players' decks they imported and retired decks only when asked for.",
    inputSchema: {
      type: "object",
      properties: {
        include_others: { type: "boolean", description: "Also list other players' Archidekt decks the user imported (default false)." },
        include_retired: { type: "boolean", description: "Also list retired decks (default false)." },
      },
    },
    run: (file, a) => {
      const owner = deckOwner(file);
      const decks = decksOf(file, { retired: a.include_retired === true, others: a.include_others === true });
      return decks.length ? decks.map((d) => deckHeader(d, owner)).join("\n") : "No decks.";
    },
  },
  {
    name: "get_deck",
    title: "Get a deck",
    description:
      "One deck with every card by category, how many copies the user owns of each, the maybeboard (cards being considered, not part of the deck), the cards not owned, the primer and card notes, and whose deck it is. Give the deck's id or (part of) its name or commander.",
    inputSchema: { type: "object", properties: { deck: { type: "string", description: "Deck id, or part of the deck's name or commander." } }, required: ["deck"] },
    run: (file, a) => {
      const which = str(a.deck);
      if (!which) return "Which deck? Give its id or name.";
      const d = findDeck(file, which);
      if (typeof d === "string") return d;
      const owned = ownedByName(file);
      const line = (c: SyncDeck["cards"][number]) => {
        const have = owned.get(c.card.name.toLowerCase()) ?? 0;
        const extra = c.categories ? ` {${c.categories.split("\n").filter(Boolean).join(", ")}}` : "";
        return `${c.quantity} ${c.card.name}${extra}${isBasicName(c.card.name) ? "" : have >= c.quantity ? ` [own ${have}]` : ` [own ${have}, MISSING ${c.quantity - have}]`}${c.gameChanger ? " (game changer)" : ""}`;
      };
      const main = d.cards.filter((c) => !c.maybeboard);
      const byCat = new Map<string, typeof main>();
      for (const c of main) {
        const cat = c.commander ? "Commander" : c.category || c.types || "Other";
        byCat.set(cat, [...(byCat.get(cat) ?? []), c]);
      }
      const order = (d.deck.categoryOrder ?? "").split("\n").filter(Boolean);
      const cats = [...byCat.keys()].sort((x, y) => {
        const rank = (k: string) => (k === "Commander" ? -1 : order.indexOf(k) < 0 ? order.length : order.indexOf(k));
        return rank(x) - rank(y) || x.localeCompare(y);
      });
      const out = [deckHeader(d, deckOwner(file)), ""];
      for (const k of cats) {
        const cs = byCat.get(k)!;
        out.push(`## ${k} (${cs.reduce((n, c) => n + c.quantity, 0)})`, ...cs.sort((x, y) => x.card.name.localeCompare(y.card.name)).map(line), "");
      }
      const maybe = d.cards.filter((c) => c.maybeboard);
      if (maybe.length) out.push(`## Maybeboard (${maybe.reduce((n, c) => n + c.quantity, 0)}, not part of the deck)`, ...maybe.map(line), "");
      const notes = (() => {
        try {
          return Object.entries(JSON.parse(d.deck.cardNotes ?? "{}") as Record<string, string>);
        } catch {
          return [];
        }
      })();
      if (notes.length) out.push("## Card notes", ...notes.map(([k, v]) => `${k}: ${v}`), "");
      if (d.deck.primer) out.push("## Primer", d.deck.primer.slice(0, 6000));
      return out.join("\n").trim();
    },
  },
  {
    name: "search_collection",
    title: "Search the collection",
    description: "Cards in the user's collection whose name contains the text, with every pile: set, number, finish, condition, language, binder and copies. Leave the text empty to list one binder.",
    inputSchema: {
      type: "object",
      properties: {
        text: { type: "string", description: "Part of the card name (case does not matter)." },
        binder: { type: "string", description: "Only this binder (its name, or Unsorted)." },
        limit: { type: "number", description: "Most card names to answer (default 50, at most 300)." },
      },
    },
    run: (file, a) => {
      const text = str(a.text).toLowerCase();
      const binder = str(a.binder).toLowerCase();
      if (!text && !binder) return "Give part of a card name, or a binder.";
      const names = new Map(binders(file).map((b) => [b.uid ?? "", b.name]));
      const groups = new Map<string, string[]>();
      for (const s of collection(file)) {
        const bName = s.binder ? (names.get(s.binder) ?? "?") : "Unsorted";
        if (text && !s.item.card.name.toLowerCase().includes(text)) continue;
        if (binder && bName.toLowerCase() !== binder) continue;
        const c = s.item.card;
        const pile = `  ${s.item.quantity}× ${c.setCode.toUpperCase()} #${c.collectorNumber} ${finishOf(s.item.foil, s.item.etched)} ${s.item.condition} ${s.item.language} · ${bName}`;
        groups.set(c.name, [...(groups.get(c.name) ?? []), pile]);
      }
      const limit = int(a.limit, 50, 1, 300);
      const keys = [...groups.keys()].sort((x, y) => x.localeCompare(y));
      if (!keys.length) return "Nothing in the collection matches.";
      const out = keys.slice(0, limit).flatMap((k) => [k, ...groups.get(k)!]);
      if (keys.length > limit) out.push(`… and ${keys.length - limit} more card names; narrow the search or raise the limit.`);
      return out.join("\n");
    },
  },
  {
    name: "list_collection",
    title: "List the whole collection",
    description: "Every different card the user owns with its copies (all printings together), by name, in pages. Use offset to read the next page.",
    inputSchema: {
      type: "object",
      properties: {
        offset: { type: "number", description: "Skip this many names (default 0)." },
        limit: { type: "number", description: "Names per page (default 1000, at most 3000)." },
      },
    },
    run: (file, a) => {
      const all = new Map<string, number>();
      for (const s of collection(file)) all.set(s.item.card.name, (all.get(s.item.card.name) ?? 0) + s.item.quantity);
      const keys = [...all.keys()].sort((x, y) => x.localeCompare(y));
      const offset = int(a.offset, 0, 0, keys.length);
      const limit = int(a.limit, 1000, 1, 3000);
      const page = keys.slice(offset, offset + limit);
      const head = `Cards ${offset + 1}–${offset + page.length} of ${keys.length} (copies, then name):`;
      const tail = offset + page.length < keys.length ? `\nMore: call again with offset ${offset + page.length}.` : "";
      return `${head}\n${page.map((k) => `${all.get(k)} ${k}`).join("\n")}${tail}`;
    },
  },
  {
    name: "check_cards",
    title: "Check cards",
    description: "For each card name: copies the user owns (any printing), which of the user's active decks play it (maybeboards not counted), and whether it is on the wishlist.",
    inputSchema: { type: "object", properties: { names: { type: "array", items: { type: "string" }, description: "Exact card names (up to 100)." } }, required: ["names"] },
    run: (file, a) => {
      const list = (Array.isArray(a.names) ? a.names : []).map((n) => str(n)).filter(Boolean).slice(0, 100);
      if (!list.length) return "Give one or more card names.";
      const owned = ownedByName(file);
      const wanted = new Set(wishlist(file).filter((w) => w.receivedAt == null).map((w) => w.card.name.toLowerCase()));
      const decks = decksOf(file);
      return list
        .map((n) => {
          const k = n.toLowerCase();
          // Double-faced cards are kept by their full name ("A // B"): the front face alone finds them too.
          const full = owned.has(k) ? k : ([...owned.keys()].find((x) => x.startsWith(`${k} // `)) ?? k);
          const uses = decks.flatMap((d) => {
            const q = d.cards.filter((c) => !c.maybeboard && c.card.name.toLowerCase() === full).reduce((s, c) => s + c.quantity, 0);
            return q ? [`${d.deck.name} ×${q}`] : [];
          });
          return `${n}: own ${owned.get(full) ?? 0}; ${uses.length ? `in ${uses.join(", ")}` : "in no deck"}${wanted.has(full) ? "; on the wishlist" : ""}`;
        })
        .join("\n");
    },
  },
  {
    name: "wishlist",
    title: "Wishlist",
    description: "The cards the user still wants (not received yet): copies, printing or any printing, foil, ordered or not, notes.",
    inputSchema: { type: "object", properties: {} },
    run: (file) => {
      const wants = wishlist(file)
        .filter((w) => w.receivedAt == null)
        .sort((a, b) => a.card.name.localeCompare(b.card.name));
      if (!wants.length) return "The wishlist is empty.";
      return wants
        .map((w) => {
          const printing = w.anyPrinting ? "any printing" : `${w.card.setCode.toUpperCase()} #${w.card.collectorNumber}`;
          return `${w.quantity} ${w.card.name} (${printing}${w.foil ? ", foil" : ""})${w.orderedAt ? ` ordered ${day(w.orderedAt)}` : ""}${w.notes ? ` — ${w.notes}` : ""}`;
        })
        .join("\n");
    },
  },
];

export const CONNECTOR_INSTRUCTIONS =
  "Read-only access to one MTG Trader user's Magic: The Gathering collection, decks and wishlist, as last synced from their phones and the website. Use it for card and deck advice: check what they own before suggesting cards, and say when a suggestion is a card they would have to get. Their active decks are their own Archidekt decks and their local decks that are not retired; other players' decks they imported are only for reference. A deck's maybeboard is not part of the deck. Nothing here can change their data.";

/** MCP versions this server speaks, newest first. */
export const MCP_VERSIONS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];

interface RpcRequest {
  jsonrpc?: unknown;
  id?: unknown;
  method?: unknown;
  params?: unknown;
}

const ok = (id: unknown, result: unknown) => ({ jsonrpc: "2.0", id, result });
const fail = (id: unknown, code: number, message: string) => ({ jsonrpc: "2.0", id: id ?? null, error: { code, message } });

/**
 * One JSON-RPC message of the MCP conversation; null for a notification (no answer). [file] is read only when a tool
 * runs, so initialize and tools/list cost no database read.
 */
export async function handleRpc(msg: RpcRequest, file: () => Promise<SyncFile>, version: string): Promise<object | null> {
  if (typeof msg !== "object" || msg === null || msg.jsonrpc !== "2.0" || typeof msg.method !== "string") return fail(msg?.id, -32600, "Invalid request.");
  const isNote = msg.id === undefined;
  const p = (typeof msg.params === "object" && msg.params !== null ? msg.params : {}) as Args;
  switch (msg.method) {
    case "initialize": {
      const asked = str(p.protocolVersion, 20);
      return ok(msg.id, {
        protocolVersion: MCP_VERSIONS.includes(asked) ? asked : MCP_VERSIONS[0],
        capabilities: { tools: { listChanged: false } },
        serverInfo: { name: "mtg-trader", title: "MTG Trader", version },
        instructions: CONNECTOR_INSTRUCTIONS,
      });
    }
    case "ping":
      return isNote ? null : ok(msg.id, {});
    case "tools/list":
      return ok(msg.id, {
        tools: CONNECTOR_TOOLS.map((t) => ({ name: t.name, title: t.title, description: t.description, inputSchema: t.inputSchema, annotations: { readOnlyHint: true, openWorldHint: false } })),
      });
    case "tools/call": {
      const tool = CONNECTOR_TOOLS.find((t) => t.name === p.name);
      if (!tool) return fail(msg.id, -32602, `Unknown tool: ${String(p.name)}`);
      const args = (typeof p.arguments === "object" && p.arguments !== null ? p.arguments : {}) as Args;
      try {
        return ok(msg.id, { content: [{ type: "text", text: tool.run(await file(), args) }], isError: false });
      } catch (e) {
        return ok(msg.id, { content: [{ type: "text", text: e instanceof Error ? e.message : "The sync file could not be read." }], isError: true });
      }
    }
    default:
      if (isNote || msg.method.startsWith("notifications/")) return null;
      return fail(msg.id, -32601, `Method not found: ${msg.method}`);
  }
}
