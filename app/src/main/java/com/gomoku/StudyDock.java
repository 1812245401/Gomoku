package com.gomoku;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

/** One floating toolbar. The game never scrolls behind it, so no capture of
 * board pixels, hardware bitmap or running blur filter is needed here. */
public final class StudyDock extends LinearLayout {
    private final Paint body=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lens=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final ValueAnimator response=new ValueAnimator();
    private float x,y,power;
    private View finger;
    private int hitTop,hitBottom;

    public StudyDock(Context context,AttributeSet attrs) {
        super(context,attrs);
        d=getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v,Outline outline) {
                outline.setRoundRect(0,0,v.getWidth(),v.getHeight(),v.getHeight()/2f);
            }
        });
        setElevation(d*6);
        if (android.os.Build.VERSION.SDK_INT>=28) {
            setOutlineAmbientShadowColor(color(R.color.shadeEdge));
            setOutlineSpotShadowColor(color(R.color.glassShadow));
        }
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1,d));
        response.setInterpolator(new DecelerateInterpolator(1.65f));
        response.addUpdateListener(a -> {
            power=(float)a.getAnimatedValue();
            invalidate();
        });
    }

    @Override public boolean shouldDelayChildPressedState() { return false; }
    private int color(int id) { return getResources().getColor(id); }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (w==0 || h==0)return;
        Shader.TileMode clamp=Shader.TileMode.CLAMP;
        body.setShader(new LinearGradient(0,0,0,h,color(R.color.glassTop),color(R.color.glass),clamp));
        edge.setShader(new LinearGradient(w*.48f,0,w*.50f,h,
                new int[]{color(R.color.lightEdge),color(R.color.rim),color(R.color.shadeEdge)},
                new float[]{0,.46f,1},clamp));
        lens.setShader(new LinearGradient(0,-h*.37f,0,h*.37f,color(R.color.glassPress),color(R.color.glassHigh),clamp));
        int highlight=color(R.color.glassHigh);
        glint.setShader(new RadialGradient(0,0,27*d,highlight,highlight&0xffffff,clamp));
        invalidateOutline();
    }

    @Override protected void onDraw(Canvas c) {
        int w=getWidth(),h=getHeight();
        float r=h*.5f,t=edge.getStrokeWidth()*.5f;
        // In software previews the platform doesn't supply an elevation shadow.
        if (!c.isHardwareAccelerated()) body.setShadowLayer(d*9,0,d*3,color(R.color.glassShadow));
        c.drawRoundRect(t,t,w-t,h-t,r,r,body);
        if (!c.isHardwareAccelerated()) body.clearShadowLayer();
        c.drawRoundRect(t,t,w-t,h-t,r,r,edge);
        if (finger==null || power<=.001f) return;
        float center=(finger.getLeft()+finger.getRight())*.5f;
        float drift=Math.max(-5*d,Math.min(5*d,(x-center)*.15f));
        float half=Math.min(finger.getWidth()*.5f,36*d)*(.82f+.18f*power);
        float height=(r-7*d)*(.85f+.15f*power);
        int save=c.save();
        c.translate(center+drift,r+Math.max(-2*d,Math.min(2*d,(y-r)*.12f)));
        lens.setAlpha((int)(255*power));
        c.drawRoundRect(-half,-height,half,height,height,height,lens);
        glint.setAlpha((int)(185*power));
        c.translate(drift*1.2f,-height*.5f);
        c.scale(.83f,.53f);
        c.drawCircle(0,0,27*d,glint);
        c.restoreToCount(save);
    }

    private void transition(float to) {
        response.cancel();
        if (!UiTheme.motion(this)) {
            power=to;
            invalidate();
            return;
        }
        response.setFloatValues(power,to);
        response.setDuration(to>0 ? 95 : 210);
        response.start();
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        super.onLayout(changed,l,t,r,b);
        hitTop=0;
        hitBottom=getHeight();
        for (int i=0;i<getChildCount();i++) {
            View child=getChildAt(i);
            if (child.getVisibility()!=VISIBLE) continue;
            hitTop=Math.max(hitTop,child.getTop());
            hitBottom=Math.min(hitBottom,child.getBottom());
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int action=e.getActionMasked();
        x=e.getX(); y=e.getY();
        if (action==MotionEvent.ACTION_DOWN) {
            response.cancel();
            finger=null;
            power=0;
            for (int i=0;i<getChildCount();i++) {
                View child=getChildAt(i);
                if (child.getVisibility()==VISIBLE && child.isEnabled() && x>=child.getLeft()
                        && x<child.getRight() && child.getId()!=R.id.btnStartAnalyze && child.getId()!=R.id.runReview) {
                    finger=child;
                    transition(1);
                    break;
                }
            }
        } else if (finger!=null) {
            if (action==MotionEvent.ACTION_MOVE) postInvalidateOnAnimation();
            else if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL
                    || action==MotionEvent.ACTION_POINTER_DOWN) transition(0);
        }
        // Use the full height of the bar without enlarging the visible pills.
        // Preserve horizontal gaps and ordinary drag-out cancellation.
        if (e.getPointerCount()==1 && y>=0 && y<getHeight() && (y<hitTop || y>=hitBottom)) {
            float dy=(y<hitTop ? hitTop : hitBottom-1)-y;
            e.offsetLocation(0,dy);
            try { return super.dispatchTouchEvent(e); }
            finally { e.offsetLocation(0,-dy); }
        }
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onDetachedFromWindow() {
        response.cancel();
        power=0;
        finger=null;
        super.onDetachedFromWindow();
    }
}
