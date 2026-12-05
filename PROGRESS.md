# Progress

Phases from the spec. Each ends with something usable on the phone.

## Phase 1 — Skeleton  ✅ (2026-12-05)
- Compose + Material 3 app, Hilt, single activity, edge-to-edge
- Room schema v1: `books`, `bookmarks`, `highlights`, `reading_sessions` (FKs cascade on book delete; `fileHash` unique)
- Theme tokens from the canvas (dark/light chrome, 4 page themes, fallback cover palette), Geist bundled
- Library screen: header with Search / Import, empty state, 3-column shelf grid with typographic covers (ready for Phase 2)
- Unit tests: shelf labels (`New` / `62%` / `Finished`)

## Phase 2 — Import + shelf  ✅ verified on phone (2026-12-05)
- Readium 3.3.0 importer (`data/importer/ReadiumBookImporter.kt`): stream-copy + SHA-256, dedupe, parse title/author/language/cover, cover → JPEG ≤1200px; invalid files leave nothing behind
- `ImportController`: one import at a time (mutex), results on a buffered channel so cold-start "Open with" snackbars aren't lost
- Intents: VIEW (epub, octet-stream *.epub), SEND, SEND_MULTIPLE → MainActivity → ImportController
- Library: + picker (multi), snackbars (Added *Title* · Open / Already on your shelf / Not a valid EPUB), Coil covers with typographic fallback, Continue Reading hero (% only until Phase 3), filter segments + Sort menu, long-press sheet (Details, Mark finished/unread, Delete w/ confirm)
- "Mark as unread" resets progress and saved position
- Tests: 21 unit tests (shelf labels, shelf query, repository delete/status, importer helpers)
- Verified on phone: picker, VIEW and SEND imports with covers; invalid and duplicate messages; Details; mark finished + Finished filter; Title sort; delete removes row, epub and cover
- Fix from device test: newest snackbar replaces the current one (they used to queue behind a 10 s "Added")
- Not yet seen on device: Continue Reading hero (needs a READING book → Phase 3), browser download "Open with" from Chrome

## Phase 3 — Reader core  ✅ verified on phone (2026-12-05)
- `reader/ReaderEngine.kt` contract; Readium impl in `reader/readium/` (host fragment survives rotation/process death; WebViews painted page colour → no white flash)
- Tap thirds → prev / overlay / next (instant, no slide); swipes are Readium's
- Position: debounced 500 ms + flush on pause, written from the app scope; resume via `goTo` — verified: turn pages, force-kill, reopen → same page
- New books skip a cover-only/blank first item (Frankenstein opens on its title text, not the cover image)
- Chapter titles from the TOC when Readium's locator has none (Gutenberg uses #fragment hrefs)
- Immersive reading, sepia page, footer "chapter · %", minimal overlay (back, title/author, chapter · %), reading sessions recorded (≥5 s and ≥1 page)
- Launcher icon from the canvas logo (adaptive + monochrome)
- Known: one TOC title per file (multi-chapter files show the first); font size 1.1× is a guess to check against the canvas

## Phase 4 — Kindle polish  ⏭ next
- [ ] Aa sheet with live prefs (font Literata/Source Serif/Atkinson bundled, size, line height, margins, justify, theme, brightness) persisted in DataStore
- [ ] Full overlay: scrubber with chapter ticks, bookmark toggle, Contents / Aa / search buttons (canvas: ReaderOverlay)
- [ ] Contents sheet: Chapters (current marked) · Bookmarks · Highlights tabs
- [ ] "12 min left in chapter" from reading_sessions speed (Library hero + footer)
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
