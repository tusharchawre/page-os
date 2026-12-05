<p align="center">
  <img src="docs/logo.svg" width="96" alt="PageOS logo">
</p>

<h1 align="center">PageOS</h1>

<p align="center">
  A native Android EPUB reader with a Kindle feel.<br>
  Drop in a file, it lands on your shelf with its cover, tap and read. No account, no cloud, no waiting for “Send to Kindle”.
</p>

<p align="center">
  <img src="docs/screenshots/strip.jpg" alt="Library, reading page, reader overlay and display settings" width="100%">
</p>

## Why

Sending a book to a Kindle means downloading it, emailing it and waiting for a sync that sometimes never arrives. PageOS goes from file to first page in about a second, entirely on the phone.

An earlier attempt (Expo + epub.js in a WebView) died on black screens, swallowed taps and lost reading positions. PageOS is a native Kotlin app instead, with the page rendering handed to the [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit), which powers 100+ reading apps.

## Features

**Library**
- Import from the file picker, the share sheet, or “Open with PageOS” from a browser download or file manager
- Real covers pulled from the EPUB, with a typographic cover when a book has none
- Duplicate detection (SHA-256), invalid files rejected cleanly
- Continue Reading, filters (Reading / Unread / Finished), sort by recent, title or author
- Long-press a book for details, mark finished/unread, or delete

**Reading**
- Paginated, full-screen, no chrome: tap the right/left third to turn, swipe, tap the centre for the overlay
- Opens on the first real page (skips cover-only pages) and resumes exactly where you left off, even after the app is killed
- Four page themes (White, Sepia, Dark, Black), bundled fonts (Literata, Source Serif 4, Atkinson Hyperlegible), size, line spacing, margins, justification and brightness, all applied live
- Pinch the page to resize text
- “12 min left in chapter”, worked out from your own reading speed
- Scrubber with chapter ticks, table of contents, bookmarks

**Reading tools**
- Long-press a word: Highlight · Define · Copy
- Highlights in four colours with notes, listed per book
- Dictionary lookups (online, via [Free Dictionary API](https://dictionaryapi.dev))
- Full-text search across the book, grouped by chapter

<table>
  <tr>
    <td><img src="docs/screenshots/library.jpg" alt="Library" width="220"></td>
    <td><img src="docs/screenshots/contents.jpg" alt="Contents" width="220"></td>
    <td><img src="docs/screenshots/define.jpg" alt="Dictionary" width="220"></td>
  </tr>
  <tr>
    <td align="center">Library</td>
    <td align="center">Contents</td>
    <td align="center">Long-press → Define</td>
  </tr>
</table>

## Install

PageOS isn't on the Play Store. Either build it yourself (below) or grab an APK from [Releases](../../releases) if one is published, then allow installs from your browser or file manager.

Requires Android 8.0 (API 26) or newer. DRM-protected books (Kindle, Play Books purchases) can't be opened. Public-domain EPUBs from [Project Gutenberg](https://www.gutenberg.org) and [Standard Ebooks](https://standardebooks.org) work great.

## Build

You need JDK 17 and the Android SDK (platform 36).

```sh
git clone https://github.com/tusharchawre/page-os.git
cd page-os
./gradlew assembleDebug testDebugUnitTest   # build + unit tests
./gradlew installDebug                      # install "PageOS dev" on a connected phone
```

Release builds are R8-minified and signed with a key read from a local, untracked `keystore.properties`:

```properties
storeFile=/absolute/path/to/your-release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Without that file `assembleRelease` still builds, just unsigned.

## How it's built

| Layer | Choice |
|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3 (heavily themed) |
| EPUB engine | Readium Kotlin Toolkit 3.3 (streamer + navigator) |
| Storage | Room (books, bookmarks, highlights, reading sessions) and DataStore for reader settings; books and covers in app-private storage |
| DI / architecture | Hilt, MVVM, Kotlin Flows, single activity, Navigation Compose |
| Images | Coil 3 |

The reader talks to Readium only through a small [`ReaderEngine`](app/src/main/java/app/pageos/reader/ReaderEngine.kt) interface (open, go to, next/previous, apply settings, position as a Flow). Screens and ViewModels never touch Readium directly, so the engine can be patched, forked or swapped without touching the app. Reading positions are stored engine-neutral (chapter, progress within it, a short text snippet), never as page indexes.

```
app/src/main/java/app/pageos/
  data/            Room entities + DAOs, repositories, importer, reader settings, dictionary
  reader/          ReaderEngine contract; readium/ is the only Readium-backed code
  ui/library/      shelf, import, book menu
  ui/reader/       reading screen, overlay, contents, Aa sheet, search, dictionary, highlights
  ui/theme/        colour tokens, typography
```

[PROGRESS.md](PROGRESS.md) has the phase-by-phase log, known limits and what's next.

## Roadmap

- More formats: PDF, comics (CBZ), and MOBI/AZW3/FB2 converted to EPUB inside the app
- Brief highlight of the matched word after jumping to a search result
- Reading stats

## Credits & licenses

PageOS is released under the [MIT License](LICENSE). It builds on:

- [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit) — BSD 3-Clause
- Fonts, all under the SIL Open Font License 1.1: [Literata](https://github.com/googlefonts/literata), [Source Serif 4](https://github.com/adobe-fonts/source-serif), [Atkinson Hyperlegible](https://www.brailleinstitute.org/freefont/), [Geist](https://github.com/vercel/geist-font)
- AndroidX, Jetpack Compose, Hilt/Dagger, Coil, kotlinx.serialization — Apache 2.0

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Screenshots show public-domain books from Project Gutenberg; no books are included in this repository.
