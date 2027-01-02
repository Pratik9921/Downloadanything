# Secure 8.4 preview

Secure is an Android 10+ video browser. The app installs alongside LocalClip and Secure 8.1 with the application ID **app.secure.browser.origin**. Bookmarks, settings, cookies and folder permissions are separate. The standalone 8.4 preview uses **app.secure.browser.origin.preview84**. Keep 8.3 installed to retain its logins and bookmarks. Only a build with the original package name and signing key can update 8.3 in place. The repository's original src, build.sh, manifest and tests are retained for the 7.2 build and do not run inside Secure.

## Try it

- Enter an HTTPS URL or search with Google. Use the menu to open YouTube's mobile site. Tap the counter to switch tabs. Home leaves the current tab open.
- Regular tabs default to Mozilla GeckoView and the full uBlock Origin Firefox extension. The normal tab warms the browser and extensions from the start page. This does not preload a YouTube URL. uBlock may download filter updates. Open the shield to manage site blocking and filter lists. Some in-stream ads may remain.
- The YouTube shortcut opens https://m.youtube.com/ directly with the default mobile user agent. The site supplies the layout and video controls. Secure does not inject a replacement player, resize videos or force zoom.
- Turn off **uBlock Origin for new tabs** in browser settings to use Android WebView with Brave adblock-rust. Existing tabs stay open with their own engine. Private and proxy sessions always use WebView, preserving isolated storage and proxy routing. Each engine uses its own site logins.
- During mobile YouTube playback the address bar hides. Tap the down chevron next to Back to reveal it. Pausing, leaving the video or opening a different site brings it back. Use the site’s fullscreen control for immersive video.
- **Background playback** is on in normal GeckoView tabs. Press Home while audio is playing. Tap the playback notification to return or use Pause to stop the sound. Switch it off in **Privacy settings**. Sites can pause their own players or require an eligible account. Switching tabs stops the old player. WebView, private and proxy tabs pause when the activity stops. In a regular WebView tab, **Menu → Open for background play** copies the page to a new GeckoView tab with separate site logins and enables background audio. Tap Play there before pressing Home.
- Returning to a running task keeps the selected tab. If Android rebuilds the activity, its task state can restore up to ten normal HTTPS tabs, loading the selected tab first. It skips long URLs, common token parameters and playback CDN hosts. Position and scroll are best effort on a single finite player. Live pages, browser history, forms, private sessions and proxy sessions are not reconstructed. Removing the task or force-stopping Secure can discard this state.
- Tap **Download** at the bottom of the screen. Select the source or quality and **Save video**, **Save audio** or **MP3**. Direct HTTPS links and some finite, unencrypted, single-origin HLS playlists are supported. HLS preserves the source container (TS or fragmented MP4) and restarts on resume. Private tabs do not save files. Only download material you have permission to save.
- For YouTube watch pages, the explicit check looks at complete, clear file links published in the current document for that video ID. If an in-page navigation left the previous video's metadata, one anonymous same-origin request can recheck the current public watch page on a Download tap. It sends no login cookies and stops after 5.5 seconds or 6 MB. If both H.264 and AAC files are available, Secure downloads them together and uses Android MediaMuxer to write an MP4. With separate audio, MP3 uses just that source. The app never derives a file link from a playback segment, forwards session cookies, solves a signature challenge or decrypts media.
- Some pages only provide playback fragments, protected streams or expiring links. YouTube offline options, where available, stay in YouTube. The **My uploads** shortcut opens Studio for the owner’s device export.
- Download checks distinguish an incomplete page, a timeout and an unsuccessful network request. A visible YouTube Download button opens the site's offline flow. A website can also provide its own HTTPS file through a download link, including a filename declared in HTML.
- The downloads panel shows queued and active files, speed and progress. Saved files are in **Downloads/Secure**. Allow temporary storage for the input and final file. Eligible downloads use two to four concurrent ranges and save complete ranges to private storage. A new connection must confirm the same strong ETag, size and requested range. Other downloads restart. After a process restart tap Resume. A server may refuse a direct file. There is no guaranteed speed or file size.
- Under **Status saver**, choose WhatsApp or WA Business, then allow read access to the Media folder or the hidden .Statuses folder. Return to the status saver after viewing a status. Only locally cached photo and video files exposed by Android are available. Tap to preview in your media viewer, tick items and tap Save. Files go to Pictures/Secure/Status or Movies/Secure/Status. Disconnect revokes the chosen folder grant where it is not shared by the other account type.

