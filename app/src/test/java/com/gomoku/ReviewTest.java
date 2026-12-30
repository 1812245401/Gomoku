package com.gomoku;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.view.accessibility.AccessibilityNodeInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w1164dp-h730dp-land-mdpi")
public class ReviewTest {
    private final static String GAME = "(;SZ[15];B[hh]C[开局];W[gg];B[ii])";
    private static String frame(String point, float value) {
        return "info move " + point + " visits 8 winrate " + value + " order 0 pv " + point;
    }
    private MainScreenTest.Screen tablet() {
        MainScreenTest.Screen a = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        a.open(SgfIO.parseGame(GAME));
        View root = a.findViewById(R.id.studyLayout);
        root.measure(View.MeasureSpec.makeMeasureSpec(1164,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(730,View.MeasureSpec.EXACTLY));
        root.layout(0,0,1164,730);
        return a;
    }
    private static String label(View a,int id) {
        return ((TextView)a.findViewById(id)).getText().toString();
    }
    private static void advance(MainScreenTest.Screen a,String p,float value) {
        a.callback.onAnalysisOutput(a.requests,frame(p,value));
    }

    @Test public void savedDefenseReplaysTheActualEndAndRejectsAForgedResponse() throws Exception {
        SgfIO.Game game=SgfIO.parseGame("(;SZ[15]RU[freestyle]PL[B]AW[gh][hh][ih][jh];B[kh];W[fh])");
        ReviewReport r=new ReviewReport(game.moves,4,true,false,8);
        assertTrue(r.needsSearch());
        r.append(ForcingMoves.find(r.game,false,null).example(7*15+10));
        assertTrue(r.needsSearch());
        r.append(ForcingMoves.find(r.game,false,null).example(7*15+5));
        assertFalse(r.needsSearch());
        ReviewReport read=ReviewReport.restore(game.moves,4,true,false,r.encode(),3);
        assertNotNull(read);
        assertTrue(read.complete());
        assertEquals("0.0%",read.format(0));
        assertEquals("0.0%",read.format(1));
        assertEquals("K8  F8",read.suggestion(0).sequence());
        assertTrue(read.suggestion(0).refuted());
        assertEquals("对方在 F8 成五",read.suggestion(0).refutation());
        assertEquals("F8",read.suggestion(1).sequence());
        assertEquals(1,read.suggestion(1).proof);
        assertNull(read.suggestion(2));
        assertEquals(0,read.swingCount());
        org.json.JSONObject fake=new org.json.JSONObject(r.encode());
        fake.getJSONArray("lines").put(0,String.valueOf((char)257));
        assertNull(ReviewReport.restore(game.moves,4,true,false,fake.toString(),3));
    }

    @Test public void threatRowsNeverShowStaleMetricsOrMislabelACounterexample() {
        MainScreenTest.Screen a=tablet();
        CandidateRow row=(CandidateRow)a.getLayoutInflater().inflate(R.layout.candidate_row,null);
        Candidate move=Candidate.parse(frame("L8",0f)).get(0);
        row.bind(move,true);
        assertEquals("<0.1%",label(row,R.id.estimate));
        assertEquals(View.VISIBLE,row.findViewById(R.id.samples).getVisibility());
        row.bind(Candidate.refuted(115,110,0),true);
        assertEquals("对方在 F8 成五",label(row,R.id.estimate));
        assertEquals(View.GONE,row.findViewById(R.id.samples).getVisibility());
        AccessibilityNodeInfo info=AccessibilityNodeInfo.obtain();
        row.onInitializeAccessibilityNodeInfo(info);
        assertTrue(info.getContentDescription().toString().startsWith("试防 K8"));
        row.bind(Candidate.immediate(115,0),true);
        assertEquals("落子成五",label(row,R.id.estimate));
        row.bind(move,false);
        assertEquals("<0.1%",label(row,R.id.estimate));
        assertEquals(View.VISIBLE,row.findViewById(R.id.samples).getVisibility());
        assertEquals("8 次",label(row,R.id.samples));
    }

    @Test public void twoWhiteWinsHaveTwoPlayableRefutationsWithoutStartingSearch() {
        MainScreenTest.Screen a=tablet();
        a.open(SgfIO.parseGame("(;SZ[15]RU[freestyle]PL[B]AW[gh][hh][ih][jh])"));
        a.findViewById(R.id.btnStartAnalyze).performClick();
        View root=a.findViewById(R.id.studyLayout);
        assertEquals(0,a.requests);
        assertEquals("白方有 2 处胜点，无法兼防",label(root,R.id.tvStatus));
        assertEquals("试防",label(root,R.id.pointLabel));
        assertEquals("0.0%",label(root,R.id.score));
        assertEquals("2 手",label(root,R.id.visits));
        ViewGroup choices=a.findViewById(R.id.choiceRows);
        assertEquals(2,choices.getChildCount());
        assertEquals("F8",label(choices.getChildAt(0),R.id.coordinate));
        assertEquals("K8",label(choices.getChildAt(1),R.id.coordinate));
        choices.getChildAt(1).performClick();
        Dialog dialog=ShadowDialog.getLatestDialog();
        BoardView trial=dialog.findViewById(R.id.trial);
        assertEquals(BoardResult.WHITE,trial.outcome().code);
        assertEquals("K8",Coordinates.label(trial.getMoveHistory().get(4)[0],7));
        assertEquals("F8",Coordinates.label(trial.getMoveHistory().get(5)[0],7));
        dialog.dismiss();
        BoardView source=a.findViewById(R.id.boardView);
        assertEquals(0,source.getTotalCount());
        assertTrue(source.play(5,7));
        assertEquals("100.0%",label(root,R.id.score));
        assertEquals("K8",label(root,R.id.bestPoint));
        assertEquals(0,a.requests);
    }

    @Test public void uniqueDefenseIsNamedAndStillUsesTheRealEstimate() {
        MainScreenTest.Screen a=tablet();
        a.open(SgfIO.parseGame("(;SZ[15]RU[freestyle]PL[W]AW[fh]AB[gh][hh][ih][jh])"));
        a.findViewById(R.id.btnStartAnalyze).performClick();
        View root=a.findViewById(R.id.studyLayout);
        assertEquals(1,a.requests);
        assertEquals("必防",label(root,R.id.pointLabel));
        assertEquals("K8",label(root,R.id.bestPoint));
        assertEquals("—",label(root,R.id.score));
        advance(a,"L8",.36f); // GTP skips I.
        assertEquals("必防",label(root,R.id.pointLabel));
        assertEquals("36.0%",label(root,R.id.score));
        assertEquals("8",label(root,R.id.visits));
        BoardView b=a.findViewById(R.id.boardView);
        assertTrue(b.play(10,7));
        assertEquals("推荐",label(root,R.id.pointLabel));
    }

    @Test public void bothImmediateEndsAreShownBeforeSearchAndAreIndividuallyPlayable() {
        MainScreenTest.Screen a=tablet();
        a.open(SgfIO.parseGame("(;SZ[15]PL[B]AB[gh][hh][ih][jh])"));
        BoardView b=a.findViewById(R.id.boardView);
        assertTrue(a.findViewById(R.id.btnStartAnalyze).performClick());
        assertEquals(0,a.requests);
        View root=a.findViewById(R.id.studyLayout);
        assertEquals("2 处可直接成五",label(root,R.id.tvStatus));
        assertEquals("100.0%",label(root,R.id.score));
        assertEquals("1 手",label(root,R.id.visits));
        ViewGroup choices=a.findViewById(R.id.choiceRows);
        assertEquals(2,choices.getChildCount());
        assertEquals("F8",label(choices.getChildAt(0),R.id.coordinate));
        assertEquals("K8",label(choices.getChildAt(1),R.id.coordinate));
        for (Candidate c:b.tactics().lines) {
            assertEquals(1,c.proof);
            assertEquals(0,c.visits);
            assertTrue(b.completes(c.row*15+c.col));
        }
        a.findViewById(R.id.chooseWhite).performClick();
        assertEquals(0,a.requests);
        assertEquals(2,b.tactics().threats);
        assertEquals("0.0%",label(root,R.id.score));
        a.findViewById(R.id.chooseBlack).performClick();
        a.callback.onAnalysisOutput(a.requests,frame("D7",.7f));
        assertEquals("F8",label(root,R.id.bestPoint));
        assertEquals(0,a.requests);
        assertTrue(b.play(10,7));
        assertEquals(BoardResult.BLACK,b.outcome().code);
        assertTrue(b.tactics().lines.isEmpty());
        assertEquals("回看分析",label(root,R.id.btnStartAnalyze));
    }

    @Test public void directWinReviewCanPauseAtAPassAndPrefersEquivalentPlayedEnd() {
        MainScreenTest.Screen a=tablet();
        a.open(SgfIO.parseGame("(;SZ[15]PL[B]AB[gh][hh][ih][jh];B[];W[];B[kh])"));
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.deepReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        View root=a.findViewById(R.id.studyLayout);
        assertEquals("暂停复盘",label(root,R.id.btnStartAnalyze));
        a.findViewById(R.id.btnStartAnalyze).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(0,a.requests);
        assertEquals("继续复盘",label(root,R.id.runReview));
        assertTrue(a.findViewById(R.id.runReview).isShown());
        a.findViewById(R.id.runReview).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(0,a.requests);
        assertEquals("重新复盘",label(root,R.id.runReview));
        BoardView b=a.findViewById(R.id.boardView);
        b.review(2);
        assertTrue(label(root,R.id.compare).contains("K8"));
        assertTrue(label(root,R.id.compare).contains("符合建议"));
        assertFalse(label(root,R.id.compare).contains("F8"));
        assertTrue(label(root,R.id.reviewTitle).contains("100.0%"));
        b.review(1);
        assertTrue(label(root,R.id.compare).contains("试防"));
        assertTrue(label(root,R.id.reviewTitle).contains("100.0%"));
        b.review(0);
        assertTrue(label(root,R.id.compare).contains("F8"));
        assertEquals(0,a.requests);
    }

    @Test public void occupiedRecommendationDoesNotPolluteSavedReviewAndCanResume() {
        MainScreenTest.Screen a=tablet();
        View inspector=a.findViewById(R.id.inspector);
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.60f);
        assertEquals(2,a.requests);
        advance(a,"H8",.73f); // black already played here
        assertEquals(2,a.requests);
        assertEquals("继续复盘",label(a.findViewById(R.id.actions),R.id.runReview));
        a.findViewById(R.id.runReview).performClick();
        assertEquals(3,a.requests);
        assertFalse(a.turn);
        advance(a,"G9",.70f);
        advance(a,"J7",.65f);
        advance(a,"G7",.25f);
        assertEquals(5,a.requests);
        assertEquals("重新复盘",label(a.findViewById(R.id.actions),R.id.runReview));
    }

