# Pulse Music

An offline music player for Android. It plays the songs already on the phone (no internet, no account).

- Songs, Albums, Artists, Playlists, search
- Play, pause, previous, next, seek bar, shuffle, repeat (off / all / one)
- Keeps playing with the screen off. Controls in the notification and on the lock screen. Bluetooth and headset buttons work
- Queue (jump, remove, play next, add to queue), kept on the phone with the last position
- Sleep timer (15 to 90 minutes) and a 5-band style equalizer with presets (uses the phone's own equalizer, if it has one)
- Playlists are saved on the phone

## Build (GitHub)
1. Create a new GitHub repository and upload everything in this folder (keep `.github/workflows/build.yml`).
2. Open the **Actions** tab, run **Build APK** (it also runs on every push to `main`).
3. When it finishes, open the run and download the **PulseMusic-debug-apk** artifact. Unzip it and install `app-debug.apk` on the phone
   (allow "install unknown apps" for your browser or file manager).

## Change the name or package
- App name: `app/src/main/res/values/strings.xml`
- Package: `applicationId` and `namespace` in `app/build.gradle.kts`, and the `package` lines and folder `app/src/main/java/com/pulse/music`.

## Notes
- It lists files the phone marks as music and that are 10 seconds or longer (ringtones and voice notes are skipped).
- The first Android 13+ launch asks for permission to read audio and to show notifications. Without the notification permission the music
  still plays, but the notification controls will not show.
