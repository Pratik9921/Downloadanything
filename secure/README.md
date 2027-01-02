# Secure 8.2 preview

Secure is an Android 10+ video browser. The app installs alongside LocalClip and Secure 8.1 with the application ID **app.secure.browser.origin**. Bookmarks, settings, cookies and folder permissions are separate. The new Gradle module lives here. The repository's original src, build.sh, manifest and tests are retained for the 7.2 build and do not run inside Secure.

## Try it

- Enter an HTTPS URL or search with Google. Use the menu to open YouTube's mobile site. Tap the counter to switch tabs. Home leaves the current tab open.
- Regular tabs default to Mozilla GeckoView and the full uBlock Origin Firefox extension. The browser waits for the two built-in extensions to start before opening the first normal site. uBlock may download filter updates. Open the shield to manage site blocking and filter lists. Some in-stream ads may remain.
- The YouTube shortcut opens https://m.youtube.com/ directly with the default mobile user agent. The site supplies the layout and video controls. Secure does not inject a replacement player, resize videos or force zoom.
- Turn off **uBlock Origin for new tabs** in browser settings to use Android WebView with Brave adblock-rust. Existing tabs stay open with their own engine. Private and proxy sessions always use WebView, preserving isolated storage and proxy routing. Each engine uses its own site logins.
- The small red **↓** on the right of a normal or proxy page opens the download sheet. Drag it up or down to move it. The green dot indicates a potential source, before the server and format checks. Exit fullscreen to see the button. Private tabs do not save files.
- Tap the arrow to check the current page, including players loaded after navigation. Choose a file and tap **Download** or convert a supported audio track to **MP3** on this device. Download only material you have permission to save. The app saves direct HTTPS files and some finite, unencrypted HLS playlists with video and audio together on one origin. It preserves the source container, TS or fragmented MP4. Paused HLS jobs restart.
- Secure does not forward session cookies or decrypt streams. Live video, separate tracks, DASH, restricted files, expiring URLs and players with only blob sources may offer no usable file. The app skips YouTube playback fragments. In a normal tab, use **Open in YouTube** for the site's offline option when available.
- The downloads panel shows queued and active files, speed and progress. Saved files are in **Downloads/Secure**. Allow temporary storage for the input and final file. Eligible downloads use two to four concurrent ranges and save complete ranges to private storage. A new connection must confirm the same strong ETag, size and requested range. Other downloads restart. After a process restart tap Resume. A server may refuse a direct file. There is no guaranteed speed or file size.
- Under **Status saver**, choose WhatsApp or WA Business, then allow read access to the Media folder or the hidden .Statuses folder. Return to the status saver after viewing a status. Only locally cached photo and video files exposed by Android are available. Tap to preview in your media viewer, tick items and tap Save. Files go to Pictures/Secure/Status or Movies/Secure/Status. Disconnect revokes the chosen folder grant where it is not shared by the other account type.

## Privacy and limits

- The app keeps local history off initially. Bookmarks and unfinished download addresses are stored in app-private storage. Completed downloads drop the saved source address. Both engines may store site data. Search and browsing still contact third parties.
- Private tabs require Android System WebView multi-profile support. They use a separate WebView data directory, a per-session profile, no app history and a screenshot restriction. Profile deletion is attempted on close and on the next session. This is not a guarantee of forensic erasure.
- In **Proxy tab**, enter a query or address. **Go in normal tab** uses your ordinary internet connection. With no query, **Open Google** takes you to Google's homepage. Neither action requires a server.
- To route requests through your own trusted HTTP proxy, supply its host and port and select **Open through proxy**. That window uses a separate process. Navigation waits for WebKit to accept the override. Its file queue uses the configured server and has no automatic direct fallback. **Google in normal tab** explicitly leaves the proxy. No relay or proxy credentials are bundled. This feature cannot hide all device traffic or guarantee anonymity, non-HTTP routing or access to any particular site.
- The Android app requests no broad storage, location, microphone or camera permissions. HTTPS, third-party cookie restrictions and Safe Browsing are enabled. The media extension uses a session-scoped native port for media metadata on top-level HTTPS pages. Web pages have no access to the extension port. The app does not monitor the clipboard in the background.

## Build from the repository root

Linux x86-64, JDK 17, Gradle 9.9.4, Android SDK 37.2 with build tools 37.0.0, Python 3 and curl, Android NDK r27d (27.3.13750724) and Rust 1.90.0. The CI workflow shows the full setup. Run the native preparation scripts again after a Gradle clean.

    cd secure
    rustup override set 1.90.0
    rustup target add aarch64-linux-android armv7-linux-androideabi
    export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.3.13750724
    bash scripts/shields.sh
    bash scripts/audio.sh
    gradle :app:testReleaseUnitTest :app:assembleRelease
    "$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --verbose app/build/outputs/apk/release/app-release.apk

Gradle runs scripts/extension.py to verify the pinned Mozilla archive by SHA-256 and unpack uBlock Origin with its original sources and license. Use -Pabi=arm64-v8a to build a smaller ARM64 APK. The default build includes both ARM targets. There is no need to install Firefox separately.

To use your own signing identity set SECURE_KEYSTORE to an absolute path and provide SECURE_STORE_PASS, SECURE_ALIAS and SECURE_KEY_PASS in the environment. CI uses SECURE_KEYSTORE_BASE64 for the encoded keystore. Without signing secrets it produces test builds with a temporary debug identity. Different signing identities cannot update one another. Keep production signing keys outside source control.

The app packages the network rules generated at build time. The Rust builder tests serialization and request matching before packaging. The JVM tests cover URL validation, filtering of media candidates, HTTP range responses, local progress restoration, changed resources and fallback behavior. Live site compatibility, download throughput, large files and OEM storage behavior require tests on real devices.

See [SecureCredits.txt](../assets/SecureCredits.txt), [Credits.txt](../assets/Credits.txt), [GPL3.txt](../assets/GPL3.txt), [LAME-LICENSE.txt](../assets/LAME-LICENSE.txt) and [Cargo.lock](shields/Cargo.lock) for dependencies and filter attribution.

Optional Android framework smoke test from this directory

    gradle -PuiChecks :app:testDebugUnitTest

The simulated UI test uses the WebView setting after checking the default engine and YouTube URL. It exercises the activity, tabs, red arrow before and after detection, site shield toggle, bookmarks and sheets in Robolectric. It writes images under app/build/reports/secure. Use real devices to check site playback, SAF grants and network routing. For a native shield on the Linux test host build the host library with cargo build --release --lib --locked inside shields and set SHIELDS_HOST_LIB to the absolute path to shields/target/release.
