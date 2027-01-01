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

### Phase 2: screens ☑ (2026-12-30, checked on a phone and in 1024x600 HU mode)
1. ☑ Home (`ui/screens/HomeScreen.kt`): search box + segmented **For you | History**; adaptive grid (min 240 dp);
   For you from `data/FeedRepository.kt` (cached in `feed.json`, refreshed when something new is watched).
2. ☑ Search (`ui/screens/SearchScreen.kt`): suggestions (debounced) + past searches, results grid, infinite scroll.
3. ☑ Video page (`ui/screens/VideoScreen.kt`): thumbnail, Play / Audio only, description, "Up next" beside (wide)
   or below (narrow). Play currently only records history + toast until phase 3.
4. ☑ Checked on an Infinix phone (portrait) and emulated HU (`wm size 1024x600; wm density 160`, then reset): 4-column
   grid, related beside the video page. Upload dates are formatted by us (`Format.ago`): the extractor requests the
   site in Zulu (`zu`), so its textual dates must never be shown.
- Navigation: `ui/AppState.kt` (tiny back stack). Thumbnails: Coil 3 with small memory/disk caches.

### Phase 3: player ☑ (2026-12-30, tested on a phone + emulated 1024x600 HU)
1. ☑ `player/PlayerHolder.kt`: one ExoPlayer for the app; video-only progressive + audio merged
   (`MergingMediaSource`), muxed fallback, HLS for live; OkHttp data source with our UA. Quality cap 480/720/1080
   (`player/PlayerPrefs.kt`, default 720), MP4 preferred.
2. ☑ `player/PlaybackService.kt` (MediaSessionService): notification, lock screen, media/steering keys, background
   audio. Media notifications need no POST_NOTIFICATIONS on 13+, so no permission dialog.
