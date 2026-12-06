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

## Sync: phone ⇄ Mac ⇄ Focus Protocol  ✅ live (2026-12-07)

Design and details: `docs/MAC_PORT.md` §9 / §9.1. PageOS rides Focus Protocol's pairing; books (with their EPUB files), positions, bookmarks, highlights and sessions sync both ways, newer wins; pages read are *added* to one FP count habit (Settings › PageOS in FP). Code: Android `data/sync/`, Mac `apple/PageOS/Sync/`, FP `src/sync/reading.ts` + `pageos.ts` (merged to FP main, FP 1.4.0).

**Deployed 2026-12-07:** PageOS release (Room v2) and FP 1.4.0 (`eas build --local`, EAS key) on the phone over Wi-Fi adb; FP on the Mac via `bun mac/build-app.ts --install` (schema 22); reading habit = FP's "Read". First sync carried the phone's 3 books (files included) and sessions to PageOS on the Mac. The Mac's own test books were removed without tombstones, so nothing was deleted on the phone.

**Verified live:** phone → Mac (3 books + files, positions, sessions) and Mac → phone (Ready Player Two added on the Mac appeared on the phone). The Library shows a spinner while a book arrives.

**Lesson:** Android's SQLite runs with recursive triggers on (the Mac's doesn't). A trigger that updates its own table must stop by itself (`SyncSql.kt`: only while `updatedAt` hasn't moved forward, and always move it forward). The first v2 build failed every book insert and position save on the phone until this was fixed.

**Next:** FP background sync on the phone (expo-background-task, ~15 min, Wi-Fi only, skip when the Mac isn't reachable); today the phone side syncs only while FP is open. FP could pass the book title to PageOS while a file downloads (the phone's spinner says "a book" until then).

## Mac app (apple/) — Catalyst + Readium Swift 3.11.1  ✅ M0–M5 built (2026-12-06)
- M0 spike passed on Catalyst (open, paginate, resume, live prefs, highlight, search); user checked keys/rendering by hand
- Decisions (2026-12-06): **single page by default** (Readium `columnCount = .one`; `spread` only affects fixed layout), two pages is an Aa toggle; **reader window phone-shaped**: opens 450×800, keeps 9:16 (18:16 with two pages) via `NSWindow.contentAspectRatio` reached by KVC, matched by window title (`App/WindowShaper.swift`)
- Library window: sidebar filters with counts + sort, search, cover grid, Continue Reading, right-click menu (Open, Details, Mark finished/unread, Delete), import by ⌘O / + / drag-and-drop / Finder "Open With" (opens the book), "Added *Title* · Open" toast, SHA-256 dedupe, covers → JPEG ≤1200
- Reader window (one per book, restored on relaunch): arrows/space/swipe/edge clicks (Readium `DirectionalNavigationAdapter`), middle click or pointer movement shows chrome (top: library, title, bookmark; bottom: chapter · time left, %, scrubber with chapter ticks, Contents / Search / Aa popovers), footer "chapter · %", skips cover-only first pages, position saved debounced 500 ms + on close/quit
- Aa: theme (4), size (slider, A−/A+, ⌘+/⌘−/⌘0, trackpad pinch with "Text N%" pill), font (Literata / Source Serif 4 / Atkinson, bundled), line spacing, margins, justify, two pages; global prefs in UserDefaults, live in every window
- Tools: selection menu Copy / Look Up (macOS dictionary, offline) / Highlight (⇧⌘H); highlights in 4 colours drawn behind text (multiply on light, lifted on dark), click → editor (colour, note, copy, delete); Contents tabs Chapters / Bookmarks (⌘D) / Highlights; search (⌘F, ⌘G next) grouped by chapter
- Data: GRDB, same 4 tables/columns as Room v1 + `reading_sessions.positionsRead` (Readium positions ≈ paperback pages; the unit for Focus Protocol later); files in ~/Library/Application Support/PageOS/
- Tests: 14 XCTest cases porting the Android pure-logic tests + DB cascade
- Not done yet: Share-menu import, sandbox (off: ad-hoc signed local app), Release archive check, phone↔Mac + Focus Protocol sync (docs/MAC_PORT.md §9)
- Fixed while testing: running as scaled iPad idiom (TARGETED_DEVICE_FAMILY must be set on the target); library window caught the reader's aspect lock; "Open With" dropped when a reader window was in front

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
