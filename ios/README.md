# Yakushi for iOS

The iPhone and iPad companion to a [Yakushi](../README.md) server: connect to
the Yakushi/Tanoshi instance running on your Android phone, in Termux, or on a
computer, and get the complete web frontend — library, sources, reader,
history, downloads, settings — in a native, full-screen app.

```
ios/
├── project.yml                  XcodeGen manifest (source of truth)
├── Yakushi/
│   ├── App/                     @main entry point
│   ├── Models/                  ServerAddress, ServerStore (history, saved, theme)
│   ├── Networking/              health probe + best-effort LAN discovery
│   ├── Web/                     WKWebView store, downloads, JS bridge, Files export
│   ├── Views/                   home, viewer, QR scanner, settings, sheets
│   ├── Support/                 Info.plist, AppInfo
│   └── Resources/               asset catalog (icon, accent colour, glyph)
└── README.md
```

## Why is this a client and not the server?

The Android app works because Android lets it run the bundled Tanoshi binary as
a foreground service, keep it alive in the background, and load extension
plugins (`.so` files) that are downloaded at runtime.

iOS does not allow any of that:

* **No long-lived background server.** An app is suspended seconds after it
  leaves the foreground; there is no foreground-service equivalent.
* **No downloaded native code.** Extension plugins are native libraries; iOS
  only loads code that was signed as part of the app bundle.
* **No executing a bundled server binary.** Everything must be linked into the
  signed app and launched as one process.

The iOS app that can actually exist is therefore the client: the same web UI,
the same login, the same reader, pointed at a server that runs somewhere that
permits it. This mirrors the Android **Yashi** client that ships in this repo.

An embedded "local library only" build is technically possible later (the server
core can be linked as a static library and run in-process, and the built-in
`Local` source needs no plugins), but it would be foreground-only, would only
see files copied into its own container, and could not use the extension
catalogue. That is a separate project, tracked at the bottom of this file.

## Features

* **Connect your way** — type `host:port`, paste a URL, scan the QR code from
  the server's LAN sharing card, or sweep the local network.
* **Saved servers and history** — pin the servers you use, edit their address,
  remove the rest. Everything is stored only in `UserDefaults`.
* **Full web frontend** — the server's own library, catalogue, reader, themes,
  downloads and settings, in a `WKWebView` with persistent cookies so you stay
  logged in.
* **Reader-friendly chrome** — the web view is full-screen with native
  back/forward swipe gestures, pull-to-refresh, and a minimal close/overflow
  menu instead of a second navigation bar.
* **Downloads and backups** — `WKDownload` and the `window.TanoshiApp.saveBackup`
  bridge write files into the app's Documents folder and hand them to the Files
  app ("Save to Files"), which is the iOS equivalent of the Android app writing
  to Downloads.
* **QR scanner** — AVFoundation, camera permission requested only when you tap
  Scan QR.
* **Appearance** — System / Light / Dark override on top of the web UI's own
  theme setting.
* **iPhone and iPad** — universal, portrait and landscape, no Catalyst.

## Requirements

