# IME smoke validation

## KeliBoard 4.0.7 (4070) candidate — 2026-12-17

Both Android 16 phones on 9950 passed the same 10 tests each. The A063 used Korean settings and the A142 used English. Both ran the isolated arm64 smoke build with SHA-256 `06eb975b9ed29068881ab7255d1cf938ceb9688ea1f80644ea6edb2c1f76b2f4`. The production app was untouched.

| Checks per phone | Result |
| --- | --- |
| Three appearance and settings tests | Pure black rendered black keys, space bar, Enter background and toolbar. Main colors produced a black keyboard with red text and Enter icon. The editor warned about an inactive theme. One theme worked across dark → light → dark. The long-press explanations appeared in Preferences and the Polish layout. |
| Six input and appearance regressions | Inline-only emoji search ended at Space. Multiword search, smileys, accented Shift and Caps Lock, advanced color search, and held Delete in Compose passed. Holding a key without sliding produced Polish ś, Czech š, German ß, German QWERTZ+ 7, English # and Korean ㅃ. |
| One standard smoke test | Actual key taps produced `qwe`. Settings opened and the Russian/Bulgarian secondary language choices persisted. |

The day/night test changed only the smoke package’s mode. Both phones returned to their original input methods. All six runs removed their temporary packages and reported no cleanup or diagnostic errors.

## P2 final wave: UI, theme, popups, autofill, voice, picker, and app compatibility — 2026-12-10 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261206` (base `8d04114d`).
Evidence on 9950: `build/p2-wave-20261210-v3/a063/` and `build/p2-wave-20261210-v3/a142/` (smoke APK SHA-256: `3086b97fe833d0ff68c6c04352e2e0671c346c1b2aa754976c14fa6d0fc04db8`).
Full code-level audit of all remaining **90** open HeliBoard P2 bugs across UI/Theme/Toolbar/Popups/Window Layout (33), Emoji/Voice/Autofill/Switcher/System (29), and App Compat/InputType/Correction/Misc (28) confirmed **18** already fixed on base, **60** external/app/OS/feature-request/duplicate/no-repro, and **12** reproducible bugs in KeliBoard, all fixed below — completing **343 / 343** open HeliBoard `bug` triage with **0** remaining reproducible P0, P1, or P2 bugs:

| Scope | Upstream issues | Verified behavior |
| --- | --- | --- |
| Secondary layout explicit hint `labelFlags` | #2535 | `KeyboardParser` no longer forces `Key.LABEL_FLAGS_DISABLE_HINT_LABEL` over keys in `SYMBOLS`, `MORE_SYMBOLS`, or in-symbols `NUMBER_ROW` that explicitly declare `LABEL_FLAGS_HAS_HINT_LABEL` or `LABEL_FLAGS_HAS_SHIFTED_LETTER_HINT`, while keeping default symbol keys hintless. |
| Tablet single-letter popup key sizing | #1077 | `PopupKeysKeyboard.Builder` computes `defaultKeyWidth` via `getMaxKeyWidth(...)` for single-key popups with preview enabled, taking `min(max(keyPreviewVisibleWidth, defaultKeyWidth), parentWidth)` and `max(keyPreviewVisibleHeight + mVerticalGap, keyboard.mMostCommonKeyHeight)` so tablet 1-letter popups never shrink below regular popup keys while preserving larger Holo preview bubbles. |
| Wallpaper / Material You / User-Defined auto theme refresh | #594 | `KeyboardSwitcher` tracks `mCurrentColors` baked into `mCurrentInputView` so `loadSettings()` running before `updateKeyboardTheme()` no longer masks `haveColorsChanged(context)`; `DefaultColors` and `AllColors` support a dynamic change detector installed by `KeyboardTheme` for API 29+ user-defined themes using auto system accent/background colors. |
| Non-focusable language switcher picker | #2869 | `createInputMethodPickerDialog` clears `FLAG_ALT_FOCUSABLE_IM`, sets `FLAG_NOT_FOCUSABLE \| FLAG_WATCH_OUTSIDE_TOUCH`, and enables `setCanceledOnTouchOutside(true)` so Chromium/WebView apps (Brave, Obsidian, etc.) do not drop window focus and hide the IME; `LatinIME` null-guards `windowToken`, clears `mOptionsDialog` on dismiss, and handles `KEYCODE_BACK` dismissal cleanly. |
| Split-landscape emoji grid ratio & `/ by zero` guard | #2678 | `DynamicGridKeyboard` normalizes `spacerWidth` by `s / (1 + s)` to match `KeyboardBuilder.addSplit()`, guards `mHorizontalStep`/`mColumnsNum`/`determineWidthScale`, and clamps `setSpacerColumns` to preserve at least 1 emoji column per side even at `600%` split spacer scale. |
| Cross-profile inline autofill dark-mode contrast | #2246 | `LatinIME.onCreateInlineSuggestionsRequest` detects cross-profile clients via `ClipboardHistoryManager.isCrossProfileClient(...)` (Samsung Secure Folder / Work Profile), and `InlineAutofillUtils` uses direct `ViewStyle.Builder.setBackgroundColor(chipBgColor)` (with dp padding/margins) instead of package-scoped `Icon.createWithResource(...)` so dark-theme chips stay readable instead of white-on-white. |
| Voice input shortcut IME detection & async refresh | #2206 | `RichInputMethodManager` retains shortcut/voice IMEs with empty or null subtype lists (`Shortcut.subtype: InputMethodSubtype?`), marks `shortcuts` `@Volatile`, updates `LanguageOnSpacebarUtils` synchronously, captures pre-API-28 window tokens on the caller thread, and notifies `LatinIME.onShortcutImeAvailabilityChanged` to refresh settings, `SuggestionStripView.updateVoiceKey()`, and `MainKeyboardView.updateShortcutKey()`. |
| Inline autofill visibility on password fields & lifecycle race | #1471 | `SuggestionStripView.setExternalSuggestionView(..., addCloseButton = true)` uses a `weight=1f` wrapper (removing zero-width `doOnNextLayout`) and always hides the toolbar even on password/`NO_SUGGESTIONS` fields where `mAutoHideToolbar` is false; `LatinIME` queues pre-`onStartInputViewInternal` `InlineSuggestionsResponse`s, cancels both resume/update suggestion messages, consumes after `setNeutralSuggestionStrip()`, and clears pending responses on field change/hide/close. |
| Multilingual exact-match autocorrect & `Locale` equality | #2475 | `DictionaryFacilitatorImpl` inserts `currentlyPreferredDictionaryGroup` results into `SuggestionResults` first, `Suggest` prefers an active-locale high-score exact match before falling back across locales, and `Suggest.shouldBeAutoCorrected` fixes `!==` to `!=` for `Locale` equality. |
| Custom `actionLabel` with `actionId == 0` fallback | #2417 | `InputTypeUtils.getImeOptionsActionIdFromEditorInfo` requires `!TextUtils.isEmpty(editorInfo.actionLabel)` for `IME_ACTION_CUSTOM_LABEL`, and `InputLogic` falls back to `adjustImeOptions(imeOptions) & IME_MASK_ACTION` when `actionId == IME_ACTION_UNSPECIFIED` while preserving explicit custom `actionId`s. |
| Random mid-sentence capitalization suppression | #1739 | `DictionaryFacilitatorImpl` lowercases BOS `CAPITALIZE_ALL` words instead of `decapitalize` (`THE` → `the`, not `tHE`) and checks lowercase main-dict frequency across all active `dictionaryGroups`; `Suggest.shouldBeAutoCorrected` prevents non-main/non-user dictionaries (user history, contacts, apps) from randomly capitalizing valid lowercase `TYPE_MAIN` words mid-sentence while preserving whitelisted `"I"` and main-dict German nouns. |
| Async auto-shift key release upgrade | #994 | `PointerTracker.onUpEventInternal` upgrades a released lowercase letter key to its matching locale-aware title-case key at `(mKeyX, mKeyY)` strictly when `mKeyboardLayoutHasBeenChanged` transitioned into `ALPHABET_AUTOMATIC_SHIFTED`, without disturbing manual Shift rollovers (`#1281`) or long-press numpad (`#1268`). |

Previously verified already-fixed issues audited in this 90-issue P2 sweep (18): `#2911`, `#2782`, `#2680`, `#2637`, `#2555`, `#2220`, `#1298`, `#812`, `#2906`, `#2446`, `#1435`, `#22`, `#2408`, `#1864`, `#1559`, `#1082`, `#426`, `#135`.

### Verification

- `:app:testRunTestsUnitTest` passed **506 / 506** (up from **494 / 494**: +12 `P2UiAndUsabilityTest` covering every P2 root cause above), zero failures, errors, or skips.
- `:app:lintVitalRelease`, `:app:assembleSmoke`, `:tools:ime-smoke:assembleDebug`, and `:tools:ime-smoke:assembleDebugAndroidTest` passed cleanly.
- Physical Android 16 regression runs including new 33rd test `p2UsabilityWaveCustomSearchLabelPickerAndSplitEmojiWork` (zero `cleanup_errors` and `diagnostic_errors`; screenshots `45-p2-picker-and-search.png` and `46-p2-split-emoji-grid.png` visually verified):

| Physical Android 16 device | `ImeRegressionTest` | Result |
| --- | --- | --- |
| Nothing A063 `b49e1c7e` (ko) | **33 / 33 PASS** (`p2-wave-20261210-v3/a063/result.json`) | Clean restore |
| Nothing A142 `000501423003390` (en) | **33 / 33 PASS** (`p2-wave-20261210-v3/a142/result.json`) | Clean restore |

## Security hardening (K-01..K-04), KeliBoard #16 customization, and contribution docs — 2026-12-09 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261206` (base `fd1cc73c`).
Evidence on 9950: `build/security-issue16-20261209/final-reg-b49e1c7e/` and `build/security-issue16-20261209/final-reg-000501423003390/` (smoke APK SHA-256: `5fe4f2e84f0a33477f5a7464621b2f2a70d10a750705285e15b7205ef8a93825`).

