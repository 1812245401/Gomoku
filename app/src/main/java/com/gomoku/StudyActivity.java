package com.gomoku;

import android.app.Activity;
import android.app.Dialog;
import java.util.HashSet;

/** Releasing an activity also releases any open sheet, including after rotation. */
abstract class StudyActivity extends Activity {
    final HashSet<Dialog> sheets = new HashSet<>();

    void sheetClosed(Dialog sheet) {
        if (sheets.remove(sheet) && sheets.isEmpty()) onSheetsClosed();
    }

    void onSheetsClosed() {}

    @Override protected void onDestroy() {
        for (Dialog sheet : sheets.toArray(new Dialog[0])) sheet.dismiss();
        sheets.clear();
        super.onDestroy();
    }
}
