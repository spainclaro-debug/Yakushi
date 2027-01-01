# Changelog — Yakushi + Yashi for Android

All notable changes to the standalone Android app in `android/`. The app is
versioned independently of the upstream Tanoshi server it bundles (currently
Tanoshi **0.40.0**) and is released as GitHub releases tagged **`android-vX.Y.Z`**
(for example `android-v0.16.12`). The Termux package in the repository root has
its own `PACKAGE_TAG` and `v*` release tags.

Versioning: local/Gradle builds default to the version in
`android/app/build.gradle.kts`. CI derives `versionName` from the
`android-vX.Y.Z` tag and sets
`versionCode = major * 10000 + minor * 100 + patch`, passing both to Gradle
with `-PappVersionName` / `-PappVersionCode`. The sideload APK is named
`yakushi-server-release-<yyyy-MM-dd>.apk` (0.12.1 renamed the asset; earlier
0.3.0–0.12.0 builds used `tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`),
where the date is the UTC build date in CI (via `-PapkDate`) and the local
date otherwise.

---

## 0.16.24 — Reader filters/zoom/auto-scroll, Start reading, Recent sources and browser cache fix (Yakushi Server 0.16.24 + Yashi 0.6.17 stable)

### Added

- **Reader filter** (Settings → Filter and Reader settings → Filter): color, hue, saturation, contrast and brightness sliders, plus Black & White and Reset. Applied to reader page images only, persisted across pages/reloads.
- **Start reading** button on manga pages with no read chapters, including catalogue/search manga not in the library. Existing **Read** continues the current chapter for manga that already have progress.
- **Auto scroll / Auto next** in reader settings. Continuous/webtoon uses a 1–10 scrolls-per-second slider; paged single/double uses a number input with −/+ from 3 to 120 seconds. Tap to show controls pauses, tap again resumes; pauses while settings/dialog are open; disables when leaving the manga.
- **Recent source** at the top of the Catalogue sources list above Pinned Sources. Only the last opened source is kept.
- **Reader zoom:** smooth pinch zoom with magnetic 100% snap, haptic feedback at default size, top-left pinch percentage and corrected +/− percentages.
- **Yashi 0.6.17** native haptic bridge and `VIBRATE` permission.

### Changed / Fixed

- Removed unused **All** reader fit option.
- Default library category is hidden while empty and returns when a manga is saved without a category.
- Fixed rapid bottom-menu switching and the browser blank-page cache/module integrity issue.
- Includes the 0.16.23/0.6.16 backup-button styling and hardened WebView/Keiyoushi bridge fixes.

### Release

- Tag `android-v0.16.24`; server `versionCode 1875`; Yashi `0.6.17` / `versionCode 621`; installs over 0.16.23 (1863), test builds up to 0.16.34-beta (1874), and Yashi 0.6.16 (620).

---

## 0.16.22 — Library/migration navigation, branding, accent themes and browser viewport (Yakushi Server 0.16.22 + Yashi 0.6.15 stable)

### Fixed / Added

- **Library back navigation:** jumping from a Library category into a manga and pressing Back now returns to that same category instead of the "All" tab.
- **Migration dialog:** destination source list is alphabetical; Cancel returns to the source picker on the original manga page; the top-bar X returns to that manga; Back after a successful migration goes straight to the previous library/category.
- **Branding:** login logo, browser tab favicon, PWA icons and home-screen icons now use the current colourful Yakushi app logo.
- **Performance Mode + accent color:** Appearance is accessible again in Performance Mode. Theme mode (Light/Dark/Auto), blur and font color stay locked; accent presets/new accent colors apply and persist everywhere. Fixed dark-mode default blue mixing with the selected accent.
- **Mobile/tablet browser viewport:** real browsers use the dynamic viewport and a sticky top bar so the browser toolbar cannot hide the top of the UI. Installed PWAs and the Android WebView keep their existing full-screen layout.
- **Yashi client 0.6.15 stable:** beta suffix removed from the version and APK name; versionCode 619 updates over 0.6.15-beta (617) and 0.6.16-beta test builds (618).

---

## 0.16.20 — Performance Mode, robust PDF export and theme fixes (Yakushi Server 0.16.20 + Yashi 0.6.14-beta)

### Added

- **Performance Mode** (Settings → Performance Mode → On/Off): system light/dark
  theme only, no glass/blur/shadows/animations/ambient gradients, plain manga
  thumbnails, greyed-out Appearance controls, flat opaque surfaces,
  `content-visibility`/paint containment, reduced grid gaps, Yashi large heap
  and prioritized WebView renderer. Turning it off restores saved appearance.
- **Cancel** action on PDF export jobs in Downloads Queue.

### Fixed

- Auto theme and Performance Mode now follow the real device theme using a
  native `isSystemDark()` bridge plus day/night Android window themes.
- Performance Mode forces readable text/icons (white on dark, black on light).
- Reader settings popup closes on outside tap in Performance Mode; reader
  top/bottom bars hide and only appear on centre tap (fast 0.1s slides).
- PDF export rewritten as a streaming writer (valid PDF, low memory), saving
  atomically with retries on page image failure; stale deleted JPG folders fall
  back to source pages.
- Yashi auto-saves PDFs to Downloads; export dialog closes after starting and
  progress is shown in Downloads Queue.
- Long-press → Delete download clears files and Downloaded state; batch
  downloads/PDFs start oldest chapter first; PDF titles use the manga title +
  chapter range.
- Read progress saved immediately (no 500ms debounce) so quick viewer closes do
  not lose progress on another device.
- Pinned source sync per account; login Enter and case-insensitive usernames.
- PWA manifest hardened (`id`, scope, display override); remote install still
  requires HTTPS per Chrome policy.

### Release

- Tag `android-v0.16.20`; server `versionCode 1780`; Yashi `0.6.14-beta` /
  `versionCode 614`; assets `yakushi-server-release-<date>.apk` and
  `yashi-client-beta-0.6.14-beta-<date>.apk`.

## 0.16.12 — bundled beta release (Yakushi Server 0.16.12 + Yashi 0.6.0-beta)

### Changed

- **Bundled version-only re-release.** Yakushi Server **0.16.12 / versionCode
  1612** is a version bump only: the native binary and embedded web dist are
  the same as 0.16.11 (0.15.1 reader + patch 0017/0018). It ships together with
  the new beta client.
- **Yashi is now 0.6.0-beta** (versionCode **600**, asset
  **`yashi-client-beta-0.6.0-beta-<date>.apk`**, same signing key).
- **New full-screen viewer.** Viewing a server now opens a dedicated
  **`ViewerActivity`** instead of the Compose `BrowserScreen`:
  - edge-to-edge with the system status/navigation bars hidden
    (`WindowInsetsControllerCompat`, `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`)
    and the screen kept on while reading;
  - no Chrome/Custom Tabs or browser toolbar and **no floating back overlay**;
  - a plain default WebView (JavaScript, DOM storage, database, images,
    cookies, `WebChromeClient`) with **no injected CSS/JS**, not wrapped in
    Compose;
  - **system Back** walks WebView history and then returns to Yashi;
  - a black viewer background; `ViewerActivity` is `exported=false` with its
    own full-screen theme.
- Yashi's home screen is unchanged: address + Go, history, saved-server
  edit/delete, QR scan, LAN discovery, System/Dark/Light theme, clear data and
  the server app's `SERVER_URL` deep links.
- No alpha paged-reader known-issue wording for this beta viewer: it uses
  native WebView behaviour with no injected workarounds. (Historical 0.2.x
  alpha notes above remain historical.)

### Release

- Tag `android-v0.16.12`, title "Yakushi Server 0.16.12 + Yashi 0.6.0-beta",
  assets `yakushi-server-release-<date>.apk` and
  `yashi-client-beta-0.6.0-beta-<date>.apk`.

## 0.16.11 — double-page gap and bottom-dialog fixes (Yakushi Server 0.16.11 + Yashi 0.2.3-alpha)

### Changed / Fixed (server web UI, patch 0018)

- New patch **`0018-web-ui-double-gap-modals.patch`** (applied after 0017):
  migration modal gets a `migrate-modal` class (z-index 450); mobile CSS
  (`@media(max-width:768px)`) raises `.reader-settings.modal` (Change Library/
  category picker) to `bottom: 10vh`, `max-height: 70vh`, z-index 400; and
  `#page-list` gets `gap: 0`/`column-gap: 0` so double-page spreads have no
  central gap. Web UI rebuilt: same JS `tanoshi-web-4afd7dde3a71c66c`, new
  wasm `tanoshi-web-1e08d7f7f62653b_bg.wasm`, new CSS
  `styles-b0364bcc2eeaf0c6.css`; `libtanoshi.so` rebuilt. Yakushi Server
  **0.16.11 / versionCode 1611**.

### Fixed (Yashi 0.2.3-alpha)

- **Paged double-page gap.** The paged injection now detects double mode from
  the actually-visible images (`>1`) or flex centring and forces two adjacent
  50% columns with `gap: 0` and zero margins; `#page-list` also gets `gap: 0`.
- **Change Library / migration dialogs.** Global Yashi CSS sets
  `.reader-settings.modal` to `bottom: 10vh`, `max-height: 70vh`, z-index 400
  (category picker visible above the navigation bar) and keeps the migration
  dialog above the topbar; the WebView remains navigation-bar padded.
- Yashi **0.2.3-alpha / versionCode 203**, asset
  `yashi-client-alpha-0.2.3-alpha-<date>.apk`. Deep link/Open in app, LAN and
  save fixes from 0.16.10 remain.

### Known issues (unchanged)

- Paged reader remains unreliable on Android WebView (blank/partial pages,
  unreliable mode switching, page next/prev may fail) — use
  **Webtoon/Continuous** only; continuous/webtoon works.

### Release

- Tag `android-v0.16.11`, title "Yakushi Server 0.16.11 + Yashi 0.2.3-alpha",
  assets `yakushi-server-release-<date>.apk` and
  `yashi-client-alpha-0.2.3-alpha-<date>.apk`.

## 0.16.10 — fresh-tag release of the addendum (Yakushi Server 0.16.10 + Yashi 0.2.2-alpha)

The 0.16.9 tag was published before the **Open in app → Yashi** addendum, so
this release re-tags the same code with a fresh version: **Yakushi Server
0.16.10 / versionCode 1610** and **Yashi 0.2.2-alpha / versionCode 202**
(asset `yashi-client-alpha-0.2.2-alpha-<date>.apk`), tag
`android-v0.16.10`, title "Yakushi Server 0.16.10 + Yashi 0.2.2-alpha".
Feature content is the 0.16.9 addendum (unchanged):

