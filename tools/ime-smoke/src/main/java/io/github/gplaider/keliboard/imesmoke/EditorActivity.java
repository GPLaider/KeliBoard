// SPDX-License-Identifier: GPL-3.0-only
package io.github.gplaider.keliboard.imesmoke;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.BaseInputConnection;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** A disposable editor, so the smoke test never types into a user's app. */
public final class EditorActivity extends Activity {
    public static EditText currentEditor;
    public static int backgroundClicks = 0;
    public static int lastEditorAction = -1;
    public static boolean lastEditorActionHadComposing = false;
    public static int lastContextMenuAction = -1;
    public static final ArrayList<KeyEvent> keyDownEvents = new ArrayList<>();
    public static final ArrayList<String> connectionEvents = new ArrayList<>();

    private static void recordConnection(EditText editor, String operation) {
        connectionEvents.add(operation + " editor=" + System.identityHashCode(editor)
                + " text=" + editor.getText() + " composing="
                + BaseInputConnection.getComposingSpanStart(editor.getText()) + ":"
                + BaseInputConnection.getComposingSpanEnd(editor.getText())
                + " selection=" + editor.getSelectionStart() + ":" + editor.getSelectionEnd());
    }
    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        backgroundClicks = 0;
        layout.setClickable(true);
        layout.setOnClickListener(v -> backgroundClicks++);
        // Leave room for system bars, including Android 15+ edge-to-edge enforcement.
        layout.setPadding(24, 120, 24, 24);
        TextView title = new TextView(this);
        title.setText("KeliBoard IME smoke editor");
        layout.addView(title);
        EditText editor = new EditText(this) {
            @Override public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection connection = super.onCreateInputConnection(info);
                if (connection == null) return null;
                EditText owner = this;
                recordConnection(owner, "create inputType=" + info.inputType + " imeOptions=" + info.imeOptions
                        + " initialSelection=" + info.initialSelStart + ":" + info.initialSelEnd);
                return new InputConnectionWrapper(connection, false) {
                    @Override public boolean commitText(CharSequence text, int position) {
                        boolean result = super.commitText(text, position);
                        recordConnection(owner, "commitText(" + text + ")=" + result);
                        return result;
                    }
                    @Override public boolean setComposingText(CharSequence text, int position) {
                        boolean result = super.setComposingText(text, position);
                        recordConnection(owner, "setComposingText(" + text + ")=" + result);
                        return result;
                    }
                    @Override public boolean setComposingRegion(int start, int end) {
                        boolean result = super.setComposingRegion(start, end);
                        recordConnection(owner, "setComposingRegion(" + start + "," + end + ")=" + result);
                        return result;
                    }
                    @Override public boolean finishComposingText() {
                        boolean result = super.finishComposingText();
                        recordConnection(owner, "finishComposingText=" + result);
                        return result;
                    }
                    @Override public boolean setSelection(int start, int end) {
                        boolean result = super.setSelection(start, end);
                        recordConnection(owner, "setSelection(" + start + "," + end + ")=" + result);
                        return result;
                    }
                    @Override public boolean deleteSurroundingText(int before, int after) {
                        recordConnection(owner, "deleteSurroundingText(" + before + "," + after + ")");
                        return super.deleteSurroundingText(before, after);
                    }
                    @Override public boolean performEditorAction(int actionCode) {
                        lastEditorAction = actionCode;
                        lastEditorActionHadComposing = BaseInputConnection.getComposingSpanStart(owner.getText()) >= 0
                                && BaseInputConnection.getComposingSpanEnd(owner.getText())
                                        > BaseInputConnection.getComposingSpanStart(owner.getText());
                        recordConnection(owner, "performEditorAction(" + actionCode + ")");
                        return super.performEditorAction(actionCode);
                    }
                    @Override public boolean performContextMenuAction(int id) {
                        lastContextMenuAction = id;
                        recordConnection(owner, "performContextMenuAction(" + id + ")");
                        return super.performContextMenuAction(id);
                    }
                };
            }
            @Override public boolean onKeyDown(int code, KeyEvent event) {
                keyDownEvents.add(new KeyEvent(event));
                return super.onKeyDown(code, event);
            }
            @Override public boolean onKeyPreIme(int code, KeyEvent event) {
                recordConnection(this, "preIme " + event);
                return super.onKeyPreIme(code, event);
            }
            @Override public boolean onKeyShortcut(int code, KeyEvent event) {
                recordConnection(this, "shortcut " + event);
                return super.onKeyShortcut(code, event);
            }
        };
        currentEditor = editor;
        lastEditorAction = -1;
        lastEditorActionHadComposing = false;
        lastContextMenuAction = -1;
        keyDownEvents.clear();
        connectionEvents.clear();
        editor.setId(R.id.smoke_editor);
        boolean multilineCaps = getIntent().getBooleanExtra("multilineCaps", false);
        boolean allowLearning = getIntent().getBooleanExtra("allowLearning", false);
        int learningFlag = allowLearning ? 0 : EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        if (multilineCaps) {
            editor.setSingleLine(false);
            editor.setMinLines(3);
            editor.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
            editor.setImeOptions(EditorInfo.IME_FLAG_NO_ENTER_ACTION
                    | learningFlag
                    | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        } else {
            editor.setSingleLine(true);
            editor.setInputType(getIntent().getBooleanExtra("plainText", false)
                    ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
                    : InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            editor.setImeOptions((getIntent().getBooleanExtra("plainText", false) ? 0 : EditorInfo.IME_FLAG_FORCE_ASCII)
                    | learningFlag | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        }
        String selectionFixture = getIntent().getStringExtra("selectionFixture");
        if ("p1-final-wave".equals(selectionFixture)) {
            editor.setSingleLine(false);
            editor.setMinLines(2);
            editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
            editor.setImeOptions(EditorInfo.IME_ACTION_SEARCH | learningFlag | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            editor.setOnEditorActionListener((v, actionId, event) -> true);
        } else if ("p2-usability-wave".equals(selectionFixture)) {
            editor.setSingleLine(true);
            editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
            editor.setImeOptions(EditorInfo.IME_ACTION_SEARCH | learningFlag | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            editor.setImeActionLabel("Search", EditorInfo.IME_ACTION_UNSPECIFIED);
            editor.setOnEditorActionListener((v, actionId, event) -> true);
        } else if ("recapitalize-backward".equals(selectionFixture) || "recapitalize-forward".equals(selectionFixture)) {
            editor.setText("pre hello world post");
        } else if ("recapitalize-backward-unicode".equals(selectionFixture)) {
            editor.setText("pre stra\u00dfe post");
        }
        layout.addView(editor, new LinearLayout.LayoutParams(-1, -2));
        setContentView(layout);
        editor.requestFocus();
        // TextView can normalize an old selection while gaining focus. Set the app's
        // initial anchor/focus after that transition, before input starts.
        if ("recapitalize-backward".equals(selectionFixture)) editor.setSelection(15, 4);
        else if ("recapitalize-forward".equals(selectionFixture)) editor.setSelection(4, 15);
        else if ("recapitalize-backward-unicode".equals(selectionFixture)) editor.setSelection(10, 4);
    }
}
