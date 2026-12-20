# Jelly Pop — casual puzzle game for Android (Kotlin)

[![build](https://github.com/ziso96/jellypop/actions/workflows/build.yml/badge.svg)](https://github.com/ziso96/jellypop/actions/workflows/build.yml)

A colourful pop-the-jellies puzzle game for Android, written in **Kotlin** with a hand-made 2D engine: one custom `View` that draws everything on a `Canvas`, with no game engine and no third-party UI libraries.

**Project page:** [ziso96.github.io/jellypop/](https://ziso96.github.io/jellypop/) · **Try it on a phone:** [demo APK](https://github.com/ziso96/jellypop/releases/latest) (Android 8.0+, test ads)

<p>
  <img src="store/graphics/screen1_menu.png" width="200" alt="Main menu">
  <img src="store/graphics/screen2_play.png" width="200" alt="Gameplay">
  <img src="store/graphics/screen3_skins.png" width="200" alt="Skins">
</p>

## Gameplay

- Tap a group of touching jellies of the same colour to pop them before the board fills up.
- **Three modes:** Play (high score), Zen (no game over) and Daily (a new seeded challenge every day, with a streak).
- **Special jellies:** bombs blast their neighbours and electric jellies chain lightning. A bomb next to an electric jelly sets off a screen-clearing **MEGA BLAST**.
- **20 unlockable skins:** five unlock by playing, the rest with optional rewarded ads.
- Each mode has its own settings for how many jellies appear and how fast. Music, sound effects and vibration each have their own switch.
- Available in English, Azerbaijani and Russian (per-app language).

## Technical highlights

| Area | Details |
|---|---|
| Rendering | Custom `GameView` (~2,200 lines): game loop, physics-like blob motion, gradients, particles and screen shake, all on `Canvas` |
| Game logic | Flood-fill grouping of touching blobs, chain reactions for bombs and electric jellies, combo multiplier, seeded daily puzzles |
| Audio | Procedural sound effects (`Sounds.kt`) and a generated music loop (`Music.kt`), with no audio files to ship |
| Monetisation | Google AdMob rewarded ads only (no banners or pop-ups), plus Google UMP consent for GDPR |
| Privacy | In-app privacy policy (`PrivacyActivity`); the store version is in `store/privacy-policy/` |
| Build | Gradle Kotlin DSL, AGP 8, Kotlin 2, minSdk 26 / targetSdk 36, R8 minify and resource shrinking |
| Secrets | The upload key, `keystore.properties` and the real AdMob ids (`admob.properties`) are git-ignored. Builds without them use Google's test ad ids |

## Project structure

```
app/src/main/java/com/jellypop/game/
  MainActivity.kt     activity, lifecycle, immersive mode
  GameView.kt         the whole game: states, input, logic and drawing
  Sounds.kt, Music.kt procedural audio
  Ads.kt              rewarded ads and consent (AdMob + UMP)
  PrivacyActivity.kt  privacy policy screen
store/                Play Store listing texts, graphics and privacy policy
```

## Build

Open the folder in Android Studio, or from the command line:

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

Release builds need your own `keystore.properties` (created with `make-upload-key.ps1`) and, optionally, an `admob.properties` file with your AdMob ids.

## License

All rights reserved. The source is published for reading and evaluation only. See [LICENSE](LICENSE).