| Scope | Reference | Verified behavior |
| --- | --- | --- |
| Sensitive clipboard history exclusion | K-01 | `ClipboardHistoryManager` excludes `ClipDescription.EXTRA_IS_SENSITIVE` clips (text and URI/image) across `onCreate`, `onPrimaryClipChanged`, and `syncPrimaryClipIfNeeded`, excludes clips copied while an active password field is shown (with non-reversible SHA-256 suppression for timestamp-less fallback), and fixes the API 24+ password-field masking short-circuit while preserving masked 1-tap suggestion paste (`****`) with quick-pin hidden. |
| Default-branch CI & SHA-pinned actions | K-02, K-03 | `build-test-auto.yml` runs automatically on `push` to `main` with path filters and concurrency control; all 3 GitHub Actions workflows enforce top-level `permissions: contents: read` and pin all 22 external `uses:` steps to verified 40-char commit SHAs. |
| Backup privacy hardening | K-04 | `AndroidManifest.xml` sets `android:allowBackup="false"` with explicit `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` excluding databases, files, and preferences from cloud backup and device-to-device transfer; manual ZIP backup (`BackupRestorePreference.kt`) warns that archives are unencrypted and makes clipboard history and learned words/typing history opt-in (`false` by default) while preserving backward-compatible restore. |
| Opt-in key corner radius & Material outlined Shift icons | KeliBoard #16 | Added `Settings.PREF_KEY_CORNER_RADIUS` (`0..14 dp` slider under Appearance when key borders are enabled on non-Holo styles, default preserving `Material 5dp` / `Rounded 10dp` and `Rounded` pill functional keys) and opt-in Material outlined/filled/locked Shift icons (`sym_keyboard_shift_outline`, `sym_keyboard_shifted_outline`, `sym_keyboard_shift_lock_outline`) in `CustomizeIconsDialog` with immediate theme reload; fixed `SliderPreference` integer `roundToInt()`. |
| Contribution & AI philosophy docs | `CONTRIBUTING.md`, `AI_USAGE.md` | Updated both files with the maintainer's welcoming contribution and AI/tooling responsibility philosophy. |

### Verification

- `:app:testRunTestsUnitTest` passed **494 / 494** (up from **487 / 487**: +3 `AppearanceAndFeedbackTest`, +1 `ClipboardPinningTest`, +3 `BackupArchiveRestoreTest`, plus `KoreanSettingsTranslationTest`), zero failures, errors, or skips.
- `:app:lintVitalRelease`, `:app:assembleSmoke`, `:tools:ime-smoke:assembleDebug`, and `:tools:ime-smoke:assembleDebugAndroidTest` passed cleanly; Ruby YAML check confirmed all 3 workflows valid and 22/22 actions SHA-pinned.
- Physical Android 16 regression runs including new tests `keyCornerRadiusAndOutlinedShiftIconsRenderCleanly` and `sensitiveClipboardExcludedFromHistoryOnDevice` (zero `cleanup_errors` and `diagnostic_errors`, screenshots `42-corner-8dp-shift-outline.png`, `43-corner-8dp-shift-filled.png`, `44-corner-8dp-shift-locked.png` visually verified):

| Physical Android 16 device | `ImeRegressionTest` | Result |
| --- | --- | --- |
| Nothing A063 `b49e1c7e` (ko) | **32 / 32 PASS** (`final-reg-b49e1c7e/result.json`) | Clean restore |
| Nothing A142 `000501423003390` (en) | **32 / 32 PASS** (`final-reg-000501423003390/result.json`) | Clean restore |

## P1 final wave: dictionary, multilingual, clipboard, gesture, and hardware keyboard — 2026-12-09 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261206` (base `18548871`).
Evidence on 9950: `build/p1-final-20261209/final-reg-b49e1c7e/` and `build/p1-final-20261209/final-reg-000501423003390/` (smoke APK SHA-256: `39db034932c77a3c9d8adad4a67014fd88f01f9e8abaa538ce4e35c83c7524ef`).
Full code-level audit of all remaining **71** open HeliBoard P1 bugs across Dictionary/Personal Dict/Blacklist (25), Multilingual/Script/Layout (18), Clipboard/Paste/Enter/Repeat (12), Gesture/Glide (10), and Hardware Keyboard (6) confirmed **16** already fixed on base, **27** external/app/OS/duplicate/no-repro, and **28** reproducible bugs in KeliBoard (25 distinct root causes), all fixed below — bringing reproducible P0 and P1 remaining bugs to **0**:

| Scope | Upstream issues | Verified behavior |
| --- | --- | --- |
| Personal dictionary autocorrect override | #2495, #2404 | `DictionaryFacilitator.isPersonalDictionaryWord` checks `TYPE_USER` directly (including lowercase for capitalized words), and `Suggest.shouldBeAutoCorrected` suppresses main-dictionary overrides while keeping explicit `TYPE_USER` shortcut expansions intact. |
| Stale editor composing underline | #1823 | `InputLogic.onUpdateSelection` detects stale editor composing spans when `!mWordComposer.isComposingWord()` (both on belated exact matches and cursor moves) and finishes composition cleanly. |
| Personal dictionary reload race | #427 | `ExpandableBinaryDictionary.mNeedsToRecreate` is now `AtomicBoolean`, consumed before `createNewDictionaryLocked()` with re-trigger in `finally` if dirtied mid-reload; `UserBinaryDictionary`'s `ContentObserver` immediately invokes `reloadDictionaryIfRequired()`. |
| Multiline personal shortcuts | #2407 | `UserBinaryDictionary.requiresJavaShortcutTarget` routes `\n`/`\r` targets into Java `mLongShortcutTargets` (avoiding native trie/external lib `U+FFFD` corruption); `PersonalDictionaryScreen` permits multiline input (`maxLines = 4`). |
| Numeric-only personal shortcuts | #1638 | `UserBinaryDictionary` indexes digit-starting entries/shortcuts (`hasDigitPrefix`), `InputLogic` composes digits in `TYPE_CLASS_TEXT` fields only when a personal-dictionary digit prefix exists without arming autospace on decimals (`12.5`), and `Suggest` requires `typed.size > 1` for single-digit letter substitution. |
| System IME settings activity entry | #1821 | `res/xml/method.xml` and `res/xml/method_dummy.xml` point `android:settingsActivity` to `helium314.keyboard.settings.SettingsActivity2` so system keyboard settings open reliably even when launcher icon is hidden. |
| Unenabled-locale personal dictionaries | #2434 | `PersonalDictionariesScreen.getSortedDictionaryLocales(context)` queries `UserDictionary.Words.LOCALE` so entries stored under non-enabled subtypes remain visible and editable. |
| Fast typing / Hangul popup startup race | #2004 | `LatinIME.UIHandler.flushPendingSwitchLanguage()` applies pending subtype switches synchronously after `refreshSubtypeCaches()` before `startInput()`; `InputLogic` cancels delayed resume/reset tasks on input, skips sanity checks for active combiners, and recovers unknown initial cursor selection when active composing span is confirmed. |
| Archaic Hangul Jamo & constants | #214 | `HangulCombiner` converts codepoints via `StringUtils.newSingleCodePointString`, deletes full codepoints on backspace, and fixes `Medial.modern` (`0x1161` vs decimal `1161`) and `Vowel.ordinal` (`0x314f` vs `0x314f1`). |
| Turkish / Azerbaijani dotted/dotless I | #2762 | `ProximityInfo.normalizeKeyCodeForProximity` normalizes shifted `I` → `ı` (`U+0131`) and `İ` → `i` (`U+0069`) for `tr`/`az` locales, and native `char_utils.cpp` fixes `BASE_CHARS[0x0131]` from `0x0049` to `0x0069`. |
| Shifted `I` popup missing `İ` | #1330 | `PopupKeysUtils.createPopupKeysArray` adds `İ` for shifted `i` when language popups contain `ı` on non-Turkish keyboards. |
| Incognito key & toolbar indicator | #2277 | `MainKeyboardView.setKeyboard` syncs `KeyCode.TOGGLE_INCOGNITO_MODE` lock state; `SuggestionStripView` shows `incognitoIcon` on `toolbarExpandKey` in `EXPANDABLE` mode while keeping `SUGGESTION_STRIP` mode hidden. |
| Dropped composing / stalled cursor duplication | #2948, #662 | `RichInputConnection.isBelatedExpectedUpdate` rejects dropped composing spans past composing start and stalled `old == new != expected` updates; failed `setComposingText` sanity checks finish composition & reload cache; `InputLogic.setSuggestedWords` batches underline updates and checks composing length. |
| Missed background clipboard sync | #2944 | `ClipboardHistoryManager.syncPrimaryClipIfNeeded()` reconciles primary clips on IME open/window show/clipboard prepare using `ClipDescription.timestamp` to preserve `#2697` Binder IPC savings, lazily initializes `ClipboardDao`, accepts non-text-MIME `.text` clips, and prevents resurrecting deleted/cleared clips. |
| Cross-profile clipboard isolation | #2527 | `ClipboardHistoryManager` enforces `isCrossProfileClient()` across `onPrimaryClipChanged`, `fetchPrimaryClip`, `syncPrimaryClipIfNeeded`, `getPrimaryClipIfText`, `getRecentClipboardSuggestion`, and all history readers so Personal/Private/Work spaces never leak clips. |
| Enter action & terminal Enter key | #2497, #1415 | `InputLogic.performEditorAction` finishes active composition and flushes/restores open batch edits around `mConnection.performEditorAction(actionId)`; `handleSeparatorEvent` sends `KeyEvent.KEYCODE_ENTER` in `TYPE_NULL` terminal fields. |
| Direct Boot glide library reload after reboot | #2828 | `JniUtils` never deletes `userSuppliedLibrary` while user/app is locked and exposes `shouldRestartForUserGestureLib(context)`; `App.kt`, `LatinIME.onCreate`, and `SystemBroadcastReceiver` restart the IME process cleanly once unlocked when a valid user gesture library is awaiting load. |
| Screen-edge side-padding touch / glide start | #2174 | `KeyDetector` clamps horizontal touches inside left/right side-padding zones onto the nearest edge key without altering `Key.getHitBox()` or `ProximityInfo`. |
| Stuck floating gesture preview | #539 | `PointerTrackerQueue.clear()` and `PointerTracker.cancelAllPointerTrackers()` clear stale trackers and `sInGesture`; `MainKeyboardView.showGestureFloatingPreviewText` ignores late non-dismiss updates when `!PointerTracker.isInGesture()`, cancels pending dismiss timers on updates, and dismisses on `onHideWindow()`. |
| Hardware keyboard phantom window / empty view | #464 | `LatinIME.onStartInputViewInternal` reloads when `mainKeyboardView.getKeyboard() == null`, `onShowInputRequested` only forces showing when `readShowToolbarOnly()` is enabled, and `onComputeInsets` reports an empty `touchableRegion` when suppressed with no visible strip or keyboard. |
| Clipboard card swipe-to-delete UX | #2903 | `ClipboardHistoryRecyclerView` supports bidirectional `LEFT \| RIGHT` swipe, lowers escape velocity (`0.6x`), and scales swipe threshold inversely by `StaggeredGridLayoutManager.spanCount`. |
| Custom color theme rename/delete glitch | #2439 | `KeyboardTheme.renameUserColors` updates `SettingsActivity.forceTheme` before editing prefs and writes destination keys before deleting source keys; `ColorThemePickerDialog` clears `forceTheme` on delete; `SettingsActivity.setForceTheme(null, null)` works even when paused. |
| Multiline paste in rich editors / WebViews | #2296 | `InputLogic.paste` delegates multiline clips in non-`TYPE_NULL` editors to `InputConnection.performContextMenuAction(android.R.id.paste)` with transparent fallback to `commitText`. |
| Stale clipboard chip & URL-span strip clear | #1293 | `ClipboardHistoryManager.onInputViewHidden()` and background `onPrimaryClipChanged()` clear `clipboardSuggestionView`; `InputLogic.restartSuggestionsOnWordTouchedByCursor` calls `setNeutralSuggestionStrip()` on URL spans. |
| Toolbar overscroll & shared `LayoutParams` | #957 | `suggestions_strip.xml` sets `overScrollMode="never"` on `toolbar_container` and removes `suggestionWordStyle` from `toolbar`/`pinned_keys` containers; `SuggestionStripView` allocates distinct `LayoutParams` per toolbar button. |

