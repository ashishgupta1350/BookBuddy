# BookBuddy 0.1.2 for Android

This test build uses Readest v0.12.26. Its Android app lives in `apps/bookbuddy`. It bundles Readest's document loader, Zip configuration, theme engine, audiobook timeline, duration formatting and pinned Readest fork of foliate-js. BookBuddy replaces the upstream Next.js/Tauri interface with a local WebView and native Android services. The full upstream app, cloud features, accounts, billing and analytics are excluded from the APK.

## Trying the app

Install BookBuddy-0.1.2.apk on Android 9 or higher with an up-to-date Android System WebView. The package is app.bookbuddy and can coexist with Readest. This APK uses a development signing certificate.

- Books is the default LibGen search. Author restricts the query to the author field. All LibGen includes journals. BookBuddy ranks titles, authors and readable formats across up to three result pages. It groups likely editions by title, language and author within each batch. Tap a result to select a format, then a file by size and year. The catalog supplies cover thumbnails where available.
- Open a saved EPUB and tap the center to hide or reveal controls. Use the text menu for typeface, size, color, spacing, margins, alignment and page or scroll mode. Use the magnifier for in-book search, the bookmark icon to save or revisit a position, and the list for chapters. PDF controls support swiping, bookmarks, page navigation and zoom.
- Audiobooks defaults to Internet Archive. It searches public audio collections including LibriVox. Choose a recording, check the author, running time and size, then use Download audio. Each track downloads over HTTPS and is checked against the size and MD5 supplied by the catalog. Completed tracks are reused on retry. Community metadata can be incomplete or inaccurate. Short community recordings under 30 minutes with known durations are filtered out. Availability and rights vary by recording.
- AudioBookBay remains a separate choice. The app skips redundant mirrors on the same IP after a timeout. An unreachable host does not establish that a title is missing. Choose listings with uncompressed MP3 or M4B files and review the peer-sharing disclosure before starting.
- Downloads shows progress, pause and retry controls. Playback supports speed changes, seeking, track navigation and background playback. Track boundaries follow files. An M4B with internal chapters currently appears as one track.
- The plus button imports one file from your phone. Copies stay in app-private storage and are erased on uninstall. You can remove an individual copy from its library menu. Uninstalling does not remove originals selected in the system picker.
- One transfer runs at a time. Paused ebooks restart and torrents recheck local pieces on resume. No progress for five minutes stops a torrent until you retry. The ebook transfer cap is 512 MiB. Very large books may exceed the device's memory. This release does not unpack audiobook archives, remove DRM or support every catalog file type.

## Network and privacy

Search terms go to the chosen third-party catalog and may go to another host for the same catalog if the first fails. Search and download hosts can change or stop responding. Advertisements, external pages and remote scripts are not displayed. The app has no third-party ad SDK, subscription requirement, cloud account, paid resolver or developer-operated server.

Direct BitTorrent exposes your IP address to peers and may upload pieces during the transfer. Sharing ends when the transfer stops. No proxy or VPN is bundled. Network and carrier data charges can apply. Use only files you have permission to download and, for torrents, share. Catalog results do not establish rights. To avoid peer traffic, use local imports or direct ebooks.

## Build from source

The source archive includes the Readest modules and foliate-js checkout used by this build. In a fresh full repository clone, initialize the pinned reader with `git submodule update --init packages/foliate-js`. Set ANDROID_HOME to an Android SDK with platform 36 and build tools 36, and use JDK 21, Node 22 or later and npm. The Gradle wrapper and npm fetch build dependencies.

From the source archive root on Windows run

```powershell
Set-Location apps/bookbuddy
npm ci --workspaces=false
node build.mjs
.\gradlew.bat assembleRelease
```

The result is `build/outputs/apk/release/BookBuddy-release.apk`. Running build.mjs regenerates the web bundle, fonts and license notices before Gradle packages them. The signing key stays on the build machine. An APK signed with a different key cannot upgrade this one in place.

## Tests

Use a disposable Android emulator. The test harness adds synthetic PDF and WAV entries to its app data and checks live AudioBookBay search and magnet extraction. For the torrent fixture, two sessions bind only to loopback with discovery disabled. No public audiobook swarm is joined. For a search-only run, pass `-e audioTitles "Title One,Title Two"` before the instrumentation component. Add `-e catalog archive` for Internet Archive. Connection errors leave availability unknown. The standalone tests in `tests/SearchChecks.java` use a desktop JDK with jsoup and org.json on the classpath. Compile alongside Catalog.java and BookSearch.java and ArchiveAudio.java and run app.bookbuddy.SearchChecks.

```powershell
.\gradlew.bat assembleRelease assembleReleaseAndroidTest
adb install -r build/outputs/apk/release/BookBuddy-release.apk
adb install -r build/outputs/apk/androidTest/release/BookBuddy-release-androidTest.apk
adb shell am instrument -w app.bookbuddy.test/app.bookbuddy.Verify
```

## Sources

- Readest https://github.com/readest/readest/tree/cefdc9eddc68f7d47cb32d0dd6df387fe5f6e2ca
- Reader https://github.com/readest/foliate-js/tree/4282f94c61c05c292edeec7551f7e1f234c72e15
- LibGen parser and mirror resolution ported into Catalog.java from https://github.com/warreth/OpenlibExtended/tree/v1.8.2/lib/services
- Native transfers use libtorrent4j 2.1.0-39, with ARM64, ARMv7 and x86-64 binaries. The AudioBookBay catalog parser is implemented in Java.

GNU AGPL v3. See the repository LICENSE and apps/bookbuddy/NOTICE.md. The app's information screen includes notices and license text.
