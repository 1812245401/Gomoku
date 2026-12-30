package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/**
 * Board, timeline and dock have stable coordinates while live scores appear.
 * In short windows the status row also opens the list of variations.
 */
public final class StudyLayout extends ViewGroup {
    private View top, tools, board, review, panel, metrics, rules, action, runReview;
    private PositionSummary summary;
    private ContinuationBar continuations;
    private View lastDetail;
    private MoveStrip moveStrip;
    private LinearLayout actions;
    private StudyInspector inspector;
    private View pass, line;
    private boolean tablet;
    private boolean wide, compact, analyzing;
    private int side, column, space, gap, panelHeight;
    private final float density;

    public StudyLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClipChildren(false);
        // A second finger on the board must cancel, never also play while
        // the first finger is scrubbing the timeline (and vice versa).
        setMotionEventSplittingEnabled(false);
        density = getResources().getDisplayMetrics().density;
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        top = findViewById(R.id.topBar);
        tools = findViewById(R.id.gameTools);
        board = findViewById(R.id.boardView);
        review = findViewById(R.id.review);
        panel = findViewById(R.id.panel);
        metrics = findViewById(R.id.metrics);
        moveStrip = findViewById(R.id.moveStrip);
        rules = findViewById(R.id.rules);
        action = findViewById(R.id.btnStartAnalyze);
        runReview = findViewById(R.id.runReview);
        actions = findViewById(R.id.actions);
        inspector = findViewById(R.id.inspector);
        summary = findViewById(R.id.positionSummary);
        continuations = findViewById(R.id.continuations);
        pass = findViewById(R.id.btnPass);
        line = findViewById(R.id.btnLine);
    }

    // No scrolling parent here. SeekBar should track the first press immediately.
    @Override public boolean shouldDelayChildPressedState() { return false; }

    static boolean tablet(int widthDp,int heightDp) {
        return widthDp >= 810 && heightDp >= 540 && widthDp > heightDp;
    }

    boolean isCompact() { return compact; }

    void trialAvailable(boolean available) {
        line.setEnabled(available);
        // Reserve the space on phones while waiting for the first result.
        line.setVisibility(tablet ? GONE : available ? VISIBLE : INVISIBLE);
    }

    void setAnalyzing(boolean value) {
        if (analyzing == value) return;
        analyzing = value;
        requestLayout();
    }

    private final android.graphics.Paint caption=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private String scrub;
    private float fraction;

    void previewPly(String text,float value) {
        scrub=text;
        fraction=value;
        invalidate();
    }

    @Override protected void dispatchDraw(android.graphics.Canvas c) {
        super.dispatchDraw(c);
        if (scrub==null)return;
        View slider=review.findViewById(R.id.history);
        float length=slider.getWidth()-slider.getPaddingLeft()-slider.getPaddingRight();
        float x=review.getLeft()+slider.getLeft()+slider.getPaddingLeft()+fraction*length;
        float y=review.getTop()-dp(19);
        caption.setTextSize(dp(14));
        float r=dp(17),half=caption.measureText(scrub)*.5f+dp(14);
        x=Math.max(review.getLeft()+half,Math.min(x,review.getRight()-half));
        caption.setColor(0xf51e222a);
        c.drawRoundRect(x-half,y-r,x+half,y+r,r,r,caption);
        caption.setColor(0xffffffff);
        caption.setTextAlign(android.graphics.Paint.Align.CENTER);
        c.drawText(scrub,x,y-(caption.ascent()+caption.descent())*.5f,caption);
    }

    private int dp(int value) { return Math.round(density * value); }
    private static int exact(int size) { return MeasureSpec.makeMeasureSpec(Math.max(1, size), MeasureSpec.EXACTLY); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        int w = width - getPaddingLeft() - getPaddingRight();
        int h = height - getPaddingTop() - getPaddingBottom();
        tablet = tablet(Math.round(w/density),Math.round(h/density));
        // In split-screen a short window can be narrower than a landscape phone.
        // Compare the square actually available in each arrangement before placing controls.
        int rail = Math.min(dp(432),Math.max(dp(278),Math.round(w*.44f)));
        int stacked = Math.min(dp(660),h-dp(264));
        int beside = Math.min(h-dp(12),w-rail-dp(30));
        wide = tablet || (w>=dp(464) && w>h && beside>stacked);
        trialAvailable(line.isEnabled());
        if ((inspector.getVisibility()==VISIBLE)!=tablet) {
            inspector.setVisibility(tablet ? VISIBLE : GONE);
            if (tablet) inspector.bind();
        }
        int margin=dp(w<dp(360) ? 10 : 15);
        int maxColumn=dp(h>=dp(1110) ? 720 : 660);
        column=wide ? rail : Math.min(w-2*margin,maxColumn);
        if (tablet) {
            int preferred=w-Math.min(h-dp(84),dp(880))-dp(68);
            column=Math.max(dp(338),Math.min(dp(488),preferred));
        }
        pass.setVisibility(column>=dp(402) ? VISIBLE : GONE);
        compact=wide ? h<dp(365) : h-column<dp(334);
        int topHeight=dp(compact ? 48 : 58);
        int dockHeight=dp(compact ? 64 : 70);
        boolean allowFork=!analyzing && !compact && !tablet;
        panelHeight=dp(compact || tablet && !analyzing ? 48 : 118);
        metrics.setVisibility(analyzing && !compact ? VISIBLE : GONE);
        summary.setAvailable(!tablet && !analyzing && !compact);
        continuations.available(allowFork && summary.getVisibility()!=VISIBLE);
        int fixed=topHeight+dp(96)+panelHeight+dockHeight;
        if (tablet) {
            gap=dp(10);
            space=dp(16);
            side=Math.min(h-2*space-dp(52),w-column-dp(68));
            int remaining=h-2*space-topHeight-dp(48)-panelHeight-dockHeight-3*gap;
            inspector.measure(exact(column),exact(remaining));
        } else if (wide) {
            side=Math.min(h-dp(12),w-column-dp(30));
            int room=Math.max(0,h-fixed);
            gap=Math.min(dp(24),room/6);
            space=(room-4*gap)/2;
        } else {
            side=Math.min(column,Math.max(1,h-fixed-dp(12)));
            int room=Math.max(0,h-fixed-side);
            // Give the glass bar breathing room above the system gesture inset.
            gap=Math.min(dp(30),room/6);
            space=Math.max(0,(room-5*gap)/2);
        }
        widthOf(rules,dp(column<dp(326) ? 134 : column<dp(374) ? 150 : 164));
        int dockWidth=Math.min(column,dp(560));
        moveStrip.available(allowFork && summary.getVisibility()!=VISIBLE && continuations.getVisibility()!=VISIBLE,
                dockWidth-panel.getPaddingLeft()-panel.getPaddingRight());
        widthOf(action,dp(dockWidth<dp(328) ? 108 : dockWidth<dp(370) ? 121 : dockWidth<dp(416) ? 137 : 156));
        heightOf(action,dockHeight-dp(16));
        widthOf(runReview,action.getLayoutParams().width);
        heightOf(runReview,action.getLayoutParams().height);
        top.measure(exact(column),exact(topHeight));
        tools.measure(exact(column),exact(dp(48)));
        review.measure(exact(tablet ? side : column),exact(dp(48)));
        board.measure(exact(side),exact(side));
        boolean details=metrics.getVisibility()==VISIBLE || summary.getVisibility()==VISIBLE
                || continuations.getVisibility()==VISIBLE || moveStrip.getVisibility()==VISIBLE;
        panel.measure(exact(dockWidth),exact(details ? panelHeight : dp(48)));
        actions.measure(exact(dockWidth),exact(dockHeight));
    }

    private static void widthOf(View v,int px) {
        if(v.getLayoutParams().width!=px) { v.getLayoutParams().width=px; v.forceLayout(); }
    }

    private static void heightOf(View v,int px) {
        if(v.getLayoutParams().height!=px) { v.getLayoutParams().height=px; v.forceLayout(); }
    }

    private static int place(View view,int x,int y) {
        int bottom=y+view.getMeasuredHeight();
        view.layout(x,y,x+view.getMeasuredWidth(),bottom);
        return bottom;
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        int w=getWidth()-getPaddingLeft()-getPaddingRight();
        int h=getHeight()-getPaddingTop()-getPaddingBottom();
        int x=getPaddingLeft()+(w-column)/2;
        int y=getPaddingTop()+space;
        if (wide) {
            int separation=dp(tablet ? 24 : 14);
            int left=getPaddingLeft()+(w-side-column-separation)/2;
            int boardY=getPaddingTop()+(h-side-(tablet ? dp(52) : 0))/2;
            int boardBottom=place(board,left,boardY);
            if (tablet) place(review,left,boardBottom+dp(4));
            x=left+side+separation;
        }
        y=place(top,x,y)+(tablet?0:gap/2);
        y=place(tools,x,y);
        if (tablet) {
            y=place(inspector,x,y+gap)+gap;
        } else {
            if (!wide) y=place(board,x+(column-side)/2,y+gap)+gap;
            else y+=gap;
            if (!wide && review.findViewById(R.id.openingTools).getVisibility()==VISIBLE)
                y+=(panelHeight-panel.getMeasuredHeight())/2;
            y=place(review,x,y)+(wide ? gap/2 : gap/3);
        }
        int middle=x+(column-panel.getMeasuredWidth())/2;
        int dockY=getPaddingTop()+h-space-actions.getMeasuredHeight()-(wide?0:gap/2);
        int panelY=Math.max(y,dockY-panel.getMeasuredHeight()-(tablet ? gap : dp(6)));
        int bottom=place(panel,middle,panelY);
        View detail=metrics.getVisibility()==VISIBLE ? metrics : summary.getVisibility()==VISIBLE ? summary :
                continuations.getVisibility()==VISIBLE ? continuations : moveStrip.getVisibility()==VISIBLE ? moveStrip : null;
        if (detail!=null && lastDetail!=detail) {
            if (changed || scrub!=null) {
                detail.animate().cancel();
                detail.setTranslationY(0);
                detail.setAlpha(1);
            } else UiTheme.reveal(detail);
        }
        lastDetail=detail;
        place(actions,middle,Math.max(bottom,dockY));
    }
}
