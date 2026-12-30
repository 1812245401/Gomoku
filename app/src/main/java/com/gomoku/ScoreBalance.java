package com.gomoku;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** The left segment is always Black, even when the numerical score is White's. */
public final class ScoreBalance extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float shown = -1, goal = -1;
    private ValueAnimator tween;
    private final float density;

    public ScoreBalance(Context c,AttributeSet attrs) {
        super(c,attrs);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void update(float black) {
        if (goal == black) return;
        goal = black;
        if (tween != null) tween.cancel();
        if (black < 0 || shown < 0 || Math.abs(black-shown)*getWidth() < 2 * density ||
                !UiTheme.motion(this)) {
            shown = black;
            invalidate();
            return;
        }
        if (tween == null) {
            tween = new ValueAnimator();
            tween.setDuration(155);
            tween.addUpdateListener(a -> {
                shown = (float)a.getAnimatedValue();
                invalidate();
            });
        }
        tween.setFloatValues(shown,black);
        tween.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (tween != null) tween.cancel();
        shown = goal;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float width = getWidth(), h = getHeight(), r = h*.5f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(shown < 0 ? getResources().getColor(R.color.track) : 0xfffafafb);
        c.drawRoundRect(0,0,width,h,r,r,paint);
        if (shown < 0) return;
        float split = width*shown;
        int save = c.save();
        c.clipRect(0,0,split,h);
        paint.setColor(0xff20222b);
        c.drawRoundRect(0,0,width,h,r,r,paint);
        c.restoreToCount(save);
        float border = Math.max(1,density*.55f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(border);
        paint.setColor(0x807d828f);
        c.drawRoundRect(border/2,border/2,width-border/2,h-border/2,r,r,paint);
        if (split > r && split < width-r) {
            paint.setColor(getResources().getColor(R.color.accent));
            paint.setStrokeWidth(2*density);
            c.drawLine(split,0,split,h,paint);
        }
    }
}
