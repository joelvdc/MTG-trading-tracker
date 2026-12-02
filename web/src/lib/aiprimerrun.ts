// One AI-written primer for an account, wherever the request came from: the deck page's "Write with AI" dialog, or the
// phone's /api/app/aiprimer. It decides whose key the request runs on, makes the deck's prompt input, asks the AI and
// counts the answer for the account's UTC day. Nothing is saved to the deck: the caller shows the text for review.
import type { AccountStore } from "./accounts";
import { finishAiUse, startAiUse } from "./ailimits";
import { accessFor, deckPrimerInput, writePrimer } from "./aiprimer";
import { AI_PROVIDERS, DEFAULT_SECTIONS, FOCUS_LABELS, modelOf, SECTION_LABELS, type AiFocus, type AiLength, type AiOptions, type AiSection } from "./aiprimershared";
import { categoriesByName } from "./autocategories";
import { syncDecks } from "./decks";
import { parseCardTags } from "./deckroles";
import { prefs, type SyncFile } from "./syncfile";
import { EditError } from "./wishlist";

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
 * Null when [file] has no such deck (the route answers its own 404); an EditError says what else went wrong. The body's
 * provider only names which of the website's keys the owner's account writes with; another account's saved key is the
 * one it writes with, whatever the body says.
 */
export async function runPrimer(
  account: { accountId: number; admin: boolean },
  store: AccountStore | null,
  file: SyncFile,
  deckId: unknown,
  body: Record<string, unknown>,
  fetchFn: typeof fetch = fetch,
): Promise<PrimerRunAnswer | null> {
  // Whose key the request runs on, decided before anything of the deck is read; the owner's account picks its service.
  const access = await accessFor(account, store, Date.now(), body.provider);
  if (!access) throw new EditError(account.admin ? "The AI isn't set up on this website." : "Add your own AI key under Settings → AI key first.");
  // A service the website doesn't have would send one service's model id to the other: it is refused instead. (The
  // question is never asked of another account: accessFor ignores the service it names.)
  const asked = body.provider !== undefined && body.provider !== null;
  if (account.admin && asked && body.provider !== access.provider) throw new EditError("That AI service isn't set up on this website.");
  const options: AiOptions = {
    focus: focusOf(body.focus),
    length: lengthOf(body.length),
    sections: sectionsOf(body.sections),
    startFrom: startFromOf(body.startFrom),
  };
  const model = modelOf(body.model, AI_PROVIDERS[access.provider].defaultModel);

  // One account's count for the UTC day, taken before the AI is asked; only answers that came back are counted.
  const use = await startAiUse(store, account.accountId, "primer");

  const id = deckIdOf(deckId);
  if (id === null) return null;
  const synced = syncDecks(file).find((d) => d.deck.archidektId === id);
  if (!synced) return null;
  // The cards' own tags and their automatic categories, as the deck GET route passes them, so the roles line is filled.
  const cardTags = parseCardTags(prefs(file).cardTags);
  let autoByName: Record<string, string[]> = {};
  try {
    autoByName = await categoriesByName([...new Set(synced.cards.map((c) => c.card.name))]);
  } catch {
    autoByName = {};
  }
  const input = deckPrimerInput(file, id, { cardTags, auto: autoByName });
  if (!input) return null;

  const answer = await writePrimer(access, input, options, model, fetchFn);
  const left = await finishAiUse(store, use.key, use.used);
  return { text: answer.text, model, left, seconds: answer.seconds, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens };
}
