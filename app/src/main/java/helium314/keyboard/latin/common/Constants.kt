// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.common

object Links {
    const val DICTIONARY_URL = "https://github.com/GPLaider/keliboard-dictionaries"
    const val DICTIONARY_DOWNLOAD_BASE = "https://raw.githubusercontent.com/GPLaider/keliboard-dictionaries/main/"
    const val UPSTREAM_DOWNLOAD_BASE = "https://codeberg.org/Helium314/aosp-dictionaries/raw/branch/main/"
    const val DICTIONARY_EMOJI_CLDR_SUFFIX = "emoji_cldr_signal_dictionaries/"
    const val DICTIONARY_EMOJI_BROWSE_URL = "$DICTIONARY_URL/tree/main/$DICTIONARY_EMOJI_CLDR_SUFFIX"
    const val GITHUB = "https://github.com/GPLaider/KeliBoard"
    const val LICENSE = "$GITHUB/blob/main/LICENSE"
    const val WIKI_URL = "$GITHUB/blob/main/README.md"
    const val LAYOUT_WIKI_URL = "$GITHUB/blob/main/layouts.md"
    const val CUSTOM_LAYOUTS = "$GITHUB/blob/main/layouts.md"
    const val CUSTOM_COLORS = "$GITHUB/blob/main/README.md#core-features"
    const val GESTURE_DATA_VIDEO_PEERTUBE = "https://makertube.net/w/cQECfDkuLGR9eUQquUEo4K"
    const val GESTURE_DATA_VIDEO_YOUTUBE = "https://youtu.be/CyjumVTWtJA"
    private const val UPSTREAM_GESTURE_DATA_WIKI = "https://github.com/HeliBorg/HeliBoard/wiki"
    const val GESTURE_DATA_WIKI = "$UPSTREAM_GESTURE_DATA_WIKI/Tutorial:-How-to-Contribute-Gesture-Data"
    const val BACKGROUND_GESTURE_DATA_VIDEO_PEERTUBE = "https://makertube.net/w/pPywMiF7kjumFfMrQKHzoU"
    const val BACKGROUND_GESTURE_DATA_VIDEO_YOUTUBE = "https://youtu.be/VJLzVEhY2PY"
    const val BACKGROUND_GESTURE_DATA_WIKI = "$UPSTREAM_GESTURE_DATA_WIKI/Background-Gesture-Data-Gathering"
    const val SWIPE_O_SCOPE = "https://codeberg.org/eclexic/swipe-o-scope"
    const val COMMUNITY_LINKS = "$GITHUB/issues"
}

val combiningRange = 0x300..0x35b
