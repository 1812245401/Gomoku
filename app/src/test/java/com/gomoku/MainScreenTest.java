package com.gomoku;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MainScreenTest {
    // 仅替换 ARM 子进程，控件、Activity、SharedPreferences 均走实际实现。
    public static class Screen extends MainActivity {
        int requests, budget, boots, stops;
        EngineManager.EngineCallback callback;
        boolean turn;
        EngineManager createEngineManager() {
            return new EngineManager(this) {
                public void startEngine(boolean rule, SearchProfile profile, EngineCallback callback) {
                    boots++;
                    Screen.this.callback = callback;
                    callback.onReady();
                }
                @Override synchronized void stopEngine() { stops++; super.stopEngine(); }
                @Override public long analyze(EngineLine moves, boolean black, int limit) {
                    Screen.this.budget = limit;
                    turn = black;
                    return ++requests;
                }
            };
        }
    }

    @Test public void pasteSaveAndReview() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board = a.findViewById(R.id.boardView);
        assertFalse(a.findViewById(R.id.btnPrev).isEnabled());
        a.findViewById(R.id.btnMenu).performClick();
        click("导入 SGF");
        click("粘贴文本导入");
        ((EditText) find(dialog(), null)).setText("(;SZ[15]RU[renju];W[aa];B[bb];B[cc])");
        click("导入");
        assertEquals(3, board.getDisplayCount());
        assertTrue(a.findViewById(R.id.btnRenju).isSelected());
        a.findViewById(R.id.btnPrev).performClick();
        assertFalse(board.isBlackTurn());
        assertTrue(a.findViewById(R.id.btnNext).isEnabled());
        a.findViewById(R.id.btnNext).performClick();
        assertFalse(a.findViewById(R.id.btnNext).isEnabled());
        a.findViewById(R.id.btnSave).performClick();
        ((EditText) find(dialog(), null)).setText("测试");
        click("保存");
        awaitLibrary(a);
        GameRecord saved = new RecordManager(a).getAll().get(0);
        assertEquals(Boolean.TRUE, saved.renju);
        assertEquals("测试", saved.name);
        a.findViewById(R.id.btnClear).performClick();
        a.findViewById(R.id.btnFreestyle).performClick();
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        renderLibrary();
        click("测试");
        awaitLibrary(a);
        assertTrue(a.findViewById(R.id.btnRenju).isSelected());
        assertEquals(3, board.getDisplayCount());
    }

    @Test @Config(qualifiers = "land") public void ruleResumeAndRestore() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        a.findViewById(R.id.btnPass).performClick();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        assertEquals(1, a.requests);
        assertFalse(a.turn);
        a.findViewById(R.id.btnRenju).performClick();
        assertEquals(2, a.requests);
        a.findViewById(R.id.btnStartAnalyze).performClick();
        a.findViewById(R.id.btnPrev).performClick();
        Screen restored = Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board = restored.findViewById(R.id.boardView);
        assertEquals(0, board.getDisplayCount());
        assertEquals(1, board.getTotalCount());
        assertTrue(restored.findViewById(R.id.btnRenju).isSelected());
    }

    @Test public void damagedRecordDoesNotHideOrEraseNext() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        RecordManager manager=new RecordManager(a);
        GameShelf.get(a).getWritableDatabase().execSQL(
                "INSERT INTO games(uid,body) VALUES(?,?)",new Object[]{"bad","{bad}".getBytes("UTF-8")});
        GameRecord study=new GameRecord("练习",SgfIO.parse("(;B[ab])"));
        assertTrue(manager.save(study));
        assertEquals(1,manager.getAll().size());
        assertEquals("练习",manager.getAll().get(0).name);
        assertTrue(manager.delete(study.id));
        assertTrue(manager.libraryJson().contains("{bad}"));
    }

    @Test public void libraryPickerAndConfirmationSurviveRotationWithoutReplacingCurrentBoard() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        android.net.Uri file=android.net.Uri.parse("content://library/result.yybk");
        org.robolectric.shadows.ShadowContentResolver resolver=org.robolectric.Shadows.shadowOf(a.getContentResolver());
        a.open(SgfIO.parseGame("(;GN[研究]PL[W]AB[hh];W[aa]C[关键](;B[bb])(;B[]N[手筋]))"));
        a.findViewById(R.id.btnPrev).performClick();
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        awaitLibrary(a);
        RecordManager manager=new RecordManager(a);
        GameRecord saved=manager.getAll().get(0);
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        click("导入与备份");
        click("备份全部棋谱");
        org.robolectric.shadows.ShadowActivity activity=org.robolectric.Shadows.shadowOf(a);
        android.content.Intent create=activity.getNextStartedActivityForResult().intent;
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT,create.getAction());
        assertTrue(create.getStringExtra(android.content.Intent.EXTRA_TITLE).endsWith(".yybk"));
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        resolver.registerOutputStream(file,bytes);
        activity.receiveResult(create,-1,new android.content.Intent().setData(file));
        for (int i=0;i<180 && bytes.size()==0;i++) Thread.sleep(10);
        assertTrue(bytes.size()>0);
        a=life.recreate().get();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        a.open(SgfIO.parseGame("(;B[ii];W[gi];B[jj])"));
        assertTrue(manager.delete(saved.id));
        for(int step=0;step<2;step++) {
            resolver.registerInputStream(file,new java.io.ByteArrayInputStream(bytes.toByteArray()));
            a.findViewById(R.id.btnLibrary).performClick();
            awaitLibrary(a);
            click("导入");
            click("从备份恢复");
            activity=org.robolectric.Shadows.shadowOf(a);
            android.content.Intent read=activity.getNextStartedActivityForResult().intent;
            assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT,read.getAction());
            activity.receiveResult(read,-1,new android.content.Intent().setData(file));
            waitDialog("恢复 1 份棋谱？");
            assertTrue(manager.getAll().isEmpty());
            a=life.recreate().get();
            waitDialog("恢复 1 份棋谱？");
            assertTrue(manager.getAll().isEmpty());
            click(step==0 ? "取消" : "恢复");
            awaitLibrary(a);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            if(step==0) assertTrue(manager.getAll().isEmpty());
        }
        BoardView board=a.findViewById(R.id.boardView);
        assertEquals(3,board.getDisplayCount());
        assertEquals(1,manager.getAll().size());
        assertTrue(manager.hasDeleted());
        renderLibrary();
        click("研究");
        awaitLibrary(a);
        assertEquals(1,board.getDisplayCount());
        assertEquals("关键",RecordManager.decode(a.snapshot("恢复")).note(1));
        assertEquals(1,RecordManager.decode(a.snapshot("恢复")).alternatives.size());
        assertEquals(0,a.requests);
    }

    @Test public void filePickerImportAndExport() throws Exception {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        android.net.Uri uri = android.net.Uri.parse("content://test/game.sgf");
        BoardView board = a.findViewById(R.id.boardView);
        org.robolectric.shadows.ShadowContentResolver resolver =
                org.robolectric.Shadows.shadowOf(a.getContentResolver());
        resolver.registerInputStream(uri, new java.io.ByteArrayInputStream(
                "(;SZ[15]RU[renju];B[hh];W[ii])".getBytes("UTF-8")));
        a.findViewById(R.id.btnMenu).performClick();
        click("导入 SGF");
        click("从文件导入 (.sgf)");
        org.robolectric.shadows.ShadowActivity activity = org.robolectric.Shadows.shadowOf(a);
        android.content.Intent open = activity.getNextStartedActivityForResult().intent;
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, open.getAction());
        activity.receiveResult(open, -1, new android.content.Intent().setData(uri));
        for (int i = 0; i < 200 && board.getDisplayCount() == 0; i++) {
            Thread.sleep(10);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
        assertEquals(2, board.getDisplayCount());
        a.findViewById(R.id.btnSave).performClick();
        ((EditText) find(dialog(), null)).setText("文件回归");
        click("保存");
        awaitLibrary(a);
        a.findViewById(R.id.btnFreestyle).performClick();
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        renderLibrary();
        dialog().findViewById(R.id.recordMenu).performClick();
        awaitLibrary(a);
        click("导出");
        android.content.Intent create = activity.getNextStartedActivityForResult().intent;
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, create.getAction());
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        resolver.registerOutputStream(uri, out);
        activity.receiveResult(create, -1, new android.content.Intent().setData(uri));
        for (int i = 0; i < 200 && out.size() == 0; i++) Thread.sleep(10);
        String text = out.toString("UTF-8");
        assertEquals("renju", SgfIO.readRule(text));
        assertEquals("文件回归", SgfIO.readGameName(text));
        assertEquals("7,7,1,1;8,8,2,2", GameRecord.serialize(SgfIO.parse(text)));
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void exportBoardPictureFreezesSelectedMoveAndOmitsEngineHints() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> controller=Robolectric.buildActivity(Screen.class).setup();
        Screen a=controller.get();
        a.open(SgfIO.parseGame("(;SZ[15]GN[讲解/例题]PB[hidden]AB[aa]AW[oo];B[hh];W[gi];B[ih];W[gh]"
                +";B[gg];W[ff];B[hg]TR[ee]C[hidden comment];W[hi];B[ii])"));
        BoardView board=a.findViewById(R.id.boardView);
        board.review(7);
        a.findViewById(R.id.btnShowNumbers).performClick();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        a.callback.onAnalysisOutput(a.requests,"info move H7 visits 300 winrate 0.53 order 0 pv H7");
        a.findViewById(R.id.btnMenu).performClick();
        click("导出当前棋谱");
        click("棋盘图片 · PNG");
        android.content.Intent intent=org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT,intent.getAction());
        assertEquals("image/png",intent.getType());
        assertEquals("讲解_例题.png",intent.getStringExtra(android.content.Intent.EXTRA_TITLE));
        String secret=a.getSharedPreferences("pending_document",Context.MODE_PRIVATE).getAll().toString();
        assertFalse(secret.contains("hidden"));
        assertFalse(secret.contains("7,8,2"));
        assertTrue(secret.contains("TR"));
        board.nextMove();
        a=controller.recreate().get();
        android.net.Uri dest=android.net.Uri.parse("content://study/question.png");
        java.util.concurrent.CountDownLatch closed=new java.util.concurrent.CountDownLatch(1);
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream() {
            @Override public void close() { closed.countDown(); }
        };
        org.robolectric.Shadows.shadowOf(a.getContentResolver()).registerOutputStream(dest,out);
        a.onActivityResult(1004,-1,new android.content.Intent().setData(dest));
        assertTrue(closed.await(10,java.util.concurrent.TimeUnit.SECONDS));
        assertTrue(a.getSharedPreferences("pending_document",Context.MODE_PRIVATE).getAll().isEmpty());
        byte[] bytes=out.toByteArray();
        java.io.File file=new java.io.File("build/reports/screens/diagram.png");
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(),bytes);
        android.graphics.Bitmap png=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        assertEquals(1600,png.getWidth());
        assertEquals(1600,png.getHeight());
        int red=0,blue=0;
        for(int y=455;y<555;y++) for(int x=455;x<555;x++){
            int color=png.getPixel(x,y);
            if(android.graphics.Color.red(color)-android.graphics.Color.green(color)>95)red++;
        }
        for(int y=860;y<930;y++) for(int x=770;x<830;x++) {
            int color=png.getPixel(x,y);
            if(android.graphics.Color.blue(color)-android.graphics.Color.red(color)>55)blue++;
        }
        assertTrue("Triangle should survive",red>100);
        assertEquals("Analysis overlay leaked",0,blue);
        BoardScan.Result read=BoardImage.detect(png,null);
        assertEquals("0,0,1,0;5,5,2,0;6,6,1,0;7,6,1,0;6,7,2,0;7,7,1,0;8,7,1,0;6,8,2,0;14,14,2,0",
                GameRecord.serialize(read.stones));
        assertEquals(8,((BoardView)a.findViewById(R.id.boardView)).getDisplayCount());
        assertTrue(StudyDocuments.fileName("题".repeat(2000),false).length()<=64);
    }

    @Test public void staleFrameCannotOverwriteNewPosition() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        String line = "info move H8 visits 5 winrate 0 order 0 pv A1 B2 "
                + "info move J1 visits 2 winrate 0.42 order 1 pv C3";
        TextView status = a.findViewById(R.id.tvStatus);
        a.callback.onAnalysisOutput(a.requests, line);
        assertTrue(status.getText().toString().contains("2点"));
        a.findViewById(R.id.btnPass).performClick();
        String pending = status.getText().toString();
        a.callback.onAnalysisOutput(1, line);
        assertEquals(pending, status.getText().toString());
        a.findViewById(R.id.btnStartAnalyze).performClick();
    }
    @Test @Config(sdk={28,33},qualifiers="w411dp-h858dp-port-xhdpi")
    public void coldStartAcceptsFirstMoveAndHasNoIntroOnImportOrRestore() {
        android.content.Intent launch=new android.content.Intent(android.content.Intent.ACTION_MAIN);
        org.robolectric.android.controller.ActivityController<Screen> app=
                Robolectric.buildActivity(Screen.class,launch).setup();
        try {
            Screen a=app.get();
            a.onUserInteraction();
            BoardView board=a.findViewById(R.id.boardView);
            assertTrue(board.play(7,7));
            assertEquals(1,board.getDisplayCount());
            assertNull(LaunchMotion.install(a,new android.os.Bundle()));
            a.setIntent(new android.content.Intent(android.content.Intent.ACTION_SEND));
            assertNull(LaunchMotion.install(a,null));
            assertNotNull(a.getResources().getDrawable(R.drawable.launch_pair));
            assertEquals(1,a.boots);
        } finally { app.pause().stop().destroy(); }
    }

    @Test public void switchingSpeedRejectsOldFramesAndFallsBackOnlyForThisSession() {
        org.robolectric.android.controller.ActivityController<Screen> app=Robolectric.buildActivity(Screen.class).setup();
        try {
            Screen a=app.get();
            TextView power=a.findViewById(R.id.btnPower);
            int count=SearchProfile.available(SearchProfile.processors(),SearchProfile.lowMemory(a));
            a.findViewById(R.id.btnStartAnalyze).performClick();
            for(int mode=SearchProfile.HIGH;mode<count;mode++) {
                EngineManager.EngineCallback old=a.callback;
                int previous=a.requests;
                power.performClick();
                View selected=find(dialog(),power.getText().toString());
                assertTrue(((View)selected.getParent()).isSelected());
                click(SearchProfile.NAMES[mode]);
                assertEquals(mode,SearchProfile.current(a).mode);
                assertEquals(previous+1,a.requests);
                TextView status=a.findViewById(R.id.tvStatus);
                String pending=status.getText().toString();
                old.onAnalysisOutput(a.requests,"info move H8 visits 5 winrate 0.45 order 0 pv H8");
                assertEquals(pending,status.getText().toString());
            }
            System.out.println("UI speed tiers tested "+count);
            if (count>SearchProfile.FAST) {
                int boots=a.boots;
                a.callback.onError("simulated memory pressure");
                assertEquals(boots+1,a.boots);
                assertEquals("高性能",power.getText().toString());
                assertEquals(count-1,SearchProfile.current(a).mode);
                a.callback.onError("second failure");
                assertEquals(boots+1,a.boots);
                assertEquals("重试分析",((TextView)a.findViewById(R.id.btnStartAnalyze)).getText().toString());
            }
        } finally { app.pause().stop().destroy(); }
    }

    @Test public void performanceWhileAnalyzing() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        TextView action=a.findViewById(R.id.btnStartAnalyze);
        android.graphics.drawable.Drawable background=action.getBackground();
        assertFalse(action.isActivated());
        action.performClick();
        assertEquals("停止分析",action.getText().toString());
        assertTrue(action.isActivated());
        assertSame(background,action.getBackground());
        a.findViewById(R.id.btnPower).performClick();
        click("高性能");
        assertEquals(2, SearchProfile.current(a).mode);
        assertEquals(2, a.requests);
        action.performClick();
        assertEquals(View.VISIBLE,action.getVisibility());
        assertFalse(action.isActivated());
        assertSame(background,action.getBackground());
    }

    @Test @Config(qualifiers="w411dp-h850dp-port-xhdpi")
    public void draggingPastTerminalKeepsLiveAnalysisUntilTheFingerLifts() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board=a.findViewById(R.id.boardView);
        a.open(SgfIO.parseGame("(;SZ[15];B[hh];W[hg];B[ih];W[ig];B[gh];W[gg];B[jh];W[fh];B[kh])"));
        board.review(5);
        TextView action=a.findViewById(R.id.btnStartAnalyze);
        action.performClick();
        assertEquals(1,a.requests);
        MoveSlider slider=a.findViewById(R.id.history);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(70));
        int width=slider.getWidth();
        assertTrue(width>120);
        touchSlider(slider,android.view.MotionEvent.ACTION_DOWN,width-1);
        assertEquals(9,board.getDisplayCount());
        assertEquals(BoardResult.BLACK,board.outcome().code);
        touchSlider(slider,android.view.MotionEvent.ACTION_MOVE,width/3f);
        assertTrue(board.getDisplayCount()>0 && board.getDisplayCount()<8);
        // A readiness callback from a cold session can arrive during the gesture.
        a.callback.onReady();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(180));
        assertEquals(1,a.requests);
        assertEquals("停止分析",action.getText().toString());
        assertEquals(width,slider.getWidth());
        touchSlider(slider,android.view.MotionEvent.ACTION_UP,width/3f);
        assertFalse(a.seeking());
        assertTrue(board.getDisplayCount()>0 && board.getDisplayCount()<8);
        assertEquals(2,a.requests);
        assertEquals(board.isBlackTurn(),a.turn);
        touchSlider(slider,android.view.MotionEvent.ACTION_DOWN,width-1);
        touchSlider(slider,android.view.MotionEvent.ACTION_UP,width-1);
        assertEquals(9,board.getDisplayCount());
        assertEquals(2,a.requests);
        assertEquals("回看分析",action.getText().toString());
    }

    private static void touchSlider(MoveSlider slider,int action,float x) {
        long now=android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent event=android.view.MotionEvent.obtain(now,now,action,x,45,0);
        try { assertTrue(slider.dispatchTouchEvent(event)); }
        finally { event.recycle(); }
    }

    @Test public void shortcutsAndProgress() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board = a.findViewById(R.id.boardView);
        board.loadHistory(SgfIO.parse("(;B[aa];W[bb];B[];W[cc])"));
        android.widget.SeekBar history = a.findViewById(R.id.history);
        assertEquals(4, history.getProgress());
        a.findViewById(R.id.btnPrev).performLongClick();
        assertEquals(0, history.getProgress());
        assertTrue(board.isBlackTurn());
        a.findViewById(R.id.btnNext).performLongClick();
        assertEquals(4, board.getDisplayCount());
        a.findViewById(R.id.btnScan).performClick();
        assertEquals(SetupActivity.class.getName(),
                org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult()
                        .intent.getComponent().getClassName());
    }
    @Test @Config(sdk=33)
    public void screenSleepWithAVisibleBoardStopsOnceAndResumesExactlyOnce() {
        org.robolectric.android.controller.ActivityController<Screen> c=Robolectric.buildActivity(Screen.class).setup();
        Screen a=c.get();
        BoardView board=a.findViewById(R.id.boardView);
        board.play(7,7);
        a.findViewById(R.id.btnStartAnalyze).performClick();
        assertEquals(1,a.boots);
        assertEquals(1,a.requests);
        EngineManager.EngineCallback stale=a.callback;
        android.content.Intent off=new android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF);
        android.content.Intent on=new android.content.Intent(android.content.Intent.ACTION_SCREEN_ON);
        a.sendBroadcast(off);
        a.sendBroadcast(off);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(1,a.stops);
        stale.onProcessLost("stale child");
        stale.onAnalysisOutput(1,"info move H9 visits 44 winrate 1 order 0 pv H9");
        assertEquals(1,a.boots);
        assertEquals("H9，空点",board.describe(6*15+7));
        a.sendBroadcast(on);
        a.sendBroadcast(on);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(2,a.boots);
        assertEquals(2,a.requests);
        assertEquals(1,board.getDisplayCount());
        a.sendBroadcast(off);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        c.pause().stop();
        a.sendBroadcast(on);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(2,a.stops);
        assertEquals(2,a.boots);
        c.restart().start().resume();
        assertEquals(3,a.boots);
        assertEquals(3,a.requests);
        c.pause().stop().destroy();
    }

    @Test public void continuousAnalysisStopsInBackground() {
        org.robolectric.android.controller.ActivityController<Screen> controller =
                Robolectric.buildActivity(Screen.class).setup();
        Screen a = controller.get();
        a.findViewById(R.id.btnStartAnalyze).performClick();
        controller.pause().stop();
        assertEquals("开始分析", ((TextView) a.findViewById(R.id.btnStartAnalyze)).getText().toString());
        controller.restart().start().resume();
        assertEquals(2, a.requests);
        assertEquals("停止分析", ((TextView) a.findViewById(R.id.btnStartAnalyze)).getText().toString());
        controller.pause().stop().destroy();
    }
    @Test public void newGameOffersOneTapUndoAfterRestartWithCursorAndBranchesIntact() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> control=Robolectric.buildActivity(Screen.class).setup();
        Screen a=control.get();
        a.open(SgfIO.parseGame("(;GM[4]SZ[15]RU[renju];B[hh]C[留在此手](;W[gi];B[gg])(;W[ij]))"));
        ((BoardView)a.findViewById(R.id.boardView)).review(1);
        a.findViewById(R.id.btnShowNumbers).performClick();
        a.findViewById(R.id.btnClear).performClick();
        assertEquals(0,((BoardView)a.findViewById(R.id.boardView)).getTotalCount());
        assertFalse(a.findViewById(R.id.btnSave).isEnabled());
        a=control.recreate().get();
        TextView fresh=a.findViewById(R.id.btnClear);
        assertTrue(fresh.isEnabled());
        assertEquals("恢复",fresh.getText().toString());
        assertTrue(fresh.performClick());
        assertEquals("新局",fresh.getText().toString());
        BoardView restored=a.findViewById(R.id.boardView);
        assertEquals(1,restored.getDisplayCount());
        assertEquals(3,restored.getTotalCount());
        assertTrue(a.findViewById(R.id.btnShowNumbers).isSelected());
        assertTrue(a.isRenju());
        SgfIO.Game game=RecordManager.decode(a.snapshot("check"));
        assertEquals("留在此手",game.note(1));
        assertEquals(1,game.alternatives.size());
        assertTrue(a.findViewById(R.id.btnSave).isEnabled());
        control.pause().stop().destroy();
    }

    @Test public void saveRetainsItsStudyThroughRotationAndDoesNotAttachToANewGame() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        android.database.sqlite.SQLiteDatabase db=GameShelf.get(a).getWritableDatabase();
        a.open(SgfIO.parseGame("(;GN[研究];B[hh];W[gg])"));
        db.beginTransaction();
        try {
            a.findViewById(R.id.btnSave).performClick();
            ((EditText)find(dialog(),null)).setText("旋转时保存");
            click("保存");
            assertTrue(a.libraryBusy());
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(350,java.util.concurrent.TimeUnit.MILLISECONDS);
            assertEquals("保存中",((TextView)a.findViewById(R.id.btnSave)).getText().toString());
            a=life.recreate().get();
        } finally { db.endTransaction(); }
        awaitLibrary(a);
        assertEquals("保存",((TextView)a.findViewById(R.id.btnSave)).getText().toString());
        assertTrue(a.linked());
        assertEquals("旋转时保存",a.studyTitle());
        db.beginTransaction();
        try {
            a.findViewById(R.id.btnSave).performClick();
            click("另存副本");
            click("保存");
            a.findViewById(R.id.btnClear).performClick();
            assertTrue(((BoardView)a.findViewById(R.id.boardView)).play(0,1));
            assertFalse(a.linked());
        } finally { db.endTransaction(); }
        awaitLibrary(a);
        assertFalse(a.linked());
        assertNull(a.studyTitle());
        RecordManager manager=new RecordManager(a);
        assertEquals(2,manager.getAll().size());
        assertEquals(1,((BoardView)a.findViewById(R.id.boardView)).getTotalCount());
        assertTrue(manager.readSession(false).isNull("id"));
        life.pause().stop().destroy();
    }

    @Test public void saveAndImmediateLibraryOpenCoalesceAndARejectedWriteStaysUnlinked() {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;GN[待保存];B[hh])"));
        android.database.sqlite.SQLiteDatabase db=GameShelf.get(a).getWritableDatabase();
        db.execSQL("CREATE TRIGGER reject_save BEFORE INSERT ON games BEGIN SELECT RAISE(ABORT,'failed'); END");
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        awaitLibrary(a);
        RecordManager manager=new RecordManager(a);
        assertFalse(a.linked());
        assertEquals(0,manager.getAll().size());
        db.execSQL("DROP TRIGGER reject_save");
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        a.findViewById(R.id.btnLibrary).performClick();
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        renderLibrary();
        android.widget.ListView rows=dialog().findViewById(R.id.records);
        assertEquals(1,rows.getCount());
        assertTrue(a.linked());
        click("待保存");
        awaitLibrary(a);
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
        assertEquals(1,manager.getAll().size());
    }

    @Test public void libraryFilterResumeRenameSaveCopyAndUndoDelete() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;SZ[15]RU[freestyle];B[hh]C[黑];W[gi];B[gg])"));
        BoardView board = a.findViewById(R.id.boardView);
        board.review(2);
        RecordManager records = new RecordManager(a);
        a.findViewById(R.id.btnSave).performClick();
        ((EditText)find(dialog(),null)).setText("开局研究");
        click("保存");
        awaitLibrary(a);
        assertTrue(a.linked());
        board.review(1);
        a.findViewById(R.id.btnSave).performClick();
        click("更新这份棋谱");
        awaitLibrary(a);
        assertEquals(1,records.getAll().size());
        assertEquals(0,records.getAll().get(0).index);
        a.findViewById(R.id.btnSave).performClick();
        click("另存副本");
        click("保存");
        awaitLibrary(a);
        assertEquals(2,records.getAll().size());
        a.findViewById(R.id.btnClear).performClick();
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        EditText q = dialog().findViewById(R.id.query);
        android.widget.ListView rows = dialog().findViewById(R.id.records);
        q.setText("有禁手");
        assertEquals(0,rows.getCount());
        q.setText("副本");
        renderLibrary();
        assertEquals(1,rows.getCount());
        dialog().findViewById(R.id.recordMenu).performClick();
        awaitLibrary(a);
        click("重命名");
        ((EditText)find(dialog(),null)).setText("试验分支");
        click("保存");
        awaitLibrary(a);
        renderLibrary();
        click("试验分支");
        awaitLibrary(a);
        assertEquals(1,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        assertTrue(a.linked());
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        ((EditText)dialog().findViewById(R.id.query)).setText("试验分支");
        renderLibrary();
        dialog().findViewById(R.id.recordMenu).performClick();
        awaitLibrary(a);
        click("删除");
        click("删除");
        awaitLibrary(a);
        assertEquals(1,records.getAll().size());
        assertFalse(a.linked());
        assertTrue(records.hasDeleted());
        dialog().findViewById(R.id.undoDelete).performClick();
        awaitLibrary(a);
        assertEquals(2,records.getAll().size());
        assertFalse(records.hasDeleted());
        assertEquals(1,board.getDisplayCount());
    }

    @Test public void appendingToAnnotatedStudyUpdatesOnlyTheActiveLineAcrossRestart() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        String note="边线研究。".repeat(3600);
        a.open(SgfIO.parseGame("(;GN[保存线路]SZ[15]C["+note+"]AB[bb]AW[dd]PL[W];W[hh]TR[hh](;B[gi])(;B[jf]))"));
        BoardView board=a.findViewById(R.id.boardView);
        android.content.SharedPreferences session=a.getSharedPreferences("gomoku_session",0);
        android.content.SharedPreferences line=a.getSharedPreferences("gomoku_line",0);
        java.util.Map<String,?> initial=session.getAll();
        assertTrue(board.play(8,8));
        board.passTurn();
        assertTrue(board.play(6,7));
        assertEquals(5,board.getTotalCount());
        assertEquals(initial.get("generation"),session.getLong("generation",0));
        assertEquals(initial,session.getAll());
        assertFalse(line.getAll().toString().contains("边线研究"));
        java.util.Map<String,?> last=line.getAll();
        board.prevMove();
        board.prevMove();
        assertEquals(last,line.getAll());
        life=life.recreate();
        a=life.get();
        board=a.findViewById(R.id.boardView);
        assertEquals(5,board.getTotalCount());
        assertEquals(3,board.getDisplayCount());
        assertEquals(2,board.setupCount());
        assertFalse(board.firstBlack());
        assertEquals(initial,session.getAll());
        assertEquals(last,line.getAll());
        SgfIO.Game saved=RecordManager.decode(a.snapshot("保存线路"));
        assertEquals(note,saved.note(0));
        assertEquals("TR",saved.marks(1).get(112));
        assertEquals(1,saved.alternatives.size());
        assertEquals(-1,saved.moves.get(5)[0]);
        assertEquals(6,saved.moves.get(6)[0]);
        assertTrue(board.play(1,13));
        SgfIO.Game fork=RecordManager.decode(RecordManager.record(new RecordManager(a).readSession(false)));
        assertEquals(2,fork.alternatives.size());
        assertEquals(6,fork.moves.size());
        assertEquals(1,fork.moves.get(5)[0]);
        assertEquals(note,fork.note(0));
        life.pause().stop().destroy();
    }

    @Test public void restoringAnUneditedStudyKeepsSessionBytesAndBookmarkGeneration() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        a.open(SgfIO.parseGame("(;GN[上一局];B[cc];W[jj])"));
        String note="长注释".repeat(16000);
        a.open(SgfIO.parseGame("(;SZ[15]GN[研究]AB[aa]AW[bb]PL[B]C["+note+"];B[hh]TR[hh]N[要点]"
                +"(;W[gh];B[];W[gg]C[后续])(;W[gi];B[ii]))"));
        a.findViewById(R.id.btnShowNumbers).performClick();
        BoardView board=a.findViewById(R.id.boardView);
        board.review(2);
        android.content.SharedPreferences session=a.getSharedPreferences("gomoku_session",Context.MODE_PRIVATE);
        android.content.SharedPreferences marker=a.getSharedPreferences("gomoku_bookmark",Context.MODE_PRIVATE);
        long generation=session.getLong("generation",-1);
        assertTrue(generation>0);
        assertEquals(generation,marker.getLong("generation",0));
        java.util.Map<String,?> data=session.getAll(),mark=marker.getAll();
        life.pause().stop().destroy();
        life=Robolectric.buildActivity(Screen.class).setup();
        a=life.get();
        board=a.findViewById(R.id.boardView);
        assertEquals(2,board.getDisplayCount());
        assertEquals(4,board.getTotalCount());
        assertEquals(generation,session.getLong("generation",-1));
        assertEquals(data,session.getAll());
        assertEquals(mark,marker.getAll());
        board.prevMove();
        assertEquals(data,session.getAll());
        assertEquals(2,marker.getInt("cursor",-3)); // two setup stones, first move
        a=life.recreate().get();
        board=a.findViewById(R.id.boardView);
        assertEquals(1,board.getDisplayCount());
        assertEquals(data,session.getAll());
        assertEquals("上一局",new RecordManager(a).readSession(true).getString("name"));
        assertTrue(board.play(11,12));
        assertTrue(session.getLong("generation",0)>generation);
        RecordManager fresh=new RecordManager(a);
        GameRecord edited=RecordManager.record(fresh.readSession(false));
        SgfIO.Game decoded=RecordManager.decode(edited);
        assertEquals(note,decoded.note(0));
        assertEquals("要点",decoded.title(1));
        assertEquals(2,decoded.alternatives.size());
        assertEquals("TR",decoded.marks(1).get(112));
        assertEquals(-1,edited.index);
        assertEquals(11,decoded.moves.get(3)[0]);
        life.pause().stop().destroy();
    }

    @Test public void latestLineAndBookmarkTravelWithTheirOwnStudyAndManualSave() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        a.open(SgfIO.parseGame("(;GN[左上]AB[bb]AW[cc]C[起点];W[dd]TR[dd])"));
        BoardView board=a.findViewById(R.id.boardView);
        assertTrue(board.play(4,4));
        board.passTurn();
        board.review(1);
        a.open(SgfIO.parseGame("(;GN[右下]C[末局];B[oo];W[nn])"));
        assertTrue(board.play(12,12));
        board.prevMove();
        RecordManager mgr=new RecordManager(a);
        GameRecord left=RecordManager.record(mgr.readSession(true));
        GameRecord right=RecordManager.record(mgr.readSession(false));
        assertEquals("左上",left.name);
        assertEquals(3,left.moveCount);
        assertEquals(2,left.index);
        assertEquals(-1,RecordManager.decode(left).moves.get(4)[0]);
        assertEquals("右下",right.name);
        assertEquals(3,right.moveCount);
        assertEquals(1,right.index);
        assertEquals(12,RecordManager.decode(right).moves.get(2)[0]);
        life=life.recreate();
        a=life.get();
        a.findViewById(R.id.btnMenu).performClick();
        click("恢复上一局");
        board=a.findViewById(R.id.boardView);
        assertEquals(1,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        assertEquals(2,board.setupCount());
        assertFalse(board.firstBlack());
        assertEquals(right.movesData,RecordManager.record(mgr.readSession(true)).movesData);
        board.review(3);
        assertTrue(board.play(5,4));
        board.prevMove();
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        awaitLibrary(a);
        GameRecord saved=mgr.getAll().get(0);
        assertEquals(4,saved.moveCount);
        assertEquals(4,saved.index);
        assertEquals("起点",RecordManager.decode(saved).note(0));
        assertEquals("TR",RecordManager.decode(saved).marks(1).get(48));
        assertEquals(5,RecordManager.decode(saved).moves.get(5)[0]);
        assertEquals(saved.movesData,RecordManager.record(mgr.readSession(false)).movesData);
        a.findViewById(R.id.btnMenu).performClick();
        click("恢复上一局");
        assertEquals("右下",a.studyTitle());
        assertEquals(2,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        assertEquals(right.movesData,a.snapshot("验证").movesData);
        assertEquals(saved.movesData,RecordManager.record(mgr.readSession(true)).movesData);
        life.pause().stop().destroy();
    }

    @Test public void restoredLineIgnoresOrphanedBookmarksAndPartialWrites() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;GN[上一局];B[hh];W[gi])"));
        BoardView board=a.findViewById(R.id.boardView);
        RecordManager mgr=new RecordManager(a);
        android.content.SharedPreferences base=a.getSharedPreferences("gomoku_session",0);
        android.content.SharedPreferences line=a.getSharedPreferences("gomoku_line",0);
        android.content.SharedPreferences cursor=a.getSharedPreferences("gomoku_bookmark",0);
        board.prevMove();
        board.nextMove();
        assertTrue(board.play(6,6));
        long oldLine=line.getLong("generation",0);
        board.prevMove();
        assertEquals(1,RecordManager.record(mgr.readSession(false)).index);
        a.open(SgfIO.parseGame("(;GN[新谱]C[记号];B[aa])"));
        long current=base.getLong("generation",0);
        assertTrue(current>oldLine);
        // Old or out-of-order writes cannot attach to a game opened later.
        line.edit().putLong("generation",current+1).apply();
        cursor.edit().putLong("generation",current+1).putInt("cursor",0).apply();
        GameRecord fresh=RecordManager.record(mgr.readSession(false));
        assertEquals(-1,fresh.index);
        assertEquals("新谱",fresh.name);
        assertEquals(1,fresh.moveCount);
        assertEquals(0,RecordManager.decode(fresh).moves.get(0)[0]);
        assertTrue(board.play(1,1));
        assertTrue(line.getLong("generation",0)>current+1);
        assertEquals(-1,RecordManager.record(mgr.readSession(false)).index);
        assertEquals(2,RecordManager.record(mgr.readSession(false)).moveCount);
        line.edit().remove("movesData").apply();
        assertEquals(1,RecordManager.record(mgr.readSession(false)).moveCount);
        assertEquals(3,RecordManager.record(mgr.readSession(true)).moveCount);
    }

    @Test public void lateBookmarkFromPreviousWindowCannotEvictActiveProgress() throws Exception {
        Context app=org.robolectric.RuntimeEnvironment.getApplication();
        RecordManager old=new RecordManager(app),active=new RecordManager(app);
        GameRecord first=new GameRecord("第一局",SgfIO.parse("(;B[hh];W[ff];B[gg])"));
        GameRecord next=new GameRecord("新棋谱",SgfIO.parse("(;B[aa];W[bb];B[hh])"));
        old.saveSession(first,-1,false,true,null);
        active.saveSession(next,-1,true,true,null);
        active.saveSession(next,0,true,true,null);
        old.saveSession(first,1,false,true,null);
        GameRecord saved=RecordManager.record(new RecordManager(app).readSession(false));
        assertEquals("新棋谱",saved.name);
        assertEquals(0,saved.index);
    }

    @Test public void steppingThroughLongStudyOnlyUpdatesItsOwnBookmark() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;GN[长谱]C["+"正文".repeat(50000)+"];B[hh];W[gh];B[ff];W[ii])"));
        BoardView board=a.findViewById(R.id.boardView);
        android.content.SharedPreferences file=a.getSharedPreferences("gomoku_session",Context.MODE_PRIVATE);
        android.content.SharedPreferences marker=a.getSharedPreferences("gomoku_bookmark",Context.MODE_PRIVATE);
        java.util.Map<String,?> before=file.getAll();
        board.prevMove();
        board.prevMove();
        assertEquals(before,file.getAll());
        assertEquals(1,marker.getInt("cursor",-3));
        assertEquals(1,new RecordManager(a).readSession(false).getInt("currentIndex"));
        a.open(SgfIO.parseGame("(;GN[另局];B[aa];W[bb];B[cc])"));
        assertEquals(-1,new RecordManager(a).readSession(false).getInt("currentIndex"));
        assertEquals(1,new RecordManager(a).readSession(true).getInt("currentIndex"));
        marker.edit().putInt("cursor",0).putLong("generation",file.getLong("generation",-1)+10).apply();
        assertEquals(-1,new RecordManager(a).readSession(false).getInt("currentIndex"));
    }

    @Test public void restoreAfterRenameOrDeletionKeepsDraftAndCorrectLibraryLink() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        a.open(SgfIO.parseGame("(;SZ[15]GN[局部];B[hh]C[保留](;W[gi];B[ii])(;W[jj]))"));
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        awaitLibrary(a);
        RecordManager records=new RecordManager(a);
        String id=records.getAll().get(0).id;
        BoardView board=a.findViewById(R.id.boardView);
        board.review(1);
        assertTrue(board.play(2,3)); // local branch hasn't been manually saved
        a.findViewById(R.id.btnClear).performClick();
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        renderLibrary();
        dialog().findViewById(R.id.recordMenu).performClick();
        awaitLibrary(a);
        click("重命名");
        ((EditText)find(dialog(),null)).setText("角部定式");
        click("保存");
        awaitLibrary(a);
        ShadowDialog.getLatestDialog().dismiss();
        a=life.recreate().get();
        assertTrue(a.findViewById(R.id.btnClear).performClick());
        assertEquals("角部定式",((TextView)a.findViewById(R.id.brand)).getText().toString());
        assertEquals(id,a.snapshot("恢复").id);
        assertEquals(2,RecordManager.decode(a.snapshot("草稿")).alternatives.size());
        assertEquals(1,RecordManager.decode(records.getAll().get(0)).alternatives.size());
        a.findViewById(R.id.btnClear).performClick();
        a.findViewById(R.id.btnLibrary).performClick();
        awaitLibrary(a);
        renderLibrary();
        dialog().findViewById(R.id.recordMenu).performClick();
        awaitLibrary(a);
        click("删除");
        click("删除");
        awaitLibrary(a);
        ShadowDialog.getLatestDialog().dismiss();
        a=life.recreate().get();
        a.findViewById(R.id.btnClear).performClick();
        assertFalse(a.linked());
        SgfIO.Game recovered=RecordManager.decode(a.snapshot("恢复"));
        assertEquals("保留",recovered.note(1));
        assertEquals(2,recovered.alternatives.size());
        a.findViewById(R.id.btnSave).performClick();
        assertEquals("角部定式",((EditText)find(dialog(),null)).getText().toString());
        click("保存");
        awaitLibrary(a);
        assertNotEquals(id,records.getAll().get(0).id);
        assertTrue(records.undoDelete());
        assertEquals(2,records.getAll().size());
        life.pause().stop().destroy();
    }

    @Test public void previousGameKeepsItsOwnCursor() {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;SZ[15];B[hh];W[gi];B[gg])"));
        BoardView b = a.findViewById(R.id.boardView);
        b.review(0);
        b.review(1);
        a.findViewById(R.id.btnClear).performClick();
        assertTrue(b.play(1,1));
        a.findViewById(R.id.btnMenu).performClick();
        click("恢复上一局");
        assertEquals(1,b.getDisplayCount());
        assertEquals(3,b.getTotalCount());
        assertEquals(7,b.getMoveHistory().get(0)[0]);
        a.findViewById(R.id.btnMenu).performClick();
        click("恢复上一局");
        assertEquals(1,b.getTotalCount());
        assertEquals(1,b.getMoveHistory().get(0)[0]);
    }

    @Test public void rotationPreservesDraftButCancelDoesNotApplyIt() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> controller=Robolectric.buildActivity(Screen.class).setup();
        Screen a=controller.get();
        a.open(SgfIO.parseGame("(;GN[旋转测试]PB[甲];B[hh]C[原始];W[gi])"));
        ((BoardView)a.findViewById(R.id.boardView)).review(1);
        a.findViewById(R.id.tvTurnStatus).performClick();
        ((EditText)dialog().findViewById(R.id.nodeTitle)).setText("手筋");
        ((EditText)dialog().findViewById(R.id.noteInput)).setText("还没决定");
        dialog().findViewById(R.id.markToggle).performClick();
        dialog().findViewById(R.id.circle).performClick();
        assertTrue(((BoardView)dialog().findViewById(R.id.markBoard)).play(3,4));
        a=controller.recreate().get();
        assertTrue(dialog().findViewById(R.id.circle).isSelected());
        assertNotNull(find(dialog(),"还没决定"));
        assertEquals("手筋",((EditText)dialog().findViewById(R.id.nodeTitle)).getText().toString());
        assertEquals("原始",RecordManager.decode(a.snapshot("注释")).note(1));
        click("保存");
        SgfIO.Game saved=RecordManager.decode(a.snapshot("注释"));
        assertEquals("还没决定",saved.note(1));
        assertEquals("手筋",saved.title(1));
        assertEquals("CR",saved.marks(1).get(63));
        a.findViewById(R.id.brand).performClick();
        ((EditText)find(dialog(),"甲")).setText("乙方");
        a=controller.recreate().get();
        assertNotNull(find(dialog(),"乙方"));
        click("取消");
        assertEquals("甲",RecordManager.decode(a.snapshot("验证")).metadata.get("PB"));
        a.findViewById(R.id.btnMenu).performClick();
        click("导入 SGF");
        click("粘贴文本导入");
        ((EditText)find(dialog(),null)).setText("(;B[hh]C[未完成");
        a=controller.recreate().get();
        assertNotNull(find(dialog(),"(;B[hh]C[未完成"));
        click("取消");
        assertEquals(2,((BoardView)a.findViewById(R.id.boardView)).getTotalCount());
    }

    @Test public void nodeTitlesAreKeptSeparateAcrossSaveAndBranchSelection() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;SZ[15]GN[打谱]N[开局];B[hh](;W[ii]N[原局]C[原注])(;W[gh]N[另一支]))"));
        a.findViewById(R.id.tvTurnStatus).performClick();
        ((EditText)dialog().findViewById(R.id.nodeTitle)).setText("实战");
        click("取消");
        assertEquals("原局",RecordManager.decode(a.snapshot("备份")).title(2));
        a.findViewById(R.id.tvTurnStatus).performClick();
        ((EditText)dialog().findViewById(R.id.nodeTitle)).setText("实战");
        click("保存");
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        awaitLibrary(a);
        SgfIO.Game g=RecordManager.decode(new RecordManager(a).getAll().get(0));
        assertEquals("开局",g.title(0));
        assertEquals("实战",g.title(2));
        assertEquals("原注",g.note(2));
        g.select(0);
        assertEquals("另一支",g.title(2));
        assertNull(g.note(2));
        SgfIO.Game back=SgfIO.parseGame(SgfIO.generate(g,g.name,true));
        assertEquals(g.titles,back.titles);
        assertEquals(g.notes,back.notes);
    }

    @Test public void annotationSheetCancelAndPathStorage() throws Exception {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;GM[4]SZ[15]CR[aa];B[hh](;W[ii]LB[mm:原谱])(;W[jj]))"));
        a.findViewById(R.id.tvTurnStatus).performClick();
        View sheet=dialog();
        ((EditText)sheet.findViewById(R.id.noteInput)).setText("看这里");
        BoardView b = sheet.findViewById(R.id.markBoard);
        assertTrue(b.play(7,7));
        sheet.findViewById(R.id.letter).performClick();
        assertTrue(b.play(0,0));
        assertTrue(b.play(1,0));
        click("保存");
        SgfIO.Game copy = RecordManager.decode(a.snapshot("带注释"));
        assertEquals("看这里",copy.note(2));
        assertEquals("CR",copy.marks(0).get(0));
        assertEquals("TR",copy.marks(2).get(112));
        assertEquals("LB:A",copy.marks(2).get(0));
        assertEquals("LB:B",copy.marks(2).get(1));
        assertEquals("LB:原谱",copy.marks(2).get(192));
        copy.select(0);
        assertTrue(copy.marks(2).isEmpty());
        a.findViewById(R.id.tvTurnStatus).performClick();
        dialog().findViewById(R.id.resetMarks).performClick();
        click("取消");
        assertEquals(4,RecordManager.decode(a.snapshot("仍保留")).marks(2).size());
    }

    @Test public void incomingShareWaitsForDraftAndKeepsItsPreviewThroughRotation() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> life=Robolectric.buildActivity(Screen.class).setup();
        Screen a=life.get();
        a.open(SgfIO.parseGame("(;GN[原棋谱];B[hh])"));
        a.findViewById(R.id.tvTurnStatus).performClick();
        ((EditText)dialog().findViewById(R.id.noteInput)).setText("先保留这一手");
        a.onNewIntent(new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT,"(;GM[4]GN[接收];B[gf];W[gi])"));
        a=life.recreate().get();
        assertEquals("先保留这一手",((EditText)dialog().findViewById(R.id.noteInput)).getText().toString());
        click("保存");
        waitDialog("接收  ·  2 手");
        assertEquals("先保留这一手",RecordManager.decode(a.snapshot("草稿")).note(1));
        a=life.recreate().get();
        waitDialog("接收  ·  2 手");
        assertEquals(1,((BoardView)a.findViewById(R.id.boardView)).getTotalCount());
        click("接收  ·  2 手");
        assertEquals(2,((BoardView)a.findViewById(R.id.boardView)).getTotalCount());
        a.findViewById(R.id.btnMenu).performClick();
        click("恢复上一局");
        assertEquals("先保留这一手",RecordManager.decode(a.snapshot("草稿")).note(1));
        life.pause().stop().destroy();
    }

    @Test public void shareTextAndSgfUriNeedSelectionBeforeOpen() throws Exception {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board = a.findViewById(R.id.boardView);
        board.play(2,4);
        a.onNewIntent(new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT,"(;GM[4]GN[分享文本];B[hh];W[gi])"));
        waitDialog("分享文本  ·  2 手");
        assertEquals(1,board.getTotalCount());
        click("分享文本  ·  2 手");
        assertEquals(2,board.getTotalCount());
        android.net.Uri uri = android.net.Uri.parse("content://user-selected/sgf");
        org.robolectric.Shadows.shadowOf(a.getContentResolver()).registerInputStream(uri,
                new java.io.ByteArrayInputStream("(;GM[4]GN[外部文件];B[ff])".getBytes("UTF-8")));
        a.onNewIntent(new android.content.Intent(android.content.Intent.ACTION_VIEW,uri));
        waitDialog("外部文件  ·  1 手");
        click("取消");
        assertEquals(2,board.getTotalCount());
        a.onNewIntent(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("file:///tmp/no.sgf")));
        assertEquals(2,board.getTotalCount());
    }

    @Test public void detailsSurviveSessionLibraryAndSgf() throws Exception {
        Screen a = Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;SZ[15]GN[开局]PB[原黑]PW[乙]BR[五段]RE[B+R]DT[2026-06-12];B[hh];W[gf])"));
        a.findViewById(R.id.btnMenu).performClick();
        click("棋局信息");
        ((EditText)find(dialog(),"开局")).setText("月下松风");
        ((EditText)find(dialog(),"原黑")).setText("甲");
        ((EditText)find(dialog(),"乙")).setText("白]方");
        click("完成");
        assertEquals("月下松风",((TextView)a.findViewById(R.id.brand)).getText().toString());
        a.findViewById(R.id.brand).performClick();
        ((EditText)find(dialog(),"甲")).setText("未保存");
        click("取消");
        a.findViewById(R.id.btnSave).performClick();
        click("保存");
        awaitLibrary(a);
        GameRecord saved=new RecordManager(a).getAll().get(0);
        SgfIO.Game game=RecordManager.decode(saved);
        SgfIO.Game round=SgfIO.parseGame(SgfIO.generate(game,game.name,false));
        assertEquals("月下松风",round.name);
        assertEquals("甲",round.metadata.get("PB"));
        assertEquals("白]方",round.metadata.get("PW"));
        assertEquals("五段",round.metadata.get("BR"));
        assertEquals("B+R",round.metadata.get("RE"));
        assertEquals("2026-06-12",round.metadata.get("DT"));
        Screen b=Robolectric.buildActivity(Screen.class).setup().get();
        assertEquals(round.metadata,RecordManager.decode(b.snapshot("current")).metadata);
    }

    @Test public void tappingKnownBranchesResumesWithoutDuplicateOrLosingTail() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        a.open(SgfIO.parseGame("(;GN[分叉]SZ[15];B[hh](;W[gi]C[原线];B[gg])(;W[ih]C[支线]CR[hi];B[ff];W[ie])(;W[];B[fg]))"));
        BoardView board=a.findViewById(R.id.boardView);
        board.review(1);
        assertTrue(board.play(8,7));
        assertEquals(2,board.getDisplayCount());
        assertEquals(4,board.getTotalCount());
        SgfIO.Game line=RecordManager.decode(a.snapshot("分叉"));
        assertEquals(2,line.alternatives.size());
        assertEquals("支线",line.note(2));
        assertEquals("CR",line.marks(2).get(8*15+7));
        board.prevMove();
        board.passTurn();
        assertEquals(2,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        assertEquals(-1,board.getMoveHistory().get(1)[0]);
        board.prevMove();
        a.commit(board.getDisplayCount(),SgfIO.parse("(;W[gi])"));
        assertEquals(2,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        line=RecordManager.decode(a.snapshot("分叉"));
        assertEquals(2,line.alternatives.size());
        assertEquals("原线",line.note(2));
        board.prevMove();
        assertTrue(board.play(1,3));
        assertEquals(3,RecordManager.decode(a.snapshot("分叉")).alternatives.size());
        Screen restored=Robolectric.buildActivity(Screen.class).setup().get();
        BoardView next=restored.findViewById(R.id.boardView);
        next.prevMove();
        assertTrue(next.play(8,7));
        assertEquals(4,next.getTotalCount());
        assertEquals("支线",RecordManager.decode(restored.snapshot("分叉")).note(2));
    }

    private void waitDialog(String text) throws Exception {
        for(int i=0;i<160;i++){
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Dialog d = ShadowDialog.getLatestDialog();
            if (d != null && d.isShowing() && find(dialog(),text)!=null) return;
            Thread.sleep(10);
        }
        fail("Expected " + text);
    }

    @Test public void branchListSwitchStageCancelRemoveAndUndo() throws Exception {
        Screen screen=Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board=screen.findViewById(R.id.boardView);
        screen.open(SgfIO.parseGame("(;GN[分支];B[hh]C[共享]TR[aa](;W[gg]C[主线])"
                +"(;W[ii]C[交叉]MA[ab](;B[jj]C[甲]LB[jj:A])(;B[aa]C[乙]LB[aa:B])))"));
        String origin=screen.snapshot("分支").extras;
        screen.findViewById(R.id.count).performClick();
        renderList(R.id.variations);
        dialog().findViewById(R.id.recordMenu).performClick();
        click("取消");
        assertEquals(origin,screen.snapshot("分支").extras);
        screen.lines();
        renderList(R.id.variations);
        dialog().findViewById(R.id.recordMenu).performClick();
        click("移除 1 条");
        SgfIO.Game result=RecordManager.decode(screen.snapshot("分支"));
        assertEquals(1,result.alternatives.size());
        assertEquals("主线",result.note(2));
        assertFalse(result.notes.containsValue("甲"));
        assertEquals(3,result.marks.size());
        result.select(0);
        assertEquals("交叉",result.note(2));
        assertEquals("乙",result.note(3));
        assertEquals("LB:B",result.marks(3).get(0));
        assertEquals("共享",result.note(1));
        assertEquals(2,board.getDisplayCount());
        assertEquals(result.notes,SgfIO.parseGame(SgfIO.generate(result,"合并",true)).notes);
        screen.findViewById(R.id.btnMenu).performClick();
        click("撤销移除变化");
        result=RecordManager.decode(screen.snapshot("分支"));
        assertEquals(2,result.alternatives.size());
        assertTrue(result.notes.containsValue("甲"));
        screen.lines();
        renderList(R.id.variations);
        android.widget.ListView list=dialog().findViewById(R.id.variations);
        assertTrue(list.getChildAt(0).performClick());
        assertEquals(2,board.getDisplayCount());
        assertEquals(3,board.getTotalCount());
        assertEquals("交叉",RecordManager.decode(screen.snapshot("分支")).note(2));
        screen.lines();
        renderList(R.id.variations);
        list=dialog().findViewById(R.id.variations);
        list.getChildAt(0).findViewById(R.id.recordMenu).performClick();
        list.getChildAt(1).findViewById(R.id.recordMenu).performClick();
        click("移除 2 条");
        assertEquals(0,RecordManager.decode(screen.snapshot("分支")).alternatives.size());
        Screen restored=Robolectric.buildActivity(Screen.class).setup().get();
        assertEquals(2,((BoardView)restored.findViewById(R.id.boardView)).getDisplayCount());
        assertEquals("甲",RecordManager.decode(restored.snapshot("分支")).note(3));
    }

    @Test public void removalSurvivesRotationAndColdOpenWithoutPollutingGameOrExport() throws Exception {
        org.robolectric.android.controller.ActivityController<Screen> control=
                Robolectric.buildActivity(Screen.class).setup();
        Screen a=control.get();
        a.open(SgfIO.parseGame("(;GM[4]GN[分支];B[hh]C[共享](;W[gg]C[主线])"
                +"(;W[ii]N[妙手]TR[ab];B[ca]C[后续]))"));
        a.lines();
        renderList(R.id.variations);
        dialog().findViewById(R.id.recordMenu).performClick();
        click("移除 1 条");
        BoardView board=a.findViewById(R.id.boardView);
        board.prevMove();
        GameRecord copy=a.snapshot("整理后");
        assertFalse(copy.extras.contains("妙手"));
        assertFalse(SgfIO.generate(RecordManager.decode(copy),copy.name,false).contains("后续"));
        a=control.recreate().get();
        a.findViewById(R.id.btnMenu).performClick();
        assertNotNull(find(dialog(),"撤销移除变化"));
        ShadowDialog.getLatestDialog().dismiss();
        control.pause().stop().destroy();
        a=Robolectric.buildActivity(Screen.class).setup().get();
        board=a.findViewById(R.id.boardView);
        assertEquals(1,board.getDisplayCount());
        a.findViewById(R.id.btnMenu).performClick();
        click("撤销移除变化");
        SgfIO.Game restored=RecordManager.decode(a.snapshot("恢复后"));
        assertEquals("共享",restored.note(1));
        assertEquals(1,restored.alternatives.size());
        restored.select(0);
        assertEquals("妙手",restored.title(2));
        assertEquals("TR",restored.marks(2).get(15));
        assertEquals("后续",restored.note(3));
        assertEquals(1,board.getDisplayCount());
        a.lines();
        renderList(R.id.variations);
        dialog().findViewById(R.id.recordMenu).performClick();
        click("移除 1 条");
        assertTrue(board.play(1,1));
        Screen edited=Robolectric.buildActivity(Screen.class).setup().get();
        edited.findViewById(R.id.btnMenu).performClick();
        assertNull(find(dialog(),"撤销移除变化"));
    }

    @Test public void directoryFindsNotesOnceAndJumpsToTheRightBranchAndPly() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        BoardView board=a.findViewById(R.id.boardView);
        a.open(SgfIO.parseGame("(;GM[4]AB[ao]PL[W]N[开局题]C[共同开局];W[hh]C[共用]"
                +"(;B[gg]C[实战])(;B[ii]N[拦截]MA[aa](;W[]C[停手])(;W[ji]N[手筋]C[注意活三];B[ll])))"));
        a.findViewById(R.id.btnMenu).performClick();
        click("注释目录");
        android.widget.ListView list=dialog().findViewById(R.id.records);
        assertEquals(6,list.getCount());
        renderLibrary();
        EditText query=dialog().findViewById(R.id.query);
        query.setText("活三");
        assertEquals(1,list.getCount());
        renderLibrary();
        assertNotNull(find(dialog(),"手筋"));
        query.setText("j7");
        assertEquals(1,list.getCount());
        renderLibrary();
        assertTrue(list.getChildAt(0).performClick());
        assertEquals(3,board.getDisplayCount());
        assertEquals(4,board.getTotalCount());
        SgfIO.Game selected=RecordManager.decode(a.snapshot("目录"));
        assertEquals("手筋",selected.title(3));
        assertEquals(2,selected.alternatives.size());
        assertEquals("MA",selected.marks(2).get(0));
        a.findViewById(R.id.btnMenu).performClick();
        click("注释目录");
        ((EditText)dialog().findViewById(R.id.query)).setText("停手");
        renderLibrary();
        click("查看");
        assertNotNull(find(dialog(),"停手"));
        click("取消");
        assertEquals(3,board.getDisplayCount());
        assertEquals(-1,board.getMoveHistory().get(3)[0]);
        a.findViewById(R.id.btnMenu).performClick();
        click("注释目录");
        renderLibrary();
        click("开局题");
        assertEquals(0,board.getDisplayCount());
        assertEquals(1,board.setupCount());
        a.open(SgfIO.parseGame("(;GN[孤本];B[hh]CR[mm];W[ii])"));
        a.findViewById(R.id.count).performClick();
        renderLibrary();
        list=dialog().findViewById(R.id.records);
        assertEquals(1,list.getCount());
        assertTrue(list.getChildAt(0).performClick());
        assertEquals(1,board.getDisplayCount());
    }

    @Test public void terminalAnalysisStepsBackWithoutLosingTheStoredBranch() throws Exception {
        Screen a=Robolectric.buildActivity(Screen.class).setup().get();
        BoardView b=a.findViewById(R.id.boardView);
        assertEquals(0,b.getTotalCount());
        assertFalse(a.findViewById(R.id.metrics).isClickable());
        a.findViewById(R.id.btnMenu).performClick();
        assertNotNull(find(dialog(),"关于弈研"));
        assertNull(find(dialog(),"新手指南"));
        android.app.Dialog menu=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        menu.dismiss();
        a.open(SgfIO.parseGame("(;GM[4]SZ[15];B[hh];W[hg];B[ih];W[ig];B[gh];W[gg];B[jh];W[fh]"
                +"(;B[kh])(;B[ff]N[变化二];W[kh]))"));
        b.review(8);
        assertEquals(9,b.getTotalCount());
        assertTrue(b.isBlackTurn());
        assertTrue(b.completes(7*15+10));
        a.findViewById(R.id.btnStartAnalyze).performClick();
        assertTrue(b.play(10,7));
        assertEquals(BoardResult.BLACK,b.outcome().code);
        assertEquals(9,b.getDisplayCount());
        TextView replay=a.findViewById(R.id.btnStartAnalyze);
        assertEquals("回看分析",replay.getText().toString());
        assertTrue(replay.isEnabled());
        assertTrue(replay.performClick());
        assertEquals(8,b.getDisplayCount());
        assertEquals(9,b.getTotalCount());
        assertEquals("停止分析",replay.getText().toString());
        replay.performClick();
        assertTrue(b.play(5,5));
        assertEquals(9,b.getDisplayCount());
        assertEquals(10,b.getTotalCount());
        assertEquals("变化二",RecordManager.decode(a.snapshot("测试")).title(9));
        assertTrue(new RecordManager(a).getAll().isEmpty());
    }

    private static void awaitLibrary(MainActivity screen) {
        long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
        org.robolectric.shadows.ShadowLooper main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        while (screen.libraryBusy() && System.nanoTime()<until) {
            main.idle();
            if (screen.libraryBusy()) java.util.concurrent.locks.LockSupport.parkNanos(2_000_000);
        }
        assertFalse("library callback never arrived",screen.libraryBusy());
    }

    private void renderLibrary() { renderList(R.id.records); }

    private void renderList(int id) {
        android.widget.ListView rows = dialog().findViewById(id);
        rows.measure(View.MeasureSpec.makeMeasureSpec(740,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY));
        rows.layout(0,0,740,560);
    }

    private View dialog() {
        Dialog d = ShadowDialog.getLatestDialog();
        assertTrue(d.isShowing());
        return d.getWindow().getDecorView();
    }

    private void click(String label) {
        View item = find(dialog(), label);
        assertNotNull(label, item);
        while (!item.isClickable()) item = (View) item.getParent();
        assertTrue(item.performClick());
    }

    private View find(View view, String label) {
        if (label == null && view instanceof EditText) return view;
        if (label != null && view instanceof TextView
                && label.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i), label);
                if (found != null) return found;
            }
        }
        return null;
    }
}