* macOS with Xcode 16 (or newer) and the iOS 16+ SDK.
* [XcodeGen](https://github.com/yonaskolb/XcodeGen): `brew install xcodegen`.
* An iPhone or iPad on iOS 16.0 or later.

No Ruby, CocoaPods, Carthage or third-party Swift packages are used.

## Build

```sh
cd ios
xcodegen generate
open Yakushi.xcodeproj
```

Select the `Yakushi` scheme and your device, set your team under **Signing &
Capabilities**, then Run. For a device build from the command line:

```sh
xcodebuild \
  -project Yakushi.xcodeproj \
  -scheme Yakushi \
  -configuration Release \
  -destination 'generic/platform=iOS' \
  -derivedDataPath build \
  CODE_SIGNING_ALLOWED=NO \
  build
```

### CI

`.github/workflows/ios-ipa.yml` does the same on a macOS runner and uploads
`Yakushi-unsigned-<sha>.ipa`. Pushing to the `ios` branch, opening a PR that
touches `ios/**`, or running the workflow manually builds it. Tags named
`ios-v*` also attach the IPA to a GitHub release.

A second job installs the simulator build on an iPhone simulator, launches it
and uploads `simulator-home.png`, so a build that compiles but crashes on launch
is caught before anyone sideloads it.

### Installing the unsigned IPA

The CI IPA is **not signed**, so iOS will not install it as-is. Re-sign it with
any of the usual sideloading tools and your own Apple ID:

* **AltStore / SideStore** — re-signs with a free account (7-day expiry) or a
  paid developer account (1 year).
* **Sideloadly** — same idea, from a desktop.
* **TrollStore** — permanent install on supported iOS versions, no signing.
* **Xcode** — open the project, pick your team, and run on the device; the
  easiest option if you have a Mac.

The bundle identifier is `dev.spainclaro.yakushi`. Change it in `project.yml`
(`PRODUCT_BUNDLE_IDENTIFIER`) if it clashes with something on your account.

## Configuration notes

* **The server must be reachable from the iPhone.** On the Android server, turn
  on LAN sharing (the server has to listen on `0.0.0.0`, not just
  `127.0.0.1`); on Termux or a computer, use the machine's LAN address. A
  loopback address only works on the machine that runs the server.
* **Local Network permission** is required to reach a server by IP. iOS asks on
  the first connection; if it was denied, enable it in *Settings → Privacy &
  Security → Local Network → Yakushi*.
* **App Transport Security** allows cleartext HTTP (`NSAllowsArbitraryLoads` +
  `NSAllowsLocalNetworking`) because Yakushi servers are normally plain HTTP on
  a LAN address. Re-enable ATS if you only use HTTPS.
* **Backgrounding** suspends the web view like any other app. The server keeps
  running on its own device; the reader resumes where it left off.
* **Files** — `UIFileSharingEnabled` and `LSSupportsOpeningDocumentsInPlace` are
  on, so `On My iPhone → Yakushi` shows downloaded chapters and backups.

## iOS vs. Android Yashi

| | Android Yashi | iOS Yakushi |
|---|---|---|
| Address + history + saved servers | ✅ | ✅ |
| QR scan | ✅ | ✅ |
| LAN discovery | `/24` sweep, ports 8080/18084 | same |
| Full-screen web frontend | ✅ | ✅ |
| Back gesture | system back | native swipe + menu |
| Pull to refresh | — | ✅ |
| Backup via `TanoshiApp.saveBackup` | to Downloads | to Files |
| Theme override | ✅ | ✅ |
| Clear connection data | ✅ | ✅ + clear website data (sign out) |
| Minimum OS | Android 8.0 | iOS 16.0 |

## Testing

There is no Xcode on the machine that produced this port, so the Swift sources
are validated by the macOS CI workflow rather than locally. Before shipping a
release, smoke-test on a device:

1. Connect by address to a running server, log in, kill and relaunch the app —
   the session must persist.
2. Scan the server's QR code and confirm it lands on the same server.
3. Run *Find on network* with the server on the same Wi-Fi, including once after
   denying and re-allowing Local Network access.
4. Open a chapter, turn pages, rotate, background and foreground.
5. Create a backup from the web UI and save it to Files; restore it.
6. Download a chapter, confirm it appears under *On My iPhone → Yakushi*.
7. Clear website data and confirm you are signed out.

## Roadmap: a server build on iOS

If a self-contained iOS server is wanted later, the work is:

1. Cross-compile the Tanoshi Rust workspace for `aarch64-apple-ios`
   (`compress-tools`/libarchive is the main dependency to port) and expose a
   `staticlib` entry point that starts the axum server on `127.0.0.1`.
2. Replace the subprocess extension worker with an in-process runner, and link a
   fixed set of sources statically (iOS cannot dlopen downloaded plugins).
3. Add the SwiftUI server screens (start/stop, logs, storage location) around
   the same `WKWebView`, and accept the foreground-only lifetime.
4. Build the Rust xcframework in CI, sign everything together, and document that
   online sources are limited to the bundled set.

That is a much larger change than this client and is not included here.

## Credits

Same project as the rest of the repository: a fork of
[Tanoshi](https://github.com/luigi311/tanoshi), MIT licensed. The iOS port reuses
the Yakushi name, icon and web UI; it adds no server code.
