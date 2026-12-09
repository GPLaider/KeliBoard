/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.dictionary;

import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.net.Uri;
import android.provider.UserDictionary.Words;
import android.text.TextUtils;
import android.util.Pair;

import com.android.inputmethod.latin.BinaryDictionary;

import helium314.keyboard.latin.utils.Log;
import helium314.keyboard.latin.utils.ExecutorUtils;
import helium314.keyboard.latin.utils.SubtypeLocaleUtils;
import helium314.keyboard.latin.NgramContext;
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo;
import helium314.keyboard.latin.common.ComposedData;
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion;

import java.io.File;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An expandable dictionary that stores the words in the user dictionary provider into a binary
 * dictionary file to use it from native code.
 */
public class UserBinaryDictionary extends ExpandableBinaryDictionary {
    private static final String TAG = ExpandableBinaryDictionary.class.getSimpleName();

    // The user dictionary provider uses an empty string to mean "all languages".
    private static final String USER_DICTIONARY_ALL_LANGUAGES = "";
    private static final int HISTORICAL_DEFAULT_USER_DICTIONARY_FREQUENCY = 250;
    private static final int LATINIME_DEFAULT_USER_DICTIONARY_FREQUENCY = 160;
    // Shortcut frequency is 0~15, with 15 = whitelist. We don't want user dictionary entries
    // to auto-correct, so we set this to the highest frequency that won't, i.e. 14.
    private static final int USER_DICT_SHORTCUT_FREQUENCY = 14;

    private static final String[] PROJECTION_QUERY_WITH_SHORTCUT = new String[] {
            Words.WORD,
            Words.SHORTCUT,
            Words.FREQUENCY,
    };
    private static final String[] PROJECTION_QUERY_WITHOUT_SHORTCUT = new String[] {
            Words.WORD,
            Words.FREQUENCY,
    };

    private static final String NAME = "userunigram";

    private ContentObserver mObserver;
    // this really needs to be the locale string, as it interacts with system
    final private String mLocaleString;
    final private boolean mAlsoUseMoreRestrictiveLocales;
    // Native dictionaries (including external glide libraries) have a fixed 48-codepoint
    // target buffer and replace control chars like '\n' with U+FFFD. Keep longer and multiline
    // phrases outside that ABI and offer only exact shortcuts (#1485/#2407).
    private volatile Map<String, List<String>> mLongShortcutTargets = Collections.emptyMap();
    // Normalized lowercase digit-starting personal words and shortcuts (#1638).
    private volatile List<String> mDigitStartingEntries = Collections.emptyList();

    protected UserBinaryDictionary(final Context context, final Locale locale,
                                   final boolean alsoUseMoreRestrictiveLocales,
                                   final File dictFile, final String name) {
        super(context, getDictName(name, locale.stripExtensions(), dictFile),
                locale.stripExtensions(), TYPE_USER, dictFile);
        final String localeStr = mLocale.toString();
        if (SubtypeLocaleUtils.NO_LANGUAGE.equals(localeStr)) {
            // If we don't have a locale, insert into the "all locales" user dictionary.
            mLocaleString = USER_DICTIONARY_ALL_LANGUAGES;
        } else {
            mLocaleString = localeStr;
        }
        mAlsoUseMoreRestrictiveLocales = alsoUseMoreRestrictiveLocales;

        mObserver = new ContentObserver(null) {
            @Override
            public void onChange(final boolean self, final Uri uri) {
                setNeedsToRecreate();
                if (mObserver != null) {
                    reloadDictionaryIfRequired();
                }
            }
        };
        context.getContentResolver().registerContentObserver(Words.CONTENT_URI, true, mObserver);
        reloadDictionaryIfRequired();
    }

    public static UserBinaryDictionary getDictionary(
            final Context context, final Locale locale, final File dictFile, final String dictNamePrefix) {
        return new UserBinaryDictionary(context, locale, false, dictFile, dictNamePrefix + NAME);
    }

    @Override
    public synchronized void close() {
        if (mObserver != null) {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            mObserver = null;
        }
        super.close();
    }

    @Override
    public void loadInitialContentsLocked() {
        loadProviderContentsLocked(true);
    }

