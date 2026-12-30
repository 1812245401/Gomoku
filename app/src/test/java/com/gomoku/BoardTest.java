package com.gomoku;

import android.app.Activity;
import android.view.MotionEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BoardTest {
    @Test public void tapReviewAndBranch() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(R.layout.activity_main);
        BoardView board = activity.findViewById(R.id.boardView);
        board.layout(0, 0, 600, 600);
        tap(board, 300);
        assertEquals(1, board.getDisplayCount());
        assertFalse(board.isBlackTurn());
        board.prevMove();
        assertEquals(0, board.getDisplayCount());
        board.nextMove();
        assertEquals(-1, board.getCurrentIndex());
        board.passTurn();
        board.prevMove();
        tap(board, 300);
        assertEquals(2, board.getFullHistory().size());
        tap(board, 340);
        assertEquals(2, board.getDisplayCount());
        assertTrue(board.getMoveHistory().get(1)[0] >= 0);
        assertTrue(board.isBlackTurn());
    }

    @Test public void keyboardAndAccessibilityDoNotPlaceOnFocus() {
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        a.setContentView(R.layout.activity_main);
        BoardView b=a.findViewById(R.id.boardView);
        b.layout(0,0,600,600);
        key(b,android.view.KeyEvent.KEYCODE_MOVE_HOME);
        assertEquals(112,b.cursor());
        key(b,android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(0,b.getTotalCount());
        assertEquals(113,b.cursor());
        key(b,android.view.KeyEvent.KEYCODE_ENTER);
        assertEquals(1,b.getTotalCount());
        assertEquals("I8，黑子",b.describe(113));
        key(b,android.view.KeyEvent.KEYCODE_ESCAPE);
        assertTrue(b.performAccessibilityAction(R.id.goCenter,null));
        assertEquals(1,b.getTotalCount());
        assertTrue(b.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null));
        assertEquals("H8，白子",b.describe(112));
        b.setEnabled(false);
        b.performAccessibilityAction(R.id.goLeft,null);
        b.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null);
        assertEquals(2,b.getTotalCount());
    }

    private void key(BoardView b,int code) {
        b.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,code));
        b.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,code));
    }

    @Test public void sliderSlowsWhenFingerMovesUpAndCommitIsStable() {
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        a.setContentView(R.layout.activity_main);
        MoveSlider bar=a.findViewById(R.id.history);
        bar.setMax(200);
        bar.measure(android.view.View.MeasureSpec.makeMeasureSpec(600,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(96,android.view.View.MeasureSpec.EXACTLY));
        bar.layout(0,0,600,96);
        drag(bar,MotionEvent.ACTION_DOWN,300,48);
        drag(bar,MotionEvent.ACTION_MOVE,324,48);
        int mid=bar.getProgress();
        assertTrue(mid>100 && mid<114);
        drag(bar,MotionEvent.ACTION_MOVE,420,-130);
        assertTrue(bar.precise());
        int precise=bar.getProgress();
        assertTrue("mid="+mid+", fine="+precise+", max="+bar.getMax()+", width="+bar.getWidth(),precise>mid && precise-mid<18);
        drag(bar,MotionEvent.ACTION_UP,420,-130);
        assertEquals(precise,bar.getProgress());
        assertFalse(bar.precise());
    }

    private void drag(MoveSlider bar,int action,float x,float y) {
        MotionEvent event=MotionEvent.obtain(0,10,action,x,y,0);
        bar.onTouchEvent(event);
        event.recycle();
    }

    private void tap(BoardView board, int x) {
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(0, 5, action, x, 300, 0);
            board.dispatchTouchEvent(event);
            event.recycle();
        }
    }
}
