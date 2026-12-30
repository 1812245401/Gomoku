package com.gomoku;

import android.app.Dialog;
import android.content.res.AssetManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The longest notice exceeds 300 kB. Only lay out visible blocks. */
final class LicenseSheet {
    private static final String[] TITLES = {
            "智子 b24", "弈研 · Gomoku", "KataGomo", "引擎依赖", "ONNX Runtime", "ONNX Runtime 第三方声明"
    };
    private static final String[] FILES = {"model", "app", "katagomo", "cpp", "ort", "thirdparty"};

    static void choose(AboutActivity owner) {
        new UiDialog.Builder(owner).title("智子 b24 与开源许可")
                .items(TITLES, new String[]{"来源与移动端适配","应用源码","搜索引擎与贡献者"},
                        i -> show(owner,i)).negative("完成",null).show();
    }

    static List<String> load(AssetManager assets,int index) throws IOException {
        List<String> blocks = new ArrayList<>();
        try (BufferedReader input = new BufferedReader(new InputStreamReader(
                assets.open("notices/" + FILES[index] + ".txt"),StandardCharsets.UTF_8))) {
            StringBuilder part = new StringBuilder();
            String line;
            while ((line = input.readLine()) != null) {
                part.append(line).append('\n');
                if (part.length() >= 1600 || (part.length() >= 720 && line.isEmpty())) {
                    blocks.add(part.toString());
                    part.setLength(0);
                }
            }
            if (part.length() > 0) blocks.add(part.toString());
        }
        return blocks;
    }

    private static void show(AboutActivity owner,int index) {
        ListView body = new ListView(owner);
        body.setDivider(null);
        body.setPadding(UiTheme.dp(owner,20),0,UiTheme.dp(owner,20),UiTheme.dp(owner,12));
        Dialog dialog = new UiDialog.Builder(owner).title(TITLES[index]).panel(body,404)
                .negative("完成",null).show();
        AssetManager assets = owner.getAssets();
        new Thread(() -> {
            List<String> blocks;
            try { blocks = load(assets,index); }
            catch (IOException | IllegalArgumentException e) {
                blocks = java.util.Collections.singletonList("无法读取本地声明");
            }
            List<String> result = blocks;
            owner.runOnUiThread(() -> {
                if (dialog.isShowing() && !owner.isDestroyed())
                    body.setAdapter(new NoticeAdapter(result));
            });
        },"StudyNotices").start();
    }

    private static final class NoticeAdapter extends BaseAdapter {
        private final List<String> blocks;
        NoticeAdapter(List<String> blocks) { this.blocks = blocks; }
        @Override public int getCount() { return blocks.size(); }
        @Override public String getItem(int position) { return blocks.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }
        @Override public View getView(int position,View recycled,ViewGroup parent) {
            TextView text;
            if (recycled == null) {
                text = new TextView(parent.getContext());
                text.setTextSize(14);
                text.setTextColor(parent.getResources().getColor(R.color.ink));
                text.setLineSpacing(0,1.15f);
            } else text = (TextView)recycled;
            text.setText(getItem(position));
            return text;
        }
    }
}
