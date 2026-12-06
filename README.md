<p align="center">
  <img src="art/logo/keliboard-logo-512.png" alt="KeliBoard logo" width="128" height="128" />
</p>

<h1 align="center">KeliBoard</h1>

<p align="center">
  <strong>Private, customizable open-source Android keyboard.</strong>
</p>

KeliBoard is a privacy-first, fully offline, deeply customizable open-source Android keyboard built for dependable everyday typing across languages.
It requests no internet permission, keeps all typing and learned data on your device, and focuses on stability, crisp UI polish, and broad multilingual layout support.

[Download the latest APK](https://github.com/GPLaider/KeliBoard/releases/latest)

**4.0.2 signing-key change:** older stable installations cannot update directly. Back up your settings before uninstalling, then install 4.0.2 or later and restore your backup. The current F-Droid recipe also uses the developer's signature. Read the [migration notice and certificate fingerprints](docs/release-signing.md).

## Core features

- **100% offline & private**: no internet permission, no telemetry, and local-only settings/learned-word storage
- **Custom layouts & multilingual typing**: extensive built-in layouts (including QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, Workman, Bépo, and Korean Cheonjiin / Dubeolsik / Sebeolsik), custom main/symbol/number/functional rows, and multilingual input
- **Dictionaries & spell checking**: word suggestions, spell checking, emoji search, and inline emoji suggestions
- **Deep visual customization**: custom themes, Material You dynamic colors (Android 12+), system day/night sync, custom icons, fonts, and background images
- **Productivity modes**: clipboard history, customizable toolbar, one-handed, split, floating, numpad, and D-pad modes
- **Optional glide typing**: supports importing a separately supplied compatible swipe library
- **Backup & restore**: export and restore settings, themes, custom layouts, and learned data
- **Modern Android reliability**: ongoing stability, layout, punctuation, popup-key, and emoji fixes verified on real devices including Android 16

See [layouts.md](layouts.md) for custom layout documentation.

## Installation

Download the latest release from [GitHub Releases](https://github.com/GPLaider/KeliBoard/releases/latest).

KeliBoard uses the `io.github.gplaider.keliboard` application ID, allowing it to be installed alongside other keyboards without package conflicts. Android does not migrate app data between different application IDs, so back up and restore your settings when switching from another build.

## Reporting issues

Report bugs and feature requests in [KeliBoard Issues](https://github.com/GPLaider/KeliBoard/issues).

Please include:

- Android version and device model
- KeliBoard version
- Active language and layout
- Exact reproduction steps
- Expected and actual behavior
- A screenshot or screen recording when the problem is visual

One issue per problem keeps fixes reviewable and easier to verify.

## Contributing

Code, translations, layouts, testing, and reproducible bug reports are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for setup, architecture notes, and pull request guidelines.

## License

KeliBoard is licensed under the [GNU General Public License v3.0](LICENSE). The repository also preserves the applicable [Apache 2.0](LICENSE-Apache-2.0) and [CC BY-SA 4.0](LICENSE-CC-BY-SA-4.0) notices inherited from its upstream sources and artwork.

## Credits

KeliBoard is a downstream fork of HeliBoard, building on the lineage of OpenBoard and AOSP LatinIME. Upstream history, licenses, and attribution are preserved:

- [HeliBoard](https://github.com/HeliBorg/HeliBoard) and its contributors
- [OpenBoard](https://github.com/openboard-team/openboard)
- [AOSP LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/)
- LineageOS, Simple Keyboard, Indic Keyboard, and FlorisBoard contributors
