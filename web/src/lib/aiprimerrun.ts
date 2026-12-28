// One AI-written primer for an account, wherever the request came from: the deck page's "Write with AI" dialog, or the
// phone's /api/app/aiprimer. It decides whose key the request runs on, makes the deck's prompt input, asks the AI and
// counts the answer for the account's UTC day. Nothing is saved to the deck: the caller shows the text for review.
import type { AccountStore } from "./accounts";
import { finishAiUse, startAiUse } from "./ailimits";
import { deckPrimerInput, writePrimer } from "./aiprimer";
import { aiRunFor } from "./airouteshared";
import { DEFAULT_SECTIONS, FOCUS_LABELS, SECTION_LABELS, type AiFocus, type AiLength, type AiOptions, type AiSection } from "./aiprimershared";
import { categoriesByName } from "./autocategories";
import { ensureDeckDetails } from "./deckdetails";
import { syncDecks } from "./decks";
import { parseCardTags } from "./deckroles";
import { prefs, type SyncFile } from "./syncfile";

/** What a primer request answers: the text for the editor and the numbers the page shows beside it. */
export interface PrimerRunAnswer {
  text: string;
  /** The model that wrote it, as it was asked. */
  model: string;
  /** How many primers this account may still write today, this one counted. */
  left: number;
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
}

/** A deck id as a request gave it (a number, or a number as text); null when it can't be one. */
function deckIdOf(raw: unknown): number | null {
  const n = typeof raw === "number" ? raw : typeof raw === "string" && raw.trim() !== "" ? Number(raw) : Number.NaN;
  return Number.isSafeInteger(n) ? n : null;
}

function focusOf(value: unknown): AiFocus {
  return typeof value === "string" && value in FOCUS_LABELS ? (value as AiFocus) : "CASUAL";
}

function lengthOf(value: unknown): AiLength {
  return value === "SHORT" || value === "FULL" ? value : "FULL";
}

/** The wanted sections, in the order asked, without duplicates or unknown names; the default set when none is left. */
function sectionsOf(value: unknown): AiSection[] {
  const known = new Set(Object.keys(SECTION_LABELS));
  const asked = Array.isArray(value) ? value.filter((s): s is AiSection => typeof s === "string" && known.has(s)) : [];
  const out = [...new Set(asked)];
  return out.length > 0 ? out : [...DEFAULT_SECTIONS];
}

function startFromOf(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const text = value.slice(0, 20_000);
  return text.trim() === "" ? null : text;
}

/**
 * Writes one primer from [file] for the deck [deckId]: the body's provider, model, focus, length, sections and
 * start-from text, checked and defaulted; one AI request, then the account's count for the UTC day goes up by one.
 * Null when [file] has no such deck (the route answers its own 404); an EditError says what else went wrong. Whose key
 * it runs on and which model writes it is decided exactly as the other AI features decide it (aiRunFor): the body's own
 * service and model when it names them, otherwise the account's saved default model for the primer. [timeoutMs] is how
 * long the AI may take, when the caller can't wait as long as the website's own page.
 */
export async function runPrimer(
  account: { accountId: number; admin: boolean },
  store: AccountStore | null,
  file: SyncFile,
  deckId: unknown,
  body: Record<string, unknown>,
  fetchFn: typeof fetch = fetch,
  timeoutMs?: number,
): Promise<PrimerRunAnswer | null> {
  // Whose key the request runs on and the model it writes with, decided before anything of the deck is read.
  const { access, model, effort } = await aiRunFor(account, store, body, "primer");
  const options: AiOptions = {
    focus: focusOf(body.focus),
    length: lengthOf(body.length),
    sections: sectionsOf(body.sections),
    startFrom: startFromOf(body.startFrom),
  };

  // One account's count for the UTC day, taken before the AI is asked; only answers that came back are counted.
  const use = await startAiUse(store, account.accountId, "primer");

  const id = deckIdOf(deckId);
  if (id === null) return null;
  const synced = syncDecks(file).find((d) => d.deck.archidektId === id);
  if (!synced) return null;
  // The cards' own tags and their automatic categories, as the deck GET route passes them, so the roles line is filled.
  const cardTags = parseCardTags(prefs(file).cardTags);
  // And what each card does, so the AI needn't guess; Scryfall is only asked for the cards the website doesn't keep yet.
  const ids = [...new Set(synced.cards.filter((c) => !c.maybeboard).map((c) => c.card.scryfallId))];
  const [autoByName, info] = await Promise.all([
    categoriesByName([...new Set(synced.cards.map((c) => c.card.name))]).catch((): Record<string, string[]> => ({})),
    ensureDeckDetails(ids, Date.now() + 10_000, { tokens: false }).catch((e: unknown): Awaited<ReturnType<typeof ensureDeckDetails>> => {
      console.warn(`aiprimer: no card texts: ${e instanceof Error ? e.message : String(e)}`);
      return {};
    }),
  ]);
  const input = deckPrimerInput(file, id, { cardTags, auto: autoByName }, info);
  if (!input) return null;

  const answer = await writePrimer(access, input, options, model, fetchFn, effort, timeoutMs);
  const left = await finishAiUse(store, use.key, use.used);
  return { text: answer.text, model, left, seconds: answer.seconds, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens };
}
