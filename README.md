# Pulse Music

An offline-first music player for Android. It plays the songs already on the phone, with no internet or account needed. Online features
(Google sign-in, Google Drive, and Fix songs / cover lookups) are optional.

- Songs, Albums, Artists, Playlists, search
- Play, pause, previous, next, seek bar, shuffle, repeat (off / all / one)
- Keeps playing with the screen off. Controls in the notification and on the lock screen. Bluetooth and headset buttons work
- Queue (jump, remove, play next, add to queue), kept on the phone with the last position
- Sleep timer (15 to 90 minutes) and a 5-band style equalizer with presets (uses the phone's own equalizer, if it has one)
- Playlists are saved on the phone
- Also: favorites, lyrics and synchronized lyrics, A-B repeat, folder browsing, Google Drive integration

## Look
- Gradient header (Songs / Albums / Artists / Playlists), floating mini player with a spinning vinyl, and a **Me** screen
  (profile icon, top right): playing time, Style Center (5 header colours), scan songs, equalizer, sleep timer, app settings, about.
- Font: **Inter** (bundled, open-source). It is the closest free font to the one ChatGPT uses (Sohne is a paid font and cannot be put in an app).
  Files are in `app/src/main/res/font`; the font is set in `Theme.kt`.

## Tech stack and requirements
| Item | Version |
|---|---|
| Android Gradle Plugin | 9.5.3 (built-in Kotlin; no separate `kotlin-android` plugin) |
| Gradle | 9.6.0 (minimum required by AGP 9.5) |
| Kotlin / Compose compiler plugin | 2.2.10 |
| JDK | 17 |
| `compileSdk` / `targetSdk` / `minSdk` | 37.1 / 37 / 26 (Android 8.0 or newer) |
| Compose BOM (UI, Material 3 1.5.0) | 2026.12.00 |
| Media3 (exoplayer, session, common, ui, all the same version) | 1.11.1 |
| AndroidX Core / Activity Compose / Lifecycle | 1.19.1 / 1.13.0 / 2.11.1 |
| Coil (images) | 3.3.0 (`coil-compose` + `coil-network-okhttp`) |

Notes:
- Coil 3 uses the `coil3.*` packages (for example `coil3.compose.AsyncImage`). Loading images from http/https needs the
  `coil-network-okhttp` dependency, which is already included.
- The Material 3 / Compose / Core versions above require `compileSdk` 37.1 and AGP 9.1.0 or newer (AGP 9.5.3 is used; it supports API 37). Do not lower them to make a build pass.
- Keep every `androidx.media3` module on the same version.
- Building locally needs Android Studio with a version that supports AGP 9.5, the Android 37 SDK and JDK 17.

## Build and release (GitHub)
1. Create a **private** GitHub repository and upload everything in this folder (keep `.github/workflows`).
2. **Create your signing key once** (needed so every new version installs over the old one):
   1. Actions tab -> **Create signing key** -> Run workflow.
   2. Open the run, download the artifact `signing-key-KEEP-PRIVATE`, unzip it.
   3. Repo **Settings -> Secrets and variables -> Actions -> New repository secret**. Add 4 secrets:
      `KEYSTORE_BASE64` (whole text of `keystore.base64.txt`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (values are in `secrets.txt`).
   4. Save `release.jks` and `secrets.txt` somewhere safe (cloud drive + another copy). **If you lose the key you can never update the app
      for people who installed it, and Google Play will not accept updates.** Never share it or commit it.
3. Actions tab -> **Build Release APK** -> Run workflow (it also runs on every push to `main`). It publishes a GitHub Release
   with `PulseMusic.apk` (install on phones) and `PulseMusic.aab` (for Google Play).
   The workflow uses JDK 17 and Gradle 9.6.0 (see the `Tech stack` table). Without the secrets it still builds, but with a throwaway key and marks the release as a pre-release; that APK cannot update an earlier install.

Each build uses the run number as `versionCode`, so newer builds always count as updates.

## Change the name or package
- App name: `app/src/main/res/values/strings.xml`
- Package: `applicationId` and `namespace` in `app/build.gradle.kts`, and the `package` lines and folder `app/src/main/java/com/giftkapokola/pulsemusic`.

## Notes
- It lists files the phone marks as music and that are 10 seconds or longer (ringtones and voice notes are skipped).
- The first Android 13+ launch asks for permission to read audio and to show notifications. Without the notification permission the music
  still plays, but the notification controls will not show.
- Font license: Inter, (c) The Inter Project Authors, SIL Open Font License 1.1.
- Playing time counts while the app process is alive (it keeps counting with the screen off, but not if Android fully closes the app).

## Interface refresh

This revision refreshes the Pulse Music interface with a black-and-pink visual system, a multi-colour gradient library/profile header, a compact artwork mini-player, and expanded Me/preferences screens. It keeps the existing Media3 playback service, local MediaStore library, playlists, queue, sleep timer, and Android equalizer integration.

The Playback Settings and Language pages are honest about current support: background playback is already provided by the playback service; English is the currently available interface language; crossfade and volume normalization are not presented as working controls because they are not implemented by the current audio engine. Equalizer bands and device presets are exposed only when Android provides an equalizer for the active audio session.

## Fonts
Me > Font lets people pick the app font (Inter, Poppins, Fira Sans, Crimson Text, Anonymous Pro, Comic Relief, or the phone's own
sans-serif / serif / monospace / handwriting). It applies instantly and is remembered. Font files are in `app/src/main/res/font`; the list is in `Fonts.kt`.
Licenses: Inter, Fira Sans, Crimson Text, Anonymous Pro, Comic Relief and Poppins are all SIL Open Font License 1.1 (copies in `licenses/`).

## Dark theme
Me > Dark theme: AMOLED black (default), Dark (soft grey) or Midnight blue. Applies instantly and is remembered. Looks are defined in `Appearance.kt`.

## Accounts (profile)
Me > tap your name at the top. Create a profile on the phone (name + photo) or "Continue with Google" (fills in name, email, photo).
Stored on the phone only (`Account.kt`). Sign out removes the profile, never the music, playlists or backups.
Google sign-in uses the same Android OAuth client as Google Drive (package name + signing key), no extra setup.

## Fix songs
Auto-fix now asks Deezer first, then MusicBrainz, then iTunes (`SongFix.kt`), accepts a longer length difference when the
artist is known and the title is identical, and also checks songs whose album is just a folder name (Download, WhatsApp Audio...).
`LOGIC_VERSION` was raised to 4, so every song gets one more automatic try after updating.

## Me screen
Me shows one short menu. Everything else is under Me > Settings (`SettingsHubPage` in `Me.kt`).

## Sound effects, skip buttons, covers
- Equalizer > **Sound effects**: 15 one-tap looks (Spatial, HiFi, Studio, Live Concert, Bass...) that set the equalizer, bass, surround and reverb together (`SoundEffects.kt`).
- Player: back / forward 10 seconds buttons next to the time.
- **Cover pass** (`Covers.kt`): after Auto-fix, songs with correct title and artist but no cover get one from Deezer. Text is never changed.

## Settings and About redesign
Me > Settings and About Pulse use one list style (outline icon, title, grey help line, thin arrow, CAPS section names). Shared pieces are in `SettingsUi.kt`
(`SetScaffold`, `SetHeader`, `SetRow`, `SetSwitchRow`). The playback options are split into parts: `PlaybackSettingsPage(vm, onBack, section)`.
About links come from `SocialLinks` in `Me.kt` (empty link = row hidden). Info pages (About, What's New, Features, Licenses, Copyright, Legal) are plain text in `SettingsUi.kt`.
