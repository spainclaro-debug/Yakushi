# Yashi — companion Android client for Yakushi (0.6.0-beta)

Yashi is a small Android client that connects a phone or tablet to a **Yakushi
server** running on another device (or anywhere reachable by IP). It remembers
servers, scans the server's LAN-sharing QR code, discovers Yakushi servers on
the local network, and opens the Yakushi web UI in a dedicated full-screen
viewer.

- **Client only:** Yashi does not bundle `libtanoshi.so`, does not run a server
  and makes no server-side changes.
- **Package:** `dev.spainclaro.yashi` (debug builds use
  `dev.spainclaro.yashi.debug`), minSdk 26, target/compile SDK 35.
- **Release asset:** **`yashi-client-beta-0.6.0-beta-<yyyy-MM-dd>.apk`**
  (versionName `0.6.0-beta`, versionCode **600**), signed with the
  repository's shared sideload key (`android/keystore/tanoshi-signing.jks`,
  alias `tanoshi`). Yashi is a **beta** in this release.
- Released together with **Yakushi Server 0.16.12** on tag `android-v0.16.12`
  (`yakushi-server-release-<date>.apk` +
  `yashi-client-beta-0.6.0-beta-<date>.apk`) with combined title
  "Yakushi Server 0.16.12 + Yashi 0.6.0-beta". Yashi has its own version line
  and can be overridden with `-PyashiVersionName` / `-PyashiVersionCode`.

## Home screen

- **Address bar + Go**, connection **history** (newest first, max 30,
  de-duplicated by URL) and **saved servers** (save from history, **edit**
  host/port, **delete**; namespaced LazyColumn keys so an address can appear in
  both lists without crashing). Addresses accept `host`, `host:port`,
  `http://…`, full URLs and the server QR contents; HTTP is the default scheme
  and 8080 the default port.
- **QR scan:** scan the connection QR shown by Yakushi Server's **Share on your
  network** card. Camera permission is requested on first launch (and when
  tapping the QR button if not granted). QR-only scanning via
  `com.journeyapps:zxing-android-embedded`.
- **Local-network discovery:** probes known saved/history addresses first
  (returns them if any respond), otherwise scans subnets from every
  Wi-Fi/Ethernet IPv4 plus saved-address prefixes (up to 4) on ports
  **8080/18084/8000/3000** plus preferred saved/history ports, probing the
  unauthenticated **`/health`** endpoint first (HTTP 200 = running Yakushi) then
  `/` HTML. Results list for one-tap connect; the no-results dialog shows the
  local IP, ports and subnets (best-effort; custom ports via address/QR).
- **Settings bottom sheet:** **System / Dark / Light** theme and **Clear data**
  (removes saved servers and connection history; the theme is kept).
- **Open from the server app:** Yakushi Server's **Open in app** launches Yashi
  with `dev.spainclaro.yashi.extra.SERVER_URL` (`http://127.0.0.1:<port>`);
  Yashi handles it on create/new intent, adds the address to history and opens
  the viewer. If Yashi is missing, the server app offers to download/install
  Yashi (its unchanged helper looks for the latest Yashi APK (`yashi-client-alpha-*` / `yashi-client-beta-*`)
  asset, so the beta can also be sideloaded directly).
- **Device-local persistence:** `SharedPreferences` file **`yashi`** with
  `history`/`saved` (JSON arrays), `theme` and `camera_asked`. Nothing syncs to
  the server.

## Full-screen viewer (0.6.0-beta)

A server opens in a dedicated **`ViewerActivity`**, not a Compose/Browser
screen:

- **Edge-to-edge**, with the system status and navigation bars **hidden**
  (`WindowInsetsControllerCompat` / `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`; a
  swipe from the edge reveals them temporarily) and the screen kept on while
  reading.
- **No Chrome/Custom Tabs or browser toolbar**, and **no floating back
  overlay** over the web content.
- **Plain default WebView** (JavaScript, DOM storage, database, images,
  cookies, `WebChromeClient`) with **no injected CSS/JS**, not wrapped in
  Compose; black viewer background.
- **System Back** walks the WebView history when possible, then returns to
  Yashi.
- Home functions (address/history/saved/QR/LAN/theme/clear data/deep links)
  are unchanged.

The viewer intentionally relies on the Yakushi web UI/server fixes (0.15.1
reader, manga-topbar removal in patch 0017, mobile dialog/double-gap CSS in
patch 0018) instead of client-side injections. Historical 0.2.x-alpha notes
about injected paged-reader workarounds belong to those older builds.

## Build

```bash
cd android
./gradlew :yashi:assembleDebug
# optional overrides
./gradlew :yashi:assembleDebug -PyashiVersionName=0.6.0-beta -PyashiVersionCode=600 \
  -PapkDate=2026-12-02
```

The debug APK is written to
`android/yashi/build/outputs/apk/debug/yashi-client-beta-0.6.0-beta-<yyyy-MM-dd>.apk`
(debug builds report `0.6.0-beta-debug`/600). Build both apps with
`./gradlew :app:assembleDebug :yashi:assembleDebug` (what CI does). CI builds
both and publishes both assets.

## Structure

```
android/yashi/
├── build.gradle.kts          # module config, shared signing key, beta APK name
├── README.md                 # this file
└── src/main/
    ├── AndroidManifest.xml   # MainActivity + ViewerActivity (exported=false), permissions
    ├── java/dev/spainclaro/yashi/
    │   ├── MainActivity.kt   # Compose home, theme, deep-link + open viewer
    │   ├── ViewerActivity.kt # full-screen plain WebView viewer (system Back)
    │   ├── MainScreen.kt     # address bar/history/saved, QR, LAN popup, settings
    │   ├── AddressStore.kt   # SharedPreferences persistence + theme
    │   ├── Address.kt        # ServerAddress + address parser
    │   ├── LanScanner.kt     # known-address/multi-subnet discovery (/health probe)
    │   ├── Theme.kt          # Compose Material 3 light/dark palettes
    │   └── BrowserScreen.kt  # legacy alpha Compose browser (unused by 0.6.0-beta)
    └── res/                  # strings, colors, icon, splash/theme (Theme.Yashi.Viewer)
```

## Permissions and networking

- `INTERNET`, `ACCESS_NETWORK_STATE` and `CAMERA` (optional camera feature).
- Yakushi is served over plain **HTTP**, so the manifest sets
  `usesCleartextTraffic="true"`; only connect on networks you trust.
- Yashi does not request storage, location, install-packages or foreground
  service permissions; it does not run in the background.

## Limitations

- Discovery is best-effort; custom ports/hosts may need the address bar/QR.
- Yashi has **no offline reading, downloads, extension management or server
  lifecycle**; use the Yakushi Server app/web UI for those.
- Yashi ships no app-specific native libraries (only the standard AndroidX
  `libandroidx.graphics.path.so`), so it is not limited to arm64-v8a. The
  server app remains arm64-v8a.
- The full-screen viewer hides the system bars by design; swipe from the top or
  bottom to reveal them temporarily.

See the [Android README](../README.md) for the server app and release details,
and the [repository README](../../README.md) for the project overview.