- server web reader remains the known-good 0.15.1 implementation; the
  redundant manga-page topbar title is removed (patch 0017, existing 0.16.9
  web dist/binary unchanged);
- server app **Open in app** launches Yashi (explicit component +
  `dev.spainclaro.yashi.extra.SERVER_URL = http://127.0.0.1:<port>`,
  package-visibility `<queries>`), and if Yashi is missing offers **Install
  Yashi?/Download Yashi** (latest Yashi APK (`yashi-client-alpha-*` / `yashi-client-beta-*`) from this repo's
  GitHub releases into the app cache via `UpdateManager.installUpdate`, with
  the unknown-apps permission prompt);
- Yashi 0.2.2-alpha includes save-address crash fix (namespaced keys), LAN
  known-address/multi-subnet/`/health` discovery, normal status-bar viewport/
  no cache, mode-aware `/chapter` injection (paged-only; continuous/webtoon
  scrolls), paged double-page gapless 50% columns, bottom-modal/nav/z-index
  fixes and deep-link `SERVER_URL` handling.
- **Known issue (unchanged):** paged reader unreliable on Android WebView
  (blank/partial pages; mode switching and page next/prev may fail) — use
  Webtoon/Continuous only. No native binary/web-dist changes versus 0.16.9.

## 0.16.9 — Yakushi Server 0.16.9 + Yashi 0.2.1-alpha

### Changed / Removed

- **Server web UI: redundant manga title removed from the manga-page topbar.**
  `render_topbar` in `manga.rs` no longer renders the extra `span` with
  `manga.title`; the back arrow, refresh, Migrate and open-link controls
  remain, and the title is still displayed in the manga page content. New
  patch **`0017-web-ui-manga-topbar-title.patch`** (applied after 0015), new
  web dist `tanoshi-web-4afd7dde3a71c66c.js` /
  `tanoshi-web-4bc029c3ccd5bf81_bg.wasm` (CSS unchanged), and `libtanoshi.so`
  rebuilt. Yakushi Server **0.16.9 / versionCode 1609**.

### Added (server app)

- **"Open in app" now launches Yashi.** The server app builds
  `http://127.0.0.1:<port>` and starts the installed Yashi client via an
  explicit `ComponentName` (`dev.spainclaro.yashi.debug` or
  `dev.spainclaro.yashi`, activity `dev.spainclaro.yashi.MainActivity`) with
  the extra **`dev.spainclaro.yashi.extra.SERVER_URL`**. Yashi's MainActivity
  reads the extra on create/new intent, adds the address to history and opens
  the server. The server manifest declares `<queries>` for both Yashi package
  ids (Android 11 package visibility).
- **Missing-Yashi install flow.** If Yashi is not installed or cannot be
  launched, the app shows **Install Yashi?**; **Download Yashi** downloads the
  newest Yashi APK (`yashi-client-alpha-*` / `yashi-client-beta-*`) asset from this repository's GitHub
  releases (`api.github.com/repos/spainclaro-debug/Yakushi/releases?per_page=10`)
  into the app cache and hands it to the existing `UpdateManager.installUpdate`
  system installer. It prompts for the unknown-apps/install permission when
  needed (new `server_yashi_*` strings).

### Fixed (Yashi 0.2.1-alpha)

- **Continuous/webtoon scrolling no longer freezes.** Yashi 0.2.0-alpha's
  `/chapter` reader injection applied fixed-height/overflow-hidden paged CSS in
  every reader mode. It now detects the rendered mode (paged has fixed
  `#next`/`#prev`; continuous has `#chapter-end-sentinel`) and applies the
  fixed-height/fitted-image/tap workaround **only in paged mode**, clearing all
  injected CSS and the tap fallback in Continuous/Webtoon. The injection re-runs
  every 600 ms (was 1500 ms). Verified in Chromium: continuous pages keep
  natural height and scroll (`window.scrollY` changes, page-list overflow
  visible) while paged still fits the page.
- **Double-page middle gap fixed.** The paged-only injection detects double
  mode from `#page-list`'s `justify-content: center` and renders images as two
  adjacent 50%-width columns with `margin: 0` (single mode keeps auto/fitted
  images), matching the browser's gapless double spread.
- **Bottom modals/sheets fixed.** The WebView now also applies
  `navigationBarsPadding()`, and a global injected stylesheet raises
  `.reader-settings.modal` (reader settings/Change Library) to z-index 300 /
  `max-height: 76vh` and inline `z-index: 120` dialogs (e.g. migration) to 500,
  so lists are visible/selectable above the bottom bar and topbar.
- Yashi version **0.2.1-alpha / versionCode 201**, asset
  **`yashi-client-alpha-0.2.1-alpha-<date>.apk`**.

### Known issues (Yashi 0.2.1-alpha)

- The **paged reader remains unreliable on Android WebView** (blank/partial
  pages; mode switching and page next/prev may fail). Use **Webtoon/Continuous**
  mode only for reliable reading; continuous/webtoon now works.
- The `/chapter` injection remains a last-resort workaround (Chromium-verified,
  not confirmed on real WebView); treat paged mode as unsupported in this alpha.

### Release

- Tag **`android-v0.16.9`**, combined title
  "Yakushi Server 0.16.9 + Yashi 0.2.1-alpha", assets
  `yakushi-server-release-<date>.apk` and
  `yashi-client-alpha-0.2.1-alpha-<date>.apk` (alpha labelled with known issues
  in the notes). CI builds both apps and publishes both APKs.

## 0.16.8 — final release (Yakushi Server + Yashi 0.2.0-alpha)

### Changed / Reverted

- **Server web reader reverted to the known-good 0.15.1 implementation.** The
  paged-renderer rewrite shipped in 0.16.3–0.16.7 was removed:
  `android/native/patches/0016-web-ui-paged-reader-fix.patch` is deleted and no
  longer applied by `build_tanoshi.sh`, and the embedded web UI is again the
  0.15.1 dist (`tanoshi-web-4b94016ac7719c6e.js` /
  `tanoshi-web-f9597b71814b98b9_bg.wasm`, CSS unchanged). `libtanoshi.so` was
  rebuilt from it. This restores the original browser paged/double behaviour;
  no other server changes. Yakushi Server version **0.16.8 / versionCode
  1608**.

### Added / Fixed (Yashi 0.2.0-alpha)

- **Yashi is now 0.2.0-alpha** (versionCode **200**), asset
  **`yashi-client-alpha-0.2.0-alpha-<date>.apk`** (same signing key). It is
  explicitly an **alpha** release.
- **Save-address crash fixed.** History/saved LazyColumn keys are namespaced
  (`history:<url>` / `saved:<url>`), so the same address can appear in both
  lists without crashing Compose.
- **Normal WebView viewport / no cache.** The browser no longer hides the
  status bar or uses cutout/edge-to-edge padding; the WebView is padded by the
  status bar, `cacheMode = LOAD_NO_CACHE`, and `clearCache(true)` is called on
  creation.
- **LAN discovery:** probes known saved/history addresses first, then scans
  subnets from all Wi-Fi/Ethernet IPv4 plus saved-address prefixes (up to 4)
  on ports 8080/18084/8000/3000 + preferred, using `/health` then `/`.
- **Last-resort client-side reader injection on `/chapter` pages:** sizes
  `#page-list` to the real WebView height, fits paged images
  (`max-width/height`, `object-fit: contain`, `pointer-events: none`), raises
  the settings/topbar above the tap overlay and installs a capture-phase
  left/right/middle trusted-tap fallback. Verified in Chromium (image fully
  visible, next/prev hash changes) but **not confirmed on real Android
  WebView**.

### Known issues (Yashi 0.2.0-alpha) — read before installing

- The **paged reader is unreliable on Android WebView**: blank or partial
  pages, mode switching, and page next/prev controls may fail.
- **Use Webtoon/Continuous mode only** for reliable reading. Continuous/
  webtoon reading works, and other Yashi features (QR scan, address/history/
  saved edit/delete, LAN discovery, theme, clear data) are expected to work.
- The client-side `/chapter` injection is a last-resort workaround and may
  still fail on some WebViews; treat the paged reader as unsupported in this
  alpha.

### Changed (release)

- Tag **`android-v0.16.8`**, combined release title
  "Yakushi Server 0.16.8 + Yashi 0.2.0-alpha", assets
  `yakushi-server-release-<date>.apk` and
  `yashi-client-alpha-0.2.0-alpha-<date>.apk` (alpha labelled with known
  issues in the release notes). CI builds both apps and uploads/publishes both
  APKs.

## 0.16.4

### Fixed

- **Yashi: saving an address no longer crashes the app.** History and saved
  rows shared the same `LazyColumn` key (the same URL can appear in both),
  which crashed Compose after saving and persisted until the app data was
  cleared. Keys are now namespaced **`history:<url>`** and
  **`saved:<url>`**, so saving/editing/deleting saved servers works normally.
- **Yashi: stronger local-network discovery.** The scanner first probes known
  addresses from the saved/history lists (most reliable hint, even on a
  VPN/different interface), then scans subnets from every Wi-Fi/Ethernet IPv4
  plus saved-address prefixes (up to 4 subnets), using ports
  **8080/18084/8000/3000** plus preferred saved/history ports (capped at 6
  total), probing `/health` first then `/` (64 concurrent probes). The no-results dialog now
  reports the scanned local IP, ports and subnets.
- **Paged reader and mode switching fixed** (embedded web UI, patch 0016
  updated). Single/Double/Auto render the current page/pair directly from the
  current page + page count (direct proxied `src`), clamp out-of-range page
  indices, derive prev/next from the page count, and the defensive fixes
  remove the `RefCell` `lock_ref`/`lock_mut` overlap in the image-load handler
  and avoid holding the `pages` Ref while building DOM. Verified in headless
  Chromium: opening a chapter from the manga page shows the image in Paged
  Single, and switching Paged/Continuous/Double/Single renders the pages
  correctly. Continuous/webtoon otherwise unchanged. New web dist
  `tanoshi-web-50677b028f65ac39.js` / `tanoshi-web-e44457c58580df61_bg.wasm`
  (CSS unchanged); `libtanoshi.so` rebuilt.

### Changed

