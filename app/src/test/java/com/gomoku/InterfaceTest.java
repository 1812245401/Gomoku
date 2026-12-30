package com.gomoku;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class InterfaceTest {
    @Test @Config(qualifiers = "w390dp-h800dp-port-mdpi")
    public void portrait() { measure(390, 800); }

    @Test @Config(qualifiers = "w320dp-h540dp-port-mdpi")
    public void compact() { measure(320, 540); }

    @Test @Config(qualifiers = "w800dp-h360dp-land-mdpi")
    public void landscape() { measure(800, 360); }

    private void measure(int width, int height) {
        Activity a = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        View root = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
        BoardView b = a.findViewById(R.id.boardView);
        assertEquals(b.getWidth(), b.getHeight());
        assertTrue(b.getWidth() >= Math.min(width, height) * 0.80);
        for (int id : new int[]{R.id.quickOpen,R.id.quickPaste}) {
            View quick=a.findViewById(id);
            assertTrue(quick.isShown());
            assertTrue(quick.getHeight()>=48 && quick.getWidth()>=48);
        }
        for (int id : new int[]{R.id.btnClear,R.id.btnSave,R.id.btnPrev,R.id.btnNext,R.id.btnReview,R.id.history})
            assertFalse(a.findViewById(id).isShown());
        int x=b.getLeft(), y=b.getTop(), size=b.getWidth();
        assertTrue(b.play(7,7));
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        assertEquals(x,b.getLeft());
        assertEquals(y,b.getTop());
        assertEquals(size,b.getWidth());
        assertFalse(a.findViewById(R.id.quickOpen).isShown());
        assertTrue(a.findViewById(R.id.btnReview).isShown());
        for (int id : new int[]{R.id.btnMenu, R.id.btnPower, R.id.btnStartAnalyze, R.id.btnPrev,
                R.id.btnNext, R.id.btnShowNumbers, R.id.btnClear, R.id.btnSave, R.id.btnRenju}) {
            View control = a.findViewById(id);
            assertTrue(control.getWidth() >= 40);
            assertTrue(control.getHeight() >= 40);
        }
        int[] actions = {R.id.btnScan, R.id.btnLibrary, R.id.btnSave, R.id.btnMenu, R.id.btnPrev, R.id.btnNext};
        String[] labels = {"摆棋", "棋谱", "保存", "更多", "上一手", "下一手"};
        for (int i = 0; i < actions.length; i++) {
            TextView button = a.findViewById(actions[i]);
            assertEquals(View.VISIBLE, button.getVisibility());
            assertTrue(button.getAlpha() > 0);
            assertTrue(button.getText().toString().contains(labels[i]));
            assertTrue(android.graphics.Color.alpha(button.getCurrentTextColor()) > 0);
        }
        System.out.println("viewport " + width + " x " + height + " board " + b.getWidth());
    }

    @Test public void offlinePrivacyAndNotices() throws Exception {
        AboutActivity a=Robolectric.buildActivity(AboutActivity.class).setup().get();
        ViewGroup links=a.findViewById(R.id.links);
        assertEquals(5,links.getChildCount());
        links.getChildAt(2).performClick();
        android.app.Dialog sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(sheet.isShowing());
        assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
        sheet.dismiss();
        for (int i=0;i<6;i++) {
            java.util.List<String> blocks=LicenseSheet.load(a.getAssets(),i);
            assertFalse(blocks.isEmpty());
            if (i==0) assertTrue(android.text.TextUtils.join("",blocks).contains(EngineFiles.MODEL_SHA));
            if (i==5) assertTrue(blocks.size()>100);
            for (String text:blocks) assertFalse(text.contains("\u0000"));
        }
    }

    @Test public void aboutAndScanner() {
        Activity about = Robolectric.buildActivity(AboutActivity.class).setup().get();
        assertTrue(((TextView) about.findViewById(R.id.version)).getText().toString().contains(BuildConfig.VERSION_NAME));
        about.findViewById(R.id.back).performClick();
        assertTrue(about.isFinishing());
        SetupActivity scan = Robolectric.buildActivity(SetupActivity.class).setup().get();
        assertFalse(scan.findViewById(R.id.btn_recog_import).isEnabled());
        scan.findViewById(R.id.btn_recog_pick).performClick();
        assertNotNull(org.robolectric.Shadows.shadowOf(scan).getNextStartedActivityForResult());
        BoardView board = scan.findViewById(R.id.board_preview);
        assertTrue(board.play(0,0));
        scan.findViewById(R.id.btn_preview_color).performClick();
        assertTrue(board.play(1,0));
        assertEquals(2, board.setupCount());
        assertEquals(0, board.getTotalCount());
        scan.findViewById(R.id.btn_preview_delete).performClick();
        assertTrue(scan.findViewById(R.id.btn_preview_delete).isSelected());
        scan.findViewById(R.id.btn_preview_color).performClick();
        assertTrue(scan.findViewById(R.id.btn_preview_color).isSelected());
        scan.findViewById(R.id.btn_recog_import).performClick();
        assertEquals("0,0,1,0;1,0,2,0", org.robolectric.Shadows.shadowOf(scan)
                .getResultIntent().getStringExtra(SetupActivity.EXTRA_MOVES));
    }

    @Test public void tunerChecksAllAvailablePoolsBeforeSelectingAnEfficientNearTie() {
        for (int cores:new int[]{1,2,3,4,6,8,12,24}) {
            int max=SearchProfile.maxThreads(cores);
            java.util.HashSet<String> found=new java.util.HashSet<>();
            for (int i=0;i<DeviceTuner.combinations(cores);i++) {
                assertTrue(found.add(DeviceTuner.threadsAt(i)+":"+DeviceTuner.spinAt(i)));
            }
            assertEquals(2*max-1,found.size());
            for (int pool=1;pool<=max;pool++) {
                assertTrue(found.contains(pool+":false"));
                assertEquals(pool>1,found.contains(pool+":true"));
            }
        }
        assertEquals(13,DeviceTuner.combinations(8));
        assertEquals(1,DeviceTuner.best(new long[]{108,104,100,108}));
        assertEquals(2,DeviceTuner.best(new long[]{108,105,100,102}));
        assertEquals(0,DeviceTuner.best(new long[]{300}));
    }

    @Test public void multiLaneBudgetAndRecommendations() {
        SearchProfile full=new SearchProfile(SearchProfile.FULL,8,false);
        assertEquals(8,full.inference);
        assertEquals(2,full.lanes);
        assertEquals(4,full.workers);
        assertEquals("split",full.placement());
        SearchProfile balanced=new SearchProfile(SearchProfile.BALANCED,8,false);
        assertEquals("fast",balanced.placement());
        assertFalse(balanced.spin);
        assertEquals(3,balanced.inference);
        assertEquals("normal",new SearchProfile(SearchProfile.BALANCED,4,false).placement());
        assertEquals("normal",new SearchProfile(SearchProfile.ECO,8,false).placement());
        assertTrue(full.spin);
        assertTrue(full.overrideConfig().contains("numNNServerThreadsPerModel=2"));
        SearchProfile fast=new SearchProfile(SearchProfile.FAST,8,false);
        assertEquals(6,fast.inference);
        assertEquals(1,fast.lanes);
        assertEquals("fast",fast.placement());
        assertTrue(fast.spin);
        assertEquals(8,new SearchProfile(SearchProfile.FULL,16,false).inference);
        assertEquals(SearchProfile.HIGH,new SearchProfile(SearchProfile.FULL,8,true).mode);
        assertEquals(SearchProfile.HIGH,new SearchProfile(SearchProfile.FAST,4,false).mode);
        assertEquals(SearchProfile.BALANCED,new SearchProfile(-1,8,false).mode);
        assertEquals(SearchProfile.HIGH,DeviceTuner.recommend(new double[]{0,0,24,24.9,25}));
        assertEquals(SearchProfile.FAST,DeviceTuner.recommend(new double[]{0,0,19,24.5,25}));
        assertEquals(SearchProfile.FULL,DeviceTuner.recommend(new double[]{0,0,20,17,25}));
        assertEquals(-1,DeviceTuner.recommend(new double[5]));
    }

    @Test public void profileLimitsAndBundledConfigs() throws Exception {
        assertEquals(2, new SearchProfile(0, 8, false).inference);
        assertEquals(3, new SearchProfile(1, 8, false).inference);
        assertEquals(4, new SearchProfile(2, 8, false).inference);
        assertTrue(new SearchProfile(2, 8, false).spin);
        assertFalse(new SearchProfile(2, 8, false,4,false).spin);
        assertFalse(new SearchProfile(1, 8, false,4,true).spin);
        assertEquals(3, new SearchProfile(2, 8, false,3,true).inference);
        assertEquals(14, new SearchProfile(2, 8, true).cachePower);
        assertEquals(1, new SearchProfile(2, 1, false).workers);
        Context context = RuntimeEnvironment.getApplication();
        try (java.io.InputStream input = context.getAssets().open(EngineFiles.MODEL)) {
            assertEquals(EngineFiles.MODEL_SHA,EngineFiles.transfer(input,null));
        }
        new SearchProfile(2,8,false).save(context);
        assertEquals(2,SearchProfile.current(context).mode);
        assertTrue(SearchProfile.current(context).overrideConfig().contains("backendNumThreads="));
    }
}
