package com.gomoku;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Group related commands without forcing disabled options into submenus. */
final class StudyMenu {
    private final MainActivity owner;
    private final LinearLayout list;
    private Dialog popup;

    StudyMenu(MainActivity activity) {
        owner = activity;
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(5),dp(6),dp(5),dp(6));
    }

    private int dp(int size) { return UiTheme.dp(owner,size); }

    void group() {
        View rule = new View(owner);
        rule.setBackgroundColor(owner.getResources().getColor(R.color.line));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)/2));
        lp.setMargins(dp(12),dp(4),dp(12),dp(4));
        list.addView(rule,lp);
    }

    void add(int icon,String name,Runnable command) {
        TextView row = new TextView(owner);
        row.setText(name);
        row.setMinHeight(dp(48));
        row.setTextSize(16);
        row.setIncludeFontPadding(false);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setTextColor(owner.getResources().getColor(R.color.ink));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon,0,0,0);
        row.setCompoundDrawablePadding(dp(13));
        row.setPadding(dp(14),dp(8),dp(12),dp(8));
        row.setFocusable(true);
        row.setBackgroundResource(R.drawable.bg_menu);
        row.setOnClickListener(v -> {
            popup.dismiss();
            command.run();
        });
        list.addView(row,-1,-2);
    }

    void show(View anchor) {
        popup = new UiDialog.Builder(owner).input(list).popover(anchor).show();
    }
}
