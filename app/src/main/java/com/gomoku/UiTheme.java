package com.gomoku;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;

final class UiTheme {
    private UiTheme() {}
    static int dp(android.content.Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    static void update(android.widget.TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    static boolean motion(View view) {
        return view.isShown() && view.isHardwareAccelerated()
                && (Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
    }

    // Trigger on page transitions only. Engine frames never restart this animation.
    static void reveal(View page) {
        page.animate().cancel();
        if (!motion(page)) {
            page.setAlpha(1f);
            page.setTranslationY(0f);
            return;
        }
        page.setAlpha(.90f);
        page.setTranslationY(6 * page.getResources().getDisplayMetrics().density);
        page.animate().translationY(0).alpha(1).setDuration(190)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    static void applySystemBars(Activity a) {
        Window window = a.getWindow();
        boolean light = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                != Configuration.UI_MODE_NIGHT_YES;
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            WindowInsetsController bars = window.getInsetsController();
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (bars != null) bars.setSystemBarsAppearance(light ? mask : 0, mask);
            View content = a.findViewById(android.R.id.content);
            content.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
            content.requestApplyInsets();
        } else {
            int background = a.getResources().getColor(R.color.canvas);
            window.setStatusBarColor(light && Build.VERSION.SDK_INT < 23 ? 0xff21242b : background);
            window.setNavigationBarColor(light && Build.VERSION.SDK_INT < 26 ? 0xff21242b : background);
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            if (light && Build.VERSION.SDK_INT >= 23) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (light && Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    static View dialogInput(Activity a, EditText input) {
        input.setTextColor(a.getResources().getColor(R.color.ink));
        input.setHintTextColor(a.getResources().getColor(R.color.muted));
        input.setTextSize(16);
        input.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        input.setBackgroundResource(R.drawable.bg_input);
        FrameLayout box = new FrameLayout(a);
        box.setPadding(dp(a, 20), dp(a, 6), dp(a, 20), dp(a, 8));
        box.addView(input, new FrameLayout.LayoutParams(-1, -2));
        return box;
    }
}
