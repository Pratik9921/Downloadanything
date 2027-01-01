# Secure 8.0 preview

Secure is an Android 10+ video browser. The app installs alongside LocalClip with the application ID **app.secure.browser**. The new Gradle module lives here. The repository's original src, build.sh, manifest and tests are retained for the 7.2 build and do not run inside Secure.

## Try it

- Enter an HTTPS URL or search with DuckDuckGo. Use the menu to open YouTube's mobile site. Tap the counter to switch tabs. Home leaves the current tab open.
- The shield shows blocked request counts for the current tab. Disable it per site if a page breaks. The browser runs a bundled Brave adblock-rust engine with the repository's existing EasyList, EasyPrivacy and uAssets subsets. It also applies selected cosmetic rules. Some in-stream promotions and first-party ads can remain.
- Use the download arrow on the bottom bar to check for direct media or tap the floating **Save** control. Pick an available file or convert an eligible audio track to MP3 on this device. Download only material that you have permission to save. Secure does not forward session cookies or attempt to decrypt protected content. Pages using only blob URLs, HLS, DASH, protected streams, authentication or expiring URLs may offer no usable download. Website playback and file saving are separate.
- The downloads panel shows queued and active files, speed and progress. Saved files are in **Downloads/Secure**. Allow temporary storage for the input and final file. Eligible downloads use two to four concurrent ranges and save complete ranges to private storage. A new connection must confirm the same strong ETag, size and requested range. Other downloads restart. After a process restart tap Resume. A server may refuse a direct file. There is no guaranteed speed or file size.
- Under **Status saver**, choose WhatsApp or WA Business, then allow read access to the Media folder or the hidden .Statuses folder. Return to the status saver after viewing a status. Only locally cached photo and video files exposed by Android are available. Tap to preview in your media viewer, tick items and tap Save. Files go to Pictures/Secure/Status or Movies/Secure/Status. Disconnect revokes the chosen folder grant where it is not shared by the other account type.

## Privacy and limits

- The app keeps local history off initially. Bookmarks and unfinished download addresses are stored in app-private storage. Completed downloads drop the saved source address. WebView may store site data. Search and browsing still contact third parties.
- Private tabs require Android System WebView multi-profile support. They use a separate WebView data directory, a per-session profile, no app history and a screenshot restriction. Profile deletion is attempted on close and on the next session. This is not a guarantee of forensic erasure.
- The optional proxy window runs in its own app process. Enter a trusted HTTP proxy host and port. Navigation waits for AndroidX WebKit to confirm its proxy override. The window has no direct fallback configured and no file downloads. It is not a device VPN or an anonymity service. It cannot guarantee coverage of non-HTTP traffic or access to any particular country or site. No proxy credentials, network account or relay are bundled.
- The Android app requests no broad storage, location, microphone or camera permissions. HTTPS, third-party cookie restrictions and Safe Browsing are enabled. No JavaScript-to-native bridge, remote script updates or background clipboard monitoring.

## Build from the repository root

Linux x86-64, JDK 17, Gradle 8.10.2, Android SDK 35 with build tools 35.0.0, Android NDK r27d (27.3.13750724) and Rust 1.90.0. The CI workflow shows the full setup. Run the native preparation scripts again after a Gradle clean.

    cd secure
    rustup override set 1.90.0
    rustup target add aarch64-linux-android armv7-linux-androideabi
    export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.3.13750724
    bash scripts/shields.sh
    bash scripts/audio.sh
    gradle :app:testReleaseUnitTest :app:assembleRelease
    "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose app/build/outputs/apk/release/app-release.apk

To use your own signing identity set SECURE_KEYSTORE to an absolute path and provide SECURE_STORE_PASS, SECURE_ALIAS and SECURE_KEY_PASS in the environment. CI uses SECURE_KEYSTORE_BASE64 for the encoded keystore. Without signing secrets it produces test builds with a temporary debug identity. Different signing identities cannot update one another. Keep production signing keys outside source control.

The app packages the network rules generated at build time. The Rust builder tests serialization and request matching before packaging. The JVM tests cover URL validation, filtering of media candidates, HTTP range responses, local progress restoration, changed resources and fallback behavior. Live site compatibility, download throughput, large files and OEM storage behavior require tests on real devices.

See [SecureCredits.txt](../assets/SecureCredits.txt), [Credits.txt](../assets/Credits.txt), [GPL3.txt](../assets/GPL3.txt), [LAME-LICENSE.txt](../assets/LAME-LICENSE.txt) and [Cargo.lock](shields/Cargo.lock) for dependencies and filter attribution.

Optional Android framework smoke test from this directory

    gradle -PuiChecks :app:testDebugUnitTest

This exercises the activity, tabs, direct media candidate, bookmarks and sheets in Robolectric. It writes images under app/build/reports/secure. Use real devices to check site playback, SAF grants and network routing. For a native shield on the Linux test host build the host library with cargo build --release --lib --locked inside shields and set SHIELDS_HOST_LIB to the absolute path to shields/target/release.
