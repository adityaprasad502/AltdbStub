# KsuWebUIPin

A lightweight, zero-dependency Android launcher for **KernelSU / SukiSU / APatch** module WebUIs with customizable home-screen shortcuts.

> [!WARNING]
> **Root Access & Security Notice**
> - This app runs commands as **`root` (`su`)** on behalf of installed module WebUIs. Only open WebUIs from modules you trust.
> - Banking, UPI, and Play Integrity apps may detect root-granted apps if they are visible in your package list—add `app.pu94x.ksuwebuipin` to your app-hiding list (e.g., HMA-OSS) if needed.

> [!CAUTION]
> **Disclaimer (Use at Your Own Risk)**
> This software is provided **"AS IS"**, without warranty of any kind. You are solely responsible for any changes made by module WebUIs, configuration edits, bootloops, data loss, or app detections resulting from using this app. The author is **not responsible** for any damage to your device or accounts.

## Features

- **Minimal footprint:** Pure Android SDK build with zero AndroidX/Compose bloat.
- **In-app update check:** Checks GitHub Releases and redirects to the latest release when available.
- **Automatic module discovery:** Scans `/data/adb/modules/*/webroot` for enabled modules and reads `module.prop`.
- **Customizable home-screen shortcuts:** Pins adaptive shortcuts via `ShortcutManager.requestPinShortcut` with:
  - Module's own raster icon (`webuiIcon` / `icon` / `webroot/icon.png`), or
  - Custom shortcut label, 2–3 character monogram text, accent color, or gallery image with drag and pinch cropping.
- **Standard KernelSU WebUI JS bridge:** Implements `window.ksu` (`exec`, `spawn`, `toast`, `fullScreen`, `moduleInfo`).
- **Proper inset handling:** Wraps `WebView` in a `FrameLayout` so content never hides behind status or navigation bars.

## Requirements

- Android 11+ (API 30+)
- Root access (`su` via KernelSU / SukiSU / Magisk / APatch)

## Setup

1. Download `ksuwebuipin.apk` from [Releases](../../releases) and install it.
2. Grant root access to **`KsuWebUIPin` (`app.pu94x.ksuwebuipin`)** in your root manager.
3. *(Optional)* Add `app.pu94x.ksuwebuipin` to your HMA-OSS blacklist template.
4. Open **KsuWebUIPin**, follow the first-launch setup, tap a module to expand it, then choose **Open** or **Add shortcut**.

## Build from Source

Requires Android SDK `build-tools/36.1.0`, `platforms/android-34`, and JDK 17+:

```sh
./build.sh
```

Outputs signed `ksuwebuipin.apk` in the repo root.

## Author

- [a.devh.in](https://a.devh.in)

## License

[MIT](LICENSE)
