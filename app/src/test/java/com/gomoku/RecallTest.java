package com.gomoku;

import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import com.gomoku.MainScreenTest.Screen;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w360dp-h720dp-port-xhdpi")
public class RecallTest {
    private static final String RECORD="(;SZ[15]AB[aa]AW[bb];B[hh]MN[61]C[第一手];W[];B[gh]MN[91](;W[gi];B[ii])(;W[ff]))";
    private static ActivityController<Screen> start() {
        ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        life.get().open(SgfIO.parseGame(RECORD));
        idle(72);
        return life;
    }

    static void idle(int millis) { shadowOf(Looper.getMainLooper()).idleFor(millis,TimeUnit.MILLISECONDS); }

    static void touch(View view,int action,float x,float y) {
        long now=SystemClock.uptimeMillis();
        MotionEvent e=MotionEvent.obtain(now,now,action,x,y,0);
        try { assertTrue(view.dispatchTouchEvent(e)); }
        finally { e.recycle(); }
    }

    static void point(BoardView b,int action,int col,int row) {
        float step=b.getWidth()*.856f/14f;
        float x=b.getWidth()*.072f+step*col,y=b.getWidth()*.072f+step*row;
        assertEquals(row*15+col,b.point(x,y));
        touch(b,action,x,y);
    }

    static void hold(BoardView b,int col,int row) {
        point(b,MotionEvent.ACTION_DOWN,col,row);
        idle(330);
        point(b,MotionEvent.ACTION_UP,col,row);
    }

