<p align="center">
  <img src="art/logo/keliboard-logo-512.png" alt="KeliBoard logo" width="128" height="128" />
</p>

<h1 align="center">KeliBoard</h1>

<p align="center">
  Offline, customizable open-source Android keyboard forked from HeliBoard.
</p>

<p align="center">
  <a href="https://f-droid.org/packages/io.github.gplaider.keliboard/"><img src="https://img.shields.io/f-droid/v/io.github.gplaider.keliboard?label=F-Droid" alt="F-Droid version" /></a>
  <a href="https://verification.f-droid.org/packages/io.github.gplaider.keliboard/"><img src="https://img.shields.io/badge/F--Droid-Reproducible-brightgreen" alt="F-Droid Reproducible Build" /></a>
  <a href="https://github.com/GPLaider/KeliBoard/releases/latest"><img src="https://img.shields.io/github/v/release/GPLaider/KeliBoard?label=GitHub%20Release" alt="GitHub Release" /></a>
  <a href="https://github.com/GPLaider/KeliBoard/actions/workflows/build-test-auto.yml"><img src="https://github.com/GPLaider/KeliBoard/actions/workflows/build-test-auto.yml/badge.svg?branch=main" alt="Build and test" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-blue.svg" alt="License: GPL v3" /></a>
</p>

KeliBoard is an offline Android keyboard based on HeliBoard, OpenBoard, and AOSP LatinIME. It requests no internet permission, keeps settings and learned words on your device, and publishes reproducible developer-signed APKs verified by F-Droid.

<p align="center">
  <img src="art/screenshots/keyboard-light.png" alt="KeliBoard light theme" width="32%" />
  <img src="art/screenshots/keyboard-dark-rounded.png" alt="KeliBoard dark theme with custom key corner radius and outlined Shift icon" width="32%" />
  <img src="art/screenshots/emoji-split.png" alt="KeliBoard split emoji panel" width="32%" />
</p>

## What KeliBoard adds

KeliBoard keeps HeliBoard's layout and theme customization and adds bug fixes, stricter privacy defaults, and automated testing on physical Android phones.

- Clipboard pinning mode splits history into Pinned and Recent sections and adds a quick-pin button on the suggestion strip. Sensitive clips (`EXTRA_IS_SENSITIVE`) and text copied while a password field is active are excluded from history by default.
- Android cloud backup is disabled (`android:allowBackup="false"`). Manual ZIP backups keep clipboard history and learned typing data opt-in and warn that archives are unencrypted.
- Appearance settings include a Pure black (AMOLED) theme, custom colors, Material You dynamic colors (Android 12+), system day/night sync, custom fonts, and background images. You can adjust key corners (0 to 14 dp) and highlight active Shift and Caps Lock with the theme accent.
- Releases pass 500+ unit tests, Android release lint, and an automated regression suite on physical Android 16 devices. An audit of all 343 open upstream HeliBoard bug reports resolved 62 reproducible bugs, including Direct Boot crash loops, password-field and Secure Folder inline autofill, Chromium and WebView language switcher focus drops, empty-subtype voice IME detection, wallpaper theme refreshes, and split emoji grid scaling. [CHANGELOG.md](CHANGELOG.md) links each fixed HeliBoard issue.

## Features

- Runs completely offline with no internet permission and no telemetry.
- Supports QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, Workman, Bépo, Korean (Dubeolsik, Cheonjiin, Sebeolsik), and custom JSON layouts for main, symbol, number, and functional rows, plus a built-in **Visual Keyboard Layout Builder** (Visual and JSON dual mode) and built-in **Terminal** functional and number-row presets under Secondary layouts. See [layouts.md](layouts.md) for layout editing.
- Provides word suggestions, spell checking, emoji search, inline `:emoji` lookup, and multilingual typing.
- Includes one-handed, split, floating, numpad, and D-pad modes, plus a customizable toolbar and pinned strip keys.
- Supports optional glide typing when you import a separately supplied compatible swipe library.
- Offers opt-in offline voice typing built with source-built `whisper.cpp` / `ggml` (MIT): four curated SHA-256-verified MIT Whisper models plus free import of compatible local GGML `.bin` files, system on-device speech, and external voice IME modes. Requests `RECORD_AUDIO` only when voice input is enabled and keeps zero `INTERNET` permission. See [docs/voice-input.md](docs/voice-input.md).
- Exports and restores settings, themes, custom layouts, dictionaries, and optional history through local ZIP backups.

