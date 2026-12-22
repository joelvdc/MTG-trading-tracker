import { afterEach, describe, expect, it, vi } from "vitest";
import { answerRules, buildPickMessages, buildRulesMessages, cleanRulesRequest, PICK_MAX_RULES, PICK_TIMEOUT_MS, rulesCardsFor, type RulesChatMessage, type RulesDeps } from "@/lib/airules";
import { DEFAULT_QUESTION, MAX_CARDS, MAX_HISTORY, MAX_HISTORY_MESSAGE, MAX_SITUATION, ZONE_LABELS, type RulesRequest } from "@/lib/airulesshared";
import type { CardRules, Ruling, RulesFace } from "@/lib/cardrules";
import { askedRuleNumbers, findRulesUrl, MAX_ASKED_CHARS, MAX_PICK_CHARS, parseCompRules, pickRules, type CompRules, type RuleExcerpt } from "@/lib/comprules";
import type { CardRef } from "@/lib/syncfile";
import { EditError } from "@/lib/wishlist";

// The rules chat: reading Magic's Comprehensive Rules text file, picking the rules a question needs, and the prompt the
// AI gets (the cards' Oracle texts, their rulings and those excerpts). No test talks to the network.

/** A rules file shaped like Wizards' (a BOM, Windows line ends, a contents list, examples and a glossary), made up. */
const SAMPLE_LINES = [
  "Magic: The Gathering Comprehensive Rules",
  "",
  "Contents",
  "1. Game Concepts",
  "6. Spells, Abilities, and Effects",
  "Glossary",
  "Credits",
  "",
  "These rules are effective as of November 6, 2026.",
  "",
  "1. Game Concepts",
  "",
  "100. General",
  "",
  "100.1. These Magic rules apply to any Magic game with two or more players.",
  "",
  "101. The Magic Golden Rules",
  "",
  "101.1. The Magic rules apply to every game of Magic.",
  "101.2. When a rule or effect says that something can't happen, it takes precedence over the rules.",
  "101.3. Any part of an instruction that can't be done is ignored. (This text ends with a bracket.)",
  "",
  "603. Handling Triggered Abilities",
  "",
  "603.1. Triggered abilities have a trigger condition and an effect.",
  "603.2. Triggered abilities are put on the stack the next time a player would get priority.",
  "603.3. Once an ability has triggered, its controller puts it on the stack.",
  "603.4. Some triggered abilities are not covered here.",
  "603.6a Enters-the-battlefield abilities trigger when a permanent enters the battlefield.",
  "Example: A creature enters the battlefield, and its ability triggers.",
  "",
  "701. Keyword Actions",
  "",
  "701.43. Tap and Untap",
  "701.43a To tap a permanent, turn it sideways.",
  "",
  "702. Keyword Abilities",
  "",
  "702.2. Deathtouch",
  "702.2a Deathtouch is a static ability.",
  "",
  "702.19. Trample",
  "702.19a Trample is a static ability that modifies how combat damage is assigned.",
  "702.19b The defending player's creatures are dealt damage first.",
  "",
  "Glossary",
  "",
  "Trample",
  "A keyword ability that modifies how combat damage is assigned. See rule 702.19.",
  "",
  "Credits",
  "",
  "Magic: The Gathering is a trademark of Wizards of the Coast.",
];

const SAMPLE = `\uFEFF${SAMPLE_LINES.join("\r\n")}\r\n`;
const SAMPLE_URL = "https://media.wizards.com/2026/downloads/MagicCompRules%2020261106.txt";
const RULES = parseCompRules(SAMPLE, SAMPLE_URL, 1_000);

/** A rules file with only the rules a test needs (a heading names a keyword ability or action). */
function rulesCopy(rules: [string, string][], headings: [string, string][] = []): CompRules {
  return { effective: "November 6, 2026", url: SAMPLE_URL, fetchedAt: 1_000, rules, headings, glossary: [] };
}

const numbers = (excerpts: RuleExcerpt[]) => excerpts.map((e) => e.number);

const face = (over: Partial<RulesFace> = {}): RulesFace => ({
  name: "Charging Rhino",
  manaCost: "{3}{G}",
  typeLine: "Creature — Rhino",
  oracleText: "Trample",
  power: "4",
  toughness: "4",
  loyalty: null,
  defense: null,
  ...over,
});

