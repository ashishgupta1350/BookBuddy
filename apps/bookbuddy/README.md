# BookBuddy 0.1.11 for Android

This test build uses Readest v0.12.26. Its Android app lives in `apps/bookbuddy`. It bundles Readest's document loader, Zip configuration, theme engine, audiobook timeline, duration formatting and pinned Readest fork of foliate-js. BookBuddy replaces the upstream Next.js/Tauri interface with a local WebView and native Android services. The full upstream app, cloud features, accounts, billing and analytics are excluded from the APK.

## Trying the app

Install [BookBuddy-0.1.11.apk](https://github.com/ashishgupta1350/BookBuddy/releases/download/v0.1.11/BookBuddy-0.1.11.apk) on Android 9 or higher with an up-to-date Android System WebView. The package is app.bookbuddy and can coexist with Readest. This APK uses a development signing certificate.

- The gear opens Settings. The default theme is light. Dark theme also changes the default ebook palette. You can still choose a reader palette separately. PDF page colors stay intact.
- Audiobooks are on by default. Switching them off hides audio throughout the catalog, library, downloads and local browser. Saved files stay intact. An existing transfer or playing audiobook remains controllable.
- Explore starts with a daily mix of 136 curated books across 12 genres. After some reading, Based on your reads offers up to six personalized picks alongside other genres. The ranking uses book titles, authors, progress and time spent over the past 90 days, with recent reading weighted more heavily. It stays on this device. Tap a book to look it up. Availability varies. Turn off Personalize Explore or Reading goals to get the general mix.
- Tap the chart for day, month and year views, time and pages per book, and the activity calendar. Reading goals start at 30 minutes daily. Change the goal in Settings. Reaching it triggers a brief burst of confetti and a ten-second message once per local day. Disable the celebration separately or disable tracking. Disabling tracking retains past activity.
- Tap the timer inside an ebook to pause or resume. Time pauses in menus, when hidden and after five minutes without interaction. A page counts after three seconds, once per book per day. PDF pages use page numbers and reflowable texts use estimated reading locations. Listening time is separate and does not count toward the goal.
- Semantic search is off by default. Switch it on and try “books on building better habits”. BookBuddy compares English descriptions with a local subject index of about 10,350 titles, primarily classics. It can look up one likely title or a shorter topic alongside your query. Catalog coverage and matching are imperfect. Use Search exact words instead to skip expansion.
- Discover suggests titles and authors from bundled data, saved books and recent searches. It keeps up to 12 recent searches per media type locally. Tap the search field to revisit or remove them. Clear all clears that media type. Typing does not call a catalog.
- BookBuddy checks author names against the bundled catalog before general spelling. For title searches it checks neighboring words for common mix-ups, such as stationary shop and stationery shop. Exact author and title matches take priority. Author mode skips the general English spell checker. The offline directory and English phrases are finite, so unusual spellings and names may still need manual editing.
- On submission BookBuddy can try one alternate spelling or reordered title using an offline English vocabulary and title list. A correction shows the wording used and a button to search the original. Related searches suggest topics, authors or titles. They run only after you tap a suggestion. This is keyword matching with a limited set of related topics.
- Filters apply to loaded results, including additional batches from Load more results. Choose a format, language when available, readable ebooks or immediately playable audio. Library and On device support local spelling and word-order matching.
- Books is the default LibGen search. It hides explicit article, paper, thesis, dissertation, and chapter type labels and recognizes journal records with an Elsevier serial publication identifier even if misfiled as books. Titles, file formats and page counts alone never trigger this filter. Author restricts the query to the author field. All results includes journals. Author matches and original books are preferred over mentions and adaptations. The device language helps break ties. BookBuddy ranks titles, authors and readable formats across up to three result pages. It groups likely editions by title, language and author within each batch. Long contributor lists expand with Show all authors and collapse with Show less. Tap a result to select a format, then a file by size and year. The catalog supplies cover thumbnails where available.
- Open a saved EPUB and tap the center to hide or reveal controls. Use the text menu for typeface, size, color, spacing, margins, alignment and page or scroll mode. Use the magnifier for in-book search, the bookmark icon to save or revisit a position, and the list for chapters. PDF controls support swiping, bookmarks, page navigation and zoom.
- Audiobook search checks Internet Archive, LibriVox, Project Gutenberg, Find Audiobook, and AudioBookBay in parallel. The first four support direct audio where the catalog exposes downloadable files. AudioBookBay uses BitTorrent. Matching editions appear in one list under BookBuddy's audiobook search. Searches can return results while a catalog is offline. Catalog metadata may be incomplete.

- Editions with direct audio show Play now and Download for offline. The player keeps a stream running when hidden or in the background. The mini player can reopen it, and the full player can start an offline download while listening. Stream seeking uses the current track. AudioBookBay magnet listings require a download.
- Downloads can show all transfers, ebooks, or audiobooks. Playback supports speed changes, seeking, track navigation and background playback. Track boundaries follow files. An M4B with internal chapters currently appears as one track.
- On device can find ebooks and audio in shared storage automatically after you grant Android file access. Add folder limits browsing to folders you choose. The tab opens from a saved index. Background sync reuses unchanged shared-storage folders. Some document providers do not report folder timestamps, so their listings refresh periodically or when you tap Refresh. Books only uses format and names to hide likely documents and music. All files shows every supported file.
- Opening a local file from On device or another app previews it. Use Add to Library to save a copy. The plus button explicitly imports a file. Downloads go to Library after they complete. Select files in On device to delete originals where Android grants write access. Remove from library deletes BookBuddy's copy.
- One transfer runs at a time. Paused ebooks restart and torrents recheck local pieces on resume. No progress for five minutes stops a torrent until you retry. The ebook transfer cap is 512 MiB. Very large books may exceed the device's memory. This release does not unpack audiobook archives, remove DRM or support every catalog file type.

## Network and privacy

Explore includes compressed WebP artwork for every pick. 21 editions use Standard Ebooks covers. The remaining 115 have original title designs while Google Books or [Open Library](https://openlibrary.org/dev/docs/api/covers) loads edition artwork by ISBN or cover ID. A few recommendations can load ahead on unmetered connections. Catalog requests use book identifiers. Local file paths and reading logs stay on the device. The shared thumbnail cache defaults to 100 MB and can be adjusted in Settings. Android may reclaim cached images at any time.

Submitted search terms, alternate titles, topic matches and possible spelling or word-order corrections go to third-party catalogs for the selected book type. Search and download hosts can change or stop responding. Advertisements, external pages and remote scripts are not displayed. The app has no third-party ad SDK, subscription requirement, cloud account, paid resolver or developer-operated server.

Direct BitTorrent exposes your IP address to peers and may upload pieces during the transfer. Sharing ends when the transfer stops. No proxy or VPN is bundled. Network and carrier data charges can apply. Use only files you have permission to download and, for torrents, share. Catalog results do not establish rights. To avoid peer traffic, use local imports or direct ebooks.

## Build from source

The source archive includes the Readest modules and foliate-js checkout used by this build. This repository includes the required reader sources directly. Set ANDROID_HOME to an Android SDK with platform 36 and build tools 36, and use JDK 21, Node 22 or later and npm. The Gradle wrapper and npm fetch build dependencies.

From the source archive root on Windows run

```powershell
Set-Location apps/bookbuddy
npm ci --workspaces=false
node build.mjs
.\gradlew.bat assembleRelease
```

The result is `build/outputs/apk/release/BookBuddy-release.apk`. Running build.mjs regenerates the web bundle, fonts and license notices before Gradle packages them. The signing key stays on the build machine. An APK signed with a different key cannot upgrade this one in place.

## Tests

After running `node build.mjs`, run `node tests/smart-search.mjs`, `node tests/features.mjs` and `node tests/covers.mjs` to check cover loading, spelling, topic retrieval, recommendations, history, filtering, reading time and goals.

Use a disposable Android emulator. The test harness adds synthetic PDF and WAV entries to its app data and checks live AudioBookBay search and magnet extraction. For the torrent fixture, two sessions bind only to loopback with discovery disabled. No public audiobook swarm is joined. For a search-only run, pass `-e audioTitles "Title One,Title Two"` before the instrumentation component. The default searches every audiobook catalog. Add `-e catalog archive` or `-e catalog bay` to isolate those sources. Connection errors leave availability unknown. The standalone tests in `tests/SearchChecks.java` use a desktop JDK with jsoup and org.json on the classpath. Compile alongside Catalog.java, BookSearch.java, ArchiveAudio.java, AudioSources.java, and AudioSearch.java and run app.bookbuddy.SearchChecks.

```powershell
.\gradlew.bat assembleRelease assembleReleaseAndroidTest
adb install -r build/outputs/apk/release/BookBuddy-release.apk
adb install -r build/outputs/apk/androidTest/release/BookBuddy-release-androidTest.apk
adb shell am instrument -w app.bookbuddy.test/app.bookbuddy.Verify
```

## Spelling data

The build uses a local copy of the English [LanguageTool confusion sets](https://github.com/languagetool-org/languagetool/blob/master/languagetool-language-modules/en/src/main/resources/org/languagetool/resource/en/confusion_sets.txt) and a filtered subset of [SymSpell English bigrams](https://github.com/wolfgarbe/SymSpell/blob/master/SymSpell/frequency_bigramdictionary_en_243_342.txt). To refresh the subset, run `node build-context.mjs path/to/frequency_bigramdictionary_en_243_342.txt` after the initial build. `catalog/phrases.txt` adds evidence for titles and less frequent phrases. Normal builds compile these files offline. The APK includes the resulting table and license notices. No remote spelling or model API is used.

## Semantic index

The bundled model is an int8 conversion of [Potion Base 8M](https://huggingface.co/minishlab/potion-base-8M/tree/bf8b056651a2c21b8d2565580b8569da283cab23) under the MIT license. Normal builds use `catalog/vectors.bin` directly. To reproduce the conversion, save `model.safetensors` and `vocab.txt` from that revision as `potion-model.safetensors` and `potion-vocab.txt` in a folder, then run `node prepare-model.mjs path/to/folder`. The script verifies both hashes. `build-subjects.mjs` embeds the included subject metadata and curated descriptions for local similarity search.

## Sources

The bundled search indexes use the Sound records from Project Gutenberg's catalog and audiobook records from its Open Audiobook Collection. The app requests downloadable tracks from the indicated source when it finds a matching title.

- [Project Gutenberg catalog](https://www.gutenberg.org/ebooks/offline_catalogs.html)
- [Project Gutenberg Open Audiobook Collection](https://marhamilresearch4.blob.core.windows.net/gutenberg-public/Website/index.html)
- [LibriVox API](https://librivox.org/api/info/)

- Readest https://github.com/readest/readest/tree/cefdc9eddc68f7d47cb32d0dd6df387fe5f6e2ca
- Reader https://github.com/readest/foliate-js/tree/4282f94c61c05c292edeec7551f7e1f234c72e15
- LibGen parser and mirror resolution ported into Catalog.java from https://github.com/warreth/OpenlibExtended/tree/v1.8.2/lib/services
- Native transfers use libtorrent4j 2.1.0-39, with ARM64, ARMv7 and x86-64 binaries. The AudioBookBay catalog parser is implemented in Java.

GNU AGPL v3. See the repository LICENSE and apps/bookbuddy/NOTICE.md. The app's information screen includes the license. The APK also bundles dependency notices.
