# PageOS for Mac — port plan

Hand-off plan for building the Mac version of PageOS. Read this whole file, then `CLAUDE.md`, `PROGRESS.md` and the Android contracts it points to before writing code.

## 1. Goal

A native-feeling Mac reader with the same promise as the Android app: drop an EPUB in, it lands on the shelf with its cover, open it and read with a Kindle feel. Fully offline, one person, one Mac (Apple Silicon, M-series).

**v1 scope** = parity with Android v1 (phases 1–5 in `PROGRESS.md`) plus the things a Mac reader must have:

| Area | Android v1 (already built) | Mac v1 |
|---|---|---|
| Import | picker, share sheet, "Open with" | Open panel (⌘O), drag-and-drop onto the window or Dock icon, Finder "Open With PageOS", Share menu |
| Shelf | grid, covers, Continue Reading, filters, sort, long-press menu | same, plus a sidebar for filters and a right-click menu |
| Reading | tap thirds, swipe, immersive, resume, skip cover page | arrow keys / space / trackpad swipe / click margins, full screen, resume, **single page by default** (two-page spread only as an Aa option) |
| Settings | Aa sheet: font, size, spacing, margins, justify, 4 themes, brightness | Aa popover (no brightness), ⌘+ / ⌘− / ⌘0 for size, trackpad pinch for size |
| Navigation | overlay, scrubber with chapter ticks, contents, bookmarks | toolbar and scrubber shown on mouse move, contents sidebar (⌘⌥S), bookmarks (⌘D) |
| Tools | highlights, notes, define, search | same; **Define uses the macOS system dictionary (offline)**; search with ⌘F |

**Non-goals for Mac v1:** iCloud, PDF/MOBI (they follow the Android "universal reader" phase), DRM'd books, App Store release.

## 2. Approach (decide with a 1-day spike first)

The Android app works because a mature engine (Readium) paints the page and we own everything around it. Keep that rule on Mac. **Do not write a paginator.**

### Recommended: SwiftUI app on Mac Catalyst with the Readium Swift Toolkit
- Readium has a Swift toolkit with the same model as the Kotlin one (Publication, Locator, EPUB navigator, decorations, search, preferences). Its navigator is UIKit-based, so it needs **Mac Catalyst** (UIKit on Mac), not a pure AppKit target.
- UI in SwiftUI (Catalyst, "Optimize for Mac" idiom), with the Readium navigator wrapped in `UIViewControllerRepresentable`.
- Bonus: the same target later becomes an iPad/iPhone app almost for free.

### Spike (do this first, ~1 day, throwaway branch)
Build the smallest Catalyst app that:
1. opens a Gutenberg EPUB with the Readium Swift streamer;
2. shows it paginated in the EPUB navigator, turns pages with arrow keys and a trackpad swipe;
3. reads `currentLocation`, re-opens at a saved Locator;
4. applies preferences (font size, theme colours) live;
5. draws one highlight decoration and gets a tap on it;
6. runs `search` and gets hits.

**Gate:** if all six work on Catalyst, continue with this plan. If the navigator is unusable on Catalyst (broken input, rendering, crashes), switch to the fallback and tell the user before building further.

### Fallback: native macOS SwiftUI + Readium TypeScript navigator in a WKWebView
Same app structure, but the page is rendered by Readium's TypeScript navigator (`readium/ts-toolkit`) bundled into the app and loaded in a `WKWebView`; Swift talks to it over a small JS bridge that implements the same `ReaderEngine` protocol. More glue, same product.