    @Override
    void loadBinaryDictionaryLocked() {
        super.loadBinaryDictionaryLocked();
        // A valid native cache does not contain the Java-only long phrases.
        loadProviderContentsLocked(false);
    }

    private void loadProviderContentsLocked(final boolean populateNative) {
        mLongShortcutTargets = Collections.emptyMap();
        final Pair<String, String[]> filter = providerLocaleFilter();
        try {
            addWordsFromProjectionLocked(PROJECTION_QUERY_WITH_SHORTCUT, filter.first, filter.second, populateNative);
        } catch (IllegalArgumentException e) {
            // Some providers do not implement the shortcut column.
            addWordsFromProjectionLocked(PROJECTION_QUERY_WITHOUT_SHORTCUT, filter.first, filter.second, populateNative);
        }
    }

    private Pair<String, String[]> providerLocaleFilter() {
        // Split the locale. For example "en" => ["en"], "de_DE" => ["de", "DE"],
        // "en_US_foo_bar_qux" => ["en", "US", "foo_bar_qux"] because of the limit of 3.
        // This is correct for locale processing. (well, and it sucks e.g. for sr-Latn, resp. sr__#Latn as string)
        // For this example, we'll look at the "en_US_POSIX" case.
        final String[] localeElements =
                TextUtils.isEmpty(mLocaleString) ? new String[] {} : mLocaleString.split("_", 3);
        final int length = localeElements.length;

        final StringBuilder request = new StringBuilder("(locale is NULL)");
        String localeSoFar = "";
        // At start, localeElements = ["en", "US", "POSIX"] ; localeSoFar = "" ;
        // and request = "(locale is NULL)"
        for (int i = 0; i < length; ++i) {
            // i | localeSoFar    | localeElements
            // 0 | ""             | ["en", "US", "POSIX"]
            // 1 | "en_"          | ["en", "US", "POSIX"]
            // 2 | "en_US_"       | ["en", "en_US", "POSIX"]
            localeElements[i] = localeSoFar + localeElements[i];
            localeSoFar = localeElements[i] + "_";
            // i | request
            // 0 | "(locale is NULL)"
            // 1 | "(locale is NULL) or (locale=?)"
            // 2 | "(locale is NULL) or (locale=?) or (locale=?)"
            request.append(" or (locale=?)");
        }
        // At the end, localeElements = ["en", "en_US", "en_US_POSIX"]; localeSoFar = en_US_POSIX_"
        // and request = "(locale is NULL) or (locale=?) or (locale=?) or (locale=?)"

        final String[] requestArguments;
        // If length == 3, we already have all the arguments we need (common prefix is meaningless inside variants)
        if (mAlsoUseMoreRestrictiveLocales && length > 0 && length < 3) {
            request.append(" or (locale like ?)");
            // The following creates an array with one more (null) position
            final String[] localeElementsWithMoreRestrictiveLocalesIncluded =
                    Arrays.copyOf(localeElements, length + 1);
            localeElementsWithMoreRestrictiveLocalesIncluded[length] =
                    localeElements[length - 1] + "_%";
            requestArguments = localeElementsWithMoreRestrictiveLocalesIncluded;
            // If for example localeElements = ["en"]
            // then requestArguments = ["en", "en_%"]
            // and request = (locale is NULL) or (locale=?) or (locale like ?)
            // If localeElements = ["en", "en_US"]
            // then requestArguments = ["en", "en_US", "en_US_%"]
        } else {
            requestArguments = localeElements;
        }
        return Pair.create(request.toString(), requestArguments);
    }

    @Override
    public void removeUnigramEntryDynamically(final String word) {
        super.removeUnigramEntryDynamically(word);
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute(() -> {
            final Pair<String, String[]> filter = providerLocaleFilter();
            final String[] args = Arrays.copyOf(filter.second, filter.second.length + 1);
            args[args.length - 1] = word;
            try {
                if (mContext.getContentResolver().delete(Words.CONTENT_URI,
                        "(" + filter.first + ") AND (" + Words.WORD + "=?)", args) > 0) {
                    setNeedsToRecreate();
                }
            } catch (SQLiteException | IllegalArgumentException | SecurityException e) {
                Log.w(TAG, "Could not remove the personal dictionary entry", e);
            }
        });
    }

