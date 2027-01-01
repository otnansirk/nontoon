# Nontoon

A small, ad-free video player for Android car head units and phones. Search, trending, a player with an
audio-only mode, and a watch history that stays on your device. No account, no ads, no tracking.

> Status: early development (personal project). Not affiliated with any video platform.

## Features (v1 plan)

- Search with suggestions, large-thumbnail results
- Trending
- Player (Media3) with a quality cap for low-RAM head units
- Audio-only mode with background playback and media buttons
- Local watch and search history
- Update check against this repository's GitHub Releases

## Build

Requirements: JDK 25 (the upstream extractor targets Java 25), Android SDK with platform 37.

```sh
git clone --recurse-submodules https://github.com/otnansirk/nontoon.git
cd nontoon
echo "sdk.dir=/path/to/android-sdk" > local.properties
./build.sh            # output/Nontoon-debug.apk
```

Update the extractor to the newest upstream commit:

```sh
git submodule update --remote extractor
./build.sh
```

## Credits

- [PipePipeExtractor](https://github.com/InfinityLoop1308/PipePipeExtractor) (GPL-3.0), based on
  [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0)
- [PipePipe](https://github.com/InfinityLoop1308/PipePipeClient) (GPL-3.0): the playback token (BotGuard) helpers in
  `app/src/main/assets/po_token.js`
- [AndroidX Media3](https://developer.android.com/media/media3) (Apache-2.0)

## License

GPL-3.0. See [LICENSE](LICENSE).
