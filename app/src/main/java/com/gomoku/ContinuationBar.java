package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import java.util.Arrays;

/** Saved replies at this precise fork. A pass has no intersection to tap on the board. */
public final class ContinuationBar extends LinearLayout {
    private HorizontalScrollView scroll;
    private LinearLayout choices;
    private int[] points;
    private long revision;
    private int ply;
    private boolean available;

    public ContinuationBar(Context c,AttributeSet attrs) { super(c,attrs); }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        scroll=findViewById(R.id.replyScroll);
        choices=findViewById(R.id.replies);
    }

    void available(boolean show) {
        available=show;
        setVisibility(show && points!=null ? VISIBLE : GONE);
    }

    void bind(MainActivity owner,int[] moves,long revision,int ply) {
        if (this.revision==revision && this.ply==ply && Arrays.equals(points,moves)) return;
        this.revision=revision;
        this.ply=ply;
        boolean resize=(points==null)!=(moves==null);
        points=moves;
        available(available);
        if (resize) requestLayout();
        if (points==null) return;
        scroll.scrollTo(0,0);
        int gap=UiTheme.dp(owner,5);
        // Common forks reuse their buttons. Keep the wide variation list in the branch browser.
        int count=Math.min(8,points.length);
        for (int i=0;i<choices.getChildCount();i++) choices.getChildAt(i).setVisibility(GONE);
        for (int i=0;i<=count && i<points.length;i++) {
            Button button;
            if (i>=choices.getChildCount()) {
                button=new Button(owner,null,0,R.style.Control);
                button.setGravity(Gravity.CENTER);
                button.setMinWidth(UiTheme.dp(owner,54));
                button.setPadding(2*gap,0,2*gap,0);
                button.setBackgroundResource(R.drawable.bg_menu);
                LayoutParams lp=new LayoutParams(LayoutParams.WRAP_CONTENT,UiTheme.dp(owner,48));
                lp.setMarginEnd(gap);
                choices.addView(button,lp);
            } else button=(Button)choices.getChildAt(i);
            boolean all=i==count;
            int p=points[i];
            String name=all ? "全部变化" : p<0 ? "停一手" : Coordinates.label(p%15,p/15);
            button.setText(name);
            button.setSelected(i==0);
            button.setTextColor(getResources().getColor(i==0 ? R.color.accent : R.color.ink));
            button.setContentDescription((all ? "" : i==0 ? "本线下一手 " : "另一路 ") +name);
            button.setVisibility(VISIBLE);
            button.setOnClickListener(v->{
                if (all) owner.lines();
                else owner.follow(p,revision,ply);
            });
        }
    }
}
