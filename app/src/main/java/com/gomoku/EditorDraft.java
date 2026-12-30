package com.gomoku;

import android.widget.EditText;
import java.util.Map;

/** Only data crosses a configuration change. Drafts aren't saved to the library or
 * the activity state parcel, which can be too small even for one pasted SGF. */
final class EditorDraft {
    enum Kind { DETAILS, NOTE, PASTE, COPY, RENAME, TRIAL }
    interface Capture { EditorDraft collect(); }
    final Kind kind;
    private final String[] values;
    private int focused = -1, start, end;
    Map<Integer,String> marks;
    int tool;
    boolean showMarks;
    GameRecord record;
    Candidate candidate;
    int previewPly, trialStart;
    String positionKey;

    EditorDraft(Kind kind,EditText... inputs) {
        this.kind = kind;
        values = new String[inputs.length];
        for (int i=0;i<inputs.length;i++) {
            EditText input=inputs[i];
            values[i]=input.getText().toString();
            if (input.hasFocus()) {
                focused=i;
                start=input.getSelectionStart();
                end=input.getSelectionEnd();
            }
        }
    }

    void restore(EditText... inputs) {
        for (int i=0;i<values.length;i++) inputs[i].setText(values[i]);
        if (focused>=0) {
            EditText active=inputs[focused];
            active.requestFocus();
            if (start>=0 && end>=0 && Math.max(start,end)<=active.length()) active.setSelection(start,end);
        }
    }
}
