// SPDX-License-Identifier: GPL-3.0-only
package io.github.gplaider.keliboard.imesmoke;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
public final class ImeSmokeTest {
    private static final long TIMEOUT = 15000;
    private static final String FIXTURE = "io.github.gplaider.keliboard.imesmoke";
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

    private void step(String message) {
        Log.i("ImeSmoke", message);
        Bundle status = new Bundle();
        status.putString("stream", "[IME SMOKE] " + message + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
    }

    private void evidence(String name) throws Exception {
        String run = InstrumentationRegistry.getArguments().getString("evidenceRun");
        assertTrue("Pass a unique -e evidenceRun <32 hex characters>",
                run != null && run.matches("[0-9a-f]{32}"));
        File dir = new File(context.getExternalFilesDir(null), "evidence/" + run);
        assertTrue("Cannot create evidence directory", dir.isDirectory() || dir.mkdirs());
        device.dumpWindowHierarchy(new File(dir, name + ".xml"));
        assertTrue("Screenshot failed", device.takeScreenshot(new File(dir, name + ".png")));
    }

    private String label(Resources resources, String target, String name) {
        int id = resources.getIdentifier(name, "string", target);
        assertTrue("Cannot resolve settings label: " + name, id != 0);
        return resources.getString(id);
    }

    private Pattern localeName(Locale locale, Resources resources) {
        return Pattern.compile(Pattern.quote(locale.getDisplayName(resources.getConfiguration().locale)),
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    // HeliBorg/HeliBoard#2969: each bundled Cyrillic dictionary has exactly one other
    // compatible dictionary. That remaining language must still be selectable.
    private void verifyCyrillicMultilingualTyping(String target, Resources resources) throws Exception {
        Locale[] locales = {new Locale("ru"), new Locale("bg")};
        for (int i = 0; i < locales.length; i++) {
            Locale main = locales[i];
            Locale secondary = locales[1 - i];
            step("Verify multilingual typing for " + main + " with " + secondary);
            context.startActivity(new Intent().setComponent(new ComponentName(target,
                    "helium314.keyboard.settings.SettingsActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            device.waitForIdle();
            UiObject2 languages = device.wait(Until.findObject(By.pkg(target).text(
                    label(resources, target, "language_and_layouts_title"))), TIMEOUT);
            assertNotNull("Language settings menu missing", languages);
            languages.click();
            assertTrue("Language list did not open", device.wait(Until.hasObject(By.pkg(target)
                    .text(label(resources, target, "text_tap_languages"))), TIMEOUT));
            device.waitForIdle();
            UiObject2 search = device.wait(Until.findObject(By.pkg(target).desc(
                    label(resources, target, "label_search_key"))), TIMEOUT);
            assertNotNull("Language search button missing", search);
            search.click();
            UiObject2 searchInput = device.wait(Until.findObject(By.pkg(target)
                    .clazz("android.widget.EditText").focused(true)), TIMEOUT);
            assertNotNull("Language search field did not gain focus", searchInput);
            searchInput.setText(main.getDisplayName(resources.getConfiguration().locale));
            device.waitForIdle();
            // Match the clickable Settings SubtypeRow directly so KeliBoard's own IME suggestion
            // strip chip (same package, clickable TextView inside non-clickable suggestions_strip)
            // cannot shadow the language row in API 35 window traversal order.
            UiObject2 languageRow = device.wait(Until.findObject(By.pkg(target)
                    .clickable(true)
                    .hasDescendant(By.clazz("android.widget.TextView")
                            .clickable(false)
                            .text(localeName(main, resources)), 2)), TIMEOUT);
            assertNotNull("Clickable language row not found: " + main, languageRow);
            languageRow.click();
            UiObject2 title = device.wait(Until.findObject(By.pkg(target).text(
                    label(resources, target, "secondary_locale"))), TIMEOUT);
            assertNotNull("Multilingual typing hidden with one secondary language: " + main, title);
            evidence("03-multilingual-" + main);
            UiObject2 selection = title.getParent().findObject(By.text(
                    label(resources, target, "action_none")));
            assertNotNull("Fresh subtype must have no secondary language", selection);
            selection.click();
            UiObject2 choice = device.wait(Until.findObject(By.pkg(target)
                    .text(localeName(secondary, resources))), TIMEOUT);
            assertNotNull("Compatible secondary dictionary missing: " + secondary, choice);
            choice.click();
            UiObject2 confirm = device.wait(Until.findObject(By.pkg(target)
                    .text(resources.getString(android.R.string.ok))), TIMEOUT);
            assertNotNull("Secondary language confirmation missing", confirm);
            confirm.click();
            UiObject2 saved = device.wait(Until.findObject(By.pkg(target)
                    .text(localeName(secondary, resources))), TIMEOUT);
            assertNotNull("Selected secondary language was not saved", saved);
            saved.click();
            assertTrue("Secondary language picker did not reopen", device.wait(Until.hasObject(
                    By.pkg(target).text(label(resources, target, "locales_with_dict"))), TIMEOUT));
            UiObject2 savedChoice = device.findObject(By.pkg(target).text(localeName(secondary, resources)));
            assertNotNull("Saved secondary language is missing from picker", savedChoice);
            UiObject2 selected = savedChoice.getParent().findObject(By.checkable(true).checked(true));
            assertNotNull("Reopened picker lost its secondary language selection", selected);
            evidence("04-multilingual-saved-" + main);
            device.pressBack();
            step("PASS: " + main + " can select and retain " + secondary);
        }
    }

    @Test
    public void keyboardInputAndSettings() throws Exception {
        String target = InstrumentationRegistry.getArguments().getString("targetPackage");
        assertNotNull("Pass -e targetPackage <keyboard applicationId>", target);
        String ime = target + "/helium314.keyboard.latin.LatinIME";
        try {
            step("Verify enabled and selected IME: " + ime);
            InputMethodManager imm = context.getSystemService(InputMethodManager.class);
            boolean enabled = false;
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (info.getId().equals(ime)) enabled = true;
            }
            assertTrue("KeliBoard IME is not enabled", enabled);
            assertEquals("KeliBoard is not the selected IME", ime,
                    Settings.Secure.getString(context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD));

            // UI Automator's accessibility connection is active before the keyboard is created.
            // This exposes KeliBoard's virtual key nodes without enabling touch exploration.
            step("Open fixture and focus its empty editor");
            Intent editorIntent = new Intent(context, EditorActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            context.startActivity(editorIntent);
            UiObject2 editor = device.wait(Until.findObject(By.res(FIXTURE, "smoke_editor")), TIMEOUT);
            assertNotNull("Fixture editor did not appear (is the device unlocked?)", editor);
            String initialText = editor.getText(); // empty accessibility text can be null
            assertTrue("Fixture editor must start empty", initialText == null || initialText.isEmpty());
            editor.click();
            assertTrue("Editor did not gain focus", device.wait(
                    Until.hasObject(By.res(FIXTURE, "smoke_editor").focused(true)), TIMEOUT));

            step("Tap the actual KeliBoard q, w, e keys");
            for (String letter : new String[]{"q", "w", "e"}) {
                UiObject2 key = device.wait(Until.findObject(By.pkg(target).desc(letter)), TIMEOUT);
                assertNotNull("Visible KeliBoard key missing: " + letter, key);
                key.click(); // injects a touch at the virtual key's screen bounds; no text/keyevent injection
            }
            assertTrue("Editor text did not become exactly qwe", device.wait(
                    Until.hasObject(By.res(FIXTURE, "smoke_editor").text("qwe")), TIMEOUT));
            evidence("01-keyboard-input");
            step("PASS: real keyboard touch input produced exactly qwe");

            step("Launch exported SettingsActivity and verify main settings content");
            context.startActivity(new Intent().setComponent(new ComponentName(target,
                    "helium314.keyboard.settings.SettingsActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            Resources resources = context.getPackageManager().getResourcesForApplication(target);
            int titleId = resources.getIdentifier("language_and_layouts_title", "string", target);
            assertTrue("Cannot resolve main settings label", titleId != 0);
            assertTrue("Main settings content did not appear", device.wait(
                    Until.hasObject(By.pkg(target).text(resources.getString(titleId))), TIMEOUT));
            evidence("02-settings");
            step("PASS: main settings screen is visible");
            verifyCyrillicMultilingualTyping(target, resources);
        } catch (Throwable failure) {
            step("FAIL: " + failure);
            try {
                evidence("99-failure");
            } catch (Exception captureFailure) {
                Log.e("ImeSmoke", "Could not capture failure evidence", captureFailure);
            }
            throw failure;
        }
    }
}
