# Changelog

All notable changes to KeliBoard are listed here. KeliBoard is a fork of [HeliBoard](https://github.com/HeliBorg/HeliBoard), and much of what makes it work comes from the HeliBoard project and its contributors.

When a KeliBoard change fixes a bug that was reported on HeliBoard, the entry links the original HeliBoard issue so you can check whether your problem is covered. A linked issue means the bug no longer reproduces in KeliBoard. It does not say anything about the state of HeliBoard, which may fix the same issue in its own way.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Version codes in parentheses match the F-Droid build.

## [Unreleased]

## [5.1.0] - 2026-12-26 (5100)

### Added

- Full-screen in-app **Visual Keyboard Layout Builder** (**Visual** ↔ **JSON** dual mode) for main and all secondary layouts: live interactive keyboard preview canvas with proportional key widths and Shift / ABC / ?123 / D-pad preview toggles, categorized quick special-key palette (`Ctrl`, `Ctrl Lock`, `Alt`, `Alt Lock`, `Esc`, `Tab`, `D-pad`, arrows, `Numpad`, `Voice`, `Clipboard`, etc.), long-press popup chip editor, key style/width/visibility-rule controls, Undo/Redo stack, instant inline validation error banner, and lossless round-trip preservation of untouched advanced JSON selectors (`variation_selector`, `keyboard_state_selector`, `shift_state_selector`).
- Two built-in terminal layout presets ready to select under **Settings > Secondary layouts**: **Functional keys (Terminal)** (adds `Ctrl` and quick `D-pad` access on the bottom row while preserving email/URL and language/emoji selectors) and **Number row (Terminal)** (maps Shift + `1`..`0` to `` ` ~ # $ | / - _ [ ] `` with terminal symbol popups).

### Fixed

- Hardened the `whisper.cpp` JNI bridge to convert UTF-8 transcription output to UTF-16 (`NewString`) instead of Modified UTF-8 (`NewStringUTF`), avoiding ART CheckJNI crashes on 4-byte UTF-8 sequences or malformed bytes while safely clearing JNI exceptions and suppressing non-error native logs.

## [5.0.0] - 2026-12-25 (5000)

### Added

- Built-in offline local voice typing powered by source-built `whisper.cpp` (`v1.9.6` / `ggml`, MIT) across all four Android ABIs, with runtime ARM64 FP16/DOTPROD acceleration, zero new external binary dependencies, and no `INTERNET` permission.
- Voice input settings (**Settings > Voice**) supporting three explicit modes: **Local voice recognition**, **System on-device speech** (with regional `ko-KR` language pack handling on Android 12+), and **External voice IME**.
- Four curated SHA-256-verified MIT Whisper quantized models (`Tiny Q5_1`, `Base Q5_1`, `Small Q5_1`, `Large v3 Turbo Q5_0`) plus free import of any compatible local `whisper.cpp` GGML (`.bin`) model from device storage.
- Opt-in microphone permission (`RECORD_AUDIO`, optional hardware feature), automatic language hint from the active keyboard subtype with an **Auto-detect spoken language** toggle, immediate cancellation during decoding, and privacy guards blocking voice input in password, OTP, no-personalized-learning, and Direct Boot locked fields.
- In-keyboard voice panel with live microphone level indicator, quick switcher across installed curated and custom models, and one-tap return to the keyboard.

## [4.0.8] - 2026-12-24 (4080)

### Added

- Unified **Long press** preferences under **Settings > Preferences** and per-language screens with **Numbers and symbols first**, **Language characters first**, **Custom**, and **Default** presets plus a live key preview across 91 languages and 131 layouts, localized in 14 languages. [#22](https://github.com/GPLaider/KeliBoard/issues/22)
- Fresh installs on Korean system locales start with Korean, English, and the language switch key; existing Korean users can opt in with one tap under **Settings > Languages & Layouts** without resetting existing choices.
- Indian Rupee (`₹`) added to generic and major currency popup lists. [HeliBorg/HeliBoard#2994](https://github.com/HeliBorg/HeliBoard/issues/2994)
- Clipboard suggestion strip now masks sensitive patterns (OTPs, Luhn-validated card numbers, JWTs, hex/PEM/SSH secrets, seed phrases, and secret keywords) and hides quick-pin for them while keeping history storage rules unchanged. [HeliBorg/HeliBoard#2491](https://github.com/HeliBorg/HeliBoard/pull/2491)

### Changed

- Enter long-press navigation shortcuts keep a consistent left-to-right order across 2-, 3-, and 4-key popups, and the spacebar clears its language label again when returning to a single language matching the system language. [HeliBorg/HeliBoard#2946](https://github.com/HeliBorg/HeliBoard/discussions/2946)
- Closing Numpad or D-pad after switching directly between the two returns to the base layout instead of bouncing between overlays. [HeliBorg/HeliBoard#2693](https://github.com/HeliBorg/HeliBoard/pull/2693)
- Expandable toolbar state is preserved when closing and reopening the keyboard. [HeliBorg/HeliBoard#2694](https://github.com/HeliBorg/HeliBoard/pull/2694)

### Fixed

- Picking a suggestion for a word starting with digits replaces the full word instead of duplicating the leading digits. [HeliBorg/HeliBoard#2636](https://github.com/HeliBorg/HeliBoard/pull/2636)
- Dutch (`nl`) auto-capitalization keeps sentence-start elided apostrophes (`'t`, `'s`, `'n`, `'k`, `'m`) lowercase and capitalizes the following word. [HeliBorg/HeliBoard#2988](https://github.com/HeliBorg/HeliBoard/issues/2988)
- Slashes (`/`) act as word boundaries in URL fields so path segments are not underlined as a single word. [HeliBorg/HeliBoard#2916](https://github.com/HeliBorg/HeliBoard/issues/2916)

## [4.0.7] - 2026-12-17 (4070)

### Added

- Select **Pure black (AMOLED)** for a black keyboard, space bar, toolbar, and Enter key. The existing Black theme keeps its gray keys. [#19](https://github.com/GPLaider/KeliBoard/issues/19)
- Apply one custom theme to both light and dark modes. Appearance marks the active theme, and the editor tells you when you are previewing a different one. [#20](https://github.com/GPLaider/KeliBoard/issues/20#issuecomment-7653791515)
- Turn on **Accented Shift icon** under Appearance to highlight active Shift and Caps Lock. [#16](https://github.com/GPLaider/KeliBoard/issues/16#issuecomment-7804669034)

### Changed

- Main colors, More colors, and All colors are now tabs. Adjust the toolbar, expand button, and Enter icon directly in Main colors. Search advanced colors by name or the original theme file ID. [#19](https://github.com/GPLaider/KeliBoard/issues/19#issuecomment-7622900472)
- Material uses a wider outlined Shift arrow that fills when active and adds a bar for Caps Lock. Existing icon choices are preserved.
- Preferences and individual language settings now explain how corner hints and long-press order work independently. [#20](https://github.com/GPLaider/KeliBoard/issues/20)

### Fixed

- When **Suggest emojis** is off, a space ends an inline emoji search. Multiword searches still work with emoji suggestions enabled. [#16](https://github.com/GPLaider/KeliBoard/issues/16#issuecomment-7804669034)
- With the default popup order on German (Germany) extended layouts, holding **u** types **7** when **ü** has its own key. The umlaut remains available in the popup. [HeliBorg/HeliBoard#2985](https://github.com/HeliBorg/HeliBoard/issues/2985)

## [4.0.6] - 2026-12-12 (4060)

### Added

- Delete swipe can now remove whole words, remove letters, or be turned off (Settings > Advanced > Delete swipe). Ported from HeliBoard.
- Emoji search also looks in your secondary keyboard languages, and the search button only appears when an emoji dictionary is installed for one of them. Ported from HeliBoard.
- Option to turn off hardware keyboard handling (Settings > Advanced). Ported from HeliBoard ([HeliBorg/HeliBoard#2251](https://github.com/HeliBorg/HeliBoard/pull/2251)).
- The Customize icons dialog lists customized icons first and adds a reset button for each one. Ported from HeliBoard.
- Norwegian Nynorsk translation.

### Changed

- New words are added to the learning history after a short delay. Correcting a word right after typing it now cancels the pending entry instead of deleting older learned data. Ported from HeliBoard.
- Multilingual typing picks the language to learn a word into more carefully, and names from your contacts or apps no longer shift language confidence. Ported from HeliBoard.
- Personal dictionary lookups handle script variants (for example `sr-Latn`), words saved for all languages, and regional system locales (for example `en_IE` words while using an `en_GB` keyboard). Ported from HeliBoard.
- Apps, contacts, and personal dictionaries pick up changes much faster. Ported from HeliBoard.
- The emoji and clipboard panels load only when you open them, which shortens keyboard startup. Ported from HeliBoard.
- The recent emoji row keeps more entries.
- The language list puts languages that match your system locales first. Ported from HeliBoard.
- The launcher and About screen now use the same K keycap artwork as the README. Android still applies your launcher’s shape and themed icon preferences.
- Download dictionaries from the [KeliBoard catalog](https://github.com/GPLaider/keliboard-dictionaries#dictionaries). KeliBoard hosts 227 files and links to 56 more on Codeberg. Downloads open in your browser, so the keyboard still needs no internet permission.
- After you choose a download in the language dialog, KeliBoard shows the filename to import and asks Android to open the Downloads folder.
- Translations for 36 languages updated from Weblate.

### Fixed

- Long presses now follow your popup key order independently of corner hints. On the Polish keyboard, holding **s** selects **ś** by default even when the hint shows **#** ([#20](https://github.com/GPLaider/KeliBoard/issues/20)).
- The dictionary picker accepts files even when Android does not recognize the .dict extension. KeliBoard validates the file before installation. Backup, background and gesture library pickers fall back to any file type when needed. Should help with [HeliBorg/HeliBoard#2519](https://github.com/HeliBorg/HeliBoard/issues/2519).
- Gesture typing with auto-capitalization no longer shows the same word twice in the suggestion strip.
- Emoji and clipboard panels show up correctly in toolbar-only and floating toolbar-only hardware keyboard modes.

Found and fixed while porting the changes above:

- Emoji and clipboard panels no longer slide under the 3-button navigation bar on Android 15 and 16.
- A dictionary that fails to build no longer retries in a tight loop.
- Personal dictionary edits are picked up even when personalized suggestions are turned off.
- Word-based delete swipe stays in step with your finger instead of drifting.
- Words saved for all languages in the personal dictionary are matched only where they belong.
- List settings without a default value no longer show a Default button that does nothing.
- The Customize icons dialog no longer crashes when the screen rotates.
- Lowercasing an empty word can no longer crash suggestion handling.

### Development

- Moved live link checks to a separate weekly audit. The Android 35 emulator now tests clipboard pinning and personal dictionary backup and restore alongside typing and settings.
- Releases use reviewed translations from this repository. Automated checks validate Android strings and store listings.
- Scheduled workflows propose dictionary updates and HeliBoard changes for review in draft pull requests.
- Fixed the CI emulator smoke test picking a suggestion chip instead of the language row on API 35.
- Added a security policy, Dependabot, dependency review, and OpenSSF Scorecard.

## [4.0.5] - 2026-12-10 (4050)

### Added

- Clipboard pinning mode with separate Pinned and Recent sections and a quick-pin button on the suggestion strip.
- Key corner radius slider (0 to 14 dp) and Material outlined, filled, and locked Shift icons ([GPLaider/KeliBoard#16](https://github.com/GPLaider/KeliBoard/issues/16)).

### Changed

- Clips marked `EXTRA_IS_SENSITIVE` or copied while a password field is focused are no longer saved to clipboard history.
- Android cloud backup is turned off (`android:allowBackup="false"`). Manual backups leave clipboard history and learned words unchecked by default and warn that the archive is not encrypted.

### Fixed HeliBoard issues

After auditing all 343 open bug reports on HeliBoard, these 62 reproduced in KeliBoard and are now fixed.

Crashes

- Crash loop at startup before the first unlock ([#2975](https://github.com/HeliBorg/HeliBoard/issues/2975))
- Crash on fresh install ([#1521](https://github.com/HeliBorg/HeliBoard/issues/1521))
- `RichInputMethodManager is used before initialization` ([#1499](https://github.com/HeliBorg/HeliBoard/issues/1499))
- Crash when moving the cursor inside a Korean word and typing ([#2037](https://github.com/HeliBorg/HeliBoard/issues/2037))
- Crash when an external keyboard is connected ([#1158](https://github.com/HeliBorg/HeliBoard/issues/1158))

Cursor, selection, and delete

- Characters not inserted at the cursor with phonetic or compositional layouts such as Bangla Khipro ([#2245](https://github.com/HeliBorg/HeliBoard/issues/2245))
- Backspace not working in Anytype ([#1806](https://github.com/HeliBorg/HeliBoard/issues/1806)), Notion empty rows ([#1282](https://github.com/HeliBorg/HeliBoard/issues/1282)), and web OTP boxes ([#2010](https://github.com/HeliBorg/HeliBoard/issues/2010))
- Backspace not deleting highlighted text ([#907](https://github.com/HeliBorg/HeliBoard/issues/907))
- Select All toolbar key sometimes doing nothing ([#2297](https://github.com/HeliBorg/HeliBoard/issues/2297))
- Inaccurate gestures deleting chunks of text when delete swipe is on ([#1971](https://github.com/HeliBorg/HeliBoard/issues/1971))
- Spacebar repeating the last word instead of adding a space ([#2635](https://github.com/HeliBorg/HeliBoard/issues/2635))

Typing, Shift, and capitalization

- Repeated letters ([#2948](https://github.com/HeliBorg/HeliBoard/issues/2948)) and a duplicated first character in some text boxes ([#662](https://github.com/HeliBorg/HeliBoard/issues/662))
- Shift key not working properly ([#2420](https://github.com/HeliBorg/HeliBoard/issues/2420))
- First character typed in lowercase right after sending a message ([#994](https://github.com/HeliBorg/HeliBoard/issues/994))
- Words capitalized at random in the middle of sentences ([#1739](https://github.com/HeliBorg/HeliBoard/issues/1739))
- Shift characters shown from the wrong language ([#2838](https://github.com/HeliBorg/HeliBoard/issues/2838))

Autocorrect and suggestions

- Lowercase "i.e." hard to type ([#1059](https://github.com/HeliBorg/HeliBoard/issues/1059))
- Autocorrect not working in browser address bars ([#1623](https://github.com/HeliBorg/HeliBoard/issues/1623))
- Weak German word prediction ([#2510](https://github.com/HeliBorg/HeliBoard/issues/2510))
- Spell checker problems ([#55](https://github.com/HeliBorg/HeliBoard/issues/55))
- Abbreviations favored over corrections ([#2963](https://github.com/HeliBorg/HeliBoard/issues/2963))
- "to" corrected to "two" when typing in more than one language ([#2475](https://github.com/HeliBorg/HeliBoard/issues/2475))

Personal dictionary and learning

- Words saved with the first letter capitalized ([#1113](https://github.com/HeliBorg/HeliBoard/issues/1113))
- Words in the personal dictionary still being corrected ([#2495](https://github.com/HeliBorg/HeliBoard/issues/2495), [#2404](https://github.com/HeliBorg/HeliBoard/issues/2404))
- Adding a word to the personal dictionary removing it from the input field ([#1823](https://github.com/HeliBorg/HeliBoard/issues/1823))
- Problems with when words get added to the personal dictionary ([#427](https://github.com/HeliBorg/HeliBoard/issues/427))
- Shortcuts with line breaks producing unknown characters ([#2407](https://github.com/HeliBorg/HeliBoard/issues/2407))
- Words starting with a number not suggested ([#1638](https://github.com/HeliBorg/HeliBoard/issues/1638))
- Added words landing in a new system dictionary instead of the KeliBoard one ([#2434](https://github.com/HeliBorg/HeliBoard/issues/2434))

Multilingual and Korean input

- Korean letters not combining when the keyboard first opens ([#2004](https://github.com/HeliBorg/HeliBoard/issues/2004)) and other Korean input issues ([#214](https://github.com/HeliBorg/HeliBoard/issues/214))
- Wrong predictions with the Turkish layout ([#2762](https://github.com/HeliBorg/HeliBoard/issues/2762))
- Capital İ missing when Turkish is a secondary language ([#1330](https://github.com/HeliBorg/HeliBoard/issues/1330))

Clipboard and Enter key

- Toolbar copy, cut, and paste joining the end of one line with the next ([#2296](https://github.com/HeliBorg/HeliBoard/issues/2296))
- Paste not always using the latest copied text ([#1293](https://github.com/HeliBorg/HeliBoard/issues/1293), [#2944](https://github.com/HeliBorg/HeliBoard/issues/2944))
- Clipboard items crossing between personal and private spaces ([#2527](https://github.com/HeliBorg/HeliBoard/issues/2527))
- Clipboard items too tedious to remove ([#2903](https://github.com/HeliBorg/HeliBoard/issues/2903))
- First Enter in the Brave search field inserting a newline ([#2497](https://github.com/HeliBorg/HeliBoard/issues/2497)) and Enter not working ([#1415](https://github.com/HeliBorg/HeliBoard/issues/1415))

Gesture typing and toolbar

- Gesture typing failing when starting from the screen edge ([#2174](https://github.com/HeliBorg/HeliBoard/issues/2174))
- Glide suggestion stuck above the keys ([#539](https://github.com/HeliBorg/HeliBoard/issues/539))
- Glide library needing a reload after every reboot ([#2828](https://github.com/HeliBorg/HeliBoard/issues/2828))
- Toolbar moving on a right swipe ([#957](https://github.com/HeliBorg/HeliBoard/issues/957))
- No feedback from an incognito key added to a layout ([#2277](https://github.com/HeliBorg/HeliBoard/issues/2277))
- Suggestion strip squeezed by many pinned toolbar keys ([#784](https://github.com/HeliBorg/HeliBoard/issues/784))

Hardware keyboard

- Empty keyboard shown when a physical keyboard is attached ([#464](https://github.com/HeliBorg/HeliBoard/issues/464))

Appearance, autofill, voice, and settings

- `labelFlags` ignored by secondary layouts ([#2535](https://github.com/HeliBorg/HeliBoard/issues/2535))
- Single-letter popups too small on tablets ([#1077](https://github.com/HeliBorg/HeliBoard/issues/1077))
- Keyboard theme not following wallpaper changes ([#594](https://github.com/HeliBorg/HeliBoard/issues/594))
- Language switcher closing instantly in Chromium and WebView apps ([#2869](https://github.com/HeliBorg/HeliBoard/issues/2869))
- Emoji grid in split landscape mode ([#2678](https://github.com/HeliBorg/HeliBoard/issues/2678))
- White inline password manager suggestions ([#2246](https://github.com/HeliBorg/HeliBoard/issues/2246)) and Bitwarden inline autofill ([#1471](https://github.com/HeliBorg/HeliBoard/issues/1471))
- Voice input toolbar key not showing up ([#2206](https://github.com/HeliBorg/HeliBoard/issues/2206))
- Search key not searching ([#2417](https://github.com/HeliBorg/HeliBoard/issues/2417))
- Broken colors in the full color list after renaming a theme ([#2439](https://github.com/HeliBorg/HeliBoard/issues/2439))
- Settings not opening when the launcher icon is hidden ([#1821](https://github.com/HeliBorg/HeliBoard/issues/1821))

Partly addressed

- Ctrl+. opens emoji from a physical keyboard. Win+. is reserved by Android and cannot be handled by a keyboard app ([#2879](https://github.com/HeliBorg/HeliBoard/issues/2879)).

## [4.0.4] - 2026-12-06 (4040)

- New KeliBoard app icon.
- Fixed floating keyboard dragging, resizing, and docking, and spacebar swipes in right-to-left layouts.
- Fixed live autocorrect toggling, correction and shortcut expansion for words starting with a digit, and personal dictionary learning.
- Improved regional dictionary support, spell checking, Arabic and Persian punctuation spacing, and inline emoji search.
- Fixed popup touch targets, toolbar restoration after unlock, clipboard toolbar scroll position, navigation bar tint, and keypress vibration.

## [4.0.3] - 2026-12-06 (4030)

- Fixed auto-capitalization after symbols and Enter, Shift with backward selection, Unicode popups, emoji search background and recents, and popup contrast.
- Added recent emoji delete and clear, regional indicator flags, Arabic diacritic labels, an Azerbaijani layout, and Pinyin tones.
- Added support for one secondary dictionary, long shortcuts, and safe personal dictionary backup and restore.
- Added toolbar, clipboard, gap and padding, numpad, comma popup, and Ctrl+. emoji options, plus live autocorrect icons.

## [4.0.2] - 2026-11-14 (4020)

- New signing key. Installs of 4.0.1 and earlier cannot update in place. See [docs/release-signing.md](docs/release-signing.md).
- Fixed cursor and selection, Shift and Caps Lock, emoji and emoticon rendering, key previews, UK PC symbols, toolbar timing and scaling, dictionary languages, spell checking, and the German store listing.
- Added on-device keyboard input and settings smoke tests.

## [4.0.1] - 2026-09-13 (4019)

- Fixed recent input, toolbar, paste, and emoji display issues.
- Added options to hide the D-pad key and to adjust the numpad label size.

## [4.0.0] - 2026-09-07 (4018)

- First stable KeliBoard release, based on Korean Preview 11.
- Corrected the app name in localized store descriptions.

Earlier Korean preview builds are listed on the [releases page](https://github.com/GPLaider/KeliBoard/releases).

[Unreleased]: https://github.com/GPLaider/KeliBoard/compare/v5.1.0...main
[5.1.0]: https://github.com/GPLaider/KeliBoard/compare/v5.0.0...v5.1.0
[5.0.0]: https://github.com/GPLaider/KeliBoard/compare/v4.0.8...v5.0.0
[4.0.8]: https://github.com/GPLaider/KeliBoard/compare/v4.0.7...v4.0.8
[4.0.7]: https://github.com/GPLaider/KeliBoard/compare/v4.0.6...v4.0.7
[4.0.6]: https://github.com/GPLaider/KeliBoard/compare/v4.0.5...v4.0.6
[4.0.5]: https://github.com/GPLaider/KeliBoard/compare/v4.0.4...v4.0.5
[4.0.4]: https://github.com/GPLaider/KeliBoard/compare/v4.0.3...v4.0.4
[4.0.3]: https://github.com/GPLaider/KeliBoard/compare/v4.0.2...v4.0.3
[4.0.2]: https://github.com/GPLaider/KeliBoard/compare/v4.0.1...v4.0.2
[4.0.1]: https://github.com/GPLaider/KeliBoard/compare/v4.0.0...v4.0.1
[4.0.0]: https://github.com/GPLaider/KeliBoard/releases/tag/v4.0.0
