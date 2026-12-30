package com.gomoku;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

/** Shared selection indicator. Changes in measured width snap instead of sliding. */
public final class StudySegment extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int surface,rim;
    private float left, width;
    private View selected;
    private ValueAnimator animator;
    private final Runnable sync=() -> syncSelection(false);

    public StudySegment(Context context,AttributeSet attrs) {
        super(context,attrs);
        setWillNotDraw(false);
        density=getResources().getDisplayMetrics().density;
        surface=getResources().getColor(R.color.surface);
        rim=getResources().getColor(R.color.rim);
    }

    @Override public void childDrawableStateChanged(View child) {
        super.childDrawableStateChanged(child);
        if (child.isSelected()==(child==selected))return;
        removeCallbacks(sync);
        postOnAnimation(sync);
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        super.onLayout(changed,l,t,r,b);
        syncSelection(changed);
    }

    private void syncSelection(boolean resized) {
        for(int i=0;i<getChildCount();i++) {
            View child=getChildAt(i);
            if (!child.isSelected() || child.getWidth()==0)continue;
            if (child==selected && !resized)return;
            if (animator!=null)animator.cancel();
            float inset=getId()==R.id.rules ? 3*density:0;
            float target=child.getLeft()+(i==0?inset:0);
            width=child.getWidth()-inset;
            if (resized || selected==null || !UiTheme.motion(this)) {
                left=target;
                invalidate();
            } else {
                if (animator==null) {
                    animator=new ValueAnimator();
                    animator.setInterpolator(new DecelerateInterpolator(1.45f));
                    animator.setDuration(195);
                    animator.addUpdateListener(a -> {
                        left=(float)a.getAnimatedValue();
                        invalidate();
                    });
                }
                animator.setFloatValues(left,target);
                animator.start();
            }
            selected=child;
            return;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (selected==null)return;
        boolean rule=getId()==R.id.rules || getId()==R.id.reviewDepth;
        float radius=(rule?18:14)*density, top=rule?7*density:getPaddingTop();
        float bottom=rule?getHeight()-7*density:getHeight()-getPaddingBottom();
        paint.setColor(rim);
        canvas.drawRoundRect(left-.5f*density,top,left+width+.5f*density,bottom+1.25f*density,radius,radius,paint);
        paint.setColor(surface);
        canvas.drawRoundRect(left,top,left+width,bottom,radius,radius,paint);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(sync);
        if(animator!=null)animator.end();
        super.onDetachedFromWindow();
    }
}
