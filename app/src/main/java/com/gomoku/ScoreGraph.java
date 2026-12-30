package com.gomoku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Review cursor and graph share one coordinate system, even while the analysis is incomplete. */
public final class ScoreGraph extends View {
    interface Selection { void at(int index, boolean confirmed); }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path(), fill = new Path();
    private final float scale;
    private final int accent, muted, line, surface;
    private LinearGradient wash;
    private ReviewReport report;
    private int selected, committed, pathSize = -1;
    private Selection listener;
    private boolean touching;

    public ScoreGraph(Context context, AttributeSet attrs) {
        super(context,attrs);
        scale = getResources().getDisplayMetrics().density;
        accent = getResources().getColor(R.color.accent);
        muted = getResources().getColor(R.color.muted);
        line = getResources().getColor(R.color.line);
        surface = getResources().getColor(R.color.surface);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setFocusable(true);
        setClickable(true);
    }

    void bind(ReviewReport data,int cursor,Selection listener) {
        if (report != data) {
            touching = false;
            pathSize = -1;
        }
        report = data;
        this.listener = listener;
        committed = Math.max(0,Math.min(cursor,data == null ? 0 : data.size-1));
        if (!touching) selected = committed;
        setEnabled(data != null && data.size > 0);
        setContentDescription(isEnabled() ? "第 " + selected + " 手，黑方得分率 "
                + data.format(selected) + "，轻点曲线跳转" : "等待复盘数据");
        invalidate();
    }

    int current() { return selected; }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        pathSize = -1;
        wash = new LinearGradient(0,0,0,Math.max(1,h),(accent&0xFFFFFF)|0x37000000,
                accent&0xFFFFFF,Shader.TileMode.CLAMP);
    }

    private float left() { return 34*scale; }
    private float width() { return Math.max(1,getWidth()-left()-9*scale); }
    private float bottom() { return getHeight()-19*scale; }
    private float y(float score) { return bottom() - (bottom()-8*scale)*score; }
    private float x(int index) { return left()+width()*index/Math.max(1,report.total()-1); }

    @Override protected void onDraw(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(10.5f*scale);
        paint.setTextAlign(Paint.Align.RIGHT);
        for (int i = 0; i <= 2; i++) {
            float y = y(i*.5f);
            paint.setColor(muted);
            canvas.drawText((i*50)+"",left()-7*scale,y+3*scale,paint);
            paint.setColor(line);
            paint.setStrokeWidth(scale);
            canvas.drawLine(left(),y,left()+width(),y,paint);
        }
        if (report == null || report.size == 0) return;
        int end = report.size-1;
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(muted);
        canvas.drawText("开局",left(),getHeight()-2*scale,paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText((report.total()-1)+" 手",left()+width(),getHeight()-2*scale,paint);

        if (pathSize != report.size) {
            pathSize = report.size;
            curve.rewind();
            curve.moveTo(x(0),y(report.black[0]));
            for (int i = 1; i <= end; i++) curve.lineTo(x(i),y(report.black[i]));
            fill.set(curve);
            fill.lineTo(x(end),bottom());
            fill.lineTo(x(0),bottom());
            fill.close();
        }
        paint.setShader(wash);
        canvas.drawPath(fill,paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2*scale);
        paint.setColor(accent);
        canvas.drawPath(curve,paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < Math.min(3,report.swingCount()); i++) {
            int before = report.swing(i)-1;
            if (Math.abs(x(before)-x(selected)) < 12*scale) continue;
            float px=x(before),py=y(report.black[before]);
            paint.setColor(surface);
            canvas.drawCircle(px,py,4.2f*scale,paint);
            paint.setColor(accent);
            canvas.drawCircle(px,py,2.7f*scale,paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        int index = Math.min(end,selected);
        float cx = x(index), cy = y(report.black[index]);
        paint.setStrokeWidth(scale);
        paint.setAlpha(120);
        canvas.drawLine(cx,y(1),cx,bottom(),paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(surface);
        canvas.drawCircle(cx,cy,6*scale,paint);
        paint.setColor(accent);
        canvas.drawCircle(cx,cy,4.2f*scale,paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || report == null || report.size == 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touching = true;
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(false);
            touching = false;
            selected = committed;
            invalidate();
            listener.at(selected,false);
            return true;
        }
        if (!touching) return false;
        int i = Math.round((event.getX()-left())/width()*(report.total()-1));
        selected = Math.max(0,Math.min(i,report.size-1));
        invalidate();
        if (action == MotionEvent.ACTION_UP) {
            getParent().requestDisallowInterceptTouchEvent(false);
            touching = false;
            performClick();
        }
        else listener.at(selected,false);
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (isEnabled() && listener != null) listener.at(selected,true);
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!isEnabled() || report == null) return;
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                0,report.size-1,selected));
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle arguments) {
        if (isEnabled() && report != null && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            selected = Math.max(0,Math.min(report.size-1,selected + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1)));
            return performClick();
        }
        return super.performAccessibilityAction(action,arguments);
    }
}