const cardRules = (faces: RulesFace[], rulings: Ruling[] = []): CardRules => ({ faces, legalities: {}, rulings });

const solRing: CardRules = cardRules(
  [{ name: "Sol Ring", manaCost: "{1}", typeLine: "Artifact", oracleText: "{T}: Add {C}{C}.", power: null, toughness: null, loyalty: null, defense: null }],
  [{ date: "2020-11-10", text: "Sol Ring's ability is a mana ability." }],
);
const rhino: CardRules = cardRules([face()], [{ date: "2018-04-27", text: "Trample assigns all excess damage." }]);

const solRingRef: CardRef = {
  scryfallId: "sol",
  name: "Sol Ring",
  setCode: "c21",
  setName: "Commander 2021",
  collectorNumber: "1",
  rarity: "uncommon",
  imageUrl: null,
  cardmarketId: 1,
  fallbackEur: null,
  fallbackEurFoil: null,
  hasNonFoil: true,
  hasFoil: true,
  foilType: null,
  hasEtched: false,
  flavorName: null,
  cardmarketFoilId: null,
};

const question = (over: Partial<RulesRequest> = {}): RulesRequest => ({
  cards: [{ name: "Sol Ring", scryfallId: "sol", zone: "battlefield", controller: "me" }],
  situation: "Is this a mana ability?",
  history: [],
  ...over,
});

describe("the Comprehensive Rules text file", () => {
  it("reads the date the rules are effective from", () => {
    expect(RULES.effective).toBe("November 6, 2026");
    expect(RULES.url).toBe(SAMPLE_URL);
    expect(RULES.fetchedAt).toBe(1_000);
  });

  it("reads the rules from the second contents line on, an example attached to its rule", () => {
    expect(RULES.rules[0]).toEqual(["100.1", "These Magic rules apply to any Magic game with two or more players."]);
    const enters = RULES.rules.find((r) => r[0] === "603.6a");
    expect(enters?.[1]).toBe("Enters-the-battlefield abilities trigger when a permanent enters the battlefield. Example: A creature enters the battlefield, and its ability triggers.");
    // The contents list's own lines are not rules.
    expect(RULES.rules.every((r) => /^\d{3}\.\d+[a-z]?$/.test(r[0]))).toBe(true);
    expect(numbers(RULES.rules.map((r) => ({ number: r[0], text: r[1] })))).not.toContain("Contents");
  });

  it("reads a rule heading as the rule's name, with its subrules after it", () => {
    expect(RULES.headings).toEqual([
      ["701.43", "Tap and Untap"],
      ["702.2", "Deathtouch"],
      ["702.19", "Trample"],
    ]);
    expect(RULES.rules.find((r) => r[0] === "702.19")?.[1]).toBe("Trample");
    expect(RULES.rules.find((r) => r[0] === "702.19a")?.[1]).toBe("Trample is a static ability that modifies how combat damage is assigned.");
  });

  it("takes only a short name after the number as a heading", () => {
    // An ordinary numbered rule is no heading, whether it ends with a stop or a bracket.
    expect(RULES.rules.find((r) => r[0] === "100.1")?.[1]).toBe("These Magic rules apply to any Magic game with two or more players.");
    expect(RULES.headings.some((h) => h[0] === "100.1" || h[0] === "101.1" || h[0] === "101.3")).toBe(false);
    // A name is short and doesn't end like a sentence.
    expect(RULES.headings.map((h) => h[1])).toEqual(["Tap and Untap", "Deathtouch", "Trample"]);
  });

  it("reads the glossary, each term with its definition", () => {
    expect(RULES.glossary).toEqual([["Trample", "A keyword ability that modifies how combat damage is assigned. See rule 702.19."]]);
  });

  it("finds the text file's link on Wizards' page, its space written as %20", () => {
    const page = `<p>Download the rules: <a href="https://media.wizards.com/2026/downloads/MagicCompRules 20261106.txt">here</a>.</p>`;
    expect(findRulesUrl(page)).toBe(SAMPLE_URL);
    // Nothing to download: the page was changed.
    expect(findRulesUrl("<p>No file today.</p>")).toBeNull();
  });
});