**Rejected:** Compose Multiplatform/desktop (the Readium Kotlin navigator is Android-only, so we'd have to write our own engine), Electron (heavy, not Mac-native), our own CSS-columns paginator (the trap the spec warns about).

## 3. Architecture (mirror Android)

Same layering as Android, so the two apps stay easy to compare:

```
apple/
  project.yml                 XcodeGen spec (generate the .xcodeproj; never hand-edit pbxproj)
  PageOS/
    App/                      @main App, scenes (Library window, Reader windows), menus/commands
    Data/                     GRDB database, repositories, importer, settings, reading speed
    Reader/
      ReaderEngine.swift      protocol — the only thing screens use
      Readium/                the only code that imports Readium
    UI/
      Theme/                  tokens (copy of Android Tokens.kt), fonts
      Library/                grid, sidebar, book menu, import
      Reader/                 reader view, overlay/toolbar, contents sidebar, Aa popover, search, define, highlights
    Resources/                fonts (same OFL files as Android), Assets (app icon from docs/logo.svg)
  PageOSTests/                XCTest: pure logic (labels, query, speed, mapping)
```

### ReaderEngine protocol (port of `app/src/main/java/app/pageos/reader/ReaderEngine.kt`)
Port the Kotlin contract one-to-one, using Swift equivalents (`AsyncStream`/Combine publishers for flows):
- `location` (current `BookLocation`), `tableOfContents`, `page` (index/count in chapter), `hasSelection`
- `open(fileURL, at:)`, `goTo(BookLocation)`, `goTo(TextAnchor)`, `goToProgression(_)`, `next()`, `prev()`
- `applyPrefs(ReaderPrefs)`, `setHighlights([HighlightMark])`, `highlightTaps`, `selectionRequests`, `clearSelection()`
- `search(query) -> AsyncStream<[SearchHit]>`
- `pinch` becomes trackpad magnification, handled in the UI layer; the engine never changes the font itself (same rule as Android).

### Data model (keep it identical to Android)
- SQLite via **GRDB**, same four tables and columns as Android Room schema v1: `books`, `bookmarks`, `highlights`, `reading_sessions` (see `app/schemas/app.pageos.data.db.PageOsDatabase/1.json`).
- `books.lastLocator`, `bookmarks.locator` and `highlights.locator` hold the **same JSON** as Android (`BookLocation` / `TextAnchor`; see `ReaderEngine.kt`). Both apps use Readium hrefs, so a future export/sync between phone and Mac is a copy, not a migration.
- Files in `~/Library/Containers/<bundle id>/Data/Library/Application Support/PageOS/books/<id>.epub` and `covers/<id>.jpg` (sandboxed app). SHA-256 duplicate check as on Android.
- Reader settings in `UserDefaults` (global, not per book), same fields as Android `ReaderPrefs` minus brightness.

## 4. Look and feel

Source of truth for look: the design canvas (link in `CLAUDE.md`, owner-only) and `app/src/main/java/app/pageos/ui/theme/Tokens.kt`. Copy the token values exactly:

- Chrome dark `#0A0A0A` bg, `#EDEDED` fg, `#8A8A8A` muted, `#161616` surface, `#2E2E2E` selected; light chrome equivalents in `Tokens.kt`. App chrome follows the system appearance; the reading page follows its own theme.
- Page themes: White `#FFFFFF/#1A1A1A`, Sepia `#F4ECD8/#3B2E22`, Dark `#0A0A0A/#D9D6CF`, Black `#000000/#B8B8B8`.
- Fonts: Geist for chrome; Literata (default), Source Serif 4, Atkinson Hyperlegible for reading (files in `app/src/main/assets/fonts/` and `app/src/main/res/font/`).
- Highlights drawn behind the text (multiply on light pages, lifted tint on dark); selection colours per theme as opaque mixes (values in `reader/readium/HighlightStyle.kt`).
- Minimal: no cards, no shadows, thin stroke icons (SF Symbols with `.light`/`.regular` weight are fine on Mac).

Mac-specific:
- **Library window:** sidebar (All / Reading / Unread / Finished, sort), cover grid that reflows with window width, Continue Reading row on top. Toolbar: search, +.
- **Reader window:** phone-shaped by default: opens at 450×800 pt and keeps a 9:16 ratio on resize (user decision 2026-12-06; Catalyst has no aspect-ratio API, so set `NSWindow.contentAspectRatio` from a small AppKit bundle). One window per book (⌘-click a cover opens another). Chrome hidden while reading; moving the mouse reveals a slim toolbar (back to library, title, bookmark, contents, Aa, search) and the bottom scrubber, which fade out after ~2 s. Full screen (⌃⌘F) is the "immersive" mode.
- **Spread:** single page by default (Readium `columnCount = .one` for reflowable books, `spread = .never` for fixed layout; the line length is capped so wide windows don't get long lines). Two-page spread is an opt-in Aa toggle (user decision 2026-12-06).
- **Define:** selection context menu → Define shows a popover with the **system dictionary** (offline: `DCSCopyTextDefinition`, or the system "Look Up" panel). No network needed on Mac.

### Keyboard and trackpad
| Action | Input |
|---|---|
| Next / previous page | → / ←, Space / ⇧Space, trackpad two-finger swipe, click right/left margin |
| Text size | ⌘+ / ⌘− / ⌘0, trackpad pinch (same "Text N%" pill as Android, applied on release) |
| Contents | ⌘⌥S |
| Bookmark page | ⌘D |
| Search in book | ⌘F, ⌘G next hit |
| Highlight selection | ⌘⇧H |
| Back to library | ⌘[ or ⌘L |
| Open EPUB | ⌘O |

## 5. Milestones

Each one ends with something that runs on the Mac. Commit at the end of each and update a Mac section in `PROGRESS.md`.

0. **Spike** (section 2): go / no-go on Catalyst + Readium Swift.
1. **Skeleton:** XcodeGen project, Catalyst target, GRDB schema (4 tables), tokens and fonts, empty Library window, app icon from `docs/logo.svg`. Builds with `xcodebuild` from the CLI.
2. **Import + shelf:** ⌘O, drag-and-drop, Finder "Open With" (UTType `org.idpf.epub-container`), copy to Application Support, SHA-256 dedupe, metadata and cover via Readium, grid, Continue Reading, filters/sort, right-click menu (details, mark finished/unread, delete), "Added *Title*" toast.
3. **Reader core:** `ReaderEngine` + Readium implementation, reader window, keys/swipe/margin clicks, skip cover-only first page, save position debounced 500 ms and on window close/app quit, resume, footer "chapter · %". Test: open, turn 5 pages, quit, reopen → same page.
4. **Polish:** Aa popover (font, size, spacing, margins, justify, theme) applied live, pinch + ⌘+/− size, toolbar/scrubber with chapter ticks, contents sidebar, bookmarks, time left from reading sessions, optional spread toggle (default single page), full screen.
5. **Tools:** selection menu (Highlight / Define / Copy), highlight colours + notes + list, system-dictionary Define popover, ⌘F search grouped by chapter.

## 6. Engineering rules

- Swift 6, SwiftUI, Mac Catalyst. Swift Package Manager for Readium Swift Toolkit (latest 3.x) and GRDB.
- `xcodegen generate` then `xcodebuild -scheme PageOS -destination 'platform=macOS,variant=Mac Catalyst' build test` must pass before every commit.
- Only `Reader/Readium/` imports Readium. Views talk to view models; view models talk to `ReaderEngine` and repositories.
- Pure logic (shelf labels, sort/filter, reading speed, time-left label, search grouping, locator mapping) goes in small functions with XCTest coverage. Port the Android unit tests as the spec for them (`app/src/test/...`).
- Verify every Readium Swift API against the actual package source in the SPM checkout; don't trust memory or old blog posts (3.x changed a lot from 2.x).
- Sandbox on: user-selected files read-only, app's own container for the library.
- Signing: "Sign to Run Locally" for development. Distribution outside the Mac needs a paid Developer ID and notarization: ask the user before setting that up.

## 7. Verification

- Unit tests for all pure logic.
- After each milestone, run the app and check the milestone's list by hand or with screenshots (`screencapture -l <windowid>`). Test books: Project Gutenberg EPUBs (Meditations #2680, Walden #205, Frankenstein #84). Never commit books or screenshots of copyrighted covers.
- Release check: archive a Release build and repeat import → open → resume → define on it.

## 8. Risks and open questions

| Risk / question | Plan |
|---|---|
| Readium Swift navigator on Catalyst (input, rendering, text selection menus) | The milestone-0 spike decides; fallback in section 2 |
| Catalyst looking "iPad-ish" | Use the Mac idiom ("Optimize for Mac"), native menus and commands, toolbar, sidebar |
| Trackpad pinch competing with WKWebView zoom | Disable web zoom; handle magnification above the navigator, as Android does with its pinch layer |
| System dictionary API availability under Catalyst | If `DCSCopyTextDefinition` isn't usable, fall back to `UIReferenceLibraryViewController`, then to the same dictionaryapi.dev lookup Android uses |
| Repo layout | Recommended: `apple/` folder in this repo, so docs, design tokens, fonts and schema stay shared. Ask the user if they prefer a separate repo |
| Sync between phone and Mac | In scope (2026-12-06): see section 9 |

## 9. Sync: phone ↔ Mac and Focus Protocol (decided 2026-12-06)

PageOS rides **Focus Protocol's (FP) existing phone↔Mac pairing** (`focus-protocol/src/sync/`, `mac/server.ts`); it gets no pairing of its own.

**Path:** PageOS phone ⇄ (Android ContentProvider) ⇄ FP phone ⇄ (FP Wi-Fi sync) ⇄ FP Mac server ⇄ (loopback API) ⇄ PageOS Mac.

- **What syncs:** books (matched by `fileHash`; progress, last position, status), bookmarks, highlights, reading sessions; the EPUB files themselves once per hash (FP server gets a file endpoint).
- **Stable ids:** PageOS rows get a `uid` (UUID) so the same bookmark/highlight/session matches on both devices (Room v2 migration). Positions stay the engine-neutral JSON both apps already share.
- **In FP:** new `reading_*` tables added to FP's sync table list (last write wins, deletes as tombstones, sessions append-only). FP's own data rules are untouched.
- **Pages → FP habit, additive only.** Pages read in PageOS are *added* to the FP reading habit (a `count` habit, unit pages) as extra append-only `habit_log` rows (`source = 'auto'`), written once by the device the session happened on. Manual logging for physical books keeps working exactly as today; nothing in FP is replaced. FP only gains a setting: which habit PageOS adds to.
- **Page unit:** Readium positions (~1,024 characters ≈ a paperback page), counted only for forward page turns within a session (TOC/scrubber jumps don't count). Same number on phone and Mac, independent of font size or spread. Stored per session as `positionsRead`.
- **Not in PageOS:** no FP goal display inside PageOS.

Order of work: (1) Mac spike → Mac milestones; (2) PageOS Android: Room v2 (`uid`, `positionsRead`, change log) + exported provider; (3) FP: migration + provider bridge in its Kotlin module + habit picker; (4) FP Mac server loopback API + file transfer; (5) PageOS Mac sync client.

### 9.1 As built (2026-12-07)

- **PageOS (both apps):** schema v2 adds `uid` + `updatedAt` to rows, `positionsRead` to sessions, `sync_tombstones` and `sync_flag`. SQLite triggers stamp every local change and leave a tombstone on delete; while sync applies the other device's rows `sync_flag.applying = 1` and the rows keep their own times (Android `data/sync/SyncSql.kt`, Mac `Sync/SyncSQL.swift`). Apply is newer-wins per row; a new book is imported from its file first; rows of a book whose file hasn't arrived are reported `missing` and come again next time.
- **Wire JSON:** camelCase rows, same on Android (`SyncPayload.kt`), Mac (`SyncStore.swift`) and FP (`src/sync/reading.ts`).
- **Android:** `SyncProvider` (authority `<appId>.sync`, exported) answers only Focus Protocol (`com.tushar.focusprotocol`); its signing key is pinned on first call. `changes?since=` (read), `call("apply")`, `book/<hash>` (read), `incoming/<hash>` (write).
- **FP (branch `pageos-sync`):** schema v22 `reading_book/bookmark/highlight/session`, synced, change time = the row's `updated_at` (so the newer edit wins whichever reaches FP last). New sessions add `positions_read` to the habit in setting `pageosHabitId` (Settings › PageOS) as one `habit_log` row, `source 'auto'`. Phone: `PageosBridge.kt` + `src/sync/pageos.ts` run around each Mac sync (also without a Mac). Mac server: `/api/reading/{push,pull,files,file}` on the loopback, `/sync/reading/{files,file}` on the Wi-Fi; book files in `<FP data>/books/<sha256>.epub`.
- **Mac:** `SyncClient` polls FP every 20 s (and shortly after reading stops); `PAGEOS_FP_URL` points it at a test server.
- **Verified:** FP tests (82, incl. phone⇄Mac with PageOS rows and files), Android unit tests, Mac tests (17), and a live run of PageOS for Mac against FP's new server (push, files, pull of a phone book + highlight + session, pages to the habit on the right day).
- **Not yet:** the phone side runs only while FP is open (no background sync). FP's phone APK and Mac app must be updated together (sync refuses mismatched schemas).
- **Android SQLite has recursive triggers on:** the stamp triggers guard themselves (`NEW.updatedAt <= OLD.updatedAt`, and always move it forward).