- **Versions:** Yashi **0.1.4 / versionCode 104**; Yakushi Server **0.16.4 /
  versionCode 1604** (rebuilt web UI/server with the patch-0016 updates). CI
  builds both apps and publishes both APK assets on tag `android-v0.16.4` with
  combined notes/title "Yakushi Server 0.16.4 + Yashi 0.1.4". APK filename
  scheme unchanged.

## 0.16.3

### Fixed

- **Yashi: local-network discovery now finds servers.** `LanScanner` takes the
  local IPv4 from the active network's `LinkProperties` (NetworkInterface
  fallback), probes each host on the unauthenticated **`/health`** endpoint
  first (HTTP 200 = running Yakushi) then falls back to the `/` HTML check,
  scans the default ports **8080/18084/8000/3000** plus preferred ports from
  saved/history entries, and the no-results dialog now shows the scanned local
  IP and port list (500 ms timeouts, still /24 and best-effort).
- **Yashi: display-inset padding in fullscreen/cutout mode.** The start screen
  now reserves only `WindowInsets.statusBars` top inset (instead of
  safe-drawing/cutout), so the padding disappears when the phone's
  fullscreen/cutout setting hides the status bar; the WebView no longer applies
  display-cutout padding, removing the leftover top gap in fullscreen reading.
  The browser still hides the status bar while browsing and restores it on
  exit; the floating back button is unchanged.
- **Paged reader no longer blank in Single/Double/Auto.** The paged renderers
  previously created every page node and relied on visibility/src preload
  signals, leaving a blank page. `render_single`/`render_double` now render the
  current page(s) directly with a proxied image source, clamp out-of-range
  page indices, and maintain prev/next from the page count. Continuous and
  webtoon reading are unchanged. New web dist
  `tanoshi-web-1edbdb41e59693d8.js` / `tanoshi-web-d365ab7b7ebb27eb_bg.wasm`
  (CSS unchanged); `libtanoshi.so` rebuilt with patch 0016 after 0015.

### Changed

- **Versions:** Yashi **0.1.3 / versionCode 103**; Yakushi Server **0.16.3 /
  versionCode 1603** (rebuilt web UI/server with patch 0016). CI builds both
  apps and publishes both APK assets on tag `android-v0.16.3` with combined
  notes/title "Yakushi Server 0.16.3 + Yashi 0.1.3". APK filename scheme
  unchanged.

## 0.16.2

### Fixed

- **Yashi: top controls no longer covered by the status bar/cutout.** Yashi now
  draws edge-to-edge (`WindowCompat.setDecorFitsSystemWindows(window, false)`);
  the start screen uses a zero-inset Scaffold and applies `WindowInsets.safeDrawing`
  top + horizontal padding, so the header, address field and buttons sit below
  the status-bar icons and clear of display cutouts.
- **Yashi: status bar hidden in the full-screen browser/reader.** While the
  WebView browser is open, Yashi hides the device status bar (`statusBars()`
  via `WindowInsetsControllerCompat`, `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`
  so a top swipe reveals it) and restores it when returning to the start
  screen. The WebView is padded by `WindowInsets.displayCutout` so the web UI
  avoids camera cutouts. The floating back button keeps its 96dp-above-bottom
  placement and is still hidden on `/catalogue`, `/manga` and `/chapter`.

### Changed

- **Versions:** Yashi **0.1.2 / versionCode 102**; Yakushi Server **0.16.2 /
  versionCode 1602** is a re-release with **no server/native changes** from
  0.16.1. CI builds both apps and publishes both assets
  (`yakushi-server-release-<date>.apk`, `yashi-client-release-<date>.apk`) on
  tag `android-v0.16.2` with combined notes/title
  "Yakushi Server 0.16.2 + Yashi 0.1.2".

## 0.16.1

### Fixed

- **Yashi: floating back button no longer covers the bottom bar.** It used
  16dp bottom padding and sat on top of the web UI's bottom navigation bar
  (covering the **Library** button on phones). It now uses
  `padding(start = 16dp, bottom = 96dp, top = 16dp)` plus navigation-bar
  insets, so it floats clearly above the bar; it is still hidden on
  `/catalogue`, `/manga` and `/chapter`.
- **Yashi: blank reader pages / missing chapter images.** The WebView is now a
  stable `remember`ed instance (destroyed via `DisposableEffect`) instead of
  being created/assigned inside the `AndroidView` factory, and its settings
  match the proven Yakushi Server WebView: JavaScript, DOM storage, database,
  `loadsImagesAutomatically = true`, `blockNetworkImage = false`,
  overview/wide viewport, built-in zoom controls enabled with support zoom,
  `javaScriptCanOpenWindowsAutomatically`, media playback, mixed content and
  cookies, plus a `WebChromeClient`. The previous `setSupportZoom(false)` is
  removed, which fixes chapter pages rendering as blank boxes on some devices.

### Changed

- **Versions:** Yashi **0.1.1 / versionCode 101** (was 0.1.0/100); Yakushi
  Server **0.16.1 / versionCode 1601** is a re-release with **no server/native
  changes** from 0.16.0. CI builds both apps and publishes both assets
  (`yakushi-server-release-<date>.apk`, `yashi-client-release-<date>.apk`) on
  tag `android-v0.16.1` with combined notes/title
  "Yakushi Server 0.16.1 + Yashi 0.1.1". APK filename scheme unchanged.

## 0.16.0

### Added

- **Yashi 0.1.0 — companion Android client** (`android/yashi/` module, package
  `dev.spainclaro.yashi`, APK `yashi-client-release-<yyyy-MM-dd>.apk`,
  versionCode 100, signed with the same sideload key). It connects another
  Android device to a Yakushi server:
  - first-launch **camera permission** request for the built-in QR scanner;
  - **start screen** with an address bar + **Go**, a **history** of connected
    servers (max 30, newest first, de-duplicated by URL) and a **saved
    servers** list (save from history, **edit** host/port, **delete**);
  - **QR scan** of the server's LAN-sharing QR code (ZXing embedded, QR only);
  - **local-network discovery**: best-effort scan of the local IPv4 /24 on the
    default ports **8080** and **18084**, probing for the Yakushi frontend; a
    popup lists found servers for one-tap connect (custom ports via address/QR);
  - **settings bottom sheet** with **System / Dark / Light** theme and
    **Clear data** (removes saved servers + connection history, keeps the
    theme);
  - **full-screen WebView** of the Yakushi frontend with a small floating
    bottom-left **back** button that is hidden on `/catalogue`, `/manga` and
    `/chapter` paths; system back walks the WebView history first, then returns
    to the start screen;
  - persistence is local only: `SharedPreferences` file **`yashi`**
    (history/saved JSON arrays, theme id, camera_asked). **Client only** — it
    does not bundle or run the server, and there are no server-side changes.

### Changed

- **Yakushi Server 0.16.0 is a re-release.** The server app has **no
  functional changes from 0.15.1**; its version is bumped to 0.16.0
  (versionCode 1600) so both apps publish on one release tag
  `android-v0.16.0`. The embedded web UI/native binaries are unchanged from
  0.15.1.
- **CI builds and publishes both apps.** `.github/workflows/android-apk.yml`
  now runs `:app:assembleDebug` and `:yashi:assembleDebug` (Yashi defaults
  0.1.0/100, overridable with `-PyashiVersionName`/`-PyashiVersionCode`),
  uploads both APKs (`yakushi-server-release-*.apk` and
  `yashi-client-release-*.apk`) and attaches both assets to the GitHub
  release with combined notes and the title "Yakushi Server 0.16.0 + Yashi
  0.1.0". `android/settings.gradle.kts` includes `:yashi`.

## 0.15.1

### Fixed

- **Chapters passed in seamless continuous reading are now marked read.** The
  seamless reader could leave chapter 2 … the last-read chapter unread: the
  debounced `update_page_read` only sent `is_complete=true` when the current
  page was that chapter's exact last page, but auto-append/fast scrolling
  spawns pages without ever updating every chapter's last page. Fixes in
  `reader.rs`:
  - `mark_chapter_complete_at(page)` marks the current page's chapter complete
    immediately when the chapter-end sentinel triggers appending the next
    chapter (before fetching it), so chapters passed via seamless transitions
    are completed even if their last-page update was skipped.
  - New `last_page_seen` + `mark_crossed_chapters(page)`: on every forward page
    change, every chapter whose last page lies between the previous and the new
    page is immediately marked complete via
    `update_page_read_at(chapter_id, last_page_in_chapter, true)` (not
    debounced), covering fast scrolls past many chapters.
  - `last_page_seen` resets on chapter fetch; crossed-chapter update errors are
    logged (`could not mark chapter … as read`) instead of snackbars. The
    server's SQL keeps `is_complete` sticky (a completed chapter is not unread
    by later partial progress updates). The seamless-feature behaviour is
    otherwise unchanged.
### Changed

- **Web UI and `libtanoshi.so` rebuilt** with
  `android/native/patches/0015-web-ui-continuous-read-status.patch` (applied
  after 0014; `reader.rs` only); version **0.15.1** (versionCode 1501, tag
  `android-v0.15.1`). APK filename scheme unchanged. No server API/schema
  changes; the CSS is unchanged (`styles-b8b644c443a79429.css`).

## 0.15.0

### Added

- **Pin sources in the Catalogue.** Every row in the Catalogue source list now
  has a **Pin/Unpin** button. Pinned source ids are persisted **per device** in
  localStorage under **`catalogue_list_pinned`** (a JSON array, in pin order).
  The Catalogue page starts with a **Pinned Sources** section at the very top
  listing the pinned sources in pin order; pinned sources are **excluded** from
  the normal Local/External sections (no duplicates). Unpinning removes the
  source from Pinned and returns it to its group. The global search/catalogue
  flow is unchanged.

### Fixed

- **Corrected Local vs External source grouping.** The old list was inverted:
  it labelled `id >= 10000` as Local and `< 10000` as External, which put
  user-installed extensions (huge hashed plugin ids) under Local and
  bundled/pre-installed ones under External. The list now uses the same
  boundary as the downloader: source ids **>= 1_000_000** are user-installed
  extensions → **External Sources**, while bundled/pre-installed extensions
  (small ids) and the built-in **Local** folder source(s) (ids starting at
  10000) are → **Local Sources**. Section headers remain "Local Sources" /
  "External Sources" (Pinned is an extra section).

### Changed

- **Web UI and `libtanoshi.so` rebuilt** with
  `android/native/patches/0014-web-ui-source-pins-groups.patch` (applied after
  0012; `catalogue_list.rs` + `styles.scss`); version **0.15.0** (versionCode
  1500, tag `android-v0.15.0`). APK filename scheme unchanged. No server
  API/schema changes.

