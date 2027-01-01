# To-do list for MTG Trader

Ideas the owner is collecting. **Nothing here is built until the owner gives the green light**; then everything on the
list is planned together and carried out (see `CLAUDE.md`).

How to use this file:
- **Right now** is a short note for the next session: where things stand, what waits on the owner, what is expected to
  look odd. Rewrite it (at most about 15 lines) after every release or website change.
- Add new ideas under "Collecting", newest last, with the date and the owner's own wording.
- "Open questions" under an item are things to settle with the owner before building it.
- When an item is released, move it to "Done" as one line with the version it shipped in; the details go in
  `release-notes/<version>.md`.

(Trimmed on 2026-11-02 and tidied on 2026-11-12: finished plans and design notes were removed; they are in the git
history, the release notes and `web/README.md`.)

## Right now (2027-01-01, app 1.160)
- **Newest: app 1.160 + website (2027-01-01), combo ratings:** Commander Spellbook dropped its tag letters (found by the health check of
  2027-01-01). The website now asks `estimate-bracket` too, and keeps per combo `bracketFrom` and `judgementFrom` (rating version 7).
  Judgement calls count for bracket 4 (owner, 2027-01-01). If only those brackets can't be read, the "does it win" rule is used and
  `/api/health` says so under `services.spellbook`.
- **Before that: app 1.159 (2026-12-30), the scanner:** tap to focus shows a ring, it focuses by itself (`RefocusTimer`), zooms in on phones
  that can't focus close by (`ScanZoom`, at most 1.8×), and adds a card once while it stays in view (`LastScanned`, `CardLook`). Real
  focusing and the zoom can't be tried on the emulator: the owner's phone has to show whether they help.
- **And** app 1.158 + website (2026-12-30), after a review by Mistral: website backups restore again (the backup format now
  follows the sync format), conditions apart in trades, a warning before giving more copies than owned (app only), CSV prices
  averaged, other players' decks left out of "Cards in several decks".
- **From that review, left as it is on purpose:** two phones adding the same card offline keep one stack (adding them up could double
  a collection at the first sync); no 9.999 limit in the app; no price-drop alerts for owned cards, trade suggestions or sync messages.
- **And** app 1.157 (2026-12-28): progress is always in view: above the lists (Decks, deck page, Backups) and in the button pressed
  (`BusyLabel` in `ui/Progress.kt`: use it for new buttons that wait; never put progress as an item in a list).
- **And** website only (2026-12-28): AI primers now get every card's official text (before: only the names, so models made up what
  newer commanders do). Tried on two decks with Mistral 5 Flash: right, but it takes 40-100 s. The website waits 240 s; a phone gets
  115 s, because the app stops at 130 s (`AI_READ_SECONDS` in `WebAccount.kt`; could go up in a next app release).
- **Asked, not decided:** a Game Changer chip in the collection's filter (`is:gamechanger` in the search field already does it).
- **And** app 1.156 + website (2026-12-26):** the win turn section and the bracket cards say how many turns Wizards expects in the
  bracket (around 9, 8, 7, 5; none for bracket 5). Information only, on purpose: no "too fast" warning, no effect on the bracket.
- **And** 1.155 (2026-12-25): win-turn simulator v34: an "if …" the app can't check counts as not met (before:
  always met, about 260 cards), some forty more conditions checked, "you win the game" cards with such a condition really win
  (see "phase 11" below).
- **And** 1.154 (opponents who play their own game, dice, lands with a condition).
- **The website's win turn failed for most decks in 1.152 and 1.153** (a text pattern only Android knows); repaired on 2026-12-25
  before 1.154. `web/test/winodds-allcards.test.ts` now plays all saved cards through the website's build.