3. ☑ UI (`ui/components/PlayerViews.kt`): inline player on the video page, tap-to-show Obsidian controls (play/pause,
   ±10 s, thin seek bar, time, quality, video/audio switch, fullscreen), keep-screen-on while video plays,
   fullscreen with hidden system bars (Play on a wide screen opens it directly), mini player at the bottom.
   Double tap the left / right third of the player to go back / forward 10 s (taps right after keep adding 10 s,
   with a "N seconds" mark on that side). Play / pause sits in the true center of the player. Fullscreen on a phone
   turns to landscape (sensor, either way round) unless the video is portrait.
   **Audio language tracks + captions (0.3.2, `data/Tracks.kt`):** videos with dubbed sound (some dubbed
   automatically by the site) play the **original** track by default. The HLS manifest marks no default track, so
   without a preference the player picked the device language, i.e. a dub. The audio-track button (only when there is
   more than one track) switches language in place (HLS) or reloads at the same position (files); downloads use
   the track playing. The CC button lists the video's captions (uploader first, then auto-generated) plus one
   translated by the site into the device language when the video has none in it (the site sometimes answers 429:
   then "Captions not available"). The caption file is fetched first into `cache/captions/` and merged as a text
   track, so a failed caption never stops playback. The caption choice is remembered for the next videos. Captions use the plain system style (the site's colours are ignored); while the controls show they move above the bottom bar (tall players) or hide for those seconds (short players). Player controls (0.3.2): top right CC · audio only · gear (quality + audio track); center −10 s · play / pause · +10 s sized by the player height (play 52–80 dp) in the true center of the video; bottom time (left) and fullscreen (right) with a thin seek bar on the bottom edge; light dim with top / bottom gradients, Obsidian colours. Menus (gear: Quality / Audio track / Captions, and the CC button) open as a bottom sheet with a check mark on the current choice. Controls keep a margin from the edges (8 dp inline, 20 dp fullscreen). On the video page the player stays fixed at the top while the title, actions and Up next scroll under it (phone and wide layouts); on a phone it runs edge to edge under the status bar. The old Back / Search bar is gone: Back is a chevron-down at the top left of the player (shown with the controls, always shown on the thumbnail while loading); Search is on Home. Dragging the player down shrinks it along with the finger into the mini player's picture spot at the bottom while the page fades and the mini player bar fades in; let go past a quarter of the way and it finishes the move and the real mini player takes over in the same place (back to the previous screen), otherwise it springs back. The mini player shows the playing video itself (thumbnail in audio-only mode). The video page draws over the screen it was opened from, which stays composed in its stack slot: while dragging, that screen shows through under a soft dark gradient, and going back needs no reload. Tapping the mini player grows the player out of it (the same move in reverse). Dragging the player up goes fullscreen. Phone only (natural orientation portrait and smallest width < 600 dp; a 1024x600 HU is only ~576 dp on its short side, so width alone is not enough and HUs / tablets never auto-rotate into fullscreen): turning the phone sideways on the playing video's page goes fullscreen and turning it upright leaves it; after the fullscreen button or leaving fullscreen, the orientation stays locked until the phone is actually held that way (auto-rotate on), like the site's app. In fullscreen, swipe up or "More videos" shows the related videos as a row along the bottom that scrolls sideways; picking one plays it without leaving fullscreen. Swipe down closes the row, swipe down again leaves fullscreen. Side-by-side video page (player left, Up next right) only on wide landscape screens (≥ 720 dp and wider than tall: HU, tablet on its side); an upright tablet stacks like a phone. A video the site gives no stream for shows "Can't play this video right now · Tap to try again" on the thumbnail instead of a play mark that does nothing. Fix (2027-01-01): the extractor's default player client "mweb" now returns only SABR streams (a session protocol that needs a PO token from a hidden WebView plus its own data source, as the reference client does), so every online video came back without a playable stream; `data/Extractor.kt` now picks the "visionos" client, which still returns plain files + HLS without a token. If that client stops working too, the next step is SABR + PO token.
4. ☑ Leaving the app while a video plays switches to audio-only (no hidden video decoding); back to video on return.
5. ☑ Resume position (saved every 10 s and on pause; resumes if > 10 s and not near the end). Expired stream URLs:
   one automatic re-fetch and continue.
- Ideas for later: autoplay next related video, chapters, caption text size.

### Phase 4: history + settings ☑ (2026-12-30, checked on phone + emulated HU)
`ui/screens/SettingsScreen.kt` (sliders icon next to the search box on Home): max quality 480/720/1080 (applies to
the current video at once), "Audio only first" (swaps the main button on the video page), clear watch / search
history with a second tap instead of a dialog, Updates row, About (version + "License" page with the
GPL-3.0 notice, credits, `api.pipepipe.dev` disclosure, "not affiliated"; no source link, owner 2026-12-30).

### Phase 4b: Home + playback rework ☑ (2026-12-30, owner feedback; checked on phone + emulated HU)
1. Home: logo left, Search / History / Settings right; glass pill row "+", Home, Music, Live, Podcast + custom
   feeds (`data/FeedStore.kt`, `ui/components/Glass.kt`). History moved to its own screen.
2. Video page autoplays; thumbnail stays until the first frame (no black box); Play/Audio buttons removed.
3. Speed (measured on the phone): stream info ~0.6 s. Before: the default ExoPlayer start buffer (2.5 s), a manual
   tap, a 403 on the first progressive URL that ExoPlayer retried for ~10 s, and ~4 s to open a long progressive
   file at a resume point. Now: HLS first (tap → picture ≈ 2 s, resume ≈ 1.8 s), 0.7 s start buffer, no retries on
   HTTP 4xx (refetch, then switch HLS ↔ progressive), stream info cached 20 min, deduplicated, and prefetched on
   touch-down.

### Phase 5: release + updates ◐ (code done; waiting for the signing key + first tag)
1. GitHub Action `release.yml`: on `v*` tag build a signed release APK (keystore from repo secrets), create a
   GitHub Release with the APK.
2. GitHub Action `extractor-bump.yml`: weekly `git submodule update --remote extractor`; if the build passes, open
   a PR (or push to a branch) so the owner can tag a release.
3. ☑ In-app update check (F7, `update/UpdateChecker.kt`): GitHub `releases/latest` of this repo, at most once a day
   (release builds only) + "Check now" in Settings. A newer release shows a quiet "Update" text on Home and a
   "Download" action in Settings; the APK is fetched with DownloadManager and handed to the system installer via
   FileProvider (Android asks once to allow installs from Nontoon). The release must attach exactly one `.apk`.
4. ☑ R8 release build checked on the phone (search + video page work, 4.7 MB APK).
5. ☐ First release: the owner creates the Nontoon keystore + repo secrets, then tags `v0.1.0`.

### Phase 6: SponsorBlock, region, voice search ☑ (2026-12-30, checked on phone)
1. SponsorBlock (F8, `data/SponsorBlock.kt`), **off by default** (owner 2027-01-01; was on): skips sponsor, self-promotion, interaction
   reminders and non-music parts; k-anonymity endpoint (4-char hash prefix); each segment skipped once (seeking back
   into it doesn't skip again); "Skipped sponsor" label on the player; toggle in Settings.
2. Region (F6): Settings → Content → Region (Auto + 15 countries) → `NewPipe.setPreferredContentCountry`; saved
   feed results are keyed by region.
3. Voice search (F1): mic button in the search bar (shown when the field is empty) → system speech recognizer
   (`RecognizerIntent`, no mic permission); hidden when the device has no recognizer.
4. Release workflow fails when the signing secrets are missing (an unsigned APK would be offered by the update check).

### Phase 7: app icon ☑ (2026-12-30, checked on phone)
Owner's 4 icons (green-screen JPEGs in `docs/icons/`) keyed to transparent PNGs: launcher foregrounds 432 px
(`ic_fg_*`, logo 224 px wide, on a **white** adaptive background like the YouTube icon; some launchers fill a
transparent background with black, which hid the black box) and 144 px logos (`logo_*`). Settings →
Appearance → App icon (Auto / Black / Red / Black Obsidian / Red Obsidian); `<activity-alias>` per icon, switched
in `MainActivity.onStop`. To regenerate after editing the sources: key out the green, crop, logo 224 px wide on a
432 px canvas.

### Splash ☑ (2026-12-30)
Like the site's own app: the Android 12+ system splash shows the chosen icon's logo (`drawable-nodpi/splash_*.png`: 576 px square, logo 250 px wide so it
stays inside the circle the system crops the splash icon to; Android
13+ follows the chosen icon via `setSplashScreenTheme` in `AppIcon.apply`). Then `ui/components/Splash.kt`: the
white mark without its box, centred, drawn in Canvas; its infinity ring fills left to right like a progress bar
(red for the red icons, white for the black ones) while pause/play stay put; fade out after ~1.2 s, once per
process. Home is composed one frame after it.

### Auto updates ☑ (2026-12-30)
Settings → Updates → "Check automatically" (on by default, once a day at app start; manual "Check now" stays). A newer
release shows a banner at the bottom of Home: Update (download + system installer) / Later (hidden for that version).
CI: `extractor-bump.yml` also bumps versionCode + patch versionName, runs unit tests and the live check (reported
in the PR, not blocking); merging the PR runs `auto-release.yml` (tag `v<versionName>` + `release.yml` via
workflow_call, since a tag pushed by a workflow doesn't trigger other workflows). The bump also publishes a test APK
as one rolling **pre-release `test-build`** (direct `Nontoon-test.apk`, no zip; debug id, signed with the release
key so it updates in place; replaced on every bump, ignored by the update check because pre-releases are never
"latest"); its link is in the PR.

### Local content ☑ (2026-12-30)
Region "Auto" = SIM country → mobile network → time zone (`android.icu.util.TimeZone.getRegion`, for HUs without a
SIM and with an en-US language) → language → ID; detected on the device only, Settings shows "Auto (Indonesia)".
The built-in Music / Live / Podcast pills quietly search "<keyword> <country name>" (`Extractor.localize`, not for the
US); custom feeds keep their own keyword. "Home" (For you) stays based on the user's own history.

### Import watch history from Google Takeout ☑ (2026-12-31, parser unit-tested; real export not tried yet)
Settings → Content → Personalize → Import from Google (own page, numbered steps): pick the Takeout .zip or the extracted `watch-history.json` / `.html` (any account
language; folder names are matched loosely). `data/TakeoutImport.kt` reads it on the device (no network, no login):
skips ads and removed videos, strips the "Watched …" prefix, keeps each video's latest watch, thumbnail from the video
id. `HistoryStore.importWatched` merges without removing anything (a video already here keeps its position and takes
the later time); watch history cap raised 300 → 2000. Home "For you" then grows from the merged history.
Next (owner, 2026-12-31): local playlists + subscriptions, then import those from Takeout too; a Nontoon backup file
for HU ↔ phone. Account login (PipePipe-style, age-restricted / members-only playback only) maybe later.

### Playlists ☑ (2026-12-31, checked on phone; Takeout playlist import unit-tested, real export not tried yet)
- Local playlists in `filesDir/playlists.json` (`data/Playlists.kt`), videos in the order they were added.
- Video page: **Save** next to Download → "Save to playlist" (tick/untick, New playlist). Shows "Saved" when the video is in one.
- **You page** (owner 2026-12-31, layout modelled on the big video app's account page, Obsidian look, no account
  block): Home keeps only Search + the sliders icon, which opens You. You = Search + gear (Settings) top-right,
  **History** (sideways row, header opens the History page), **Library** (playlists with stacked tiles, "+" = new
  playlist, ⋮ = Rename / Delete), **Downloads** last.
- History page: big title, "Search watch history", grouped Today / Yesterday / weekday / date, ⋮ per video (Save to
  playlist, Remove from history), ⋮ top-right = Clear all (confirm).
- Playlist page: cover, name, "Playlist · N videos", Rename / Delete (confirm) round buttons; ⋮ per video (Save to
  another playlist, Remove). HU (≥720 dp wide): header panel left, videos right. No share / sort yet (not provided).
- **Play all / Shuffle** (2026-12-31, `player/PlayQueue.kt`): Play all, Shuffle, or tapping a video plays the
  playlist from there; the next video starts by itself (resolved only when its turn comes; unavailable or, offline,
  not downloaded videos are skipped), resumes where it was left and goes into the history. Video page shows a bar
  "<playlist> · 2 / 12 · Next: …" with previous / next / end. Next / previous also reach the MediaSession
  (notification, steering-wheel buttons) through a ForwardingPlayer. Playing any video outside the playlist, or
  closing the mini player, ends the queue.
- Settings → Content → Personalize → Import from Google also reads the playlist CSVs in the same Takeout .zip
  (new `<title>-videos.csv` and older `<title>.csv` layouts; Liked videos / Watch later included when exported).
  Same name = merged, nothing removed. Takeout only has video ids: titles/channels are filled in from the site's
  public oEmbed endpoint (4 at a time, retried later when offline).

### Backup file (export / import) ◐ (2026-12-31, code + unit tests done; not tried on the phone yet)
- Settings → Content → Personalize → BACKUP: **Export to file** / **Import from file** through the system file
  picker (`data/Backup.kt`). One `.nontoon` file (gzip'd JSON, version 1): watch history with positions, searches,
  playlists, Home feeds, settings (quality, audio first, SponsorBlock, region, icon, Wi-Fi only, auto update) and
  the download list. Never the video files, never the download folder (it belongs to the device). No server.
- Import merges, nothing removed: later watch wins, playlists match by id then name, feeds by search + live,
  settings follow the backup. Local thumbnails are swapped for the site's on export.
- Downloads from a backup are listed as state BACKUP: Downloads page section "From backup · N videos · ±size" with
  Download all / Clear, ⬇ and Remove per video; the video page shows Download for them. Nothing starts by itself.
- Linking: `Downloads.relink` reads the download folder (picked SD / USB folder, or the app folder) and turns
  files named "… [videoId].mp4/.m4a" into finished downloads (a listed video, or a new entry from the file name with
  a frame as thumbnail). Runs at app start, when the folder changes, when Downloads opens and after an import.
- "Open with Nontoon": the manifest claims `*.nontoon` files (file managers, USB drives) and generic binary / gzip
  files from chat and cloud apps (VIEW + SEND). The app opens Settings → Personalize and asks "Import this backup?"
  first; any other file is refused by the "app": "nontoon" check.

### Pull to reload ☑ (2026-12-31)
Home feeds (Home, Music, Live, Podcast, custom) reload on pull-down. The indicator is the Nontoon mark
(`InfinityLoader` in `ui/components/Splash.kt`): the ring fills while pulling and a piece runs round the infinity
while loading (red for the red icons, white otherwise).

### Offline downloads ☑ (2026-12-30, checked on phone)
Download button under the video title → dialog: Video (H.264 MP4 heights ≤1080p with sizes) or Audio only, plus
the audio quality (MP4/AAC); last choice remembered. `download/DownloadService` (foreground, dataSync, wake + Wi-Fi
lock): one at a time, fresh URLs, 4 MB range requests into internal `download-parts/` (resumable). The site's
streams are fragmented MP4, so `download/Fmp4.kt` joins video + audio by copying whole fragments (+ a sidx for
seeking): a 1.5-hour video in ~2 s instead of minutes with MediaMuxer (kept as fallback). Audio only = the audio
piece as .m4a. The joined file is then copied to the download folder. States: Queued / Waiting for Wi-Fi /
Downloading / Saving (no pause) / Paused / Failed / Downloaded. Thumbnail + SponsorBlock segments saved with it. Storage: default
`<app storage>/Nontoon Downloads`; Settings → Downloads → Storage → Change = system folder picker (SD / USB), a
"Nontoon Downloads" folder is made inside. "Download only on Wi-Fi" on by default (waits, state "Waiting for Wi-Fi").
Home → download icon → Downloads screen (progress, pause/resume, delete, free space). Playback: a downloaded
video always plays from the file (also with no connection; the page shows it at once and loads related videos
when online); audio-only toggle works on the file; a missing file (USB removed) falls back to streaming.
Offline (`data/Network.kt`, no network at all): Home shows a strip "**Offline** only downloaded videos can play"
("downloaded" underlined = link to Downloads; the whole strip is tappable); video cards that aren't downloaded are dimmed ("Not downloaded", tap = short note); a feed that
can't load shows the downloaded videos. Downloaded videos carry a small download mark and use the saved thumbnail
everywhere. Thumbnails already seen come from Coil's disk cache offline.
Not tested yet: a real offline run (airplane mode), pause/resume of a long download, a USB drive on the HU.

### Later
Local subscriptions, autoplay next, chapters, captions.

## Open questions (ask the owner)


- App icon: simple monochrome mark in Obsidian style; who makes it?
- Signing key for releases: new key for Nontoon (never reuse the RioSense keystore).
- minSdk 26 is assumed (same as RioSense HUs).

### Longer "For you" (0.5.0) ☑ (2027-01-01)

Reaching the end of Home asks for more (`FeedRepository.more`): one search per round with keywords from the watched
videos (title words, then channel, newest first), up to 5 rounds, stopping earlier when a round brings nothing
new. Then the footer shows a plain search icon + "Search" that opens search with the keyboard up (replaces
"Refresh feed", which looked dead; pull down still reloads). Checked on the phone: ~60 + 79 videos.

### Video cache (0.5.0) ☑ (2027-01-01)

Automatic, hidden cache of watched videos (`player/MediaCache.kt`): progressive files go through a Media3
`SimpleCache` under stable keys (`<id>|v|<itag>`, `<id>|a|<itag>|<track>`), LRU with a size that can change at once
(Settings → Video cache: Off / 1 / 2 / 4 GB, default 1 GB). A small `media_cache.json` remembers which tracks were
played, so History / Continue watching / the queue open a cached video without a connection
(`MediaCache.offlineDetail`); the player says "Connect to the internet to keep watching" at the uncached part.
With the cache on, non-live videos play progressive (H.264/MP4 first at the chosen height) instead of HLS.
Downloads: copied from the cache where it has the same file (whole = no connection, no Wi-Fi wait), then
`MediaCache.forget` removes it. Downloaded videos keep playing from the file (never cached). SABR videos are not
cached yet.

### Pull to reload (0.4.1) ☑ (2027-01-01)

Own pull-to-reload (`HomeScreen.PullToReload`, replaces Material's): the list follows the finger with growing
resistance and the infinity mark behind it fills with the pull; a haptic tick at a full pull; released there, the
list springs to a short hold, the mark runs at least one whole lap (more while loading lasts), then the list
springs back up. Released early it just springs back. Checked on the phone.

### SABR + playback tokens (0.4.0) ☑ (2027-01-01)
Why: the site's newer streaming protocol (SABR) is where it is heading; the extractor's default client ("mweb")
already returns only SABR. We play plain files + HLS through the "visionos" client today (see 0.3.2). Plan (owner,
2027-01-01): keep the light route first and add SABR as an **automatic fallback** when it returns nothing or hits
the bot check, so low-end HUs only pay the WebView cost when they must; a manual "Playback method: Auto / Classic
/ SABR" setting; clear messages when a device cannot do it (no WebView, too old); no telemetry (a hidden
Diagnostics page with "Copy report" for bug reports instead). Extra hosts approved by the owner (2027-01-01):
`www.google.com/js/th/...` and `jnn-pa.googleapis.com`, the site's own anti-bot services (same as PipePipe).
1. ☑ Playback token (`player/PoToken.kt`, `assets/po_token.js` with PipePipe's BotGuard helpers): the app reads
   the site page, a hidden WebView (no network of its own) runs the challenge, the app gets the integrity token,
   the WebView mints. Hidden Diagnostics page: Settings → About → tap "Version" 7 times (device facts, "Run"
   token test with per-step times and memory, "Copy report"). Results, all OK:
   | Device | WebView | Total | App memory |
   |---|---|---|---|
   | Phone, Android 14 | 159 | 2.3 s | +44 MB |
   | Emulator Android 8, 2 GB, 1024x600 | 58 | 1.3 s | +30 MB |
   | Emulator Android 9, 2 GB, 1024x600 | 66 | 31 s (emulator DNS, ~10 s per request; on-device steps < 0.5 s) | +34 MB |
   | Emulator Android 11, 2 GB, 1024x600 | 91 | OK | – |
   The stock "default" (non-Google) emulator images ship a WebView the system cannot load: the test now stops
   at once with "No working Android System WebView on this device" (real HUs can be like this too).
2. ☑ SABR player (2027-01-01): `player/sabr/` is PipePipe's SABR player ported (GPL-3.0, credited in each file):
   a generated DASH manifest whose segments come from the extractor's `YoutubeSabrSession`; ExoPlayer 2 → Media3,
   PipePipe's backoff notification / media cache / audio selector replaced (Nontoon picks the original or chosen
   language track, no DRC, AAC first). New dependency: `media3-exoplayer-dash`. Tokens come from
   `PoToken.Provider` (the extractor's resolver; one minter while its integrity token is valid, WebView closed
   after 10 min unused). SABR tracks carry "sabr:<itag>" urls in `VideoDetail` + `VideoDetail.sabr`; the source
   is built off the main thread (`PlayerHolder.playSabr`). Checked on the Android 11 / 2 GB / 1024x600 emulator:
   720p H.264 + AAC plays, +10 s and a jump to 40:17 work, quality 480p switch, audio only (only the audio
   segments are fetched), next video (old session released); app 205 MB PSS while playing, segment spool ~1 MB.
   Phone (Infinix, Android 14): plays too; the first mweb request once got "Sign in to confirm you're not a bot"
   with a fresh token, so a blocked SABR fetch now retries once with a new minter, and a forced "New" that
   still fails falls back to the classic client.
3. ☑ Fallback (2027-01-01): `VideoRepository.fetchDetail` asks the light client first and SABR ("mweb") only
   when it returns nothing playable or is blocked; Settings → Playback → "Playback method: Auto / Classic / New"
   (Classic never, New always; a failing New falls back to classic). Devices without a WebView never try SABR.
   `PoToken.Health` remembers a device whose tokens keep failing (2 failures in a row, lack of internet not
   counted): Auto skips SABR for 24 h, or until the WebView is updated, a token succeeds, or the Diagnostics test
   passes. Shown in Settings (Playback method hint), on the Diagnostics page ("Newer method: Paused until …" +
   reason) and in the copied report. Checked on the emulator with a seeded pause. Still not seen for real: Auto
   switching to SABR because the light client broke (it works today).
4. ☑ SABR downloads (2027-01-01): `player/sabr/SabrDownloader.java` (Nontoon's own, on the ported
   `SabrMediaBridge`) writes a track as its initialization segment + every media segment in order, i.e. the
   same fragmented MP4 a plain download gives, so `download/Fmp4` joins it as before. Resumable per segment
   ("<part>.seq" = next segment + file length). Sizes in the Download sheet come from the SABR formats'
   content length. Checked on the Android 11 emulator with "New" forced: 480p 2:15 video (H.264 + AAC,
   5.9 MB, ffmpeg decodes it fully), audio-only 13:51 (13 MB), pause → resume on an 18:29 video (complete file),
   and a downloaded SABR video plays from the file without opening a SABR session.
   Phone (Infinix, Android 14): 1080p SABR download finished (19.8 MB) and plays from the file at 1920x1080 to the
   end. After a day of tests the phone's IP got bot checks on both clients for a while: the first download attempt
   failed, "Resume" then worked. When both clients fail, the clearer reason (bot check) is now reported instead of
   the retry's timeout.
5. ☑ Token cache: `PoToken.Provider` reuses one minter while its integrity token is valid (step 2); the challenge
   interpreter script (~64 KB) is kept in `cache/po-token-script/` under a hash of its URL (the URL changes with
   the script, so one file, replaced when the site moves on). Diagnostics names the stage "Challenge script
   (cached)" when it is used. The minter itself lives in the WebView and cannot be saved across app starts.
