package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.SeekBar;

/** Lift the finger above the track to reduce horizontal sensitivity on long lines. */
public final class MoveSlider extends SeekBar {
    private final float threshold;
    private float downY,previous,effective;
    private boolean fine,tracking;
    private int origin;
    private Runnable modeChanged;

    public MoveSlider(Context c,AttributeSet attrs) {
        super(c,attrs);
        threshold=40*getResources().getDisplayMetrics().density;
    }

    boolean precise() { return fine; }
    void onPrecisionChanged(Runnable callback) { modeChanged=callback; }

    void cancelTracking() {
        if (!tracking) return;
        long t=android.os.SystemClock.uptimeMillis();
        MotionEvent cancel=MotionEvent.obtain(t,t,MotionEvent.ACTION_CANCEL,0,0,0);
        try { onTouchEvent(cancel); } finally { cancel.recycle(); }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        if (!focused) cancelTracking();
        super.onWindowFocusChanged(focused);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action=e.getActionMasked();
        if (!isEnabled())return false;
        if (action==MotionEvent.ACTION_DOWN) {
            origin=getProgress();
            previous=effective=e.getX();
            downY=e.getY();
            fine=false;
            tracking=true;
            return super.onTouchEvent(e);
        }
        if (!tracking)return false;
        MotionEvent adjusted=MotionEvent.obtain(e);
        boolean changed=false;
        if (action==MotionEvent.ACTION_POINTER_DOWN) {
            action=MotionEvent.ACTION_CANCEL;
            adjusted.setAction(action);
        }
        if (action==MotionEvent.ACTION_MOVE || action==MotionEvent.ACTION_UP) {
            boolean next=downY-e.getY()>threshold*(fine?.75f:1f);
            changed=next!=fine;
            fine=next;
            effective=Math.max(0,Math.min(getWidth(),effective+(e.getX()-previous)*(fine?.20f:1f)));
            previous=e.getX();
            adjusted.setLocation(effective,e.getY());
        }
        // SeekBar calls onStopTrackingTouch for CANCEL too. Roll back
        // before notifying the owner so only a committed seek is persisted.
        if (action==MotionEvent.ACTION_CANCEL) setProgress(origin);
        boolean handled=super.onTouchEvent(adjusted);
        adjusted.recycle();
        if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            tracking=false;
            fine=false;
        } else if (changed) {
            if (fine) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            if (modeChanged!=null) modeChanged.run();
        }
        return handled;
    }
}
