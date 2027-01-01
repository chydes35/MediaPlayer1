# Collin Player

Personal-use Android media player for local files and home servers. Built with Kotlin, Jetpack Compose, Material 3 Dynamic Color, and AndroidX Media3 / ExoPlayer.

## What it does

- Plays local audio and video from MediaStore and Storage Access Framework folder trees
- Browses saved SMB/CIFS, WebDAV, and HTTP directory listings (or a direct HTTP URL)
- Keeps playing when the screen is off or you switch apps, including audio from video files
- Shows the system media notification and lock-screen controls with the current title and artist (play/pause, skip, seek)
- Library views for songs, albums, artists, folders, recently played, favorites, and basic playlists
- Separate Videos grid with thumbnails
- Persistent mini-player / Now Playing bar
- Full-screen audio and video players
- Picture-in-Picture for video
- Video gestures: double-tap to seek, swipe left for brightness, swipe right for volume
- Playback speed, audio track and subtitle selection (SRT, and ASS/SSA when the container or sidecar exposes them)
- Resume position, sleep timer, and a platform equalizer when the device provides one
- Audio focus handling and pause on headphone disconnect

## Background and screen-off playback

Playback does **not** live in the Activity.

1. `PlaybackService` is a Media3 `MediaSessionService`. It creates the `ExoPlayer` and `MediaSession` in `onCreate()` and releases them only in the service `onDestroy()`.
2. The manifest declares `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, and `WAKE_LOCK`. The service uses `android:foregroundServiceType="mediaPlayback"` and the `androidx.media3.session.MediaSessionService` intent filter.
3. ExoPlayer is built with:
   - `AudioAttributes` for media usage and audio focus
   - `setHandleAudioBecomingNoisy(true)` so unplugging headphones pauses playback
   - `setWakeMode(C.WAKE_MODE_LOCAL)` for local files
   - `C.WAKE_MODE_NETWORK` while the current item is SMB, HTTP, or HTTPS, so Wi-Fi stays available with the screen off
4. `MainActivity` talks to the service through a `MediaController`. Disposing the Activity disconnects that controller only. It does not call `player.release()`.
5. Media3 publishes the media notification and lock-screen controls from the session. Each `MediaItem` carries title, artist, and artwork when those are known, so the lock screen shows the current track instead of a generic service title. Previous and next appear when the queue has more than one item. Notification taps reopen `MainActivity`.

Video files keep their soundtrack in the background the same way: the video surface is owned by the UI, but the decoder and audio sink stay in the service.

## Add a local network share

1. Open the **Network** tab and tap **+**.
2. Choose **SMB**, **WEBDAV**, or **HTTP**.
3. Enter a name, host or IP, optional port, and folder/share path.
   - SMB example: host `192.168.1.20`, base path `Media` (the share name, then optional subfolder)
   - WebDAV example: host `192.168.1.20`, port `5005`, base path `music`, HTTPS if the server requires it
   - HTTP example: host `http://192.168.1.20:8080/files` or host + path for a simple directory listing
4. Optional username and password are stored with Android Keystore encryption. Passwords are not written into playback URIs.
5. Tap **Test**, then **Save**. Open the location to browse folders and play a file.

The phone and server must be on the same LAN (or VPN). Cleartext HTTP is allowed because home servers often do not use TLS.

If browsing fails, the app shows a short reason: host not found, connection refused, timeout, authentication failure, or the server’s HTTP/SMB error. Use **Retry** after the server is reachable again.

## Build

Requirements: JDK 17+, Android SDK Platform 37.2, build-tools 37.

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

```bash
./gradlew testDebugUnitTest
```

## Test background playback and PiP

These checks need a physical device or emulator. A command-line `assembleDebug` only proves the app compiles.

### Background / screen-off audio

1. Install the debug APK and grant media + notification permissions.
2. Play a local song.
3. Press Home or switch to another app. Audio should continue, and the media notification should stay visible.
4. Turn the screen off. Audio should continue.
5. From the lock screen or notification, pause, skip, and seek.
6. Unplug headphones or disconnect Bluetooth audio. Playback should pause.
7. Repeat with a video file, leave the player, and confirm the soundtrack continues.

### Picture-in-Picture

1. Play a video in the full-screen player.
2. Tap the PiP icon, or leave the app with Home while the video is playing.
3. The video should shrink into a PiP window and keep playing.
4. Expand PiP to return to the app.

### Network

1. Add a share as described above.
2. Browse a folder and play a track.
3. Turn the screen off and confirm streaming continues.
4. Enter a wrong password and confirm the error is readable, then correct it and reconnect with **Retry**.

## Architecture

- `ui/` Compose screens and view models
- `domain/` library models and parsers
- `data/` MediaStore, SAF, network browsers, credential vault
- `playback/` `MediaSessionService`, MediaController bridge, equalizer

`PlaybackService` and the network data sources are commented so additional protocols can be added behind `AppDataSourceFactory`.

## Known gaps

- Crossfade, a visualizer, and a full `.lrc` lyrics pane are not included
- Sidecar SRT/ASS files are attached when the player can see a sibling file next to the media; scoped storage can hide that path, so embedded tracks remain the reliable fallback
- SMB browsing currently lists one folder at a time and expects the share name in the location path
- No emulator or device was available in the environment that produced the first build, so playback, PiP, and lock-screen controls still need on-device confirmation
