package com.gomoku;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

/** An explicit cursor is shared by D-pad, keyboard and screen-reader actions.
 * Focus or hover alone must never place a stone. */
final class BoardNavigator extends View.AccessibilityDelegate {
    private static final int[] ACTIONS={R.id.goLeft,R.id.goRight,R.id.goUp,R.id.goDown,R.id.goCenter};
    private static final String[] NAMES={"向左一格","向右一格","向上一格","向下一格","定位天元"};
    private static final int[] KEYS={KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_MOVE_HOME};
    private final BoardView board;
    private final AccessibilityManager speech;

    BoardNavigator(BoardView view) {
        board=view;
        speech=(AccessibilityManager)view.getContext().getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
        view.setAccessibilityDelegate(this);
        view.setOnKeyListener(this::key);
        view.setOnHoverListener(this::hover);
        view.setOnFocusChangeListener((v,focus) -> { if (!focus) board.cursor(-1); });
    }

    private boolean hover(View view,MotionEvent e) {
        if(!view.isEnabled() || speech==null || !speech.isTouchExplorationEnabled())return false;
        if(e.getActionMasked()==MotionEvent.ACTION_HOVER_MOVE || e.getActionMasked()==MotionEvent.ACTION_HOVER_ENTER) {
            int p=board.point(e.getX(),e.getY());
            if(p>=0 && p!=board.cursor()) focus(p);
        }
        return false;
    }

    private boolean key(View view,int code,KeyEvent e) {
        if(!view.isEnabled() || !e.hasNoModifiers())return false;
        boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        if(code==KeyEvent.KEYCODE_ESCAPE && board.cursor()>=0) {
            board.cursor(-1);
            return true;
        }
        if(code==KeyEvent.KEYCODE_DPAD_CENTER || code==KeyEvent.KEYCODE_ENTER || code==KeyEvent.KEYCODE_SPACE){
            if(down && e.getRepeatCount()==0)activate();
            return true;
        }
        for (int i=0;i<KEYS.length;i++) if(code==KEYS[i]) {
            if(down)move(i);
            return true;
        }
        return false;
    }

    private void focus(int point) {
        board.cursor(point);
        if (speech!=null && speech.isEnabled())board.announceForAccessibility(board.describe(point));
    }

    private void move(int index) {
        int p=board.cursor()<0 ? 112 : board.cursor();
        if(index==0 && p%15>0)p--;
        if(index==1 && p%15<14)p++;
        if(index==2 && p>=15)p-=15;
        if(index==3 && p<210)p+=15;
        if(index==4)p=112;
        focus(p);
    }

    private void activate() {
        int p=board.cursor();
        if(p<0) { focus(112); return; }
        board.performClick();
        if (!board.recall(p)) board.play(p%15,p/15);
        if (speech!=null && speech.isEnabled())board.announceForAccessibility(board.describe(p));
    }

    @Override public void onInitializeAccessibilityNodeInfo(View view,AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(view,node);
        if(!view.isEnabled())return;
        if(board.cursor()>=0)node.setContentDescription(board.describe(board.cursor()));
        for(int i=0;i<ACTIONS.length;i++)
            node.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACTIONS[i],NAMES[i]));
        int ply=board.recallPly(board.cursor());
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,
                ply>0 ? "回到第 "+ply+" 手" : board.cursor()<0 ? "定位天元" : "确认选点"));
    }

    @Override public boolean performAccessibilityAction(View host,int action,Bundle args) {
        if(host.isEnabled()) {
            if(action==AccessibilityNodeInfo.ACTION_CLICK) { activate();return true; }
            for(int i=0;i<ACTIONS.length;i++) if(action==ACTIONS[i]) { move(i);return true; }
        }
        return super.performAccessibilityAction(host,action,args);
    }
}
