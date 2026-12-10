# Security Policy

KeliBoard is an offline Android keyboard (`io.github.gplaider.keliboard`) that requests no internet permission, disables Android cloud backup (`android:allowBackup="false"`), and keeps settings, dictionaries, and learned words on-device.

## Supported Versions

Only the latest stable release is actively supported with security and privacy fixes.

| Version | Supported |
| --- | --- |
| 4.0.x (latest) | Yes |
| Earlier releases | No |

F-Droid verifies reproducible source builds and distributes the same developer-signed APK published on GitHub Releases. See [docs/release-signing.md](docs/release-signing.md) for certificate SHA-256 fingerprints and verification commands.

## Reporting a Vulnerability

Do not post exploit details, private user data, signing material, or sensitive proof-of-concept steps in a public issue.

GitHub Private Vulnerability Reporting is enabled on this repository. Please submit security or privacy reports privately through:

- **Private Security Advisory:** https://github.com/GPLaider/KeliBoard/security/advisories/new

If that flow is unavailable, open a minimal public issue stating only that you have a security report, along with:

- affected KeliBoard version
- install source (F-Droid, GitHub Release APK, or local build)
- Android version and device model
- short impact summary without exploit details

The maintainer will respond with a safe private contact path.

## Scope

In scope:

- leakage of typed text, passwords, sensitive clipboard entries (`EXTRA_IS_SENSITIVE`), or incognito input into logs, history, suggestions, or backups
- unintended network access or permission creep
- backup/restore or imported layout/dictionary parsing bugs that cause unsafe file writes or crashes exposing private input
- reproducible-build or APK release-signing mismatches

Out of scope:

- security properties of separately supplied third-party glide-typing libraries imported by the user
- unencrypted local ZIP backups after the user explicitly opts in and exports them outside KeliBoard
- platform or OEM Android IME framework vulnerabilities outside KeliBoard
