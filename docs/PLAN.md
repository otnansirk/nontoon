# Nontoon: features and plan

Status legend: ☐ todo · ◐ in progress · ☑ done. Update this file whenever a step is finished.

## Features

### v1 (personal use)

| # | Feature | Notes |
|---|---|---|
| F1 | **Search** | Text search with suggestions; results as a large-thumbnail grid (2–4 columns by width). Voice input via the system speech recognizer (button), no own STT. |
| F2 | **Trending** | Home tab; region from the device locale (default ID). |
| F3 | **Player** | Media3/ExoPlayer. Video + separate audio streams (DASH) merged; HLS for live. Big controls (play/pause, ±10 s, seek bar), fullscreen by default on HU. Quality cap setting 480/720/1080 (default 720). |
| F4 | **Audio-only mode** | One tap: plays only the audio stream (less data, less RAM). Keeps playing in the background with a media notification + MediaSession (steering-wheel / HU media buttons work). |
| F5 | **History** | Local (Room): watched videos + search queries, resume position, clear all / remove one. |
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

### Phase 0: repo skeleton ☐
1. `LICENSE` (GPL-3.0), `README.md` (English: what, build, credits, no YouTube branding), `.gitignore`.
2. Add the submodule: `git submodule add https://github.com/InfinityLoop1308/PipePipeExtractor extractor`
   (the owner runs git commands; the agent prepares the files).
3. Gradle: Kotlin DSL, version catalog, `app` module (minSdk 26, target/compile 35), Compose BOM, Media3,
   OkHttp, Room, Coil (thumbnails, small disk cache). Include the extractor modules (check the extractor's own
   `settings.gradle` for module names and its Java/Kotlin version).
4. Obsidian theme + base components (segmented control, text action, hairline, card).
5. Builds an empty app that shows "Nontoon" on the Obsidian background.

### Phase 1: data layer ☐
1. `Downloader` implementation on OkHttp (the extractor needs one; see how PipePipeClient implements
   `DownloaderImpl`). Init the extractor once in `Application`.
2. Repository: `search(query, page)`, `suggestions(query)`, `trending(region)`, `streamInfo(url)` returning our own
   small data classes (title, channel, duration, thumbnail, views, upload date, stream URLs).
3. Errors mapped to a few cases (offline, unavailable/age-restricted, extractor broken → "update the app").
4. Unit tests for the mapping; one manual smoke test against the network.

### Phase 2: screens ☐
1. Home: tabs Trending | History; search bar on top.
2. Search results grid + suggestions; infinite scroll.
3. Video detail = player screen (title, channel, views, related list below on phone / beside on HU).
4. Check every screen on a 1024x600 emulator (`wm size 600x1024; wm density 160`, then reset) and on a phone.

### Phase 3: player ☐
1. Media3 with merged video+audio; quality selection with the cap.
2. Audio-only mode + background `MediaSessionService` + notification.
3. Resume position saved to history; release the player when the screen is gone.

### Phase 4: history + settings ☐
Room DB, settings (DataStore), About with licences.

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