Previously verified already-fixed issues audited in this 71-issue final P1 sweep (16): `#2918`, `#2436`, `#1485`, `#2716`, `#2572`, `#2542`, `#2262`, `#1949`, `#1388`, `#2663`, `#2496`, `#48`, `#2766`, `#2565`, `#1966`, `#1852`.

### Verification

- `:app:testRunTestsUnitTest` passed **487 / 487** (up from **462 / 462**: +25 `P1RemainingWaveTest` covering every root cause above), zero failures, errors, or skips.
- `:app:lintVitalRelease`, 4-ABI NDK rebuild (`char_utils.cpp`), `:app:assembleSmoke`, `:tools:ime-smoke:assembleDebug`, and `:tools:ime-smoke:assembleDebugAndroidTest` passed cleanly.
- Physical Android 16 regression runs including new 30th test `p1FinalWaveEnterActionMultilinePasteAndIncognitoExpandKeyWork` (zero `cleanup_errors` and `diagnostic_errors`, screenshot `41-p1-final-wave-verified.png` visually verified):

| Physical Android 16 device | `ImeRegressionTest` | Result |
| --- | --- | --- |
| Nothing A063 `b49e1c7e` (ko) | **30 / 30 PASS** (`final-reg-b49e1c7e/result.json`) | Clean restore |
| Nothing A142 `000501423003390` (en) | **30 / 30 PASS** (`final-reg-000501423003390/result.json`) | Clean restore |

## P1 cursor, selection, delete, autocorrect, suggestions, and shift wave — 2026-12-09 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261206` (base `178cf6df`).
Evidence on 9950: `build/p1-verify-20261209/final-reg-b49e1c7e/` and `build/p1-verify-20261209/final-reg-000501423003390/` (smoke APK SHA-256: `0fe2a0e04f6c55daca90977445cc7d3b8a13dd9097e8487034c49eb4dfb25b1f`).
Full code-level audit of all **82** open HeliBoard bugs across Cursor/Selection/Delete (34), Autocorrect/Suggestions/Spellcheck (27), and Shift/Caps/Autospace/Punctuation (21) confirmed **27** already fixed on base, **38** external/app/OS/duplicate/no-repro, and **17** reproducible bugs in KeliBoard (15 distinct root causes), all fixed below:

| Scope | Upstream issues | Verified behavior |
| --- | --- | --- |
| Combiner cursor/delete safety | #2245 | `InputLogic.restartSuggestions`, `onCodeInput`, and leading-digit pull-in now guard all active combiners (`!TextUtils.isEmpty(getCombiningSpec())`), preventing Bengali Khipro from resuming committed text or deleting after the cursor. |
| Empty block / OTP backspace | #1806, #1282, #2010 | When no text precedes the cursor (after reloading past the 1024-char cache if `mExpectedSelStart > 0`), `handleBackspaceEvent` unconditionally dispatches `KEYCODE_DEL` instead of only on `TYPE_TEXT_VARIATION_WEB_EDIT_TEXT`. |
| Selection sync on stale `EditorInfo` & Select Word | #907 | `RichInputConnection.tryFixIncorrectCursorPosition` recovers exact selection bounds from `textBeforeCursor` + `selectedText` even when `initialSel` is stale or collapsed; `selectWord` refreshes `mIC` and uses `this.setSelection(...)` so immediate Backspace/Shift acts on the selected word. |
| Select All reliability & Ctrl+A fallback | #2297 | `RichInputConnection.selectAll` checks `mIC.getTextBeforeCursor(1, 0)` directly, handles backward full selection, returns whether `performContextMenuAction(selectAll)` succeeded, and `InputLogic` falls back to `Ctrl+A` when it returns `false`. |
| Delete swipe angle & distance guard | #1971 | `PointerTracker` cancels vertical/steep diagonal drags on `KeyCode.DELETE` and requires leftward motion beyond `sSpaceSwipeActivationDistance` within a horizontal cone before activating Delete swipe, while preserving bidirectional fine adjustment after activation. |
| Dropped composing span duplication guard | #2635 | `InputLogic.onUpdateSelection` resets `mWordComposer` when the editor drops or shrinks the composing span without moving the cursor, preventing the next Space/separator from duplicating the word. |
| D-Pad Shift selection | #2420 | `KeyboardActionListenerImpl` supports both held chording and one-handed Shift lock on `KeyboardElement.DPAD` for arrow/navigation keys and horizontal spacebar swipes, while preserving Shift recapitalization on existing selections. |
| Personal dictionary capitalization pollution | #1113 | `DictionaryFacilitatorImpl.addToPersonalDictionaryIfInvalidButInHistory` skips `CAPITALIZE_FIRST`/`CAPITALIZE_ALL` words whose decapitalized/lowercased form is already valid in any dictionary or `userDict`. |
| Dotted abbreviations (`i.e.`, `a.i.`) | #1059 | Typing a word character immediately after `.` with no space reverts a period-triggered autocorrection (`"I."` → `"i."`), and a trailing `.` after `<letter>.<word>` commits typed text without autocorrecting. |
| Browser URI/omnibox autocorrect | #1623 | `SettingsValues` permits autocorrect in `TYPE_TEXT_VARIATION_URI` when `PREF_MORE_AUTO_CORRECTION` or explicit `FLAG_AUTO_CORRECT` is active (keeping email fields protected), and `Suggest.kt` extends the URL guard to `"@.-/"`. |
| Suggestion strip with many pinned toolbar keys | #784 | `suggestions_strip.xml` wraps `pinned_keys` in a scrollable `pinned_keys_container` capped to `<= 50%` width in `SuggestionStripView.onMeasure`; `SuggestionStripLayoutHelper` dynamically adapts visible slots `3 → 2 → 1` and fixes the `centerWidth <= 0` collapse bug. |
| Fuzzy personal-dictionary shortcut flooding | #2510 | `UserBinaryDictionary` normalizes shortcuts to lowercase on insertion and filters non-exact `KIND_SHORTCUT` results in `getSuggestions` during non-batch typing. |
| Non-period sentence terminators in spellchecker | #55 | Added Devanagari/Bengali Danda `।` (`U+0964`) / Double Danda `॥` (`U+0965`) to base spacing/punctuation config, excluded Arabic/Devanagari punctuation from `ScriptUtils.isLetterPartOfScript`, and stripped leading/trailing non-period punctuation in `AndroidWordLevelSpellCheckerSession`. |
| Trash-can suggestion removal | #2963 | `LatinIME.removeSuggestion` clears `mSuggest`'s next-word cache and any matching `mWordComposer` auto-correction and posts a strip refresh; `SuggestionStripView` centers the bin icon touch bounds vertically and clears stale `mWillAutoCorrect`. |
| Subtype locale leak & spellchecker layout cache race | #2838 | `KeyboardBuilder` derives `mSecondaryLocales`, `mShowMorePopupKeys`, `mPopupKeyOrder`, and `mPopupKeyHintOrder` from `mParams.mId.subtype` (preserving explicit test overrides); `KeyboardLayoutSet`, `LayoutParser`, and `LocaleKeyboardInfos` synchronize cache access across UI and Binder spellchecker threads. |

Previously verified already-fixed issues audited in this 82-issue P1 sweep (27): `#2793`, `#2702`, `#2481`, `#2335`, `#2213`, `#1793`, `#1689`, `#899`, `#743`, `#2938`, `#2866`, `#2774`, `#2721`, `#2611`, `#2599`, `#2597`, `#2190`, `#2156`, `#2152`, `#1102`, `#2864`, `#2843`, `#2543`, `#2052`, `#1692`, `#1083`, `#631`.

### Verification

- `:app:testRunTestsUnitTest` passed **462 / 462** (up from **446 / 446**: +14 `P1CursorAndTypingTest`, +1 `DictionaryLearningTest`, +1 `SpellCheckerTest`), zero failures, errors, or skips.
- `:app:lintVitalRelease`, `:app:assembleSmoke`, `:tools:ime-smoke:assembleDebug`, and `:tools:ime-smoke:assembleDebugAndroidTest` passed cleanly.
- Physical Android 16 regression runs including new `p1PinnedStripAbbreviationAndSelectWordDeleteWork` (zero `cleanup_errors` and `diagnostic_errors`, screenshot `40-p1-pinned-strip-and-ie.png` visually verified):

| Physical Android 16 device | `ImeRegressionTest` | Result |
| --- | --- | --- |
| Nothing A063 `b49e1c7e` (ko) | **29 / 29 PASS** (`final-reg-b49e1c7e/result.json`) | Clean restore |
| Nothing A142 `000501423003390` (en) | **29 / 29 PASS** (`final-reg-000501423003390/result.json`) | Clean restore |

## Clipboard pinning and P0 crash-hardening wave — 2026-12-09 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261206` (base `9876ea03`, clipboard pinning commit `767cc264`, followed by the P0 crash-hardening commit).
Evidence on 9950: `build/p0-verify-20261209/reg-b49e1c7e/` and `build/p0-verify-20261209/reg-000501423003390/` (smoke APK SHA-256: `7b20ab5bd453f301438474b785540a436fd6a2f211fcb24b75228599ae470032`).

