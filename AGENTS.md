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
| Updates | In-app update check against **GitHub Releases of this repo**; weekly GitHub Action pulls the newest extractor |
| Features v1 | Search, trending, player, audio-only, history (+ optional SponsorBlock). Local subscriptions = later |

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
- Keep the GPL-3.0 `LICENSE` and credit PipePipeExtractor / NewPipeExtractor in the About screen and README.
- No ads, no analytics, no crash reporting to third parties, no location. Watch history stays on the device.

**HU-first UI**
- Every screen must fit a **1024x600** landscape HU and still work on a phone (portrait).
- Touch targets ≥ 44–48 dp, text ≥ 12 sp, large thumbnails.
- Must stay light on HUs with **2–4 GB RAM**: cap default quality at 720p (setting: 480/720/1080), small thumbnail
  cache, no heavy animations, release the player when not visible.
- No automatic popups or nagging.

**Extractor**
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
│       ├── data/        ← extractor wrapper (Downloader on OkHttp, search, trending, stream info), history (Room)
│       ├── player/      ← Media3 player, audio-only, background service + MediaSession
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

## 6. Build (planned; fill in when the skeleton exists)

- JDK 17, Android SDK 34/35, Gradle wrapper in the repo.
- First clone: `git clone --recurse-submodules https://github.com/otnansirk/nontoon.git`
- Update the extractor: `git submodule update --remote extractor`, build, test, then commit the new pointer.
- Release: push a `v*` tag → CI builds a signed APK and publishes a GitHub Release (signing key = repo secrets,
  never committed).

## 7. Where to find more

- `docs/PLAN.md`: features, phases, open questions, status.
- Upstream extractor: https://github.com/InfinityLoop1308/PipePipeExtractor
- Reference client (for how the extractor is used, read only): https://github.com/InfinityLoop1308/PipePipe
