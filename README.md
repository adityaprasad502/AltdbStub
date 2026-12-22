# KsuWebUIPin

Put your root modules' settings pages on your home screen.

Many KernelSU modules come with a WebUI, a small settings page. Normally you open your root manager, find the module and tap into it. KsuWebUIPin lists those modules and lets you add any of them to your home screen, so its page is one tap away.

Works with KernelSU, SukiSU and APatch modules. Needs Android 11 or newer and root.

> [!WARNING]
> Module WebUIs run commands as **root**. Only open ones from modules you trust. The app comes with no warranty: a bad change can cause bootloops or data loss, and that risk is yours.

## Install

1. Download `ksuwebuipin.apk` from [Releases](../../releases) and install it.
2. Give **KsuWebUIPin** root access in your root manager.
3. Open the app and follow the short setup.

Banking and UPI apps may notice root apps on your phone. If yours do, add `app.pu94x.ksuwebuipin` to your hide list (HMA-OSS, for example).

## Use

Tap a module to expand it, then pick one:

- **Open** shows its WebUI.
- **Add shortcut** puts it on your home screen.

You choose the shortcut's name and icon. The icon can be the module's own, an image from your phone (drag and pinch to crop), or a few letters on a color. Modules already on your home screen show **Added**, and tapping that lets you change the shortcut.

## Good to know

- Only enabled modules with a WebUI are listed.
- A shortcut to a disabled module shows a notice and doesn't load its page.
- Other apps can't open module WebUIs through KsuWebUIPin.
- The app checks GitHub for new releases.

## For module developers

WebUIs get the `ksu` JavaScript object with `exec`, `spawn`, `toast`, `fullScreen` and `moduleInfo`.

The list icon comes from `webuiIcon` or `icon` in `module.prop`, then `webroot/icon.png`, then `icon.png`. Use PNG, JPG or WebP.

## Build

You need the Android SDK (`build-tools/36.1.0`, `platforms/android-34`), JDK 17 or newer and Python 3. There is no Gradle and no third-party library.

```sh
./build.sh
```

The signed `ksuwebuipin.apk` appears in the repo root.

## Author and license

Made by [a.devh.in](https://a.devh.in). Released under the [MIT license](LICENSE).
