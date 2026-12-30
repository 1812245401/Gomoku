package com.gomoku;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Momentary variation overlay. The platform handles scrolling, long-press
 * timing and haptics. A normal tap still opens the editable trial. */
final class VariationHold implements View.OnTouchListener, View.OnLongClickListener {
    private final AnalysisController analysis;
    private final BoardView board;
    private final TextView status;
    private View touching, active;
    private final android.graphics.Rect visible=new android.graphics.Rect();
    private CharSequence original;

    VariationHold(AnalysisController analysis,BoardView board,TextView status) {
        this.analysis=analysis;
        this.board=board;
        this.status=status;
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    void bind(View target) {
        // Observe releases without consuming a single event or replacing
        // performClick. Accessibility actions open the persistent sheet.
        target.setOnTouchListener(this);
        target.setOnLongClickListener(this);
    }

    @Override public boolean onTouch(View view,MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (active==null) touching=view;
                break;
            case MotionEvent.ACTION_MOVE:
                if (view==touching && active instanceof CandidateRow) slide(view,e);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (view==touching) finish(true);
                break;
        }
        return false;
    }

    @Override public boolean onLongClick(View view) {
        if (active!=null || !view.isShown()) return false;
        if (view!=touching) return !view.isPressed() && view.performClick();
        if (!analysis.active() || analysis.choices().isEmpty()) return false;
        original=status.getText();
        if (!show(view)) { original=null; return false; }
        if (view.getParent()!=null) view.getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }

    // Normal scrolling remains available until a long-press is recognized.
    // The snapshot is frozen so each target stays under the same finger.
    private void slide(View source,MotionEvent event) {
        if (!(source.getParent() instanceof ViewGroup)) return;
        ViewGroup rows=(ViewGroup)source.getParent();
        int x=source.getLeft()+Math.round(event.getX()),y=source.getTop()+Math.round(event.getY());
        if (active.getTop()<=y && y<active.getBottom()) return;
        if (!rows.getLocalVisibleRect(visible) || !visible.contains(x,y)) return;
        for (int i=0;i<rows.getChildCount();i++) {
            View row=rows.getChildAt(i);
            if (!row.isShown() || y<row.getTop() || y>=row.getBottom()) continue;
            if (show(row)) row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            return;
        }
    }

    private void highlight(boolean clear) {
        if (!(active instanceof CandidateRow) || !(active.getParent() instanceof ViewGroup)) return;
        ViewGroup rows=(ViewGroup)active.getParent();
        for (int i=0;i<rows.getChildCount();i++) {
            CandidateRow row=(CandidateRow)rows.getChildAt(i);
            if (row.isShown()) row.emphasize(clear ? null : (CandidateRow)active);
        }
    }

    private boolean show(View view) {
        Candidate c=view instanceof CandidateRow ? ((CandidateRow)view).selection() : analysis.choices().get(0);
        if (c==null || !board.legal(c.row*15+c.col)) return false;
        GamePosition line=board.continuation(c);
        if (line.total()==0) return false;
        active=view;
        highlight(false);
        analysis.metrics(c);
        status.setText(view.getContext().getString(R.string.hold_line,c.label,line.total()));
        board.glance(line);
        return true;
    }

    void finish(boolean deliverLatest) {
        touching=null;
        if (active==null) return;
        if (active.getParent()!=null) active.getParent().requestDisallowInterceptTouchEvent(false);
        highlight(true);
        active=null;
        analysis.metrics(null);
        status.setText(original);
        original=null;
        board.glance(null);
        if (deliverLatest) analysis.onSheetsClosed();
    }
}