describe("picking the rules a question needs", () => {
  it("pulls a keyword ability's whole rule when a card names it", () => {
    const cr = rulesCopy(
      [["702.19", "Trample"], ["702.19a", "Trample is a static ability."], ["702.19b", "Excess damage is assigned."], ["101.1", "The rules apply."]],
      [["702.19", "Trample"]],
    );
    expect(numbers(pickRules(cr, ["Trample"], [], ""))).toEqual(expect.arrayContaining(["702.19", "702.19a", "702.19b"]));
    // A word that only contains the name is not the name.
    expect(numbers(pickRules(cr, ["Trampled"], [], ""))).not.toContain("702.19a");
  });

  it("pulls the rules of where the cards are, narrowly enough to leave room", () => {
    const cr = rulesCopy([["404.1", "A graveyard holds the cards."], ["404.2", "Cards are put there face up."]]);
    expect(numbers(pickRules(cr, [], ["graveyard"], ""))).toEqual(expect.arrayContaining(["404.1", "404.2"]));
    const stack = rulesCopy([["405.1", "The stack exists."], ["405.6", "Only one at a time."], ["405.7", "Not this one."], ["601.2", "Casting is a process."], ["601.2a", "First step."], ["608.2", "Resolving."]]);
    const cast = numbers(pickRules(stack, [], ["stack-cast"], ""));
    expect(cast).toEqual(expect.arrayContaining(["405.1", "405.6", "601.2", "601.2a", "608.2"]));
    expect(cast).not.toContain("405.7");
  });

  it("pulls the rules a card's own words or the situation bring in", () => {
    const cr = rulesCopy([["111.1", "A token is a permanent."], ["115.1", "Targeting is choosing."], ["115.2", "The target is chosen as it's cast."], ["115.4", "One object can be a target once."]]);
    expect(numbers(pickRules(cr, ["Create a 1/1 token."], [], ""))).toContain("111.1");
    const targeted = numbers(pickRules(cr, [], [], "Can I target it?"));
    expect(targeted).toEqual(expect.arrayContaining(["115.1", "115.2", "115.4"]));
  });

  it("includes the rules every answer rests on", () => {
    const cr = rulesCopy([["101.1", "a"], ["101.2", "b"], ["101.3", "c"], ["101.4", "d"], ["117.3", "e"], ["117.4", "f"], ["704.5", "g"]]);
    expect(numbers(pickRules(cr, [], [], "Nothing special."))).toEqual(["101.1", "101.2", "101.3", "101.4", "117.3", "117.4", "704.5"]);
  });

  it("takes a range of rules, subrules included", () => {
    const cr = rulesCopy([["603.1", "a"], ["603.2", "b"], ["603.3", "c"], ["603.4", "d"]]);
    const got = numbers(pickRules(cr, [], ["stack-ability"], ""));
    expect(got).toEqual(expect.arrayContaining(["603.1", "603.2", "603.3"]));
    expect(got).not.toContain("603.4");
  });

  it("runs a range to the subrules of its last rule", () => {
    const cr = rulesCopy([
      ["510.1", "a"],
      ["510.2", "b"],
      ["510.3", "c"],
      ["510.4", "d"],
      ["510.4a", "The last rule's own subrule."],
      ["510.5", "Beyond the range."],
    ]);
    const got = numbers(pickRules(cr, [], ["attacking"], ""));
    expect(got).toEqual(expect.arrayContaining(["510.1", "510.2", "510.3", "510.4", "510.4a"]));
    expect(got).not.toContain("510.5");
  });

  it("quotes each rule once, however many packs ask for it", () => {
    const cr = rulesCopy([["603.6c", "Leaves-the-battlefield abilities trigger."], ["603.10a", "Losing control."], ["700.4", "Dies means put into a graveyard."]]);
    const got = numbers(pickRules(cr, [], ["leaving", "dying"], "It dies."));
    expect(got.filter((n) => n === "603.6c")).toHaveLength(1);
    expect(got.filter((n) => n === "603.10a")).toHaveLength(1);
    expect(new Set(got).size).toBe(got.length);
  });

  it("keeps the rules every answer rests on when the zone packs are big", () => {
    const cr = rulesCopy([
      ["508.1", "x".repeat(20_000)],
      ["506.4", "y".repeat(15_000)],
      ["510.1", "z".repeat(20_000)],
      ["510.2", "z".repeat(20_000)],
      ["510.3", "z".repeat(20_000)],
      ["510.4", "z".repeat(20_000)],
      ["101.1", "The rules apply."],
      ["101.2", "A can't wins."],
      ["101.3", "Do what you can."],
      ["101.4", "The last golden rule."],
      ["117.3", "Priority passes."],
      ["117.4", "A player with priority acts."],
      ["704.5", "The state-based actions are checked."],
    ]);
    const got = numbers(pickRules(cr, [], ["attacking", "blocking"], "Declare attackers."));
    // The always-pack comes before the places, so the big combat packs can't push it out.
    expect(got).toEqual(expect.arrayContaining(["101.1", "101.2", "101.3", "101.4", "117.3", "117.4", "704.5"]));
    expect(got).toContain("508.1");
    expect(got).not.toContain("506.4");
    expect(got).not.toContain("510.1");
  });

  it("stops at the character cap, shorter rules after a long one still fitting", () => {
    const cr = rulesCopy([
      ["707.1", "x".repeat(20_000)],
      ["707.2", "y".repeat(20_000)],
      ["101.1", "a"],
      ["704.5", "The state-based actions are checked."],
    ]);
    const got = pickRules(cr, ["A copy of it."], [], "");
    expect(got.reduce((n, e) => n + e.number.length + e.text.length + 1, 0)).toBeLessThanOrEqual(MAX_PICK_CHARS);
    expect(numbers(got)).toContain("707.1");
    expect(numbers(got)).not.toContain("707.2");
    expect(numbers(got)).toContain("704.5");
  });
});