    @Test public void firstAnchorSurvivesRotationAndUsesRealMovesIncludingPass() throws Exception {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            GameRecord original=s.snapshot("复核");
            assertEquals(5,b.getTotalCount());
            b.review(4);
            hold(b,6,7);
            assertEquals(3,b.getDisplayCount());
            hold(b,7,7);
            assertEquals(1,b.getDisplayCount());
            assertEquals("第一手",RecordManager.decode(s.snapshot("复核")).note(1));
            assertEquals("返回第 4 手",s.<TextView>findViewById(R.id.btnReturnPly).getText().toString());
            s=life.recreate().get();
            b=s.findViewById(R.id.boardView);
            assertEquals(1,b.getDisplayCount());
            View jump=s.findViewById(R.id.btnReturnPly);
            assertTrue(jump.isShown());
            jump.performClick();
            assertEquals(4,b.getDisplayCount());
            assertEquals(View.GONE,jump.getVisibility());
            assertEquals(original.movesData,s.snapshot("复核").movesData);
            assertEquals(original.extras,s.snapshot("复核").extras);
            assertEquals(5,b.getTotalCount());
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void stoneTapJitterAndInspectionNeverPlaceEvenOnDragAndSessionChange() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            hold(b,0,0); // setup
            hold(b,8,8); // current
            point(b,MotionEvent.ACTION_DOWN,7,7);
            point(b,MotionEvent.ACTION_UP,7,7);
            // Wobble across the edge of a stone without really dragging.
            float center=b.getWidth()*.5f,cell=b.getWidth()*.856f/14;
            touch(b,MotionEvent.ACTION_DOWN,center+cell*.38f,center);
            touch(b,MotionEvent.ACTION_MOVE,center+cell*.55f,center);
            touch(b,MotionEvent.ACTION_UP,center+cell*.55f,center);
            point(b,MotionEvent.ACTION_DOWN,7,7);
            idle(350);
            point(b,MotionEvent.ACTION_MOVE,8,6);
            point(b,MotionEvent.ACTION_UP,8,6);
            assertEquals(5,b.getDisplayCount());
            assertEquals(View.GONE,s.findViewById(R.id.btnReturnPly).getVisibility());
            point(b,MotionEvent.ACTION_DOWN,7,7);
            idle(350);
            point(b,MotionEvent.ACTION_CANCEL,7,7);
            assertEquals(5,b.getDisplayCount());
            point(b,MotionEvent.ACTION_DOWN,7,7);
            idle(340);
            point(b,MotionEvent.ACTION_MOVE,6,7);
            point(b,MotionEvent.ACTION_UP,6,7);
            assertEquals(3,b.getDisplayCount());
            assertTrue(b.play(2,3));
            assertEquals(View.GONE,s.findViewById(R.id.btnReturnPly).getVisibility());
            point(b,MotionEvent.ACTION_DOWN,2,3);
            idle(340);
            s.open(SgfIO.parseGame("(;B[oo])"));
            point(b,MotionEvent.ACTION_UP,2,3);
            assertEquals(1,b.getDisplayCount());
            point(b,MotionEvent.ACTION_DOWN,7,7);
            point(b,MotionEvent.ACTION_MOVE,6,7);
            point(b,MotionEvent.ACTION_UP,6,7);
            assertEquals(2,b.getDisplayCount());
        } finally { life.pause().stop().destroy(); }
    }

    @Test @Config(qualifiers="w1280dp-h800dp-land-xhdpi")
    public void accessibleRecallAndSelectionInAnotherVariationClearTheAnchor() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            assertTrue(b.performAccessibilityAction(R.id.goCenter,null));
            assertEquals(5,b.getDisplayCount());
            assertTrue(b.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null));
            assertEquals(1,b.getDisplayCount());
            assertTrue(s.findViewById(R.id.btnReturnPly).isShown());
            s.selectFromTree(0,4);
            assertEquals(4,b.getDisplayCount());
            assertEquals(5,b.getMoveHistory().get(5)[0]);
            assertEquals(View.GONE,s.findViewById(R.id.btnReturnPly).getVisibility());
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void cancelledScrubRestoresBookmarkAndActiveSearch() throws Exception {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            hold(b,6,7);
            s.findViewById(R.id.btnStartAnalyze).performClick();
            MoveSlider h=s.findViewById(R.id.history);
            idle(48);
            for (int action:new int[]{MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN}) {
                int before=s.requests;
                touch(h,MotionEvent.ACTION_DOWN,1,38);
                assertEquals(0,b.getDisplayCount());
                touch(h,MotionEvent.ACTION_MOVE,h.getWidth()-1,38);
                assertEquals(5,b.getDisplayCount());
                touch(h,action,h.getWidth()-1,38);
                assertFalse(s.seeking());
                assertEquals(3,h.getProgress());
                assertEquals(3,b.getDisplayCount());
                assertEquals(4,new RecordManager(s).readSession(false).getInt("currentIndex"));
                assertEquals(before+1,s.requests);
                assertFalse(s.turn);
                assertTrue(s.findViewById(R.id.btnReturnPly).isShown());
            }
        } finally { life.pause().stop().destroy(); }
    }

    private static String text(Screen s,int id) { return s.<TextView>findViewById(id).getText().toString(); }
    private static final String FIRST="info move J8 visits 17 rootVisits 21 nnEvals 15 winrate 0.62 order 0 pv J8 K8";
    private static final String OTHER="info move D9 visits 9 rootVisits 12 nnEvals 8 winrate 0.39 order 0 pv D9 C9";

    @Test public void revisitShowsTheLastPositionWhileWaitingButRejectsStaleFrames() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            s.findViewById(R.id.btnStartAnalyze).performClick();
            s.callback.onAnalysisOutput(s.requests,FIRST);
            assertEquals("I8",text(s,R.id.bestPoint));
            hold(b,6,7);
            assertEquals("—",text(s,R.id.bestPoint));
            idle(130);
            int prior=s.requests;
            s.callback.onAnalysisOutput(prior,OTHER);
            assertEquals("D9",text(s,R.id.bestPoint));
            s.findViewById(R.id.btnReturnPly).performClick();
            assertEquals(5,b.getDisplayCount());
            assertEquals("I8",text(s,R.id.bestPoint));
            assertEquals("21",text(s,R.id.visits));
            assertTrue(text(s,R.id.tvStatus).contains("上次结果"));
            s.callback.onAnalysisOutput(prior,OTHER);
            s.callback.onAnalysisOutput(-1,OTHER);
            assertEquals("I8",text(s,R.id.bestPoint));
            idle(130);
            assertEquals(prior+1,s.requests);
            s.callback.onAnalysisOutput(s.requests,OTHER);
            assertEquals("D9",text(s,R.id.bestPoint));
            assertFalse(text(s,R.id.tvStatus).contains("上次结果"));
            s.findViewById(R.id.btnRenju).performClick();
            assertEquals("—",text(s,R.id.bestPoint));
            s.findViewById(R.id.btnFreestyle).performClick();
            assertEquals("D9",text(s,R.id.bestPoint));
            s.open(SgfIO.parseGame(RECORD));
            assertEquals("—",text(s,R.id.bestPoint));
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void provenWinSurvivesRotationAndDoesNotRestartWorkAfterRevisit() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            s.open(SgfIO.parseGame("(;SZ[15]PL[B]AB[gh][hh][ih]AW[fh];B[jh];W[bb])"));
            s.findViewById(R.id.btnStartAnalyze).performClick();
            s.callback.onAnalysisOutput(s.requests,"info move L8 proof 1 winrate 1 order 0 pv L8");
            assertEquals("K8",text(s,R.id.bestPoint));
            assertEquals("收起分析",text(s,R.id.btnStartAnalyze));
            s=life.recreate().get();
            idle(130);
            assertEquals("K8",text(s,R.id.bestPoint));
            assertEquals(0,s.requests);
            BoardView b=s.findViewById(R.id.boardView);
            b.prevMove();
            idle(130);
            assertEquals(1,s.requests);
            b.nextMove();
            idle(130);
            assertEquals(1,s.requests);
            s.callback.onAnalysisOutput(1,OTHER);
            assertEquals("K8",text(s,R.id.bestPoint));
            assertEquals("收起分析",text(s,R.id.btnStartAnalyze));
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void twoPassesLookIdenticalButHaveAnIndependentCacheKey() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            s.findViewById(R.id.btnStartAnalyze).performClick();
            s.callback.onAnalysisOutput(s.requests,FIRST);
            b.passTurn();
            b.passTurn();
            assertEquals(7,b.getDisplayCount());
            assertEquals("—",text(s,R.id.bestPoint));
            b.review(5);
            assertEquals("I8",text(s,R.id.bestPoint));
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void holdThePhoneTrialPreviewsOnlyAndReleasesTheLatestFrame() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            s.findViewById(R.id.btnStartAnalyze).performClick();
            int epoch=s.requests;
            s.callback.onAnalysisOutput(epoch,FIRST);
            idle(100);
            String before=s.snapshot("复核").movesData;
            View line=s.findViewById(R.id.btnLine);
            touch(line,MotionEvent.ACTION_DOWN,18,18);
            idle(850);
            assertTrue(b.glancing());
            assertTrue(text(s,R.id.tvStatus).contains("I8 · 2 手"));
            s.callback.onAnalysisOutput(epoch,OTHER);
            assertEquals("I8",text(s,R.id.bestPoint));
            point(b,MotionEvent.ACTION_DOWN,4,4);
            point(b,MotionEvent.ACTION_UP,4,4);
            touch(line,MotionEvent.ACTION_UP,18,18);
            idle(90);
            assertFalse(b.glancing());
            assertEquals("D9",text(s,R.id.bestPoint));
            assertTrue(s.sheets.isEmpty());
            assertEquals(5,b.getDisplayCount());
            assertEquals(before,s.snapshot("复核").movesData);
            assertEquals(epoch,s.requests);
            touch(line,MotionEvent.ACTION_DOWN,18,18);
            idle(800);
            assertTrue(b.glancing());
            touch(line,MotionEvent.ACTION_CANCEL,18,18);
            assertFalse(b.glancing());
            assertEquals(5,b.getDisplayCount());
            line.performClick();
            assertFalse(s.sheets.isEmpty());
        } finally { life.pause().stop().destroy(); }
    }

    @Test @Config(qualifiers="w1280dp-h800dp-land-xhdpi")
    public void tabletHoldsTheChosenRowEvenWhenItsRankChanges() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            s.findViewById(R.id.btnStartAnalyze).performClick();
            s.callback.onAnalysisOutput(s.requests,FIRST+" "+OTHER.replace("order 0","order 1"));
            idle(100);
            android.view.ViewGroup rows=s.findViewById(R.id.choiceRows);
            CandidateRow row=(CandidateRow)rows.getChildAt(1);
            touch(row,MotionEvent.ACTION_DOWN,24,22);
            s.callback.onAnalysisOutput(s.requests,OTHER+" "+FIRST.replace("order 0","order 1"));
            idle(900);
            assertTrue(b.glancing());
            assertTrue(text(s,R.id.tvStatus).contains("D9"));
            s.callback.onAnalysisOutput(s.requests,FIRST);
            assertEquals(View.VISIBLE,row.getVisibility());
            touch(row,MotionEvent.ACTION_UP,24,22);
            idle(70);
            assertFalse(b.glancing());
            assertTrue(s.sheets.isEmpty());
            assertEquals("I8",text(s,R.id.bestPoint));
            assertEquals(View.GONE,row.getVisibility());
            View first=rows.getChildAt(0);
            touch(first,MotionEvent.ACTION_DOWN,32,24);
            idle(900);
            assertTrue(b.glancing());
            b.prevMove();
            touch(first,MotionEvent.ACTION_CANCEL,32,24);
            assertFalse(b.glancing());
            assertEquals("—",text(s,R.id.bestPoint));
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void previewStopsAtOccupiedOrWinningPointAndKeepsPassNumbers() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            GamePosition limit=b.continuation(Candidate.parse(FIRST+" pass H8 E4").get(0));
            assertEquals(3,limit.total());
            assertEquals(-1,limit.entries.get(limit.end()-1)[0]);
            assertEquals(0,limit.stone(2)[3]);
            assertEquals(61,b.getMoveHistory().get(2)[3]);
            s.open(SgfIO.parseGame("(;PL[B]AB[gh][hh][ih][jh])"));
            GamePosition win=b.continuation(Candidate.parse("info move L8 winrate 1 order 0 pv L8 A1 A2").get(0));
            assertEquals(1,win.total());
        } finally { life.pause().stop().destroy(); }
    }

    @Test public void leavingWhileScrubbingDoesNotPersistAProvisionalCursor() throws Exception {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            MoveSlider h=s.findViewById(R.id.history);
            assertFalse(s.<android.view.ViewGroup>findViewById(R.id.studyLayout).isMotionEventSplittingEnabled());
            assertFalse(s.<android.view.ViewGroup>findViewById(R.id.review).isMotionEventSplittingEnabled());
            b.review(4);
            touch(h,MotionEvent.ACTION_DOWN,1,36);
            assertEquals(0,b.getDisplayCount());
            h.onWindowFocusChanged(false);
            assertEquals(4,h.getProgress());
            assertEquals(4,b.getDisplayCount());
            assertFalse(s.seeking());
            h.onWindowFocusChanged(true);
            touch(h,MotionEvent.ACTION_DOWN,1,36);
            assertEquals(0,b.getDisplayCount());
            life.pause();
            assertFalse(s.seeking());
            assertEquals(4,b.getDisplayCount());
            assertEquals(5,new RecordManager(s).readSession(false).getInt("currentIndex"));
            life.resume();
        } finally { life.pause().stop().destroy(); }
    }

    @Test @Config(qualifiers="w1280dp-h800dp-land-xhdpi")
    public void slideBetweenTabletCandidatesShowsTheRightScoreWithoutCommitting() {
        ActivityController<Screen> life=start();
        try {
            Screen s=life.get();
            BoardView b=s.findViewById(R.id.boardView);
            s.findViewById(R.id.btnStartAnalyze).performClick();
            s.callback.onAnalysisOutput(s.requests,FIRST+" "+OTHER.replace("order 0","order 1"));
            idle(128);
            android.view.ViewGroup rows=s.findViewById(R.id.choiceRows);
            CandidateRow first=(CandidateRow)rows.getChildAt(0),second=(CandidateRow)rows.getChildAt(1);
            assertTrue(second.getHeight()>0);
            assertEquals("21",text(s,R.id.visits));
            touch(first,MotionEvent.ACTION_DOWN,28,24);
            idle(830);
            assertTrue(b.glancing());
            assertEquals("17",text(s,R.id.visits));
            touch(first,MotionEvent.ACTION_MOVE,28,first.getHeight()+25);
            assertTrue(second.isSelected());
            assertFalse(first.isSelected());
            assertEquals("D9",text(s,R.id.bestPoint));
            assertEquals("39.0%",text(s,R.id.score));
            assertEquals("9",text(s,R.id.visits));
            assertEquals("此点搜索",text(s,R.id.sampleLabel));
            touch(first,MotionEvent.ACTION_MOVE,28,24);
            assertTrue(first.isSelected());
            assertEquals("I8",text(s,R.id.bestPoint));
            touch(first,MotionEvent.ACTION_UP,28,24);
            idle(52);
            assertFalse(b.glancing());
            assertEquals("推荐",text(s,R.id.pointLabel));
            assertEquals("21",text(s,R.id.visits));
            assertEquals(5,b.getDisplayCount());
            assertTrue(s.sheets.isEmpty());
        } finally { life.pause().stop().destroy(); }
    }
}
