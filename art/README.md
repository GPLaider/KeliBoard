# KeliBoard Brand & Icon Assets

This directory contains the canonical logo and favicon assets for KeliBoard.

## Files

- `logo/keliboard-logo-1024.png` — `1024×1024` full-bleed square master logo (PNG RGBA, matte charcoal `#101010` background).
- `logo/keliboard-logo-512.png` — `512×512` full-bleed square logo (PNG RGBA, also used as the F-Droid / Fastlane store icon at `fastlane/metadata/android/en-US/images/icon.png`).
- `logo/favicon-64.png` — `64×64` rounded-square PNG favicon.
- `logo/favicon.ico` — Multi-resolution Windows/web favicon (`16×16`, `32×32`, `48×48`, `64×64`).

## Android Launcher Icons

The Android adaptive and legacy launcher icons are stored in `app/src/main/res/`:

- `drawable/ic_launcher_background.xml` — Solid `#101010` full-bleed adaptive icon background.
- `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png` — Adaptive icon foreground (`108`–`432 px`) with the matte PBT keycap centered inside the `66dp` safe zone and smoothly feathered outer alpha for launcher parallax.
- `drawable/ic_launcher_monochrome.xml` — Android 13+ themed monochrome vector silhouette.
- `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` — Legacy squircle launcher icon (`48`–`192 px`).
- `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_round.png` — Legacy round launcher icon (`48`–`192 px`).