| Scope | Upstream issues | Verified behavior |
| --- | --- | --- |
| Clipboard pinning (`767cc264`) | — | Samsung-style `Pinned` / `Recent` (`고정됨` / `최근`) full-span section headers, dedicated clipboard Pin Mode (`ToolbarKey.PIN_CLIPBOARD`) replacing the clipboard strip inside `strip_container.xml` without shrinking list height, and 1-tap quick-pin on clipboard suggestions (hidden for password/sensitive clips). |
| P0 Direct Boot / startup hardening | #2975 | Background `App.onCreate` tasks (`SupportedEmojis.load`, `LayoutUtilsCustom.removeMissingLayouts`, startup log) isolate exceptions via `runCatching`; `AppUpgrade` skips credential-encrypted dict cache cleanup while user/device is locked and guards null `listFiles()`; `DictionaryInfoUtils.getWordListCacheDirectory` returns `null` when `filesDir == null` instead of `"null/dicts"`; `BinaryDictionaryUtils.renameDict` and `FoldableUtils` guard null directory listings, missing `SensorManager`/hinge sensor, and observer unregistration. |
| P0 IME lookup & uninitialized settings | #1521, #1499 | `RichInputMethodManager` matches `imi.packageName == imePackageName` directly without throwing when system `inputMethodList` omits this IME, isolates background `updateShortcutIme()`, snapshots `mShortcut` in `switchToShortcutIme`, and adds `inputMethodInfoOfThisImeOrNull`; `InputMethodPicker`, `SubtypeSettings`, and `NewDictionaryDialog` guard uninitialized `RichInputMethodManager`, empty locales, and null cache dirs (plus fixing `SubtypeSettings` layout self-comparison). |
| P0 combiner cursor bounds | #2037 | `WordComposer` clamps `setCursorPositionWithinWord` to `[0, mCodePointSize]` and bounds-checks `moveCursorByAndReturnIfInsideComposingWord`; `InputLogic` protects all active combiners (`!TextUtils.isEmpty(getCombiningSpec())`), not only `"hangul"`. |
| P0 hardware keyboard null views | #1158 | `KeyboardSwitcher` null-guards `mKeyboardView`, `mMainKeyboardFrame`, `mEmojiPalettesView`, `mClipboardHistoryView`, `mStripContainer`, and `mKeyboardLayoutSet` across `setKeyboard`, `setEmojiKeyboard`, `setClipboardKeyboard`, `onToggleKeyboard`, `isShowingPopupKeysPanel`, and `isShowingStripContainer`. |

### Verification

- `:app:testRunTestsUnitTest` passed **446 / 446** (up from **436 / 436**: +5 `ClipboardPinningTest`, +5 `P0CrashHardeningTest`), zero failures, errors, or skips.
- `:app:lintVitalRelease` and `:app:assembleSmoke` passed cleanly.
- Physical Android 16 regression runs (zero `cleanup_errors` and `diagnostic_errors`):

| Physical Android 16 device | `ImeRegressionTest` | Result |
| --- | --- | --- |
| Nothing A063 `b49e1c7e` (ko) | **28 / 28 PASS** (`reg-b49e1c7e/result.json`) | Clean restore |
| Nothing A142 `000501423003390` (en) | **28 / 28 PASS** (`reg-000501423003390/result.json`) | Clean restore |

## Upstream bug-smash Waves A–C — 2026-12-06 (Asia/Seoul)

The work started at `dab9f8d0` on `work/upstream-issues-batch-20261206`.
Evidence, including the failing runs and final APK hashes, is retained in
`D:\AgentWork\cache\keliboard-waves-20261206-evidence`.

| Wave and commit | Upstream issues | Verified behavior |
| --- | --- | --- |
| A `bab0491e40de` | #1783 | Legacy migration skips unknown locales while keeping supported subtypes. |
| A | #2892, #2598, #2435 (number prefixes), #2800 | A digit followed by letters starts a fresh composition and permits correction or shortcut expansion. Ordinals retain their spelling. |
| A | #2244 | Autocorrect uses the current threshold and respects a same-field toggle when committing through a key, text key, or gesture. |
| A | #2935 | Personal dictionary promotion uses native history counts and can find the decapitalized history entry for a manually capitalized first word. An unloaded dictionary returns no frequency. |
| A | #1861, #1811, #2045, #2490, #2904 | Blacklist writes serialize atomically, restore entries across languages when retyped, and preserve lowercase suggestions when a capitalized variant is removed. Removing personal entries updates the system dictionary provider. |
| B `c0640a06a64f` | #2179, #1977, #1773 | Smileys stay out of inline emoji search, recorrection exposes the original word, and Shift-suppressed autospace carries into gesture input. |
| B | #1792, #2504 | The sentence iterator tracks the subtype language tag, clears caller identity for sentence work, and recognizes words from enabled same-script dictionaries. |
| B | #1718, #2146, #1433 | Regional subtypes find base-language installed dictionaries, Unicode locale extensions are normalized for personal dictionaries, and Arabic/Persian punctuation drives spacing and sentence boundaries. |
| C `6570f161fe6b` | #2371, #2203, #1470, #1752 | RTL toolbar arrow icons and actions agree, panel ABC drags preserve the panel, and popup hitboxes, wide-key alignment, and tall-key slide tolerance follow the popup geometry. |
| C | #1686, #1383, #1636 | Toolbar icons load before inflation, numeric spacebar icons have room, and reopening clipboard preserves toolbar scroll. |
| C | #1345, #1414, #1929, #1818, #1649, #1962 | Custom-duration press feedback uses Android touch attributes on API 33+. Android 15+ navigation tint paints the inset under the system controls, and older versions restore the original tint. |
| C | #1322 (hints), #1592 (split tint) | Hints use explicit output text and the split button reflects the active orientation/fold preference. |

Pure-digit shortcut expansion remains outside this batch. Standalone digits
continue through the existing numeric input path.

### Verification

- Pre-fix failures are retained in `a-input-before-xml`,
  `a-dictionary-before.log`, `b-before-xml`, `b-locale-before-xml`,
  `c-before.log`, and `c-before-xml`. The two updated assertions cover
  digit-prefixed composition and IPv6 text, alongside 27 additional unit
  methods.
- `:app:testRunTestsUnitTest` passed **436 / 436**, up from **409 / 409**,
  with zero failures, errors, or skips in `final-unit-xml`. The isolated
  rerun passed the existing toolbar long-press timing test after an early
  callback during the combined build. The navigation setting includes the
  Korean translation required by the translation test.
- `:app:lintVitalRelease`, `:app:assembleRelease`, and
  `:app:assembleDebug` passed. Both APKs contain `armeabi-v7a`,
  `arm64-v8a`, `x86`, and `x86_64`, target SDK 36, and exclude the
  smoke fixture components. The release build is unsigned and retains
  version `4.0.3` (`4030`). The debug APK passed v1/v2 signature
  verification. Sizes and SHA-256 hashes are in `apk-verification.json`.

| Physical Android 16 device | `ImeRegressionTest` | `ImeSmokeTest` |
| --- | --- | --- |
| Nothing A063 `b49e1c7e` | **27 / 27** in `a063-final-reg/` | **1 / 1** in `a063-smoke-row/` |
| Nothing A142 `000501423003390` | **27 / 27** in `a142-final-reg/` | **1 / 1** in `a142-smoke-row/` |

All four final device runs reported zero cleanup and diagnostic errors.
The five additional regression methods cover same-editor autocorrect with
`7ppercut` and `2nd`, inline emoji smileys and keyword search, ABC drags on
both panels, RTL toolbar key events, and navigation bar tint. Screenshots
`65-navigation-tinted.png` and `66-navigation-untinted.png` confirm the
tint in three-button mode on A063 and gesture mode on A142. The custom
vibration unit test verifies the Android API call and its touch usage.

The first SDK 36 screenshot exposed a tint layer obscured by the input
content. Both final runs verified the corrected layer. Earlier device
fixture failures used localized key labels and tapped language label text.
The fixtures use measured key geometry and the clickable language row for
the relevant interactions. The smoke row adjustment is in `0d66bb8a0d39`.

### Cleanup

`Safe-Cleanup.ps1 -Mode Delete` removed 68 temporary targets totaling
**814,065,817 bytes**. D: free space rose by **815,099,904 bytes** during
cleanup. The post-cleanup snapshot was **402,024,308,736 bytes free on C:**
and **211,374,964,736 bytes free on D:**. The per-target receipts and
before/after drive readings are in `cleanup.json`. The final snapshot after
retaining device evidence was **401,993,068,544 bytes free on C:** and
**211,348,484,096 bytes free on D:**.

## Upstream issue batch & KeliBoard brand/icon overhaul — 2026-12-06 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261206` (base `bf6e8303`).
Raw device evidence is retained locally under `build/batch-20261206/`.