### Notes

- Pins are **local to the device/browser** (localStorage), not synced through
  the server; clearing site data/another device loses them. A pinned source
  that is later uninstalled disappears from the Pinned section (its id remains
  in storage until unpinned); it reappears when that source id is installed
  again.
- Source classification is id-based (external iff `id >= 1_000_000`), matching
  the download worker's plugin-id boundary; the built-in Local folder sources
  keep their 10000-range ids and stay under Local.

## 0.14.0

### Added

- **Extension hot reload (no server restart).** The server now exposes
  **`POST /api/extensions/reload`** (new REST handler
  `extensions_reload.rs`, wired next to the other REST routes with the
  ExtensionManager provided via axum `Extension`). It calls a new
  **non-destructive `ExtensionManager::reload_all()`**: drains the current
  source registrations, closes their queues and shuts down their workers
  **without deleting plugin files or writing `.tanoshi-disabled`**, then runs
  `load_all()` over both plugin directories. Installed, removed and
  disabled/enabled extensions are therefore reflected immediately. Returns
  `{"ok":true,"sources":N}` or HTTP 500 with an error; the endpoint is
  unauthenticated like the other local REST endpoints.
- **The app reloads the running server automatically.** `ExtensionManager`
  gained `reloadRunningServer()`, which `POST`s to
  `http://127.0.0.1:${AppSettings.port}/api/extensions/reload` (4 s connect,
  60 s read, no third-party HTTP library). The Sources ViewModel routes every
  successful install/update, remove (bundled disable or user delete) and
  enable/disable through an `applyMutation` helper: on success it refreshes the
  installed list, clears `restartRequired` and shows the **"Sources updated"**
  snackbar; only when the reload fails (server stopped/error) does it set
  `restartRequired` and emit the existing `RestartRequired` event, so the
  restart/start banner remains as a fallback.
- **Updated Sources UI text.** The explanation now says the running server
  reloads extensions automatically (restart only when the server is stopped),
  the remove-confirmation says the bundled copy becomes active immediately,
  and a new `extensions_reloaded` string **"Sources updated"** is used on
  success.

### Changed

- **Server binary rebuilt** with `0013-server-extension-hot-reload.patch` +
  copied `extensions_reload.rs` (applied after 0008); version **0.14.0**
  (versionCode 1400, tag `android-v0.14.0`). The embedded web UI/dist is
  **unchanged from 0.13.9** (no web changes), and there are no server
  API/schema changes beyond the new endpoint. APK filename scheme unchanged.

### Notes

- Hot reload briefly drains the extension manager while it re-scans the plugin
  directories: in-flight chapter/image requests against an extension can fail
  during that window and can be retried; nothing on disk (plugins, disabled
  markers, downloads) is deleted.
- If the server is stopped or the POST fails, the app falls back to the
  previous "Server restart needed" banner/snackbar with Restart/Start, so the
  change still applies once the server is (re)started.
- The endpoint is local (loopback by default; reachable over LAN if the server
  is exposed) and unauthenticated, consistent with the existing image/layout
  REST endpoints.

## 0.13.9

### Added

- **Seamless continuous reading.** In Continuous mode the old Prev/Next chapter
  buttons are gone. The chapter-end intersection observer now **appends the
  next chapter's pages to the same continuous list**
  (`maybe_append_next_chapter` fetches the next chapter and pushes its pages
  and page mapping), so scrolling flows into the next chapter without a
  reload/jump; `next_chapter` is advanced, and when there is no next chapter a
  small non-button **"No more chapters"** label appears at the bottom. A small
  **"No previous chapter"** label appears at the top only when the first chapter
  has no previous chapter. Scrolling back to the very top automatically loads
  the previous chapter (the chapter switches and the reader lands on its last
  page); a `user_scrolled` guard prevents the initial position restore from
  triggering it.
- **Per-chapter progress with the continuous list.** Pages are mapped to their
  real chapter by a new `page_chapters` vector (chapter id, page index within
  the chapter, chapter page count), so `update_page_read` records progress/URL
  for the correct chapter/page, and completion marks each chapter at its own
  last page (and the final chapter at the true end).
- **Automatic webtoon layout.** When the first loaded page(s) are long-strip
  (image height ≥ 2.5 × width), the reader detects a
  manhua/manhwa/webtoon and switches to **Continuous + Fit Width + padding
  off**, saves the reader settings and shows a one-shot **"Webtoon layout
  detected"** snackbar. In webtoon mode the reader settings panel shows only the
  **Fit** controls (Height/Width/All) plus a note
  ("Webtoon layout detected: only the fit options are shown."); the paged/
  display/direction/tap-area/background/reader-mode controls are hidden.

### Changed

- **Web UI and `libtanoshi.so` rebuilt** with
  `android/native/patches/0012-web-ui-continuous-autochapter-webtoon.patch`
  (applied after 0011; `reader.rs` + `reader_settings.rs`); version **0.13.9**
  (versionCode 1309, tag `android-v0.13.9`). APK filename scheme unchanged. No
  server API/schema changes.

### Notes

- Continuous mode appends pages as you reach the end; a failed next-chapter
  fetch shows "Could not load the next chapter: …" and can be retried by
  scrolling to the end again. Returning to the very top loads the previous
  chapter only after you have scrolled (no surprise switch on open).
- Webtoon detection runs once per reader session (`webtoon_checked`); if the
  first pages are not tall and at least 3 pages have loaded, detection stops to
  avoid false positives. The fit-only settings stay until the reader is
  reopened/re-detected; the previous full settings return for normal manga.

## 0.13.8

### Fixed

- **Desktop/tablet Library tabs no longer hidden under the sidebar.** The
  desktop navigation is a fixed 5rem left sidebar; the tab strip was not offset
  so its first tabs (All/Default) were covered. `.library-tabs` now gets
  `margin-left: 5rem` and a right margin at `min-width: 1024px`, matching the
  main content offset.

### Added

- **Category tab display options (per device).** Settings → Categories now
  has a **Library tabs** panel with two toggles persisted in localStorage
  (`settings:library`, per device): **All tab: Shown/Hidden** and
  **Counts: Shown/Hidden**. The Library page hides the All tab when disabled
  (an All selection falls back to the uncategorized/Default tab) and only
  appends `Name (count)` to category tab labels when counts are enabled.