    private void addWordsFromProjectionLocked(final String[] query, String request, final String[] requestArguments,
            final boolean populateNative)
            throws IllegalArgumentException {
        Cursor cursor = null;
        try {
            cursor = mContext.getContentResolver().query(
                    Words.CONTENT_URI, query, request, requestArguments, null);
            mLongShortcutTargets = readLongShortcutTargets(cursor, mLocale);
            mDigitStartingEntries = readDigitStartingEntries(cursor, mLocale);
            if (populateNative) addWordsLocked(cursor);
        } catch (final SQLiteException | SecurityException e) {
            Log.e(TAG, "SQLiteException in the remote User dictionary process.", e);
        } finally {
            try {
                if (null != cursor) cursor.close();
            } catch (final SQLiteException e) {
                Log.e(TAG, "SQLiteException in the remote User dictionary process.", e);
            }
        }
    }

    private static int scaleFrequencyFromDefaultToLatinIme(final int defaultFrequency) {
        // The default frequency for the user dictionary is 250 for historical reasons.
        // Latin IME considers a good value for the default user dictionary frequency
        // is about 160 considering the scale we use. So we are scaling down the values.
        if (defaultFrequency > Integer.MAX_VALUE / LATINIME_DEFAULT_USER_DICTIONARY_FREQUENCY) {
            return (defaultFrequency / HISTORICAL_DEFAULT_USER_DICTIONARY_FREQUENCY)
                    * LATINIME_DEFAULT_USER_DICTIONARY_FREQUENCY;
        }
        return (defaultFrequency * LATINIME_DEFAULT_USER_DICTIONARY_FREQUENCY)
                / HISTORICAL_DEFAULT_USER_DICTIONARY_FREQUENCY;
    }

    private void addWordsLocked(final Cursor cursor) {
        if (cursor == null) return;
        if (cursor.moveToFirst()) {
            final int indexWord = cursor.getColumnIndex(Words.WORD);
            final int indexShortcut = cursor.getColumnIndex(Words.SHORTCUT);
            final int indexFrequency = cursor.getColumnIndex(Words.FREQUENCY);
            while (!cursor.isAfterLast()) {
                final String word = cursor.getString(indexWord);
                final String shortcut = indexShortcut >= 0 ? cursor.getString(indexShortcut) : null;
                final int frequency = cursor.getInt(indexFrequency);
                final int adjustedFrequency = scaleFrequencyFromDefaultToLatinIme(frequency);
                // Safeguard against adding really long or multiline words to the native trie
                // (external glide libs replace '\n'/'\r' with U+FFFD, #2407).
                if (!TextUtils.isEmpty(word) && !requiresJavaShortcutTarget(word)) {
                    runGCIfRequiredLocked(true /* mindsBlockByGC */);
                    addUnigramLocked(word, adjustedFrequency, null /* shortcutTarget */,
                            0 /* shortcutFreq */, false /* isNotAWord */,
                            false /* isPossiblyOffensive */,
                            BinaryDictionary.NOT_A_VALID_TIMESTAMP);
                    if (!TextUtils.isEmpty(shortcut) && shortcut.codePointCount(0, shortcut.length()) <= MAX_WORD_LENGTH) {
                        runGCIfRequiredLocked(true /* mindsBlockByGC */);
                        addUnigramLocked(shortcut.toLowerCase(mLocale), adjustedFrequency, word,
                                USER_DICT_SHORTCUT_FREQUENCY, true /* isNotAWord */,
                                false /* isPossiblyOffensive */,
                                BinaryDictionary.NOT_A_VALID_TIMESTAMP);
                    }
                }
                cursor.moveToNext();
            }
        }
    }

    static boolean requiresJavaShortcutTarget(final String word) {
        return word.codePointCount(0, word.length()) > MAX_WORD_LENGTH
                || word.indexOf('\n') >= 0
                || word.indexOf('\r') >= 0;
    }

