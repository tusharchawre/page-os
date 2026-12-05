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

## Phase 4 — Kindle polish  ✅ verified on phone (2026-12-06)
- Aa sheet (ui/reader/aa): font (Literata / Source Serif 4 / Atkinson, bundled OFL), size, line spacing, margins, justify, 4 page themes, brightness (Auto or manual); live behind the sheet; prefs global in DataStore (`data/prefs/ReaderPrefsRepository`)
- Pinch on the page → "Text N%" pill, font scale written on release (engine `PinchFrameLayout`) — not testable over adb (single pointer); try it by hand
- Overlay per canvas: back/title/bookmark toggle, "Chapter · N min left" + %, scrubber with chapter ticks (jump on release), Contents / Aa / Highlights
- Contents sheet: Chapters (current marked, %), Bookmarks (tap jumps, long-press deletes), Highlights (empty until Phase 5)
- Time left in chapter from reading_sessions speed (book → all books → 1.2 min/page)
- Verified: Aa theme/size live with position kept across re-flow, Contents jump, bookmark add + list
- Fixed on device: overlay tool buttons had no accessibility labels

## Phase 5 — Reading tools  ✅ verified on phone (2026-12-06)
- Long-press → our selection menu: Highlight · Define · Copy (engine `SelectionMenu`); Back clears a selection instead of leaving the book
- Highlights: 4 colours (stored opaque, engine owns alpha), drawn behind the text (multiply on light pages, lifted tint on dark); tap → sheet (colour, note, copy, delete); Contents → Highlights tab (tap jumps, long-press edits)
- Selection colours per theme (opaque pre-mixed hex — Readium's css.Color only takes #RRGGBB); handles neutral #8A8A8A; theme change rebuilds the navigator at the same spot
- Define: dictionaryapi.dev sheet (phonetic, meanings, examples), offline/not-found states, "Look up in another app"
- Search: full-screen, results grouped by chapter with bolded match, tap jumps to the page
- Known: no temporary mark on the search hit after jumping; pinch still only hand-tested

## Release  ✅ (2026-12-06)
- Signed release (R8-minified, 6 MB) installed on the phone as "PageOS" (app.pageos); debug builds install beside it as "PageOS dev" (app.pageos.debug)
- Smoke-tested release: picker import + cover, open, page turns, overlay, resume after kill, selection menu, Define

## Phase 6 — Optional (PDF, stats export)

## Later — universal reader (requested 2026-12-06, after v1)
Goal: one app for any ebook format, not just EPUB.
- PDF: Readium's PDF navigator (`readium-adapter-pdfium` or the Android PdfRenderer adapter) behind the same `ReaderEngine` interface; fixed layout, so pinch zooms the page instead of the text
- CBZ/CBR comics: Readium image navigator (CBZ built in; CBR needs an unrar step)
- MOBI/AZW3 (DRM-free): Readium can't open them → convert to EPUB on import **inside the app** (e.g. libmobi via JNI). Decision 2026-12-06: everything happens in the app, no Mac/Calibre step.
- FB2, TXT, DOCX: convert to EPUB on import
- Import, shelf, DB and the importer's `ImportResult` already go through one place (`BookImporter`). Each format plugs in there, plus a format column in `books` (schema v2 migration)

## Open questions (from spec)
- Name: keep PageOS?
- Page turn: instant tap + slide on swipe, or curl?
- Default font: Literata or Source Serif 4? (canvas uses Literata)
- Auto-import from Downloads, or manual only?

## Notes
- Decision (2026-12-06): the long-press dictionary may use the internet (dictionaryapi.dev) with an "other app" fallback; everything else stays offline.
- Page theme hexes: canvas values used (sepia ink `#3B2E22`, dark `#0A0A0A`/`#D9D6CF`, black ink `#B8B8B8`); spec checklist lists slightly different ones.
- Geist font (`res/font/geist.ttf`) is SIL OFL 1.1.