    @Test public void curveKeepsOnePerspectiveAndDoesNotRestartOnScrub() {
        MainScreenTest.Screen a = tablet();
        View inspector = a.findViewById(R.id.inspector);
        BoardView b = a.findViewById(R.id.boardView);
        assertEquals(View.VISIBLE,inspector.getVisibility());
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        assertEquals(8,a.budget);
        assertEquals(1,a.requests);
        advance(a,"H8",.60f);
        assertFalse(a.turn);
        assertEquals(2,a.requests);
        b.review(1);
        b.review(2);
        assertEquals(2,a.requests);
        a.callback.onAnalysisOutput(1,frame("F9",.99f));
        assertEquals(2,a.requests);
        advance(a,"G9",.70f);
        assertTrue(a.turn);
        advance(a,"J7",.65f);
        advance(a,"G7",.25f);
        assertEquals(4,a.requests);
        assertTrue(label(inspector,R.id.reviewTitle).contains("65.0%"));
        assertTrue(label(inspector,R.id.critical).contains("白方下降 35.0"));
        inspector.findViewById(R.id.critical).performClick();
        assertEquals(1,b.getDisplayCount());
        assertTrue(label(inspector,R.id.reviewTitle).contains("30.0%"));
        assertTrue(label(inspector,R.id.compare).contains("实战 G9"));
        assertTrue(inspector.findViewById(R.id.chart).performAccessibilityAction(
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null));
        assertEquals(2,b.getDisplayCount());
        assertTrue(label(inspector,R.id.compare).contains("建议 I7"));
        assertEquals("重新复盘",label(a.findViewById(R.id.actions),R.id.runReview));
    }

