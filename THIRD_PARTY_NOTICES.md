# Third-party notices

PageOS's own code is MIT-licensed (see `LICENSE`). It bundles or depends on the following.

## Bundled in the apps

| Component | License | Where |
|---|---|---|
| Literata | SIL OFL 1.1 | `app/src/main/assets/fonts/literata*.ttf` |
| Source Serif 4 (Adobe) | SIL OFL 1.1 | `app/src/main/assets/fonts/source-serif-4*.ttf` |
| Atkinson Hyperlegible (Braille Institute) | SIL OFL 1.1 | `app/src/main/assets/fonts/atkinson-hyperlegible-*.ttf` |
| Geist (Vercel) | SIL OFL 1.1 | `app/src/main/res/font/geist.ttf` |

The Mac app bundles the same four fonts (`apple/PageOS/Resources/Fonts/`).

The SIL Open Font License 1.1 text: https://openfontlicense.org/open-font-license-official-text/

## Libraries

| Library | License |
|---|---|
| Readium Kotlin Toolkit (readium-shared, -streamer, -navigator) | BSD 3-Clause |
| Readium Swift Toolkit (Mac app) | BSD 3-Clause |
| GRDB.swift (Mac app) | MIT |
| Readium Swift's dependencies: ZIPFoundation, Zip, SwiftSoup, Fuzi, DifferenceKit, SQLite.swift | MIT |
| Readium Swift's dependencies: GCDWebServer (Readium fork) | BSD 3-Clause |
| Readium Swift's dependencies: CryptoSwift | zlib-style (CryptoSwift license) |
| AndroidX (Core, Activity, Fragment, Lifecycle, Navigation, Room, DataStore), Jetpack Compose, Material 3 | Apache 2.0 |
| Dagger / Hilt | Apache 2.0 |
| Coil 3 | Apache 2.0 |
| kotlinx.coroutines, kotlinx.serialization, Kotlin stdlib | Apache 2.0 |
| Android desugar_jdk_libs | GPL 2.0 with Classpath Exception |

## Services

Dictionary lookups call the Free Dictionary API (https://dictionaryapi.dev); definitions come from Wiktionary (CC BY-SA 3.0).
