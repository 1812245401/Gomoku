package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/** A single window of the tablet ledger, in existing space on tall phones. */
public final class MoveStrip extends LinearLayout {
    private BoardView board;
    private SgfIO.Game game;
    private long revision=-1;
    private int first=-1, cursor=-1, capacity;

    public MoveStrip(Context context,AttributeSet attrs) { super(context,attrs); }

    void bind(SgfIO.Game game,BoardView board) {
        this.board=board;
        this.game=game;
        if (getVisibility()==VISIBLE) populate();
    }

    void available(boolean show,int width) {
        boolean visible=show && board!=null && board.getTotalCount()>1;
        setVisibility(visible ? VISIBLE : GONE);
        if (!visible) return;
        int slots=Math.min(6,Math.max(1,width/UiTheme.dp(getContext(),76)));
        if (capacity!=slots) {
            capacity=slots;
            first=-1;
        }
        populate();
    }

    private void populate() {
        int total=board.getTotalCount(), current=board.getDisplayCount();
        if (capacity==0 || total==0) return;
        if (revision==board.revision() && current==cursor && first>=0) return;
        // Keep every visible target stationary when tapping among neighbors.
        // A wider window may reveal views last used for another game.
        boolean changed=first<0 || revision!=board.revision();
        if (changed || current==0 || current<=first || current>first+capacity) {
            first=Math.max(0,Math.min(total-capacity,current-1-capacity/2));
        }
        revision=board.revision();
        cursor=current;
        int count=Math.min(capacity,total-first);
        int width=UiTheme.dp(getContext(),76);
        for (int i=0;i<count;i++) {
            MoveCell cell=(MoveCell)getChildAt(i);
            if (cell==null) {
                cell=new MoveCell(getContext());
                cell.setFocusable(true);
                cell.setOnClickListener(v -> {
                    if (!isShown() || revision!=board.revision()) return;
                    board.review(((MoveCell)v).ply());
                });
                addView(cell,new LayoutParams(width,UiTheme.dp(getContext(),48)));
            }
            int index=first+i;
            cell.setVisibility(VISIBLE);
            cell.bind(game.moves.get(game.setup+index),index,cursor==index+1);
        }
        for (int i=count;i<getChildCount();i++) getChildAt(i).setVisibility(GONE);
    }
}
