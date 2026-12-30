package com.gomoku;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import java.util.Collections;
import java.util.List;

/** One indexed list for both the main line and the read-only trial board. */
final class MoveLedger extends BaseAdapter {
    private final GridView grid;
    private List<int[]> history = Collections.emptyList();
    private int cursor;
    private boolean pending;

    MoveLedger(GridView grid, BoardView board) {
        this.grid = grid;
        grid.setAdapter(this);
        grid.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB) -> {
            // A data change restores the old scroll anchor during layout.
            // Wait for the new rows before following an appended move.
            if (pending || b-t!=oldB-oldT || r-l!=oldR-oldL) {
                pending=false;
                revealCursor(true);
            }
        });
        grid.setOnItemClickListener((parent,v,index,id) -> board.review(index+1));
    }

    void replace(List<int[]> moves, int current) {
        history = new java.util.ArrayList<>(moves);
        cursor = current;
        pending=true;
        notifyDataSetChanged();
        // A jump to another study may be many screens away. Give the
        // adapter the new anchor now, before its first layout pass.
        int target=Math.max(0,current-1);
        if (!history.isEmpty() && (target<grid.getFirstVisiblePosition()
                || target>grid.getLastVisiblePosition()+Math.max(1,grid.getNumColumns())))
            grid.setSelectionFromTop(target,0);
    }

    void seek(int current) {
        if (current==cursor) return;
        highlight(cursor-1,false);
        cursor=current;
        highlight(cursor-1,true);
        if (!pending) revealCursor(false);
    }

    private void revealCursor(boolean layingOut) {
        if (history.isEmpty() || grid.getChildCount()==0) return;
        // The last visible item can be just one pixel tall. Use actual row
        // bounds, including partially scrolled rows, and move only the excess.
        int target=Math.max(0,cursor-1), columns=Math.max(1,grid.getNumColumns());
        View first=grid.getChildAt(0);
        int rows=target/columns-grid.getFirstVisiblePosition()/columns;
        int top=first.getTop()+rows*(first.getHeight()+grid.getVerticalSpacing());
        int above=top-grid.getPaddingTop();
        int below=top+first.getHeight()-grid.getHeight()+grid.getPaddingBottom();
        int shift=above<0 ? above : Math.max(0,below);
        if (shift==0) return;
        if (Math.abs(shift)<grid.getHeight()-grid.getPaddingTop()-grid.getPaddingBottom()-1)
            grid.scrollListBy(shift);
        else if (layingOut) {
            // A cold restore precedes the first grid measurement. Set a far
            // anchor after layout and skip the frame showing the wrong rows.
            grid.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    grid.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (pending || target!=Math.max(0,cursor-1) || !grid.isShown()) return true;
                    grid.setSelection(target);
                    return false;
                }
            });
        } else grid.setSelection(target);
    }

    private void highlight(int index,boolean selected) {
        if (index<0) return;
        MoveCell cell=(MoveCell)grid.getChildAt(index-grid.getFirstVisiblePosition());
        if (cell!=null) cell.highlight(selected);
    }

    public int getCount() { return history.size(); }
    public int[] getItem(int index) { return history.get(index); }
    @Override public boolean hasStableIds() { return true; }
    public long getItemId(int index) { return index; }

    public View getView(int index, View reuse, ViewGroup parent) {
        MoveCell cell=(MoveCell)reuse;
        if (cell==null) {
            cell=new MoveCell(parent.getContext());
            cell.setLayoutParams(new GridView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,UiTheme.dp(parent.getContext(),48)));
        }
        cell.bind(getItem(index),index,cursor==index+1);
        return cell;
    }
}