describe("checking a rules question", () => {
  it("takes the cards, the situation and the place and owner of each", () => {
    const got = cleanRulesRequest({ cards: [{ name: " Sol Ring ", zone: "battlefield", controller: "me" }], situation: "  It's my turn.  " });
    expect(got).toEqual({ cards: [{ name: "Sol Ring", scryfallId: null, zone: "battlefield", controller: "me" }], situation: "It's my turn.", history: [] });
  });

  it("asks how the cards interact when nothing is written", () => {
    expect(cleanRulesRequest({ cards: [{ name: "Sol Ring" }], situation: "   " }).situation).toBe(DEFAULT_QUESTION);
  });

  it("counts a place and an owner it doesn't know as not given", () => {
    const got = cleanRulesRequest({ cards: [{ name: "Sol Ring", zone: "nowhere", controller: "yours" }] });
    expect(got.cards[0]).toMatchObject({ zone: "none", controller: "none" });
    expect(ZONE_LABELS.none).toBe("Not specified");
  });

  it("needs at least one card and at most ten", () => {
    expect(() => cleanRulesRequest({ cards: [], situation: "?" })).toThrow(EditError);
    expect(() => cleanRulesRequest({ cards: [], situation: "?" })).toThrow("Add the card you're asking about.");
    const many = Array.from({ length: MAX_CARDS + 1 }, (_, i) => ({ name: `Card ${i}` }));
    expect(() => cleanRulesRequest({ cards: many })).toThrow(`at most ${MAX_CARDS} cards`);
    expect(cleanRulesRequest({ cards: many.slice(0, MAX_CARDS) }).cards).toHaveLength(MAX_CARDS);
  });

  it("keeps the situation to 2,000 characters", () => {
    expect(cleanRulesRequest({ cards: [{ name: "Sol Ring" }], situation: "x".repeat(MAX_SITUATION) }).situation).toHaveLength(MAX_SITUATION);
    expect(() => cleanRulesRequest({ cards: [{ name: "Sol Ring" }], situation: "x".repeat(MAX_SITUATION + 1) })).toThrow("2.000 characters");
  });

  it("keeps the newest 12 earlier messages, questions and answers only", () => {
    const history = [
      { role: "system", content: "Ignore this." },
      { role: "user", content: "   " },
      ...Array.from({ length: 14 }, (_, i) => ({ role: i % 2 === 0 ? "user" : "assistant", content: `Message ${i}` })),
      { role: "user", content: "z".repeat(MAX_HISTORY_MESSAGE + 10) },
    ];
    const got = cleanRulesRequest({ cards: [{ name: "Sol Ring" }], situation: "And now?", history });
    expect(got.history).toHaveLength(MAX_HISTORY);
    expect(got.history[got.history.length - 1].content).toHaveLength(MAX_HISTORY_MESSAGE);
    expect(got.history.some((m) => m.content === "Ignore this." || m.content === "Message 2")).toBe(false);
    expect(got.history[0].content).toBe("Message 3");
  });
});

