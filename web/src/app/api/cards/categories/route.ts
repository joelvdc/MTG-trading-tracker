import { errorResponse, json } from "@/lib/auth";
import { categoriesByName, MAX_NAMES, tagCategoriesBuilt } from "@/lib/autocategories";
import { makeLimiter } from "@/lib/ratelimit";

export const dynamic = "force-dynamic";

/**
 * At most this many calls a minute from one address. The app sends at most MAX_NAMES names a call, so a big
 * collection needs 20 to 40 calls: this doesn't get in its way, but a loop does.
 */
const allow = makeLimiter(60, 60_000);

/** The visitor's address: Vercel passes it in x-forwarded-for (the first part is the caller's). */
function address(req: Request): string {
  const forwarded = req.headers.get("x-forwarded-for")?.split(",")[0].trim();
  return forwarded || req.headers.get("x-real-ip")?.trim() || "unknown";
}

/** 429 with a Retry-After; json() takes no headers, so the answer is put together the way it does. */
function tooMany(): Response {
  return new Response(JSON.stringify({ error: "Too many requests; try again in a minute." }), {
    status: 429,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "Retry-After": "60" },
  });
}

/**
 * The website's auto categories (Ramp, Removal, Draw…, from Scryfall's card tags) for card names, for the app's
 * "Auto categories for new cards" (since app 1.81). Needs no login: the table holds only public card data.
 * POST {"names": [...]} (at most MAX_NAMES) → {"categories": {name: [first, others…]}}.
 */
export async function POST(req: Request) {
  // Before reading the body, so a flood costs nothing: anyone can call this, and the table behind it is the database's.
  if (!allow(address(req))) return tooMany();
  let names: unknown;
  try {
    names = ((await req.json()) as { names?: unknown }).names;
  } catch {
    return json({ error: "Send {\"names\": [...]}." }, 400);
  }
  if (!Array.isArray(names) || names.length > MAX_NAMES || names.some((n) => typeof n !== "string" || n.length > 200))
    return json({ error: `Send at most ${MAX_NAMES} card names.` }, 400);
  try {
    // Before the table's first build, say "not yet" rather than "no categories", so the app asks again later
    // instead of remembering empty answers. Once it is built, that is remembered for a while (lib/autocategories.ts).
    if (!(await tagCategoriesBuilt())) return json({ error: "The auto categories aren't built yet; try again later." }, 503);
    return json({ categories: await categoriesByName(names as string[]) });
  } catch (e) {
    return errorResponse(e);
  }
}