## Privacy and limits

- The app keeps local history off initially. Bookmarks and unfinished download addresses are stored in app-private storage. Completed downloads drop the saved source address. Both engines may store site data. Search and browsing still contact third parties.
- Private tabs require Android System WebView multi-profile support. They use a separate WebView data directory, a per-session profile, no app history and a screenshot restriction. Profile deletion is attempted on close and on the next session. This is not a guarantee of forensic erasure.
- In **Proxy tab**, enter a query or address. **Open without proxy** uses your ordinary internet connection. With no query, **Google without proxy** takes you to Google's homepage. Neither action requires a server.
- To route requests through your own trusted HTTP proxy, supply its host and port and select **Open via proxy**. The menu item **Open this page in proxy tab** pre-fills the current page and the last server you chose. That window uses a separate process. Navigation waits for WebKit to accept the override. Its file queue uses the configured server and has no automatic direct fallback. **Google in normal tab** explicitly leaves the proxy. No relay or proxy credentials are bundled. This feature cannot hide all device traffic or guarantee anonymity, non-HTTP routing or access to any particular site.
- The Android app requests no broad storage, location, microphone or camera permissions. HTTPS, third-party cookie restrictions and Safe Browsing are enabled. The media extension uses a session-scoped native port for media metadata on top-level HTTPS pages. Web pages have no access to the extension port. The app does not monitor the clipboard in the background.

## Build from the repository root

Linux x86-64, JDK 17, Gradle 9.9.4, Android SDK 37.2 with build tools 37.0.0, Python 3 and curl, Android NDK r27d (27.3.13750724) and Rust 1.90.0. The CI workflow shows the full setup. Run the native preparation scripts again after a Gradle clean.

    cd secure
    rustup override set 1.90.0
    rustup target add aarch64-linux-android armv7-linux-androideabi
    export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.3.13750724
    bash scripts/shields.sh
    bash scripts/audio.sh
    gradle :app:test :app:assembleRelease
    "$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --verbose app/build/outputs/apk/release/app-release.apk

Gradle runs scripts/extension.py to verify the pinned Mozilla archive by SHA-256 and unpack uBlock Origin with its original sources and license. Use -Pabi=arm64-v8a to build a smaller ARM64 APK. The default build includes both ARM targets. There is no need to install Firefox separately.

To use your own signing identity set SECURE_KEYSTORE to an absolute path and provide SECURE_STORE_PASS, SECURE_ALIAS and SECURE_KEY_PASS in the environment. CI uses SECURE_KEYSTORE_BASE64 for the encoded keystore. Without signing secrets, CI builds an ARM64 preview with a temporary debug identity and a separate package using -PstandalonePreview -Pabi=arm64-v8a. Different signing identities cannot update one another. Keep production signing keys outside source control.

The app packages the network rules generated at build time. The Rust builder tests serialization and request matching before packaging. The JVM tests cover URL validation, filtering of media candidates, HTTP range responses, local progress restoration, changed resources and fallback behavior. Live site compatibility, download throughput, large files and OEM storage behavior require tests on real devices.

See [SecureCredits.txt](../assets/SecureCredits.txt), [Credits.txt](../assets/Credits.txt), [GPL3.txt](../assets/GPL3.txt), [LAME-LICENSE.txt](../assets/LAME-LICENSE.txt) and [Cargo.lock](shields/Cargo.lock) for dependencies and filter attribution.

Optional Android framework smoke test from this directory

    gradle -PuiChecks :app:testDebugUnitTest

The simulated UI test uses the WebView setting after checking the default engine and YouTube URL. It exercises the activity, tabs, bottom Download button and the playback toolbar, site shield toggle, bookmarks and sheets in Robolectric. It writes images under app/build/reports/secure. Use real devices to check site playback, SAF grants and network routing. For a native shield on the Linux test host build the host library with cargo build --release --lib --locked inside shields and set SHIELDS_HOST_LIB to the absolute path to shields/target/release.
