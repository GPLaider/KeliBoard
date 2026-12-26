// SPDX-License-Identifier: GPL-3.0-only
package io.github.gplaider.keliboard.imesmoke;

import static org.junit.Assert.*;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.text.Editable;
import android.view.KeyEvent;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TestWatcher;
import org.junit.runner.Description;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
public final class ImeRegressionTest {
    private static final long TIMEOUT = 15000;
    private static final String FIXTURE = "io.github.gplaider.keliboard.imesmoke";
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private final String target = InstrumentationRegistry.getArguments().getString("targetPackage");
    @Rule public TestWatcher failureEvidence = new TestWatcher() {
        @Override protected void failed(Throwable error, Description description) {
            try { evidence("99-" + description.getMethodName()); }
            catch (Exception captureError) { android.util.Log.e("ImeSmoke", "Evidence capture failed", captureError); }
        }
    };

    private void step(String text) {
        Bundle status = new Bundle(); status.putString("stream", "[IME REGRESSION] " + text + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
    }

    private void evidence(String name) throws Exception {
        String run = InstrumentationRegistry.getArguments().getString("evidenceRun");
        assertTrue(run != null && run.matches("[0-9a-f]{32}"));
        File directory = new File(context.getExternalFilesDir(null), "evidence/" + run);
        assertTrue(directory.isDirectory() || directory.mkdirs());
        device.dumpWindowHierarchy(new File(directory, name + ".xml"));
        assertTrue(device.takeScreenshot(new File(directory, name + ".png")));
        ArrayList<String> events = new ArrayList<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            events.addAll(EditorActivity.connectionEvents);
            for (KeyEvent event : EditorActivity.keyDownEvents) events.add("keyDown code=" + event.getKeyCode()
                    + " meta=" + event.getMetaState() + " time=" + event.getEventTime());
        });
        try (FileWriter writer = new FileWriter(new File(directory, name + "-input-connection.txt"))) {
            for (String event : events) writer.write(event + "\n");
        }
    }

    private void scenario(String name) {
        step("Prepare " + name);
        device.pressHome();
        assertTrue(device.wait(Until.gone(By.res(FIXTURE, "smoke_editor")), TIMEOUT));
        context.startActivity(new Intent().setComponent(new ComponentName(target,
                "helium314.keyboard.latin.RegressionSetupActivity"))
                .putExtra("scenario", name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        UiObject2 editor = device.wait(Until.findObject(By.res(FIXTURE, "smoke_editor").focused(true)), TIMEOUT);
        assertNotNull("Regression editor missing for " + name, editor);
        if (!name.startsWith("recapitalize-")) editor.click();
    }

    private UiObject2 key(String label) {
        UiObject2 key = device.wait(Until.findObject(By.pkg(target).clazz("helium314.keyboard.keyboard.Key").desc(Pattern.compile(
                Pattern.quote(label), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE))), TIMEOUT);
        assertNotNull("Visible keyboard key missing: " + label, key);
        return key;
    }

    private UiObject2 toolbarKey(String name) throws Exception {
        Context keyboardContext = context.createPackageContext(target, 0);
        int id = keyboardContext.getResources().getIdentifier(name, "string", target);
        assertTrue("Toolbar label resource missing: " + name, id != 0);
        UiObject2 button = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.ImageButton")
                .desc(keyboardContext.getString(id))), TIMEOUT);
        assertNotNull("Toolbar action missing: " + name, button);
        return button;
    }

    private Bundle dictionaryFixture(String method) {
        return context.getContentResolver().call(Uri.parse("content://" + target + ".regressiondictionary"), method, null, null);
    }

    private Rect keyBounds(int code) {
        return keyBounds(Integer.toString(code));
    }

    private Rect keyBounds(String code) {
        Bundle result = context.getContentResolver().call(Uri.parse("content://" + target + ".regressiondictionary"),
                "key-bounds", code, null);
        assertNotNull("Keyboard geometry unavailable for " + code, result);
        int[] bounds = result.getIntArray("bounds");
        assertNotNull("Key is unavailable in the current layout: " + code, bounds);
        return new Rect(bounds[0], bounds[1], bounds[0] + bounds[2], bounds[1] + bounds[3]);
    }

    private void tapCode(int code) {
        Rect bounds = keyBounds(code);
        assertTrue(device.click(bounds.centerX(), bounds.centerY()));
        device.waitForIdle();
    }

    private String keyboardString(String name) throws Exception {
        Context keyboardContext = context.createPackageContext(target, 0);
        int id = keyboardContext.getResources().getIdentifier(name, "string", target);
        assertTrue("Keyboard string missing: " + name, id != 0);
        return keyboardContext.getString(id);
    }

    private void text(String expected) {
        assertTrue("Expected actual editor text: " + expected, device.wait(Until.hasObject(
                By.res(FIXTURE, "smoke_editor").text(expected)), TIMEOUT));
    }

    private void touch(int action, long downTime, float x, float y) {
        MotionEvent event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            assertTrue(InstrumentationRegistry.getInstrumentation().getUiAutomation().injectInputEvent(event, true));
        } finally { event.recycle(); }
    }

    private void holdInPlace(String label) {
        Rect bounds = key(label).getVisibleBounds();
        long down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, down, bounds.centerX(), bounds.centerY());
        try {
            SystemClock.sleep(900);
        } finally {
            touch(MotionEvent.ACTION_UP, down, bounds.centerX(), bounds.centerY());
        }
    }

    private void holdAndVerify(String label, String expected) {
        holdInPlace(label);
        text(expected);
        step("PASS hold " + label + " -> " + expected);
    }

    private void holdAllAndVerify(String[][] cases) {
        StringBuilder expected = new StringBuilder();
        for (String[] item : cases) {
            expected.append(item[1]);
            holdAndVerify(item[0], expected.toString());
        }
    }

    // KeliBoard #20. Lift in place so no slide can override the default popup.
    @Test public void longPressUsesLanguageOrder() throws Exception {
        String[][] cases = {{"pl", "s", "ś"}, {"cs", "s", "š"}, {"de", "s", "ß"},
                {"de-DE", "u", "7"}, {"en", "s", "#"}, {"ko", "ㅂ", "ㅃ"},
                {"it", "e", "è"}, {"vi", "d", "đ"}, {"vi", "e", "è"}, {"ar", "ق", "ڨ"}};
        for (String[] item : cases) {
            scenario("hold-" + item[0]);
            device.waitForIdle();
            holdInPlace(item[1]);
            text(item[2]);
            evidence("hold-" + item[0] + ("vi".equals(item[0]) ? "-" + item[1] : ""));
            step("PASS " + item[0] + " " + item[1] + " -> " + item[2]);
        }
    }

    private void popup(String source, String description) throws Exception {
        Rect bounds = key(source).getVisibleBounds();
        long down = SystemClock.uptimeMillis();
        float x = bounds.exactCenterX(), y = bounds.exactCenterY();
        touch(MotionEvent.ACTION_DOWN, down, x, y);
        boolean released = false;
        try {
            UiObject2 choice = device.wait(Until.findObject(By.pkg(target).desc(description)), TIMEOUT);
            assertNotNull("Long press popup missing: " + description, choice);
            Rect popup = choice.getVisibleBounds();
            x = popup.exactCenterX(); y = popup.exactCenterY();
            touch(MotionEvent.ACTION_MOVE, down, x, y);
            touch(MotionEvent.ACTION_UP, down, x, y);
            released = true;
        } finally {
            if (!released) {
                evidence("98-popup-not-selected");
                touch(MotionEvent.ACTION_CANCEL, down, x, y);
            }
        }
    }

    private UiObject2 shiftKey() throws Exception {
        Pattern descriptions = Pattern.compile(Pattern.quote(keyboardString("spoken_description_shift")) + "|"
                + Pattern.quote(keyboardString("spoken_description_shiftmode_on")) + "|"
                + Pattern.quote(keyboardString("spoken_description_shiftmode_locked")),
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        UiObject2 button = device.wait(Until.findObject(By.pkg(target).clazz("helium314.keyboard.keyboard.Key")
                .desc(descriptions)), TIMEOUT);
        assertNotNull("Shift key missing", button);
        return button;
    }

    private void selectedEditorState(String expected, int anchor, int focus) {
        final String[] actual = {null};
        final int[] selection = {-1, -1};
        long deadline = SystemClock.uptimeMillis() + TIMEOUT;
        do {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                actual[0] = EditorActivity.currentEditor.getText().toString();
                selection[0] = EditorActivity.currentEditor.getSelectionStart();
                selection[1] = EditorActivity.currentEditor.getSelectionEnd();
            });
            if (expected.equals(actual[0]) && selection[0] == anchor && selection[1] == focus) break;
            SystemClock.sleep(20);
        } while (SystemClock.uptimeMillis() < deadline);
        assertEquals("Recapitalized editor buffer", expected, actual[0]);
        assertEquals("Selection anchor", anchor, selection[0]);
        assertEquals("Selection focus", focus, selection[1]);
    }

    @Test public void capitalizationAfterSymbolsPunctuationAndEnterWorks() throws Exception {
        scenario("autocap-multiline");
        assertTrue("Initial CAP_SENTENCES field must be auto-shifted",
                dictionaryFixture("keyboard-shift-state").getBoolean("isAutoShifted"));
        key("b").click(); key("l").click(); key("a").click();
        key(keyboardString("spoken_description_space")).click();
        text("Bla ");

        key(keyboardString("spoken_description_to_symbol")).click();
        key("!").click();
        key(keyboardString("spoken_description_return")).click();
        Bundle afterBangEnter = dictionaryFixture("keyboard-shift-state");
        assertTrue("Keyboard must return to alphabet after '!'+Enter", afterBangEnter.getBoolean("isAlphabet"));
        assertTrue("Keyboard must be auto-shifted after '!'+Enter (#2873)", afterBangEnter.getBoolean("isAutoShifted"));
        evidence("52-autocap-after-bang-enter");

        key("h").click();
        final String[] buffer = {""};
        long deadline = SystemClock.uptimeMillis() + TIMEOUT;
        do {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    buffer[0] = EditorActivity.currentEditor.getText().toString());
            if ("Bla !\nH".equals(buffer[0])) break;
            SystemClock.sleep(20);
        } while (SystemClock.uptimeMillis() < deadline);
        assertEquals("Next letter after '!'+Enter must be uppercase (#2873)", "Bla !\nH", buffer[0]);

        key(keyboardString("spoken_description_to_symbol")).click();
        key("?").click();
        key(keyboardString("spoken_description_return")).click();
        assertTrue("Keyboard must be auto-shifted after '?'+Enter",
                dictionaryFixture("keyboard-shift-state").getBoolean("isAutoShifted"));
        key("a").click();
        deadline = SystemClock.uptimeMillis() + TIMEOUT;
        do {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    buffer[0] = EditorActivity.currentEditor.getText().toString());
            if ("Bla !\nH?\nA".equals(buffer[0])) break;
            SystemClock.sleep(20);
        } while (SystemClock.uptimeMillis() < deadline);
        assertEquals("Second sentence after '?'+Enter must also be uppercase", "Bla !\nH?\nA", buffer[0]);
        evidence("53-autocap-after-question-enter");
        step("PASS #2873: returning from symbols via Enter restores auto-capitalisation and types uppercase");
    }

    @Test public void emojiSearchUpdatesRecentsAndDoesNotWarpCustomBackground() throws Exception {
        Bundle dict = dictionaryFixture("seed-emoji-dict");
        assertTrue("Tiny v202 emoji dictionary must load cleanly", dict.getBoolean("valid"));
        assertTrue("Emoji dictionary locale must be discovered", dict.getInt("localesCount") >= 1);
        dictionaryFixture("seed-custom-background");
        dictionaryFixture("seed-recent-fire");
        try {
            scenario("emoji-search-bg");
            key("q");
            key(keyboardString("spoken_description_emoji")).click();
            assertNotNull("Recents tab must show seeded fire emoji",
                    device.wait(Until.findObject(By.pkg(target).desc("\uD83D\uDD25")), TIMEOUT));
            UiObject2 searchKey = key(keyboardString("spoken_description_search"));
            searchKey.click();

            UiObject2 searchTitle = device.wait(Until.findObject(By.pkg(target).text(keyboardString("emoji_search_title"))), TIMEOUT);
            assertNotNull("Emoji search activity did not open", searchTitle);
            key("s").click(); key("m").click(); key("i").click(); key("l").click(); key("e").click();
            UiObject2 smileEmoji = device.wait(Until.findObject(By.pkg(target).desc("\uD83D\uDE00")), TIMEOUT);
            assertNotNull("Expected grinning face emoji in search results", smileEmoji);
            evidence("54-emoji-search-solid-strip-and-custom-bg");

            // Verify the 2-row emoji search strip is a uniform solid background (not the squished RGB custom bitmap),
            // while the main keyboard below still renders the custom RGB background bands intact.
            Rect emojiKeyBounds = smileEmoji.getVisibleBounds();
            Rect qBounds = key("q").getVisibleBounds();
            Rect spaceBounds = key(keyboardString("spoken_description_space")).getVisibleBounds();
            Bitmap shot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            assertNotNull(shot);
            try {
                int sampleX = Math.min(shot.getWidth() - 40, emojiKeyBounds.right + 120);
                int stripTopY = emojiKeyBounds.top + 20;
                int stripBottomY = Math.min(qBounds.top - 120, emojiKeyBounds.bottom + 80);
                int stripTopColor = shot.getPixel(sampleX, stripTopY);
                int stripBottomColor = shot.getPixel(sampleX, stripBottomY);
                assertTrue("Emoji search strip top/bottom must be uniform solid color, not squished RGB bands: top="
                        + Integer.toHexString(stripTopColor) + " bottom=" + Integer.toHexString(stripBottomColor),
                        Math.abs(Color.red(stripTopColor) - Color.red(stripBottomColor)) < 15
                                && Math.abs(Color.green(stripTopColor) - Color.green(stripBottomColor)) < 15
                                && Math.abs(Color.blue(stripTopColor) - Color.blue(stripBottomColor)) < 15);
                int topKeyBg = shot.getPixel(Math.max(4, qBounds.left + 4), Math.max(4, qBounds.top + 4));
                int bottomKeyBg = shot.getPixel(Math.max(4, spaceBounds.left - 20), Math.min(shot.getHeight() - 4, spaceBounds.bottom - 8));
                assertTrue("Main keyboard top band must still show custom red background: " + Integer.toHexString(topKeyBg),
                        Color.red(topKeyBg) > Color.blue(topKeyBg) + 80);
                assertTrue("Main keyboard bottom band must still show custom blue background: " + Integer.toHexString(bottomKeyBg),
                        Color.blue(bottomKeyBg) > Color.red(bottomKeyBg) + 80);
            } finally {
                shot.recycle();
            }

            smileEmoji.click();
            assertTrue("EmojiSearchActivity must finish after picking emoji",
                    device.wait(Until.gone(By.pkg(target).text(keyboardString("emoji_search_title"))), TIMEOUT));
            text("\uD83D\uDE00");
            assertTrue("Emoji palette must reappear after emoji search selection (#2802)",
                    device.wait(Until.hasObject(By.res(target, "emoji_pager")), TIMEOUT));
            assertNotNull("Newly picked emoji must appear immediately on the Recents tab (#2883)",
                    device.wait(Until.findObject(By.pkg(target).desc("\uD83D\uDE00")), TIMEOUT));
            Bundle afterPick = dictionaryFixture("background-and-emoji-state");
            assertTrue("Keyboard must remain shown after emoji search (#2802)", afterPick.getBoolean("isInputViewShown"));
            assertEquals("EMOJI", afterPick.getString("switchState"));
            ArrayList<String> recents = afterPick.getStringArrayList("recentEmojis");
            assertNotNull(recents);
            assertEquals("Picked emoji must be persisted first in RecentEmojis (#2883)", "\uD83D\uDE00", recents.get(0));
            assertTrue("Previous recent emoji must remain preserved", recents.contains("\uD83D\uDD25"));
            evidence("55-emoji-search-recents-updated");

            // Incognito host editor (IME_FLAG_NO_PERSONALIZED_LEARNING) must still insert emoji without leaking to RecentEmojis.
            dictionaryFixture("clear-recent-emojis");
            scenario("emoji-search-incognito");
            key("q");
            key(keyboardString("spoken_description_emoji")).click();
            key(keyboardString("spoken_description_search")).click();
            assertNotNull(device.wait(Until.findObject(By.pkg(target).text(keyboardString("emoji_search_title"))), TIMEOUT));
            key("f").click(); key("i").click(); key("r").click(); key("e").click();
            UiObject2 fireEmoji = device.wait(Until.findObject(By.pkg(target).desc("\uD83D\uDD25")), TIMEOUT);
            assertNotNull(fireEmoji);
            fireEmoji.click();
            assertTrue(device.wait(Until.gone(By.pkg(target).text(keyboardString("emoji_search_title"))), TIMEOUT));
            text("\uD83D\uDD25");
            Bundle afterIncognito = dictionaryFixture("background-and-emoji-state");
            assertTrue("Keyboard must remain shown after incognito emoji search", afterIncognito.getBoolean("isInputViewShown"));
            ArrayList<String> incognitoRecents = afterIncognito.getStringArrayList("recentEmojis");
            assertTrue("Incognito editor must not persist searched emoji to RecentEmojis: " + incognitoRecents,
                    incognitoRecents == null || incognitoRecents.isEmpty());
            evidence("56-emoji-search-incognito-no-leak");
            step("PASS #2781/#2802/#2883: solid emoji search strip preserves main custom RGB background, broadcast commits emoji, recents update immediately and respect incognito");
        } finally {
            dictionaryFixture("clear-recent-emojis");
            dictionaryFixture("cleanup");
        }
    }

    @Test public void symbolUtilityKeysCanBeHiddenWithoutMovingTheSpacebar() throws Exception {
        scenario("utility-keys-hidden");
        Rect alphabet = key(keyboardString("spoken_description_space")).getVisibleBounds();
        key(keyboardString("spoken_description_to_symbol")).click();
        Rect symbols = key(keyboardString("spoken_description_space")).getVisibleBounds();
        assertEquals("Spacebar horizontal bounds", alphabet.left, symbols.left);
        assertEquals("Spacebar width", alphabet.width(), symbols.width());
        assertFalse(dictionaryFixture("utility-key-state").getBoolean("numpad"));
        assertFalse(dictionaryFixture("utility-key-state").getBoolean("dpad"));
        key("!").click(); key(keyboardString("spoken_description_space")).click(); text("! ");
        evidence("48-symbols-utility-keys-hidden");

        scenario("utility-keys-default");
        key(keyboardString("spoken_description_to_symbol")).click();
        assertTrue(dictionaryFixture("utility-key-state").getBoolean("numpad"));
        assertTrue(dictionaryFixture("utility-key-state").getBoolean("dpad"));
        evidence("49-symbols-utility-keys-default");
        openSetting("show_numpad_key"); // Toggle the actual search result, rather than changing test preferences.
        assertFalse("Settings toggle must save immediately", dictionaryFixture("utility-key-state").getBoolean("numpadPreference"));
        resumeEditor();
        key(keyboardString("spoken_description_to_symbol")).click();
        assertFalse(dictionaryFixture("utility-key-state").getBoolean("numpad"));
        assertTrue(dictionaryFixture("utility-key-state").getBoolean("dpad"));
        evidence("50-numpad-hidden-from-settings");
        openSetting("show_numpad_key");
        assertTrue(dictionaryFixture("utility-key-state").getBoolean("numpadPreference"));
        resumeEditor();
        key(keyboardString("spoken_description_to_symbol")).click();
        assertTrue(dictionaryFixture("utility-key-state").getBoolean("numpad"));
        step("PASS #2826/#2796: stable spacebar with utilities hidden; independent numpad setting saves and rebuilds layout");
    }

    private void resumeEditor() {
        context.startActivity(new Intent(context, EditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        UiObject2 editor = device.wait(Until.findObject(By.res(FIXTURE, "smoke_editor").focused(true)), TIMEOUT);
        assertNotNull(editor); editor.click();
        key("q");
    }

    private void openFreshSmokeEditor() {
        // Open a new blank smoke fixture editor without changing settings or replaying the scenario.
        context.startActivity(new Intent(context, EditorActivity.class)
                .putExtra("plainText", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        UiObject2 editor = device.wait(Until.findObject(By.res(FIXTURE, "smoke_editor").focused(true)), TIMEOUT);
        assertNotNull("Fresh smoke fixture editor missing", editor);
        editor.click();
        key("q");
        text("");
    }

    private void physicalKey(int action, int code, int meta, int repeat) {
        long time = SystemClock.uptimeMillis();
        KeyEvent event = new KeyEvent(time, time, action, code, repeat, meta,
                android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
        assertTrue(InstrumentationRegistry.getInstrumentation().getUiAutomation().injectInputEvent(event, true));
    }

    @Test public void ctrlPeriodOpensEmojiWithoutTypingAPeriod() throws Exception {
        for (int metaCode : new int[]{KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT}) {
            scenario("physical-emoji"); key("q").click(); text("q");
            int meta = KeyEvent.META_CTRL_ON | (metaCode == KeyEvent.KEYCODE_CTRL_LEFT
                    ? KeyEvent.META_CTRL_LEFT_ON : KeyEvent.META_CTRL_RIGHT_ON);
            physicalKey(KeyEvent.ACTION_DOWN, metaCode, meta, 0);
            try {
                physicalKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, meta, 0);
                assertTrue("Ctrl + period must show the real emoji palette", device.wait(
                        Until.hasObject(By.res(target, "emoji_pager")), TIMEOUT));
                physicalKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, meta, 1);
            } finally {
                physicalKey(KeyEvent.ACTION_UP, metaCode, 0, 0);
                physicalKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, 0, 0);
            }
            text("q");
            assertTrue(device.hasObject(By.res(target, "emoji_pager")));
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> assertTrue(
                    "The shortcut period must not reach the editor", EditorActivity.keyDownEvents.stream()
                            .noneMatch(event -> event.getKeyCode() == KeyEvent.KEYCODE_PERIOD)));
            evidence(metaCode == KeyEvent.KEYCODE_CTRL_LEFT ? "51-physical-ctrl-left-emoji" : "52-physical-ctrl-right-emoji");
        }
        step("PASS #2879 workaround: injected Ctrl-left/right + period opens emoji, consumes period and ignores repeats; system-reserved Win chord remains unavailable");
    }

    @Test public void backwardSelectedTextRecapitalizesWithoutLosingItsRange() throws Exception {
        for (boolean unicode : new boolean[]{false, true}) {
            scenario(unicode ? "recapitalize-backward-unicode" : "recapitalize-backward");
            String initial = unicode ? "stra\u00dfe" : "hello world";
            shiftKey(); // Wait until the IME is connected before making a backward selection.
            final int anchor = 4 + initial.length();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    EditorActivity.currentEditor.setSelection(anchor, 4));
            Bundle range;
            long deadline = SystemClock.uptimeMillis() + TIMEOUT;
            do {
                range = dictionaryFixture("selection-state");
                if (range.getInt("anchor") == anchor && range.getInt("focus") == 4) break;
                SystemClock.sleep(20);
            } while (SystemClock.uptimeMillis() < deadline);
            assertEquals("IME must observe the backward selection before Shift", anchor, range.getInt("anchor"));
            assertEquals(4, range.getInt("focus"));
            selectedEditorState("pre " + initial + " post", 4 + initial.length(), 4);
            evidence(unicode ? "45-backward-unicode-initial" : "43-backward-initial");
            String[] replacements = unicode ? new String[]{"Stra\u00dfe", "STRASSE", "stra\u00dfe"}
                    : new String[]{"Hello World", "HELLO WORLD", "hello world"};
            for (String replacement : replacements) {
                shiftKey().click();
                selectedEditorState("pre " + replacement + " post", 4 + replacement.length(), 4);
            }
            evidence(unicode ? "46-backward-unicode-cycled" : "44-backward-cycled");
        }
        step("PASS #2094 follow-up: actual backward selections cycle case, retain direction and surrounding text, and track Unicode expansion");
    }

    @Test public void forwardInitialSelectionStillRecapitalizes() throws Exception {
        scenario("recapitalize-forward");
        selectedEditorState("pre hello world post", 4, 15);
        for (String replacement : new String[]{"Hello World", "HELLO WORLD", "hello world"}) {
            shiftKey().click();
            selectedEditorState("pre " + replacement + " post", 4, 15);
        }
        evidence("47-forward-initial-selection");
        step("PASS existing #2094: ordinary forward selection present at input start remains functional");
    }

    @Test public void unicodePopupKeepsItsComposition() throws Exception {
            scenario("unicode-popup");
            popup("し", "しゃ");
            text("しゃ");
            final int[] composition = {-1, -1};
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                Editable editable = EditorActivity.currentEditor.getText();
                composition[0] = BaseInputConnection.getComposingSpanStart(editable);
                composition[1] = BaseInputConnection.getComposingSpanEnd(editable);
            });
            assertEquals("Unicode popup must keep its composing region", 0, composition[0]);
            assertEquals(2, composition[1]);
            key("い").click(); text("しゃい");
            evidence("11-unicode-popup");
            step("PASS #2917: real kana popup remains composing and accepts continuation");
    }

    @Test public void pinyinPopupToneMarksCanBeEntered() throws Exception {
        scenario("pinyin-popups");
        popup("u", "ǚ"); text("ǚ");
        popup("e", "ê̄"); text("ǚê̄");
        evidence("22-pinyin-popup-tones");
        step("PASS #2867: actual Pinyin popup touches enter precomposed and combining tone marks");
    }

    @Test public void azerbaijaniPrimaryLettersAreAvailable() throws Exception {
            scenario("azerbaijani");
            for (String letter : new String[]{"ü", "ö", "ğ", "ı", "ə", "ç", "ş"}) key(letter).click();
            text("üöğıəçş");
            evidence("12-azerbaijani");
            step("PASS #2957: all missing Azerbaijani letters are available as primary keys");
    }

    @Test public void longPersonalDictionaryShortcutPreservesTheEntirePhrase() throws Exception {
        String phrase = "KeliBoard regression phrase with more than forty-eight characters.\nSecond line.";
        String shortcut = "qzxqzx";
        Uri fixtureProvider = Uri.parse("content://" + target + ".regressiondictionary");
        Bundle seeded = context.getContentResolver().call(fixtureProvider, "seed-long-shortcut", null, null);
        assertNotNull("Test dictionary entry was not inserted", seeded);
        try {
            scenario("long-shortcuts");
            for (char letter : shortcut.toCharArray()) key(String.valueOf(letter)).click();
            // The strip visually ellipsizes long phrases but keeps the complete accessible label.
            UiObject2 suggestion = device.wait(Until.findObject(By.pkg(target).desc(phrase)), TIMEOUT);
            assertNotNull("Long personal dictionary phrase must be suggested", suggestion);
            suggestion.click();
            assertTrue(device.wait(Until.hasObject(By.res(FIXTURE, "smoke_editor")
                    .textStartsWith("KeliBoard regression phrase")), TIMEOUT));
            // A single-line field flattens newlines in accessibility text. Check its actual buffer.
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    assertEquals(phrase, EditorActivity.currentEditor.getText().toString()));
            evidence("15-long-personal-shortcut");
            step("PASS #1673: actual provider shortcut expands beyond 48 characters, preserving newline");
        } finally {
            assertEquals("Remove only the fixture's dictionary row", 1,
                    context.getContentResolver().call(fixtureProvider, "cleanup", null, null).getInt("removed"));
        }
    }

    @Test public void personalDictionaryBackupRestoresWordsAndPreservesFiles() throws Exception {
        Bundle restored = dictionaryFixture("prepare-personal-backup");
        try {
            assertTrue(restored.getBoolean("roundTrip"));
            assertTrue(restored.getBoolean("fileRollback"));
            assertEquals(3, restored.getInt("restored"));
            step("Backup merge and file rollback pass; Android storage roots alias=" + restored.getBoolean("storageRootsAlias"));
            scenario("long-shortcuts");
            for (char letter : "qzxqzx".toCharArray()) key(String.valueOf(letter)).click();
            String phrase = restored.getString("phrase");
            UiObject2 suggestion = device.wait(Until.findObject(By.pkg(target).desc(phrase)), TIMEOUT);
            assertNotNull("Restored personal shortcut must be offered by the real IME", suggestion);
            suggestion.click();
            assertTrue(device.wait(Until.hasObject(By.res(FIXTURE, "smoke_editor")
                    .textStartsWith("KeliBoard backup regression")), TIMEOUT));
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    assertEquals(phrase, EditorActivity.currentEditor.getText().toString()));
            evidence("26-personal-dictionary-backup");
            context.startActivity(new Intent().setComponent(new ComponentName(target,
                    "helium314.keyboard.settings.SettingsActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            device.waitForIdle();
            UiObject2 search = device.wait(Until.findObject(By.pkg(target).desc(keyboardString("label_search_key"))), TIMEOUT);
            assertNotNull("Global settings search missing", search);
            search.click();
            UiObject2 query = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.EditText").focused(true)), TIMEOUT);
            assertNotNull(query);
            query.setText(keyboardString("backup_restore_title"));
            UiObject2 backup = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.TextView")
                    .text(keyboardString("backup_restore_title"))), TIMEOUT);
            assertNotNull("Backup preference missing from search", backup);
            backup.click();
            assertTrue(device.wait(Until.hasObject(By.pkg(target).text(keyboardString("backup_personal_dictionary"))), TIMEOUT));
            UiObject2 includeWords = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.CheckBox").checked(true)), TIMEOUT);
            assertNotNull("Personal dictionary backup must be enabled by default", includeWords);
            includeWords.click();
            assertTrue(device.wait(Until.hasObject(By.pkg(target).clazz("android.widget.CheckBox").checked(false)), TIMEOUT));
            evidence("27-backup-options");
            device.pressBack();
            step("PASS #1714/#2585/#1955: actual provider round trip, idempotent merge and restored shortcut input");
        } finally {
            assertEquals("Remove only the four fixture dictionary rows", 4, dictionaryFixture("cleanup").getInt("removed"));
        }
    }

    @Test public void toolbarLanguageHideAndAutocorrectActionsWork() throws Exception {
        scenario("toolbar-actions");
        assertFalse(dictionaryFixture("toolbar-state").getBoolean("autocorrect"));
        evidence("16-autocorrect-off");
        toolbarKey("autocorrect").click();
        device.waitForIdle();
        assertTrue(dictionaryFixture("toolbar-state").getBoolean("autocorrect"));
        assertTrue("Actual toolbar button must activate", dictionaryFixture("toolbar-state").getBoolean("activated"));
        assertTrue("Actual toolbar drawable must activate", dictionaryFixture("toolbar-state").getBoolean("drawableActivated"));
        evidence("17-autocorrect-on");
        toolbarKey("autocorrect").click();
        assertFalse(dictionaryFixture("toolbar-state").getBoolean("autocorrect"));
        toolbarKey("language_switch").click();
        key("й").click(); text("й");
        toolbarKey("language_switch").click();
        key("q").click(); text("йq");
        evidence("18-toolbar-language");
        toolbarKey("hide_keyboard").click();
        assertTrue("Hide keyboard toolbar action must hide the input view", device.wait(
                Until.gone(By.res(target, "keyboard_view")), TIMEOUT));
        evidence("19-toolbar-hide");
        step("PASS #2779/#1782/#2951: language switch, hide and autocorrect toolbar actions");
    }

    @Test public void autocorrectTogglesInPlaceAndCorrectsLeadingDigits() throws Exception {
        scenario("waves-autocorrect");
        for (char letter : "teh".toCharArray()) key(String.valueOf(letter)).click();
        tapCode(' ');
        text("teh ");
        toolbarKey("autocorrect").click();
        for (char letter : "teh".toCharArray()) key(String.valueOf(letter)).click();
        tapCode(' ');
        text("teh the ");
        for (char letter : "7ppercut".toCharArray()) key(String.valueOf(letter)).click();
        tapCode(' ');
        text("teh the uppercut ");
        for (char letter : "2nd".toCharArray()) key(String.valueOf(letter)).click();
        tapCode(' ');
        text("teh the uppercut 2nd ");
        evidence("60-live-autocorrect");
    }

    @Test public void slidingAwayFromAbcKeepsEmojiAndClipboardPanelsOpen() throws Exception {
        scenario("waves-panels");
        for (boolean emoji : new boolean[]{true, false}) {
            if (emoji) key(keyboardString("spoken_description_emoji")).click();
            else toolbarKey("clipboard").click();
            device.waitForIdle();
            String panel = emoji ? "EMOJI" : "CLIPBOARD";
            assertEquals(panel, dictionaryFixture("keyboard-shift-state").getString("switchState"));
            Rect bounds = keyBounds("panel-return");
            assertTrue(device.swipe(bounds.centerX(), bounds.centerY(), bounds.centerX(),
                    bounds.centerY() - bounds.height() * 2, 24));
            assertEquals(panel, dictionaryFixture("keyboard-shift-state").getString("switchState"));
            evidence(emoji ? "61-emoji-abc-drag" : "62-clipboard-abc-drag");
            bounds = keyBounds("panel-return");
            assertTrue(device.click(bounds.centerX(), bounds.centerY()));
            key("q").click();
            text(emoji ? "q" : "qq");
        }
    }

    // KeliBoard #16. A colon in prose must not keep later words in emoji-only mode.
    @Test public void spaceEndsInlineOnlyEmojiSearch() throws Exception {
        assertTrue(dictionaryFixture("seed-emoji-dict").getBoolean("valid"));
        try {
            scenario("inline-emoji-only");
            key(keyboardString("spoken_description_to_symbol")).click();
            tapCode(':');
            key(keyboardString("spoken_description_to_alpha")).click();
            key("f").click();
            key("r").click();
            text(":fr");
            assertTrue("Expected an active inline query", dictionaryFixture("keyboard-shift-state").getBoolean("inlineEmojiSearch"));
            tapCode(' ');
            assertFalse("Space must end inline-only search", dictionaryFixture("keyboard-shift-state").getBoolean("inlineEmojiSearch"));
            for (char c : "asd asd asd".toCharArray()) tapCode(c);
            text(":fr asd asd asd");
            assertFalse("Later words must stay in normal typing mode", dictionaryFixture("keyboard-shift-state").getBoolean("inlineEmojiSearch"));
            evidence("inline-emoji-space");
        } finally {
            dictionaryFixture("cleanup");
        }
    }

    @Test public void inlineEmojiSearchIgnoresSmileysButOpensForKeywords() throws Exception {
        assertTrue(dictionaryFixture("seed-emoji-dict").getBoolean("valid"));
        try {
            scenario("waves-inline-emoji");
            key(keyboardString("spoken_description_to_symbol")).click();
            tapCode(':');
            tapCode(')');
            text(":)");
            assertFalse(dictionaryFixture("keyboard-shift-state").getBoolean("inlineEmojiSearch"));

            tapCode(' ');
            key(keyboardString("spoken_description_to_symbol")).click();
            tapCode(':');
            key(keyboardString("spoken_description_to_alpha")).click();
            key("h").click();
            assertTrue(dictionaryFixture("keyboard-shift-state").getBoolean("inlineEmojiSearch"));
            tapCode(' ');
            key("a").click();
            text(":) :h a");
            assertTrue("Normal emoji suggestions allow multiword queries",
                    dictionaryFixture("keyboard-shift-state").getBoolean("inlineEmojiSearch"));
            evidence("63-inline-emoji-keyword");
        } finally {
            dictionaryFixture("cleanup");
        }
    }

    @Test public void rtlToolbarArrowsSendTheDirectionsTheyDisplay() throws Exception {
        scenario("waves-rtl-toolbar");
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            EditorActivity.currentEditor.setText("مرحبا بالعالم");
            EditorActivity.currentEditor.setSelection(4);
            EditorActivity.keyDownEvents.clear();
        });
        toolbarKey("left").click();
        toolbarKey("right").click();
        toolbarKey("word_left").click();
        toolbarKey("full_left").click();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ArrayList<KeyEvent> events = EditorActivity.keyDownEvents;
            assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, events.get(0).getKeyCode());
            assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, events.get(1).getKeyCode());
            assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, events.get(2).getKeyCode());
            assertTrue(events.get(2).isCtrlPressed());
            assertEquals(KeyEvent.KEYCODE_MOVE_END, events.get(3).getKeyCode());
        });
        evidence("64-rtl-toolbar");
    }

    @Test public void navigationBarTintFollowsTheKeyboardTheme() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 35);
        for (boolean enabled : new boolean[]{true, false}) {
            scenario(enabled ? "waves-nav-tint" : "waves-nav-untinted");
            key("q").click();
            text("q");
            device.waitForIdle();
            evidence(enabled ? "65-navigation-tinted" : "66-navigation-untinted");
            Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            assertNotNull(screenshot);
            try {
                int insetPixel = screenshot.getPixel(screenshot.getWidth() / 8, screenshot.getHeight() - 8);
                Bundle state = dictionaryFixture("navigation-tint-state");
                assertEquals("The fixture must use the expected color", Color.MAGENTA, state.getInt("themeColor"));
                assertEquals("Navigation inset pixel " + Integer.toHexString(insetPixel) + ", IME tint " + state,
                        enabled, insetPixel == Color.MAGENTA);
            } finally {
                screenshot.recycle();
            }
        }
    }

    @Test public void suggestionSizingAndToolbarPaddingWorkOnRealViews() throws Exception {
        scenario("appearance-default"); key("q").click(); text("q");
        Bundle original = dictionaryFixture("strip-style");
        assertTrue(original.getFloat("textSize") > 0); assertTrue(original.getInt("height") > 0);
        scenario("option-scaled"); key("q").click(); text("q");
        Bundle scaled = dictionaryFixture("strip-style");
        assertEquals(original.getFloat("textSize") * 1.5f, scaled.getFloat("textSize"), 0.1f);
        assertEquals(original.getInt("height") * 2, scaled.getInt("height"));
        evidence("37-scaled-suggestion-strip");
        scenario("option-toolbar-padding"); key("q").click(); text("q");
        Rect strip = device.findObject(By.res(target, "suggestion_strip_view")).getVisibleBounds();
        Rect arrow = device.findObject(By.res(target, "suggestions_strip_toolbar_key")).getVisibleBounds();
        assertTrue(arrow.left - strip.left >= strip.width() * 0.09f);
        assertTrue(dictionaryFixture("strip-style").getInt("padding") > 0);
        device.findObject(By.res(target, "suggestions_strip_toolbar_key")).click();
        toolbarKey("clipboard").click();
        assertNotNull(toolbarKey("clear_clipboard"));
        evidence("38-toolbar-padding");
        step("PASS #2878/#2615/#1654: actual suggestion text and strip sizing, inset toolbar arrow and clipboard touch");
    }

    @Test public void simpleSymbolsSplitSpacingAndTabSwipeWork() throws Exception {
        scenario("option-symbols");
        assertEquals("123", dictionaryFixture("symbols-label").getString("label"));
        key(keyboardString("spoken_description_to_symbol")).click();
        assertEquals("ABC", dictionaryFixture("symbols-label").getString("label"));
        key(keyboardString("spoken_description_to_alpha")).click(); key("q").click(); text("q");
        evidence("39-simple-symbols-key");
        scenario("appearance-split");
        Rect left = key("t").getVisibleBounds(); Rect right = key("y").getVisibleBounds();
        Rect view = device.findObject(By.res(target, "keyboard_view")).getVisibleBounds();
        assertTrue(right.left - left.right > view.width() / 3);
        key("q").click(); key("p").click(); text("qp");
        evidence("40-split-six-hundred-percent");
        scenario("option-tab");
        Rect space = key(keyboardString("spoken_description_space")).getVisibleBounds();
        int x = space.centerX(), y = space.centerY();
        assertTrue(device.swipe(x, y, x, y - space.height() * 2, 25));
        device.waitForIdle();
        final int[] tabs = {0};
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (KeyEvent event : EditorActivity.keyDownEvents)
                if (event.getKeyCode() == KeyEvent.KEYCODE_TAB) tabs[0]++;
        });
        assertEquals("One vertical gesture sends exactly one Tab", 1, tabs[0]);
        evidence("41-tab-space-swipe");
        step("PASS #2559/#2486/#2750: dynamic symbols/letters labels, broad split gap, one-shot actual Tab key event");
    }

    @Test public void clipboardEntryLimitAndRepeatFeedbackOptionsWork() throws Exception {
        scenario("option-repeat");
        assertTrue(dictionaryFixture("check-repeat-feedback").getBoolean("passed"));
        assertTrue(dictionaryFixture("check-clipboard-entry-limit").getBoolean("passed"));
        for (int i = 0; i < 6; i++) key("q").click(); text("qqqqqq");
        key(keyboardString("spoken_description_delete")).longClick(); text("");
        evidence("42-repeat-delete-options");
        step("PASS #2419/#2684: production SQLite quota retains newest unpinned and all pinned; feedback dispatch toggle and actual hold-delete");
    }

    @Test public void independentKeyGapsAndPaddingRemainTouchable() throws Exception {
        scenario("appearance-default");
        Rect originalKey = key("q").getVisibleBounds();
        Rect originalView = device.findObject(By.res(target, "keyboard_view")).getVisibleBounds();
        int originalTop = originalKey.top - originalView.top;
        key("q").click(); text("q");
        evidence("28-appearance-default");
        scenario("appearance-horizontal");
        Rect horizontal = key("q").getVisibleBounds();
        assertTrue(horizontal.width() < originalKey.width());
        assertEquals(originalKey.height(), horizontal.height());
        key("q").click(); text("q");
        evidence("29-appearance-horizontal");
        scenario("appearance-vertical");
        Rect vertical = key("q").getVisibleBounds();
        assertEquals(originalKey.width(), vertical.width());
        assertTrue(vertical.height() < originalKey.height());
        key("q").click(); text("q");
        evidence("30-appearance-vertical");
        scenario("appearance-top");
        Rect paddedKey = key("q").getVisibleBounds();
        Rect paddedView = device.findObject(By.res(target, "keyboard_view")).getVisibleBounds();
        assertEquals(originalKey.width(), paddedKey.width());
        assertEquals(originalKey.height(), paddedKey.height());
        int extra = paddedKey.top - paddedView.top - originalTop;
        assertTrue("Extra top gap must reach one key height", extra >= originalKey.height());
        assertEquals(extra, paddedView.height() - originalView.height());
        key("q").click(); text("q");
        evidence("31-appearance-top");
        scenario("appearance-bottom");
        key("q").click(); key("a").click(); key(".").click(); text("qa.");
        evidence("32-appearance-bottom");
        openSetting("prefs_bottom_padding_scale");
        assertTrue(device.wait(Until.hasObject(By.pkg(target).text("1000%")), TIMEOUT));
        evidence("33-bottom-padding-options");
        device.pressBack();
        step("PASS #2741/#2958/#2273: independent real key bounds, full-row top gap, 1000% bottom padding and actual typing");
    }

    private void launchSettings() {
        context.startActivity(new Intent().setComponent(new ComponentName(target,
                "helium314.keyboard.settings.SettingsActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        device.waitForIdle();
    }

    private UiObject2 openSettingsSearch() throws Exception {
        launchSettings();
        return expandSearch();
    }

    private UiObject2 expandSearch() throws Exception {
        UiObject2 search = device.wait(Until.findObject(By.pkg(target).desc(keyboardString("label_search_key"))), TIMEOUT);
        assertNotNull(search); search.click();
        UiObject2 query = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.EditText").focused(true)), TIMEOUT);
        assertNotNull(query);
        device.waitForIdle();
        return query;
    }

    private void openSetting(String title) throws Exception {
        String label = keyboardString(title);
        openSettingsSearch().setText(label);
        device.waitForIdle();
        SystemClock.sleep(250);
        refreshCache();
        UiObject2 preference = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.TextView")
                .text(label)), TIMEOUT);
        assertNotNull("Search result missing for " + label, preference);
        UiObject2 clickTarget = preference.getParent() != null && preference.getParent().isClickable()
                ? preference.getParent() : preference;
        step("openSetting " + title + " clicking " + clickTarget.getClassName() + " " + clickTarget.getVisibleBounds());
        clickTarget.click();
        device.waitForIdle();
    }

    private UiObject2 settingsText(String text) {
        // The Compose list can keep its accessibility node IDs when switching tabs.
        device.waitForIdle();
        if (android.os.Build.VERSION.SDK_INT >= 34)
            InstrumentationRegistry.getInstrumentation().getUiAutomation().clearCache();
        UiObject2 item = device.wait(Until.findObject(By.pkg(target).text(text)), TIMEOUT);
        assertNotNull("Missing settings item: " + text, item);
        return item;
    }

    private void refreshCache() {
        device.waitForIdle();
        if (android.os.Build.VERSION.SDK_INT >= 34)
            InstrumentationRegistry.getInstrumentation().getUiAutomation().clearCache();
    }

    private UiObject2 scrolled(BySelector selector, String description) {
        for (int attempt = 0; attempt < 12; attempt++) {
            refreshCache();
            List<UiObject2> objects = device.findObjects(selector);
            if (objects != null) for (UiObject2 item : objects) {
                Rect bounds = item.getVisibleBounds();
                if (bounds.width() > 0 && bounds.height() > 0 && bounds.left >= 0 && bounds.top >= 0
                        && bounds.right <= device.getDisplayWidth() && bounds.bottom <= device.getDisplayHeight())
                    return item;
            }
            Rect area = new Rect(0, 0, device.getDisplayWidth(), device.getDisplayHeight());
            List<UiObject2> scrollables = device.findObjects(By.pkg(target).scrollable(true));
            if (scrollables != null) for (UiObject2 scrollable : scrollables) {
                Rect bounds = scrollable.getVisibleBounds();
                if (bounds.width() > 0 && bounds.height() > 0
                        && (long) bounds.width() * bounds.height() < (long) area.width() * area.height())
                    area = bounds;
            }
            int x = area.centerX();
            assertTrue("Could not scroll settings view",
                    device.swipe(x, area.top + area.height() * 3 / 4, x, area.top + area.height() / 4, 20));
            device.waitForIdle();
        }
        fail("Missing settings item after scrolling: " + description);
        return null;
    }

    private UiObject2 scrolledText(String text) {
        return scrolled(By.pkg(target).text(text), text);
    }

    private void openLongPressSettings() throws Exception {
        launchSettings();
        scrolledText(keyboardString("settings_screen_preferences")).click();
        scrolledText(keyboardString("long_press_title")).click();
    }

    private void selectLongPressPreset(String choice) throws Exception {
        scrolledText(choice).click();
        scrolledText(context.getString(android.R.string.ok)).click();
        assertTrue("Long-press dialog must close after OK",
                device.wait(Until.gone(By.pkg(target).text(context.getString(android.R.string.ok))), TIMEOUT));
    }

    private void verifyCustomLongPressDetails(String evidenceName) throws Exception {
        scrolledText(keyboardString("long_press_custom")).click();
        scrolledText(keyboardString("popup_order"));
        scrolled(By.pkg(target).textContains(keyboardString("popup_order_summary")), "popup order summary");
        scrolledText(keyboardString("hint_source"));
        scrolled(By.pkg(target).textContains(keyboardString("hint_source_summary")), "hint source summary");
        evidence(evidenceName);
        scrolledText(context.getString(android.R.string.cancel)).click();
        assertTrue("Long-press dialog must close on Cancel",
                device.wait(Until.gone(By.pkg(target).text(context.getString(android.R.string.ok))), TIMEOUT));
    }

    private void openPolishQwertyLayoutSettings() throws Exception {
        launchSettings();
        scrolledText(keyboardString("language_and_layouts_title")).click();
        device.waitForIdle();
        scrolledText(keyboardString("text_tap_languages"));
        scrolled(By.pkg(target).textContains("QWERTY"), "Polish QWERTY layout").click();
        device.waitForIdle();
        // Wait for the subtype settings screen to be visible before any scroll can run.
        settingsText(keyboardString("secondary_locale"));
    }

    @Test public void allColorsAreVisibleAndSearchable() throws Exception {
        scenario("appearance-default");
        openSetting("theme_colors");
        UiObject2 edit = device.wait(Until.findObject(By.pkg(target).desc("edit")), TIMEOUT);
        assertNotNull("Create/edit theme action missing", edit);
        edit.click();
        settingsText(keyboardString("main_colors"));
        settingsText(keyboardString("more_colors"));
        UiObject2 all = settingsText(keyboardString("all_colors"));
        evidence("61-color-tabs");
        all.click();
        settingsText(keyboardString("color_label_action_key_icon"));
        settingsText("ACTION_KEY_ICON");
        evidence("62-all-colors");
        UiObject2 query = expandSearch();
        query.setText("strip_background");
        settingsText("STRIP_BACKGROUND");
        settingsText(keyboardString("color_label_strip_background"));
        evidence("63-strip-background");
        query.setText(keyboardString("color_label_tool_bar_expand_key_background"));
        settingsText("TOOL_BAR_EXPAND_KEY_BACKGROUND");
        query.setText("action key icon");
        settingsText("ACTION_KEY_ICON").click();
        settingsText(context.getString(android.R.string.ok));
        evidence("64-action-key-color-picker");
        step("PASS KeliBoard #19: color tabs and search by localized label, ID and words");
    }

    @Test public void popupOrderAndHintsExplainDifferentActions() throws Exception {
        scenario("hold-pl");
        openLongPressSettings();
        scrolledText(keyboardString("long_press_preset_numbers_first")).click();
        scrolledText(context.getString(android.R.string.cancel)).click();
        assertTrue("Long-press dialog must close on Cancel",
                device.wait(Until.gone(By.pkg(target).text(context.getString(android.R.string.ok))), TIMEOUT));
        refreshCache();
        assertFalse("Cancel must not reveal custom popup settings",
                device.hasObject(By.pkg(target).text(keyboardString("popup_order_summary"))));
        openFreshSmokeEditor();
        holdAndVerify("s", "ś");
        evidence("65-popup-order-cancel-keeps-default");
        step("PASS cancel keeps the default Polish long-press result");

        openLongPressSettings();
        verifyCustomLongPressDetails("65-popup-order-and-hint-help");
        openPolishQwertyLayoutSettings();
        scrolledText(keyboardString("long_press_title")).click();
        verifyCustomLongPressDetails("65-polish-layout-help");
        step("PASS KeliBoard #20: both explanations appear in Preferences and Polish layout settings");
    }

    @Test public void globalLongPressPresetsChangeActualTyping() throws Exception {
        scenario("hold-it");
        holdAndVerify("e", "è");
        evidence("72-italian-default-before");
        step("BEFORE hold-it default e -> è");

        openLongPressSettings();
        selectLongPressPreset(keyboardString("long_press_preset_numbers_first"));
        openFreshSmokeEditor();
        holdAllAndVerify(new String[][]{{"e", "3"}, {"u", "7"}, {"i", "8"}, {"o", "9"}, {"a", "@"}});
        evidence("73-italian-global-numbers-first-after");
        step("AFTER global numbers-first e,u,i,o,a -> 3789@");

        openLongPressSettings();
        selectLongPressPreset(keyboardString("long_press_preset_language_first"));
        openFreshSmokeEditor();
        holdAllAndVerify(new String[][]{{"e", "è"}, {"u", "ù"}, {"i", "ì"}, {"o", "ò"}, {"a", "à"}});
        evidence("74-italian-global-language-first-after");
        step("PASS global presets: numbers-first -> 3789@ and language-first -> èùìòà");

        scenario("hold-de-DE");
        holdAndVerify("u", "7");
        evidence("78-german-extended-default-u7");
        step("BEFORE hold-de-DE default u -> 7");

        openLongPressSettings();
        selectLongPressPreset(keyboardString("long_press_preset_language_first"));
        openFreshSmokeEditor();
        holdAndVerify("u", "ü");
        evidence("79-german-extended-language-first-u-umlaut");
        step("PASS German qwertz+ default u -> 7; global language-first u -> ü");
    }

    @Test public void polishLayoutLongPressOverrideAndGlobalResetChangeActualTyping() throws Exception {
        scenario("hold-pl");
        holdAndVerify("s", "ś");
        evidence("75-polish-default-before");
        step("BEFORE hold-pl default s -> ś");

        openPolishQwertyLayoutSettings();
        scrolledText(keyboardString("long_press_title")).click();
        selectLongPressPreset(keyboardString("long_press_preset_numbers_first"));
        openFreshSmokeEditor();
        holdAndVerify("s", "#");
        evidence("76-polish-layout-numbers-first-after");
        step("AFTER Polish layout numbers-first s -> #");

        openPolishQwertyLayoutSettings();
        scrolled(By.pkg(target).textContains(keyboardString("long_press_custom_layout")), "Custom for this layout");
        scrolledText(keyboardString("long_press_use_global")).click();
        assertTrue("Use-global reset must clear the layout override",
                device.wait(Until.gone(By.pkg(target).text(keyboardString("long_press_use_global"))), TIMEOUT));
        openFreshSmokeEditor();
        holdAndVerify("s", "ś");
        evidence("77-polish-global-reset-after");
        step("PASS Polish layout override -> #; use-global reset -> ś");
    }

    private int matchingPixels(Bitmap shot, Rect area, int expected) {
        int matches = 0;
        for (int y = area.top; y < area.bottom; y++) {
            for (int x = area.left; x < area.right; x++) {
                int pixel = shot.getPixel(x, y);
                if (Math.abs(Color.red(pixel) - Color.red(expected)) <= 4 &&
                        Math.abs(Color.green(pixel) - Color.green(expected)) <= 4 &&
                        Math.abs(Color.blue(pixel) - Color.blue(expected)) <= 4) matches++;
            }
        }
        return matches;
    }

    private void assertBlackSurface(Bitmap shot, Rect area, String name) {
        int count = matchingPixels(shot, area, Color.BLACK);
        assertTrue(name + " expected black, found " + count + " black pixels in " + area,
                count > area.width() * area.height() * 0.75);
    }

    private void checkKeyboardColors(boolean pureBlack) throws Exception {
        device.waitForIdle();
        Bundle state = dictionaryFixture("theme-state");
        assertNull("Settings preview should have ended", state.getString("preview"));
        assertEquals(Color.BLACK, state.getInt("STRIP_BACKGROUND"));
        assertEquals(Color.BLACK, state.getInt("TOOL_BAR_EXPAND_KEY_BACKGROUND"));
        int enterColor = pureBlack ? Color.WHITE : Color.RED;
        assertEquals(enterColor, state.getInt("ACTION_KEY_ICON"));
        Rect enter = key(keyboardString("label_done_key")).getVisibleBounds();
        Rect expand = device.findObject(By.res(target, "suggestions_strip_toolbar_key")).getVisibleBounds();
        Rect strip = device.findObject(By.res(target, "suggestions_strip")).getVisibleBounds();
        Rect space = keyBounds(32);
        Rect letter = key("q").getVisibleBounds();
        Bitmap shot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try {
            assertBlackSurface(shot, strip, "Suggestion strip");
            assertBlackSurface(shot, expand, "Toolbar expand button");
            assertBlackSurface(shot, space, "Space bar");
            assertBlackSurface(shot, letter, "Letter key");
            assertBlackSurface(shot, enter, "Enter key");
            assertTrue("Incorrect rendered letter color", matchingPixels(shot, letter, enterColor) > 10);
            assertTrue("Incorrect rendered Enter icon color", matchingPixels(shot, enter, enterColor) > 10);
        } finally {
            shot.recycle();
        }
    }

    @Test public void pureBlackPresetCoversKeysAndToolbar() throws Exception {
        scenario("theme-black");
        launchSettings();
        settingsText(keyboardString("settings_screen_appearance")).click();
        settingsText(keyboardString("theme_colors")).click();
        settingsText(keyboardString("theme_name_pure_black")).click();
        resumeEditor();
        evidence("67-pure-black");
        checkKeyboardColors(true);
        key("a").click();
        text("a");
        step("PASS #19: Pure black covers the keyboard, space bar, Enter and toolbar");
    }

    private void setMainColor(String id, String label, String hex) throws Exception {
        UiObject2 search = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.EditText").focused(true)), TIMEOUT);
        assertNotNull("Missing color search field", search);
        search.setText(id);
        settingsText(keyboardString(label)).click();
        String ok = context.getString(android.R.string.ok);
        settingsText(ok);
        UiObject2 field = device.wait(Until.findObject(By.pkg(target).clazz("android.widget.EditText")
                .text(Pattern.compile("[0-9a-fA-F]{6,8}"))), TIMEOUT);
        assertNotNull("Missing hex field for " + id, field);
        field.setText(hex);
        settingsText(ok).click();
        assertTrue(device.wait(Until.gone(By.pkg(target).text(ok)), TIMEOUT));
    }

    private void setTestAppMode(boolean dark) {
        dictionaryFixture(dark ? "app-dark" : "app-light");
        long deadline = SystemClock.uptimeMillis() + TIMEOUT;
        while (SystemClock.uptimeMillis() < deadline) {
            if (dictionaryFixture("theme-state").getBoolean("dark") == dark) return;
            SystemClock.sleep(100);
        }
        fail("The smoke keyboard did not enter the requested app mode");
    }

    @Test public void mainColorsAndSharedThemeSurviveModeChanges() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 31);
        setTestAppMode(true);
        scenario("theme-custom");
        launchSettings();
        settingsText(keyboardString("settings_screen_appearance")).click();
        settingsText(String.format(keyboardString("active_color_theme"), keyboardString("theme_name_darker")));
        evidence("66-active-theme");
        settingsText(keyboardString("theme_colors")).click();
        UiObject2 edit = device.wait(Until.findObject(By.pkg(target).desc("edit")), TIMEOUT);
        assertNotNull(edit);
        edit.click();
        settingsText(String.format(keyboardString("theme_preview_dark_active"), keyboardString("theme_name_darker")));
        evidence("68-preview-only");
        settingsText(keyboardString("theme_apply_both_modes")).click();
        settingsText(keyboardString("theme_used_both_modes"));
        evidence("69-shared-theme");
        expandSearch();
        setMainColor("background", "select_color_background", "FF000000");
        setMainColor("keys", "select_color_key_background", "FF000000");
        setMainColor("spacebar", "select_color_spacebar_background", "FF000000");
        setMainColor("text", "select_color_key", "FFFF0000");
        setMainColor("accent", "select_color_accent", "FF000000");
        setMainColor("strip_background", "color_label_strip_background", "FF000000");
        setMainColor("tool_bar_expand_key_background", "color_label_tool_bar_expand_key_background", "FF000000");
        setMainColor("action_key_icon", "color_label_action_key_icon", "FFFF0000");
        String theme = null;
        for (boolean dark : new boolean[]{true, false, true}) {
            setTestAppMode(dark);
            resumeEditor();
            device.waitForIdle();
            Bundle state = dictionaryFixture("theme-state");
            assertTrue(state.getBoolean("automatic") && state.getBoolean("both"));
            assertEquals(dark, state.getBoolean("dark"));
            if (theme == null) theme = state.getString("active");
            assertEquals(theme, state.getString("active"));
            evidence(dark ? "70-custom-night" : "71-custom-day");
            checkKeyboardColors(false);
        }
        step("PASS #19/#20: edited Main colors, applied one theme in both modes and switched dark/light/dark");
    }

    @Test public void holdingDeleteOnlyShortensComposeSearch() throws Exception {
        scenario("appearance-default"); // suggestions on, auto-correction off
        UiObject2 query = openSettingsSearch();
        final String sample = "testing interesting keyboard settings suggestions";
        query.setText(sample.substring(0, sample.length() - 1));
        key("s").click();
        BySelector field = By.pkg(target).clazz("android.widget.EditText").focused(true);
        assertTrue("Compose search did not accept the input", device.wait(Until.hasObject(
                By.pkg(target).clazz("android.widget.EditText").text(sample)), TIMEOUT));
        Rect delete = keyBounds(-7);
        long oldIdle = Configurator.getInstance().getWaitForIdleTimeout();
        String previous = sample;
        int changes = 0;
        long down = SystemClock.uptimeMillis();
        try {
            Configurator.getInstance().setWaitForIdleTimeout(0);
            touch(MotionEvent.ACTION_DOWN, down, delete.centerX(), delete.centerY());
            while (SystemClock.uptimeMillis() - down < 10000) {
                SystemClock.sleep(25);
                UiObject2 editor = device.findObject(field);
                assertNotNull("Search field lost focus", editor);
                String current = editor.getText();
                if (current == null) current = "";
                assertTrue("Holding delete changed '" + previous + "' into '" + current + "'",
                        previous.startsWith(current));
                if (!current.equals(previous)) changes++;
                previous = current;
                if (current.isEmpty()) break;
            }
        } finally {
            touch(MotionEvent.ACTION_UP, down, delete.centerX(), delete.centerY());
            Configurator.getInstance().setWaitForIdleTimeout(oldIdle);
        }
        assertTrue("Expected repeated deletions", changes > 4);
        assertEquals("", previous);
        device.waitForIdle();
        String finalText = device.findObject(field).getText();
        assertTrue("Unexpected text after release: " + finalText, finalText == null || finalText.isEmpty());
        step("PASS #2987: holding delete in Compose search shortened the text in " + changes + " steps");
    }

    @Test public void clipboardClearRequiresConfirmationAndPreservesPinnedItems() throws Exception {
        scenario("clipboard-clear");
        final android.content.ClipboardManager clipboard = context.getSystemService(android.content.ClipboardManager.class);
        final android.content.ClipData[] original = {null};
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> original[0] = clipboard.getPrimaryClip());
        boolean safeToRestore = original[0] == null;
        if (original[0] != null) {
            safeToRestore = true;
            for (int i = 0; i < original[0].getItemCount(); i++) {
                android.content.ClipData.Item item = original[0].getItemAt(i);
                if (item.getUri() != null || item.getIntent() != null || item.getText() == null) safeToRestore = false;
            }
        }
        dictionaryFixture("seed-clear-clipboard");
        toolbarKey("clipboard").click();
        toolbarKey("clear_clipboard").click();
        assertTrue(device.wait(Until.hasObject(By.pkg(target).text(keyboardString("clear_clipboard_confirmation"))), TIMEOUT));
        assertTrue(dictionaryFixture("clipboard-clear-state").getBoolean("unpinned"));
        device.findObject(By.res("android", "button2")).click();
        assertTrue(device.wait(Until.gone(By.res("android", "button2")), TIMEOUT));
        assertTrue(dictionaryFixture("clipboard-clear-state").getBoolean("unpinned"));
        evidence("34-clipboard-clear-cancel");
        toolbarKey("clear_clipboard").click();
        assertTrue(device.wait(Until.hasObject(By.res("android", "button1")), TIMEOUT));
        device.pressBack();
        assertTrue(device.wait(Until.gone(By.res("android", "button1")), TIMEOUT));
        assertTrue(dictionaryFixture("clipboard-clear-state").getBoolean("unpinned"));
        if (safeToRestore) {
            try {
                toolbarKey("clear_clipboard").click();
                UiObject2 confirm = device.wait(Until.findObject(By.res("android", "button1")), TIMEOUT);
                assertNotNull(confirm);
                evidence("35-clipboard-clear-confirm");
                confirm.click();
                // AlertDialog posts its callback and dismissal to the IME main thread.
                // Accessibility idle alone can precede that queued callback.
                assertTrue(device.wait(Until.gone(By.res("android", "button1")), TIMEOUT));
                Bundle state = dictionaryFixture("clipboard-clear-state");
                assertFalse(state.getBoolean("unpinned")); assertTrue(state.getBoolean("pinned"));
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> assertFalse(clipboard.hasPrimaryClip()));
                evidence("36-clipboard-cleared-pinned-kept");
            } finally {
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    if (original[0] == null) clipboard.clearPrimaryClip(); else clipboard.setPrimaryClip(original[0]);
                });
            }
        } else step("Confirm path covered by unit tests; leave original URI/intent clipboard untouched on this phone");
        step("PASS #2241/#930: actual cancel/back preserve history, confirmed=" + safeToRestore + ", pinned entries kept");
    }

    @Test public void clipboardPinModeAndSectionsWork() throws Exception {
        scenario("clipboard-clear");
        dictionaryFixture("seed-clear-clipboard");
        toolbarKey("clipboard").click();
        assertTrue(device.wait(Until.hasObject(By.pkg(target).text(keyboardString("clipboard_section_pinned"))), TIMEOUT));
        assertTrue(device.wait(Until.hasObject(By.pkg(target).text(keyboardString("clipboard_section_recent"))), TIMEOUT));
        evidence("67-clipboard-sections");

        toolbarKey("pin_clipboard").click();
        UiObject2 doneButton = device.wait(Until.findObject(By.res(target, "clipboard_pin_mode_done")), TIMEOUT);
        assertNotNull(doneButton);
        evidence("68-clipboard-pin-mode");

        UiObject2 unpinnedCard = device.wait(Until.findObject(By.pkg(target).text("KeliBoard unpinned fixture")), TIMEOUT);
        assertNotNull(unpinnedCard);
        unpinnedCard.click();
        // Wait for the IME main-thread click callback to pin the last recent item and remove the Recent header.
        assertTrue(device.wait(Until.gone(By.pkg(target).text(keyboardString("clipboard_section_recent"))), TIMEOUT));
        assertTrue(dictionaryFixture("clipboard-pin-state").getBoolean("unpinnedIsPinned"));
        text(""); // Pin mode taps must not paste into the editor
        evidence("69-clipboard-pinned-in-mode");

        doneButton = device.wait(Until.findObject(By.res(target, "clipboard_pin_mode_done")), TIMEOUT);
        assertNotNull(doneButton);
        doneButton.click();
        assertTrue(device.wait(Until.gone(By.res(target, "clipboard_pin_mode_done")), TIMEOUT));
        UiObject2 nowPinnedCard = device.wait(Until.findObject(By.pkg(target).text("KeliBoard unpinned fixture")), TIMEOUT);
        assertNotNull(nowPinnedCard);
        nowPinnedCard.click();
        text("KeliBoard unpinned fixture");
        step("PASS clipboard pinning: Pinned/Recent sections, Pin Mode toggle without pasting, Done exit and normal paste");
    }

    @Test public void clipboardColumnModesAndLongRetentionWork() throws Exception {
        scenario("clipboard-list");
        Bundle retention = dictionaryFixture("check-clipboard-retention");
        assertTrue(retention.getBoolean("expiredRemoved"));
        assertTrue(retention.getBoolean("recentKept"));
        assertTrue(retention.getBoolean("pinnedKept"));
        for (String scenarioName : new String[]{"clipboard-list", "clipboard-grid"}) {
            scenario(scenarioName);
            dictionaryFixture("seed-clipboard");
            toolbarKey("clipboard").click();
            UiObject2 first = device.wait(Until.findObject(By.pkg(target).text("KeliBoard clip alpha")), TIMEOUT);
            UiObject2 second = device.wait(Until.findObject(By.pkg(target).text("KeliBoard clip beta")), TIMEOUT);
            assertNotNull(first); assertNotNull(second);
            boolean sameColumn = first.getVisibleBounds().left == second.getVisibleBounds().left;
            assertEquals("Actual clipboard card columns for " + scenarioName, scenarioName.endsWith("list"), sameColumn);
            evidence(scenarioName.endsWith("list") ? "20-clipboard-list" : "21-clipboard-grid");
        }
        step("PASS #2591/#1941/#2577: actual one/two-column clipboard cards and day retention with pinned preservation");
    }

    @Test public void independentLongPressDelaysAndEnterClipboardToggleWork() throws Exception {
        scenario("longpress-options");
        long oldIdle = Configurator.getInstance().getWaitForIdleTimeout();
        Configurator.getInstance().setWaitForIdleTimeout(0);
        try {
            Rect bounds = key(".").getVisibleBounds();
            long down = SystemClock.uptimeMillis();
            float x = bounds.exactCenterX(), y = bounds.exactCenterY();
            touch(MotionEvent.ACTION_DOWN, down, x, y);
            boolean released = false;
            try {
                UiObject2 question = null;
                while (SystemClock.uptimeMillis() - down < 500) {
                    question = device.findObject(By.pkg(target).clazz("helium314.keyboard.keyboard.Key").desc("?"));
                    if (question != null) break;
                    SystemClock.sleep(10);
                }
                assertNotNull("50 ms period popup must open before the 700 ms letter delay", question);
                assertTrue(SystemClock.uptimeMillis() - down < 600);
                Rect choice = question.getVisibleBounds();
                x = choice.exactCenterX(); y = choice.exactCenterY();
                touch(MotionEvent.ACTION_MOVE, down, x, y);
                touch(MotionEvent.ACTION_UP, down, x, y);
                released = true;
            } finally { if (!released) touch(MotionEvent.ACTION_CANCEL, down, x, y); }
            text("?");

            bounds = toolbarKey("autocorrect").getVisibleBounds();
            down = SystemClock.uptimeMillis(); x = bounds.exactCenterX(); y = bounds.exactCenterY();
            touch(MotionEvent.ACTION_DOWN, down, x, y);
            released = false;
            try {
                boolean changed = false;
                while (SystemClock.uptimeMillis() - down < 500) {
                    changed = dictionaryFixture("toolbar-state").getBoolean("autocorrect");
                    if (changed) break;
                    SystemClock.sleep(10);
                }
                assertTrue("50 ms toolbar hold must fire before the 700 ms letter delay", changed);
                assertTrue(SystemClock.uptimeMillis() - down < 600);
                touch(MotionEvent.ACTION_UP, down, x, y); released = true;
                assertTrue("Long press must not also dispatch a tap", dictionaryFixture("toolbar-state").getBoolean("autocorrect"));
            } finally { if (!released) touch(MotionEvent.ACTION_CANCEL, down, x, y); }
        } finally { Configurator.getInstance().setWaitForIdleTimeout(oldIdle); }
        evidence("23-independent-longpress-delays");

        String enter = keyboardString("label_done_key");
        String emoji = keyboardString("spoken_description_emoji");
        String clipboard = keyboardString("spoken_description_mode_clipboard");
        for (boolean enabled : new boolean[]{false, true}) {
            if (enabled) scenario("enter-clipboard-default");
            Rect bounds = key(enter).getVisibleBounds();
            long down = SystemClock.uptimeMillis();
            float x = bounds.exactCenterX(), y = bounds.exactCenterY();
            touch(MotionEvent.ACTION_DOWN, down, x, y);
            try {
                assertNotNull("Enter must retain its emoji popup", device.wait(
                        Until.findObject(By.pkg(target).clazz("helium314.keyboard.keyboard.Key").desc(emoji)), TIMEOUT));
                assertEquals("Enter clipboard shortcut setting", enabled, device.hasObject(
                        By.pkg(target).clazz("helium314.keyboard.keyboard.Key").desc(clipboard)));
                evidence(enabled ? "25-enter-clipboard-default" : "24-enter-no-clipboard");
            } finally { touch(MotionEvent.ACTION_CANCEL, down, x, y); }
        }
        step("PASS #2968/#2511/#2596: actual independent hold delays and optional Enter clipboard shortcut");
    }

    @Test public void popupModifierLocksRemainActive() throws Exception {
            scenario("modifier-popups");
            popup("a", "caps_lock");
            key("a").click(); key("a").click(); text("AA");
            popup("a", "caps_lock"); key("a").click(); text("AAa");
            evidence("13-caps-lock-popup");
            step("PASS #2285: actual Caps Lock popup toggles persistent capitalization");
            String[] modifiers = {"c", "l", "m"};
            String[] descriptions = {"ctrl_lock", "alt_lock", "meta_lock"};
            int[] flags = {KeyEvent.META_CTRL_ON, KeyEvent.META_ALT_ON, KeyEvent.META_META_ON};
            for (int index = 0; index < modifiers.length; index++) {
                final int flag = flags[index];
                popup(modifiers[index], descriptions[index]);
                InstrumentationRegistry.getInstrumentation().runOnMainSync(EditorActivity.keyDownEvents::clear);
                key("a").click(); key("a").click();
                ArrayList<KeyEvent> events = new ArrayList<>();
                long eventDeadline = SystemClock.uptimeMillis() + TIMEOUT;
                // Injecting a touch does not wait for IME -> editor Binder key delivery.
                do {
                    InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                        events.clear(); events.addAll(EditorActivity.keyDownEvents);
                    });
                    if (events.size() >= 2) break;
                    SystemClock.sleep(20);
                } while (SystemClock.uptimeMillis() < eventDeadline);
                assertEquals("Two real modified key events required for " + descriptions[index], 2, events.size());
                for (KeyEvent event : events) assertTrue("Popup modifier lost its lock", (event.getMetaState() & flag) != 0);
                popup(modifiers[index], descriptions[index]);
            }
            evidence("14-modifier-lock-popups");
            step("PASS #2285: Ctrl, Alt and Meta popup locks survive two actual letter taps");
    }

    @Test public void arabicSpacebarSwipeStopsAtWordBoundaries() throws Exception {
        scenario("arabic-swipe");
        // Verify Arabic keyboard is visible and fill an Arabic word with cursor at its end.
        String spaceLabel = keyboardString("spoken_description_space");
        UiObject2 space = device.wait(Until.findObject(By.pkg(target)
                .clazz("helium314.keyboard.keyboard.Key").descContains(spaceLabel)), TIMEOUT);
        if (space == null) {
            // Arabic subtype spacebar shows the language name ("العربية").
            space = device.wait(Until.findObject(By.pkg(target)
                    .clazz("helium314.keyboard.keyboard.Key").descContains("\u0627\u0644\u0639\u0631\u0628\u064A\u0629")), TIMEOUT);
        }
        assertNotNull("Arabic spacebar key missing", space);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            EditorActivity.currentEditor.setText("\u0645\u0631\u062D\u0628\u0627");
            EditorActivity.currentEditor.setSelection(5);
        });
        SystemClock.sleep(300);

        Rect sb = space.getVisibleBounds();
        int cy = sb.centerY();
        // Swipe left past the end of Arabic text twice: cursor must stay pinned at 5 and never loop back.
        for (int i = 0; i < 2; i++) {
            device.swipe(sb.centerX() + sb.width() / 4, cy, sb.centerX() - sb.width() / 4, cy, 12);
            SystemClock.sleep(250);
            int[] sel = new int[2];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                sel[0] = EditorActivity.currentEditor.getSelectionStart();
                sel[1] = EditorActivity.currentEditor.getSelectionEnd();
            });
            assertEquals("Swiping left past end of Arabic word must not loop back into word", 5, sel[0]);
            assertEquals(5, sel[1]);
        }

        // Swipe right to move back toward start of the Arabic word, then keep swiping past 0.
        device.swipe(sb.centerX() - sb.width() / 3, cy, sb.centerX() + sb.width() / 3, cy, 20);
        SystemClock.sleep(250);
        int[] afterRight = new int[2];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            afterRight[0] = EditorActivity.currentEditor.getSelectionStart();
            afterRight[1] = EditorActivity.currentEditor.getSelectionEnd();
        });
        assertTrue("Swiping right in Arabic must move cursor toward start, got " + afterRight[0], afterRight[0] < 5);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> EditorActivity.currentEditor.setSelection(0));
        SystemClock.sleep(250);
        for (int i = 0; i < 2; i++) {
            device.swipe(sb.centerX() - sb.width() / 4, cy, sb.centerX() + sb.width() / 4, cy, 12);
            SystemClock.sleep(250);
            int[] sel = new int[2];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                sel[0] = EditorActivity.currentEditor.getSelectionStart();
                sel[1] = EditorActivity.currentEditor.getSelectionEnd();
            });
            assertEquals("Swiping right past start of Arabic word must not loop back into word", 0, sel[0]);
            assertEquals(0, sel[1]);
        }
        evidence("37-arabic-swipe-boundary");
        step("PASS #2847: Arabic spacebar cursor swipe stops cleanly at both word boundaries without looping");
    }

    @Test public void floatingKeyboardHandlesStayTouchableNeverSquishAndDockCleanly() throws Exception {
        scenario("floating-handles");
        UiObject2 resize = device.wait(Until.findObject(By.res(target, "resize_handle")), TIMEOUT);
        UiObject2 drag = device.wait(Until.findObject(By.res(target, "drag_handle")), TIMEOUT);
        UiObject2 dock = device.wait(Until.findObject(By.res(target, "dock_handle")), TIMEOUT);
        assertNotNull("Floating resize_handle missing", resize);
        assertNotNull("Floating drag_handle missing", drag);
        assertNotNull("Floating dock_handle missing", dock);

        Context keyboardContext = context.createPackageContext(target, 0);
        int minWidthId = keyboardContext.getResources().getIdentifier("config_floating_min_width", "dimen", target);
        int minHeightId = keyboardContext.getResources().getIdentifier("config_floating_min_height", "dimen", target);
        int minWidth = keyboardContext.getResources().getDimensionPixelSize(minWidthId);
        int minHeight = keyboardContext.getResources().getDimensionPixelSize(minHeightId);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> EditorActivity.backgroundClicks = 0);

        // Drag resize handle outward near the right/bottom edge: must never squish below min dimensions
        // and must not pass touches through to the app behind.
        Rect resizeBounds = resize.getVisibleBounds();
        device.drag(resizeBounds.centerX(), resizeBounds.centerY(),
                resizeBounds.centerX() + 120, resizeBounds.centerY() + 120, 12);
        SystemClock.sleep(300);

        UiObject2 kbView = device.wait(Until.findObject(By.res(target, "keyboard_view")), TIMEOUT);
        assertNotNull("Floating keyboard_view missing after edge resize", kbView);
        Rect kbBounds = kbView.getVisibleBounds();
        assertTrue("Floating width squished below min: " + kbBounds.width() + " < " + minWidth, kbBounds.width() >= minWidth);
        assertTrue("Floating height squished below min: " + kbBounds.height() + " < " + minHeight, kbBounds.height() >= minHeight);
        int[] bgClicks = new int[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> bgClicks[0] = EditorActivity.backgroundClicks);
        assertEquals("Floating handle touch must not click through to app behind", 0, bgClicks[0]);
        evidence("38-floating-handles-resized");

        // Tap dock_handle to exit floating mode cleanly and restore full docked width.
        dock = device.wait(Until.findObject(By.res(target, "dock_handle")), TIMEOUT);
        assertNotNull("dock_handle missing before docking", dock);
        dock.click();
        assertTrue("dock_handle must disappear after exiting floating mode",
                device.wait(Until.gone(By.res(target, "dock_handle")), TIMEOUT));
        UiObject2 dockedKb = device.wait(Until.findObject(By.res(target, "keyboard_view")), TIMEOUT);
        assertNotNull(dockedKb);
        assertTrue("Docked keyboard must restore full screen width",
                dockedKb.getVisibleBounds().width() >= device.getDisplayWidth() * 9 / 10);
        key("o").click();
        key("k").click();
        text("ok");
        evidence("39-floating-docked");
        step("PASS #2725/#2729: Floating handles stay touchable, resist edge squishing, and dock cleanly");
    }

    @Test public void p1PinnedStripAbbreviationAndSelectWordDeleteWork() throws Exception {
        scenario("p1-typing-and-strip");

        UiObject2 wrapper = device.wait(Until.findObject(By.res(target, "suggestions_strip_wrapper")), TIMEOUT);
        UiObject2 strip = device.wait(Until.findObject(By.res(target, "suggestions_strip")), TIMEOUT);
        UiObject2 pinnedContainer = device.wait(Until.findObject(By.res(target, "pinned_keys_container")), TIMEOUT);
        assertNotNull("suggestions_strip_wrapper missing", wrapper);
        assertNotNull("suggestions_strip missing", strip);
        assertNotNull("pinned_keys_container missing", pinnedContainer);

        Rect wrapperBounds = wrapper.getVisibleBounds();
        Rect stripBounds = strip.getVisibleBounds();
        Rect pinnedBounds = pinnedContainer.getVisibleBounds();
        assertTrue("suggestions_strip was squished with 8 pinned keys: " + stripBounds.width() + " / " + wrapperBounds.width(),
                stripBounds.width() >= wrapperBounds.width() * 40 / 100);
        assertTrue("pinned_keys_container exceeded 55% of strip width: " + pinnedBounds.width() + " / " + wrapperBounds.width(),
                pinnedBounds.width() <= wrapperBounds.width() * 55 / 100);

        // Type "hello i.e." with autocorrect ON: 'i.' followed immediately by 'e' must revert "I." -> "i.e." (#1059).
        for (String letter : new String[]{"h", "e", "l", "l", "o"}) key(letter).click();
        key(keyboardString("spoken_description_space")).click();
        key("i").click();
        tapCode(46);
        key("e").click();
        tapCode(46);
        text("hello i.e.");
        evidence("40-p1-pinned-strip-and-ie");

        // Place cursor inside "hello", tap pinned SELECT_WORD then Delete: must delete "hello" immediately (#907).
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> EditorActivity.currentEditor.setSelection(2));
        SystemClock.sleep(250);
        toolbarKey("select_word").click();
        SystemClock.sleep(200);
        key(keyboardString("spoken_description_delete")).click();
        text(" i.e.");
        step("PASS #784/#1059/#907: 8 pinned keys preserve suggestion strip width, i.e. stays lowercase, and Select Word + Delete works");
    }

    @Test public void p1FinalWaveEnterActionMultilinePasteAndIncognitoExpandKeyWork() throws Exception {
        scenario("p1-final-wave");

        // Expandable toolbar under IME_FLAG_NO_PERSONALIZED_LEARNING keeps expand key visible (#2277).
        UiObject2 expandKey = device.wait(Until.findObject(By.res(target, "suggestions_strip_toolbar_key")), TIMEOUT);
        assertNotNull("suggestions_strip_toolbar_key missing in EXPANDABLE incognito mode", expandKey);

        // Type composing text "cat", then tap the Search action key: composition must finish BEFORE
        // performEditorAction(IME_ACTION_SEARCH), and no newline may be inserted (#2497, #1415).
        key("c").click();
        key("a").click();
        key("t").click();
        text("cat");
        tapCode(10);
        SystemClock.sleep(300);
        int[] actionState = new int[2];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            actionState[0] = EditorActivity.lastEditorAction;
            actionState[1] = EditorActivity.lastEditorActionHadComposing ? 1 : 0;
        });
        assertEquals("Enter key must invoke IME_ACTION_SEARCH", EditorInfo.IME_ACTION_SEARCH, actionState[0]);
        assertEquals("Composition must be finished before performEditorAction", 0, actionState[1]);
        text("cat");

        // Clear editor, place multiline text on clipboard, tap pinned PASTE: must delegate to
        // android.R.id.paste and preserve line break (#2296).
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            EditorActivity.currentEditor.setText("");
            EditorActivity.lastContextMenuAction = -1;
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("multiline", "line1\nline2"));
        });
        SystemClock.sleep(250);
        // Ensure the keyboard stays open if the platform dismissed it on IME_ACTION_SEARCH.
        UiObject2 pasteBtn = device.wait(Until.findObject(By.res(target, "pinned_keys")), 1000);
        if (pasteBtn == null) {
            UiObject2 editorObj = device.wait(Until.findObject(By.res(FIXTURE, "smoke_editor")), TIMEOUT);
            assertNotNull("smoke_editor missing", editorObj);
            editorObj.click();
            SystemClock.sleep(300);
        }
        toolbarKey("paste").click();
        SystemClock.sleep(300);
        int[] pasteAction = new int[1];
        String[] pastedText = new String[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            pasteAction[0] = EditorActivity.lastContextMenuAction;
            pastedText[0] = EditorActivity.currentEditor.getText().toString();
        });
        assertEquals("Multiline paste must delegate to android.R.id.paste", android.R.id.paste, pasteAction[0]);
        assertEquals("Multiline paste must preserve line break", "line1\nline2", pastedText[0]);
        evidence("41-p1-final-wave-verified");
        step("PASS #2277/#2497/#1415/#2296: Expandable incognito indicator, finalized Search action, and multiline paste all work");
    }

    private void assertDarkerShiftAccent(Rect key, boolean active) throws Exception {
        // On Android 12+ the Darker preset follows the device's wallpaper accent.
        Context keyboardContext = context.createPackageContext(target, 0);
        String name = active ? "gesture_trail_color_lxx_dark" : "key_text_color_lxx_dark";
        int id = keyboardContext.getResources().getIdentifier(name, "color", target);
        assertTrue("Missing Darker preset color: " + name, id != 0);
        int expected = keyboardContext.getColor(id);
        Bitmap shot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try {
            int matchingPixels = matchingPixels(shot, key, expected);
            assertTrue("Expected Shift tint " + Integer.toHexString(expected) +
                    " (" + matchingPixels + " matching pixels)", matchingPixels > 10);
        } finally {
            shot.recycle();
        }
    }

    @Test public void keyCornerRadiusAndOutlinedShiftIconsRenderCleanly() throws Exception {
        scenario("appearance-corner-outline");
        key("a").click();
        text("a");
        evidence("42-corner-8dp-shift-outline");

        // Single Shift tap switches to filled Shift arrow and types uppercase.
        Rect shiftBounds = shiftKey().getVisibleBounds();
        assertDarkerShiftAccent(shiftBounds, false);
        device.click(shiftBounds.centerX(), shiftBounds.centerY());
        SystemClock.sleep(200);
        evidence("43-corner-8dp-shift-filled");
        assertDarkerShiftAccent(shiftBounds, true);
        key("B").click();
        text("aB");

        // Fast double-tap on Shift switches to Caps Lock arrow with bottom bar and types consecutive uppercase.
        device.click(shiftBounds.centerX(), shiftBounds.centerY());
        SystemClock.sleep(80);
        device.click(shiftBounds.centerX(), shiftBounds.centerY());
        SystemClock.sleep(200);
        evidence("44-corner-8dp-shift-locked");
        assertDarkerShiftAccent(shiftBounds, true);
        key("C").click();
        key("D").click();
        text("aBCD");
        step("PASS KeliBoard #16: Custom 8dp key corner radius and default Shift arrows with active accent render and type cleanly");
    }

    @Test public void sensitiveClipboardExcludedFromHistoryOnDevice() throws Exception {
        scenario("clipboard-clear");
        dictionaryFixture("seed-clear-clipboard");
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData sensitive = ClipData.newPlainText("secret", "KeliBoard-sensitive-pw");
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            sensitive.getDescription().setExtras(extras);
            cm.setPrimaryClip(sensitive);
        });
        SystemClock.sleep(400);
        // Also copy a normal clip afterward so we verify history sync still captures non-sensitive text.
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("plain", "KeliBoard-normal-note"));
        });
        SystemClock.sleep(400);
        toolbarKey("clipboard").click();
        assertTrue("Normal clip missing from clipboard history",
                device.wait(Until.hasObject(By.pkg(target).text("KeliBoard-normal-note")), TIMEOUT));
        assertNull("Sensitive clip leaked into clipboard history",
                device.findObject(By.pkg(target).text("KeliBoard-sensitive-pw")));
        step("PASS K-01: EXTRA_IS_SENSITIVE clipboard item is excluded from history while normal clips persist");
    }

    @Test public void p2UsabilityWaveCustomSearchLabelPickerAndSplitEmojiWork() throws Exception {
        scenario("p2-usability-wave");

        // 1) Custom actionLabel="Search" with actionId=0 must dispatch IME_ACTION_SEARCH, not 0 (#2417).
        key("o").click();
        key("k").click();
        text("ok");
        tapCode(10);
        SystemClock.sleep(300);
        int[] action = new int[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> action[0] = EditorActivity.lastEditorAction);
        assertEquals("Custom actionLabel with actionId=0 must fall back to IME_ACTION_SEARCH",
                EditorInfo.IME_ACTION_SEARCH, action[0]);

        // 2) Long-press LANGUAGE_SWITCH toolbar key to open non-focusable input method picker (#2869):
        // dialog must stay open above KeliBoard without hiding the IME, dismiss on outside tap,
        // and accept direct item taps while keeping KeliBoard open.
        UiObject2 langKey = toolbarKey("language_switch");
        Rect langBounds = langKey.getVisibleBounds();
        device.swipe(langBounds.centerX(), langBounds.centerY(), langBounds.centerX(), langBounds.centerY(), 80);
        String pickerTitle = keyboardString("select_input_method");
        UiObject2 titleObj = device.wait(Until.findObject(By.text(pickerTitle)), TIMEOUT);
        assertNotNull("Language picker dialog did not open", titleObj);
        assertNotNull("Keyboard disappeared underneath non-focusable language picker",
                device.findObject(By.res(target, "keyboard_view")));
        evidence("45-p2-picker-and-search");

        // Tap outside the dialog (above it) -> FLAG_WATCH_OUTSIDE_TOUCH dismisses dialog, keyboard stays open.
        Rect titleBounds = titleObj.getVisibleBounds();
        device.click(titleBounds.centerX(), Math.max(250, titleBounds.top - 150));
        assertTrue("Language picker dialog did not dismiss on outside tap",
                device.wait(Until.gone(By.text(pickerTitle)), TIMEOUT));
        assertNotNull("Keyboard closed when dismissing language picker via outside tap",
                device.wait(Until.findObject(By.res(target, "keyboard_view")), TIMEOUT));

        // Re-open picker and tap the currently checked subtype row -> non-focusable dialog handles item tap cleanly.
        langBounds = toolbarKey("language_switch").getVisibleBounds();
        device.swipe(langBounds.centerX(), langBounds.centerY(), langBounds.centerX(), langBounds.centerY(), 80);
        assertTrue("Language picker dialog did not re-open",
                device.wait(Until.hasObject(By.text(pickerTitle)), TIMEOUT));
        UiObject2 checkedItem = device.wait(Until.findObject(By.checked(true)), TIMEOUT);
        assertNotNull("Checked language picker item missing", checkedItem);
        checkedItem.click();
        assertTrue("Language picker dialog did not dismiss on item tap",
                device.wait(Until.gone(By.text(pickerTitle)), TIMEOUT));
        assertNotNull("Keyboard closed after selecting item in language picker",
                device.wait(Until.findObject(By.res(target, "keyboard_view")), TIMEOUT));

        // 3) Open Emoji palette under 600% split keyboard spacer: must render without / by zero crash (#2678).
        toolbarKey("emoji").click();
        assertTrue("Emoji palette did not open under 600% split spacer",
                device.wait(Until.hasObject(By.res(target, "emoji_palettes_view")), TIMEOUT));
        SystemClock.sleep(300);
        evidence("46-p2-split-emoji-grid");
        step("PASS #2417/#2869/#2678: Custom actionLabel Search action, non-focusable language picker, and 600% split emoji grid all work");
    }

    @Test public void voiceSettingsShowsWhisperCatalogAndCustomImport() throws Exception {
        launchSettings();
        scrolledText(keyboardString("voice")).click();
        device.waitForIdle();
        scrolledText(keyboardString("voice_choose"));
        scrolledText(keyboardString("voice_local")).click();
        device.waitForIdle();
        scrolledText(keyboardString("voice_auto_lang"));
        scrolledText("Whisper Tiny (Q5_1)");
        scrolledText("Whisper Base (Q5_1)");
        evidence("47-voice-whisper-catalog");
        scrolledText(keyboardString("voice_custom_section"));
        scrolledText(keyboardString("voice_custom_import"));
        evidence("48-voice-custom-import");
        step("PASS v5.0.0: Voice settings show local Whisper MIT catalog, auto-detect language switch, and custom GGML model import");
    }

    @Test public void visualLayoutBuilderShowsTerminalPresetsAndVisualEditor() throws Exception {
        // 1) Open the terminal preset of the functional keys layout in Visual Layout Builder.
        launchSettings();
        scrolledText(keyboardString("settings_screen_secondary_layouts")).click();
        device.waitForIdle();
        SystemClock.sleep(400);
        refreshCache();
        scrolledText(keyboardString("layout_functional_keys")).click();
        assertNotNull("Functional layout picker did not open", device.wait(Until.findObject(
                By.pkg(target).text(keyboardString("button_load_custom"))), TIMEOUT));
        device.waitForIdle();
        UiObject2 terminalItem = scrolledText(keyboardString("layout_functional_keys_terminal"));
        evidence("49-functional-terminal-picker");
        int targetY = terminalItem.getVisibleBounds().centerY();
        UiObject2 closestEdit = null;
        int bestDistance = Integer.MAX_VALUE;
        for (UiObject2 candidate : device.findObjects(By.pkg(target).desc("edit"))) {
            Rect bounds = candidate.getVisibleBounds();
            if (bounds.width() <= 0 || bounds.height() <= 0) continue;
            int distance = Math.abs(bounds.centerY() - targetY);
            if (distance < bestDistance) {
                bestDistance = distance;
                closestEdit = candidate;
            }
        }
        assertNotNull("No edit button found for terminal functional layout", closestEdit);
        closestEdit.click();
        device.waitForIdle();
        SystemClock.sleep(250);

        // 2) Verify Visual Layout Builder opened with functional terminal keys rendered.
        assertNotNull(device.wait(Until.findObject(By.pkg(target).text(keyboardString("layout_builder_visual"))), TIMEOUT));
        assertNotNull(device.wait(Until.findObject(By.pkg(target).text(keyboardString("layout_builder_json"))), TIMEOUT));
        assertNotNull(device.wait(Until.findObject(By.pkg(target).text("CTRL")), TIMEOUT));
        evidence("50-visual-builder-functional");

        // 3) Add an Esc key in Visual mode and confirm it appears on the canvas.
        scrolledText(keyboardString("layout_builder_add_key")).click();
        scrolledText("Esc").click();
        assertNotNull(device.wait(Until.findObject(By.pkg(target).text("ESC")), TIMEOUT));

        // 4) Switch to JSON and verify untouched selectors (esc hint, variation_selector) survive losslessly.
        device.wait(Until.findObject(By.pkg(target).text(keyboardString("layout_builder_json"))), TIMEOUT).click();
        device.waitForIdle();
        boolean jsonHasEsc = false;
        boolean jsonHasVariation = false;
        for (int attempt = 0; attempt < 6 && !(jsonHasEsc && jsonHasVariation); attempt++) {
            for (UiObject2 edit : device.findObjects(By.pkg(target).clazz("android.widget.EditText"))) {
                CharSequence content = edit.getText();
                if (content == null) continue;
                String json = content.toString();
                if (json.contains("\"esc\"") || json.contains("esc")) jsonHasEsc = true;
                if (json.contains("variation_selector")) jsonHasVariation = true;
            }
            if (!(jsonHasEsc && jsonHasVariation)) {
                device.waitForIdle();
                SystemClock.sleep(300);
            }
        }
        assertTrue("JSON tab must preserve esc key", jsonHasEsc);
        assertTrue("JSON tab must preserve variation_selector", jsonHasVariation);
        evidence("51-visual-builder-json");

        // 5) Return to Visual, close editor and picker, then edit the terminal number row.
        device.wait(Until.findObject(By.pkg(target).text(keyboardString("layout_builder_visual"))), TIMEOUT).click();
        device.waitForIdle();
        device.wait(Until.findObject(By.pkg(target).desc(keyboardString("spoken_description_action_previous"))), TIMEOUT).click();
        device.waitForIdle();
        UiObject2 closePicker = device.wait(Until.findObject(By.pkg(target).text(keyboardString("dialog_close"))), TIMEOUT);
        assertNotNull("Layout picker close button missing", closePicker);
        closePicker.click();
        assertTrue(device.wait(Until.gone(By.pkg(target).text(keyboardString("button_load_custom"))), TIMEOUT));
        device.waitForIdle();

        scrolledText(keyboardString("layout_number_row")).click();
        assertNotNull("Number row picker did not open", device.wait(Until.findObject(
                By.pkg(target).text(keyboardString("button_load_custom"))), TIMEOUT));
        device.waitForIdle();
        UiObject2 numTerminal = scrolledText(keyboardString("layout_number_row_terminal"));
        int numTargetY = numTerminal.getVisibleBounds().centerY();
        UiObject2 numClosestEdit = null;
        int numBestDistance = Integer.MAX_VALUE;
        for (UiObject2 candidate : device.findObjects(By.pkg(target).desc("edit"))) {
            Rect bounds = candidate.getVisibleBounds();
            if (bounds.width() <= 0 || bounds.height() <= 0) continue;
            int distance = Math.abs(bounds.centerY() - numTargetY);
            if (distance < numBestDistance) {
                numBestDistance = distance;
                numClosestEdit = candidate;
            }
        }
        assertNotNull("No edit button found for terminal number row", numClosestEdit);
        numClosestEdit.click();
        device.waitForIdle();
        SystemClock.sleep(250);

        // 6) Verify unshifted 1, then Shift preview reveals terminal shifted symbols ` and ~.
        assertNotNull(device.wait(Until.findObject(By.pkg(target).text("1")), TIMEOUT));
        device.wait(Until.findObject(By.pkg(target).text(keyboardString("layout_builder_preview_shift"))), TIMEOUT).click();
        device.waitForIdle();
        assertNotNull("Shifted backtick missing on number row canvas",
                device.wait(Until.findObject(By.pkg(target).text("`")), TIMEOUT));
        assertNotNull("Shifted tilde missing on number row canvas",
                device.wait(Until.findObject(By.pkg(target).text("~")), TIMEOUT));
        evidence("52-visual-builder-number-shift");

        step("PASS v5.1.0: Visual Layout Builder, terminal presets, Shift preview, and lossless JSON round-trip verified on device");
    }
}
