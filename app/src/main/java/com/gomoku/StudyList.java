package com.gomoku;

import android.app.Dialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The library and the annotation index share the same searchable, recycling sheet. */
abstract class StudyList<T> extends BaseAdapter {
    final MainActivity owner;
    final View view;
    final ListView list;
    final int height;
    Dialog dialog;
    private final List<T> visible;

    StudyList(MainActivity owner, List<T> source, int hint, boolean undo) {
        this.owner=owner;
        visible=new ArrayList<>(source);
        view=owner.getLayoutInflater().inflate(R.layout.library,new FrameLayout(owner),false);
        list=view.findViewById(R.id.records);
        list.setEmptyView(view.findViewById(R.id.libraryEmpty));
        EditText query=view.findViewById(R.id.query);
        query.setHint(hint);
        if (source.isEmpty()) ((View)query.getParent()).setVisibility(View.GONE);
        View clear=view.findViewById(R.id.resetQuery);
        clear.setOnClickListener(v -> query.setText(""));
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length()>0 ? View.VISIBLE : View.GONE);
                String term=s.toString().trim().toLowerCase(Locale.ROOT);
                visible.clear();
                for (T item:source) if (term.isEmpty() || matches(item,term)) visible.add(item);
                notifyDataSetChanged();
                list.setSelection(0);
            }
        });
        int h=owner.getResources().getConfiguration().screenHeightDp;
        height=Math.max(146,Math.min(Math.min(h-180,530),Math.max(173,source.size()*90+64)+(undo?48:0)));
    }

    abstract boolean matches(T item,String query);
    @Override public int getCount() { return visible.size(); }
    @Override public T getItem(int index) { return visible.get(index); }
    @Override public long getItemId(int index) { return index; }
}