- **Earlier:** 1.152 and 1.153 (more card lines), 1.151 (2026-12-23, the life tracker's review). The website still writes a
  game's length as "7 turns" where the app now says "7 rounds".
- **Safety net:** `WinSimCoverageTest` reads 11,314 cards; `docs/win-turn-coverage.md` lists by mechanic what isn't read yet
  (2,756 of 13,283 lines that can matter; 85 more than in 1.154, on purpose: they used to be read without their condition).
- **Win turn:** all planned phases (1-11) are done; what's left is a long tail of cards that are each almost one of a kind.
- **Helpers:** never Claude models; Vibe first (Mistral 5 Flash, then DeepSeek on Mistral), OpenCode Go only backup.
- **Health check (1.160):** User-Agent 1.160, Spellbook's new brackets, `services.spellbook`; since 1.158 it compares the expected turns when Wizards announces new brackets.
- **Waiting on the owner:** scan a few cards with 1.159 (focus, zoom, no doubles); write the AI primers again, from scratch (the old ones can hold made-up cards); update all phones to 1.160 (older ones keep asking for new ratings; those before 1.158 can't restore its backups); try the life tracker in a real game; look at the new light theme and the ⋮
  menu; from before: the collection search, Browse cards by price ↓ with "I own", 3-player table, Kept chats, Neon/Vercel usage
  (`bytesOut.yesterday.top` on `/api/health`), Zur's combo share, playtester checks, email/"Forgot password?", Archidekt Compare.
- **Expected to look odd:** every deck is rated again once (rating version 7); win turns recompute once per deck after that, so some show ↻/old numbers until done; a deck with such cards can get slightly slower; decks with
  "whenever a creature enters, draw a card" or looting get slightly slower (they drew too much before); a game paused on 1.150
  keeps its monarch with a player who is out until someone takes it; decks with artifacts or enchantments that become a land:
  the chance to cast the commander on time still counts such cards as lands; "I own"/"I don't own" on Browse cards read "N
  shown" (they filter Scryfall's pages); with price ↑ cards without a price come first (Scryfall's order); the app's deck search
  counts `*` power as 0; the collection search reads cards without fetched details as having no type or text until they arrive.

## Finished: deck builder parity (green light 2026-11-15, all five releases done 2026-11-16)
Owner: "keep improving" local and imported decks against Archidekt/Moxfield. Green light for everything; DeepSeek
(OpenCode Go) writes all code, Opus plans, reviews, tests and releases (`/deepseek`).
- **Release 1, website:** DONE 2026-11-16 (tag/package bulk actions moved to release 4). Deck page buttons cut down (Bracket/Power/Missing numbers clickable; Playtest,
  Recommendations, Share ▾, Edit ▾); drop "(This app)" after Power; Undo bar for every deck edit incl. category and
  deck delete; Select mode with bulk actions (category, maybeboard, copies, printing cheapest/newest/oldest/owned,
  foil, tag, package, copy, remove; Archidekt decks only tag/package/copy); Copy deck as text (Moxfield, Archidekt,
  Arena, plain); Paste cards into an existing deck with a preview.
- **Release 2, website:** playtester at `/decks/<id>/playtest` (zones, London mulligan + free first, library actions
  incl. scry/surveil/mill/tutor, tap, flip, face down, copies, counters on cards, tokens from the deck + Scryfall
  search, life/poison/energy/experience/commander tax, turns, undo, log, dice/coin, shortcuts, land/draw odds). DONE
  (live 2026-11-16). Owner tests it after release 4. No playtest in the Android app.
- **Release 3, app 1.96:** DONE 2026-11-16 (deck search, copy/paste deck text, menu headings + search icon).
- **Release 4, app 1.97 + website, sync format 15:** DONE 2026-11-16. Deck primer + per-card
  notes (share page too, kept on Archidekt reload, Archidekt description fills an empty primer once); own tags that
  apply in every deck + role counts line; packages; change history per deck (same-day merge, last 100 entries).
- **Release 5, app 1.98 + website:** DONE 2026-11-16. Primer page in the app; website primer at the bottom of
  the deck page with in-page editor and Write with AI (OpenCode Go, 20 a day); health check `ai`.

## Collecting

### Win-turn simulator: the phases after phase 3 (phases 1-3 done, 1.139-1.142)
Owner: "I want the simulator to be reliable for new decks I might build, regardless of what decks I have." Same way of
working as before: card wording, never names; a test with the condition met and not met for each effect; every active
deck measured before and after at 10,000 games. In this order, each with its own plan and green light:
1. **Cards with two sides** (phase 4 below): done (1.143, 1.144, 1.145).
2. **The own life total** (phase 5 below): done (1.146).
3. **Combat and turn structure** (phase 6 below): done (1.148, 1.149).
4. **Mulligans** (phase 7): done (1.150). (Opponents' cards and removal: out, the simulator assumes zero interaction; owner, 2026-12-22.)
5. **The cards most played that weren't read** (phases 8 and 9 below): done (1.152, 1.153).
6. **What was still left out** (phase 10 below): done (1.154).
7. **Conditions that were passed over** (phase 11 below): done (1.155).

### Win-turn simulator, phase 11: conditions that were passed over (DONE in 1.155, win turn v34)
Owner: "Plan to fix the conditions counted as met". In `WinOdds.kt`: `settled` (leaves out what waits for a condition nobody can
check; "Otherwise, …" then does happen; what only costs us something stays), `needOf155` (the new conditions), `say155` (rewording).
`WinSimCoverageTest.noConditionIsIgnored` tries every condition on 11,314 cards and fails when one makes no difference; its
exceptions each have a reason. `WinSim155Test` has the conditions met and not met.
- **Counted as not met, so too slow at worst:** what an opponent has (three creatures, a full graveyard), "last turn", which mana
  was spent (a Treasure's), whether a creature "wasn't cast", the colour of an enchanted creature, Luminarch Ascension.

### Win-turn simulator, phase 10: what was left out (DONE in 1.154, win turn v33)
Owner: "Plan to include what's not included"; "Green light for both, one release". In `WinOdds.kt`: `words154` (rewording, made
once), `readEffect154`, `readFoe`, `read154Hand`, `readGated`, `readBand`; in the game `foe()` and what follows it. `WinSim154Test`
has each effect with its condition met and not met.
- **Opponents play their own game**, only when a card looks at it: one card drawn and one land a turn, one spell a turn from
  turn 2, a tax paid half the time, one 3/3 from turn 4 (to take, copy or sacrifice), 92 cards in the library. They never block,
  remove or damage anything (owner, 2026-12-22).
- **Can't change the win turn**, so not counted as unread (each with its reason in `WinSimCoverageTest.cantMatter`): ward,
  vigilance, "can't be countered", what only slows opponents, and the like.
- **Still unread:** cards cast from an opponent's library or graveyard, rad counters, mana kept between phases, damage to every
  creature and player at once, X in a cycling cost (Shark Typhoon), copies of lands, and many cards that are one of a kind. (An "if …"
  the reader didn't know counted as met; fixed in phase 11.)

### Win-turn simulator, phase 9: a wider test and the old leftovers (DONE in 1.153, win turn v32)
The test's cards went from 7,098 to 11,314 (the most played Commander cards). The new lines are read in `say153` (rewording),
`readEffect153`, `readText153`, `readCost153`, `read153` and `readX`; the game's part is `effect153`, `fundFor` (mana for life,
cards, counters; untappers), `comeBack` (undying and the like), `copied`, `landsTogether` and `thaw`. `WinSim153Test` has the
main ones with their condition met and not met.
Its leftovers were done in phase 10.

### Win-turn simulator, phase 8: the most played unread lines (DONE in 1.152, win turn v31)
Sorted by how much Commander plays them. A line is read by rewording it to one the reader knows (`say152`) or by a new effect
(`readEffect152`, `readText152`); `WinSim152Test` has the main ones with their condition met and not met.
What was left is in phase 9.

### Win-turn simulator, phase 7: mulligans (DONE in 1.150, win turn v30)
`Openings` in `WinOdds.kt`: one rule for every deck. The weights come from 8,000 random hands on each of 40 decks (set on half, checked
on the other half: 23% of the win turn explained against 15% for counting lands). The bar is what the next hand is worth on
average for that deck. Decks keep seven cards in 73-86% of the games, six in 10-18%, five in 2-8%.
Left out: Gemstone Caverns and the like (who starts isn't known), digging for a combo.

### Win-turn simulator, phase 6: combat and turn structure (DONE in 1.148 and 1.149)
Zero interaction stays the rule (owner,
2026-12-22): no blockers, no attacks on us, nobody takes the monarchy. So flying, menace and goad keep doing nothing.
**Release A, "combat": DONE in 1.148 (win turn v28).** Still unread, for later: "can't attack unless" about a player's
  lands, spells cast or other attackers' colours (such a creature stays home), pumps for eight or more attackers, "base
  power and toughness", discarding the hand on expend or when the Ring tempts, strength given for the turn by a saga's
  "whenever you cast". A card that only holds creatures back is never cast.
**Release B, "the turn": DONE in 1.149 (win turn v29).** Still unread, for later: picking from exiled cards after combat
  (Florian, Fireglass Mentor), a permanent from the hand (Kona), "dealt damage by a Zombie" (Lost Monarch of Ifnir),
  venturing when creature cards reach the graveyard (Sefris) or an artifact untaps (Immovable Rod). Only Lost Mine of
  Phandelver and the Undercity are played, by one fixed way through. Rolling dice, coin flips and taking creatures: phase 10.
- **Out then, done in phase 10:** rolling dice, coin flips, taking creatures from opponents.

### Win-turn simulator, phase 5: the own life total (DONE in 1.146)
- **Rule (owner, 2026-12-22):** the simulator assumes zero interaction from opponents, so nothing they do costs life. "40
  or more life, you win" is therefore true until our own payments break it.
- **Still unread, for later:** paying X life and "draw X cards and lose X life" (Toxic Deluge, Stinging Study), life
  instead of a spell's whole mana cost (Snuff Out), mana for life besides lands and rocks (Blood Celebrant, Carnival of
  Souls), costs lowered by life lost (Shadow of Mortality, Rowan), equipping for life, exchanging life with a creature's
  power (Evra), cards that save the game once (Exquisite Archangel, Enduring Angel), "otherwise you lose 2 life" always
  counts as lost (Unholy Annex), a pain land always costs its 1 life, even for colourless mana.

### Win-turn simulator, phase 4: cards with two sides (DONE: A in 1.143, C in 1.144, B in 1.145)
What is still unread, for later:
- **Release A, "turning over": DONE in 1.143.** 258 of the 388 transforming cards turn over. Still unread: "transforms
  into" effects that hit other creatures or a hand, coin flips, an exact life total, cards turned by a counter
  on something else, and a few one-off conditions. The commander's odds (`ManaOddsCalc`) still count cards that turn
  into a land as lands.
- **Release B, "either side": DONE in 1.145.** Still unread: craft with materials that share a type or have activated
  abilities, "unlock costs cost {1} less", counting unlocked doors, Keys to the House, exiling a card to prepare. Flip
  cards (Kamigawa, 19 of them) weren't in the plan and are still only played as their top half. A battle is only attacked
  when enough damage for all its counters is there in one attack.
- **Release C, "face down and other costs": DONE in 1.144.** Still unread: evoke by exiling a card, costs with X (except
  morph and disguise, where X counts as 0), a land searched when a face-down creature enters (Threats Around Every
  Corner), mutate effects that dig through the library (Auspicious Starrix), manifesting opponents' cards. A blinked
  face-down creature comes back face down (in the real game: face up).
- **Not in this phase:** opponents' day and night, meld, copying a back side, bluffing with face-down cards.


(Put back on 2026-11-18: the 1.98 update had dropped this section by accident. The older items were not re-checked
against the code since 2026-11-16.)

### Moxfield deck import (2026-11-18)
Owner: "would it be possible for the app/website to import decks from moxfield? The same way it does with archidekt."
- Moxfield has no public API; other projects use its private one, and their documentation says Moxfield prohibits
  scraping and hands out access through support@moxfield.com. Its terms could not be read directly (the site blocks
  automated readers).
- Decision: ask Moxfield first, and build the link import only if they agree. Pasting Moxfield's export already works
  in the app and on the website.

### Passkeys (2026-11-22)
Owner: add passkey login, "for both website and app". Plan sketch (from the 1.112 discussion): website with
SimpleWebAuthn (table of passkeys, "Log in with a passkey", Settings → Add / Remove passkey), then the app with
Android Credential Manager, which needs the website to publish `/.well-known/assetlinks.json` with the app's signing
certificate fingerprint (public, not a secret). A passkey counts as password + second step (no two-step code on
top). Passwords, reset by email and recovery codes stay as the way back.
- Open questions: offer it at sign-up? Website first, app in a later release, or both together?

### More places to back up (2026-11-05)
Owner: "could we in the future expand the sync, so that the user can choose between nextcloud, google drive, dropbox or
onedrive?" Since 1.82 Nextcloud is only a nightly backup (syncing goes through the MTG Trader account), so this is now
about where to back up.
- Open questions: each service needs its own sign-in and an app registration there; which ones the owner wants first.

### Group printings in the app (2026-11-13)
Owner: "not needed for now, add it to the todo as a potential future task". The website's Group printings (one line
per card name, opens to its piles) for the app's collection list.

### Outside services' terms (checked 2026-11-21; owner: revisit after 1.104)
Read on 2026-11-21. EDHREC and Archidekt (same terms template) forbid "automated searches, requests, or queries"; ScrollVault
forbids scraping and automated requests. The app and website break that with: EDHREC Recommendations (json.edhrec.com,
app and website, and the weekly health check), Archidekt deck import / Reload decklist / Update all decks and the Commander
Salt step that reads the Archidekt deck, and ScrollVault's bracket tool run in the hidden browser. Unclear (no terms
found): Commander Salt's API, edhpowerlevel.com (hidden browser; robots allow all), recommander.cards (public-release
API). Cardmarket's terms couldn't be read (bot check); we use its public price files and links. Fine: Scryfall (incl.
the EDHREC rank it passes on), MTGJSON (MIT), Card Kingdom's API (its robots allow all), CardTrader (own key), ECB.
- Done in 1.105 (owner, 2026-11-21): ScrollVault removed everywhere; the health check no longer requests EDHREC or
  Archidekt (it reads the website's notes on its own requests instead). The owner sees Archidekt as fine since every
  request comes from a person's tap.
- Done in 1.116 (2026-11-23): Commander Salt and edhpowerlevel.com removed everywhere (with the power level).
- Still possible: emails to EDHREC and Archidekt asking permission (Claude drafts, the owner sends).
- Dropped by the owner (2026-11-21): EDHREC statistics in the card windows.

### Sort with decks: left out of 1.107 (2026-11-21)
Planned with the owner but dropped from 1.107 to keep it manageable; ask before building:
- an option for the Decks binder to hold the printing the deck lists, instead of the best or cheapest copy;
- one tap to send the "no room" cards to the trade binder;
- a preview on a deck's page of where its cards go when it's retired or deleted (Sort shows the result instead);
- offering to merge binders named after decks into the Decks binder.

### Smaller loose ends
- The website's price alerts leave CardTrader out (they need the owner's CardTrader token, which stays on the phone).
- Scanned page on the website: "To trade" for scans, and sending scans to an Archidekt deck (the website only adds to
  local decks). Small; left from the 2026-11-05 list.
- The phone's "Unable to resolve host" for every price site (2026-11-07, VPN on) was a DNS/VPN problem on the phone,
  not the app. Look again only if it comes back with the VPN off.

### From the code reviews (2026-11-13)
GLM and DeepSeek reviewed the code; Claude checked their findings. The urgent ones shipped in 1.92 (sync fixes, tests
in GitHub for the website, the release certificate check, the website's deploy rule). The owner asked to keep these
for later:
- **Speed with big collections (app):** the hourly sync reads every table before asking the website "changed?" (check
  the change count and ask first, read only when needed); some lookups load the whole collection to count one card,
  once per wishlist card too (`MtgRepository.kt`, `PriceSources.kt` `ownedIds`: targeted DAO queries); the Collection
  screen redoes filtering, sorting and counts on every letter typed (wait ~150 ms, do it off the main thread).
- **Website card-details file** (`web/src/lib/carddetails.ts`): read whole, changed and written back with no version
  check, so two saves at once can drop one's additions (they're looked up again later). Rows in the database like
  `legal_rules`, or retry on the ETag.
- **Website login lock** (`web/src/lib/users.ts`): two wrong passwords at the same moment can count once (atomic SQL
  counter), and a locked account is reported before the password is checked.
- **Website route tests:** `test/syncroute.test.ts` (1.92) covers `/api/sync`; the login, lockout and other routes
  have none yet.
- **Content-Security-Policy** for the website, starting in report-only mode.
- Smaller: the 7 cron routes each copy the secret check (one shared helper); failed price/detail loads on the website
  are silent (a `console.warn`); `currentAccount()` makes two database calls where one would do; the unused
  Nextcloud read path in `web/src/lib/store.ts`; ESLint with the React hooks rules; `CollectionScreen.kt`,
  `DeckScreen.kt` and `web/src/app/collection/page.tsx` are large (split a piece off when changing it anyway);
  `targetSdk` 36 as its own release with new screenshots.

### Losing by drawing from an empty library (2026-12-20)
From the win-simulator review: drawing from an empty library loses the game (CR 104.3c), which the simulator did not
model. Built and then taken out again in the same review round: the simulator cannot decline optional draws, so it made
decks lose in ways a real player would avoid (Shrine Gate Win by turn 12: 96% → 93%; The Council of Four by turn 11:
83% → 81%). Open question: model optional/"may" draws (or count only mandatory draws) before switching this on.

### Decided, keep in mind
- Website address mtgtrader.vercel.app; Cloudflare rules for it on nocar.me are described in `web/README.md`.
- Archidekt is contacted only on a tap ("Reload decklist", "Update all decks"); decks from Archidekt are read-only.
- Prices from the website come as one file, not per-card database lookups (offline, instant). Since 1.93 phones with an
  account get all three sources from the website first (Cardmarket's file, Card Kingdom's file, TCGplayer for the
  phone's cards in one request), falling back to Scryfall, Card Kingdom and the GitHub copy. CardTrader stays on the
  phone (the owner's key never leaves it).
- Android's own Google backup is off (1.93): the app's own backups cover it.
- Dropped by the owner: the ideas offered on 2026-11-11 (trade matching between friends, "what should we play
  tonight?", a game-night planner website, a website for Poké Trader; dropped 2026-11-12), Archidekt's own categories for new decks (2026-11-08), the "view on hover" switch for decks,
  full-screen pictures. The life tracker stays on the phone.

## Done
- 1.160 (2027-01-01): combos follow Commander Spellbook's new brackets; judgement calls count, bracket 5 when 4 doesn't allow it.
- 1.159 (2026-12-30): scanner: tap to focus with a ring, focuses by itself, zoom when needed, a card in view is added once.
- 1.158 (2026-12-30): website backups restore again, conditions apart in trades, warning before giving too many, CSV prices.
- 1.157 (2026-12-28): progress always in view, above the lists and in the button pressed.
- 1.156 (2026-12-26): the turns Wizards expects in each bracket, in the win turn section and on the bracket cards.
- 1.155 (2026-12-25): win turn v34: an "if …" the app can't check counts as not met, some forty more conditions checked, win cards
  with a condition (phase 11).
- 1.154 (2026-12-25): win turn v33: opponents who play their own game, dice and coins, lands with a condition, cycling and
  channel, stations, Scapeshift, The Ozolith and more (phase 10); the website's win turn repaired (failed since 1.152).
- 1.153 (2026-12-25): win turn v32: tests with 11,314 cards; free and cheaper spells, exile and graveyard, creatures from the
  library, X spells, energy, experience, creatures that come back, extra mana, Urza's lands and Dark Depths (phase 9).
- 1.152 (2026-12-25): win turn v31: several hundred more lines read, the most played first (phase 8); triggers that drew every
  turn draw only when they happen; `WinSimCoverageTest` leaves out lines that can't matter.
- 1.151 (2026-12-23): life tracker review: a running game is never replaced unasked, undo leaves settings alone, "Dead?" and
  draws, totals that keep their size, bigger next-turn button, symbols, less text, monarch, initiative and mana pool.
- 1.150 (2026-12-23): win turn v30: opening hands judged as a whole, the least useful cards put back, cards that begin the
  game on the battlefield.
- 1.149 (2026-12-23): win turn v29: the turn: a second main phase, seven cards in hand, monarch, initiative and dungeons,
  extra steps, Final Fortune (phase 6, release B)
- 1.148 (2026-12-22): win turn v28: combat: who may attack, extra combats really played, strikes, one or many attackers,
  vigilance, exert, whole new hands (phase 6, release A)
- 1.147 + website (2026-12-22): design clean-up: app and website look alike, less text, one currency, grouped ⋮ menu.
- 1.146 (2026-12-22): win turn v27: the own life total: life paid and lost, cards that look at it or are set off by losing
  it (phase 5)
- 1.145 (2026-12-22): win turn v26: double-faced and split cards, adventures, omens, prepared spells, Rooms, aftermath,
  disturb, craft, battles (phase 4, release B)
- 1.144 (2026-12-22): win turn v25: face-down cards, cheaper or later ways to cast, second uses (phase 4, release C)
- 1.143 (2026-12-22): win turn v24: cards with two sides turn over (phase 4, release A)
- 1.142 (2026-12-22): win turn v23: amounts that count, best mode, searches, copies, pumps, haste, free spells
- 1.141 (2026-12-22): win turn v22: death, sacrifice, cast, attack and damage triggers, sacrifice costs, triggers that happen twice
- 1.140 (2026-12-22): win turn v21: conditions, kickers and extra combats checked; doublers, extra turns, life gain, infect, lower costs
- 1.137 (2026-12-17): rules chat cards and AI choices fold to one line, new cards scroll into sight, field above keyboard
- 1.136 (2026-12-17): Thinking level per AI feature (app and website), copy text and Games-tab gavel in the rules chat,
  + Card always visible, Mistral 5 Flash retry without temperature
- website (2026-12-17): faster collection search (card text filled every night, quick Scryfall answers while loading)
- 1.134 (2026-12-17): win turn reads graveyard limits and the Terra deck's cards (v19).
- 1.133 (2026-12-17): Scryfall's search words in the collection search box (app and website), with is:foil,
  is:nonfoil, is:etched and eur about your own copies
- 1.132 (2026-12-10): Browse cards keeps loading pages (no more "The coroutine scope left the composition"); sort
  either way round in Browse cards, the game stats' decks table (app and website) and shared binder/wishlist links
- website (2026-12-06): two-step rules lookup (the AI names the rules first, their exact text is quoted)
- 1.131 (2026-12-05): Browse cards (app and website), Claude connector on the website (Settings → Claude connector)
- 1.130 (2026-12-04): commander damage +N/−N by its box, same-size life totals on every panel, deck picker opens at
  full height and scrolls smoothly
- 1.129 (2026-12-04): New chat in the rules chat (app and website)
- 1.128 (2026-12-03): win turn reads melee, lieutenants, battle cry, myriad after a keyword, Niko's Shards and
  copy ability, Panharmonicon, Flickerwisp (owner's Niko deck T12 → T9)
- 1.127 (2026-12-03): rules chat streams with a status line (app and website), model pickers in every AI feature
  that remember the last choice per feature, Default models removed, lower thinking level so Mistral Large 4 / GLM answer
- 1.126 (2026-12-02): kept rules chats shared between phones and website, filter by card, 50 kept
- website (2026-12-02): default AI model per feature; website rules chat (card windows, /rules); underlined card tabs; deck summary "Upgrades"
- 1.125 (2026-12-02): AI rules chat from every card window; Upgrades from my cards; AI recommendations; Write with AI in the app; daily AI limits in Settings
- 1.124 (2026-11-28): deck snapshots; website right-click card menu; playtester power/toughness; win turn v17 (Landers, Station, creature lands, landfall)
- 1.123 (2026-11-27): the app takes the website's win turns and sends its own; combo lines show Spellbook's tag with its bracket range
- 1.122 (2026-11-27): Combos section on the deck page; win turns worked out in the background and with ↻, not on every edit
- 1.121 (2026-11-26): win turn: blinking must-enter combo pieces, every Spellbook starting zone (graveyard, library, exiled by)
- 1.120 (2026-11-26): combo bracket floors from Commander Spellbook's tags; win turn plays combos in Spellbook's order (must-enter pieces, mana needed)
- 1.109 (2026-11-22): trade binder takes spares from the Decks binder last
- 1.110 (2026-11-22): Sort Done and trade binder Apply fast, show progress, survive leaving the screen
- 1.111 (2026-11-22): signed cards leave Unsorted in the sort; Done goes back to the collection
- 1.112 (2026-11-22): forgot password by email, email at sign-up, optional two-step login
- 1.113 (2026-11-23): deck headings "MTG Trader" and "Retired"; Share window's Copy shows "Copied ✓"
- 1.116 (2026-11-23): one bracket card everywhere (screen, website, A4 print), Bracket · Salt · Wins by; Commander Salt, edhpowerlevel.com and power level removed
- 1.115 (2026-11-23): salt sum on every deck (lands included), Bracket from setting, land tutors don't count
- 1.114 (2026-11-23): estimated bracket and salt for local decks (website rates them), why-bracket lines, Archidekt (other users), website Stacks/Grid, 3 backups + download
- 1.108 (2026-11-22): active decks only in game seat pickers, minimal Sort screen, Decks binder on by default, fixes
- 1.107 (2026-11-21): sort with your decks (active decks, Decks binder, own levels, copies together, deck filter/sort/column), app and website
- 1.106 (2026-11-21): privacy policy covers the app, terms page, contact address, About links
- 1.105 (2026-11-21): ScrollVault removed (app and website); health check reads the website's EDHREC/Archidekt notes
  instead of requesting them; clearer "answer has changed" errors
- 1.104 (2026-11-21): Sort the collection (with gentle weekly moves and a weekly email section) and Find cards, app
  and website
- 1.103 (2026-11-20): purchase price for scanned cards (app and website), "Ordered" lines on the card page (sync format 16)
- 1.102 (2026-11-19): "In no deck." on the card page; website: New binder… in Move to, More ▾ menu, Archidekt preset
  hint, Scanned always shown.
- Website (2026-11-18): each account brings its own AI key (OpenCode Go or OpenRouter); the website's key is the
  owner's only.
- 1.101 (2026-11-17): faster win turn (land choice, Renewed Solidarity check), same games; website playtester:
  hover picture, multi-select with group actions, snap grid, tapped cards stay turned while dragged.
- Website (2026-11-24): playtester: last-dragged card on top, counter tiles, editable counter list, random-order bottom
  of library.
- Website (2026-11-17): playtester corner preview, zoom, battlefield menu (tap all, proliferate), View card,
  custom tokens, real card back; deck page primer folds, tighter Stats.
- Website (2026-11-16): Next.js 16.4.6 security update.
- 1.99 (2026-11-16): clickable card links in primers (`/` list on the website), AI timing note.
- 1.98 (2026-11-16): Primer page in the app; website primer editor at the bottom of the deck page with Write
  with AI (OpenCode Go).
- 1.97 (2026-11-16): deck primer and card notes, own tags in every deck with a role line, packages, change history
  (app and website, sync format 15); website Select mode gains Tag… and Save as package….
- 1.96 (2026-11-16): search inside a deck, copy deck as text, paste cards, the deck menu under headings.
- Website (2026-11-16): fewer deck buttons, Undo bar, Select mode, copy/paste deck text, playtester.
- 1.95 (2026-11-15): deck page with much less help text, and its last modified date (not on the Decks tab).
- 1.94 (2026-11-14): tracker menus and Settings → Games in the app's colours, shorter settings texts, Backups and
  Nextcloud without the website.
- 1.93 (2026-11-13): TCGplayer and Card Kingdom prices from the website (`/api/app/tcgplayer`,
  `/api/app/cardkingdom`), Android's own Google backup off.
- 1.92 (2026-11-13): sync fixes from the code reviews, sync tests, website checks in GitHub, release certificate
  check, `/api/sync` 428, Vercel deploy rule.
- Website (2026-11-13): themes (System, Dark, Light, Plains, Island, Swamp, Mountain, Forest), per browser.
- 1.91 (2026-11-13): "Share wishlist link" in the app, About text with every source and the Fan Content Policy;
  website: trades (make, edit, complete, undo, delete with Undo, CSV export, the app's rules), saved views, Spare
  filter, price chart (prices kept a year: daily 92 days, then weekly), wishlist share link, footer with Privacy and
  Legal & attribution pages (Contact = GitHub issues).
- Website (2026-11-12): Group printings on the collection table (one line per card name, opens to its piles).
- 1.90 (2026-11-12): Faces filter (MDFC, Transforming, Split / Adventure; Scryfall's layout now kept in the app's card
  details, database 29, and the website's details blob), Retry on the app's failed-price notes, and the website's
  Columns dialog with Decks, In decks, Spare, profit, every price source and more (sortable by Decks, Spare, EDHREC);
  the Ordered tick box in the website wishlist's picture view.
- 1.89 (2026-11-12): share links for a deck, game, binder or the whole collection (app and website; Settings → Shared
  links switches them off), the Commander legality check (app and website, shared test cases), Print to PDF on the
  website's Collection and deck pages, and the weekly email (Settings → Weekly email; value against a week ago, top 5
  gainers and losers, wishlist alerts, deck changes). Resend set up by the owner the same day.
- 2026-11-11: website: "Import ▾" (CSV file… / Preconstructed deck…); the trade binder page catches up with the app
  (price per suggestion, Swap, card window, quick minimum values); drop-down menus close on a click elsewhere or Esc.
- 1.87 (2026-11-10): new "Card Swap" logo in the app and on the website. Drafts of the four other directions:
  https://claude.ai/artifact/CtAVMkn2uwvQMyHDL5Aisj (private).
- 2026-11-09: website: dragging cards and categories on the deck page done by the page itself (the mouse wheel and the
  window's edges scroll while dragging, Esc cancels).
- 2026-11-09: website: Recommendations for all decks (/decks/recommendations) with a deck picker and "Up to date for";
  every Scryfall request keeps to its limits, with retries and "Try these again"; recommendation filters.
- 1.86 (2026-11-09): recommendations to a deck's maybeboard and the wishlist; website deck page with fixed category
  columns, dragging categories into order (sync format 14) and cards between categories.
- 1.85 (2026-11-08): decks from Archidekt read only in the app too; the deck page groups and sorts like the website.
- 2026-11-08: website: the deck page's Collection tracker lists other decks using the card; Retire / Bring back on the
  Decks page; Check an order on the Scanned page; the collection's tabs; the Decks list groups fold.
- 1.83 (2026-11-08): retired decks (app and website); Sync.FORMAT 13.
- 1.82 (2026-11-08): game stats Overview and period choice; lending decks to friends and guests; Nextcloud only for
  backups; Settings in categories.
- 2026-11-08: website: Games section (games, stats, players, a Games section on each deck page); the Scanned chip in the
  collection; accounts only (Nextcloud login gone; Settings → Nextcloud backup).
- 2026-11-08: website deck page: maybeboard in three columns below the deck, "Split into groups", mana costs and
  collection info on maybeboard lines.
- 2026-11-07: website deck page redesign and second round (compact lines, view options, Sort by / Group by, syntax
  filter with Show only / Highlight, Stats and Tokens at the bottom).
- 1.81 (2026-11-07): card text and Rulings in the card windows; Cardmarket prices from the website's nightly copy; auto
  categories from the website; signed and plain piles no longer merge at sync.
- 2026-11-07: website: Archidekt import, Reload decklist, Update all decks (with Commander Salt); win turns on the
  website; Collection tracker; tokens section; deck card window; deleting any deck; progress bar for the 10,000 games;
  Combos; Cards in several decks; Rule-zero cards; Stats → Value by set.
- 2026-11-07: step D: the website's nightly job (value per day, price alerts), Value over time, Alert history, the
  trade binder page; app 1.80 syncs the trade binder's rules and declined suggestions and sends the value history once.
- 2026-11-06: website auto categories from its own table built weekly from Scryfall's card tags.
- 2026-11-06: step C: website accounts (Neon), app 1.79 syncs with them; the trade binder syncs.
- 2026-11-06: website phase 4 (decks): decks list and deck pages, editing local decks, new decks, recommendations, win
  turn and power level from the app's own `WinOdds.kt` (`web/winodds-kt`).
- 2026-11-06: website step B: binder tools, multi-level sorting, bulk purchase price, splitting piles, value by price
  source, copy as a list, the wishlist's received flow, synced settings and backups in Settings, Import CSV, Orders.
- 2026-11-05: website step A: the wishlist in the collection, "Card on hover".
- 2026-11-05: website phase 2: the collection, its stats, CSV export (full and Archidekt), trades (view only).
- 1.78: break free from Archidekt (no login or collection sync; Archidekt decks read-only with "Make it a local deck";
  Export CSV for Archidekt). Also Change printing on wishlist cards.
- 2026-11-05: website phase 1: the wishlist at mtgtrader.vercel.app (`web/`).
- 2026-11-03: /delegate-mistral (since cancelled by the owner, 2026-11-10).
- 1.77: home-screen widgets, value by set, price alert history, land drops.
- 1.76: Archidekt requests at a safe pace, automatic sync every 6 hours, a clearer login notice, remote switches.
- 1.75: the app tells every site its version and GitHub page; README and code tidied for sharing.
- 1.74: the same starter after 4 → 5 → 4 players in Game settings.
- 1.73: who starts is picked after Game settings is closed.
- 1.72: arrange the table by dragging seats.
- 1.71: land drops in the commander and win-turn odds.
- 1.70: win turn: Currency Converter, Renewed Solidarity, spree, death triggers.
- 1.69: win turn: lands, ability costs, finishers, Sagas, Vehicles, toxic.
- 1.68: neater tiles on the printed bracket cards.
- 1.67: tidier bracket and power level cards.
- 1.66: the app's own power level; loading circle during price downloads.
- 1.65: print the bracket and power level cards as PDF.
- 1.64: win turn: deaths, sacrifice outlets, -1/-1 counters.
- 1.63: win turn: battles, planeswalker ultimates, proliferate and poison.
- 1.62: win turn: trigger timing, mana, land drops, modes.
- 2026-10-26: compared the win turn with ScrollVault's (a report, no app change).
- 1.61: loading circle during Card Kingdom downloads; win turn sacrifice payoffs and token fixes.
- 1.60: purchase prices keep the currency they were typed in.
- 2026-10-24: random test failures on the PC fixed (no release).
- 1.59: dice (Dicefont), quick-roll ring and "I'm …" for the random opponent.
- 1.58: life tracker feedback (vibration, "1st" badge, guests' commanders and more).
- 1.57: hold − or + for 10 commander damage.
- 1.56: simulator: one attacker hits only one opponent.
- 1.55: the simulator reads ramp, Treasures, the graveyard, copies, planeswalkers, Clues and counters.
- 1.54: the win turn at 4 in 10 games, the first win highlighted, and a better simulator.
- 1.53: combos and tutors in the win turn.
- 1.52: when the deck can win (also on the bracket card), the turn badge in the name label, the scanner list showing
  the newest card.
- 1.51: pausing games, and the table on narrower phones.
- 1.50: the low-life ghost no longer floats over the +.
- 1.49: random pick timing, commander damage from your own commander, the mini-grid in a frame.
- 1.48: the life tracker's new layout (menu bar in the middle, player sheets, dice, mana pool, history).
- 1.47: life tracker and game records for Commander; deck page and card window fixes, Manage categories.
- 1.46: changing decks on Archidekt, local decks, combos that don't count for the bracket, all decks' bracket or power
  level cards, when the deck can cast its commander.
- 1.45: choosing a token's printing per deck.
- 1.44: deck stats (mana curve, mana cost, mana production, tokens).
- 1.43: compact deck view with mana costs.
- 1.42: compact deck view, folding sections, the maybeboard, adding cards from the deck page.
- 1.33: order history, profit and loss, add a precon, condition-adjusted values.
- 1.32: sort by value change, Cardmarket orders, package check against an order, purchase prices from orders.
- One-off (no release): purchase prices of the whole collection from all past orders.