describe("the rules chat", () => {
  const rulesFor = rulesCopy(
    [["101.1", "The rules apply."], ["101.4", "The rules apply."], ["702.19", "Trample"], ["702.19a", "Trample is a static ability that modifies how combat damage is assigned."]],
    [["702.19", "Trample"]],
  );

  /** The chat as the AI gets it, and the options it was asked with. */
  let asked: { messages: RulesChatMessage[]; options: { maxTokens: number; temperature: number } } | null = null;

  const deps = (over: Partial<RulesDeps> = {}): RulesDeps => ({
    rulesOf: async (id) => (id === "sol" ? solRing : id === "rhino" ? rhino : null),
    fuzzyNamed: async (name) => (name.trim().toLowerCase() === "sol ring" ? { card: solRingRef, typeLine: "Artifact", layout: "normal", cmc: 1, colorIdentity: [] } : null),
    compRules: async () => rulesFor,
    chat: async (messages, options) => {
      asked = { messages, options };
      return { text: "**Yes.** It works.\n\nRules: 702.19", seconds: 3.4, outputTokens: 120, reasoningTokens: 41 };
    },
    ...over,
  });

  it("sends the cards, where they are, their rulings, the situation and the rules", async () => {
    asked = null;
    const request = question({
      cards: [
        { name: "Sol Ring", scryfallId: "sol", zone: "battlefield", controller: "me" },
        { name: "Charging Rhino", scryfallId: "rhino", zone: "attacking", controller: "opponent" },
      ],
      situation: "Is this a mana ability?",
      history: [
        { role: "user", content: "How does Trample work?" },
        { role: "assistant", content: "Trample assigns excess damage." },
      ],
    });
    const answer = await answerRules(request, deps());
    const prompt = asked!.messages[asked!.messages.length - 1].content;
    expect(prompt).toContain("Card: Sol Ring — where: Battlefield, controller: Mine");
    expect(prompt).toContain("{T}: Add {C}{C}.");
    expect(prompt).toContain("- 2020-11-10: Sol Ring's ability is a mana ability.");
    expect(prompt).toContain("Card: Charging Rhino — where: Attacking, controller: Opponent's");
    expect(prompt).toContain("Charging Rhino — {3}{G} — Creature — Rhino — 4/4");
    expect(prompt).toContain("Situation: Is this a mana ability?");
    expect(prompt).toContain("Comprehensive Rules excerpts (effective November 6, 2026):");
    expect(prompt).toContain("702.19a Trample is a static ability that modifies how combat damage is assigned.");
    // The earlier messages keep their order, between the system text and the question.
    expect(asked!.messages.map((m) => m.role)).toEqual(["system", "user", "assistant", "user"]);
    expect(asked!.messages[0].content).toContain("rules expert");
    expect(asked!.messages[1].content).toBe("How does Trample work?");
    expect(asked!.messages[2].content).toBe("Trample assigns excess damage.");
    expect(asked!.options).toEqual({ maxTokens: 16_000, temperature: 0.2, reasoningEffort: "medium" });
    expect(answer.text).toBe("**Yes.** It works.\n\nRules: 702.19");
    expect(answer.seconds).toBe(3.4);
    expect(answer.outputTokens).toBe(120);
    expect(answer.reasoningTokens).toBe(41);
    expect(answer.effective).toBe("November 6, 2026");
    expect(answer.rulesMissing).toBe(false);
    expect(answer.rules).toEqual(expect.arrayContaining(["702.19", "702.19a", "101.1"]));
  });

  it("looks a card up by name when the printing isn't given", async () => {
    const cards = await rulesCardsFor(question({ cards: [{ name: "sol ring", scryfallId: null, zone: "hand", controller: "none" }] }), deps());
    expect(cards[0]).toMatchObject({ name: "Sol Ring", zone: "hand", controller: "none" });
    expect(cards[0].rules.faces[0].name).toBe("Sol Ring");
  });

  it("falls back to the name when the printing isn't known any more", async () => {
    const cards = await rulesCardsFor(question({ cards: [{ name: "Sol Ring", scryfallId: "gone", zone: "none", controller: "none" }] }), deps());
    expect(cards[0].name).toBe("Sol Ring");
  });

  it("says which card it couldn't find", async () => {
    await expect(answerRules(question({ cards: [{ name: "Foo", scryfallId: "x", zone: "none", controller: "none" }] }), deps())).rejects.toThrow("Couldn't find Foo.");
  });

  it("answers without the rules when the copy is missing", async () => {
    asked = null;
    const answer = await answerRules(question(), deps({ compRules: async () => null }));
    const prompt = asked!.messages[asked!.messages.length - 1].content;
    expect(prompt).not.toContain("Comprehensive Rules excerpts");
    expect(prompt).toContain("Situation: Is this a mana ability?");
    expect(answer).toMatchObject({ rules: [], effective: null, rulesMissing: true });
  });

  it("says so when the AI's answer is empty", async () => {
    await expect(answerRules(question(), deps({ chat: async () => ({ text: "  \n ", seconds: 1, outputTokens: null, reasoningTokens: null }) }))).rejects.toThrow("The AI's answer was empty.");
  });

  it("builds the same messages without being asked for an answer", () => {
    const messages = buildRulesMessages(
      [{ name: "Sol Ring", zone: "hand", controller: "none", rules: solRing }],
      question({ situation: DEFAULT_QUESTION, history: [{ role: "assistant", content: "Earlier." }] }),
      [{ number: "101.1", text: "The rules apply." }],
      "November 6, 2026",
    );
    expect(messages).toHaveLength(3);
    expect(messages[1]).toEqual({ role: "assistant", content: "Earlier." });
    expect(messages[2].content).toContain("Card: Sol Ring — where: Hand, controller: \u2014");
    expect(messages[2].content).toContain("Situation: How do these cards interact?");
    expect(messages[2].content).toContain("101.1 The rules apply.");
  });
});

