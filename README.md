# NetStar Escapes for Android

The Android wallpaper app for NetStar Escapes. It keeps a wallpaper library, downloads wallpapers
one by one, and applies HTML and video wallpapers to the phone as a live wallpaper.

## What it does

- **Wallpaper library.** The app loads a catalog of animated HTML scenes and looping video
  wallpapers from this repository's `library/` folder. Each wallpaper has its own **Download**
  button; nothing is downloaded until you ask for it.
- **Downloads one by one.** A downloaded wallpaper stays on the phone in the app's own storage.
  The card then offers **Apply** and **Remove**. You can filter the list by All, HTML, Video or
  Downloaded.
- **HTML wallpapers.** The 50 animated web wallpapers from the Windows NetStar Escapes app are
  drawn live by a WebView inside the Android live wallpaper. A small timer shim keeps their
  animations running inside the wallpaper service.
- **Video wallpapers.** Short looping MP4 colour washes play full screen with `MediaPlayer`,
  muted and cropped to fill the screen.
- **Apply as phone wallpaper.** **Apply** selects the wallpaper and opens Android's live wallpaper
  screen. Tap **Set wallpaper** there to finish. The chosen wallpaper stays selected, so later
  downloads or selections change what the live wallpaper draws.
- **Launcher link.** The NetStar Launcher's Escapes tile opens this app when it is installed.

## Build

No Gradle and no third-party libraries. It needs JDK 17 and the Android SDK with
`platforms;android-34` and `build-tools;34.0.0`:

```sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
export NETSTAR_ESCAPES_KEYSTORE=/path/to/netstar-escapes.keystore
export NETSTAR_ESCAPES_KEYSTORE_PASSWORD=...
export NETSTAR_ESCAPES_KEY_ALIAS=...
export NETSTAR_ESCAPES_KEY_PASSWORD=...
bash scripts/build-android.sh
```

Every build needs the release signing key. The script stops if a signing value is missing and
never falls back to a debug key. The keystore stays outside the repository.

The APK is written to `android/NetStarEscapes.apk`. Install it on an Android 8 (API 26) or newer
phone:

```sh
adb install -r android/NetStarEscapes.apk
```

The GitHub Actions workflow `.github/workflows/apk.yml` builds the APK on every push with the
release signing secrets from GitHub.

## Wallpaper library

The library is generated and committed to `library/` by `.github/workflows/library.yml`:

- `scripts/build-library.mjs` pulls the web scenes from
  <https://github.com/theskysanctum/netstar-escapes>, writes each scene to
  `library/html/<id>.html`, draws four looping MP4 colour washes with `ffmpeg` into
  `library/video/<id>.mp4`, and writes `library/catalog.json`.
- The app reads the catalog from
  `https://raw.githubusercontent.com/theskysanctum/netstar-escapes-android/main/library/catalog.json`
  and keeps a saved copy on the phone for offline viewing.
- Change the workflow or `scripts/build-library.mjs` on `main` to rebuild the library.

## Project layout

- `android/assets/index.html`, `style.css`, `app.js` — the library page: accent colours, filters,
  wallpaper cards, download and apply actions.
- `android/src/com/netstar-shell/escapes/MainActivity.java` — WebView host and `window.Escapes` bridge.
- `android/src/com/netstar-shell/escapes/LibraryStore.java` — catalog fetch, one-at-a-time downloads,
  downloaded file list and selected wallpaper preference.
- `android/src/com/netstar-shell/escapes/EscapesWallpaperService.java` — the live wallpaper service
  for HTML and video wallpapers.
- `android/AndroidManifest.xml`, `android/res/` — app entry, live wallpaper declaration, icons and
  dark theme.
- `scripts/build-android.sh` — SDK-only build script.
- `scripts/build-library.mjs` — builds the downloadable library.
- `.github/workflows/` — APK build and library build workflows.
