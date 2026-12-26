# LahLah Wiki (Android)

![Platform](https://img.shields.io/badge/platform-Android%208%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)

A wiki you own, on an Android phone or tablet: topics are folders, pages are self-contained HTML with
formulas, diagrams and animations, and everything works offline. No account and no ads, and the app does
not ask for the internet permission.

This is the Android version of [LahLah Wiki](https://github.com/alfredang/lahlahwikiapp) for Mac, Windows,
iPhone and iPad. All versions open the same library.

**Status:** version 1.7 (2) was sent to Google Play for review on 27 December 2026. The app is not public until Google approves it.

## Features

- **Read**: LaTeX, D3, JSXGraph, Mermaid and other page libraries are bundled; `[[wikilinks]]`, backlinks, enlargeable figures
- **Organise**: topics, numbered subtopics, tags, search by word or `@tag`
- **Write**: new topics and pages from the library's template; edit HTML and Markdown source
- **Import and export**: bring in a topic or a whole library from a folder or ZIP file; export everything as a ZIP file
- Phone and tablet layouts, light and dark

On a Mac, zip your library folder in Finder (iCloud Drive › LahLah Wiki › Topics), copy the ZIP file to the
phone and choose **+ › Import a ZIP file**. There is no live sync with iCloud on Android.

## How it works

| Part | Where (`app/src/main/java/com/tertiaryinfotech/lahlahwiki/`) |
|---|---|
| Library rules: names, tags, links, search, new pages | `Wiki.kt` (plain Kotlin, unit-tested) |
| Files: create, rename, delete, import, export | `LibraryStore.kt` |
| Page view: serves the library to a WebView at a private address | `PageView.kt` |
| Compose screens | `Screens.kt`, `MainActivity.kt` |

`app/src/main/assets/page.js`, `zoom.js` and `LibraryTemplate/` are copies made by `scripts/export_web.py` in the
main repository, and the icons come from its `scripts/icon/make_icon.swift`. Change them there.

## Build and test

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:testDebugUnitTest              # library rules, ZIP safety
./gradlew :app:connectedDebugAndroidTest      # the app itself, needs an emulator or device
./gradlew :app:bundleRelease                  # signed bundle; needs keystore.properties (never committed)
```

Publishing: `scripts/play_release.py --track production --dry-run`, then without `--dry-run`. The store text is
in `store/listing.json` and the release notes come from the top entry of `CHANGELOG.md`.

Developed by [Tertiary Infotech Academy Pte Ltd](https://www.tertiaryinfotech.com).
[Privacy](https://www.tertiaryinfotech.com/privacy) · [Terms](https://www.tertiaryinfotech.com/terms)

MIT. Bundled page libraries keep their own licenses; license files sit beside each one in `assets/`.