    static List<String> readDigitStartingEntries(final Cursor cursor, final Locale locale) {
        if (cursor == null) return Collections.emptyList();
        final int wordIndex = cursor.getColumnIndex(Words.WORD);
        final int shortcutIndex = cursor.getColumnIndex(Words.SHORTCUT);
        if (wordIndex < 0) return Collections.emptyList();
        final LinkedHashSet<String> entries = new LinkedHashSet<>();
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            final String word = cursor.getString(wordIndex);
            if (!TextUtils.isEmpty(word) && Character.isDigit(word.codePointAt(0))) {
                entries.add(word.toLowerCase(locale));
            }
            final String shortcut = shortcutIndex >= 0 ? cursor.getString(shortcutIndex) : null;
            if (!TextUtils.isEmpty(shortcut) && Character.isDigit(shortcut.codePointAt(0))) {
                entries.add(shortcut.toLowerCase(locale));
            }
        }
        return entries.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public boolean hasDigitPrefix(final String digits) {
        if (TextUtils.isEmpty(digits)) return false;
        final String lower = digits.toLowerCase(mLocale);
        for (final String entry : mDigitStartingEntries) {
            if (entry.startsWith(lower)) return true;
        }
        return false;
    }

    static Map<String, List<String>> readLongShortcutTargets(final Cursor cursor, final Locale locale) {
        if (cursor == null) return Collections.emptyMap();
        final int wordIndex = cursor.getColumnIndex(Words.WORD);
        final int shortcutIndex = cursor.getColumnIndex(Words.SHORTCUT);
        if (wordIndex < 0 || shortcutIndex < 0) return Collections.emptyMap();
        final Map<String, LinkedHashSet<String>> targets = new LinkedHashMap<>();
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            final String word = cursor.getString(wordIndex);
            final String shortcut = cursor.getString(shortcutIndex);
            if (TextUtils.isEmpty(word) || TextUtils.isEmpty(shortcut)
                    || !requiresJavaShortcutTarget(word)
                    || shortcut.codePointCount(0, shortcut.length()) > MAX_WORD_LENGTH) continue;
            targets.computeIfAbsent(shortcut.toLowerCase(locale), key -> new LinkedHashSet<>()).add(word);
        }
        final Map<String, List<String>> result = new LinkedHashMap<>();
        targets.forEach((key, words) -> result.put(key, Collections.unmodifiableList(new ArrayList<>(words))));
        return Collections.unmodifiableMap(result);
    }

    public static ArrayList<SuggestedWordInfo> filterNonExactShortcuts(
            final ArrayList<SuggestedWordInfo> suggestions) {
        if (suggestions != null) {
            suggestions.removeIf(info -> info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)
                    && !info.isExactMatch());
        }
        return suggestions;
    }

    @Override
    public ArrayList<SuggestedWordInfo> getSuggestions(final ComposedData composedData,
            final NgramContext ngramContext, final long proximityInfoHandle,
            final SettingsValuesForSuggestion settingsValuesForSuggestion, final int sessionId,
            final float weightForLocale, final float[] inOutWeightOfLangModelVsSpatialModel) {
        ArrayList<SuggestedWordInfo> suggestions = super.getSuggestions(composedData, ngramContext,
                proximityInfoHandle, settingsValuesForSuggestion, sessionId, weightForLocale,
                inOutWeightOfLangModelVsSpatialModel);
        if (composedData.mIsBatchMode) return suggestions;
        // Personal-dictionary shortcuts should only trigger on exact key matches, not fuzzy neighbors (#2510).
        suggestions = filterNonExactShortcuts(suggestions);
        final List<String> targets = mLongShortcutTargets.get(composedData.mTypedWord.toLowerCase(mLocale));
        if (targets == null) return suggestions;
        if (suggestions == null) suggestions = new ArrayList<>();
        for (final String word : targets) {
            suggestions.add(new SuggestedWordInfo(word, "", SuggestedWordInfo.MAX_SCORE - 1,
                    SuggestedWordInfo.KIND_SHORTCUT | SuggestedWordInfo.KIND_FLAG_EXACT_MATCH,
                    this, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE));
        }
        return suggestions;
    }
}
