// The rules chat's places on the table, whose card it is, and the request's limits. Shared with the browser (the rules
// chat's card rows and its dropdowns), so nothing server-only goes here.

/** Where a card is, as the rules question sees it (the app's "Where" dropdown). */
export type RulesZone =
  | "none"
  | "battlefield"
  | "hand"
  | "stack-cast"
  | "stack-ability"
  | "entering"
  | "leaving"
  | "dying"
  | "graveyard"
  | "exile"
  | "library"
  | "command"
  | "attacking"
  | "blocking"
  | "facedown";

/** Every place a card can be, in the dropdown's order. */
export const ZONES: RulesZone[] = [
  "none",
  "battlefield",
  "hand",
  "stack-cast",
  "stack-ability",
  "entering",
  "leaving",
  "dying",
  "graveyard",
  "exile",
  "library",
  "command",
  "attacking",
  "blocking",
  "facedown",
];

/** What each place is called on screen. */
export const ZONE_LABELS: Record<RulesZone, string> = {
  none: "Not specified",
  battlefield: "Battlefield",
  hand: "Hand",
  "stack-cast": "On the stack (cast)",
  "stack-ability": "On the stack (ability)",
  entering: "Entering the battlefield",
  leaving: "Leaving the battlefield",
  dying: "Dying",
  graveyard: "Graveyard",
  exile: "Exile",
  library: "Library",
  command: "Command zone",
  attacking: "Attacking",
  blocking: "Blocking",
  facedown: "Face down",
};

/** Whose card it is (the app's "Whose" dropdown). */
export type RulesController = "none" | "me" | "opponent";

/** Every owner a card can have, in the dropdown's order. */
export const CONTROLLERS: RulesController[] = ["none", "me", "opponent"];

/** What each owner is called on screen. */
export const CONTROLLER_LABELS: Record<RulesController, string> = { none: "\u2014", me: "Mine", opponent: "Opponent's" };

/** Whether [value] is a place on the table the website knows. */
export function isRulesZone(value: unknown): value is RulesZone {
  return typeof value === "string" && Object.prototype.hasOwnProperty.call(ZONE_LABELS, value);
}

/** Whether [value] is an owner the website knows. */
export function isRulesController(value: unknown): value is RulesController {
  return typeof value === "string" && Object.prototype.hasOwnProperty.call(CONTROLLER_LABELS, value);
}

/** One card in a question: its name (and printing, when the app knows it) and where it is. */
export interface RulesCardQuestion {
  name: string;
  /** The printing the app was looking at; null when it doesn't know one (the name is looked up then). */
  scryfallId: string | null;
  zone: RulesZone;
  controller: RulesController;
}

/** One earlier message of the chat, as it came. */
export interface RulesMessage {
  role: "user" | "assistant";
  content: string;
}

/** A checked question: 1–10 cards, the situation, and the newest messages before it. */
export interface RulesRequest {
  cards: RulesCardQuestion[];
  situation: string;
  history: RulesMessage[];
}

/** Asked when the owner adds cards without writing anything. */
export const DEFAULT_QUESTION = "How do these cards interact?";

/** How many cards one question can be about. */
export const MAX_CARDS = 10;

/** How long the situation may be. */
export const MAX_SITUATION = 2_000;

/** How many earlier messages one question carries (the newest ones; older ones are dropped). */
export const MAX_HISTORY = 12;

/** How long one earlier message may be. */
export const MAX_HISTORY_MESSAGE = 8_000;
