# Secure 8.2 preview

[Browser features, privacy limits and build instructions](secure/README.md) · [Android source](secure/app/src/main) · [Native ad blocker](secure/shields)

The new app is built from the secure directory. The material below describes the archived LocalClip 7.2 application.

---

# LocalClip 5.4

Android 10+ (API 29), ARM64. Native Java UI with a Python resolver, FFmpeg for separate tracks and LAME for MP3. Package ID `app.localclip.mp4`. This is a command-line Android project.

## Build on Linux or Windows with WSL2

Use x86-64 Linux, JDK 21, Python 3.11+, curl, zip, unzip and binutils. On Ubuntu 24.04 run the following from the project directory.

```sh
sudo apt-get install openjdk-21-jdk-headless python3 curl zip unzip binutils
bash build.sh
```

The first run needs internet access. The script downloads the Android SDK platform and build tools, ECJ, Android native libraries, JNA and Python packages. Check the upstream licenses before use or distribution. The script checks SHA-256 digests against `tools/SHA256SUMS`. Allow about 2 GB free space. Later builds reuse `.cache`. Remove old temporary build directories under `build/` when no build is running.

The script runs host tests and verifies the generated `dist/LocalClip.apk`. The optional `CheckEnc.java` desktop encoder test requires desktop JNA 5.17.0 and libmp3lame. The build compiles it but does not run it.

## Signing

Each checkout generates a local debug key in `.keys/` on first build. Reuse that directory for compatible local debug updates. The original APK signing key and password are private and excluded. A fresh debug build cannot replace an installation signed by the original key. Use a separate Android test device or emulator supporting ARM64. Never commit real signing credentials or deploy the debug key for production.

## Code map

- `src/Main.java` handles the UI, WebView and URL sharing.
- `src/Links.java` and `assets/domains.txt` provide routing and in-app filters.
- `src/Resolver.java` and `src/resolve.py` find public media and select formats.
- `src/VideoJob.java` and `src/Transfer.java` download and merge streams.
- `src/AudioJob.java` and `src/Encoder.java` convert audio.
- `src/LocalMedia.java` copies media selected through Android's document picker.
- `AndroidManifest.xml`, `res/`, `assets/`, `tools/` and `tests/` contain configuration, resources, build utilities and tests.

Use media you have permission to save. Public links may fail or expire. The app does not handle DRM or private account access. Pause/resume is session-scoped and depends on server behavior. Merging can require about twice the output size in free storage. A successful build and desktop tests cannot establish device compatibility or support for every site. Test on Android before release.

See `assets/Credits.txt` and the included notices. Third-party dependencies are fetched at build time. Review redistribution requirements before publishing builds.

## Version 4.1

Video and audio transfers now run concurrently for separate tracks. The speed indicator measures combined throughput in decimal MB/s. Temporary network errors during downloads trigger up to three retries with backoff. A server must honor byte ranges to continue from an existing offset. Changed files, expired links and invalid range responses stop the transfer. Instagram post URLs are normalized before public lookup. A transient lookup error can be retried once within the existing timeout. Neither a particular speed nor media availability is guaranteed.

## Version 5.0

Find Video lists available qualities and shows frame dimensions, including portrait video. For a given height the resolver prefers a combined MP4. Separate streams download concurrently. Android MediaMuxer copies encoded packets to a pending Downloads item and FFmpeg can retry with AAC audio. Both paths check for audio and video samples before publishing a combined output. A source without sound cannot supply missing audio.

The Downloads tab lists the app's visible MediaStore downloads in Download/LocalClip. Open a file with the system viewer or share it. The in-app browser ad switch is now in the header. Android device testing is still required, particularly for storage providers and codec-specific behavior.

## Version 5.1

Paste or share a supported public video link to begin lookup. Choose Download video or MP3 immediately, even while lookup is running. Tap the pending action again to cancel. Leaving the app before lookup finishes clears that pending choice. No download starts just from pasting a URL.

Auto selects the highest pixel count among supported video formats with sound for that clip. The source platform may have compressed the upload. Lower resolutions remain optional. MP3 uses the separate audio source when available, buffers it in private cache and removes the temporary file after conversion. Otherwise the system media reader opens the original source.

Equivalent YouTube watch, share and Shorts URLs reuse the same lookup. Six successful lookups can be kept in memory for ten minutes for canonical YouTube links and two minutes elsewhere. Refresh link skips this memory cache. Some sites still require manual playback in the browser.

## Version 5.2

Public HTTPS pages on additional domains now use the bundled yt-dlp site extractors or the generic extractor before WebView fallback. Pasting or sharing a link initiates lookup and may load the page. Only use trusted URLs and authorized media. Direct MP4 and separate audio/video remain supported. The lookup uses format preference `bv*+ba/b` and the Android app manages downloads and MP4 output.

Finite unencrypted HLS media playlists containing combined audio and video can be saved through a temporary file. Separate HLS renditions, byte-range playlists, discontinuities, live broadcasts, DRM and access-controlled pages are unsupported. Some pages still require tapping Play in the in-app browser. The app does not provide private browsing. Saved files can be visible in Downloads and other media apps.

## Version 5.3

The app starts a Python worker in the background. It reuses imports between lookups, creates a fresh extractor session for each request and stops the worker after two idle minutes. A lookup timeout is 65 seconds. The runtime and merge libraries use the Android version code for extraction. The first launch after an update may take longer. YouTube paste starts immediately. The worker preloads the YouTube extractor and registers only that site for canonical videos. The first pass skips unsupported DASH manifests, keeps HLS and uses a five-second socket timeout with no extra retries. This is a per-operation limit, not a total time guarantee. YouTube keeps webpage and player configuration requests so a reduced set of formats is less likely. A failed or empty lookup can retry with normal site settings. Logcat shows counts, elapsed time and generic failures. External error text, links and tokens are excluded.

Sharing a link reuses the main screen. The in-app browser supports fullscreen playback when the site offers it. Browser settings enables third-party cookies for this session separately from Ad Block. Third-party cookies start off. Downloads reuses rows and asks before deleting a file from the device.

The supplemental EasyList and EasyPrivacy rules in assets/easylist.txt exclude domain duplicates from assets/domains.txt. Run tools/filters.py from the project root with an EasyList checkout to regenerate this subset. Filter matches and site boundaries are approximate. The build runs offline tests. Android WebView, on-device speed, RAM and power usage still need device testing.

The download arrow queues one request while checking. If YouTube returns no usable stream, Retry video runs another lookup without asking for playback. Browser fallback on other pages can start a queued download for a single detected MP4 present in the page markup. Ambiguous candidates require confirmation. Browser requests expire after 20 seconds. Leaving the activity cancels queued actions.
