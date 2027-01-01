# Nontoon: guide for agents

Read this first. It describes what Nontoon is, the decisions already made, the rules that must never be broken and
where the plan lives (`docs/PLAN.md`).

## 1. What Nontoon is

- **Product:** a small, ad-free video app for Android **car head units (HU)** and phones: search, trending, a
  player with an audio-only mode, and a local watch history. No account, no ads, no tracking.
- **Source of the videos:** the open-source **PipePipeExtractor** library (fork of NewPipeExtractor) reads public
  video pages and streams directly, without the official API and without ads.
- **Owner:** a solo Indonesian developer (same owner as RioSense).
  - **Always reply to the owner in Indonesian**, short and to the point, without repetition.
  - Code, comments, commit messages, README and GitHub releases are in **English**.
- **Status (2026-12-30):** personal use first. Separate, **open-source (GPL-3.0)** app. Not sold, not bundled with
  RioSense.
- **Repo:** `https://github.com/otnansirk/nontoon` (public, GPL-3.0).

## 2. Decisions already made (do not re-open without the owner)

| Topic | Decision |
|---|---|
| Name | **Nontoon** (never "Tube"/"YouTube"/"Rio" in the name, icon or store text) |
| Package id | `io.github.otnansirk.nontoon` (personal namespace, **not** `id.bangsadigital.*`) |
| Approach | **New, lean app** (Kotlin + Jetpack Compose) using the extractor as a library. **Not** a reskin of PipePipeClient. |
| Extractor | Git **submodule straight to upstream** `https://github.com/InfinityLoop1308/PipePipeExtractor` (no fork; fork only if we must patch it) |
| Player | AndroidX **Media3 / ExoPlayer** |
| Look | RioSense **Obsidian** style (dark matte, silver text, no borders); see section 5 |
| Licence | **GPL-3.0** (required: the extractor is GPL-3.0) |
| Updates | In-app update check against **GitHub Releases of this repo**: automatic once a day (setting "Check automatically", on by default) → a banner on Home (Update / Later, once per version, never a dialog); manual check stays in Settings. Weekly GitHub Action bumps the extractor **and the patch version** in a PR; **merging that PR releases automatically** (`auto-release.yml` tags + builds; owner 2026-12-30). An extractor fix only reaches users through a new app release. |
| Features v1 | Search, "For you" home, player, audio-only, history (+ optional SponsorBlock). Local subscriptions = later |
| Downloads (owner, 2026-12-30) | Offline downloads with a video + audio quality choice (or audio only). Default folder "Nontoon Downloads" in the app's storage; Settings can move it to a picked folder (SD / USB). Wi-Fi only on by default. A downloaded video always plays from the file automatically (offline too). Code: `download/`. |
| Home (2026-12-30) | Trending no longer exists on the site. Layout (owner, 2026-12-30): logo top-left, Search + "You" (sliders icon) top-right; You page = History row, Library (playlists), Downloads, with Search + gear (Settings) top-right (owner 2026-12-31); below it a row of fully rounded **glass pills** ("+", Home, Music, Live, Podcast, custom feeds) floating over the grid. **Home** = "For you" built on the device from related videos of the last watched videos (empty history → only the text "Try searching to get started" / "Start watching videos to help us build a feed of videos that you'll love."). Other pills are saved searches (`data/FeedStore.kt`; Live uses the site's "Live" filter; the built-in Music / Live / Podcast keywords get the country name added quietly, owner 2026-12-30); "+" adds one, long-press removes one. |
| Logo / app icon (owner, 2026-12-30) | Owner's infinity-with-pause/play mark in 4 variants: Black, Red, Black Obsidian, Red Obsidian (sources in `docs/icons/`, green screen; generated PNGs in `res/drawable-nodpi/`). Settings → Appearance → App icon: **Auto** (default: Black in dark mode, Red in light mode) or any variant. One `<activity-alias>` per icon (`ui/AppIcon.kt`), applied in `MainActivity.onStop`. The Home logo shows the chosen variant. |
| Video page | Playback starts automatically when the page opens (no Play button under the video); "Start as audio only" setting opens videos as sound. |
| Streams | **HLS first** (segmented + adaptive: starts in ~2 s, fast resume deep into long videos; audio-only = video track off, no reload). Progressive files are the fallback (they sometimes return 403 on the first try). With the video cache on (default) non-live videos play from progressive files through the cache instead, HLS stays for live and as the fallback. |
| History storage | Small JSON file in app storage (`data/HistoryStore.kt`), not Room (keeps the app light); up to 2000 watches |
| Account / sync (owner, 2026-12-31) | Still no account. The user's own history comes in through a **Google Takeout import** (read on the device, merged, nothing removed). No live sync with the account: the official API has no watch history and the cookie route risks the account. Local playlists are done (You → Library, Save on the video page, Takeout playlist import, owner 2026-12-31). Backup file (owner 2026-12-31): Personalize → Export / Import a `.nontoon` file (history, playlists, feeds, settings, download list without files; merged on import; files already in a USB/SD download folder are linked by the "[videoId]" in their name). Next: subscriptions (and their Takeout import). |
| Video cache (owner, 2027-01-01) | Automatic cache of what is watched (`player/MediaCache.kt`, Media3 SimpleCache, LRU), default 1 GB (Settings: Off / 1 / 2 / 4 GB), in the app's cache folder. A system secret: never listed in Downloads. Offline, a video opened from History / Continue watching plays as far as it was cached. A downloaded video always plays from its file and is never cached (option A, even when the quality setting differs). A download reuses cached data of the same file (same H.264/MP4 format, height, language track; whole = no connection needed), then that cache is removed. |
| UI language | English for now |

## 3. Rules that must never be broken

**Separation from RioSense**
- Nontoon lives in `RIOSense/Nontoon/` on the owner's machine only for convenience. It is its **own git repo**.
- Never copy RioSense secrets, keys, `.env`, signing keystores, server URLs or code under `id.bangsadigital` into
  this repo. Never call RioSense servers. Copying UI *ideas* and colour values is fine.
- Never add RioSense branding ("RioSense", "Halo Rio", the Rio logo).

**Git**
- The owner handles git: **never commit, tag or push**, and don't modify the index. Deliver code, the version bump
  and a `git add` list.
- Restore a file with `git show HEAD:path > path`, never `git checkout -- file`.
- Before proposing a version, run `git fetch --tags; git tag --sort=-creatordate | head`.

**Legal / brand**
- Never use the YouTube name or logo (trademark) in the app name, icon, UI text, README title or store listing.
  "Videos", "Trending", "Channel" are fine.
- Keep the GPL-3.0 `LICENSE` and credit PipePipeExtractor / NewPipeExtractor in the README and on the
  "License" page (Settings → About). That page holds the GPL notices (licence + no warranty, required
  by GPL-3.0 §5d), credits and the `api.pipepipe.dev` disclosure; never remove it. No source-code link in the app
  (owner, 2026-12-30): the source is the public repo the release is published from.
- No ads, no analytics, no crash reporting to third parties, no location. Watch history stays on the device.
- Known third-party calls: the video site itself, (until a local decoder exists) the extractor's fallback
  signature decoder `api.pipepipe.dev`, and SponsorBlock `sponsor.ajay.app` (**on by default**, owner 2026-12-30;
  only a 4-character SHA-256 prefix of the video id is sent; can be switched off in Settings), and for playback tokens (SABR, owner 2027-01-01) the site's own anti-bot
  services `www.google.com/js/th/...` (challenge script) and `jnn-pa.googleapis.com` (GenerateIT), the same ones
  the site's web player and PipePipe use (`player/PoToken.kt`). Don't add others without the owner.

**HU-first UI**
- Every screen must fit a **1024x600** landscape HU and still work on a phone (portrait).
- Touch targets ≥ 44–48 dp, text ≥ 12 sp, large thumbnails.
- Must stay light on HUs with **2–4 GB RAM**: cap default quality at 720p (setting: 480/720/1080), small thumbnail
  cache, no heavy animations, release the player when not visible.
- No automatic popups or nagging.

**Extractor**
- The extractor asks the site for Zulu (`zu`) text on purpose: never show its textual dates/counts; format from
  raw values (`uploadedAt`, `viewCount`) in `ui/Format.kt`.
- Never edit files inside `extractor/` (it is upstream). Wrap it in our own `data/` layer so an upstream API change
  touches one place.

## 4. Layout (target)

```
Nontoon/
├── AGENTS.md            ← this file (CLAUDE.md points here)
├── README.md            ← public: what it is, build, licence, credits (English)
├── LICENSE              ← GPL-3.0
├── docs/PLAN.md         ← features, phases, status (update it when something is done)
├── extractor/           ← git submodule → InfinityLoop1308/PipePipeExtractor (upstream, pinned commit)
├── app/                 ← Android app (Compose)
│   └── src/main/java/io/github/otnansirk/nontoon/
│       ├── data/        ← extractor wrapper (Downloader on OkHttp, search, stream info), history + feed (JSON)
│       ├── player/      ← Media3 player, audio-only, background service + MediaSession
│       ├── download/    ← offline downloads: list + settings (Downloads), worker + muxing (DownloadService)
│       ├── ui/          ← screens + Obsidian theme/components
│       └── update/      ← GitHub Releases update check
├── settings.gradle.kts  ← includeBuild / include of extractor modules
└── .github/workflows/   ← release on tag; weekly extractor bump
```

## 5. Look: Obsidian (taken from RioSense)

Colours (ARGB):

| Token | Value | Use |
|---|---|---|
| DeepObsidian | `0xFF050507` | Background |
| ObsidianPanel | `0xFF0E1016` | Cards / panels |
| DarkGreyButton | `0xFF1E2229` | Unselected segment / track |
| ChampagneAccent | `0xFFB8C0CC` | Selected segment (with DeepObsidian text) |
| PureSilver | `0xFFECEFF4` | Primary text |
| MutedSilver | `0xFF858D9D` | Secondary text |
| DimSilver | `0xFF4C5260` | Hints, placeholders |
| ObsidianHairline | `0xFF1A1E26` | 1 dp dividers |
| CobaltAccent | `0xFF63B3ED` | Progress / download only |
| EmeraldNominal | `0xFF68D391` | Success |
| AmberCaution | `0xFFE6A23C` | Warnings |
| CrimsonAlert | `0xFFE53935` | Errors / delete |

Rules: no borders, no pill chips with coloured dots, no neon. Rounded corners 8–12 dp. Labels 12 sp Medium in
PureSilver; secondary 12 sp MutedSilver. Monochrome vector icons drawn with Canvas/ImageVector (no icon fonts).

## 6. Build

**Toolchain (pinned to what upstream PipePipe uses):** Gradle 9.5.1 (wrapper), AGP 9.2.1, Kotlin 2.5.0 (Coil 3.7 needs it),
**JDK 25** (the extractor's toolchain is 25), compileSdk 37.1, targetSdk 36, minSdk 26. Versions live in
`gradle/libs.versions.toml`. The app itself compiles at Java 17 with core-library desugaring.

- First clone: `git clone --recurse-submodules https://github.com/otnansirk/nontoon.git`
- `local.properties` (gitignored): `sdk.dir=<android sdk>`.
- **Build:** `./build.sh` → `output/Nontoon-debug.apk` (`./build.sh release` for release).
  `build.sh` uses `.tools/jdk` (JDK 25, gitignored) when present.
- **Owner's Mac:** JDK 25 is in `.tools/jdk`; the Android SDK and Gradle cache are borrowed from the RioSense
  folder (machine-local only, nothing from RioSense goes into the repo):
  ```
  GRADLE_USER_HOME=../App/.sdk/gradle-home ./build.sh
  ```
  (`local.properties` points at `../App/.sdk/android-sdk`, which has platform 37.)
- **Extractor:** `includeBuild("extractor")` in `settings.gradle.kts`; Gradle substitutes
  `com.github.InfinityLoop1308.PipePipeExtractor:extractor`. Update: `git submodule update --remote extractor`,
  build, test, commit the new pointer. CI does this weekly (`.github/workflows/extractor-bump.yml`, opens a PR).
- **Release:** bump `versionCode` + `versionName` in `app/build.gradle.kts`, owner pushes tag `v<versionName>` →
  `.github/workflows/release.yml` builds the signed APK and creates a GitHub Release. Extractor-bump PRs carry the
  bump themselves and merging one tags + releases via `auto-release.yml` (the only time CI creates a tag).
  The bump also replaces the rolling pre-release `test-build` (test APK linked from the PR); leave it alone.
  Repo secrets: `NONTOON_KEYSTORE_B64`, `NONTOON_KEYSTORE_PASSWORD`, `NONTOON_KEY_ALIAS`, `NONTOON_KEY_PASSWORD`
  (a new Nontoon key, never the RioSense keystore).
- **Tests:** `./gradlew :app:testDebugUnitTest` (offline); add `-Pnetwork=true` for the live extractor check
  (`RepositorySmokeTest`). Run the live check after every extractor bump.
- Debug builds use the id `io.github.otnansirk.nontoon.debug`, so they install next to a release build.

## 7. Where to find more

- `docs/PLAN.md`: features, phases, open questions, status.
- Upstream extractor: https://github.com/InfinityLoop1308/PipePipeExtractor
- Reference client (for how the extractor is used, read only): https://github.com/InfinityLoop1308/PipePipe
