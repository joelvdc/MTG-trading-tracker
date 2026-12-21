# Working agreement for MTG Trader

The owner (joelvdc) is new to GitHub: explain in plain language, step by step when they have to do something.

## To-do list
When the owner mentions an idea "for the list", add it to `TODO.md` (date, their wording, open questions) and change
no code. The list is built only after a green light for the list, planned all together.

## How changes are made
1. **Plan first**: what changes, why, which screens or files; no code changes yet. Describe visual changes in words.
   Mockup screenshots only when the owner asks or has a real design choice to make: draw them with a temporary
   Roborazzi test (real theme, fonts, sample cards; not committed), alternatives side by side. Otherwise check the
   look yourself (Roborazzi pictures, or the emulator on the PC). Every plan says whether the weekly health check
   (scheduled task "MTG & Poké Trader health and new-release check", which checks every outside service and data
   field the apps use) needs updating: a new or changed service, address or field.
2. **Green light** ("green light", "go ahead", "approved"): carry it out all the way without asking again:
   - make the changes; run `./gradlew testDebugUnitTest verifyRoborazziDebug assembleDebug` (after an intended visual
     change, `recordRoborazziDebug`, look at the pictures, commit them);
   - raise `versionCode` and `versionName` in `app/build.gradle.kts` (never reuse a released version), write
     `release-notes/<version>.md` (`# <version>: short title`, then bullet points), update the README where it
     describes the changed feature;
   - release by one of the two routes below, and check the published `MTG-Trader-<version>.apk` has the same
     certificate as the previous release (`apksigner verify --print-certs`, compare SHA-256); if not, tell the owner
     at once;
   - if the health check needs it, update the scheduled task after the release (including the app version it
     mentions);
   - report what's new, with links to the release (and pull request), and what the health check gained.
3. **Still ask first**, even after a green light, before anything that:
   - deletes or rewrites the owner's data, or changes the database so older versions or other phones can't read it;
   - touches signing, the keystore or the repository secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
     `KEY_PASSWORD`: never print, copy or change them);
   - goes beyond the approved plan.
4. When something fails, fix it if it's within the plan; otherwise stop and explain what happened and what's needed.

## Releases
Published on GitHub (Obtainium installs them on the owner's phones) as `MTG-Trader-<version>.apk` (64-bit ARM) and
`MTG-Trader-<version>-universal.apk`.
- **Cloud sessions** (can't sign): work on a branch, open a pull request, merge it yourself once GitHub's Tests check
  has passed (never while red or running), then Actions → Release → Run workflow on `main` (tags `v<version>`, signs,
  publishes).
- **Sessions on the owner's PC** (local keystore): pull `main` first, commit straight to `main`, run
  `./gradlew testDebugUnitTest verifyRoborazziDebug assembleRelease`, check the certificate, then
  `gh release create v<version>` with both APKs and `release-notes/<version>.md` as notes. (The Release workflow only
  starts by hand.)
- Screenshot tests run in UTC with English formats and ignore invisible colour differences (`app/build.gradle.kts`,
  `ScreenshotOptions.kt`), so reference pictures pass, and may be re-recorded, on GitHub's Linux machines and the PC.

## Building on the owner's PC
- The practical notes (setup, checks, what must change together, gotchas) are in `docs/DEVELOPING.md`: read it first.
- Use JDK 18 (`C:\Program Files\Java\jdk-18.0.2`); newer JDKs are too new for this Gradle.
- The build folder is `%LOCALAPPDATA%\mtgtrader-build` (derived from `LOCALAPPDATA` in the root `build.gradle.kts`).
  VS Code's Java extension can lock it; a separate copy of the code needs its own `LOCALAPPDATA`.
- Never edit source files with PowerShell `Get-Content | Set-Content`: it garbles ·, —, €. Use an editor tool or
  Python with UTF-8.

## Website
`web/` is the website at mtgtrader.vercel.app (Next.js on Vercel; see `web/README.md`). It edits the app's Nextcloud
sync file as one more device.
- When the app's sync format (`Sync.FORMAT`) or its synced fields change, update `web/` in the same release and refresh
  the shared sample files (how: `web/README.md`). Changes to `web/` also run `npm test` and `npm run typecheck` there.
- Website-only changes need no app version or release: commit to `main` (or merge the pull request) and Vercel
  deploys `web/` by itself; then check `https://mtgtrader.vercel.app/api/health`. Mention website changes in the next
  app release notes only when they matter to the app.
- Vercel's secrets (`SESSION_SECRET`, `NEXTCLOUD_PASS`, `CRON_SECRET`) and the owner's Cloudflare rules: don't print or
  change them without asking, like the signing secrets.

## MTG Trader connector (MCP)
Claude and Vibe both have the owner's MTG Trader connector: read-only access to their decks, collection and wishlist as
last synced (how it works: `web/README.md`, "Claude connector").
- Use it for questions about the owner's own cards and decks instead of guessing or asking them.
- It can't change anything, and it isn't a source for card text or rules (use Scryfall and the Comprehensive Rules).
- Automated tests never use it or the internet: save a fixed copy of the deck data they need.
- Never put its address (it holds a key) or the owner's collection, wishlist, prices or trades in code, commits or pull
  requests. Don't make a new address on the website: that disconnects every assistant using the old one.

## Another assistant working on its own
The owner may carry on with another assistant (for example Cline, on the PC or in VS Code) instead of Claude Code.
The same agreement applies, with these differences:
- Work on a branch `<assistant>/<short-topic>` (for example `cline/<short-topic>`) made from an up-to-date `main`,
  never straight on `main`.
- Release only by the pull request route (see Releases, "Cloud sessions"): open a pull request, merge it once GitHub's
  Tests check has passed, then Actions → Release → Run workflow on `main`. Never build a release with the PC's own
  signing key and never open its files (see "Still ask first").
- Run the website's `npm test` and `npm run typecheck` yourself when `web/` changed (GitHub's Tests check runs them
  too since 2026-11-13, but only after pushing).
- If the owner says Claude Code will review the work, stop after committing on the branch and name the branch.
- Never run two assistants on the same copy of the code at the same time.

## Delegated work
If you're working from a brief given by another session (a helper such as DeepSeek or Mistral), follow the brief: work
only in your own copy of the code; don't commit, merge, release, change versions or touch signing. The session that
delegated does that after reviewing your work.
- After a green light, Opus may hand jobs to helpers on its own judgment (`/delegate`: through Vibe on the owner's
  Mistral subscription, Mistral 5 Flash first and DeepSeek second; DeepSeek on OpenCode Go and the free opencode
  models only as backup; never Sonnet, Haiku or other Claude models, owner 2026-12-17); the plan lists each job with its helper, so the green
  light covers that choice.
- When the owner uses `/deepseek`, DeepSeek does all the execution work. Opus sends failed work back for at most three
  revision rounds; if it still fails, or OpenCode Go is down or over its limit, Opus fixes or does the work itself.

## After a release
The owner clears the conversation after every release. Before the final report, make sure everything worth keeping is
in the repository: work committed and merged, `TODO.md` up to date (shipped, still open), and
`docs/health-check-instructions.txt` holding the full current health check text. The weekly routine reads that file
from `main` itself (since 2026-11-05), so a pushed change is all it needs; say in the report what the check gained.
After every release or website change, also rewrite the "Right now" section at the top of `TODO.md` (where things
stand, what waits on the owner, what is expected to look odd), so the next session starts from it.

---
**For AI assistants:** Keep `AGENTS.md` identical to this file; when either changes, update the other and commit both
together.
