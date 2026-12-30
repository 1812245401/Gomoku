package com.gomoku;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Draw real application Views with Android's native rasterizer, not layout stubs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h850dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTest {
    private static View setupWindow(android.content.Context base,int width,int height) {
        android.content.res.Configuration c=new android.content.res.Configuration(base.getResources().getConfiguration());
        c.orientation=width>height ? android.content.res.Configuration.ORIENTATION_LANDSCAPE
                                  : android.content.res.Configuration.ORIENTATION_PORTRAIT;
        c.screenWidthDp=width;
        c.screenHeightDp=height;
        android.content.Context context=base.createConfigurationContext(c);
        return android.view.LayoutInflater.from(context).inflate(R.layout.activity_setup,
                new android.widget.FrameLayout(context),false);
    }

    @Test public void setupSwitchesLayoutClassesWithSavedAndroidViewState() {
        android.content.Context context=org.robolectric.RuntimeEnvironment.getApplication();
        View portrait=setupWindow(context,776,1163), landscape=setupWindow(context,1163,776);
        assertTrue(portrait instanceof android.widget.ScrollView);
        assertTrue(landscape instanceof android.widget.LinearLayout);
        // Activity recreation without a qualifier change would only test one layout.
        android.util.SparseArray<android.os.Parcelable> state=new android.util.SparseArray<>();
        portrait.saveHierarchyState(state);
        landscape.restoreHierarchyState(state);
        state.clear();
        landscape.saveHierarchyState(state);
        portrait.restoreHierarchyState(state);
        View narrow=setupWindow(context,554,336);
        assertTrue(narrow instanceof android.widget.ScrollView);
        narrow.restoreHierarchyState(state);
    }

    @Test @Config(qualifiers = "w320dp-h540dp-port-xhdpi")
    public void compactSetup() throws Exception { setup(320,540,"setup-small"); }

    @Test @Config(qualifiers = "w568dp-h320dp-land-xhdpi")
    public void shortLandscapeSetup() throws Exception { setup(568,320,"setup-land"); }

    @Test @Config(qualifiers = "w772dp-h1100dp-port-xhdpi")
    public void tabletSetup() throws Exception { setup(772,1100,"setup-tablet"); }

    private static void setup(int width, int height, String name) throws Exception {
        SetupActivity screen = Robolectric.buildActivity(SetupActivity.class).setup().get();
        ViewGroup root=(ViewGroup)rootOf(screen);
        BoardView board=screen.findViewById(R.id.board_preview);
        board.play(7,7);
        board.play(6,8);
        screen.findViewById(R.id.btn_preview_color).performClick();
        board.play(8,8);
        TextView summary=screen.findViewById(R.id.stoneSummary);
        summary.setText("黑 112    白 113");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(300, java.util.concurrent.TimeUnit.MILLISECONDS);
        draw(root,width,height,name);
        assertEquals(board.getHeight(),board.getWidth());
        assertTrue(board.getWidth()>=2*204);
        for(int id:new int[]{R.id.back,R.id.btn_recog_pick,R.id.btn_recog_import,R.id.firstPlayer,
                R.id.btn_preview_color,R.id.btn_preview_delete,R.id.stoneSummary,R.id.board_preview}) {
            View action=screen.findViewById(id);
            fullyVisible(action,root);
        }
        assertEquals(summary.getText().length(),summary.getLayout().getLineEnd(summary.getLineCount()-1));
    }

    private static void fullyVisible(View action,View root) {
        android.graphics.Rect box=new android.graphics.Rect();
        rect(action,box);
        for (View child=action; child!=root;) {
            ViewGroup parent=(ViewGroup)child.getParent();
            box.offset(child.getLeft()-parent.getScrollX(),child.getTop()-parent.getScrollY());
            assertTrue("Cropped "+action.getResources().getResourceEntryName(action.getId())+" "+box+" by "+parent,
                    box.left>=0 && box.top>=0 && box.right<=parent.getWidth() && box.bottom<=parent.getHeight());
            child=parent;
        }
        assertTrue("Clipped "+action.getResources().getResourceEntryName(action.getId())+" "+box,
                box.width()>0 && box.height()>0 && box.bottom<=root.getHeight() && box.right<=root.getWidth()
                && box.top>=0 && box.left>=0);
    }

    private static android.graphics.Rect rect(View view,android.graphics.Rect out) {
        out.set(0,0,view.getWidth(),view.getHeight());
        return out;
    }

    @Test @Config(qualifiers="w1164dp-h730dp-land-xhdpi")
    public void sixLiveCandidatesFitAndRowsSurviveAChangeOfPosition() throws Exception {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView board=a.findViewById(R.id.boardView);
        board.loadHistory(SgfIO.parse("(;SZ[15];B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg])"));
        View root=rootOf(a);
        draw(root,1164,730,"panel-loaded");
        a.findViewById(R.id.btnStartAnalyze).performClick();
        String frame="info move H7 visits 300 winrate 0.008 order 0 pv H7 J7 J9 J6 K7 K6 "
                +"info move K9 visits 222 winrate 0.007 order 1 pv K9 K7 G10 J7 H10 "
                +"info move H10 visits 172 winrate 0.005 order 2 pv H10 K9 J9 H7 G6 K8 "
                +"info move G10 visits 137 winrate 0.004 order 3 pv G10 J9 H7 H10 "
                +"info move E9 visits 83 winrate 0.005 order 4 pv E9 K9 J9 K7 "
                +"info move J9 visits 64 winrate 0.004 order 5 pv J9 H7 K9";
        a.callback.onAnalysisOutput(a.requests,frame);
        draw(root,1164,730,"six-candidates");
        ViewGroup rows=a.findViewById(R.id.choiceRows);
        View scroll=a.findViewById(R.id.choicesScroll);
        assertEquals(6,rows.getChildCount());
        assertTrue("rows="+rows.getHeight()+" available="+scroll.getHeight(),
                rows.getHeight()+scroll.getPaddingTop()<=scroll.getHeight());
        View first=rows.getChildAt(0);
        android.view.accessibility.AccessibilityNodeInfo node=first.createAccessibilityNodeInfo();
        assertEquals("android.widget.Button",node.getClassName());
        assertEquals("首选 H7，得分率0.8%，访问300次，点按试走",node.getContentDescription().toString());
        for (int i=0;i<6;i++) assertTrue(rows.getChildAt(i).getHeight()>=UiTheme.dp(a,48));
        board.prevMove();
        assertNull(((CandidateRow)first).selection());
        assertEquals(View.GONE,first.getVisibility());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(120,java.util.concurrent.TimeUnit.MILLISECONDS);
        a.callback.onAnalysisOutput(a.requests,"info move H9 visits 16 winrate 0.99 order 0 pv H9");
        assertSame(first,rows.getChildAt(0));
        assertEquals("H9",((CandidateRow)first).selection().label);
        assertEquals("首选 H9，得分率99.0%，访问16次，点按试走",first.createAccessibilityNodeInfo().getContentDescription().toString());
        assertEquals(View.GONE,rows.getChildAt(1).getVisibility());
    }

    @Test @Config(qualifiers="w1164dp-h730dp-land-xhdpi")
    public void pureSetupUsesTurnInsteadOfReplayUntilFirstMove() throws Exception {
        org.robolectric.android.controller.ActivityController<MainScreenTest.Screen> controller=
                Robolectric.buildActivity(MainScreenTest.Screen.class).setup();
        MainScreenTest.Screen screen=controller.get();
        screen.open(SgfIO.parseGame("(;GM[4]FF[4]SZ[15]RU[renju]PL[B]AB[hh][ih][gg][hg][ii][ji]AW[gi][gh][ff][hi][if][ig])"));
        View root=rootOf(screen);
        drawSettled(root,1164,730,"setup-verify15");
        assertTrue(screen.findViewById(R.id.stoneList).isShown());
        assertFalse(screen.findViewById(R.id.history).isShown());
        assertEquals("摆子 12",((TextView)screen.findViewById(R.id.recordInfo)).getText().toString());
        assertEquals("G9　H9　H8　I8　I7　J7",((TextView)screen.findViewById(R.id.setupBlackPoints)).getText().toString());
        assertEquals("F10　I10　I9　G8　G7　H7",((TextView)screen.findViewById(R.id.setupWhitePoints)).getText().toString());
        for(int id:new int[]{R.id.chooseWhite,R.id.chooseBlack,R.id.setupWhiteCount,R.id.setupBlackCount})
            fullyVisible(screen.findViewById(id),root);
        assertTrue(screen.findViewById(R.id.chooseBlack).isSelected());
        assertTrue(screen.findViewById(R.id.chooseWhite).performClick());
        SgfIO.Game g=RecordManager.decode(screen.snapshot("校对"));
        assertFalse(g.firstBlack);
        assertTrue(g.setupOnly());
        assertFalse(SgfIO.parseGame(SgfIO.generate(g,"校对",true)).firstBlack);
        controller.recreate();
        screen=controller.get();
        root=rootOf(screen);
        drawSettled(root,411,850,"setup-verify-mobile15");
        assertTrue(screen.findViewById(R.id.chooseWhite).isSelected());
        assertFalse(screen.findViewById(R.id.stoneList).isShown());
        assertEquals("6",((TextView)screen.findViewById(R.id.setupWhiteCount)).getText().toString());
        BoardView board=screen.findViewById(R.id.boardView);
        assertEquals(0,board.getTotalCount());
        assertFalse(board.isBlackTurn());
        int top=board.getTop(),size=board.getHeight();
        assertTrue(board.play(4,3));
        drawSettled(root,411,850,"setup-verify-first15");
        assertTrue(screen.findViewById(R.id.history).isShown());
        assertFalse(screen.findViewById(R.id.chooseBlack).isShown());
        assertEquals(top,board.getTop());
        assertEquals(size,board.getHeight());
        assertEquals(1,board.getTotalCount());
        assertEquals(2,board.getMoveHistory().get(12)[2]);
        board.prevMove();
        assertFalse(board.isBlackTurn());
        assertFalse(screen.findViewById(R.id.chooseBlack).isShown());
        drawSettled(root,1164,730,"setup-verify-ledger15");
        assertTrue(screen.findViewById(R.id.ledger).isShown());
        assertFalse(screen.findViewById(R.id.stoneList).isShown());
        controller.pause().stop().destroy();
    }

    @Test @Config(qualifiers="w1164dp-h730dp-land-xhdpi")
    public void openingAndSavedContinuationsWorkAcrossWidths() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView board=screen.findViewById(R.id.boardView);
        View root=rootOf(screen);
        draw(root,1164,730,"opening15");
        assertTrue(screen.findViewById(R.id.quickOpen).isShown());
        assertTrue(screen.findViewById(R.id.quickOpen).performClick());
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT,
                org.robolectric.Shadows.shadowOf(screen).getNextStartedActivityForResult().intent.getAction());
        assertTrue(screen.findViewById(R.id.quickPaste).performClick());
        android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        assertTrue(dialog.findViewById(R.id.secondaryAction).performClick());
        int left=board.getLeft(),top=board.getTop(),size=board.getWidth();
        screen.open(SgfIO.parseGame("(;SZ[15];B[hh](;W[gi];B[hi])(;W[]C[停手];B[aa])"
                +"(;W[ii](;B[dd])(;B[ff]))(;W[jj];B[kk]))"));
        assertEquals(4,RecordManager.decode(screen.snapshot("初始")).alternatives.size());
        board.review(1);
        drawSettled(root,1164,730,"fork15");
        assertFalse(screen.findViewById(R.id.quickOpen).isShown());
        ViewGroup choices=screen.findViewById(R.id.replies);
        assertFalse(choices.isShown());
        ViewGroup tree=screen.findViewById(R.id.branchTree);
        assertTrue(tree.isShown());
        assertEquals(4,choices.getChildCount());
        assertEquals("G7",((TextView)choices.getChildAt(0)).getText().toString());
        assertEquals("停一手",((TextView)choices.getChildAt(1)).getText().toString());
        assertEquals(left,board.getLeft());
        assertEquals(top,board.getTop());
        assertEquals(size,board.getWidth());
        View pass=null;
        for(int i=0;i<tree.getChildCount();i++)
            if (tree.getChildAt(i).getContentDescription().toString().contains("停一手")) pass=tree.getChildAt(i);
        assertNotNull(pass);
        assertTrue(pass.performClick());
        assertEquals(2,board.getDisplayCount());
        assertEquals(-1,board.getMoveHistory().get(1)[0]);
        assertEquals("停手",RecordManager.decode(screen.snapshot("停一手")).note(2));
        board.prevMove();
        drawSettled(root,393,806,"fork15-phone");
        assertTrue(choices.isShown());
        assertTrue(choices.getChildAt(0).isSelected());
        assertTrue(screen.findViewById(R.id.showTree).performClick());
        android.app.Dialog map=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(map.findViewById(R.id.branchTree));
        assertTrue(map.isShowing());
        map.dismiss();
        assertTrue(choices.getChildAt(2).performClick());
        assertEquals(2,board.getDisplayCount());
        assertEquals(8,board.getMoveHistory().get(1)[0]);
        assertEquals(4,RecordManager.decode(screen.snapshot("切换")).alternatives.size());
        assertTrue(choices.getChildAt(1).performClick());
        assertEquals(3,board.getDisplayCount());
        assertEquals(5,board.getMoveHistory().get(2)[0]);
        assertEquals(4,RecordManager.decode(screen.snapshot("切换")).alternatives.size());
        board.review(1);
        measureWindow(root,320,535);
        assertFalse(choices.isShown());
        assertEquals(0,screen.requests);
    }

    @Test @Config(qualifiers="w810dp-h540dp-land-night-xhdpi")
    public void openingFitsShortDarkWindow() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(screen);
        draw(root,810,540,"opening-night15");
        for(int id:new int[]{R.id.quickOpen,R.id.quickPaste}) {
            TextView button=screen.findViewById(id);
            assertTrue(button.isShown());
            fullyVisible(button,root);
            assertEquals(0,button.getLayout().getEllipsisCount(0));
            assertEquals(button.length(),button.getLayout().getLineEnd(0));
        }
    }

    private static void visibleStep(android.widget.GridView grid,int ply) {
        int index=Math.max(0,ply-1);
        View cell=grid.getChildAt(index-grid.getFirstVisiblePosition());
        String error="ply="+ply+" range="+grid.getFirstVisiblePosition()+".."+grid.getLastVisiblePosition();
        assertNotNull(error,cell);
        assertTrue(error,cell.getTop()>=grid.getPaddingTop());
        assertTrue(error,cell.getBottom()<=grid.getHeight()-grid.getPaddingBottom());
        assertEquals(ply>0,cell.isActivated());
    }

    @Test public void firstTabletLayoutAfterRestoreRevealsTheSavedRow() {
        org.robolectric.android.controller.ActivityController<MainScreenTest.Screen> life=
                Robolectric.buildActivity(MainScreenTest.Screen.class).setup();
        MainScreenTest.Screen screen=life.get();
        screen.open(SgfIO.parseGame("(;GN[长谱]"+";B[];W[]".repeat(96)+")"));
        ((BoardView)screen.findViewById(R.id.boardView)).review(164);
        screen=life.recreate().get();
        View root=rootOf(screen);
        measureWindow(root,1280,800);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        measureWindow(root,1280,800);
        assertEquals(164,((BoardView)screen.findViewById(R.id.boardView)).getDisplayCount());
        visibleStep(screen.findViewById(R.id.ledger),164);
        life.pause().stop().destroy();
    }

    @Test public void longTabletLedgerFollowsTheWholeRowWithoutStealingAScroll() {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(a);
        BoardView board=a.findViewById(R.id.boardView);
        measureWindow(root,1280,800);
        android.widget.GridView grid=a.findViewById(R.id.ledger);
        a.open(SgfIO.parseGame("(;GN[局势]"+";B[];W[]".repeat(17)+")"));
        measureWindow(root,1280,800);
        visibleStep(grid,34);
        for (int i=35;i<=51;i++) {
            board.passTurn();
            measureWindow(root,1280,800);
            visibleStep(grid,i);
        }
        for (int ply:new int[]{14,13,12,9,0,51,1,35}) {
            board.review(ply);
            measureWindow(root,1280,800);
            visibleStep(grid,ply);
        }
        grid.scrollListBy(grid.getHeight()/2);
        int first=grid.getFirstVisiblePosition();
        int y=grid.getChildAt(0).getTop();
        a.findViewById(R.id.btnShowNumbers).performClick();
        measureWindow(root,1280,800);
        assertEquals(first,grid.getFirstVisiblePosition());
        assertEquals(y,grid.getChildAt(0).getTop());
        a.open(SgfIO.parseGame("(;GN[新局]"+";B[];W[]".repeat(55)+")"));
        measureWindow(root,1280,800);
        measureWindow(root,1280,800);
        visibleStep(grid,110);
        measureWindow(root,1164,688);
        visibleStep(grid,110);
    }

    private static Bitmap cellBitmap(View v) {
        Bitmap out=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(out));
        return out;
    }

    @Test public void growingLedgerLeavesExistingTextAloneAndRebindsReusedPoints() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(screen);
        BoardView board=screen.findViewById(R.id.boardView);
        screen.open(SgfIO.parseGame("(;B[hh];W[gi];B[ih];W[gh])"));
        measureWindow(root,1164,730);
        android.widget.GridView grid=screen.findViewById(R.id.ledger);
        View first=grid.getChildAt(0);
        CharSequence title=first.getContentDescription();
        Bitmap unchanged=cellBitmap(first);
        assertTrue(board.play(6,6));
        measureWindow(root,1164,730);
        assertSame(title,first.getContentDescription());
        assertTrue(unchanged.sameAs(cellBitmap(first)));
        assertSame(first,grid.getChildAt(0));
        assertTrue(grid.getChildAt(4).isActivated());
        assertFalse(grid.getChildAt(3).isActivated());
        assertEquals("第 5 手，黑G9",grid.getChildAt(4).getContentDescription().toString());
        screen.open(SgfIO.parseGame("(;PL[W];W[];B[gh])"));
        measureWindow(root,1164,730);
        View pass=grid.getChildAt(0);
        assertFalse(unchanged.sameAs(cellBitmap(pass)));
        assertEquals("第 1 手，白停",pass.getContentDescription().toString());
        assertTrue(Color.red(cellBitmap(pass).getPixel(pass.getWidth()/2-UiTheme.dp(screen,22),pass.getHeight()/2-UiTheme.dp(screen,8)))>205);
        assertTrue(grid.performItemClick(pass,0,grid.getAdapter().getItemId(0)));
        assertEquals(1,board.getDisplayCount());
        assertTrue(pass.isActivated());
        assertFalse(grid.getChildAt(1).isActivated());
    }

    @Test public void sidePanelInflatesOnDemandAndUpdatesOnlySelectedCellsWhileSeeking() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView board=screen.findViewById(R.id.boardView);
        View root=rootOf(screen);
        board.loadHistory(SgfIO.parse("(;B[hh];W[gi];B[ih];W[gh])"));
        draw(root,411,850,"panel-portrait");
        assertEquals(0,((ViewGroup)screen.findViewById(R.id.inspector)).getChildCount());
        board.review(1);
        draw(root,1164,730,"panel-wide");
        android.widget.GridView grid=screen.findViewById(R.id.ledger);
        assertEquals(4,grid.getCount());
        assertTrue(grid.getChildAt(0).isActivated());
        View cell=grid.getChildAt(1);
        board.review(2);
        assertFalse(grid.getChildAt(0).isActivated());
        assertTrue(cell.isActivated());
        assertSame(cell,grid.getChildAt(1));
        draw(root,500,356,"panel-split");
        screen.open(SgfIO.parseGame("(;SZ[15]AB[aa];W[ee]C[侧栏随窗口同步])"));
        draw(root,1164,730,"panel-return");
        assertEquals(1,grid.getCount());
        assertEquals("第 1 手，白E11",grid.getChildAt(0).getContentDescription().toString());
        assertEquals("侧栏随窗口同步",((TextView)screen.findViewById(R.id.annotation)).getText().toString());
    }

    @Test public void holdMagnifiesWithoutPlayingAndOutsideReleaseCancels() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView board=screen.findViewById(R.id.boardView);
        View root=rootOf(screen);
        board.loadHistory(SgfIO.parse("(;B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg])"));
        board.setShowNumbers(true);
        screen.findViewById(R.id.btnStartAnalyze).performClick();
        screen.callback.onAnalysisOutput(screen.requests,"info move H7 visits 316 winrate 0.526 order 0 pv H7");
        Bitmap before=draw(root,411,850,"hold-start");
        float center=board.getWidth()/2f, unit=board.getWidth()*.856f/14;
        move(board,android.view.MotionEvent.ACTION_DOWN,center,center+unit);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(240,java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(127,board.cursor());
        assertEquals("H7，空点，得分率52.6%，访问316次",board.describe(127));
        Bitmap lens=draw(root,411,850,"hold-point");
        assertFalse(before.sameAs(lens));
        assertEquals(7,board.getTotalCount());
        move(board,android.view.MotionEvent.ACTION_MOVE,center-7*unit,center-7*unit);
        assertEquals(0,board.cursor());
        draw(root,411,850,"hold-edge");
        move(board,android.view.MotionEvent.ACTION_UP,-100,-100);
        assertEquals(7,board.getTotalCount());
        assertEquals(-1,board.cursor());
        move(board,android.view.MotionEvent.ACTION_DOWN,center,center);
        move(board,android.view.MotionEvent.ACTION_MOVE,center,center+unit);
        move(board,android.view.MotionEvent.ACTION_UP,center,center+unit);
        assertEquals(8,board.getTotalCount());
        assertEquals("H7，白子",board.describe(127));
    }

    @Test @Config(qualifiers="w776dp-h1163dp-port-xhdpi")
    public void dockEdgeTapsReachOneActionAndDraggingOutCancels() {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(screen);
        View dock=screen.findViewById(R.id.actions);
        TextView start=screen.findViewById(R.id.btnStartAnalyze);
        measureWindow(root,776,1163);
        float x=start.getLeft()+start.getWidth()*.5f;
        float edge=start.getTop()-3;
        assertTrue(edge>0);
        move(dock,android.view.MotionEvent.ACTION_DOWN,x,edge);
        assertTrue(start.isPressed());
        move(dock,android.view.MotionEvent.ACTION_MOVE,x,-120);
        assertFalse(start.isPressed());
        move(dock,android.view.MotionEvent.ACTION_UP,x,-120);
        android.os.Looper main=android.os.Looper.getMainLooper();
        org.robolectric.Shadows.shadowOf(main).idle();
        assertEquals("开始分析",start.getText().toString());
        measureWindow(root,776,1163);
        move(dock,android.view.MotionEvent.ACTION_DOWN,x,edge);
        assertTrue(start.isPressed());
        move(dock,android.view.MotionEvent.ACTION_UP,x,edge);
        org.robolectric.Shadows.shadowOf(main).idle();
        assertEquals("停止分析",start.getText().toString());
        measureWindow(root,776,1163);
        move(dock,android.view.MotionEvent.ACTION_DOWN,x,dock.getHeight()-1);
        assertTrue(start.isPressed());
        move(dock,android.view.MotionEvent.ACTION_UP,x,dock.getHeight()-1);
        org.robolectric.Shadows.shadowOf(main).idle();
        assertEquals("开始分析",start.getText().toString());
    }

    private static void move(View board,int action,float x,float y) {
        android.view.MotionEvent e=android.view.MotionEvent.obtain(1,2,action,x,y,0);
        board.dispatchTouchEvent(e);
        e.recycle();
    }

    @Test @Config(qualifiers="w500dp-h316dp-land-xhdpi")
    public void splitScreenControlsRemainReachable() throws Exception { render(500,316,"split"); }

    @Test @Config(qualifiers="w800dp-h935dp-port-xhdpi")
    public void portraitTabletUsesTheLargerBoard() throws Exception {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(a);
        draw(root,800,935,"tall-tablet");
        assertTrue(a.findViewById(R.id.boardView).getWidth()>1200);
    }

    @Test public void moveCountWidthIsStableAcrossDigitChanges() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        StringBuilder text=new StringBuilder("(;SZ[15]C[开局]");
        for (int i=0;i<60;i++) text.append(";B[];W[]");
        screen.open(SgfIO.parseGame(text.append(')').toString()));
        View root=rootOf(screen);
        BoardView board=screen.findViewById(R.id.boardView);
        View slider=screen.findViewById(R.id.history);
        TextView count=screen.findViewById(R.id.count);
        measureWindow(root,360,748);
        int left=slider.getLeft(), width=slider.getWidth();
        assertTrue(width>0 && count.isClickable());
        for (int ply:new int[]{120,100,99,10,9,0,120}) {
            board.review(ply);
            measureWindow(root,360,748);
            assertEquals(ply+" / 120 ▾",count.getText().toString());
            assertEquals(left,slider.getLeft());
            assertEquals(width,slider.getWidth());
            assertTrue(count.getWidth()>=count.getPaint().measureText(count.getText().toString()));
        }
    }

    @Test public void summaryOnlyShowsStoredContentAndDoesNotShiftTheBoard() throws Exception {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(screen);
        BoardView board=screen.findViewById(R.id.boardView);
        View summary=screen.findViewById(R.id.positionSummary);
        draw(root,411,850,"plain");
        int x=board.getLeft(),y=board.getTop(),size=board.getWidth();
        int dockTop=screen.findViewById(R.id.actions).getTop();
        assertEquals(View.GONE,summary.getVisibility());
        assertFalse(screen.findViewById(R.id.count).isClickable());
        screen.open(SgfIO.parseGame("(;SZ[15];B[hh]N[中盘]C[留意右侧];W[gg])"));
        board.review(1);
        drawSettled(root,411,850,"with-note");
        assertEquals(1f,summary.getAlpha(),.01f);
        assertEquals(View.VISIBLE,summary.getVisibility());
        assertEquals("留意右侧",((TextView)screen.findViewById(R.id.summaryDetail)).getText().toString());
        assertTrue(screen.findViewById(R.id.count).isClickable());
        assertEquals(y,board.getTop());
        board.nextMove();
        draw(root,411,850,"after-note");
        assertEquals(View.GONE,summary.getVisibility());
        assertEquals(x,board.getLeft());
        assertEquals(y,board.getTop());
        assertEquals(size,board.getWidth());
        assertEquals(dockTop,screen.findViewById(R.id.actions).getTop());
    }

    private static void awaitUi(java.util.concurrent.Callable<Boolean> condition) throws Exception {
        long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
        org.robolectric.shadows.ShadowLooper ui=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        while (!condition.call() && System.nanoTime()<until) {
            ui.idle();
            if (!condition.call()) java.util.concurrent.locks.LockSupport.parkNanos(2_000_000);
        }
        assertTrue("library callback never arrived",condition.call());
    }

    @Test @Config(qualifiers="w1164dp-h730dp-land-xhdpi")
    public void recentTapResumesAtSavedCursorAndNeverReplacesANewMove() throws Exception {
        RecordManager records=new RecordManager(org.robolectric.RuntimeEnvironment.getApplication());
        String[] titles={"实战记录","瑞星开局","中盘研究","周末对局","四月 · 决胜局"};
        for (int i=0;i<titles.length;i++) {
            GameRecord game=new GameRecord(titles[i],SgfIO.parse("(;B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg];W[hi];B[ii];W[if])"));
            game.timestamp=1_785_000_000_000L+i*86_400_000L;
            game.index=i+3;
            game.renju=i%2==0;
            assertTrue(records.save(game));
        }
        MainScreenTest.Screen app=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(app);
        measureWindow(root,1164,730);
        ViewGroup list=app.findViewById(R.id.recentRows);
        awaitUi(()->list.getChildCount()==4);
        drawSettled(root,1164,730,"recent18");
        assertTrue(list.isShown());
        assertEquals(titles[4],((TextView)list.getChildAt(0).findViewById(R.id.title)).getText().toString());
        assertFalse(app.findViewById(R.id.openingArt).isShown());
        BoardView board=app.findViewById(R.id.boardView);
        int x=board.getLeft(), y=board.getTop(), side=board.getWidth();
        assertTrue(list.getChildAt(0).performClick());
        assertTrue(board.play(4,4));
        awaitUi(()->!app.libraryBusy());
        assertEquals(1,board.getDisplayCount());
        assertEquals(1,board.getTotalCount());
        assertFalse(list.isShown());
        app.findViewById(R.id.btnClear).performClick();
        measureWindow(root,1164,730);
        assertTrue(list.isShown());
        assertTrue(list.getChildAt(0).performClick());
        awaitUi(()->!app.libraryBusy());
        drawSettled(root,1164,730,"recent-game18");
        assertEquals(8,board.getDisplayCount());
        assertEquals(10,board.getTotalCount());
        assertTrue(app.isRenju());
        assertTrue(app.linked());
        assertFalse(list.isShown());
        assertEquals(x,board.getLeft());
        assertEquals(y,board.getTop());
        assertEquals(side,board.getWidth());
        assertTrue(app.findViewById(R.id.btnReview).performClick());
        drawSettled(root,1164,730,"ready-review18");
        assertTrue(app.findViewById(R.id.btnReview).isSelected());
        assertTrue(app.findViewById(R.id.leaveReview).isShown());
        assertTrue(app.findViewById(R.id.runReview).isShown());
        assertFalse(app.findViewById(R.id.chart).isShown());
        assertFalse(app.findViewById(R.id.btnStartAnalyze).isShown());
        assertTrue(app.findViewById(R.id.standardReview).performClick());
        assertTrue(app.findViewById(R.id.standardReview).isSelected());
        assertTrue(((TextView)app.findViewById(R.id.reviewCost)).getText().toString().contains("24"));
        assertTrue(app.findViewById(R.id.runReview).performClick());
        assertEquals(24,app.budget);
        assertTrue(app.findViewById(R.id.btnStartAnalyze).isShown());
        assertFalse(app.findViewById(R.id.runReview).isShown());
        for (String p:new String[]{"H8","G7","J8","G8","G9","F10","H9","H7","J7","J10","K10"}) {
            app.callback.onAnalysisOutput(app.requests,"info move "+p+" visits 24 winrate 0.59 order 0 pv "+p);
        }
        drawSettled(root,1164,730,"chart18");
        assertEquals(11,app.requests);
        assertTrue(app.findViewById(R.id.chart).isShown());
        assertTrue(app.findViewById(R.id.runReview).isShown());
        app.onBackPressed();
        assertFalse(app.isFinishing());
        assertFalse(app.findViewById(R.id.btnReview).isSelected());
        assertTrue(app.findViewById(R.id.ledger).isShown());
        assertEquals(8,board.getDisplayCount());
    }

    @Test public void compactLedgerUsesPlayedPliesKeepsTapTargetsAndYieldsToAnalysis() throws Exception {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(a);
        BoardView board=a.findViewById(R.id.boardView);
        ViewGroup strip=a.findViewById(R.id.moveStrip);
        View status=a.findViewById(R.id.engineStatus);
        measureWindow(root,411,850);
        int top=board.getTop(), size=board.getWidth(), y=screenY(status);
        assertFalse(strip.isShown());
        a.open(SgfIO.parseGame("(;AB[aa]AW[bb];B[hh]MN[28]C[注释];W[];B[ii];W[gi];B[gf];W[kg])"));
        drawSettled(root,411,850,"strip-moves");
        assertTrue(strip.isShown());
        View cell=strip.getChildAt(1);
        assertEquals(4,((MoveCell)cell).ply());
        assertTrue(cell.performClick());
        assertEquals(4,board.getDisplayCount());
        assertSame(cell,strip.getChildAt(1));
        assertTrue(cell.isActivated());
        assertEquals("第 4 手，白G7",cell.getContentDescription().toString());
        board.review(2);
        assertEquals("第 2 手，白停",strip.getChildAt(1).getContentDescription().toString());
        board.prevMove();
        measureWindow(root,411,850);
        assertFalse(strip.isShown());
        assertTrue(a.findViewById(R.id.positionSummary).isShown());
        board.nextMove();
        measureWindow(root,411,850);
        assertTrue(strip.isShown());
        assertEquals(y,screenY(status));
        a.findViewById(R.id.btnStartAnalyze).performClick();
        measureWindow(root,411,850);
        assertFalse(strip.isShown());
        assertEquals(y,screenY(status));
        assertEquals(top,board.getTop());
        assertEquals(size,board.getWidth());
        a.findViewById(R.id.btnStartAnalyze).performClick();
        measureWindow(root,1164,730);
        assertFalse(strip.isShown());
        assertTrue(a.findViewById(R.id.ledger).isShown());
    }

    @Test public void growingWindowNeverReusesMovesFromAnEarlierGame() throws Exception {
        MainScreenTest.Screen app=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root=rootOf(app);
        BoardView board=app.findViewById(R.id.boardView);
        ViewGroup strip=app.findViewById(R.id.moveStrip);
        measureWindow(root,550,984);
        app.open(SgfIO.parseGame("(;B[hh];W[gg];B[ff];W[ee];B[dd];W[cc])"));
        measureWindow(root,550,984);
        View last=strip.getChildAt(5);
        assertEquals("第 6 手，白C13",last.getContentDescription().toString());
        measureWindow(root,411,850);
        app.open(SgfIO.parseGame("(;B[aa];W[bb];B[cc];W[dd];B[ee];W[])"));
        board.review(1);
        measureWindow(root,411,850);
        assertFalse(last.isShown());
        measureWindow(root,550,984);
        assertTrue(last.isShown());
        assertEquals("第 6 手，白停",last.getContentDescription().toString());
        assertTrue(strip.getChildAt(5).performClick());
        assertEquals(6,board.getDisplayCount());
    }

    private static int screenY(View v) {
        int[] point=new int[2];
        v.getLocationInWindow(point);
        return point[1];
    }

    @Test public void entryPoints() throws Exception { render(411, 850, "phone"); }

    @Test @Config(qualifiers = "w320dp-h544dp-port-xhdpi")
    public void smallPhone() throws Exception { render(320, 544, "small"); }

    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void landscape() throws Exception { render(800, 360, "land"); }

    @Test @Config(qualifiers = "w1164dp-h730dp-land-xhdpi")
    public void tablet() throws Exception { render(1164, 730, "tablet"); }

    @Test @Config(qualifiers = "w390dp-h780dp-port-night-xhdpi")
    public void dark() throws Exception { render(390, 780, "dark"); }

    @Test @Config(sdk=33, qualifiers="w360dp-h748dp-port-xhdpi")
    public void largeTextKeepsDockInsideWindowAndBoardStillAcrossAnalysis() throws Exception {
        float before=org.robolectric.RuntimeEnvironment.getFontScale();
        try {
            org.robolectric.RuntimeEnvironment.setFontScale(1.45f);
            MainScreenTest.Screen app=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
            View root=rootOf(app);
            draw(root,360,748,"large-idle");
            View dock=app.findViewById(R.id.actions),board=app.findViewById(R.id.boardView);
            int x=board.getLeft(),y=board.getTop(),size=board.getWidth(),dockY=dock.getTop();
            assertTrue(dockY>=app.findViewById(R.id.panel).getBottom());
            assertTrue(dock.getBottom()<=root.getHeight());
            for (int id:new int[]{R.id.quickOpen,R.id.quickPaste}) {
                TextView b=app.findViewById(id);
                assertTrue(b.isShown());
                fullyVisible(b,root);
                assertEquals(b.length(),b.getLayout().getLineEnd(0));
                assertEquals(0,b.getLayout().getEllipsisCount(0));
            }
            assertTrue(((BoardView)board).play(7,7));
            draw(root,360,748,"large-move");
            for (int id:new int[]{R.id.btnLibrary,R.id.btnScan,R.id.btnReview,R.id.btnStartAnalyze,R.id.btnMenu,
                    R.id.btnPrev,R.id.btnNext,R.id.btnShowNumbers,R.id.btnFreestyle,R.id.btnRenju}) {
                TextView control=app.findViewById(id);
                assertTrue(control.getHeight()>=96);
                assertTrue(control.getWidth()>=96);
                assertEquals(0,control.getLayout().getEllipsisCount(0));
                assertEquals(control.getText().toString(),1,control.getLineCount());
                assertEquals(control.getText().toString(),control.length(),control.getLayout().getLineEnd(0));
                float required=control.getPaint().measureText(control.getText().toString());
                int offered=control.getWidth()-control.getCompoundPaddingLeft()-control.getCompoundPaddingRight();
                assertTrue(control.getText()+" needs "+required+"px, got "+offered+"px",required<=offered+1);
            }
            assertEquals(View.GONE,app.findViewById(R.id.positionSummary).getVisibility());
            app.findViewById(R.id.btnStartAnalyze).performClick();
            app.callback.onAnalysisOutput(app.requests,"info move L8 visits 24291 winrate 0.99994 order 0 pv L8");
            drawSettled(root,360,748,"large-analysis");
            assertEquals(1f,app.findViewById(R.id.metrics).getAlpha(),.01f);
            assertEquals(x,board.getLeft());assertEquals(y,board.getTop());
            assertEquals(size,board.getWidth());
            assertEquals(dockY,dock.getTop());
            assertEquals(View.VISIBLE,app.findViewById(R.id.metrics).getVisibility());
            assertEquals(View.GONE,app.findViewById(R.id.positionSummary).getVisibility());
        } finally {
            org.robolectric.RuntimeEnvironment.setFontScale(before);
        }
    }

    private void render(int width, int height, String name) throws Exception {
        MainScreenTest.Screen screen = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root = rootOf(screen);
        Bitmap bitmap = draw(root, width, height, name);
        for (int id : new int[]{R.id.btnScan, R.id.btnLibrary, R.id.btnMenu, R.id.quickOpen, R.id.quickPaste}) {
            assertInk(root, screen.findViewById(id), bitmap);
        }
        BoardView board = screen.findViewById(R.id.boardView);
        board.loadHistory(SgfIO.parse("(;SZ[15];B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg];W[hi];B[ii];W[if])"));
        Bitmap moves=draw(root,width,height,name + "-moves");
        for (int id : new int[]{R.id.btnSave, R.id.btnClear, R.id.btnPrev, R.id.btnNext, R.id.btnReview})
            assertInk(root,screen.findViewById(id),moves);
        assertEquals(View.GONE,screen.findViewById(R.id.positionSummary).getVisibility());
        screen.findViewById(R.id.btnStartAnalyze).performClick();
        screen.callback.onAnalysisOutput(screen.requests, "info move J9 visits 1270 winrate 0.642 order 0 pv H8 "
                + "info move J6 visits 815 winrate 0.601 order 1 info move F9 visits 510 winrate 0.562 order 2");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(300, java.util.concurrent.TimeUnit.MILLISECONDS);
        Bitmap result = draw(root, width, height, name + "-analysis");
        TextView action = screen.findViewById(R.id.btnStartAnalyze);
        assertEquals("停止分析", action.getText().toString());
        if (width >= 810 && width > height) {
            View inspector = screen.findViewById(R.id.inspector);
            assertEquals(View.VISIBLE,inspector.getVisibility());
            assertTrue(inspector.getWidth() > 0 && inspector.getHeight() > 0);
            assertTrue(inspector.getLeft() > board.getRight());
            assertEquals(View.GONE,screen.findViewById(R.id.btnLine).getVisibility());
            assertTrue(((ViewGroup)screen.findViewById(R.id.choiceRows)).getChildCount() > 0);
        } else if (screen.findViewById(R.id.metrics).getVisibility() == View.VISIBLE)
            assertInk(root,screen.findViewById(R.id.btnLine),result);
        int[] pos = new int[2], origin = new int[2];
        root.getLocationInWindow(origin);
        action.getLocationInWindow(pos);
        int y = pos[1] - origin[1];
        assertTrue(y > 0 && y + action.getHeight() <= result.getHeight());
        {
            // Count contrasting glyph pixels to the right of the stop icon.
            // In dark mode the button is light and its title uses dark ink.
            int center=pos[0]-origin[0]+action.getWidth()/2;
            int foreground=action.getCurrentTextColor();
            float bg=Color.luminance(result.getPixel(center,y+8));
            float fg=Color.luminance(foreground);
            assertTrue("Poor label contrast", (Math.max(fg,bg)+.05f)/(Math.min(fg,bg)+.05f)>=4.5f);
            int ink=0;
            for(int row=y+10;row<y+action.getHeight()-10;row++)
                for(int x=center-28;x<center+70;x++)
                    if (Math.abs(Color.luminance(result.getPixel(x,row))-fg)<.12f) ink++;
            assertTrue("Missing action label",ink>60);
        }
    }

    static View rootOf(Activity a) {
        return ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
    }

    private static void drawSettled(View root,int width,int height,String name) throws IOException {
        measureWindow(root,width,height);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(280));
        draw(root,width,height,name);
    }

    private static void measureWindow(View root,int width,int height) {
        float density = root.getResources().getDisplayMetrics().density;
        int w = Math.round(width * density), h = Math.round(height * density);
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        root.getViewTreeObserver().dispatchOnPreDraw();
    }

    static Bitmap draw(View root, int width, int height, String name) throws IOException {
        measureWindow(root,width,height);
        Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(root.getResources().getColor(R.color.canvas));
        root.draw(new Canvas(bitmap));
        File folder = new File("build/reports/screens");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(folder.toString());
        try (FileOutputStream out = new FileOutputStream(new File(folder, name + ".png"))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        return bitmap;
    }

    private static void assertInk(View root, TextView button, Bitmap image) {
        int[] base = new int[2], location = new int[2];
        root.getLocationInWindow(base);
        button.getLocationInWindow(location);
        int x = location[0] - base[0], y = location[1] - base[1];
        int ink = 0;
        for (int row = y; row < y + button.getHeight(); row++) {
            for (int col = x; col < x + button.getWidth(); col++) {
                if (row < 0 || col < 0 || row >= image.getHeight() || col >= image.getWidth()) continue;
                if (Color.green(image.getPixel(col, row)) < 220) ink++;
            }
        }
        assertTrue("Blank action: " + button.getText() + ", ink=" + ink, ink > 20);
    }
}
