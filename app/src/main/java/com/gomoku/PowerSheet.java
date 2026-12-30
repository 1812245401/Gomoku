package com.gomoku;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Locale;

final class PowerSheet {
    private PowerSheet() {}

    static void show(Activity a,SearchProfile profile,UiDialog.OnActionClick tune,UiDialog.OnItemClick choose) {
        int cores=SearchProfile.processors();
        boolean low=SearchProfile.lowMemory(a);
        int count=SearchProfile.available(cores,low);
        int tuned=SearchProfile.tuned(a);
        String[] details={"适合长时间打谱","兼顾速度与耗电",tuned>0 ? "已按本机测速优化" : "提高分析速度",
                "优先使用性能核心","双路并行，建议搭配散热器"};
        for (int i=0;i<count;i++) {
            SearchProfile p = new SearchProfile(i,cores,low,tuned);
            String budget=(i>=SearchProfile.FAST ? "最多 " : "")+p.inference+" 线程";
            int last=i>=SearchProfile.HIGH ? SearchProfile.measuredTenths(a,i) : 0;
            if (last>0) {
                String speed=last/10+"."+last%10+" 次/秒";
                if (i==SearchProfile.FULL) budget="双路 "+p.inference+" 线程 · 建议外接散热";
                if (i==SearchProfile.FAST) budget+=" · 性能核优先";
                details[i]=budget+" · 上次 "+speed;
            } else details[i]=budget+" · "+details[i];
        }
        UiDialog.Builder dialog=new UiDialog.Builder(a).title("分析性能")
                .items(Arrays.copyOf(SearchProfile.NAMES,count),details,choose)
                .selected(profile.mode).negative("关闭",null);
        if (tune!=null) dialog.positive("本机测速",tune);
        dialog.show();
    }

    static void results(Activity a, SearchProfile current, DeviceTuner.Result result, UiDialog.OnItemClick choose) {
        View panel=a.getLayoutInflater().inflate(R.layout.tuning_result,a.findViewById(R.id.studyLayout),false);
        LinearLayout rates=panel.findViewById(R.id.tuneRates);
        TextView pool=panel.findViewById(R.id.tuneProfile);
        TextView details=panel.findViewById(R.id.tuneDetails);
        Button toggle=panel.findViewById(R.id.tuneToggle);
        int pick=result.recommended;
        String name=SearchProfile.NAMES[pick];
        double peak=0;
        for (double rate : result.rates) peak=Math.max(peak,rate);
        for (int i=SearchProfile.HIGH;i<result.rates.length;i++) {
            if (result.rates[i]<=0) continue;
            View row=a.getLayoutInflater().inflate(R.layout.tuning_rate,rates,false);
            TextView label=row.findViewById(R.id.rateMode);
            TextView value=row.findViewById(R.id.rateValue);
            ProgressBar bar=row.findViewById(R.id.rateBar);
            String speed=String.format(Locale.ROOT,"%.1f",result.rates[i]);
            label.setText(SearchProfile.NAMES[i]);
            value.setText(speed);
            int color=a.getResources().getColor(i==pick ? R.color.accent : R.color.muted);
            label.setTextColor(color);
            value.setTextColor(color);
            bar.setProgressTintList(ColorStateList.valueOf(color));
            bar.setProgress((int)Math.round(1000*result.rates[i]/peak));
            row.setContentDescription(a.getString(R.string.tuned_detail,SearchProfile.NAMES[i],speed));
            rates.addView(row);
        }
        pool.setText(a.getString(R.string.tuned_profile,result.threads,DeviceTuner.millis(result.median)));
        details.setText(result.report);
        String expand=a.getString(R.string.tuned_expand,result.count);
        toggle.setText(expand);
        toggle.setOnClickListener(v -> {
            boolean open=details.getVisibility()!=View.VISIBLE;
            details.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(open ? a.getString(R.string.tuned_fold) : expand);
            if (open) UiTheme.reveal(details);
        });
        UiDialog.Builder dialog=new UiDialog.Builder(a).title(a.getString(R.string.tuned_title,name)).input(panel);
        if (current.mode==pick) dialog.positive("完成",null);
        else dialog.positive(a.getString(R.string.tuned_use,name),() -> choose.onClick(pick))
                .negative(a.getString(R.string.tuned_keep,SearchProfile.NAMES[current.mode]),null);
        dialog.show();
    }
}