- **Rename a library inline.** Each category row in Settings → Categories
  has a pencil/**Rename** button (title "Rename library") that turns that row
  into an inline text input; pressing **Enter** saves through the existing
  `updateCategory` mutation and refreshes the list. The existing bulk edit
  mode is unchanged, and the rename button is hidden while bulk editing; the
  row's count/Other entries are untouched.

### Changed

- **Tabs restyled like desktop-browser tabs.** `.library-tabs`/`.library-tab`
  are now a bottom-aligned strip with a bottom border, rounded top corners,
  adjacent borders and a negative bottom margin so the active tab connects to
  the content area; the active tab is raised, uses the primary colour for text
  plus an inset top accent, and tabs get a hover opacity. The strip remains
  horizontally scrollable.
- **Web UI and `libtanoshi.so` rebuilt** with the new
  `android/native/patches/0011-web-ui-library-tabs-options-sidebar.patch`
  (applied after 0010; `library_settings.rs`, `settings_categories.rs`,
  `library.rs`, `styles.scss`); version **0.13.8** (versionCode 1308, tag
  `android-v0.13.8`). APK filename scheme unchanged. No server API/schema
  changes.

### Notes

- The tab display options are **per device/browser** (localStorage
  `settings:library`); category renames are **server-side** through the
  existing `updateCategory` mutation, so they appear on every device.
- Hidden-All fallback: if the selected library was the synthetic All tab and
  All is turned off, the Library page switches to the uncategorized/Default
  tab rather than showing an empty selection.

## 0.13.7

### Added

- **Migrate from the manga page.** Saved manga (id ≠ 0) now show a **Migrate**
  icon in the manga top bar next to Refresh/Open. It opens a source-picker
  modal listing the installed sources (`installedSources`); choosing one writes
  the existing migration context (`migration::set` with
  from_manga_id/from_source_id/from_title/to_source_id) and routes to that
  source's catalogue **pre-filled with the manga title**
  (`Route::Catalogue { id, latest:false, query:Some(title) }`). The catalogue's
  existing migration banner/confirm then calls `migrateManga` (source-path
  based) and opens the migrated manga — the same flow as Suwayomi/Mihon.
  The button is hidden for unsaved manga; attempting without an id shows a
  snackbar.
- **Change Library on the manga page.** Manga already in the library show a
  **Change Library** action (folder icon) next to In Library/Read. It opens the
  existing category selector (`SelectCategoryModal`); on OK the UI calls
  `deleteFromLibrary` then `addToLibrary(mangaId, category_ids)` so the
  selected categories **replace** the old ones (no category = uncategorized/
  Default). Read progress, chapters and trackers are manga-level and stay
  intact; a **"Library updated"** snackbar confirms, errors are shown.
- **Tabbed Library page.** `/library` now shows **All** plus one tab per
  library category (labels include counts) instead of the separate category
  list. **All** merges uncategorized manga with every category — the API's
  `categoryId: null` only returns uncategorized, so each category is fetched
  and results are deduplicated by manga id. Selecting a tab fetches that
  category; the existing sort/filter/search still apply. The old
  `/library/categories` page immediately redirects to `/library`, and the
  topbar Categories link is hidden. New `.library-tabs`/`.library-tab` CSS
  (active tab uses the primary colour).

### Changed

- **Web UI and `libtanoshi.so` rebuilt** with the new
  `android/native/patches/0010-web-ui-manga-actions-library-tabs.patch`
  (applied after 0009; `manga.rs`/`library.rs`/`library_list.rs`/`styles.scss`);
  version **0.13.7** (versionCode 1307, tag `android-v0.13.7`). APK filename
  scheme unchanged (`yakushi-server-release-<yyyy-MM-dd>.apk`). No server API or
  database schema changes.

### Notes

- Migration is source-path based and only available for manga already saved in
  the library; the flow starts from the manga page and completes in the
  catalogue's migration mode.
- `Change Library` is a category replacement (delete + re-add), so a manga
  leaves its previous categories; progress/trackers are untouched.
- The Library **All** tab can be slightly slower on large libraries because it
  fetches every category and merges/dedupes client-side.

## 0.13.6

### Added

- **Layout Preference presets are shared by the server.** The web UI used to
  keep the Layout Preference presets only in browser localStorage, so a new
  device showed only the **Default** preset. The server now has a new REST
  endpoint **`GET/PUT /api/layout-presets`** backed by
  `crates/tanoshi/src/presentation/rest/layout_presets.rs`, storing
  **`layout_presets.json` next to `config.yml`** (atomic tmp+rename; returns
  `{"presets":[]}` when the file is missing or invalid). The web UI fetches
  the shared list on load, **uploads this device's existing local presets once
  when the server has none** (migration for existing users), and saves every
  newly created preset with `PUT`. Presets created on one device therefore
  appear on every device connected to the same server.
  - The **selected** preset name stays **per device** in localStorage
    (`settings:layout_selected`), so a phone and tablet can use different
    layouts from the same shared list; if the selected name disappears from the
    shared list the device falls back to Default.
  - The endpoint is **unauthenticated**, like the server's image endpoint
    (loopback by default; LAN clients can reach it when Expose on LAN is on).
  - Creating presets is unchanged (no rename/delete feature); the layout UI
    text now says presets are stored on the server and shared.

### Fixed

- **Double-page reader gap.** In Display Mode **Double** the two page images
  used `margin-left:auto; margin-right:auto`, dividing spare horizontal space
  into the middle between the pages. The double page-list is now
  `justify-content: center` and the images use `margin-left/right: 0`, so any
  spare space/letterboxing goes to the **outer sides** and two-page spreads are
  no longer pushed apart/cropped in the middle. Continuous and single-page
  modes are unchanged.

### Changed

- **Web UI and `libtanoshi.so` rebuilt** with patches **0008** (server REST
  module + route + copied `layout_presets.rs`) and **0009** (layout-preset
  server sync + double-page CSS); version **0.13.6** (versionCode 1306, tag
  `android-v0.13.6`). APK filename scheme unchanged
  (`yakushi-server-release-<yyyy-MM-dd>.apk`).

### Notes

- `layout_presets.json` lives in the server data directory next to
  `config.yml`; it contains the custom presets only (Default is implicit) and
  is uploaded to all devices by the web UI. It is included in the app's private
  data, so uninstalling deletes it unless exported.
- The API accepts/returns a JSON object with a `presets` array; malformed GET
  payloads are treated as an empty list and writes are rejected with
  `400`/`500` rather than corrupting the file.

## 0.13.5

### Added

- **Per-chapter Download button.** Every chapter row now has its own download
  icon that queues just that chapter (the row's tap/long-press navigation
  ignores the button). The **Download Queue** and downloaded-chapters list are
  visible to any signed-in user (the queue queries/subscriptions now use
  `AuthGuard` instead of `AdminGuard`), with per-chapter `downloaded/total`
  progress, automatic detail refresh every 4 seconds while a download is
  pending (up to 30 ticks) and a check icon + **Downloaded** label/title.
- **Downloads from every plugin extension.** The download worker's guard used
  to treat every `source_id >= 10000` as the built-in Local source and silently
  dropped the queue entry. It now rejects only `10000..1_000_000` (the actual
  Local range), so hashed plugin ids (e.g. QiScans `5806040666300479660`)
  download normally; verified end-to-end (external chapter → complete extracted
  chapter folder → page images served). The built-in **Local** source is still
  not downloadable (its pages are already local files).

### Fixed

- **Downloaded chapters are extracted to public storage as image files.**
  The server still downloads a temporary CBZ into the manga folder, but now
  extracts every page into
  **`/storage/emulated/0/yakushi/.downloaded/<Manga Title>/<Chapter Title>/`**
  (no source-name level anymore), deletes the archive on success, and stores
  the **folder path** as the chapter's downloaded path. The reader reads image
  folders (`ChapterService` selects `get_pages_from_dir`, which returns
  image-only files in natural order), so offline reading works directly from
  the folder; removal/re-download handles both folders and legacy archives
  (`remove_dir_all`/`remove_file`).
- **Public download path + storage permission.** The Android app seeds
  `download_path` as
  `<Environment.getExternalStorageDirectory()>/yakushi/.downloaded`, creates
  it, and migrates existing configs from `<home>/downloads` /
  `<home>/.tempchapter` (quoted keys included). The manifest declares
  **`MANAGE_EXTERNAL_STORAGE`** (All files access) and legacy
  `WRITE_EXTERNAL_STORAGE` for SDK 29, with
  `requestLegacyExternalStorage="true"`; `MainActivity` asks for All files
  access on Android 11+ (or the legacy storage permission on 7–10) at launch.
- **Web UI and `libtanoshi.so` rebuilt** with patches 0005/0007; version
  **0.13.5** (versionCode 1305, tag `android-v0.13.5`). APK filename scheme
  unchanged.

### Removed

- **Reader Save image feature removed.** The long-press/right-click save
  popup, `TanoshiApp.saveImage` bridge, the image-save CSS/JS and the WebView
  `setDownloadListener` were removed; the reader suppresses the context menu as
  before (patch 0006 deleted). Downloading a chapter now saves its page images
  to the public folder above, and individual images can be copied from there.

### Notes

- The server's own default `download_path` remains `.tempchapter` for
  non-app runs, but the app always writes the public
  `.../yakushi/.downloaded` path into `config.yml` and migrates existing
  installs. Downloaded chapters are now intentionally in user-visible public
  storage.
- All 0.13.0–0.13.4 behaviour not listed here is unchanged; patch 0006
  (Save image) is deleted, patches 0005 and 0007 are the final download/UI
  patches.

## 0.13.1

### Fixed

- **Reader Save image works in paged mode too.** Paged reading renders the
  navigation/tap overlays above the page images, so the long-press/right-click
  event target was the overlay rather than an `<img>` and no menu appeared.
  `image_menu_for` now falls back to the currently visible image in the
  `#page-list` container when the target is not an image (the fallback is
  restricted to **Paged** mode); continuous mode is unchanged. The browser
  fallback also now starts the normal download link when the app bridge
  returns a non-OK result, not only when the bridge is absent.
- **Saving an image actually downloads it to Downloads.** `WebAppBridge.saveImage`
  no longer fetches the image itself into MediaStore; it enqueues the proxied
  image URL with the system **DownloadManager**
  (`setDestinationInExternalPublicDir(Downloads, name)`, MIME chosen from the
  file extension, `VISIBILITY_VISIBLE_NOTIFY_COMPLETED`), which writes the
  image to the phone's public **Downloads** folder on every supported Android
  version without storage permissions and shows a completion notification.
  `BrowserScreen` also installed a `setDownloadListener` fallback so the
  in-WebView anchor download is queued through DownloadManager too.
- **Chapter download feedback, progress and the Downloaded marker.** The
  chapter download action now refuses an empty selection ("Select at least one
  chapter to download") and confirms a queued download ("Download queued —
  chapters are saved on the server"); the chapter list shows per-chapter
  progress (`downloaded/total`) while a download is queued, refreshes the manga
  detail every 4 seconds while any chapter has a pending download status, up to
  30 refreshes (~2 minutes) (so the marker appears without a manual reload), and the downloaded marker now
  has a `title="Downloaded"` plus a visible **Downloaded** label next to the
  check icon. The actual server-side worker was verified end-to-end (a real
  Guya chapter produced a complete CBZ under `.tempchapter`).
- **Quoted-key `download_path` migration.** `ConfigManager`'s migration regex
  now also matches quoted YAML keys (`'download_path':` / `"download_path":`),
  so existing configs written with quoted keys are migrated to
  `<TANOSHI_HOME>/.tempchapter` as intended.
- **Web UI and `libtanoshi.so` rebuilt** with the updated reader patch and the
  new `0007-web-ui-download-progress.patch`; version **0.13.1** (versionCode
  1301, tag `android-v0.13.1`). The APK filename scheme is unchanged
  (`yakushi-server-release-<yyyy-MM-dd>.apk`).

### Notes

- The reader menu now works in both continuous and paged modes; saved images
  are queued through DownloadManager into the public Downloads folder on all
  supported Android versions (the 0.13.0 app-specific external Downloads path
  for Android 7–9 is no longer used for image saves).
- All 0.13.0 behaviour is unchanged: any signed-in user can download chapters,
  offline chapters are cached server-side in `.tempchapter`, and the app
  migrates old configs.

## 0.13.0

### Added

- **Save images from the reader.** Long-press (or right-click) an image while
  reading to open a popup with **Save image** / **Cancel**. **Save image**
  writes the image you are viewing (the already-proxied page URL) to the
  phone's **Downloads** folder: the web UI calls
  `window.TanoshiApp.saveImage(url, name)` through the app bridge, which
  fetches the bytes and saves them via **MediaStore Downloads** on Android 10+
  or the app's external Downloads folder on Android 7–9. In a normal browser
  the same action falls back to a standard download link. Files are named
  `yakushi-chapter-<chapter>-<timestamp>.jpg`, and a snackbar reports the
  saved location or the error. No storage permission is requested. Implemented
  in `android/native/patches/0006-web-ui-reader-image-save.patch` (reader menu
  + CSS) and `WebAppBridge.saveImage` / `writeBytesToDownloads`.
- **Chapter downloads work for every signed-in user.** The chapter-list
  **Download** button no longer returns **Forbidden**: the download mutations
  now use a new `AuthGuard` that only requires a signed-in account (the
  admin-only queue inspection and download-queue repro controls stay
  admin-only). Implemented in
  `android/native/patches/0005-downloads-tempchapter.patch`.

### Fixed

- **Offline chapter downloads are cached server-side.** Downloaded chapters
  now live in the server data directory under **`.tempchapter`**
  (`<TANOSHI_HOME>/.tempchapter`) instead of `<home>/downloads`. The server
  creates the directory on every start (and the default `download_path` in
  `config.yml` now points there); the Android app seeds
  `download_path: <home>/.tempchapter` for new installs and migrates existing
  configs from the old `<home>/downloads` path before starting the server.
  Downloaded chapters are readable offline without copying anything into the
  phone's shared/local storage, and removing a download frees the space. The
  app exposes the directory as `AppPaths.tempChapters`.
- **Web UI and `libtanoshi.so` rebuilt** with the reader image-save and
  downloads patches; the vendored dist in `android/native/web-dist/` and the
  embedded server binary were rebuilt.
- **Version 0.13.0:** `versionCode` 1300 in the Gradle default; the
  `android-v0.13.0` tag produces `versionCode` 1300. The APK filename scheme
  is unchanged (`yakushi-server-release-<yyyy-MM-dd>.apk`, a single asset per
  release since 0.12.1).

### Notes

- The repository is now `spainclaro-debug/Yakushi` (the old `tanoshi-mobile`
  and `tanoshi-termux` URLs redirect); the app id, data directories and
  signing key are unchanged, so existing installs update in place.
- The reader menu works in both the embedded app WebView and a normal browser.

## 0.12.1

### Changed

- **The Android app is named Yakushi Server.** The launcher label, the
  notification channel/title and the in-app server labels now say **Yakushi
  Server**; the web frontend/PWA keeps the short name **Yakushi** (tab title,
  manifest, icons and splash unchanged).
- **A single APK asset per release.** The workflow no longer copies the APK
  under the legacy `tanoshi-mobile-server-release-<date>.apk` name; releases
  attach only `yakushi-server-release-<date>.apk`. The in-app updater still
  accepts the previous prefix if an older release is encountered.
- **Version 0.12.1:** local builds default to `versionCode` 1201; the
  `android-v0.12.1` tag produces `versionCode` 1201.

## 0.12.0

### Changed

- **Complete Yakushi branding in the web UI.** The browser tab title, the
  favicon, the PWA icons (192/512/apple-touch) and the PWA splash now use the
  Yakushi logo; the installable-app manifest name/colors were already Yakushi.
- **New launcher icon and splash screen.** The Android adaptive icon is the
  Yakushi glyph on the brand red (the previous Tanoshi vector was removed), and
  the app's launch screen shows the Yakushi logo on red for Android 12+ (system
  splash API) and older releases (window background). The notification small
  icon is the monochrome Yakushi glyph.
- **Local source icon.** The server's built-in "Local" source uses
  `/icons/192.png`, which is now the Yakushi logo, so local source rows in the
  catalogue show the fork's icon.
- **Settings footer links.** "Changelog" points at the Yakushi repository's
  `android/CHANGELOG.md` and "Github" at the Yakushi repository; "Website" and
  "Discord" links were removed because the fork does not have them yet.
- **Frontend version matches the server.** The web UI's package/manifest
  version is now the server version (0.40.0) instead of the upstream frontend
  version, so everything reports the same version.
- **Version 0.12.0:** local builds default to `versionCode` 1200; the
  `android-v0.12.0` tag produces `versionCode` 1200.

## 0.11.0

### Changed

- **The app is now Yakushi.** Yakushi is a fork of the Tanoshi self-hosted
  manga server. The launcher name, notification titles, screen labels, the
  embedded web UI title/manifest, the documentation and the APK name
  (`yakushi-server-release-<date>.apk`) use the new name. The application id
  (`dev.spainclaro.tanoshi`), data directories and signing key are unchanged,
  so existing installs upgrade in place.
- **In-app updater** now looks at the Yakushi repository and prefers
  `yakushi-server` release assets, while still accepting the previous
  `tanoshi-mobile-server` asset name. Releases publish a compatibility copy
  under the old name so 0.10.0 and earlier installs can still update.
- **Version 0.11.0:** local builds default to `versionCode` 1100; the
  `android-v0.11.0` tag produces `versionCode` 1100.

### Added

- **Register button on the login page.** Once the server has its first
  (admin) account, the login page shows **Register** next to **Login**. A new
  account is created as a regular user and signed in immediately. Registration
  is controlled by the new `enable_registration` server option (default
  `true`); when disabled, only admins can create accounts (Settings → Users).
- The web UI was rebuilt with the fork branding (`yakushi-branding.patch`) and
  the login changes; `libtanoshi.so` and the Termux package binary were
  rebuilt. The backup/restore and theme features are unchanged and included.

## 0.10.0

### Added

- **Backup and Restore page.** Settings → **Backup and Restore** has two
  actions:
  - **Backup Library** writes a versioned `tanoshi-backup` JSON file with the
    signed-in user's library titles (including categories), the complete
    reading history (chapter, read time and last page), the sources those
    entries use and the chapter currently being read. In the app the file is
    saved to the phone's **Downloads** folder (MediaStore on Android 10+); in
    a normal browser it is downloaded normally.
  - **Restore Library** opens the system **file picker**, uploads the chosen
    backup and restores the library, categories and read progress. Titles are
    matched by source + source path and chapters by path (falling back to
    number/title), so a backup restores correctly on a different server.
  - **Missing sources** used by the backup are listed with their version and an
    **Install Missing Sources** button. The app installs them through its
    extension catalog, restarts the server and the restore is retried
    automatically; on a Termux/desktop server the install is done by the
    server's own extension installer.
- **App ↔ web bridge.** The WebView now exposes a small `TanoshiApp` bridge
  for saving the backup file and installing extensions, and it handles
  `<input type="file">` through the system file picker
  (`WebChromeClient.onShowFileChooser`).

### Changed

- **Embedded web UI rebuilt** with the new
  `patches/tanoshi-web-ui-backup.patch` +
  `patches/tanoshi-web-ui-backup-settings.patch` (applied by both the Android
  and Termux build scripts). The vendored dist in `android/native/web-dist/`
  and `libtanoshi.so` were rebuilt; the Termux package binary was rebuilt with
  the same patches.
- **Version 0.10.0:** local builds default to `versionCode` 1000; the
  `android-v0.10.0` tag produces `versionCode` 1000.

### Notes

- The backup format is documented by the code constant
  `tanoshi-backup`/version `1`; unknown formats or versions are rejected with a
  clear message. Restoring is additive and idempotent: existing library titles
  are skipped and history rows are upserted.
- A backup can contain manga whose source is not installed: the restore
  imports everything else, reports the missing sources and offers to install
  them, then retries.

## 0.9.2

### Fixed

- **Settings list cells now follow the web-UI theme.** On the Settings page the
  list cells (**Appearance**, **Chapters**, **Library**, **Categories**,
  **Reader**, **Sources**, **Users**, **Download Queue**, **Migrate**, etc.)
  kept the stock light `--list-group-background-color`, which resolves at
  `:root` and therefore ignored the themed background. With a dark theme (and
  especially the light appearance mode) their text could turn light while the
  cell stayed white, making the setting names unreadable. `theme_settings.rs`
  now computes **`--theme-cell-light`** (accent mixed 22% into white),
  **`--theme-cell-dark`** (accent mixed 30% into `#111111`) and
  contrast-adaptive **`--theme-cell-text-light`** / **`--theme-cell-text-dark`**
  (black/white chosen for the cell surface); the CSS themes
  `body.themed .settings-page .list.group` for both modes and makes the cell
  contents inherit the adaptive cell text. No other behaviour changed from
  0.9.1 (banners/icons/badge/background/titles/panels/adaptive body
  text/presets/custom builder/per-device storage are unchanged).
- **Web UI and `libtanoshi.so` rebuilt** with the cell fix; the vendored dist
  in `android/native/web-dist/` and the embedded server binary were rebuilt.
- **Version 0.9.2:** `versionCode` 902 in the Gradle default; the
  `android-v0.9.2` tag produces `versionCode` 902. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Notes

- Settings cells use their own tinted surface in light/dark mode; the theme
  presets, custom Primary/Secondary/Accent builder and per-device
  `localStorage` (`settings:theme-palette`) behaviour are unchanged.

## 0.9.1

### Changed

- **Web-UI theme application reworked.** The 0.9.0 per-device theme feature and
  its storage are unchanged, but the palette now applies across the whole
  frontend in both light and dark mode:
  - **top and bottom banners** use the **primary** colour (banner text/buttons
    adapt to its luminance; the top-bar title and active bottom-bar item use a
    readable accent variant);
  - **all icons** (SVG, `currentColor`) use the **secondary** colour;
  - the library-cover **unread-chapter badge** uses the **secondary** colour
    with contrast-adaptive badge text;
  - the **page background** is the **accent** colour mixed at **30%** opacity
    over the mode's base colour (`color-mix`: 30% accent over `#f4f4f4` in
    light mode, over `#0a0a0a` in dark; the derived background shades
    (`--background-color-100/200`) and the modal background are tinted too);
  - **headers and titles** use the **accent** colour, with readable variants
    for the top-bar title against the primary banner and for manga-cover
    titles against the dark thumbnail gradient;
  - **settings panels** (`.reader-settings` and the settings page content) use
    the **accent** colour as their panel background with adaptive panel text;
  - **all text is contrast-adaptive per mode**: `theme_settings.rs` computes
    separate light/dark text colours from the tinted background
    (`--theme-text-light` / `--theme-text-dark`), readable heading colours per
    mode, and banner/panel/badge foregrounds, applied via a `body.themed`
    class. **Reset to default** removes the class and all theme variables and
    restores the normal Auto/Light/Dark appearance.
- **Web UI rebuilt and `libtanoshi.so` rebuilt** with the reworked theme
  CSS/logic; the vendored dist is `android/native/web-dist/` (fresh hashed
  asset names). No server API, config or storage changes; themes remain
  per-device in `localStorage`.
- **Version 0.9.1:** `versionCode` 901 in the Gradle default; the
  `android-v0.9.1` tag produces `versionCode` 901. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Notes

- Theme presets, the custom Primary/Secondary/Accent builder, the
  **Applied: …** status and per-device `localStorage`
  (`settings:theme-palette`) behaviour from 0.9.0 are unchanged; only how the
  chosen palette is rendered changed.
- The 0.8.0 features (Delete History, catalogue filter sheet, Layout
  Preference presets, Tap Area) remain included.

## 0.9.0

### Added

- **Per-device web-UI themes.** The embedded Tanoshi frontend gains
  **Settings → Appearance → Themes** with **12 preset palettes**
  (Monochromatic Blue, Complementary Orange, Triadic Yellow + Teal + Magenta,
  Analogous Green + Blue + Teal, High Contrast Black + Yellow + White, Google
  Material Blue, Airbnb Coral, Wise Mint, Duolingo Amber, Headspace Warmth,
  Slack Aubergine, Pinterest Cherry; each with primary/secondary/accent
  colours) and a **New theme** builder at the bottom that opens
  Primary/Secondary/Accent colour swatch grids (20 colours each) with
  **Apply** and **Reset to default** (which removes the palette and restores
  the stock Auto/Light/Dark appearance). The palette themes the top bar (with
  luminance-based readable text/buttons), accent borders and hover colours.
- **Per-device storage only.** The selected theme (preset or custom) is saved
  in the browser's **`localStorage`** under `settings:theme-palette` and
  re-applied at boot via CSS variables; it is never stored server-side or
  synced. Other devices keep their own theme, and a new device/browser
  defaults to the stock Auto appearance.
- New web-UI patch set `android/native/patches/0004-web-ui-themes.patch` plus
  the new source file `android/native/patches/theme_settings.rs`
  (`build_tanoshi.sh` copies it into `crates/tanoshi-web/src/common/`).

### Changed

- **Web UI rebuilt and embedded.** The wasm frontend was rebuilt with all
  existing patches (0.8.0 Delete History/filters/layout presets/tap area,
  infinite scroll, app-only extension management) plus the theme support; the
  new dist is vendored in `android/native/web-dist/` and the checked-in
  `libtanoshi.so` was rebuilt with it.
- **Repository renamed to `spainclaro-debug/Yakushi`** (the old
  `tanoshi-termux` URL redirects). The app's in-app updater already targets the
  new repository; GitHub links in these docs use `tanoshi-mobile`. The Termux
  package artifact/tarball name (`tanoshi-termux-aarch64.tar.gz`) is unchanged
  and is **not** a repository URL.
- **Version 0.9.0:** `versionCode` 900 in the Gradle default; the
  `android-v0.9.0` tag produces `versionCode` 900. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Notes

- The 0.9.0 web-UI theme is separate from the Android app's Material 3 themes
  (Dark/Light/Nord/Catppuccin), which continue to affect only the app UI.
- 0.8.0 features (Delete History, catalogue filter sheet, Layout Preference
  presets, Tap Area) are included; see the 0.8.0 section below.

## 0.8.0

### Added

- **Delete History button.** The History page has a **Delete History** button in
  the top right. It asks for an inline **Delete**/**Cancel** confirmation and
  then clears every read-history entry for the signed-in account. Backed by a
  new `deleteAllHistory` GraphQL mutation in the bundled server.