### Customize colors and long presses

- In **Settings > Appearance**, the active theme is marked when **Auto day/night mode** is on. Open **Colors** or **Colors (night)** to select **Pure black (AMOLED)** or edit a custom theme. Choose **Use in light and dark modes** in the editor to share that theme. You can still select a different theme for either mode later.
- **Main colors** includes the toolbar background, its expand button, and the Enter icon. The expand button follows a custom toolbar color until you set it separately. **All colors** offers more overrides. Search by label or by a theme file ID such as `STRIP_BACKGROUND`.
- Under **Settings > Preferences**, open **Long press** to choose how keys behave when you hold them. Pick **Numbers and symbols first** or **Language characters first**. The preview shows a sample of keys with their corner hints and long-press results. Choose **Custom** to edit popup order and hint order separately. Choose **Default** to reset the global settings.
- On a Polish keyboard, `s` can show `#` as its hint and type `ś` on a long press. On German extended (`qwertz+`) layouts, **Default** types `7` when you hold `u`, while **Language characters first** types `ü`. To override one layout, open **Settings > Languages & Layouts > [layout] > Long press**. **Use global settings** resets only that layout and appears only when it has an override.
- On first setup, users whose system language is Korean get Korean and English layouts and the **Language switch key** globe. Existing users who have Korean without English can opt in under **Settings > Languages & Layouts** with **Add English and a language switch key**. Existing choices are never reset.

## Installation

Install from [F-Droid](https://f-droid.org/packages/io.github.gplaider.keliboard/) or download the signed universal APK (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`, Android 5.0+ / API 21 to 36) from [GitHub Releases](https://github.com/GPLaider/KeliBoard/releases/latest). F-Droid verifies reproducible builds and distributes the same developer-signed APK published on GitHub.

KeliBoard uses the `io.github.gplaider.keliboard` package ID, so you can install it alongside official HeliBoard or debug builds without package conflicts. Android does not migrate app data between different package IDs; back up your settings in your previous keyboard and restore them in KeliBoard if you are switching.

If you are updating from 4.0.1 or an earlier stable release, Android rejects an in-place update because 4.0.2 moved to a replacement signing key. Back up your settings, uninstall the old version, install the latest APK, and restore your backup. See [docs/release-signing.md](docs/release-signing.md) for certificate SHA-256 fingerprints and verification commands.

## Reporting issues

Open a report in [KeliBoard Issues](https://github.com/GPLaider/KeliBoard/issues) with one problem per issue. Include your Android version, device model, KeliBoard version, active language and layout, reproduction steps, expected versus actual behavior, and a screenshot or screen recording for visual bugs.

## Contributing

All contributions are welcome: code, translations, layouts, testing, and reproducible bug reports. You can use whatever tools, AI models, or agents work best for you. Every contribution is reviewed and validated by the maintainer before merge, and contributors are expected to understand their changes and respond to feedback. See [CONTRIBUTING.md](CONTRIBUTING.md) and [AI_USAGE.md](AI_USAGE.md) for setup, architecture notes, and guidelines.

## License and credits

KeliBoard is licensed under [GPL-3.0-only](LICENSE) and retains the [Apache 2.0](LICENSE-Apache-2.0) and [CC BY-SA 4.0](LICENSE-CC-BY-SA-4.0) notices from upstream sources and artwork.

KeliBoard is a downstream fork of [HeliBoard](https://github.com/HeliBorg/HeliBoard), from the lineage of [OpenBoard](https://github.com/openboard-team/openboard) and [AOSP LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/), with upstream contributions from LineageOS, Simple Keyboard, Indic Keyboard, and FlorisBoard.
