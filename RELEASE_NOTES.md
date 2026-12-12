## What's new

### New
- **Match wallpaper colors** (Android 12 and newer): turn it on under Dark theme and the highlights, buttons and selected items follow the colors of your wallpaper. Backgrounds stay as you chose them.
- **Quick Settings tile**: add the Pulse tile to play or pause from the notification shade. It shows the current song.
- **App icon shortcuts**: long-press the Pulse icon for Shuffle all, Favorites (shuffled) and Resume.
- **Pitch control**: raise or lower the pitch by up to 6 semitones from the player's More menu. A switch decides whether changing the speed also changes the pitch.
- **Sound profile per output**: on the equalizer page, turn on Sound profile per output and save your equalizer and effects separately for the speaker, wired headphones and Bluetooth. Pulse loads the right one when the output changes.
- **Duplicate finder** (Settings > Music library): finds songs that are on your phone more than once, suggests keeping the best quality copy, and lets you delete the rest. On Android 11 and newer the deleted copies go to the phone's trash first.
- **Scrobbling** (Settings > Insights): send your plays to ListenBrainz or Last.fm. Nothing is sent until you connect an account, and plays made offline are sent later.
- **Open Now Playing when a song starts** (Settings > Playback Behaviour): choose whether tapping a song opens the full player or just starts the music with the mini player. It is off by default, as before.
- **More reliable playback on small and busy phones:**
  - Short playback errors (a weak connection, a busy audio output) are retried up to three times before Pulse skips a song, and Pulse tells you when it stops after several failures.
  - Songs streamed from Google Drive keep the Wi-Fi connection awake.
  - When the phone runs low on memory, Pulse switches crossfade off for ten minutes and gives the memory back. Background song and cover lookups run two at a time on low-memory phones.
  - New **Keep Pulse running** page (Settings > Playback): shows whether battery restrictions can close Pulse, opens the right phone settings, and lists the reasons Android closed Pulse earlier (Android 11 and newer).

### Cleaner, more even sound
- Volume normalization now works like Sound Check. Each song is measured once and moved toward the same loudness (about -16 LUFS), so quiet and loud songs play at a similar level. Loud songs are turned down, and quiet songs are lifted only as far as they can go without clipping.
- Songs are measured in the background the first time you play them, and the next song is measured ahead of time. Results are remembered, so each song is only measured once. Songs streamed from Google Drive are not measured.
- Volume normalization no longer adds a fixed boost to every song.
- The equalizer, sound effect looks and bass boost now lower the volume by the amount they boost, so they no longer make music harsh or crackly. The equalizer page shows how much the volume was turned down.

### Improvements
- The song that fades out during a crossfade now plays at the same level as before the fade, with no jump in volume.
- Changes to the sound glide smoothly, with no clicks.
