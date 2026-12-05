# Progress

Phases from the spec. Each ends with something usable on the phone.

## Phase 1 — Skeleton  ✅ (2026-12-05)
- Compose + Material 3 app, Hilt, single activity, edge-to-edge
- Room schema v1: `books`, `bookmarks`, `highlights`, `reading_sessions` (FKs cascade on book delete; `fileHash` unique)
- Theme tokens from the canvas (dark/light chrome, 4 page themes, fallback cover palette), Geist bundled
- Library screen: header with Search / Import, empty state, 3-column shelf grid with typographic covers (ready for Phase 2)
- Unit tests: shelf labels (`New` / `62%` / `Finished`)
- Not yet on the phone: no device was connected. Run `./gradlew installDebug` once adb sees it.

## Phase 2 — Import + shelf  ⏭ next
- [ ] Add Readium (`readium-shared`, `readium-streamer`) — decide submodule vs Maven first (spec wants a submodule for patching; Maven is fine until we need to patch)
- [ ] Import: SAF file picker on `+`, `ACTION_SEND` share target, `ACTION_VIEW` "Open with" for `application/epub+zip`
- [ ] Copy to `filesDir/books/<id>.epub`, SHA-256 dedupe, parse title/author/language/cover off the main thread
- [ ] Invalid file → delete copy, snackbar "Not a valid EPUB"; success → snackbar "Added *Title*" with Open
- [ ] Coil for real covers; Continue Reading hero (cover, %, time left)
- [ ] Sort (recent/title/author), filter (reading/unread/finished), long-press menu (details, mark finished, delete)

## Phase 3 — Reader core
## Phase 4 — Kindle polish
## Phase 5 — Reading tools
## Phase 6 — Optional (PDF, stats export)

## Open questions (from spec)
- Name: keep PageOS?
- Page turn: instant tap + slide on swipe, or curl?
- Default font: Literata or Source Serif 4? (canvas uses Literata)
- Auto-import from Downloads, or manual only?

## Notes
- Page theme hexes: canvas values used (sepia ink `#3B2E22`, dark `#0A0A0A`/`#D9D6CF`, black ink `#B8B8B8`); spec checklist lists slightly different ones.
- Geist font (`res/font/geist.ttf`) is SIL OFL 1.1.
