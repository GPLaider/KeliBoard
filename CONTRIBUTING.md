# AI / LLM Usage and Contribution Philosophy

**All contributions are welcome.**

Before labeling someone's work as "AI slop" or dismissing someone as a "meat proxy," I want to recognize the person behind the contribution. I welcome everyone who considers contributing because they are willing to share the burden of a problem someone else is experiencing.

I am genuinely curious about how future contributors approach problems, what tools they use, which AI models they prefer, and which agents they work with. I encourage you to share these details, not as a requirement, but because I would personally love to learn from your experience.

Regardless of which AI or tools you use, I will review and validate your contributions as a maintainer before taking the next steps. That is my responsibility.

In return, I would deeply appreciate it if you fulfilled your responsibility as a contributor by understanding your contribution, responding to feedback, and taking ownership of your work.

**The tools you use do not define your worth as a contributor. Your willingness to help and take responsibility does.**

Let's build something better together.

# Getting Started

KeliBoard is built with Gradle and the Android Gradle Plugin. To get started, install [Android Studio](https://developer.android.com/studio) and import the project from Version Control using the repository URL (`https://github.com/GPLaider/KeliBoard.git` or `git@github.com:GPLaider/KeliBoard.git`).
You can also use any other compatible IDE or work from the command line with `./gradlew`.

If you run into difficulties implementing a change, feel free to open an issue on [KeliBoard Issues](https://github.com/GPLaider/KeliBoard/issues) to discuss approaches and get pointers to the relevant code.

# About the Code

KeliBoard inherits much of its core input architecture from AOSP LatinIME, OpenBoard, and HeliBoard, alongside newer Kotlin and Jetpack Compose components. Because the codebase spans multiple generations of Android development, code styles vary across modules and some legacy Java files require extra care.

Key entry points:
* Layouts: stored in `app/src/main/assets/layouts`, parsed by `KeyboardParser` and `TextKeyData`
  * Popups: defined either in layout files or in `app/src/main/assets/locale_key_texts` (language-specific letter variations independent of layout)
* Touch and swipe input handling: `PointerTracker`
* Handling of keycode / text inputs: `InputLogic`
  * Call chain: `PointerTracker` -> `KeyboardActionListenerImpl` -> `LatinIME` -> `InputLogic`
* Suggestions: `DictionaryFacilitatorImpl`, `Suggest`, `InputLogic`, and `SuggestionStripView`
* Communication with the host app / text field: `RichInputConnection`
* IME lifecycle and editor events: `LatinIME`
* Settings: `SettingsValues`, `Settings`, and default values in `Defaults`

# Guidelines

Review bandwidth is finite, especially for large pull requests spanning hundreds of lines. Small, focused changes with clear reproduction and verification steps are much easier and faster to review.

Changes in core input components (`InputLogic`, `Suggest`, `RichInputConnection`) deserve extra care and real-device verification because IME behavior can vary across host apps and Android versions.

## Recommended

Before starting work on a large feature or behavioral change, check existing [KeliBoard Issues](https://github.com/GPLaider/KeliBoard/issues) or open a new issue to confirm the design fits the project.

When contributing to KeliBoard, please:
* Be careful when modifying core components to avoid regressions in other languages or host apps
* Make optional any behavior or UI adjustment that may not be wanted by every user
* Keep implementations simple and maintainable without unnecessary abstraction
* Avoid noticeable performance regressions on hot typing paths, including on older devices
* Reuse existing mechanisms rather than duplicating logic
* Keep changes localized to as few files as practical
* Open a draft PR early if you want feedback on an in-progress approach
* When fixing a bug without a linked issue, include clear reproduction steps (see [bug report template](.github/ISSUE_TEMPLATE/bug_report.md))
* If your contribution includes third-party code, cite the source and verify license compatibility with KeliBoard's GPL-3.0 license
* When a change fixes a bug reported on HeliBoard, link the HeliBoard issue in [CHANGELOG.md](CHANGELOG.md), not in commit messages, PR descriptions, or issue comments. GitHub turns those references into notifications on the HeliBoard issue, which adds work for its maintainers. Write "HeliBoard issue 1234" in commit messages instead.

Additional project principles:
* **APK size**: discuss significant binary or asset size increases before submitting; optional resources should stay importable where possible
* **Open source only**: do not bundle proprietary code or binary blobs; optional user-imported components (such as glide typing libraries) must remain opt-in
* **Privacy**: KeliBoard does not use the internet permission and does not send user data over the network

## Necessary

To keep code review effective, your pull request should:
- **Focus on a single topic**. Split unrelated fixes or features into separate PRs.
- **Include a clear description** explaining the problem, root cause, fix, and how you tested it.
- **Take ownership of your contribution** (see [AI_USAGE.md](AI_USAGE.md)): understand what you submit, respond to feedback, and feel free to share the approach, tools, or AI/agents you used.

Please leave dependency upgrades to maintainers unless a specific upgrade is required for your fix.

# Adding / Adjusting Layouts

See [layouts.md](layouts.md#adding-new-layouts--languages) for how to add or update keyboard layouts. Please follow existing popup-key conventions.

When editing existing layouts, preserve established muscle memory; when in doubt, add a new layout variant instead of changing a default layout.
`locale_key_texts` files should only contain letters that belong to the language, except for optional `more_popups_<...>.txt` files.

# Updating Emojis

See the make-emoji-keys tool [README](tools/make-emoji-keys/README.md).

# Translations

Translation updates and new language additions can be submitted via pull requests to `app/src/main/res/values-<locale>/strings.xml` or `fastlane/metadata/android/<locale>/`. Keep XML escaping valid and avoid introducing unrelated formatting diffs.

Releases use translations from the checked-out KeliBoard commit. Use the English files under `app/src/main/res/values/` as templates, preserve numbered format arguments, and register a new UI language in `app/src/main/res/xml/locales_config.xml`. Run `python3 tools/check_translations.py` from the repository root to check XML, format arguments and store text without network access. Include the locale and any screenshots of changed screens in the PR.

# Dictionaries

KeliBoard uses external dictionaries for most languages to keep APK size reasonable. Please submit general dictionary updates and wordlists to the shared [dictionaries repository](https://github.com/GPLaider/keliboard-dictionaries).

# Upstream review

The scheduled HeliBoard review proposes a [checkpoint](docs/upstream-review.md) in a draft PR. Check the linked diff for relevant fixes, attribution, compatibility and regression tests. Record the selection in the review and port selected changes separately. Merging the checkpoint advances tracking only. No workflow approves or merges PRs.

The weekly external link audit can also be run with `KELIBOARD_LIVE_LINKS=1 ./gradlew :app:testRunTestsUnitTest --tests '*XLinkTest'`. Ordinary builds verify local layout references without contacting external hosts.