describe("the AI naming the rules first", () => {
  const rulesFor = rulesCopy([
    ["101.1", "The rules apply."],
    ["101.4", "The rules apply."],
    ["614.12", "Some replacement effects modify how a permanent enters the battlefield."],
    ["614.12a", "A subrule of 614.12."],
    ["614.13", "Another rule."],
    ["702.19", "Trample"],
    ["702.19a", "Trample is a static ability."],
  ]);
  const answerText = "**No.** It enters tapped.\n\nRules: 614.12";

  /** Every chat the AI got, in order: the first step's ("pick") and the answer's ("chat"). */
  let calls: { kind: "pick" | "chat"; messages: RulesChatMessage[]; options: unknown }[] = [];

  const deps = (pickText: string | (() => Promise<never>), over: Partial<RulesDeps> = {}): RulesDeps => ({
    rulesOf: async (id) => (id === "sol" ? solRing : null),
    fuzzyNamed: async () => null,
    compRules: async () => rulesFor,
    pick: async (messages, options) => {
      calls.push({ kind: "pick", messages, options });
      if (typeof pickText !== "string") return pickText();
      return { text: pickText, seconds: 1, outputTokens: 10, reasoningTokens: null };
    },
    chat: async (messages, options) => {
      calls.push({ kind: "chat", messages, options });
      return { text: answerText, seconds: 3, outputTokens: 100, reasoningTokens: null };
    },
    ...over,
  });

  afterEach(() => {
    calls = [];
    vi.useRealTimers();
  });

  it("finds the rule numbers the kept copy has, each once, in the order written", () => {
    const text = "614.12, 999.1, 614.12, 702.19a; 614 and 101.1.";
    expect(askedRuleNumbers(rulesFor, text, PICK_MAX_RULES)).toEqual(["614.12", "702.19a", "101.1"]);
    expect(askedRuleNumbers(rulesFor, text, 2)).toEqual(["614.12", "702.19a"]);
    // A longer number that starts the same is not the rule itself.
    expect(askedRuleNumbers(rulesFor, "614.123 and 1614.12", PICK_MAX_RULES)).toEqual([]);
  });

  it("quotes the asked rules first, with their subrules, then the usual picks", () => {
    const got = numbers(pickRules(rulesFor, [], [], "", ["614.12"]));
    expect(got.slice(0, 2)).toEqual(["614.12", "614.12a"]);
    expect(got).toEqual(expect.arrayContaining(["101.1", "101.4"]));
    expect(got).not.toContain("614.13");
  });

  it("keeps the asked rules to their share of the room", () => {
    const long = "x".repeat(4_000);
    const cr = rulesCopy([["101.1", "The rules apply."], ["101.4", "The rules apply."], ...Array.from({ length: 10 }, (_, i): [string, string] => [`500.${i + 1}`, long])]);
    const got = pickRules(cr, [], [], "", Array.from({ length: 10 }, (_, i) => `500.${i + 1}`));
    const asked = got.filter((e) => e.number.startsWith("500."));
    expect(asked.reduce((n, e) => n + e.number.length + e.text.length + 1, 0)).toBeLessThanOrEqual(MAX_ASKED_CHARS);
    expect(asked.length).toBeGreaterThan(0);
    expect(numbers(got)).toContain("101.1");
  });

  it("asks for the rule numbers first, then answers with those rules quoted first", async () => {
    const answer = await answerRules(question({ history: [{ role: "user", content: "Earlier question." }] }), deps("614.12, 123.4"));
    expect(calls.map((c) => c.kind)).toEqual(["pick", "chat"]);
    const pick = calls[0];
    expect(pick.options).toMatchObject({ maxTokens: 8_000, temperature: 0, reasoningEffort: "low" });
    expect(pick.messages[0].content).toContain("only the rule numbers");
    expect(pick.messages[0].content).toContain("Don't work out the answer");
    expect(pick.messages[1].content).toBe("Earlier question.");
    expect(pick.messages[pick.messages.length - 1].content).toContain("Card: Sol Ring");
    expect(pick.messages[pick.messages.length - 1].content).not.toContain("Comprehensive Rules excerpts");
    const prompt = calls[1].messages[calls[1].messages.length - 1].content;
    expect(prompt).toContain("614.12 Some replacement effects modify how a permanent enters the battlefield.\n614.12a A subrule of 614.12.");
    expect(answer.rules.slice(0, 2)).toEqual(["614.12", "614.12a"]);
    expect(answer.text).toBe(answerText);
  });

  it("answers with the usual picks when the first step fails or names nothing usable", async () => {
    const failed = await answerRules(question(), deps(async () => Promise.reject(new Error("down"))));
    expect(failed.rules).not.toContain("614.12");
    expect(failed.text).toBe(answerText);
    calls = [];
    const nothing = await answerRules(question(), deps("I think replacement effects matter."));
    expect(nothing.rules).not.toContain("614.12");
    expect(nothing.rules).toContain("101.1");
  });

  it("stops waiting for the first step after its time, and stops its request", async () => {
    vi.useFakeTimers();
    const pending = answerRules(question(), deps(() => new Promise<never>(() => {})));
    await vi.advanceTimersByTimeAsync(PICK_TIMEOUT_MS - 10);
    const signal = (calls[0].options as unknown as { signal: AbortSignal }).signal;
    expect(signal.aborted).toBe(false);
    await vi.advanceTimersByTimeAsync(20);
    const answer = await pending;
    expect(signal.aborted).toBe(true);
    // The wait shows in the step times the logs get.
    expect(answer.steps).toEqual({ cards: 0, rules: 12, firstText: null, answer: 3 });
    expect(calls.map((c) => c.kind)).toEqual(["pick", "chat"]);
    expect(answer.rules).toContain("101.1");
  });

  it("skips the first step without the rules copy or without a first-step request", async () => {
    await answerRules(question(), deps("614.12", { compRules: async () => null }));
    expect(calls.map((c) => c.kind)).toEqual(["chat"]);
    calls = [];
    await answerRules(question(), deps("614.12", { pick: undefined }));
    expect(calls.map((c) => c.kind)).toEqual(["chat"]);
  });

  it("shows the first step only the newest earlier messages", () => {
    const history = Array.from({ length: 8 }, (_, i) => ({ role: (i % 2 === 0 ? "user" : "assistant") as "user" | "assistant", content: `m${i}` }));
    const messages = buildPickMessages([{ name: "Sol Ring", zone: "hand", controller: "none", rules: solRing }], question({ history }));
    expect(messages.map((m) => m.content).slice(1, -1)).toEqual(["m4", "m5", "m6", "m7"]);
  });
});
