# Pulse Music

An offline music player for Android. It plays the songs already on the phone (no internet, no account).

- Songs, Albums, Artists, Playlists, search
- Play, pause, previous, next, seek bar, shuffle, repeat (off / all / one)
- Keeps playing with the screen off. Controls in the notification and on the lock screen. Bluetooth and headset buttons work
- Queue (jump, remove, play next, add to queue), kept on the phone with the last position
- Sleep timer (15 to 90 minutes) and a 5-band style equalizer with presets (uses the phone's own equalizer, if it has one)
- Playlists are saved on the phone

## Look
- Muso-style gradient header (Songs / Albums / Artists / Playlists), floating mini player with a spinning vinyl, and a **Me** screen
  (profile icon, top right): playing time, Style Center (5 header colours), scan songs, equalizer, sleep timer, app settings, about.
- Font: **Inter** (bundled, open-source). It is the closest free font to the one ChatGPT uses (Sohne is a paid font and cannot be put in an app).
  Files are in `app/src/main/res/font`; the font is set in `Theme.kt`.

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
   Without the secrets it still builds, but with a throwaway key and marks the release as a pre-release; that APK cannot update an earlier install.

Each build uses the run number as `versionCode`, so newer builds always count as updates.

## Change the name or package
- App name: `app/src/main/res/values/strings.xml`
- Package: `applicationId` and `namespace` in `app/build.gradle.kts`, and the `package` lines and folder `app/src/main/java/com/pulse/music`.

## Notes
- It lists files the phone marks as music and that are 10 seconds or longer (ringtones and voice notes are skipped).
- The first Android 13+ launch asks for permission to read audio and to show notifications. Without the notification permission the music
  still plays, but the notification controls will not show.
- Font license: Inter, (c) The Inter Project Authors, SIL Open Font License 1.1.
- Playing time counts while the app process is alive (it keeps counting with the screen off, but not if Android fully closes the app).

## Muso-inspired interface refresh

This revision refreshes the Pulse Music interface with a black-and-pink visual system, a multi-colour gradient library/profile header, a compact artwork mini-player, and expanded Me/preferences screens. It keeps the existing Media3 playback service, local MediaStore library, playlists, queue, sleep timer, and Android equalizer integration.

The Playback Settings and Language pages are honest about current support: background playback is already provided by the playback service; English is the currently available interface language; crossfade and volume normalization are not presented as working controls because they are not implemented by the current audio engine. Equalizer bands and device presets are exposed only when Android provides an equalizer for the active audio session.

## Fonts
Me > Font lets people pick the app font (Inter, Poppins, Fira Sans, Crimson Text, Anonymous Pro, Comic Relief, or the phone's own
sans-serif / serif / monospace / handwriting). It applies instantly and is remembered. Font files are in `app/src/main/res/font`; the list is in `Fonts.kt`.
Licenses: Inter, Fira Sans, Crimson Text, Anonymous Pro, Comic Relief and Poppins are all SIL Open Font License 1.1 (copies in `licenses/`).

## Dark theme
Me > Dark theme: AMOLED black (default), Dark (soft grey) or Midnight blue. Applies instantly and is remembered. Looks are defined in `Appearance.kt`.
