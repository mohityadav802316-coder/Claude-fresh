# Mohit Music

Android music player and streaming app by **Mohityadav** (`com.mohityadav.mohitmusic`). Kotlin, Jetpack Compose, Media3.

> **Build status of this source drop:** only the `core` module was compiled and unit tested (7 tests passed), using the Kotlin compiler directly, not Gradle.
> The Android modules and `youtube-connector` have **not** been compiled or run. The first GitHub Actions run is their first real build.

## Features
- Home: continue listening, recently played and added, recommendations, trending, playlists, recent searches.
- YouTube: search videos, channels and playlists, suggestions, open or share a link, audio quality choice, fresh URL on expiry.
- Playback: queue, shuffle, repeat one/all, seek, background play, notification and lock-screen controls, audio focus, headphone unplug pause, queue restore.
- Library: favorites, saved tracks, device audio, picked files, personal playlists, history, saved channels with update notifications.
- Downloads: direct https audio links only, with progress, pause, resume, cancel and a chosen folder.
- Settings: theme, quality, playback behaviour, notifications, download folder, cache, history, privacy, licenses.

## Modules
| Module | Contents |
|---|---|
| `app` | Screens, navigation, view model, dependency wiring, channel refresh |
| `core-ui` | Theme and reusable Compose components |
| `core` | Track model, provider interface, stream selection (pure Kotlin) |
| `music-engine` | `MusicEngine` API and the Media3 `PlaybackService` |
| `youtube-connector` | NewPipe Extractor wrapper and `YouTubeAudioProvider` |
| `data` | Room, settings, queue storage, device audio, downloads |

The engine depends only on `core`. UI talks to `MusicEngine`; the engine asks `ProviderRegistry` for a playable URL just before loading.

## Requirements
JDK 17, Android SDK 35, a recent Android Studio, Android 8.0 (API 26) or newer device.

## Open and build
Open the folder in Android Studio, let Gradle sync, then run `app`. From a terminal:

    ./gradlew :app:assembleDebug     # APK in app/build/outputs/apk/debug/
    ./gradlew test lintDebug

## Upload to GitHub
Create an empty repository, then from this folder:

    git init -b main
    git add -A
    git commit -m "Mohit Music"
    git remote add origin https://github.com/YOUR_NAME/Mohit-Music.git
    git push -u origin main

Phone only: create a repository with a README, upload `Mohit-Music.zip` with *Add file > Upload files*,
then open *Code > Codespaces > Create codespace* and run:

    unzip -o Mohit-Music.zip && cp -a Mohit-Music/. . && rm -rf Mohit-Music Mohit-Music.zip
    git add -A && git commit -m "Add Mohit Music" && git push

## GitHub Actions
- `android-build.yml`: push, pull request, manual. Uploads the debug APK (and unsigned release APK on `main`).
- `android-test.yml`: push, pull request, manual. Unit tests, lint, reports.
- `android-release.yml`: `v*` tag or manual. Release APK and AAB.

To get the APK: **Actions** tab > a successful run > **Artifacts** > `mohit-music-debug-apk` (a zip containing the APK).

## Release signing
    keytool -genkeypair -v -keystore release.jks -alias mohit -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 release.jks

In *Settings > Secrets and variables > Actions* add `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Never commit the keystore. Without the secrets the release files are labelled UNSIGNED and cannot be installed as they are.

## Add another audio provider
1. Add a value to `SourceType` in `core`.
2. Implement `AudioProvider.resolve` to return a playable URL.
3. Register it in `MohitApp.providers` and create `Track.of(yourSource, ...)` items from your search UI.

## Known limitations
- YouTube changes often. When playback stops working, update `newpipe` in `gradle/libs.versions.toml`.
- Some videos cannot play: live, age-restricted, private, paid, region-blocked, or requiring extra verification.
- No YouTube sign-in or account subscriptions. Saved channels are local; refresh is about every 12 hours.
- YouTube downloading is deliberately not provided.
- One page of search results; large playlists are limited to 300 items.
- No lock-screen "resume after reboot" card. Direct HLS/DASH links are not supported.
- Long downloads can be paused by Android and continue later.
- Dependency versions are a conservative compatible set, not necessarily the newest.

## Legal
GPL-3.0-or-later, because it links NewPipe Extractor. See `LICENSE` and `NOTICE`. If you distribute the APK, provide the source.
YouTube's Terms of Service restrict third-party extraction and background playback, so this app is likely to be rejected by Google Play.
No DRM or access control is bypassed. You are responsible for following copyright law and service terms.
