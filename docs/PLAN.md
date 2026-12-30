# Nontoon: features and plan

Status legend: ☐ todo · ◐ in progress · ☑ done. Update this file whenever a step is finished.

## Features

### v1 (personal use)

| # | Feature | Notes |
|---|---|---|
| F1 | **Search** | Text search with suggestions; results as a large-thumbnail grid (2–4 columns by width). Voice input via the system speech recognizer (button), no own STT. |
| F2 | **For you** (replaces Trending, which the site removed) | Built on the device from related videos of the last 4 watched videos; empty history → empty state text only. |
| F3 | **Player** | Media3/ExoPlayer. Video + separate audio streams (DASH) merged; HLS for live. Big controls (play/pause, ±10 s, seek bar), fullscreen by default on HU. Quality cap setting 480/720/1080 (default 720). |
| F4 | **Audio-only mode** | One tap: plays only the audio stream (less data, less RAM). Keeps playing in the background with a media notification + MediaSession (steering-wheel / HU media buttons work). |
| F5 | **History** | Local JSON file: watched videos + search queries, resume position, clear all. |
| F6 | **Settings** | Quality cap, audio-only by default, region, clear history, SponsorBlock on/off, About (licence + credits), check for updates. |
| F7 | **Update check** | On start (max once a day) query GitHub Releases `latest`; if newer, show a quiet row in Settings + a small badge, user taps to download and install the APK. No popups. |
| F8 | **SponsorBlock** (optional) | Skip sponsor segments using the public SponsorBlock API (sends only the video id). Off by default. |

### Later (not in v1)

- Local subscriptions (channel list stored on the device, new videos feed). No login.
- Playlists (local "watch later").
- Chapters, captions.
- Driving lock: if the HU reports speed, pause video above ~10 km/h but keep audio-only (RioSense already locks
  known video apps; it may need `io.github.otnansirk.nontoon` added on the RioSense side, as a separate RioSense
  change).

### Not planned

Login, comments, downloads, other services (BiliBili, NicoNico), plugins, casting.

## Plan

### Phase 0: repo skeleton ☑ (2026-12-30)
1. ☑ `LICENSE` (GPL-3.0), `README.md`, `.gitignore`, `build.sh`.
2. ☑ `extractor/` cloned from upstream (pinned 8c063579); the owner registers it as a submodule.
3. ☑ Gradle 9.5.1 / AGP 9.2.1 / Kotlin 2.3.21 / JDK 25 toolchain, version catalog, `app` module (minSdk 26,
   compileSdk 37.1, target 36), Compose BOM, Media3; extractor via `includeBuild`. OkHttp/Room/Coil are added in
   the phase that needs them.
4. ☑ Obsidian theme + base components (`ui/theme/Obsidian.kt`, `ui/components/ObsidianControls.kt`).
5. ☑ Placeholder home builds (debug APK ~23 MB, unminified). Placeholder launcher icon.
6. ☑ CI: `release.yml` (tag → signed APK → GitHub Release), `extractor-bump.yml` (weekly PR).

### Phase 1: data layer ☑ (2026-12-30)
1. ☑ `data/OkHttpDownloader.kt` (plain JVM, incl. async + streaming for SABR); `data/Extractor.kt` init in
   `NontoonApp` (locale/country from the device, default ID).
2. ☑ `data/VideoRepository.kt`: `search`, `searchMore(PageToken)`, `suggestions`, `detail(url)` → our models in
   `data/Models.kt` (`VideoItem`, `VideoPage`, `VideoDetail`, `VideoTrack`, `AudioTrack`). Progressive tracks only,
   best first, MP4 preferred per height; `hlsUrl` for live.
3. ☑ Errors → `NontoonError` (Offline, Unavailable(reason), Blocked, Broken).
4. ☑ Tests: `ErrorMappingTest` (offline) and `RepositorySmokeTest` (live, `-Pnetwork=true`).

**Findings (2026-12-30, from the live test):**
- Search, paging, suggestions and stream info work **without WebView/PoToken** (default player client
  `visionos`): 1080p..144p video-only + 5 audio tracks, HLS manifest present; stream URLs answer HTTP 206.
- No local JavaScript decoder yet → the extractor uses **api.pipepipe.dev** (PipePipe's public decoder) for URL
  signatures. Works; a local WebView decoder (port of PipePipeClient `WebViewJavaScriptDecoder`) is an option later
  if that service goes away or for privacy.
- **Trending no longer exists** on the site (the extractor only offers "Recommended Lives", which currently
  fails). F2 must be replaced: see open questions.
- JVM tests need `Utf8AliasProvider` (test-only) because the extractor asks for the charset name "UTF_8".

### Phase 2: screens ◐ (built 2026-12-30, not yet checked on a device)
1. ☑ Home (`ui/screens/HomeScreen.kt`): search box + segmented **For you | History**; adaptive grid (min 240 dp);
   For you from `data/FeedRepository.kt` (cached in `feed.json`, refreshed when something new is watched).
2. ☑ Search (`ui/screens/SearchScreen.kt`): suggestions (debounced) + past searches, results grid, infinite scroll.
3. ☑ Video page (`ui/screens/VideoScreen.kt`): thumbnail, Play / Audio only, description, "Up next" beside (wide)
   or below (narrow). Play currently only records history + toast until phase 3.
4. ☐ Check every screen on a 1024x600 HU / emulator (`wm size 600x1024; wm density 160`, then reset) and a phone.
- Navigation: `ui/AppState.kt` (tiny back stack). Thumbnails: Coil 3 with small memory/disk caches.

### Phase 3: player ☐
1. Media3 with merged video+audio; quality selection with the cap.
2. Audio-only mode + background `MediaSessionService` + notification.
3. Resume position saved to history; release the player when the screen is gone.

### Phase 4: history + settings ☐
History store exists (phase 2, JSON). Remaining: settings (quality cap, audio-only default, clear history),
About with licences.

### Phase 5: release + updates ☐
1. GitHub Action `release.yml`: on `v*` tag build a signed release APK (keystore from repo secrets), create a
   GitHub Release with the APK.
2. GitHub Action `extractor-bump.yml`: weekly `git submodule update --remote extractor`; if the build passes, open
   a PR (or push to a branch) so the owner can tag a release.
3. In-app update check (F7).

### Phase 6: optional ☐
SponsorBlock (F8), local subscriptions.

## Open questions (ask the owner)


- App icon: simple monochrome mark in Obsidian style; who makes it?
- Signing key for releases: new key for Nontoon (never reuse the RioSense keystore).
- minSdk 26 is assumed (same as RioSense HUs).
