package com.gomoku;

import android.widget.TextView;
import java.io.File;
import java.util.concurrent.TimeUnit;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Optional end-to-end search from the actual Activity using a host build of native/.
 * Supply the absolute path in GOMOKU_TEST_EXE. The Android APK does not use this path. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LocalEngineTest {
    public static class HostScreen extends MainActivity {
        @Override EngineManager createEngineManager() {
            return new EngineManager(this) {
                @Override Process launchEngine(SearchProfile profile) throws Exception {
                    File exe = new File(System.getenv("GOMOKU_TEST_EXE"));
                    File assets = new File("src/main/assets").getAbsoluteFile();
                    ProcessBuilder child=new ProcessBuilder(exe.getAbsolutePath(),"gtp","-model",
                            new File(assets,EngineFiles.MODEL).getAbsolutePath(),"-config",
                            new File(assets,"engine.cfg").getAbsolutePath(),"-override-config",
                            profile.overrideConfig()).directory(exe.getParentFile());
                    child.environment().put("B24_POOL",profile.placement());
                    child.environment().put("B24_SPIN",profile.spin?"1":"0");
                    return child.start();
                }
            };
        }
    }

    @Test public void uiToRealEngineThenSwitchRuleAndMove() throws Exception {
        Assume.assumeTrue(System.getenv("GOMOKU_TEST_EXE") != null);
        org.robolectric.android.controller.ActivityController<HostScreen> app =
                Robolectric.buildActivity(HostScreen.class).setup();
        try {
            HostScreen screen = app.get();
            BoardView board = screen.findViewById(R.id.boardView);
            screen.open(SgfIO.parseGame("(;SZ[15]RU[renju];B[hh];W[gh];B[ih];W[fg];B[jh];W[hf];B[kh];W[ej])"));
            screen.findViewById(R.id.btnStartAnalyze).performClick();
            waitFor(screen,"L8");
            screen.findViewById(R.id.btnFreestyle).performClick();
            screen.open(SgfIO.parseGame("(;SZ[15]PL[B]AB[gh][hf][cl][dj]AW[hh][ih][jh][kh])"));
            waitFor(screen,"L8");
            assertEquals("必防",((TextView)screen.findViewById(R.id.pointLabel)).getText().toString());
            assertTrue(board.play(11,7));
            assertFalse(board.isBlackTurn());
            assertEquals(1,board.getTotalCount());
            waitFor(screen,null);
            screen.findViewById(R.id.btnPrev).performClick();
            waitFor(screen,"L8");
            screen.findViewById(R.id.btnStartAnalyze).performClick();
            assertEquals("开始分析", ((TextView)screen.findViewById(R.id.btnStartAnalyze)).getText().toString());
        } finally { app.pause().stop().destroy(); }
    }

    @Test public void sameSetupCanSwitchWinningSideWithoutSendingAFakeMove() throws Exception {
        Assume.assumeTrue(System.getenv("GOMOKU_TEST_EXE") != null);
        org.robolectric.android.controller.ActivityController<HostScreen> app=Robolectric.buildActivity(HostScreen.class).setup();
        try {
            HostScreen a=app.get();
            BoardView board=a.findViewById(R.id.boardView);
            a.open(SgfIO.parseGame("(;GM[4]FF[4]SZ[15]GN[先手验证]RU[renju]PL[B]AB[gh][hh][ih][jh][an]AW[fh][bn][cn][dn][en])"));
            a.findViewById(R.id.btnStartAnalyze).performClick();
            waitFor(a,"K8");
            assertTrue(a.findViewById(R.id.chooseWhite).performClick());
            waitFor(a,"F2");
            assertFalse(board.isBlackTurn());
            assertTrue(a.findViewById(R.id.chooseBlack).performClick());
            waitFor(a,"K8");
            assertTrue(board.isBlackTurn());
            assertEquals(10,board.setupCount());
            assertEquals(0,board.getTotalCount());
        } finally { app.pause().stop().destroy(); }
    }

    @Test public void provenContinuationStopsWithLegalLineAndDecidesByRule() throws Exception {
        Assume.assumeTrue(System.getenv("GOMOKU_TEST_EXE") != null);
        org.robolectric.android.controller.ActivityController<HostScreen> screen=Robolectric.buildActivity(HostScreen.class).setup();
        HostScreen a=screen.get();
        try {
            a.open(SgfIO.parseGame("(;SZ[15]RU[renju];B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg];W[hi];B[ii];W[if];B[ji];W[ig])"));
            a.findViewById(R.id.btnStartAnalyze).performClick();
            waitFor(a,"K6");
            assertEquals("收起分析",((TextView)a.findViewById(R.id.btnStartAnalyze)).getText().toString());
            assertEquals("3 手",((TextView)a.findViewById(R.id.visits)).getText().toString());
            a.findViewById(R.id.btnLine).performClick();
            android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            BoardView trial=dialog.findViewById(R.id.trial);
            assertNotNull(trial);
            assertEquals(3,trial.getDisplayCount());
            java.util.List<int[]> line=trial.getMoveHistory();
            StringBuilder sequence=new StringBuilder();
            for (int i=line.size()-3;i<line.size();i++)
                sequence.append(Coordinates.label(line.get(i)[0],line.get(i)[1])).append(' ');
            assertEquals("K6 G10 L5",sequence.toString().trim());
            assertEquals(BoardResult.BLACK,trial.outcome().code);
            dialog.dismiss();
            a.open(SgfIO.parseGame("(;SZ[15]RU[freestyle]PL[B]AB[gh][hh][ih]AW[an][bn][cn][dn])"));
            waitFor(a,"E2");
            assertEquals("停止分析",((TextView)a.findViewById(R.id.btnStartAnalyze)).getText().toString());
        } finally { screen.pause().stop().destroy(); }
    }

    private static void waitFor(HostScreen screen, String expected) throws Exception {
        TextView point = screen.findViewById(R.id.bestPoint);
        TextView status = screen.findViewById(R.id.tvStatus);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(50);
        while (System.nanoTime() < until) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS);
            String actual = point.getText().toString();
            boolean estimated=!"—".contentEquals(((TextView)screen.findViewById(R.id.score)).getText());
            if (estimated && (expected == null ? !"—".equals(actual) : expected.equals(actual))) {
                System.out.println(status.getText()+" "+actual+" "+((TextView)screen.findViewById(R.id.score)).getText());
                return;
            }
            if (status.getText().toString().contains("未启动")) break;
            Thread.sleep(35);
        }
        fail("expected "+expected+" but received "+point.getText()+" · "+status.getText());
    }

    @Test public void reviewToForcedWinThroughPhoneSheet() throws Exception {
        Assume.assumeTrue(System.getenv("GOMOKU_TEST_EXE") != null);
        org.robolectric.android.controller.ActivityController<HostScreen> app =
                Robolectric.buildActivity(HostScreen.class).setup();
        try {
            HostScreen screen = app.get();
            screen.open(SgfIO.parseGame("(;SZ[15]PL[B]AB[fh][gh][hh][ih]AW[eh][hg][ig][cn];B[jh])"));
            screen.findViewById(R.id.btnReview).performClick();
            android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            TextView run = dialog.findViewById(R.id.runReview);
            assertTrue(run.performClick());
            long until = System.nanoTime()+TimeUnit.SECONDS.toNanos(40);
            while (System.nanoTime() < until && !"重新复盘".contentEquals(run.getText())) {
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS);
                Thread.sleep(30);
            }
            assertEquals("重新复盘",run.getText().toString());
            TextView title = dialog.findViewById(R.id.reviewTitle);
            assertTrue(title.getText().toString().contains("100.0%"));
            BoardView board = screen.findViewById(R.id.boardView);
            board.review(0);
            TextView compare = dialog.findViewById(R.id.compare);
            String summary=compare.getText().toString();
            assertTrue(summary,summary.contains("实战 J8") && summary.contains("符合建议"));
            assertEquals(summary,summary.indexOf("J8"),summary.lastIndexOf("J8"));
            assertTrue(dialog.findViewById(R.id.tryReview).performClick());
            android.app.Dialog trial=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            BoardView preview=trial.findViewById(R.id.trial);
            assertEquals(1,preview.getDisplayCount());
            assertEquals(BoardResult.BLACK,preview.outcome().code);
            trial.dismiss();
            assertEquals(0,board.getDisplayCount());
            assertTrue(dialog.isShowing());
        } finally { app.pause().stop().destroy(); }
    }

    @Test public void uiRunsCalibrationAndKeepsMode() throws Exception {
        Assume.assumeTrue(System.getenv("GOMOKU_TEST_EXE") != null);
        org.robolectric.android.controller.ActivityController<HostScreen> app =
                Robolectric.buildActivity(HostScreen.class).setup();
        try {
            HostScreen screen = app.get();
            int mode = SearchProfile.current(screen).mode;
            screen.findViewById(R.id.btnPower).performClick();
            android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(click(dialog.getWindow().getDecorView(),"本机测速"));
            assertEquals("取消测速",((TextView)screen.findViewById(R.id.btnStartAnalyze)).getText().toString());
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
            while (System.nanoTime() < until && !screen.findViewById(R.id.btnPower).isEnabled()) {
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                Thread.sleep(30);
            }
            int selected = SearchProfile.tuned(screen);
            System.out.println("Tuned "+selected+" / "+SearchProfile.processors());
            assertTrue(selected >= 1 && selected <= Math.max(1,SearchProfile.processors()-1));
            assertEquals(selected,SearchProfile.forMode(screen,2).inference);
            assertEquals(mode,SearchProfile.current(screen).mode);
            assertTrue(screen.findViewById(R.id.btnPower).isEnabled());
            android.app.Dialog summary=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            TextView results=summary.findViewById(R.id.tuneDetails);
            assertEquals(android.view.View.GONE,results.getVisibility());
            summary.findViewById(R.id.tuneToggle).performClick();
            assertEquals(android.view.View.VISIBLE,results.getVisibility());
            assertEquals(DeviceTuner.combinations(SearchProfile.processors()),results.getText().toString().split("\n").length);
            TextView button=summary.findViewById(R.id.primaryAction);
            String use=button.getText().toString();
            assertTrue(use.startsWith("使用"));
            int chosen=java.util.Arrays.asList(SearchProfile.NAMES).indexOf(use.substring(2));
            assertTrue(chosen>=SearchProfile.HIGH);
            assertTrue(SearchProfile.measuredTenths(screen,chosen)>0);
            android.view.ViewGroup rates=summary.findViewById(R.id.tuneRates);
            assertTrue(rates.getChildCount()>=1);
            for (int i=0;i<rates.getChildCount();i++) {
                String label=rates.getChildAt(i).getContentDescription().toString();
                System.out.println("Host benchmark "+label);
                assertTrue(label.contains("每秒推理"));
            }
            assertTrue(button.performClick());
            assertEquals(chosen,SearchProfile.current(screen).mode);
            assertEquals(selected,SearchProfile.forMode(screen,SearchProfile.HIGH).inference);
        } finally { app.pause().stop().destroy(); }
    }

    private static boolean click(android.view.View item, String label) {
        if (item instanceof TextView && label.contentEquals(((TextView)item).getText())) return item.performClick();
        if (item instanceof android.view.ViewGroup) {
            android.view.ViewGroup views = (android.view.ViewGroup)item;
            for (int i = 0; i < views.getChildCount(); i++) if (click(views.getChildAt(i),label)) return true;
        }
        return false;
    }
}
