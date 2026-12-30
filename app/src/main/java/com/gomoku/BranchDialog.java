package com.gomoku;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import java.util.BitSet;
import java.util.List;

/** Only alternate leaves are shown. Selection is staged until the user confirms. */
final class BranchDialog extends BaseAdapter {
    interface Actions {
        void select(int index);
        void remove(BitSet indices);
    }

    private final MainActivity owner;
    private final SgfIO.Game study;
    private final Actions actions;
    private final BitSet staged=new BitSet();
    private final Dialog dialog;

    BranchDialog(MainActivity a,SgfIO.Game study,Actions actions) {
        owner=a;
        this.study=study;
        this.actions=actions;
        ListView list=new ListView(a);
        list.setId(R.id.variations);
        list.setDivider(a.getResources().getDrawable(R.color.line));
        list.setDividerHeight(Math.max(1,UiTheme.dp(a,1)/2));
        list.setSelector(android.R.color.transparent);
        list.setAdapter(this);
        int available=Math.max(96,a.getResources().getConfiguration().screenHeightDp-184);
        int height=Math.min(available,Math.min(490,getCount()*91+4));
        dialog=new UiDialog.Builder(a).title(a.getString(R.string.select_branch)).panel(list,height)
                .negative(a.getString(R.string.close),null)
                .positive(a.getString(R.string.variation_tree),()->{
                    if (staged.isEmpty()) owner.tree(); else actions.remove(staged);
                }).show();
        updateActions();
    }

    private void updateActions() {
        boolean edit=!staged.isEmpty();
        TextView heading=dialog.findViewById(R.id.dialogHeading);
        heading.setText(edit ? R.string.arrange_branch : R.string.select_branch);
        TextView close=dialog.findViewById(R.id.secondaryAction);
        close.setText(edit ? R.string.cancel : R.string.close);
        TextView confirm=dialog.findViewById(R.id.primaryAction);
        confirm.setVisibility(edit || !owner.hasTree() ? View.VISIBLE : View.GONE);
        confirm.setText(edit ? owner.getString(R.string.remove_count,staged.cardinality())
                : owner.getString(R.string.variation_tree));
        confirm.setBackgroundResource(edit ? R.drawable.bg_danger : R.drawable.bg_button_primary);
        confirm.setTextColor(edit ? android.graphics.Color.WHITE : owner.getResources().getColor(R.color.onAction));
    }

    public int getCount() { return study.alternatives.size(); }
    public List<int[]> getItem(int i) { return study.alternatives.get(i); }
    public long getItemId(int i) { return i; }

    private void toggle(int i) {
        staged.flip(i);
        updateActions();
        notifyDataSetChanged();
    }

    public View getView(int i,View reuse,ViewGroup parent) {
        View row=reuse==null ? owner.getLayoutInflater().inflate(R.layout.library_item,parent,false) : reuse;
        List<int[]> line=getItem(i);
        int fork=SgfIO.Game.prefix(study.moves,line);
        TextView title=row.findViewById(R.id.title), details=row.findViewById(R.id.details);
        TextView sequence=row.findViewById(R.id.date), remove=row.findViewById(R.id.recordMenu);
        SnapshotView mini=row.findViewById(R.id.mini);
        mini.setCells(SnapshotView.read(line,Math.min(line.size(),fork+1)));
        if (fork<line.size()) {
            int[] m=line.get(fork);
            if (m[0]>=0) mini.highlight(m[1]*15+m[0]);
        }
        String name=study.title(line,Math.min(line.size(),fork+1));
        title.setText(name!=null ? name : owner.getString(R.string.branch_title,i+1,line.size()-study.setup));
        if (fork<line.size()) {
            int[] first=line.get(fork);
            details.setText(owner.getString(R.string.branch_start,fork-study.setup+1,
                    (first[2]==1 ? "黑 " : "白 ") + point(first)));
        } else details.setText(R.string.branch_end);
        StringBuilder hint=new StringBuilder();
        for (int j=fork+1;j<Math.min(fork+6,line.size());j++) {
            if (hint.length()!=0) hint.append("  ");
            hint.append(point(line.get(j)));
        }
        sequence.setVisibility(hint.length()==0 ? View.GONE : View.VISIBLE);
        if (hint.length()>0) sequence.setText(owner.getString(R.string.continuation,hint));
        boolean pending=staged.get(i);
        mini.setAlpha(pending?.37f:1f);
        title.setTextColor(owner.getResources().getColor(pending?R.color.danger:R.color.ink));
        title.setPaintFlags(pending ? title.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG :
                title.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        remove.setText(pending ? R.string.undo_removal : R.string.remove);
        remove.setTextColor(owner.getResources().getColor(pending?R.color.accent:R.color.muted));
        remove.setContentDescription(owner.getString(pending ? R.string.branch_undo : R.string.branch_delete,i+1));
        remove.setOnClickListener(v -> toggle(i));
        row.setOnClickListener(v -> {
            if (!staged.isEmpty()) { toggle(i); return; }
            dialog.dismiss();
            actions.select(i);
        });
        return row;
    }

    private static String point(int[] move) {
        return move[0]<0 ? "停" : Coordinates.label(move[0],move[1]);
    }
}
