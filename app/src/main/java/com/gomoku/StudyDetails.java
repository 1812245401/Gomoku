package com.gomoku;

import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Work on a draft. Only Done changes the open game, never its saved library entry. */
final class StudyDetails {
    private static final String[] FIELDS = {"GN","PB","PW","RE","DT","EV","RO","PC"};
    private static final String[] LABELS = {"棋谱名","黑方","白方","结果","日期","赛事","轮次","地点"};
    private static final String[] HINTS = {"未命名棋谱","执黑棋手","执白棋手","如 B+R、W+R 或 0","YYYY-MM-DD","赛事名称","轮次或局次","对局地点"};

    static void show(MainActivity owner,SgfIO.Game game,Runnable changed,EditorDraft draft) {
        LinearLayout form = new LinearLayout(owner);
        form.setOrientation(LinearLayout.VERTICAL);
        int gap = UiTheme.dp(owner,12);
        form.setPadding(gap,0,gap,gap);
        EditText[] inputs = new EditText[FIELDS.length];
        for (int i = 0; i < FIELDS.length; i++) {
            LinearLayout row = new LinearLayout(owner);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(owner);
            label.setText(LABELS[i]);
            label.setTextSize(15);
            label.setTextColor(owner.getResources().getColor(R.color.ink));
            label.setPadding(gap/2,0,gap,0);
            row.addView(label,UiTheme.dp(owner,78),-2);
            EditText input = inputs[i] = new EditText(owner);
            input.setId(android.view.View.generateViewId());
            label.setLabelFor(input.getId());
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setImeOptions(i == inputs.length-1 ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT);
            input.setTextSize(15);
            input.setTextColor(owner.getResources().getColor(R.color.ink));
            input.setHintTextColor(owner.getResources().getColor(R.color.muted));
            input.setHint(HINTS[i]);
            input.setText(i == 0 ? game.name : game.metadata.get(FIELDS[i]));
            input.setBackgroundResource(R.drawable.bg_input);
            input.setMinHeight(UiTheme.dp(owner,48));
            input.setPadding(gap,gap/2,gap,gap/2);
            row.addView(input,new LinearLayout.LayoutParams(0,-2,1f));
            row.setPadding(0,gap/4,0,gap/4);
            form.addView(row,-1,-2);
        }
        android.app.Dialog dialog = new UiDialog.Builder(owner).title("棋局信息").input(form).negative("取消",null).positive("完成",() -> {
            for (int i = 0; i < FIELDS.length; i++) {
                String value = inputs[i].getText().toString().trim();
                if (i == 0) {
                    if (!value.isEmpty() || !owner.linked()) game.name = value.isEmpty() ? null : value;
                } else if (value.isEmpty()) game.metadata.remove(FIELDS[i]);
                else game.metadata.put(FIELDS[i],value);
            }
            changed.run();
        }).show();
        if (draft!=null) draft.restore(inputs);
        owner.rememberForm(dialog,()->new EditorDraft(EditorDraft.Kind.DETAILS,inputs));
    }
}
