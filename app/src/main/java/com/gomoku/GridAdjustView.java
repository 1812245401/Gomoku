package com.gomoku;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.View;

/** Fit a regular square to a board. Drag its center or resize from opposite corners.
 * The off-finger loupe shows the original pixels and the exact target intersection. */
public final class GridAdjustView extends View {
    private final RectF image = new RectF(), frame = new RectF(), original = new RectF();
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path lens = new Path();
    private final float dp;
    private Bitmap bitmap;
    private float[] hint;
    private float x0,y0;
    private static final int MOVE=4, RECENTER=5;
    private static final int[] ACTIONS={R.id.goLeft,R.id.goRight,R.id.goUp,R.id.goDown,R.id.growGrid,R.id.shrinkGrid};
    private static final int[] LABELS={R.string.adjust_left,R.string.adjust_right,R.string.adjust_up,
            R.string.adjust_down,R.string.adjust_larger,R.string.adjust_smaller};
    private static final int[] KEYS={KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_PLUS,KeyEvent.KEYCODE_MINUS};
    private int handle = -1;

    public GridAdjustView(Context context,AttributeSet attrs) {
        super(context,attrs);
        dp=getResources().getDisplayMetrics().density;
        setContentDescription(context.getString(R.string.adjust_description));
        setClickable(true);
        setFocusable(true);
    }

    void bind(Bitmap source,float[] box) {
        bitmap=source;
        hint=box;
        align();
        invalidate();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (oldW>0 && !frame.isEmpty()) hint=selection();
        handle=-1;
        align();
    }

    private void align(){
        if (bitmap==null || getWidth()<1 || getHeight()<1)return;
        float w=getWidth(),h=getHeight();
        float scale=Math.min(w/bitmap.getWidth(),h/bitmap.getHeight());
        image.set(0,0,bitmap.getWidth()*scale,bitmap.getHeight()*scale);
        image.offset((w-image.width())/2,(h-image.height())/2);
        if (hint==null) {
            float r=Math.min(image.width(),image.height())*.42f;
            frame.set(.5f*w-r,.5f*h-r,.5f*w+r,.5f*h+r);
        } else {
            float x=image.left+hint[0]*image.width(),y=image.top+hint[1]*image.height();
            frame.set(x,y,x+hint[2]*image.width(),y+hint[3]*image.height());
        }
    }

    float[] selection() {
        if (image.isEmpty() || frame.isEmpty())return hint;
        return new float[]{(frame.left-image.left)/image.width(),(frame.top-image.top)/image.height(),
                frame.width()/image.width(),frame.height()/image.height()};
    }

    private float cornerX(int i) {return (i&1)==0 ? frame.left : frame.right;}
    private float cornerY(int i) {return (i&2)==0 ? frame.top : frame.bottom;}

    @Override protected void onDraw(Canvas c) {
        if(bitmap==null || image.isEmpty())return;
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(Color.WHITE);
        c.drawBitmap(bitmap,null,image,pen);
        pen.setColor(0x99000000);
        c.drawRect(image.left,image.top,image.right,frame.top,pen);
        c.drawRect(image.left,frame.bottom,image.right,image.bottom,pen);
        c.drawRect(image.left,frame.top,frame.left,frame.bottom,pen);
        c.drawRect(frame.right,frame.top,image.right,frame.bottom,pen);
        pen.setColor(0x992977fc);
        pen.setStrokeWidth(Math.max(1,dp*.7f));
        for(int i=1;i<14;i++) {
            float x=frame.left+frame.width()*i/14, y=frame.top+frame.height()*i/14;
            c.drawLine(x,frame.top,x,frame.bottom,pen);
            c.drawLine(frame.left,y,frame.right,y,pen);
        }
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(dp*2);
        pen.setColor(0xff49bf9c);
        c.drawRect(frame,pen);
        pen.setStyle(Paint.Style.FILL);
        for(int i=0;i<4;i++) {
            float x=cornerX(i), y=cornerY(i);
            pen.setColor(Color.WHITE);
            c.drawCircle(x,y,dp*8,pen);
            pen.setColor(BoardView.HINT_COLOR);
            c.drawCircle(x,y,dp*5,pen);
        }
        if (handle<0 || handle>3)return;
        float r=Math.min(51*dp,Math.min(getHeight(),getWidth())*.22f);
        float cx=cornerX(handle), cy=cornerY(handle);
        float x=cx<getWidth()/2f ? getWidth()-r-dp*4 : r+dp*4, y=r+dp*4;
        lens.rewind();
        lens.addCircle(x,y,r,Path.Direction.CW);
        c.save();
        c.clipPath(lens);
        c.drawColor(0xff27292e);
        c.translate(x,y);
        c.scale(3.2f,3.2f);
        c.translate(-cx,-cy);
        pen.setColor(Color.WHITE);
        c.drawBitmap(bitmap,null,image,pen);
        c.restore();
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(dp*2);
        c.drawCircle(x,y,r,pen);
        pen.setColor(BoardView.HINT_COLOR);
        c.drawLine(x-r,y,x+r,y,pen);
        c.drawLine(x,y-r,x,y+r,pen);
    }

