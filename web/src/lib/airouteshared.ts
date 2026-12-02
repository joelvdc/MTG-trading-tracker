// The start every AI route shares, whichever feature it asks about: whose key the request runs on and the model it
// asks for. Only the owner's account may pick a service (its own key is the website's), and a service the website has
// no key for is refused rather than sending one service's model id to the other. Server only.
import type { AccountStore } from "./accounts";
import { accessFor, type AiAccess } from "./aiprimer";
import { AI_PROVIDERS, modelOf } from "./aiprimershared";
import { EditError } from "./wishlist";

/** Whose key one AI request runs on, and the model it asks for. */
export interface AiRun {
  access: AiAccess;
  model: string;
}

/**
 * The key and the model for one AI request of [account], from the body's optional provider and model: the service's
 * own default model when the body names none it could know. The body's provider only names which of the website's keys
 * the owner's account writes with; another account's saved key is the one it writes with, whatever the body says.
 * Throws the EditError every AI feature shows when there is no key, or when the service asked for isn't set up.
 */
export async function aiRunFor(
  account: { accountId: number; admin: boolean },
  store: AccountStore | null,
  body: Record<string, unknown>,
): Promise<AiRun> {
  const access = await accessFor(account, store, Date.now(), body.provider);
  if (!access) throw new EditError(account.admin ? "The AI isn't set up on this website." : "Add your own AI key under Settings → AI key first.");
  const asked = body.provider !== undefined && body.provider !== null;
  if (account.admin && asked && body.provider !== access.provider) throw new EditError("That AI service isn't set up on this website.");
  return { access, model: modelOf(body.model, AI_PROVIDERS[access.provider].defaultModel) };
}

/** A deck id as a request gave it (a number, or a number as text); null when it can't be one. */
export function deckIdOf(raw: unknown): number | null {
  const n = typeof raw === "number" ? raw : typeof raw === "string" && raw.trim() !== "" ? Number(raw) : Number.NaN;
  return Number.isSafeInteger(n) ? n : null;
}