### Verified upstream fixes
- **[HeliBoard #2847](https://github.com/HeliBorg/HeliBoard/issues/2847)**:
  Horizontal spacebar swipe at the start or end of Arabic (RTL) text fell back
  to `ARROW_LEFT`/`ARROW_RIGHT`, bouncing the cursor back into the word in an
  infinite loop. `KeyboardActionListenerImpl.onMoveCursorHorizontally` now only
  falls back to arrow keys when both sides of the cursor return empty text (e.g.
  terminals that do not expose text via `InputConnection`).
- **[HeliBoard #2707](https://github.com/HeliBorg/HeliBoard/issues/2707)**:
  `StringUtilsKt.moveStepsToCharCount`, `moveStepsToCharCountChecked`, and
  `lastGrapheme` now guard empty text, catch ICU `BreakIterator` exceptions
  (`IllegalArgumentException: offset out of bounds`), reinitialize the
  thread-local `BreakIterator`, and fall back safely to UTF-16 code-point
  stepping.
- **[HeliBoard #2725](https://github.com/HeliBorg/HeliBoard/issues/2725) / [#2729](https://github.com/HeliBorg/HeliBoard/issues/2729) / [#2709](https://github.com/HeliBorg/HeliBoard/issues/2709)**:
  Floating keyboard resize near screen edges now pulls margins inward instead of
  squishing below minimum width/height; drag refreshes margins and window bounds
  on `ACTION_DOWN` and clamps safely when the frame is narrower than the
  floating width; `LatinIME.onComputeInsets` computes `touchableRegion` from
  actual `mInputView` window bounds (eliminating handle click-through and
  excessive touch blocking below the keyboard); added a themed one-tap dock/exit
  button (`dock_handle`) in `float_handle_container`.
- **[HeliBoard #2805](https://github.com/HeliBorg/HeliBoard/issues/2805) / [#2956](https://github.com/HeliBorg/HeliBoard/issues/2956) / [#2757](https://github.com/HeliBorg/HeliBoard/issues/2757) / [#2730](https://github.com/HeliBorg/HeliBoard/issues/2730)**:
  Removed `android:animateLayoutChanges="true"` on `suggestions_strip_wrapper`
  (preventing `LayoutTransition` disappearing-child ghost overlap), guarded
  `SuggestionStripView.removeSuggestion` against showing `suggestionsStrip`
  while `toolbarContainer` is visible, and replaced one-shot
  `toolbarContainer.doOnNextLayout` with an `OnLayoutChangeListener` so
  `toolbar.minimumWidth` tracks width changes.
- **[HeliBoard #2642](https://github.com/HeliBorg/HeliBoard/issues/2642)**:
  `LatinIME.updateSuggestionStripView` now calls
  `SuggestionStripView.syncToolbarMode()` so `TOOLBAR_KEYS` and `EXPANDABLE`
  toolbars restore after unlocking from locked startup; `InputAttributes.isSameInputType`
  now compares `IME_FLAG_NO_PERSONALIZED_LEARNING` so clearing incognito flags
  reloads `SettingsValues`.
- **[HeliBoard #2697](https://github.com/HeliBorg/HeliBoard/issues/2697)**:
  `ClipboardHistoryManager.getRecentClipboardSuggestion` now checks
  `primaryClipDescription` (MIME type + 3-minute timestamp) before fetching
  `primaryClip` (0 payload Binder IPC reads for expired large clips, and at most
  1 payload read + 1 `coerceToText` for recent clips).
- **[HeliBoard #2532](https://github.com/HeliBorg/HeliBoard/issues/2532) & code-audit fixes**:
  `SuggestionStripLayoutHelper.getTextTypeface` resolves custom/emoji typefaces
  via `KeyboardTypeface.resolve`; `ClipboardDao.clear()` captures `oldCount`
  before clearing `cache`; `InputLogic` adds missing `break` after
  `SEND_INTENT_*` (preventing fallthrough into `IME_HIDE_UI`) and syncs
  `isComposingWord` with `mWordComposer.isComposingWord()` after
  `restartSuggestions`; added `#2960` (`"some 3d"` -> `"some 3D"`) regression
  coverage confirming leading-digit replacement preserves the preceding space.
- **KeliBoard visual rebranding & cleanup**:
  Replaced all launcher, adaptive (`ic_launcher_background`,
  `ic_launcher_foreground`, `ic_launcher_monochrome`), legacy mipmap, Fastlane,
  logo, and favicon assets with the matte-black `K` keycap identity; removed
  legacy HeliBoard "HB" SVGs; pointed app links (`Constants.Links`) to
  `GPLaider/KeliBoard`; removed legacy HeliBoard and Korean-target slogans from
  strings, Fastlane metadata (27 locales), and repository docs while preserving
  all required GPL-3.0/Apache-2.0 attribution and upgrade-safe package/IME/DB
  identifiers.

### Before/after verification
- **Before-fix proof (`bf6e8303`)**: 11 / 11 new tests in
  `UpstreamIssueBatch20261206Test` failed on their target assertions prior to
  applying production fixes.
- **Unit tests (`:app:testRunTestsUnitTest`)**: **409 / 409 PASS**, zero
  failures, errors, or skips (including `UpstreamIssueBatch20261206Test` and
  `XLinkTest`).
- **Release build & lint (`:app:lintVitalRelease`, `:app:assembleRelease`)**:
  **PASS**; four-ABI `KeliBoard_4.0.3-release.apk` verified clean manifest
  (`release_has_smoke_components=0`) with new launcher icon resources
  (`drawable/ic_launcher_background`, `drawable/ic_launcher_monochrome`,
  `mipmap/ic_launcher`, `mipmap/ic_launcher_foreground`,
  `mipmap/ic_launcher_round`).
- **Debug APK (`:app:assembleDebug`)**: `apksigner verify` v1/v2 **PASS**,
  `debug_has_smoke_components=0`.
- **Nothing A063 (`b49e1c7e`, Spacewar, SDK 36)**:
  - `ImeRegressionTest` (**22 / 22 PASS**), `a063-reg/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`; screenshots visually verified for
    `37-arabic-swipe-boundary`, `38-floating-handles-resized`, and
    `39-floating-docked`.
  - `ImeSmokeTest` (**1 / 1 PASS**), `a063-smoke/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`.
- **Nothing A142 (`000501423003390`, Pacman, SDK 36)**:
  - `ImeRegressionTest` (**22 / 22 PASS**), `a142-reg/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`; screenshot visually verified for
    `38-floating-handles-resized`.
  - `ImeSmokeTest` (**1 / 1 PASS**), `a142-smoke/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`.

## Release 4.0.3 (4030) pre-release verification — 2026-12-06 (Asia/Seoul)

Verified commit `4d5d52a8` (selective integration of popup selection contrast
`#2440`, recent emoji deletion/clear, regional indicator flags, Arabic diacritic
popup labels, comma long-press toolbar shortcut toggle, uniform-width
Azerbaijani layout with preserved QWERTY subtype, clipboard suggestion close
target, independent pinned toolbar drawables, and inline emoji incognito check,
plus `versionCode = 4030` / `versionName = "4.0.3"` and Fastlane changelogs).
Raw evidence is retained locally under `build/release-4.0.3-20261206-run2/`.

- **Unit tests (`:app:testRunTestsUnitTest`)**: **397 / 397 PASS**, zero
  failures, errors, or skips.
- **Release build & lint (`:app:lintVitalRelease`, `:app:assembleRelease`)**:
  **PASS**; four-ABI `KeliBoard_4.0.3-release.apk` reports `versionCode=4030`,
  `versionName=4.0.3`, `targetSdk=36`, and excludes `RegressionSetupActivity`
  and `RegressionDictionaryProvider`.
- **Debug APK (`:app:assembleDebug`)**: `apksigner verify` v1/v2 **PASS**,
  clean manifest (no smoke components).
- **Nothing A063 (`b49e1c7e`, Spacewar, SDK 36)**:
  - `ImeRegressionTest` (**20 / 20 PASS**), `a063-reg/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`.
  - `ImeSmokeTest` (**1 / 1 PASS**), `a063-smoke/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`.
- **Nothing A142 (`000501423003390`, Pacman, SDK 36)**:
  - `ImeRegressionTest` (**20 / 20 PASS** with `--instrumentation-timeout 600`),
    `a142-reg-600/result.json`, empty `cleanup_errors` and `diagnostic_errors`.
  - `ImeSmokeTest` (**1 / 1 PASS**), `a142-smoke/result.json`, empty
    `cleanup_errors` and `diagnostic_errors`.
- Temporary Robolectric/script files under `D:\AgentWork\temp\` were removed via
  `Safe-Cleanup.ps1 -Mode Delete` (480,202,752 bytes freed on Windows D:).

## Symbols Enter auto-caps, emoji search background, and emoji search recents/lifecycle - 2026-12-05 (Asia/Seoul)

Base: `5d779938`. Evidence: `build/upstream-followup-20261205/`.

- **[HeliBoard #2873](https://github.com/HeliBorg/HeliBoard/issues/2873)**:
  Returning from the symbols layout to alphabet after sentence-ending punctuation
  and Enter (e.g. `"Bla !\n"`) left the keyboard lowercase (`ALPHABET` /
  `ShiftMode.UNSHIFT`), typing `"Bla !\nh"` on unmodified `5d779938` on both
  A063 and A142 (`baseline-diag-<serial>/`, `baseline-diag2-<serial>/`).
  Root cause: `KeyboardState.loadLayout()` only called `requestUpdatingShiftState`
  for `ShiftMode.AUTOMATIC` (dropping `ShiftMode.UNSHIFT` during PR #2648), while
  `Constants.isLetterCode('\n')` is false (unlike `' '`). `loadLayout()` now
  synchronizes `shiftMode` and refreshes auto-caps for both `UNSHIFT` and
  `AUTOMATIC`, restoring auto-capitalisation after `!`/`?` + Enter and manual
  returns (`ABC` / utility toggles) while preserving manual Shift / Caps Lock
  overrides across reloads (`#2830`).
- **[HeliBoard #2781](https://github.com/HeliBorg/HeliBoard/issues/2781)**:
  Earlier commit `d40844e8` (`copyForView`) already prevented `main_keyboard_frame`
  from sharing its background `Drawable` instance, so the transparent-bottom
  corruption on the main keyboard was already fixed on this base. Two remaining
  `#2781` defects still reproduced on `5d779938`:
  1. `Colors.setBackground(view, MAIN_BACKGROUND)` crashed with
     `IllegalArgumentException: width and height must be > 0` whenever
     `!backgroundSetupDone` and a view was unmeasured (including
     `EmojiSearchActivity.init()`). All three `Colors` implementations now guard
     against non-positive view bounds until a measured view lays out.
  2. `EmojiSearchActivity.init()` stamped the full-keyboard custom background
     bitmap (`1080x772` / `1084x774`) onto the 2-row `emojiPageKeyboardView` strip
     (`1080x308` / `1084x308`), vertically squishing it ~2.5x between the solid
     title and search bars (`baseline-diag-<serial>/`), and cached `colors`
     across configuration changes. `EmojiSearchActivity` now refreshes `colors`
     in `init()` and uses solid `MAIN_BACKGROUND` color for `emojiPageKeyboardView`.
- **[HeliBoard #2802](https://github.com/HeliBorg/HeliBoard/issues/2802) / [#2883](https://github.com/HeliBorg/HeliBoard/issues/2883)**:
  `EmojiSearchActivity.onStop()` still called `startService(LatinIME)` with
  `stopSelf(startId)` (the `InputMethodService` restart / `IInputMethodPrivilegedOperations`
  crash path fixed upstream in `d3455b47`), constructed a fresh `Handler` on every
  `onGloballyPositioned` call so `removeCallbacks(closer)` could never cancel a
  scheduled `closer`, and updated `EmojiPalettesView` directly instead of
  persisting in host-editor context and reloading recents in
  `EmojiPalettesView.startEmojiPalettes()`. `EmojiSearchActivity` now sends an
  app-internal `RECEIVER_NOT_EXPORTED` broadcast, reuses one `mainHandler` and
  cancels/guards `closer`, `LatinIME` preserves `mPendingEmojiSearchResult` and
  persists `RecentEmojis` only when the host editor is non-incognito, and
  `EmojiPalettesView.startEmojiPalettes()` flushes and reloads recents so newly
  picked emojis appear immediately on the Recents tab. Note: on A063/A142 with
  `EditorActivity`, the IME did not spontaneously close before the fix, so live
  app-specific closing (e.g. Instagram) is not claimed reproduced on these phones.
- **[HeliBoard #2708](https://github.com/HeliBorg/HeliBoard/issues/2708)**:
  Not reproduced on non-foldable A063/A142 (`baseline-diag2-<serial>/` passed
  initial upward drag and subsequent horizontal re-drag with `isInputViewShown=true`),
  consistent with the report's Galaxy A52 control. Not claimed fixed.

Before-fix evidence: `candidates-before.zip` / `candidates-before.log` (6 focused
unit failures on `5d779938`), `baseline-diag-<serial>/` and
`baseline-diag2-<serial>/` (real-device `#2873` lowercase failure and `#2781`
squished custom RGB background strip screenshots on both phones).

- **381 full unit tests PASS**, zero failures/errors/skips;
  `final-unit-results.zip`, `unit-summary.json`, `final-unit-apk-build.log`.
- **20 full regression methods PASS on each A063/A142**, in
  `verified-regression-<serial>/` (including pixel checks proving the uniform
  solid emoji search strip and intact main custom RGB background, immediate
  Recents tab update, incognito non-persistence, and `!`/`?` + Enter auto-caps).
- Original input/settings/multilingual smoke **PASS on both phones**, in
  `original-smoke-<serial>/`. All runners restored original IME/subtype/settings
  and removed disposable packages with empty `cleanup_errors` and `diagnostic_errors`.
- Signed minified ARM64 `.debug` APK verified with `apksigner verify --verbose`
  (`apk-signature.txt`), manifest excludes smoke setup/provider (`debug-manifest.txt`).
  `KeliBoard_4.0.2-debug.apk` SHA-256:
  `3f3bbb087dcd2522461c069ba6497075a935c90b5189465af3b65988e13dbe9d`.
  Physical runtime tests use the separate unminified `.smoke` APK
  (`30d9fbddae5164c0383c5bf935ba54ec9de8c893abdeb7abd22c2b385f23c8a1`).

Cleanup removed 13 completed Robolectric extraction directories via
`Safe-Cleanup.ps1 -Mode Delete` (`475,673,693` file bytes; observed Windows D:
free-space increase `476,327,936` bytes). Receipts: `cleanup-plan.json`,
`cleanup-receipt.json`, `cleanup-harness.log`.

## Symbol utility keys and physical emoji shortcut - 2026-12-05 (Asia/Seoul)

Base: `8fb65d5d`. Evidence: `build/upstream-more-20261205/`.

[HeliBoard #2826](https://github.com/HeliBorg/HeliBoard/issues/2826) and
[#2796](https://github.com/HeliBorg/HeliBoard/issues/2796) share one implementation:
an independent **Numpad key in symbols layout** setting, enabled by default.
Disable this and the existing D-pad setting to retain the alphabet spacebar's
horizontal bounds on the symbols layout when the other optional keys are hidden.
The setting participates in the layout cache identity and all three bundled
functional layouts that contain the numpad button. The existing D-pad toggle
already works on this base; #2936 is not counted as a new fix.

For [#2879](https://github.com/HeliBorg/HeliBoard/issues/2879), **Ctrl + period**
opens the emoji palette as a verified workaround. Left/right modifier masks and
lock states are normalized. The period's down/repeat/up events are consumed,
including when Ctrl is released first, while the existing standalone Alt actions
and shortcut opt-out remain available. Meta + period is also recognized if the
OS delivers it. **Win + period is not claimed fixed on these phones.**
Both devices consume Meta-down and period-down before the editor's pre-IME
handler; only the period-up without Meta arrives. The diagnostic traces are in
`meta-diagnostic-b49e1c7e/` and the first `focused-device-<serial>/` runs.
[AOSP Android 16 PhoneWindowManager](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-release/services/core/java/com/android/server/policy/PhoneWindowManager.java)
also explicitly reserves Meta combinations for system behavior.

`candidates-before.zip` records the missing numpad visibility and Meta binding
failures and the passing legacy Alt control. Its newline test failed an
unimplemented Robolectric editor action, which is a fixture limitation, not a
product reproduction. A corrected seeded-newline capitalization diagnostic passes
without any caps-engine change; #2873 is not counted as fixed.

- **372 full unit tests PASS**, zero failures/errors/skips;
  `final-unit-results.zip`, `final-unit-apk-build.log`.
- Both phones pass the new actual numpad setting, layout geometry and typing
  checks in `focused-device-<serial>/`; those runs still fail their Win shortcut
  assertion and must not be interpreted as an overall passing run.
- Both phones pass the actual emoji-view and editor-buffer assertions for
  injected left/right Ctrl + period in `ctrl-device-<serial>/`. This exercises
  Android's keyboard event dispatch, not a connected USB keyboard.
- The first full run on each phone passed 17/18 methods. Its fixture had enabled
  the main emoji button, so the Enter-popup test found that button before its
  hold popup opened. Restoring the false default fixes the fixture observation;
  no production Enter/clipboard behavior changed for this rerun.
- **18 full regression methods PASS on each A063/A142**, in
  `verified-regression-<serial>/` (232.124 s / 279.390 s).
  Original input/settings/multilingual smoke also **PASS on both**, in
  `original-smoke-<serial>/`. Each runner restores the original IME, subtype and
  settings and removes the disposable packages; cleanup and diagnostic error
  lists are empty. Existing production and `.debug` app data remain preserved.

The signed ARM64 JNI `.debug` APK builds; its manifest excludes the smoke-only
setup/provider. SHA-256:
`0a9c46cdf7e23310400765172f43e7aa38a3419209f62e923744c495694caa66`.
Physical runtime checks use the separate unminified `.smoke` package.

Cleanup removed 13 completed Robolectric temp directories (475,673,693 file
bytes); observed Windows D: free-space increase was 476,336,128 bytes.
Receipts: `cleanup-plan.json`, `cleanup-receipt.json`, `cleanup-harness.log`.
Original logs, raw phone evidence, signing material and required APKs are retained.

## Backward selection and Shift - 2026-12-05 (Asia/Seoul)

Base: `ad7383ba`. This is a new backward-selection follow-up related to
[HeliBoard #2094](https://github.com/HeliBorg/HeliBoard/issues/2094).
The ordinary forward initial-selection fix already exists in `8bab229b` and
is reverified as a control, rather than counted as another new fix.

Evidence root: `build/upstream-next-20261205/`.
Three new unit regressions fail on the base (`recapitalization-before.xml`):
backward selections can pass a negative deletion length, and startup/cached
selection handling loses anchor/focus direction. On A142, the unchanged base
with the final fixture duplicates text on the first real Shift tap:
`pre hello world post` becomes `pre Hello Worldhello world post`.
`backward-observed-baseline-000501423003390/` records the actual backward
selection in both editor and IME and `deleteSurroundingText(-11, 0)`.
`baseline-observed-source.json` records the base identity and APK hash.
Earlier setup-only diagnostic runs normalized selection while focusing their
TextView; those two runs are excluded as product-failure evidence.

Recapitalization now uses ordered bounds for deletion/replacement, retains
anchor/focus direction, and matches its case-cycle state by selection range.
RichInputConnection retains that same direction in its expected selection and
uses the lower bound when checking text before a selection at input startup.

- **362 full unit tests PASS**, zero failures/errors, including all 94
  InputLogic tests. XML: `final-unit-results.zip`; log: `final-unit-apk-build.log`.
- **16 physical regression methods PASS on each A063/A142** in
  `final-regression-<serial>/`. Actual Shift touches cycle backward selections
  through title/upper/lower case, preserve prefix/suffix and direction, and
  track length-changing Unicode mappings. The trace for `straße` / `STRASSE`
  uses positive deletion lengths 6 and 7 and selection anchors 10 and 11.
- Original input/settings/multilingual smoke also **PASS on both phones**,
  `original-smoke-<serial>/`.
- The existing forward selection-at-input-start behavior also passes. Both
  regression runners restore IME/subtype/settings and remove disposable
  packages with empty cleanup and diagnostic error lists.

The minified ARM64 `.debug` APK builds and passes signature verification;
`debug-manifest.txt` confirms the smoke-only setup/provider are absent.
APK SHA-256: `7b926516e1fd6c12e1631a4ff95b858dac8e0952d8f8838f62d864587db68f1e`.
Physical runtime validation uses the separate unminified `.smoke` package;
existing user `.debug` and production data were preserved.

Cleanup receipts are `cleanup-plan.json` / `cleanup-receipt.json`.
Completed obsolete Robolectric extractions account for 431,620,077 file bytes;
observed Windows D: free-space increase during deletion is 432,271,360 bytes.
Original failure logs, screenshots, traces and current APKs remain available.


## Current broad upstream batch - 2026-12-02 (Asia/Seoul)

Branch: `work/upstream-issues-batch-20261201`. Product changes through
`9b4ac536`; device-observation follow-up `8be2dc8f`. **28 issue requests are
implemented and verified**, including duplicate requests sharing a change.
The previous #2969 change is reverified separately. #1714 has related restore
improvements but its original Samsung archive is unavailable, so it is excluded
from the fully fixed count. Earlier baseline fixes are also excluded.

Evidence root: `build/upstream-batch-20261201/`. `per-issue-results.json`
contains the issue/commit/proof mapping and explicit deferred cases;
`baseline-triage.json` retains the existing-fix audit. All original raw evidence,
including failed diagnostic runs, is retained locally.

- Full unit suite: **359 tests, zero failures/errors**, XML archive
  `cumulative-options-unit.zip`; build log `cumulative-options-device-build.log`.
- A063: **14 regression methods PASS**, `final-async-regression-b49e1c7e/`.
  The final dialog/editor synchronization follow-up also passes the two affected
  methods in `synchronized-actions-b49e1c7e/`.
- A142: **14 regression methods PASS**,
  `final-synchronized-regression-000501423003390/`.
- Original input/settings/multilingual smoke: **PASS on both phones**,
  `final-original-smoke-<serial>/`.
- All passing runners restore the original IME, subtype, enabled list and
  hardware-keyboard preference, remove disposable packages, and report empty
  cleanup/diagnostic error lists. Existing production and `.debug` apps remain.

Earlier A142 full runs exposed two premature fixture snapshots: an immediate
key-event read saw only one asynchronous IME-to-editor delivery, and a clipboard
state read preceded AlertDialog's queued positive callback. Tests now await the
two editor events and actual dialog dismissal while retaining their exact
count, modifier, pinned-data and clipboard assertions. Failure evidence remains
in `final-regression-000501423003390/` and
`final-async-regression-000501423003390/`. This follow-up changes test observation,
not product code.

The minified ARM64 `.debug` APK builds, verifies its signature, and excludes the
smoke-only setup activity/provider. SHA-256:
`98c457b2e3f8a574332928b0fd144a8ea73ef9bc67cdea1aa86d70d39f01fbef`.
See `delivery.json` and `final-debug-manifest.txt`. Physical runtime tests use
the separate unminified `.smoke` APK; `.debug` was not installed over user data.
Older Android versions, the original landscape tablet and external glide
libraries were not exercised by this batch.

Completed obsolete Robolectric extraction directories were removed using
`Safe-Cleanup.ps1`. Receipts: `cleanup-plan.json`, `cleanup-receipt.json`.
Deleted file lengths total 431,620,077 bytes; observed Windows D: free-space
increase was **432,271,360 bytes** during device log capture. Current APKs,
signing material and original logs/screenshots remain available.


## Multilingual typing — 2026-12-01 (Asia/Seoul)

Base: `93bebce6ed52b844ed71ddcf07e270ef7afe27d6`, plus the fix for
[HeliBoard #2969](https://github.com/HeliBorg/HeliBoard/issues/2969) and its
cross-app UI regression. Raw evidence is retained locally in
`build/upstream-triage-20261201/`.

On a dedicated Android 16 / API 36 x86_64 emulator, the same fixture and test
APKs failed before the fix because Russian subtype settings hid Multilingual
typing. The corrected build passed actual q/w/e keyboard touches, main settings,
Russian selecting Bulgarian, and Bulgarian selecting Russian. Both selections
were saved and remained checked when their pickers were reopened. Screenshots
and UI hierarchies were inspected. Each run restored the original IME settings
and removed its three temporary packages without cleanup errors.

All 304 `:app:testRunTestsUnitTest` tests passed, with no failures, errors or
skips; the x86_64 smoke APK and instrumentation builds also passed.
Before APK SHA-256: `d8e5dfa80ddf580030a255e9998b39ab2963afd1bae500981e86e4926ae85d53`.
Fixed APK SHA-256: `fcfaf6aa1ad38c0e887284d51bf54cc682d817a91c6ccc7796b0a37e365f99a3`.

The valid comparison runs are `before-emulator-selector-corrected/` and
`after-emulator/`. Earlier diagnostic runs are retained separately: physical
devices were blocked by system alerts/keyguard, and the initial emulator test
selected the language search field instead of its result row. Those runs do
not establish a product regression or a physical-device pass. Hosted API 35 CI
has not been run for this change.

## Earlier validation — 2026-11-09 (Asia/Seoul)

Current base: merged `main` at `baf52651e66985eaff0ba000be1683f27fcd6a66`
(PRs #9–#13), plus this smoke-test change. PR #8 remains open and unchanged;
it is not included in this branch. Current raw evidence is retained locally
under `build/ime-smoke-validation/` in `ime-smoke-main-20261109`.

| Check | Result | Evidence |
| --- | --- | --- |
| Full existing unit suite | PASS: 285 tests, zero failures/errors/skips | `current-main-build.log`, `app/build/test-results/testRunTestsUnitTest/` |
| x86_64 keyboard, editor and instrumentation APKs | PASS | `current-main-build.log`, `fixture-rebuild.log` |
| API 35/default/x86_64 Pixel 2 emulator, matching CI image/profile | PASS: enable/select IME, real q/w/e touches produce exactly `qwe`, settings menu visible | `api35-adb/result.json`, `instrumentation.txt`, `device-evidence/` |
| Same API 35 test with Android CLI diagnostics | PASS: test plus CLI layout JSON and screenshot, no diagnostic/cleanup errors | `api35-cli/` |
| IME/settings restoration and removal of newly installed apps | PASS for both real tests and the injected failure | Each run's `result.json` and `commands.log` |
| Controlled instrumentation timeout | PASS: runner exits 1, preserves partial output, restores real device settings and packages | `inject-timeout.py`, `negative-timeout/`; only the timeout was injected, not a real 180-second hang |
| Missing device | PASS: exit 1, FAIL JSON, no device mutation | `negative-device/` |
| Workflow, Python, XML, whitespace | PASS | actionlint 1.7.12, Python AST, XML parsing, `git diff --check` |

API 35 fingerprint:
`Android/sdk_phone64_x86_64/emu64x:15/AE3A.240806.019/12368160:userdebug/test-keys`.
System image package: `system-images;android-35;default;x86_64`, revision 2.
The official Android CLI installed that image and command-line tools; standard
`avdmanager` created the Pixel 2 AVD. WHPX provides host virtualization.
The dedicated ADB server on 5038 and emulator on 5556 preserve shared physical
device sessions. Screenshots were inspected: the editor displays `qwe` and the
settings screen displays Languages & Layouts.

Keyboard APK SHA-256:
`5aa184abb6761e0e221193ae24543dce8c56a94126e75892c4189b0996170a53`.
All three APK hashes, unique evidence run IDs and original settings are in the
per-run JSON files. Timeout diagnostics and current-run evidence isolation were
added during this continuation.

Hosted validation is tracked in [PR #15](https://github.com/GPLaider/KeliBoard/pull/15).
The [first hosted run](https://github.com/GPLaider/KeliBoard/actions/runs/42505387801)
passed the unit-test job, then failed before the device test because
`sdkmanager` was not on PATH. The workflow now explicitly initializes Android
SDK tools with `android-actions/setup-android` before package installation.
The second run found that this action's default obsolete `tools` package is
no longer available; setup now requests only `platform-tools`.
See the PR's latest checks for the hosted result; local API 35 results alone
do not establish a hosted CI pass. No physical device was
used in this continuation; no physical typing/settings pass is claimed. No
Google Cloud authentication, billing setup or remote device reservation occurred.

## Earlier validation — 2026-11-01 (Asia/Seoul)

Base checkout: `590febd5c4e955c0bcd7470b1a37e52dab2f68a5`, plus the working
tree changes implementing this smoke test. Raw evidence is retained locally
under `build/ime-smoke-validation/` (ignored build output).

## Verified

| Check | Result | Evidence |
| --- | --- | --- |
| Existing `testRunTestsUnitTest`, after accessibility fix | PASS: 266 tests, 0 failures, 0 errors, 0 skipped | `gradle-final.log`, `app/build/test-results/testRunTestsUnitTest/` |
| Keyboard + fixture + instrumentation builds, ARM64 and x86_64 | PASS | `gradle-jdk21.log`, `gradle-x86_64.log`, `gradle-fixture-api23.log` |
| Enable/select KeliBoard IME | PASS on local API 36 x86_64 emulator | `emulator-final/result.json` |
| Touch visible q/w/e keys; assert exact editor text `qwe` | PASS | `emulator-final/device-evidence/01-keyboard-input.{png,xml}` |
| Launch main settings; assert its localized language/layout menu | PASS | `emulator-final/device-evidence/02-settings.{png,xml}` |
| Additional Android CLI layout JSON and screenshot | PASS, no diagnostic errors | `emulator-final/android-layout.json`, `android-screen.png` |
| Restore original selected/enabled IMEs and hardware-keyboard setting; remove newly installed test apps | PASS, no cleanup errors | `emulator-final/result.json`, `commands.log` |
| ADB-only execution immediately after CLI diagnostics | PASS; no UiAutomation conflict | `emulator-adb-pass/` |
| Missing serial fails without device mutation | PASS: exit 1 and FAIL JSON | `negative-missing-device/` |
| Assertions fail despite `am instrument` exiting 0; evidence and cleanup still run | PASS: script exits 1 | `emulator-adb/`, `phone-third/` |
| Workflow static validation | PASS with actionlint 1.7.12 | `.github/workflows/build-test-auto.yml` |
| Python syntax, fixture XML, whitespace | PASS | `ast.parse`, XML parsing, `git diff --check` |

Environment: Windows with WHPX, Temurin JDK 21.0.13, Gradle 8.14, AGP 8.13.2,
SDK 36, NDK 28.0.13004108, Python 3.12, Android CLI 1.1.16717390, official
Codex plugin `android-cli@android-cli-plugin` 1.0.16625370 (installed/enabled).
The plugin's bundled skill was read and its CLI workflow used in this session;
new Codex sessions load installed plugin skills normally.

Emulator: `medium_phone`, API 36, x86_64 Google Play image, fingerprint
`google/sdk_gphone64_x86_64/emu64xa:16/BE2A.250530.026.D1/13818094:user/release-keys`.
Android CLI created the AVD and downloaded the local system image. The shared
ADB server ran under another Windows account, so its key did not match the
emulator's host account. The successful run used a separate local ADB server
on port 5038 and emulator serial `emulator-5556`, preserving the existing
physical-device server. The test script inherits standard ADB environment
variables; most machines can use the default server and `emulator-5554`.

Representative commands (PowerShell, with JDK 21 and SDK configured):

```powershell
.\gradlew.bat testRunTestsUnitTest :app:assembleSmoke :tools:ime-smoke:assembleDebug :tools:ime-smoke:assembleDebugAndroidTest '-Pandroid.injected.build.abi=x86_64'
# Only for this session's separate local ADB server:
$env:ANDROID_ADB_SERVER_PORT = '5038'
$env:ADB_SERVER_SOCKET = 'tcp:localhost:5038'
python tools/ime-smoke/run.py --serial emulator-5556 --android-cli D:/AgentWork/cache/android-cli/android.exe
```

The final recorded run started at `2026-10-31T17:39:25Z` (Nov 1 in Korea),
returned exit 0 and `OK (1 test)`, completed all three checks, and reported
empty cleanup/diagnostic error lists. Screenshots were visually inspected:
`qwe` is visible in the fixture and the KeliBoard Settings menu is rendered.
APK hashes are recorded in that run's `result.json`.

## Issues found and repaired

- The original CI JDK 17 could not create Robolectric's API 36 sandbox
  (`Android SDK 36 requires Java 21`). The test workflow now uses JDK 21;
  production bytecode remains Java/Kotlin 17. No unit-test assertions were removed.
- The original accessibility provider cached the keyboard's screen origin while
  it was still at `(0,0)`. The failing emulator evidence shows `q` at
  `[0,15][109,176]` while its host was at `[0,1607][1080,2400]`. Real key touches
  missed the keyboard and the exact-text assertion failed. Refreshing the host
  position for each virtual-key query made that same touch test pass.
- CLI `layout` leaves an instrumentation helper connected. Running UI Automator
  while it remains active caused `UiAutomationService ... already registered`.
  The optional CLI path releases that helper before and after diagnostics;
  the subsequent ADB-only run passed.
- The fixture handles empty accessibility text being `null`, declares package
  visibility for the isolated keyboard, and avoids Java stream APIs so its
  advertised API 23 minimum does not depend on API 24 library methods.

## Limits

- The original physical runs were blocked by emergency-alert dialogs. The
  December 1 continuation below supersedes that limitation for both phones.
- GitHub Actions was implemented and statically checked; no commit was pushed
  and no hosted workflow was dispatched. The configured API 35/default x86_64
  CI image has **not** been executed in this session. Runtime success here is
  on the local API 36 Google Play emulator.
- Lower API levels, other screen configurations, localized settings other than
  the emulator's English locale, Korean composition, gesture input, and minified
  debug/release variants have not been validated by this smoke test.
- No remote reservation, Google Cloud authentication, billing setup, or paid
  remote device operation was performed.

## Cleanup

New smoke packages were removed after successful and failed device runs. The
temporary emulator and the separate ADB server were stopped after validation.
The reusable AVD, SDK, CLI, JDK, current APKs, original failure logs and visual
evidence were retained for reproduction. Duplicate JDK/actionlint installer ZIPs
were removed through the host's Safe-Cleanup harness: 207,900,346 file bytes;
the observed D: free-space increase was 207,904,768 bytes (about 198 MiB).
`build/ime-smoke-validation/cleanup.json` records the measurement.

## Upstream issue batch, December 1, 2026

Source branch: `work/upstream-issues-batch-20261201`, based on `b1dd2e9c`.
Evidence root: `build/upstream-batch-20261201/` (ignored generated evidence).
Fetched 862 open upstream issues with their descriptions/comments for triage.

- #2969: the Russian/Bulgarian multilingual option, save and reopen, and normal
  `qwe` typing/settings checks passed on physical A063 `b49e1c7e` and A142
  `000501423003390`: `physical-<serial>-transition-fixed/`.
- #2917: Unicode multi-character popups now resume composition regardless of
  the primary keyboard script. The entire commit/resume operation uses one
  balanced editor batch; real-device traces exposed stale selection updates
  that the unit input connection did not reproduce. Both devices preserve the
  composing region for `しゃ` and accept the next `い`.
- #2957: Azerbaijani has its own default layout with `ü ö ğ ı ə ç ş` primary
  keys and manat currency. Parser tests check default selection, upper/lower
  case, currency and key geometry. Both phones entered `üöğıəçş` using touches.
- Sparse custom rows exposed accessibility hit boxes spanning empty padding.
  Virtual nodes now report actual key rectangles; their centers can be touched.
  The unit regression fails with the previous geometry, and physical sparse
  popup tests now select the requested keys.
- Modifier reset now clears stale lock states so a lock can be activated in
  the next editor. Popup modifier lifecycle handling for #2285 was **already
  fixed** in `8bab229b`; this batch adds regression coverage rather than
  claiming that upstream issue as a new fix.

Full Robolectric suite: **312 tests, zero failures/errors**,
`batch-one-final-unit.log`. Physical regression results are recorded under
`batch-one-<serial>-evidence-final/`, including screenshots, input-connection traces,
artifact hashes and restoration receipts. The separate smoke source set's
setup activity installs only fixed private fixtures and is excluded from
production variants. The runner saves/restores the original selected subtype
as well as default/enabled IMEs and hardware-keyboard visibility.

The device alert backlog was acknowledged through its visible dismiss buttons
(A063: 91, A142: 18); alert settings and history were not modified. Existing
production/`.debug` application data was preserved. Disposable smoke packages
are removed in the runner's cleanup on success and failure.

### Long personal dictionary phrases (#1673)

The old `UserBinaryDictionary` from `d345318a`, rebuilt with the fixed smoke
provider fixture, failed on both phones: no suggestion for the 79-character
test phrase (`long-shortcut-<serial>-native-baseline/`). The Java-side exact
shortcut overlay passes on both: `long-shortcut-<serial>-buffer-final/`.
The actual editor buffer matches the entire phrase including its newline;
the accessibility representation flattens that newline in the single-line
fixture. Six focused unit tests cover the 48/49-codepoint boundary, supplementary
characters, duplicates, locale casing, invalid entries and missing shortcut
columns. Native dictionary and external glide-library limits remain unchanged.

Android 16 permits only enabled IME/spell-checker UIDs to access the system
user dictionary. A smoke-only provider inserts one fixed phrase and tracks its
exact row URI. The test deletes that row in `finally`; the host runner also
calls its fixed cleanup method before removing packages, and records the
receipt. It exposes no arbitrary query or word-writing interface. Both passing
runs report empty cleanup and diagnostic error lists.

### Toolbar and clipboard (#2779, #1782, #2951, #2591/#1941, #2577)

`toolbar-clipboard-<serial>/` passes on both physical phones. Touches switch
English → Russian → English, hide the keyboard, and toggle autocorrect. The
autocorrect icon has an underline only while activated, including Holo,
Material and Rounded styles; the state update runs on the UI thread. New
language/hide actions are optional and existing toolbar order/enabled choices
are preserved by preference upgrade.

The same runs compare actual clipboard card bounds in one- and two-column
modes. They also exercise the production SQLite retention code: two-day-old
unpinned data expires with one-day retention, while recent and pinned entries
survive. This uses only the disposable smoke database and leaves Android's
clipboard unchanged. Retention retains minute choices and the legacy
121/unlimited value while adding 12 hours, 1 day, 7 days and 30 days. Five
focused unit regressions pass. Screenshots and cleanup receipts are retained.

### Popup variants and live autocorrect state (#2867, #2951 follow-up)

`pinyin-toolbar-immediate-<serial>/` passes on both phones. Pinyin popups now
include the requested caron and umlaut tone variants, including combining
`ê̄` and `ê̌`; real touches enter `ǚê̄`. Parser coverage checks output in both
cases, and the locale-text cache keys on the requested popup mode.

The stronger autocorrect check found a real stale-state problem after the
first toolbar batch: the preference changed while the button stayed inactive
on A142. The earlier off/on screenshots were identical. The pressed button
now updates immediately from the saved preference, and preference callbacks
also read that value rather than a potentially older SettingsValues snapshot.
Tests assert actual button activation and drawable activation on both phones.
The new A063 off/on icon regions differ by 615 pixels and the underline is
visibly present only when on. Eight focused unit tests pass; the deterministic
old-state failure is retained in `autocorrect-state-before.xml`.

### Independent hold delays and Enter popups (#2968, #2511, #2596)

`independent-longpress-<serial>/` passes on both phones. With letter delay set
to 700 ms, actual period popups and toolbar hold actions configured to 50 ms
fire before 600 ms; the toolbar release does not also dispatch a tap. Zero
inherits the original letter delay. Default behavior remains unchanged.
The Enter clipboard shortcut can be disabled while retaining emoji/navigation
popups and correct popup column counts. Clipboard popups now have a spoken
name instead of being announced as unknown. Four focused unit tests pass;
the three feature failures before implementation are retained in
`independent-longpress-before.xml` and `enter-clipboard-toggle-before.xml`.

The cumulative December 2 run passes **330 unit tests with zero failures or
errors** (`cumulative-unit-20261202.log`, archived JUnit XML in the matching
ZIP) and **all 8 physical regression methods on each phone**:
`cumulative-regression-<serial>-20261202/`. Both runners restore the original
IME/subtype/settings and remove all disposable packages without cleanup or
diagnostic errors.


### Personal dictionary backup and transactional restore (#2585, #1955, #1714)

Backup now optionally includes versioned personal dictionary records. Restore
merges exact word/locale/shortcut triples, preserves existing frequencies, and
rolls back only newly inserted rows on failure. Legacy archives still work
without a system dictionary provider. The original Samsung archive from #1714
was unavailable; its precise historical failure is not claimed reproduced.

Restore snapshots only replaced files, so unrelated files and absent backup
components survive, including aliased storage roots. Invalid settings and SQLite
input fail without erasing current data. Header and read-only integrity checks
prevent SQLiteOpenHelper from silently replacing corrupt input with an empty
database (`corrupt-backup-before.xml`). A valid database with the wrong schema
also proves rollback after personal dictionary insertion.

Sixteen focused tests and **346 cumulative unit tests** pass with zero failures
or errors (`cumulative-with-backup-unit.log`, archived XML in the matching ZIP).
**All 9 regression methods pass on both physical phones** in
`cumulative-with-backup-<serial>/`, with empty cleanup and diagnostic errors.
The focused `personal-backup-<serial>/` runs exercise actual ZIP restore,
repeated merge, failure preservation, restored long shortcut input, and the
backup checkbox UI. Only UUID-prefixed fixture words are exported; exact
inserted URIs are tracked and cleaned. Both actual device storage roots were
distinct; alias coverage is provided by unit tests.


### Separate gaps, top space and clipboard confirmation (#2741, #2958, #2273, #2241/#930)

`appearance-clipboard-<serial>/` passes both methods on both physical phones.
Actual key bounds prove horizontal and vertical gaps change independently.
Top padding adds up to one row above the keys without shrinking them; keys
remain touchable. The bottom-padding dialog reaches 1000%, with actual typing
at that value. Legacy gap values remain the fallback for each axis and each
orientation/fold variant. Clipboard and emoji layouts use the matching axis.

Actual cancel and Back preserve clipboard history; confirmation removes
unpinned history/current clipboard while keeping pinned entries. Both phones
had empty/text ClipData eligible for exact content restoration; the test
restores the saved ClipData in finally. URI/intent clipboard confirmation is
excluded from device tests to preserve grants. Six focused unit tests pass;
pre-implementation geometry failures are retained in `appearance-before.xml`.


### Additional practical options (#2878/#2615, #1654, #2559, #2486, #2750, #2419, #2684)

`additional-options-<serial>/` passes all 3 methods on both physical phones.
The production suggestion views reach 150% text size and 200% strip height;
the toolbar arrow has the configured side inset and still opens clipboard.
The symbols key displays 123 while preserving ABC and its switch code on the
symbols layout. A 600% split spacer retains positive key bounds and real typing.
A real vertical space swipe delivers exactly one Tab key-down event.

The production SQLite entry quota retains the newest unpinned entries and all
pinned entries, including with unlimited time retention. Removal waits while
the clipboard is visible. Repeat feedback suppression preserves initial and
long-press feedback. Unit tests and an on-device View probe check dispatch;
no subjective vibration-strength claim is made. Actual hold-delete still works.
The default for every new option preserves previous behavior.

Thirteen focused tests and **359 cumulative unit tests** pass, with zero
failures/errors (`cumulative-options-device-build.log`, XML archive
`cumulative-options-unit.zip`). Both focused device runs restore settings and
remove the disposable packages without cleanup or diagnostic errors.