    private void move(float dx,float dy) {
        frame.offset(Math.max(image.left-frame.left,Math.min(image.right-frame.right,dx)),
                Math.max(image.top-frame.top,Math.min(image.bottom-frame.bottom,dy)));
    }

    @Override public boolean performClick() {
        if (image.isEmpty()) return false;
        super.performClick();
        float x=handle==RECENTER ? x0 : image.centerX(), y=handle==RECENTER ? y0 : image.centerY();
        move(x-frame.centerX(),y-frame.centerY());
        invalidate();
        return true;
    }

    // Nudge by a decoded source pixel, independent of the window scale.
    private boolean nudge(int i) {
        if (bitmap==null || image.isEmpty())return false;
        float step=image.width()/bitmap.getWidth();
        if (i<4) move(i==0?-step:i==1?step:0,i==2?-step:i==3?step:0);
        else {
            float side=Math.min(image.width(),image.height());
            float change=i==4 ? Math.min(2*step,side-Math.max(frame.width(),frame.height()))
                    : -Math.min(2*step,Math.max(0,Math.min(frame.width(),frame.height())-.23f*side));
            frame.inset(-.5f*change,-.5f*change);
            move(0,0);
        }
        invalidate();
        return true;
    }

    @Override public boolean onKeyDown(int key,KeyEvent event) {
        if (key==KeyEvent.KEYCODE_EQUALS || key==KeyEvent.KEYCODE_NUMPAD_ADD) key=KeyEvent.KEYCODE_PLUS;
        if (key==KeyEvent.KEYCODE_NUMPAD_SUBTRACT) key=KeyEvent.KEYCODE_MINUS;
        for (int i=0;i<KEYS.length;i++) if (KEYS[i]==key) return nudge(i);
        return super.onKeyDown(key,event);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        for (int i=0;i<ACTIONS.length;i++)
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACTIONS[i],getContext().getString(LABELS[i])));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,
                getContext().getString(R.string.center_frame)));
    }

    @Override public boolean performAccessibilityAction(int action,Bundle args) {
        for (int i=0;i<ACTIONS.length;i++) if (action==ACTIONS[i])return nudge(i);
        return super.performAccessibilityAction(action,args);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (bitmap==null)return false;
        float x=e.getX(),y=e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0=x; y0=y;
                original.set(frame);
                handle=frame.contains(x,y) ? MOVE : image.contains(x,y) ? RECENTER : -1;
                double distance=32*dp;
                for(int i=0;i<4;i++) {
                    double d=Math.hypot(cornerX(i)-x,cornerY(i)-y);
                    if (d<distance) { handle=i;distance=d; }
                }
                if(handle<0)return false;
                break;
            case MotionEvent.ACTION_MOVE:
                if(handle<0)return true;
                if(handle==RECENTER) {
                    if (Math.hypot(x-x0,y-y0)>10*dp)handle=-1;
                } else if(handle==MOVE){
                    frame.set(original);
                    move(x-x0,y-y0);
                } else {
                    boolean left=(handle&1)==0,top=(handle&2)==0;
                    float px=left?original.right:original.left, py=top?original.bottom:original.top;
                    float max=Math.min(left?px-image.left:image.right-px,top?py-image.top:image.bottom-py);
                    float length=original.width()+.5f*((left?x0-x:x-x0)+(top?y0-y:y-y0));
                    length=Math.min(max,Math.max(Math.min(image.width(),image.height())*.23f,length));
                    frame.set(left?px-length:px,top?py-length:py,left?px:px+length,top?py:py+length);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                frame.set(original);
                handle=-1;
                break;
            case MotionEvent.ACTION_UP:
                if(handle==RECENTER && Math.hypot(x-x0,y-y0)<=10*dp)performClick();
                handle=-1;
                break;
        }
        postInvalidateOnAnimation();
        return true;
    }
}
