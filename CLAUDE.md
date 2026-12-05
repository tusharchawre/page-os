# PageOS

Native Android (Kotlin) EPUB reader with a Kindle feel. Fully offline, one person, one phone.

- **Spec (source of truth for scope):** https://claude.ai/artifact/VjFzmqgRZNUXCBxNSbkQ5J
- **Design canvas (source of truth for look):** https://claude.ai/artifact/E3nCvXT96AuVs27F4kPhCQ
- **Progress / next steps:** `PROGRESS.md` — read it first, update it at the end of each phase.

## Rules
- Kotlin + Compose only. No JS, Expo or bun in this project.
- Screens talk to ViewModels, never to Readium. Readium sits behind the `ReaderEngine` interface (Phase 3).
- Positions are saved as engine-neutral JSON (chapter href, progression, text snippet). Never index-based starts.
- Colours/type come from `ui/theme/Tokens.kt`, which mirrors the design canvas. Where the spec's hex values differ from the canvas, the canvas wins (spec: "the design chat owns their look").
- Room schema changes: bump the DB version and add a migration; schemas are exported to `app/schemas/`.

## Commands
```sh
./gradlew assembleDebug testDebugUnitTest   # build + unit tests
./gradlew installDebug                      # to the phone (adb over USB/Wi-Fi)
~/Library/Android/sdk/platform-tools/adb devices
```
**Gradle gotchas (this Mac):** run Gradle outside the Claude Code sandbox (`dangerouslyDisableSandbox`) — inside it the JVM has no network, and a daemon started there poisons later builds (`pkill -f GradleDaemon` to recover). The wrapper can't download Gradle itself (Java times out on GitHub's redirect); `~/.gradle/wrapper/dists/gradle-8.14.3-bin/` was seeded by hand.
Toolchain is pinned by Readium 3.3.0 (Kotlin 2.3 metadata, compileSdk 36, desugaring). Readium 3.4 needs compileSdk 37; Hilt ≥2.59 needs AGP 9.

**On-phone testing:** phone (I2011) over Wi-Fi adb. Drive the UI with `tools/tap.sh "<regex>"` (`LONG=1` for long-press): it refuses to tap unless PageOS is in front, no call is active, and the node belongs to PageOS — a raw `adb shell input tap` once answered an incoming call. Screenshot: `adb exec-out screencap -p > s.png && sips -Z 500 s.png --out s.png`. Test EPUBs are in `/sdcard/Download` (Gutenberg: Meditations, Walden, Frankenstein) and in the app's `cache/in/` for `am start -a VIEW -d file://…` imports.

JDK 17 (Homebrew), Android SDK at `~/Library/Android/sdk` (platform 36). Versions live in `gradle/libs.versions.toml`.

## Layout
```
app/src/main/java/app/pageos/
  PageOsApp.kt, MainActivity.kt   Hilt app, single activity
  data/db/                         Room entities, DAOs, database
  data/                            repositories, small pure helpers
  di/                              Hilt modules
  ui/theme/                        tokens, Geist font, PageOsTheme
  ui/icons/                        stroke icons drawn to match the canvas
  ui/library/                      Library screen + ViewModel
```