- **Layout Preference presets.** Settings → **Layout Preference** stores
  reader-option presets (Reading mode, Padding, Display mode, Direction,
  Background, Fit) **on the device**. It ships the **default** preset (Paged,
  Padding disabled, Single, Left to Right, White, Fit All) and an **Add New
  Preset** action that snapshots the current reader options. The selected
  preset is remembered per device, so a new device starts at Default even
  against the same server.
- **Tap Area reader option.** Settings → Reader → **Tap Area** chooses
  "bottom right: NEXT, bottom left: PREV" or "bottom left: NEXT, bottom right:
  PREV"; the reader's tap zones follow it.

### Fixed

- **Catalogue filter sheet.** The filter sheet no longer reuses another
  source's cached filters, starts with genre/tag groups **expanded** so all
  choices are visible immediately (Suwayomi/Mihon style), and shows an explicit
  message for sources that expose no filters.

### Changed

- **Web UI rebuilt from source** with the new
  `patches/tanoshi-web-ui.patch` + `patches/tanoshi-web-ui-settings.patch`
  (applied by both the Termux and Android build scripts) on top of the
  infinite-scroll and app-only extension-management patches. The rebuilt dist
  is vendored in `android/native/web-dist/` and embedded in `libtanoshi.so`;
  the Termux package binary in `tanoshi-termux-aarch64.tar.gz` was rebuilt with
  the same changes.
