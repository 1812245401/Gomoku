package com.gomoku;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Everything except explicit contact links is available without a browser. */
public final class AboutActivity extends StudyActivity {
    private static final String REPOSITORY = "https://github.com/1812245401/Gomoku";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_about);
        UiTheme.applySystemBars(this);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        ((TextView)findViewById(R.id.version)).setText(getString(R.string.version_details,BuildConfig.VERSION_NAME));
        if (getResources().getConfiguration().screenWidthDp > 572)
            findViewById(R.id.aboutPage).getLayoutParams().width = dp(572);

        LinearLayout links = findViewById(R.id.links);
        row(links,R.drawable.ic_info,"智子 b24 与开源许可",() -> LicenseSheet.choose(this));
        row(links,R.drawable.ic_eye,"隐私与数据",() -> article("隐私与数据",
                "分析和截图处理都在本机进行。弈研不申请联网、相机或整库读图权限，不主动上传棋谱或截图。",
                "只读取你选择或分享的文件。棋谱、进度和偏好存放在应用私有空间。系统备份与设备迁移取决于 Android 设置。",
                "棋谱库备份含已保存的棋谱、注释和复盘，文件未加密。请存放在可信的位置。",
                "导出的位置由你选择。打开 GitHub 时由外部应用接管，可能使用网络。"));
        row(links,R.drawable.ic_manual,"项目与反馈",() -> new UiDialog.Builder(this)
                .title("弈研 · GitHub").items(new String[]{"查看源代码","反馈问题"},null,
                        i -> open(i==0 ? REPOSITORY : REPOSITORY+"/issues"))
                .negative("取消",null).show());
    }

    private int dp(int value) { return UiTheme.dp(this,value); }

    private void row(LinearLayout group,int icon,String title,Runnable action) {
        if (group.getChildCount() != 0) {
            View line = new View(this);
            line.setBackgroundColor(getResources().getColor(R.color.line));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)/2));
            lp.setMarginStart(dp(46));
            group.addView(line,lp);
        }
        TextView row = new TextView(this);
        row.setText(title);
        row.setTextSize(16);
        row.setTextColor(getResources().getColor(R.color.ink));
        row.setBackgroundResource(R.drawable.bg_dialog_item);
        row.setMinimumHeight(dp(56));
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.Drawable glyph = getResources().getDrawable(icon,getTheme()).mutate();
        glyph.setTint(getResources().getColor(R.color.accent));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(glyph,null,getResources().getDrawable(R.drawable.ic_forward,getTheme()),null);
        row.setCompoundDrawablePadding(dp(13));
        row.setPadding(dp(12),dp(8),dp(10),dp(8));
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        group.addView(row,-1,-2);
    }

    private void article(String title,String... body) {
        TextView text = new TextView(this);
        text.setText(android.text.TextUtils.join("\n\n",body));
        text.setTextColor(getResources().getColor(R.color.ink));
        text.setTextSize(16);
        text.setLineSpacing(dp(3),1);
        text.setPadding(dp(20),0,dp(20),dp(18));
        new UiDialog.Builder(this).title(title).input(text).negative("完成",null).show();
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this,"未找到可打开的应用",Toast.LENGTH_SHORT).show();
        }
    }
}
