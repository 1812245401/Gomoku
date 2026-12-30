package com.gomoku;

import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import java.util.LinkedHashMap;
import java.util.Map;

/** Copy-on-edit. Cancelling a note also cancels its markup edits. */
final class AnnotationSheet {
    private static final int[] BUTTONS = {R.id.triangle,R.id.circle,R.id.square,R.id.cross,R.id.letter};
    private static final String[] SHAPES = {"TR","CR","SQ","MA","LB"};
    private final MainActivity owner;
    private final Map<Integer,String> marks;
    private final View view, editor, reset;
    private final TextView toggle;
    private final BoardView preview;
    private int selected;

    AnnotationSheet(MainActivity owner,BoardView board,SgfIO.Game game,Runnable apply,EditorDraft draft) {
        this.owner = owner;
        int cursor = board.getDisplayCount();
        marks = new LinkedHashMap<>(draft==null ? game.marks(cursor) : draft.marks);
        view = owner.getLayoutInflater().inflate(R.layout.annotation_sheet,null);
        EditText title = view.findViewById(R.id.nodeTitle);
        title.setText(game.title(cursor));
        EditText input = view.findViewById(R.id.noteInput);
        input.setText(game.note(cursor));
        editor = view.findViewById(R.id.markEditor);
        preview = view.findViewById(R.id.markBoard);
        preview.setPreviewMode(true);
        preview.loadPosition(board.getMoveHistory(),board.setupCount(),board.firstBlack());
        preview.editMarks(this::mark);
        toggle = view.findViewById(R.id.markToggle);
        toggle.setOnClickListener(v -> {
            if (!editor.isShown()) {
                android.view.inputmethod.InputMethodManager ime = (android.view.inputmethod.InputMethodManager)
                        owner.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (ime != null) ime.hideSoftInputFromWindow(input.getWindowToken(),0);
            }
            display(editor.getVisibility() != View.VISIBLE);
        });
        for (int i=0;i<BUTTONS.length;i++) {
            int index = i;
            view.findViewById(BUTTONS[i]).setOnClickListener(v -> select(index));
        }
        reset = view.findViewById(R.id.resetMarks);
        reset.setOnClickListener(v -> { marks.clear(); display(true); });
        select(draft==null ? 0 : draft.tool);
        display(draft==null ? !marks.isEmpty() : draft.showMarks);
        android.app.Dialog dialog = new UiDialog.Builder(owner).title(cursor == 0 ? "开局注释" : "第 " + cursor + " 手注释")
                .input(view).negative("取消",null).positive("保存",() -> {
                    game.title(cursor,title.getText().toString());
                    game.note(cursor,input.getText().toString());
                    game.mark(cursor,marks);
                    apply.run();
                }).show();
        if (draft!=null) draft.restore(input,title);
        owner.rememberForm(dialog,()->{
            EditorDraft data=new EditorDraft(EditorDraft.Kind.NOTE,input,title);
            data.marks=new LinkedHashMap<>(marks);
            data.tool=selected;
            data.showMarks=editor.getVisibility()==View.VISIBLE;
            return data;
        });
    }

    private void select(int index) {
        selected = index;
        for (int i=0;i<BUTTONS.length;i++) view.findViewById(BUTTONS[i]).setSelected(i==selected);
    }

    private void display(boolean visible) {
        editor.setVisibility(visible ? View.VISIBLE : View.GONE);
        toggle.setText(visible ? "收起标记  ▴" : marks.isEmpty() ? "添加棋盘标记  ▾" : "棋盘标记  ·  " + marks.size() + "  ▾");
        reset.setVisibility(visible && !marks.isEmpty() ? View.VISIBLE : View.GONE);
        preview.setMarks(marks);
    }

    private void mark(int point) {
        String value = SHAPES[selected];
        String before = marks.get(point);
        if (value.equals(before) || (value.equals("LB") && before != null && before.startsWith("LB:")))
            marks.remove(point);
        else {
            if (value.equals("LB")) {
                char c = 'A';
                while (c <= 'Z' && marks.containsValue("LB:"+c)) c++;
                if (c > 'Z') { owner.tip("字母标记已用完"); return; }
                value = "LB:" + c;
            }
            marks.put(point,value);
        }
        display(true);
    }
}