- **Version 0.8.0:** local builds default to `versionCode` 800; the
  `android-v0.8.0` tag produces `versionCode` 800. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

## 0.7.1

### Fixed

- **Readable action button in the Add-extension catalog rows.** In
  Sources → Add extension, each catalog row now stacks its badges
  vertically — the repository label on top, then **Ported to Rust**, then
  **Disabled**/**Update available** — instead of sharing a horizontal row
  with the action button. The **Install/Update/Reinstall** button (and the
  **Installed** label) now has a minimum width and single-line text, so it is
  no longer squeezed or unreadable on narrow dialogs. No behaviour or API
  change; installed-extension cards are unchanged.
- **Version 0.7.1:** `versionCode` 701; the `android-v0.7.1` tag produces
  `versionCode` 701. The APK filename scheme is unchanged
  (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

## 0.7.0

### Changed

- **Extension management is app-only; the embedded web UI is backend-only.**
  The Tanoshi web UI was rebuilt from source and now hides the extension
  controls that never worked on Android:
  - Settings → Sources no longer renders the **Available** sources list
    (only **Installed** is shown),
  - the source list no longer has **Install/Update** buttons,
  - the per-source settings page no longer has an **Uninstall** button.
  Installed sources and their per-source preferences still work. Adding,
  updating, reinstalling, disabling and removing extensions is done only in
  the app's **Sources** tab. Implemented with a new
  `android/native/patches/0003-web-ui-hide-source-management.patch` applied on
  top of `patches/tanoshi-infinite-scroll.patch`; the rebuilt wasm dist is
  vendored in `android/native/web-dist/` and embedded in `libtanoshi.so`.
  The infinite-scroll catalogue is preserved.
- **Built-in extension repository moved to `tanoshi-extension`.** The app's
  built-in repository now points at
  `https://raw.githubusercontent.com/spainclaro-debug/tanoshi-extension/main/android/extensions/index.json`
  (label `tanoshi-extension (default)`) instead of this repository's catalog.
  The dedicated public repository
  [spainclaro-debug/tanoshi-extension](https://github.com/spainclaro-debug/tanoshi-extension)
  hosts the nine prebuilt `aarch64-linux-android` plugins
  (`android/extensions/plugins/lib<name>.so`), the catalog
  (`android/extensions/index.json` plus a root `tanoshi-extensions.json`), the
  ported extension sources (`sources/`), the patches and
  `tools/build_extension.sh`; its README notes it is Android/Tanoshi-Mobile-
  Server-only. It can also be added manually in **Sources → Add repository**
  with the GitHub link `https://github.com/spainclaro-debug/tanoshi-extension`
  or the raw index URL. This repository keeps its
  `android/extensions/index.json` and exported sources/tooling for
  back-compatibility and tooling; **`tanoshi-extension` is the canonical
  catalog**.
- **Version 0.7.0:** `versionCode` 7 in the Gradle default; the
  `android-v0.7.0` tag produces `versionCode` 700. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Notes

- Extension compatibility is unchanged: plugins must be built for the bundled
  Tanoshi/`tanoshi-lib` ABI (`0.38.0`) and `arm64-v8a`; the app still cannot
  compile extensions on-device (use the `tanoshi-extension` sources +
  `tools/build_extension.sh` on Termux or a desktop with the Android NDK).
- The web UI keeps its own theme and infinite-scroll behaviour; only the
  extension-management controls were removed.

## 0.6.0

### Added

- **Custom extension repositories.** **Sources → Add repository** accepts a
  direct HTTPS catalog `.json` URL or a GitHub repository link
  (`https://github.com/<owner>/<repo>`, `.git`/trailing slash tolerated). For
  GitHub links the app probes
  `raw.githubusercontent.com/<owner>/<repo>/{main,master}/android/extensions/index.json`
  and then `{main,master}/tanoshi-extensions.json`, validates the catalog and
  stores the resolved raw URL. Custom repositories are persisted (up to 10);
  the built-in `tanoshi-termux` repository is always present and cannot be
  removed. Catalogs from all repositories are merged, deduplicated by
  extension name (built-in/earlier repositories win), with per-repository
  failure warnings and Retry. A header refresh button reloads repositories and
  catalogs.
- **Real Enable/Disable/Uninstall.** Bundled extensions can be disabled
  persistently via the server's
  `files/tanoshi/plugins/.tanoshi-disabled` marker (one normalized extension
  name per line); the server skips listed plugins on the next start. The
  Sources tab shows a **Disabled** badge and **Enable/Disable** actions for
  bundled and user copies, and user copies additionally have **Remove**.
  Removing a user copy or installing/updating an extension clears the marker.
  Tanoshi's own web-UI uninstall now works for bundled sources too: it writes
  the marker instead of failing on the read-only plugin file, and for user
  copies it deletes the file.
- **Exported extension sources and build tooling:**
  - `android/extensions/sources/` with the five Rust-ported extensions
    (Atsumaru, HentaiNexus, MadaraDex, MangaBall, QiScans), a `template/`
    scaffold crate for new ports and a README describing the workspace,
    dependencies and conventions;
  - a distributable snapshot
    `android/extensions/tanoshi-extension-sources-2026-11-17.zip` (sources,
    template, build script and repo template);
  - `android/native/build_extension.sh`, which clones
    `luigi311/tanoshi-extensions`, applies this repository's
    `patches/networking-helpers.patch` (+ icon patch when available), copies
    the requested crate(s) into the workspace, builds for
    `aarch64-linux-android` (16 KB-page aligned), strips the result into
    `android/extensions/plugins/lib<name>.so` and prints the SHA-256, size and
    a ready-to-paste catalog entry;
  - `android/extensions/repo-template/` with the repository layout the app
    expects (`android/extensions/index.json` + `.so` files).

### Fixed

- **Support libraries were scanned as extensions.** The server now explicitly
  excludes `libtanoshi.so`, `libarchive.so`,
  `libandroidx.graphics.path.so`, `libdatastore_shared_counter.so` and other
  `libandroidx*`/`libdatastore*` files (plus anything under 256 KB) from
  plugin discovery, so the spurious
  `undefined symbol: plugin_declaration` errors on startup are gone.
- **Uninstall was not persistent for bundled extensions** (the read-only APK
  file could not be removed) and **reinstall did not clear a previous
  uninstall/disable state**. The `.tanoshi-disabled` marker now records
  bundled uninstalls, user-copy uninstalls delete the file and clear the
  marker, and installing/updating clears the marker so a source comes back.

### Changed

- The Sources screen now shows the repository list, merged catalogs with
  repository labels, per-repository failures and enable/disable/remove
  actions; every mutation still requires a server restart (existing banner).
- **Version 0.6.0:** `versionCode` 6 in the Gradle default; the
  `android-v0.6.0` tag produces `versionCode` 600. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Notes / limitations

- Extensions are still native code for the exact Tanoshi/`tanoshi-lib` ABI
  (`0.38.0`) and `arm64-v8a`; the app cannot compile them on-device. Use the
  exported sources and `build_extension.sh` on Termux or a desktop with the
  NDK.
- Custom repositories are third-party content: only add repositories and
  install plugins you trust. The app validates that a catalog parses and that
  downloads match their SHA-256/size, but cannot vouch for catalog contents.
- The catalog, repository resolution and downloads require network access to
  GitHub/raw.githubusercontent.com (or the custom catalog host); a server
  restart is required to apply plugin/disabled-state changes.

## 0.5.0

### Added

- **Sources tab with "Add extension"** (Suwayomi-style extension manager). A
  new bottom-navigation destination lists every extension the app can see —
  the nine bundled plugins and user-installed copies — with badges for
  Bundled / Installed by you / Overrides bundled / Ported to Rust / Update
  available. **Add extension** loads this repository's catalog
  (`android/extensions/index.json`), downloads the chosen prebuilt
  `aarch64-linux-android` `.so` over HTTPS into
  `filesDir/tanoshi/plugins/<name>.so` with a progress bar and SHA-256/size
  verification, and supports **Install / Update / Reinstall**. **Remove**
  deletes only user-installed copies (bundled extensions can never be
  removed). After any change the tab shows a Restart-needed banner/snackbar
  with **Restart server** (or **Start server**), because Tanoshi only loads
  plugins at startup. The catalog is cached per session and retryable on
  network failure.
- **Runtime user-extension loading in the bundled server.** The bundled
  `libtanoshi.so` was rebuilt with a plugin loader that reads the writable
  `files/tanoshi/plugins` directory (user copies, `<name>.so`) *and*
  `nativeLibraryDir` (bundled, `lib<name>.so`), writable directory first, so a
  user copy overrides a bundled extension with the same name. Plugins outside
  the app's native library directory are loaded from an anonymous **memfd**
  with `android_dlopen_ext` + `ANDROID_DLEXT_USE_LIBRARY_FD` (with a regular
  `dlopen()` fallback), because Android 10+ W^X forbids executing code from
  app-writable storage. `targetSdk` stays 35.
- **Extension catalog in the repository**
  (`android/extensions/index.json`): nine entries describing name,
  displayName, description, HTTPS URL, SHA-256, size and the `ported` flag for
  the bundled extensions. Adding an entry there publishes a new extension to
  installed apps without a new APK.
- New native build patch `android/native/patches/0002-android-extension-loader.patch`
  plus `android_loader.rs` (dual-directory manager loading and the memfd
  loader); `build_tanoshi.sh` applies them.

### Changed

- The app's extension management no longer requires shipping a new APK for
  each extension: installing/updating/removing happens in the Sources tab and
  takes effect after a server restart. Bundled plugins still ship inside the
  APK, and extension compatibility (exact Tanoshi/`tanoshi-lib` version,
  `arm64-v8a`) is unchanged.
- **Version 0.5.0:** `versionCode` 5 in the Gradle default; the
  `android-v0.5.0` tag produces `versionCode` 500. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Notes / limitations

- Extensions are native code for the exact Tanoshi version/ABI; the app
  cannot compile them on-device and cannot install Tachiyomi/Keiyoushi `.apk`
  extensions. Only catalog-listed `.so` plugins are accepted.
- Only install extensions you trust: they run with the Tanoshi server's
  privileges. Installs are SHA-256/size checked; the catalog and binaries come
  from this repository's `main` branch.
- The catalog and plugin downloads require network access to GitHub; a server
  restart is required for changes to take effect; the memfd loader is
  best-effort.

## 0.4.0

### Added

- **Hidden silent-audio keep-alive.** While the server runs, the service loops
  a generated one-second silent WAV (`cacheDir/keepalive/silence.wav`, 44.1 kHz
  16-bit mono PCM, ~88 KB, nothing bundled with the APK) through `MediaPlayer`
  at **volume 0**, with media audio attributes and a partial wake mode. No
  MediaSession, no audio-focus request, no media-style/extra notification — the
  only notification is still the normal server one. Intent: keep the app in a
  media-playback foreground state so Android/OEMs are less likely to freeze or
  kill the app and its native server child processes. This is a best-effort
  mitigation, not a guarantee, and it adds a small continuous battery cost. It
  starts/stops with the server; there is no toggle. Failures are logged and the
  server keeps running without it.
- **Auto-restart watchdog.** If the server process exits unexpectedly while
  the user still wants it running, the service keeps the foreground
  notification, wake lock and silent audio alive and restarts the server: at
  most **5 times in a rolling 10-minute window**, about **3 s** apart. The
  dashboard shows `STARTING` and the log records each attempt
  (`restarting it automatically (attempt N/5, in 3 s)`). A user-requested
  Stop/Restart cancels it. After the budget is exhausted the app records the
  attempts, shows `ERROR`, releases the wake lock/audio and stops the
  foreground service.

### Changed

- The foreground service now declares and starts as
  **`specialUse|mediaPlayback`** (Android 14+; `mediaPlayback` on Android
  10–13, no type on older releases) and adds the
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK` permission for the silent keep-alive.
- **Version 0.4.0:** `versionCode` 4 in the Gradle default; the
  `android-v0.4.0` tag produces `versionCode` 400. The APK filename scheme is
  unchanged (`tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`).

### Documented

- The Android 12+ **phantom-process killer** is not exempted by media
  playback. The docs now describe how to recognise it (`adb logcat -s
  ActivityManager` → `Killing PhantomProcessRecord` / `excessive cpu`), the
  recommended device-side workarounds (Developer options **Disable child
  process restrictions**; ADB `settings put global
  settings_enable_monitor_phantom_procs false` on Android 12, or
  `device_config put activity_manager max_phantom_processes 2147483647` on
  Android 12L+) and the trade-offs.

## 0.3.0

### Added

- **"Share on your network" QR card** on the Server screen: while the server
  is running and bound to `0.0.0.0` (Expose on LAN), it shows a QR code
  encoding `http://<host-ipv4>:<port>` for another device on the same
  Wi-Fi/Ethernet network, plus the host `ip:port`/URL with a copy button. The
  address prefers a Wi-Fi/Ethernet IPv4 address (excluding loopback and
  link-local) and is refreshed when the screen resumes. QR generation uses
  ZXing core 3.5.3 (pure Java) off the main thread. When one of the
  requirements is missing, the card explains what to enable instead. Includes
  plain-HTTP/same-network warnings.

### Fixed

- **Saving the port or `config.yml` before the first server start** failed with
  `config.yml.tmp: open failed: ENOENT (No such file or directory)` because
  the data directory did not exist. `ConfigManager.setPort` now ensures the
  app directories exist, and the atomic write creates the target's parent
  directory defensively.

### Changed

- **Sideload APK renamed** from `app-debug.apk` to
  `tanoshi-mobile-server-release-<yyyy-MM-dd>.apk`. CI passes the UTC build
  date via `-PapkDate`; local builds use the local date. CI uploads the dated
  file inside the `tanoshi-android-debug-apk` artifact and publishes it as the
  GitHub release asset. The in-app updater prefers release assets whose name
  starts with `tanoshi-mobile-server` and still accepts legacy
  `app-debug.apk` assets (0.1.0/0.2.0 releases).
- **Version 0.3.0:** `versionCode` 3 in the Gradle default; the
  `android-v0.3.0` tag produces `versionCode` 300.

## 0.2.0

### Added

- **In-app updates** (`Settings → Updates`): checks this repository's public
  GitHub releases (unauthenticated, only non-draft/non-prerelease `android-v*`
  tags), compares the version numerically with the installed app, downloads
  the release APK with a progress indicator (SHA-256 verified when the GitHub
  release asset exposes a digest) and installs it through the system
  `PackageInstaller`. Requires network, the "Install unknown apps" permission
  for Tanoshi, and the user's confirmation in the system install prompt.
- **Selectable app themes** (`Settings → Appearance`): Dark (default), Light,
  Nord and Catppuccin Material 3 colour schemes. The choice applies
  immediately, is persisted (`AppSettings.themeId`) and also switches the
  system-bar icon contrast. It affects the app UI only — the embedded Tanoshi
  web UI keeps its own theme.
- `REQUEST_INSTALL_PACKAGES` permission for the updater.

### Changed

- **Embedded web UI rebuilt with catalogue infinite scroll.** The vendored
  `android/native/web-dist/` is now the package-3 web UI built with
  `patches/tanoshi-infinite-scroll.patch`; `libtanoshi.so` was rebuilt with it.
  The catalogue now loads the next page automatically when an invisible
  sentinel below the grid (`catalogue-scroll-sentinel`) approaches the
  viewport; **Load More** stays as a manual fallback and becomes *No more
  results* when a source runs out of pages. The web UI is embedded in the
  server binary, so web-UI behaviour changes require rebuilding
  `libtanoshi.so`, not the Android app.
- **Stable sideload signing.** All releases (CI and local) are now signed with
  the committed key `android/keystore/tanoshi-signing.jks` (alias `tanoshi`)
  so the in-app updater can install a newer release over the existing app.
  The 0.2.0 release asset was still named `app-debug.apk`.
  The `debug` and `release` build types both use this key when the file is
  present, and fall back to the local Android debug keystore otherwise. See
  `android/keystore/README.md`.
- **Version/CI:** the app is 0.2.0 (`versionCode` 2 in the Gradle default;
  `android-v0.2.0` tags produce `versionCode` 200). CI computes both from the
  tag, and only `android-v*` tags trigger the workflow — plain `v*` Termux
  package tags are ignored.

### Upgrade note

**Users of 0.1.0 must uninstall it once before installing 0.2.0.** The 0.1.0
APK was signed with an ephemeral CI debug key, so Android refuses to install
0.2.0 over it. Uninstalling deletes the app's private data (library, accounts,
downloads); copy the `files/tanoshi/` directory out first if you need it.
This is a one-time step: every later release shares the committed signing key
and updates in place.

## 0.1.0

First standalone Android release (no Termux):

- Tanoshi 0.40.0 server (`libtanoshi.so`) and the nine extensions built for
  `aarch64-linux-android`, executed from `nativeLibraryDir`.
- Minimal `libarchive` 3.8.11 (zlib linked statically).
- Foreground `specialUse` service with wake lock, notifications and start/stop
  control; server data under `filesDir/tanoshi/` (`TANOSHI_HOME`).
- Compose UI: server dashboard, live log viewer, embedded WebView and browser
  hand-off, port / LAN exposure / `config.yml` editing, notification and
  battery-optimisation settings.
- First-run administrator creation through the server's GraphQL `register`
  mutation (no baked-in credentials).
- Debug-signed, arm64-v8a-only APK (`app-debug.apk`) built by GitHub Actions
  on pushes, pull requests and `android-v*` tags.
