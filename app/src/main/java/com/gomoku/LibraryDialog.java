package com.gomoku;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;

final class LibraryDialog extends StudyList<GameShelf.Item> {
    interface Actions {
        void open(GameShelf.Item game);
        void more(GameShelf.Item game);
        void importGames();
        void undo();
    }

    static java.text.DateFormat dateFormat() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault());
    }

    private final java.text.DateFormat dates=dateFormat();
    private final Actions actions;

    LibraryDialog(MainActivity owner,List<GameShelf.Item> saved,boolean undo,Actions actions) {
        super(owner,saved,R.string.library_search,undo);
        this.actions = actions;
        TextView empty = view.findViewById(R.id.libraryEmpty);
        if (saved.isEmpty()) empty.setText("暂无棋谱");
        list.setAdapter(this);
        View restore = view.findViewById(R.id.undoDelete);
        restore.setVisibility(undo ? View.VISIBLE : View.GONE);
        String title = saved.isEmpty() ? "我的棋谱" : "我的棋谱  ·  " + saved.size();
        dialog = new UiDialog.Builder(owner).title(title).panel(view,height)
                .negative("关闭",null).positive(saved.isEmpty() ? "导入" : "导入与备份",actions::importGames).show();
        restore.setOnClickListener(v -> { dialog.dismiss(); actions.undo(); });
    }

    @Override boolean matches(GameShelf.Item item,String q) {
        return item.searchName.contains(q) || rule(item).contains(q);
    }

    private static String rule(GameShelf.Item item) {
        return item.renju == null ? "" : item.renju ? "有禁手" : "无禁手";
    }

    static void fill(View row,GameShelf.Item item,java.text.DateFormat dates) {
        byte[] cells=item.cells;
        ((SnapshotView)row.findViewById(R.id.mini)).setCells(cells);
        ((TextView)row.findViewById(R.id.title)).setText(item.name);
        int cursor=item.cursor;
        String moves = item.moveCount == 0 && item.setup > 0 ? "摆子 " + item.setup
                : (cursor < item.moveCount ? cursor + " / " : "") + item.moveCount + " 手";
        String summary = moves + (item.renju == null ? "" : "  ·  "+rule(item));
        if (item.reviewed) summary += "  ·  含复盘";
        if (item.backupCopy) summary = "备份副本  ·  "+summary;
        ((TextView)row.findViewById(R.id.details)).setText(cells == null ? "记录异常 · 原始内容保留" : summary);
        ((TextView)row.findViewById(R.id.date)).setText(dates.format(new java.util.Date(item.timestamp)));
    }

    public View getView(int index,View reuse,ViewGroup parent) {
        View row = reuse == null ? owner.getLayoutInflater().inflate(R.layout.library_item,parent,false) : reuse;
        GameShelf.Item item = getItem(index);
        fill(row,item,dates);
        View menu = row.findViewById(R.id.recordMenu);
        menu.setContentDescription(item.name+"，更多操作");
        menu.setOnClickListener(v -> { dialog.dismiss(); actions.more(item); });
        row.setOnClickListener(v -> { dialog.dismiss(); actions.open(item); });
        return row;
    }
}