    @Test public void childReclaimedDuringReviewRestartsOnceAtUnfinishedBoard() {
        MainScreenTest.Screen a=tablet();
        View inspector=a.findViewById(R.id.inspector);
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.72f);
        EngineManager.EngineCallback old=a.callback;
        int previous=a.requests;
        old.onProcessLost("被系统回收");
        assertEquals(previous+1,a.requests);
        assertNotSame(old,a.callback);
        assertFalse(a.turn);
        old.onAnalysisOutput(previous,frame("B1",.12f));
        assertEquals(previous+1,a.requests);
        advance(a,"H9",.70f);
        assertTrue(a.turn);
        assertEquals(previous+2,a.requests);
        a.callback.onProcessLost("再次被系统回收");
        assertEquals(previous+2,a.requests);
        assertFalse(a.findViewById(R.id.studyLayout).getKeepScreenOn());
        assertEquals("重试分析",label(a.findViewById(R.id.studyLayout),R.id.btnStartAnalyze));
        a.findViewById(R.id.runReview).performClick();
        assertEquals(previous+3,a.requests);
        assertTrue(a.turn);
        advance(a,"G8",.21f);
        advance(a,"B8",.03f);
        assertEquals("重新复盘",label(a.findViewById(R.id.actions),R.id.runReview));
    }

    @Test public void stalledSearchKeepsProgressAndRetryRejectsOldOutput() throws Exception {
        MainScreenTest.Screen a=tablet();
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.61f);
        EngineManager.EngineCallback old=a.callback;
        int stale=a.requests;
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(31,java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("重试分析",label(a.findViewById(R.id.studyLayout),R.id.btnStartAnalyze));
        assertFalse(a.findViewById(R.id.studyLayout).getKeepScreenOn());
        assertNotNull(a.snapshot("保存进度").report);
        a.findViewById(R.id.runReview).performClick();
        assertFalse(a.turn);
        assertEquals(stale+1,a.requests);
        old.onAnalysisOutput(stale,frame("A1",.02f));
        assertEquals(stale+1,a.requests);
        advance(a,"J9",.67f);
        assertEquals(stale+2,a.requests);
    }

    @Test public void completedReviewIsReadOnlyUntilAnActualChange() {
        org.robolectric.android.controller.ActivityController<MainScreenTest.Screen> life=
                Robolectric.buildActivity(MainScreenTest.Screen.class).setup();
        MainScreenTest.Screen a=life.get();
        a.open(SgfIO.parseGame(GAME));
        View root=a.findViewById(R.id.studyLayout);
        root.measure(View.MeasureSpec.makeMeasureSpec(1164,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(730,View.MeasureSpec.EXACTLY));
        root.layout(0,0,1164,730);
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.83f);
        advance(a,"H9",.52f);
        advance(a,"F9",.79f);
        advance(a,"C4",.91f);
        String report=a.snapshot("复盘").report;
        assertNotNull(report);
        android.content.SharedPreferences preferences=a.getSharedPreferences("gomoku_session",0);
        java.util.Map<String,?> before=preferences.getAll();
        life.pause().stop().destroy();
        life=Robolectric.buildActivity(MainScreenTest.Screen.class).setup();
        a=life.get();
        assertEquals(report,a.snapshot("复盘").report);
        assertEquals(0,a.requests);
        assertEquals(before,preferences.getAll());
        a.findViewById(R.id.btnShowNumbers).performClick();
        assertTrue(preferences.getLong("generation",0)>(long)before.get("generation"));
        assertEquals(report,a.snapshot("复盘").report);
        life.pause().stop().destroy();
    }

    @Test public void rankedSwingsRemainStableAndJumpToThePositionBeforeTheMove() {
        MainScreenTest.Screen a = tablet();
        BoardView board = a.findViewById(R.id.boardView);
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.83f);
        advance(a,"H9",.52f); // black 48, down 35
        advance(a,"F9",.79f); // white loses 31 points
        assertEquals("前 2 手",label(a.findViewById(R.id.inspector),R.id.allSwings));
        a.findViewById(R.id.allSwings).performClick();
        Dialog list = ShadowDialog.getLatestDialog();
        advance(a,"C4",.91f); // the new largest swing arrives while the list is visible
        assertTrue(press(list.getWindow().getDecorView(),"第 2 手  ·  白方下降 31.0 个百分点"));
        assertEquals(1,board.getDisplayCount());
        assertEquals("前 3 手",label(a.findViewById(R.id.inspector),R.id.allSwings));
        assertTrue(label(a.findViewById(R.id.inspector),R.id.critical).contains("70.0"));
        a.findViewById(R.id.critical).performClick();
        assertEquals(2,board.getDisplayCount());
        ScoreGraph chart=a.findViewById(R.id.chart);
        android.view.MotionEvent down=android.view.MotionEvent.obtain(1,2,android.view.MotionEvent.ACTION_DOWN,0,10,0);
        chart.onTouchEvent(down);
        down.recycle();
        assertEquals(0,chart.current());
        android.view.MotionEvent cancel=android.view.MotionEvent.obtain(1,40,android.view.MotionEvent.ACTION_CANCEL,0,10,0);
        chart.onTouchEvent(cancel);
        cancel.recycle();
        assertEquals(2,chart.current());
        assertEquals(2,board.getDisplayCount());
    }

    @Test public void pauseSwitchBranchRuleAndReload() throws Exception {
        MainScreenTest.Screen a = tablet();
        View inspector = a.findViewById(R.id.inspector);
        BoardView b = a.findViewById(R.id.boardView);
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.6f);
        a.findViewById(R.id.btnStartAnalyze).performClick();
        advance(a,"G9",.9f); // stale frame after pause
        assertEquals("继续复盘",label(a.findViewById(R.id.actions),R.id.runReview));
        a.findViewById(R.id.runReview).performClick();
        assertFalse(a.turn);
        advance(a,"G9",.4f);
        advance(a,"J7",.7f);
        advance(a,"G7",.55f);
        b.review(1);
        assertTrue(b.play(6,8));
        assertEquals("继续复盘",label(a.findViewById(R.id.actions),R.id.runReview));
        a.findViewById(R.id.btnRenju).performClick();
        assertEquals("开始复盘",label(a.findViewById(R.id.actions),R.id.runReview));
        a.findViewById(R.id.btnFreestyle).performClick();
        GameRecord saved = a.snapshot("分析");
        SgfIO.Game copy = RecordManager.decode(saved);
        assertEquals(1,copy.alternatives.size());
        copy.select(0);
        a.open(copy,saved.report);
        assertFalse(((StudyInspector)inspector).showingReview());
        a.findViewById(R.id.btnReview).performClick();
        assertEquals("重新复盘",label(a.findViewById(R.id.actions),R.id.runReview));
        assertTrue(label(inspector,R.id.reviewTitle).contains("45.0%"));
        assertEquals("开局",copy.note(1));
        a.open(RecordManager.decode(saved),"corrupt");
        a.findViewById(R.id.btnReview).performClick();
        assertEquals("开始复盘",label(a.findViewById(R.id.actions),R.id.runReview));
    }

    @Test public void candidateStaysPinnedUnderFingerThenCatchesLastFrame() {
        MainScreenTest.Screen a=tablet();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        advance(a,"K8",.59f);
        CandidateRow row=(CandidateRow)((ViewGroup)a.findViewById(R.id.choiceRows)).getChildAt(0);
        android.view.MotionEvent down=android.view.MotionEvent.obtain(1,2,android.view.MotionEvent.ACTION_DOWN,12,12,0);
        row.onTouchEvent(down);
        down.recycle();
        Candidate original=row.selection();
        advance(a,"A1",.60f);
        advance(a,"G7",.82f);
        assertSame(original,row.selection());
        assertEquals(original.label,label(row,R.id.coordinate));
        android.view.MotionEvent cancel=android.view.MotionEvent.obtain(1,20,android.view.MotionEvent.ACTION_CANCEL,12,12,0);
        row.onTouchEvent(cancel);
        cancel.recycle();
        assertEquals("G7",row.selection().label);
        assertEquals("G7",label(row,R.id.coordinate));
        BoardView b=a.findViewById(R.id.boardView);
        assertTrue(b.describe(8*15+6).contains("82.0"));
        a.findViewById(R.id.btnRenju).performClick();
        assertFalse(b.describe(8*15+6).contains("82.0"));
    }

    private static String trialPoint(Dialog dialog) {
        BoardView preview=dialog.findViewById(R.id.trial);
        java.util.List<int[]> line=preview.getMoveHistory();
        int[] last=line.get(line.size()-1);
        return Coordinates.label(last[0],last[1]);
    }

    @Test public void trialHoldsBackdropButKeepsSearchAndNewestFrameAlive() {
        MainScreenTest.Screen a=tablet();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        advance(a,"G7",.54f);
        ViewGroup rows=a.findViewById(R.id.choiceRows);
        View first=rows.getChildAt(0);
        first.performClick();
        Dialog trial=ShadowDialog.getLatestDialog();
        assertTrue(trial.isShowing());
        int request=a.requests;
        org.robolectric.shadows.ShadowLooper main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        main.idleFor(18,java.util.concurrent.TimeUnit.SECONDS);
        advance(a,"A1",.66f);
        main.idleFor(18,java.util.concurrent.TimeUnit.SECONDS);
        advance(a,"F6",.75f);
        assertEquals("G7",label(first,R.id.coordinate));
        assertEquals("G7",label(a.findViewById(R.id.studyLayout),R.id.bestPoint));
        assertEquals("G7",trialPoint(trial));
        trial.dismiss();
        main.idle();
        assertEquals("F6",label(first,R.id.coordinate));
        assertEquals("75.0%",label(a.findViewById(R.id.studyLayout),R.id.score));
        assertEquals(request,a.requests);
        assertEquals(1,a.boots);

        first.performClick();
        advance(a,"A2",.84f);
        ShadowDialog.getLatestDialog().findViewById(R.id.primaryAction).performClick();
        main.idle();
        assertEquals(4,((BoardView)a.findViewById(R.id.boardView)).getDisplayCount());
        assertEquals("—",label(a.findViewById(R.id.studyLayout),R.id.bestPoint));
        assertEquals(request+1,a.requests);
    }

    @Test @Config(qualifiers="w320dp-h544dp-port-mdpi")
    public void compactSingleLineOpensDirectlyAndKeepsTheOriginalPosition() {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;SZ[15]RU[freestyle]PL[B]AB[gh][hh][ih][jh]AW[fh])"));
        View root=a.findViewById(R.id.studyLayout);
        root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(544,View.MeasureSpec.EXACTLY));
        root.layout(0,0,320,544);
        a.findViewById(R.id.btnStartAnalyze).performClick();
        assertEquals(View.GONE,a.findViewById(R.id.metrics).getVisibility());
        assertTrue(label(root,R.id.tvStatus).contains("试走"));
        a.findViewById(R.id.tvStatus).performClick();
        Dialog trial=ShadowDialog.getLatestDialog();
        BoardView preview=trial.findViewById(R.id.trial);
        assertNotNull(preview);
        assertEquals(BoardResult.BLACK,preview.outcome().code);
        trial.dismiss();
        assertEquals(0,((BoardView)a.findViewById(R.id.boardView)).getTotalCount());
        assertEquals(0,a.requests);
    }

    @Test public void proofBehindPickerDoesNotSwallowTheChosenTrial() {
        MainScreenTest.Screen a=tablet();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        a.callback.onAnalysisOutput(a.requests,frame("G7",.54f)+" "+frame("H7",.49f));
        a.findViewById(R.id.btnLine).performClick();
        Dialog picker=ShadowDialog.getLatestDialog();
        a.callback.onAnalysisOutput(a.requests,"info move F6 proof 3 winrate 1 order 0 pv F6 G7 A1");
        assertTrue(press(picker.getWindow().getDecorView(),"G7"));
        org.robolectric.shadows.ShadowLooper main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        main.idleFor(31,java.util.concurrent.TimeUnit.SECONDS);
        Dialog trial=ShadowDialog.getLatestDialog();
        assertNotSame(picker,trial);
        assertEquals("G7",trialPoint(trial));
        trial.dismiss();
        main.idle();
        View root=a.findViewById(R.id.studyLayout);
        assertEquals("F6",label(root,R.id.bestPoint));
        assertEquals("收起分析",label(root,R.id.btnStartAnalyze));
    }

    @Test public void trialRetainsItsCursorAndRejectsAChangedGame() throws Exception {
        org.robolectric.android.controller.ActivityController<MainScreenTest.Screen> life =
                Robolectric.buildActivity(MainScreenTest.Screen.class).setup();
        MainScreenTest.Screen a=life.get();
        a.open(SgfIO.parseGame(GAME));
        BoardView board=a.findViewById(R.id.boardView);
        board.review(1);
        Candidate choice=Candidate.parse(frame("J8",.59f)+" K7 L7").get(0);
        a.variation(choice);
        Dialog first=ShadowDialog.getLatestDialog();
        first.findViewById(R.id.btnPrev).performClick();
        assertEquals(2,((BoardView)first.findViewById(R.id.trial)).getDisplayCount());
        a=life.recreate().get();
        Dialog restored=ShadowDialog.getLatestDialog();
        assertTrue(restored.isShowing());
        board=a.findViewById(R.id.boardView);
        BoardView trial=restored.findViewById(R.id.trial);
        assertEquals(1,board.getDisplayCount());
        assertEquals(3,trial.getTotalCount());
        assertEquals(2,trial.getDisplayCount());
        assertEquals("2 / 3",label(restored.getWindow().getDecorView(),R.id.count));
        restored.findViewById(R.id.btnPrev).performLongClick();
        assertFalse(restored.findViewById(R.id.primaryAction).isEnabled());
        restored.findViewById(R.id.btnNext).performClick();
        assertTrue(restored.findViewById(R.id.primaryAction).isEnabled());
        restored.findViewById(R.id.primaryAction).performClick();
        assertEquals(2,board.getDisplayCount());
        assertEquals(1,RecordManager.decode(a.snapshot("试走")).alternatives.size());

        a.variation(Candidate.parse(frame("K7",.6f)).get(0));
        Dialog obsolete=ShadowDialog.getLatestDialog();
        a.open(SgfIO.parseGame("(;SZ[15];B[aa];W[bb])"));
        obsolete.findViewById(R.id.primaryAction).performClick();
        assertEquals(2,board.getTotalCount());
        assertEquals("0,0,1,1;1,1,2,2",GameRecord.serialize(board.getFullHistory()));
    }

    @Test public void tabletTrialStepsNavigateTheSamePrefixAsTheSlider() throws Exception {
        MainScreenTest.Screen a=tablet();
        BoardView board=a.findViewById(R.id.boardView);
        board.review(1);
        a.variation(Candidate.parse(frame("J8",.62f)+" K7 L7 H9 G9 L9 K9 K8 F6 H7 N7 A1").get(0));
        Dialog modal=ShadowDialog.getLatestDialog();
        android.widget.GridView grid=modal.findViewById(R.id.trialMoves);
        BoardView preview=modal.findViewById(R.id.trial);
        assertEquals(View.VISIBLE,grid.getVisibility());
        assertEquals(12,grid.getCount());
        assertEquals(12,preview.getDisplayCount());
        assertEquals("A1",trialPoint(modal));
        assertEquals("白方得分率 62.0%",label(modal.getWindow().getDecorView(),R.id.pv));
        assertTrue(grid.performItemClick(grid.getAdapter().getView(2,null,grid),2,2));
        assertEquals("K7",trialPoint(modal)); // GTP skips I, the visible board does not.
        assertEquals(3,((android.widget.SeekBar)modal.findViewById(R.id.history)).getProgress());
        assertTrue(grid.getAdapter().getView(2,null,grid).isActivated());
        assertFalse(grid.getAdapter().getView(3,null,grid).isActivated());
        assertEquals(1,board.getDisplayCount());
        modal.findViewById(R.id.primaryAction).performClick();
        assertEquals(4,board.getDisplayCount());
        assertEquals(1,RecordManager.decode(a.snapshot("试走")).alternatives.size());
    }

    @Test @Config(qualifiers="w390dp-h830dp-port-mdpi") public void phoneTrialUsesFixedHeightSequence() {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        a.variation(Candidate.parse(frame("J8",.61f)+" K7 L7 H9 G9 L9 K9 K8 F6 H7 N7 A1").get(0));
        Dialog modal=ShadowDialog.getLatestDialog();
        assertEquals(View.GONE,modal.findViewById(R.id.trialMoves).getVisibility());
        assertEquals(1,((TextView)modal.findViewById(R.id.pv)).getMaxLines());
        assertEquals("A1",trialPoint(modal));
        modal.findViewById(R.id.btnPrev).performLongClick();
        assertEquals("原局面",label(modal.getWindow().getDecorView(),R.id.pv));
        assertFalse(modal.findViewById(R.id.primaryAction).isEnabled());
    }

    @Test public void candidatePreviewOnlyCommitsSelectedPrefix() throws Exception {
        MainScreenTest.Screen a = tablet();
        BoardView b = a.findViewById(R.id.boardView);
        b.review(1);
        a.findViewById(R.id.btnStartAnalyze).performClick();
        a.callback.onAnalysisOutput(a.requests,frame("J8",.59f)+" K7 L7 J8 M6");
        ViewGroup choices = a.findViewById(R.id.choiceRows);
        choices.getChildAt(0).performClick();
        Dialog dlg = ShadowDialog.getLatestDialog();
        BoardView trial = dlg.findViewById(R.id.trial);
        assertEquals(3,trial.getTotalCount());
        assertEquals(1,b.getDisplayCount());
        assertEquals(3,b.getTotalCount());
        dlg.findViewById(R.id.btnPrev).performClick();
        assertTrue(press(dlg.getWindow().getDecorView(),"采用至此"));
        assertEquals(3,b.getTotalCount());
        assertEquals(3,b.getDisplayCount());
        GameRecord saved = a.snapshot("试走");
        SgfIO.Game current = RecordManager.decode(saved);
        assertEquals("开局",current.note(1));
        assertEquals(8,current.moves.get(1)[0]);
        assertEquals(1,current.alternatives.size());
        assertEquals(6,current.alternatives.get(0).get(1)[0]);
    }
    private boolean press(View v,String text) {
        if (v instanceof TextView && text.contentEquals(((TextView)v).getText()))
            return (v.isClickable() ? v : (View)v.getParent()).performClick();
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)v;
            for (int i=0;i<group.getChildCount();i++) if (press(group.getChildAt(i),text)) return true;
        }
        return false;
    }

    @Test @Config(qualifiers="w390dp-h830dp-port-mdpi") public void phoneReportRemainsAvailableAfterDialogCloses() {
        MainScreenTest.Screen a = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;SZ[15];B[hh])"));
        a.findViewById(R.id.btnReview).performClick();
        Dialog sheet = ShadowDialog.getLatestDialog();
        sheet.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.6f);
        sheet.dismiss();
        advance(a,"H9",.75f);
        a.findViewById(R.id.btnReview).performClick();
        Dialog opened = ShadowDialog.getLatestDialog();
        assertTrue(label(opened.getWindow().getDecorView(),R.id.reviewTitle).contains("25.0%"));
    }

    @Test @Config(qualifiers="w390dp-h830dp-port-mdpi")
    public void comparisonExplainsBothPointsAndRestoresNoteWhenAnalysisStarts() {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        a.open(SgfIO.parseGame(GAME));
        BoardView board=a.findViewById(R.id.boardView);
        a.findViewById(R.id.btnReview).performClick();
        Dialog sheet=ShadowDialog.getLatestDialog();
        sheet.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.6f);
        advance(a,"H9",.7f);
        advance(a,"J7",.65f);
        advance(a,"G7",.25f);
        sheet.findViewById(R.id.critical).performClick();
        assertEquals(1,board.getDisplayCount());
        assertEquals("实战 G9　推荐 H9",label(a.findViewById(R.id.panel),R.id.summaryDetail));
        assertTrue(board.describe(7+15*6).contains("推荐"));
        assertTrue(board.describe(6+15*6).contains("实战"));
        assertTrue(a.findViewById(R.id.positionSummary).performClick());
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        ShadowDialog.getLatestDialog().dismiss();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        assertEquals(-1,board.comparisonPoint());
        a.findViewById(R.id.btnStartAnalyze).performClick();
        assertEquals("开局",label(a.findViewById(R.id.panel),R.id.summaryDetail));
    }

    @Test @Config(qualifiers="w390dp-h830dp-port-mdpi")
    public void trialFromPausedReportUsesItsOwnPlyAndSurvivesRotation() throws Exception {
        org.robolectric.android.controller.ActivityController<MainScreenTest.Screen> life=
                Robolectric.buildActivity(MainScreenTest.Screen.class).setup();
        MainScreenTest.Screen a=life.get();
        a.open(SgfIO.parseGame(GAME));
        a.findViewById(R.id.btnReview).performClick();
        Dialog report=ShadowDialog.getLatestDialog();
        report.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.58f);
        a.callback.onAnalysisOutput(a.requests,frame("J8",.74f)+" K7 L7");
        assertEquals(View.GONE,report.findViewById(R.id.tryReview).getVisibility());
        report.findViewById(R.id.runReview).performClick();
        assertEquals(View.VISIBLE,report.findViewById(R.id.tryReview).getVisibility());
        report.findViewById(R.id.tryReview).performClick();
        Dialog trial=ShadowDialog.getLatestDialog();
        BoardView preview=trial.findViewById(R.id.trial);
        assertEquals(1,preview.setupCount());
        assertEquals(3,preview.getTotalCount());
        assertEquals("I8  J7  K7",label(trial.getWindow().getDecorView(),R.id.pv));
        assertTrue(label(trial.getWindow().getDecorView(),R.id.dialogHeading).contains("74.0%"));
        trial.findViewById(R.id.btnPrev).performClick();
        a=life.recreate().get();
        trial=ShadowDialog.getLatestDialog();
        BoardView original=a.findViewById(R.id.boardView);
        assertEquals(3,original.getDisplayCount());
        assertEquals(2,((BoardView)trial.findViewById(R.id.trial)).getDisplayCount());
        assertEquals(0,a.requests);
        trial.findViewById(R.id.primaryAction).performClick();
        assertEquals(0,a.requests);
        assertTrue(a.sheets.isEmpty());
        SgfIO.Game saved=RecordManager.decode(a.snapshot("复盘"));
        assertEquals(1,saved.alternatives.size());
        assertEquals("开局",saved.note(1));
        assertEquals("7,7,1,1;8,7,2,2;9,8,1,3",GameRecord.serialize(saved.moves));
        assertEquals("7,7,1,1;6,6,2,2;8,8,1,3",GameRecord.serialize(saved.alternatives.get(0)));
        life.pause().stop().destroy();
    }

    @Test public void trialFromSavedGraphUsesWhitePerspectiveAndNeverStartsAnEngineJob() throws Exception {
        MainScreenTest.Screen a=tablet();
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.56f);
        a.callback.onAnalysisOutput(a.requests,frame("J8",.73f)+" K7 L7");
        advance(a,"J7",.49f);
        advance(a,"E5",.54f);
        GameRecord saved=a.snapshot("复盘");
        a.open(RecordManager.decode(saved),saved.report);
        a.findViewById(R.id.btnReview).performClick();
        BoardView board=a.findViewById(R.id.boardView);
        board.review(1);
        assertEquals("I8",label(a.findViewById(R.id.inspector),R.id.compare).split("建议 ")[1]);
        a.findViewById(R.id.tryReview).performClick();
        Dialog trial=ShadowDialog.getLatestDialog();
        assertEquals("白方得分率 73.0%",label(trial.getWindow().getDecorView(),R.id.pv));
        assertEquals(3,((BoardView)trial.findViewById(R.id.trial)).getDisplayCount());
        trial.dismiss();
        assertEquals(1,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        assertEquals(4,a.requests);
    }

    @Test public void adoptedReviewReturnsToLedgerAndRestartsWithoutStaleRecommendation() throws Exception {
        MainScreenTest.Screen a=tablet();
        BoardView board=a.findViewById(R.id.boardView);
        a.findViewById(R.id.btnReview).performClick();
        a.findViewById(R.id.runReview).performClick();
        advance(a,"H8",.6f);
        advance(a,"H9",.7f);
        advance(a,"J7",.65f);
        a.callback.onAnalysisOutput(a.requests,frame("G7",.25f)+" F7 F6");
        a.findViewById(R.id.critical).performClick();
        assertEquals(97,board.comparisonPoint());
        a.findViewById(R.id.runReview).performClick();
        assertEquals(-1,board.comparisonPoint());
        assertFalse(board.describe(97).contains("推荐"));
        advance(a,"H8",.6f);
        advance(a,"H9",.7f);
        advance(a,"J7",.65f);
        a.callback.onAnalysisOutput(a.requests,frame("G7",.25f)+" F7 F6");
        board.review(3);
        a.findViewById(R.id.tryReview).performClick();
        Dialog trial=ShadowDialog.getLatestDialog();
        trial.findViewById(R.id.btnPrev).performClick();
        trial.findViewById(R.id.primaryAction).performClick();
        assertEquals(5,board.getDisplayCount());
        assertFalse(((StudyInspector)a.findViewById(R.id.inspector)).showingReview());
        assertTrue(a.findViewById(R.id.ledger).isShown());
        a.findViewById(R.id.btnReview).performClick();
        assertEquals("继续复盘",label(a.findViewById(R.id.actions),R.id.runReview));
        a.findViewById(R.id.runReview).performClick();
        assertEquals(9,a.requests);
        assertTrue(a.turn);
    }

    @Test public void damagedRecommendationOnAnOccupiedPointIsIgnored() throws Exception {
        SgfIO.Game game=SgfIO.parseGame("(;B[hh];W[aa])");
        ReviewReport report=new ReviewReport(game.moves,0,true,false,8);
        assertTrue(report.needsSearch());
        report.append(Candidate.parse(frame("H8",.5f)).get(0));
        assertTrue(report.needsSearch());
        report.append(Candidate.parse(frame("H7",.4f)).get(0));
        org.json.JSONObject page=new org.json.JSONObject(report.encode());
        org.json.JSONArray scores=page.getJSONArray("scores");
        scores.put(1,scores.get(0));
        assertNull(ReviewReport.restore(game.moves,0,true,false,page.toString(),3));
        assertNotNull(ReviewReport.restore(game.moves,0,true,false,page.toString(),1));
    }

    @Test public void optionalLinesAcceptPassAndFallBackWhenOldOrDamaged() throws Exception {
        SgfIO.Game game=SgfIO.parseGame("(;PL[W]AB[hh];W[aa])");
        ReviewReport r=new ReviewReport(game.moves,1,false,true,24);
        assertTrue(r.needsSearch());
        r.append(Candidate.parse(frame("P1",.65f)+" pass A15").get(0));
        org.json.JSONObject page=new org.json.JSONObject(r.encode());
        for(int i=0;i<3;i++) {
            if(i==1) page.put("lines",new org.json.JSONArray().put("X"));
            if(i==2) page.remove("lines");
            ReviewReport copy=ReviewReport.restore(game.moves,1,false,true,page.toString(),2);
            assertNotNull(copy);
            Candidate choice=copy.suggestion(0);
            assertEquals(.65f,choice.score,.0001f);
            assertEquals(i==0 ? "O1  停  A15" : "O1",choice.sequence());
            assertNull(copy.suggestion(1));
        }
    }

    @Test public void estimateAndVerifiedLineRemainDistinctAfterSave() {
        SgfIO.Game game = SgfIO.parseGame("(;SZ[15];B[hh])");
        ReviewReport r = new ReviewReport(game.moves,0,true,false,8);
        assertTrue(r.needsSearch());
        r.append(Candidate.parse(frame("H8",1f)).get(0));
        assertTrue(r.needsSearch());
        r.append(Candidate.parse("info move K8 visits 0 winrate 1 proof 3 pv K8 L8 J8").get(0));
        ReviewReport read = ReviewReport.restore(game.moves,0,true,false,r.encode(),2);
        assertNotNull(read);
        assertEquals(">99.9%",read.format(0));
        assertEquals("0.0%",read.format(1));
        assertEquals(3,read.proofs[1]);
        assertEquals(3,read.suggestion(1).proof);
        assertEquals("J8  K8  I8",read.suggestion(1).sequence());
        assertEquals(0,read.proofs[0]);
    }

    @Test public void terminalAndCorruptScores() {
        SgfIO.Game game = SgfIO.parseGame("(;SZ[15]AB[ah][bh][ch][dh]PL[B];B[eh])");
        ReviewReport r = new ReviewReport(game.moves,4,true,false,8);
        assertTrue(r.needsSearch());
        r.append(Candidate.parse(frame("E8",.97f)).get(0));
        assertFalse(r.needsSearch());
        assertTrue(r.complete());
        assertEquals(1f,r.black[1],.00001);
        assertEquals("—",r.recommended(1));
        ReviewBook book = new ReviewBook();
        String text = book.encode(r);
        book.open(text);
        assertNotNull(book.find(game.moves,4,true,false));
        assertNull(book.find(game.moves,4,false,false));
        assertNull(book.find(game.moves,4,true,true));
        game.moves.get(0)[0] = 11;
        assertNull(book.find(game.moves,4,true,false));
    }
}
