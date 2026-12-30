package com.gomoku;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h850dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenshotTest {
    private static final String SAMPLE = "(;B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg];W[hi];B[ii];W[if];B[aa];W[oo])";

    private static Bitmap decode(byte[] bytes) throws Exception {
        android.content.ContentResolver resolver = org.robolectric.RuntimeEnvironment.getApplication().getContentResolver();
        Uri uri = Uri.parse("content://study/diagram");
        Shadows.shadowOf(resolver).registerInputStreamSupplier(uri,() -> new ByteArrayInputStream(bytes));
        return BoardImage.read(resolver,uri);
    }

    @Test public void exportedAnnotationsKeepOnlyRealStones() throws Exception {
        MainScreenTest.Screen app=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        app.open(SgfIO.parseGame("(;GM[4]SZ[15];B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg];W[hi];B[ii];W[if];B[ji];W[ig]"
                +"TR[kl][hh][gi]CR[kg][ih][gh]SQ[nc][gg][ff]MA[cm][hg][hi]LB[bd:A][ii:B][if:12])"));
        BoardView board=app.findViewById(R.id.boardView);
        List<String> expected=points(board.getMoveHistory());
        List<String> issues=new ArrayList<>();
        for (int numbered=0;numbered<=1;numbered++) {
            if (numbered==1) app.findViewById(R.id.btnShowNumbers).performClick();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            BoardDiagram.write(BoardDiagram.record(app,app.diagram()),out);
            Bitmap png=decode(out.toByteArray());
            Bitmap screen=RenderTest.draw(RenderTest.rootOf(app),411,850,"annotations-"+numbered);
            for(Bitmap image:new Bitmap[]{png,screen}) {
                BoardScan.Result found=BoardImage.detect(image,null);
                if(!expected.equals(points(found.stones)) || !found.check.isEmpty()) {
                    issues.add("numbers="+numbered+" width="+image.getWidth()+" "+points(found.stones)+" check="+found.check);
                }
                image.recycle();
            }
        }
        assertTrue(expected+" "+issues,issues.isEmpty());
    }

    @Test public void annotatedTabletCaptureRecoversAllStonesIfPresent() throws Exception {
        String path=System.getenv("YIYAN_MARKED_TABLET");
        if (path==null) path="../qa/samples/annotated-tablet.png";
        Bitmap input=decode(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)));
        BoardScan.Result result=BoardImage.detect(input,null);
        assertEquals(points(SgfIO.parse("(;B[hh];W[gi];B[ih];W[gh];B[gg];W[ff];B[hg];W[hi];B[ii];W[if];B[ji];W[ig])")),
                points(result.stones));
        assertTrue(result.check.toString(),result.check.isEmpty());
    }

    @Test public void tabletExportRecoversPositionWithoutFutureMoves() throws Exception {
        byte[] bytes=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("../qa/samples/renju-07.png"));
        Bitmap image=decode(bytes);
        assertEquals(1600,image.getWidth());
        assertEquals(1600,image.getHeight());
        BoardScan.Result result=BoardImage.detect(image,null);
        assertEquals(Arrays.asList("F10-2","G7-2","G8-2","G9-1","H8-1","H9-1","I8-1"),points(result.stones));
        assertTrue(result.check.isEmpty());
        assertFalse(GamePosition.guessBlack(result.stones));
    }

    @Test public void liveAnalysisScreensDoNotAddGhostStones() throws Exception {
        List<String> expected=Arrays.asList("F10-2","G7-2","G8-2","G9-1","H8-1","H9-1","I8-1");
        List<String> problems=new ArrayList<>();
        for (String file : new String[]{"android-analysis","tablet-analysis"}) {
            checkLive("../qa/samples/contrast-"+file+".png",expected,problems);
            checkLive("../qa/samples/mint-"+file+".png",expected,problems);
            checkLive("../screenshots/"+file+".png",expected,problems);
        }
        checkLive("../qa/samples/jade-android-analysis.png",
                Arrays.asList("G8-1","H8-1","H9-2","I8-1","I9-2"),problems);
        checkLive("../qa/samples/jade-tablet-analysis.png",Arrays.asList(
                "F10-1","F8-2","G8-1","G9-2","H8-1","H9-2","I8-1","I9-2","J8-1","K8-2"),problems);
        assertTrue(problems.toString(),problems.isEmpty());
    }

    @Test public void analysisAndReviewOverlaysNeverBecomeMoves() throws Exception {
        List<int[]> moves=SgfIO.parse("(;FF[4]GM[4]SZ[15]CA[UTF-8]RU[renju]GN[中盘研究];B[hh];W[gh];B[hi];W[fj];B[fh];W[gi]C[白棋挡住下方，留意左翼。];B[ek];W[if];B[ih];W[hg])");
        List<String> issues=new ArrayList<>();
        checkLive("../screenshots/study-analysis.png",points(moves),issues);
        // The suggested and actual ninth moves are colored overlays on ply 8.
        checkLive("../screenshots/study-compare.png",points(moves.subList(0,8)),issues);
        checkLive("../screenshots/study-review.png",points(moves.subList(0,8)),issues);
        checkLive("../screenshots/study-phone.png",points(moves.subList(0,7)),issues);
        checkLive("../screenshots/study-portrait.png",Arrays.asList("G7-2","H6-1","H7-1"),issues);
        checkLive("../screenshots/study-win.png",
                Arrays.asList("F7-2","G7-2","G8-1","H5-2","H8-1","I8-1","J8-1"),issues);
        // The recent-game thumbnail must not be mistaken for the active board.
        checkLive("../screenshots/study-recent.png",Collections.emptyList(),issues);
        assertTrue(issues.toString(),issues.isEmpty());
    }

    @Test public void defensiveLabelsAndForbiddenCrossesNeverTurnIntoStones() throws Exception {
        List<String> issues=new ArrayList<>();
        List<String> ends=points(SgfIO.parseGame("(;FF[4]GM[4]SZ[15]RU[renju]GN[两端成五]PL[B]AW[gh][hh][ih][jh]AB[gi][ig][hf][ej])").moves);
        List<String> trap=points(SgfIO.parseGame("(;FF[4]GM[4]SZ[15]RU[renju]GN[禁手与防守]PL[B]AB[eh][fh][gh][ih][jh][hc]AW[hd][he][hf][hg][ki][ce])").moves);
        checkLive("../screenshots/defense-tablet.png",ends,issues);
        checkLive("../screenshots/defense-phone.png",ends,issues);
        checkLive("../screenshots/defense-renju.png",trap,issues);
        checkLive("../screenshots/defense-free.png",trap,issues);
        assertTrue(issues.toString(),issues.isEmpty());
    }

    private void checkLive(String file,List<String> expected,List<String> problems) throws Exception {
        byte[] bytes=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file));
        Bitmap source=decode(bytes);
        for(int quality:new int[]{100,82,53}){
            Bitmap input=source;
            if(quality!=100){
                ByteArrayOutputStream jpeg=new ByteArrayOutputStream();
                assertTrue(source.compress(Bitmap.CompressFormat.JPEG,quality,jpeg));
                input=decode(jpeg.toByteArray());
            }
            BoardScan.Result r=BoardImage.detect(input,null);
            String result=file+" "+quality+" "+points(r.stones)+" check "+r.check;
            System.out.println(result);
            if(!expected.equals(points(r.stones)) || (quality==100 && !r.check.isEmpty())) problems.add(result);
            if(input!=source)input.recycle();
        }
        source.recycle();
    }

    @Test public void blackInkOnTransparentPaper() throws Exception {
        Bitmap png=Bitmap.createBitmap(527,527,Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c=new android.graphics.Canvas(png);
        android.graphics.Paint ink=new android.graphics.Paint();
        ink.setStrokeWidth(1);
        for(int i=0;i<15;i++) {
            int p=11+i*36;
            c.drawLine(11,p,515,p,ink);
            c.drawLine(p,11,p,515,ink);
        }
        for(int p:new int[]{0,112,224}) {
            int x=11+36*(p%15), y=11+36*(p/15);
            ink.setColor(android.graphics.Color.BLACK);
            c.drawCircle(x,y,17,ink);
            ink.setColor(android.graphics.Color.WHITE);
            if(p==112)c.drawCircle(x,y,16,ink);
        }
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        assertTrue(png.compress(Bitmap.CompressFormat.PNG,100,out));
        Bitmap read=decode(out.toByteArray());
        assertEquals(android.graphics.Color.WHITE,read.getPixel(30,30));
        BoardScan.Result result=BoardImage.detect(read,null);
        assertEquals(Arrays.asList("A15-1","H8-2","O1-1"),points(result.stones));
        assertTrue(result.check.isEmpty());
    }

    /** Test-only inputs from Commons. Third-party artwork is never packaged. */
    @Test public void outsideDiagramsIfPresent() throws Exception {
        String folder=System.getenv("GOMOKU_TEST_DIAGRAMS");
        Assume.assumeTrue(folder!=null);
        String base="BG9 BH9 BI9 WF8 WG8 BH8 WI8 WF7 BG7 BH7 BI7 WJ7 WF6 BG6 WH6 WJ6 WE5 BF5 BG5 BH5 WG4";
        String[] truth={
                "BH8 WI7 BH11",
                base,
                base+" BH12 WE11 BG11 WH11 WK11 BF10 BH10 BJ10 BE9 WF9 WJ9 BD8 WJ8 WC7 WI5 BJ5",
                base+" WE11 WG11 WH11 WK11 WM11 BF10 WG10 BH10 BI10 BJ10 WK10 BL10 WF9 WJ9 BK9 BJ8 BK7 BL6",
                null,null,"BH8 WI9","BH8 WH9"
        };
        for (int i=0;i<truth.length;i++) {
            java.io.File file=new java.io.File(folder,i+(truth[i]==null ? ".jpg" : ".png"));
            Bitmap image=decode(java.nio.file.Files.readAllBytes(file.toPath()));
            if (truth[i]==null) {
                assertThrows(IllegalArgumentException.class,()->BoardImage.detect(image,null));
                continue;
            }
            List<String> expected=new ArrayList<>();
            for(String point:truth[i].split(" ")) expected.add(point.substring(1)+(point.startsWith("B")?"-1":"-2"));
            Collections.sort(expected);
            BoardScan.Result result=BoardImage.detect(image,null);
            assertEquals(file.getName(),expected,points(result.stones));
            if(i<6)assertTrue(result.check.isEmpty());
            else assertTrue("Unnumbered opening labels should be flagged for review",result.check.size()<=3);
        }
    }

    @Test public void emptyPhotoFromUserIfPresent() {
        String path = System.getenv("GOMOKU_EMPTY_BOARD");
        Assume.assumeTrue(path != null);
        Bitmap photo = BitmapFactory.decodeFile(path);
        assertNotNull(photo);
        BoardScan.Result result = BoardImage.detect(photo,null);
        System.out.println(Arrays.toString(result.box)+" "+result.check.size());
        assertEquals(0,result.stones.size());
        assertEquals(61, Math.round(photo.getWidth()*result.box[0]),3);
        assertEquals(323, Math.round(photo.getHeight()*result.box[1]),3);
        assertEquals(460, Math.round(photo.getWidth()*result.box[2]),4);
    }

    @Test public void readFullAppScreenshotWithAnalysisAndNumbers() throws Exception {
        MainScreenTest.Screen app = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView board = app.findViewById(R.id.boardView);
        board.loadHistory(SgfIO.parse(SAMPLE));
        app.findViewById(R.id.btnStartAnalyze).performClick();
        app.callback.onAnalysisOutput(app.requests,"info move F8 visits 300 winrate 0.95 order 0 pv F8 "
                +"info move G9 visits 12 winrate 0.72 order 1 pv G9");
        Bitmap image = RenderTest.draw(RenderTest.rootOf(app),411,850,"recognition-source");
        BoardScan.Result result = BoardImage.detect(image,null);
        System.out.println(Arrays.toString(result.box)+" "+result.check.size());
        assertEquals(points(board.getMoveHistory()),points(result.stones));
        assertTrue(result.check.toString(),result.check.isEmpty());
        board.setShowNumbers(true);
        Bitmap numbered = RenderTest.draw(RenderTest.rootOf(app),411,850,"recognition-numbers");
        assertEquals(points(board.getMoveHistory()),points(BoardImage.detect(numbered,result.box).stones));
    }

    private static List<String> points(List<int[]> moves) {
        List<String> list = new ArrayList<>();
        for (int[] move : moves) list.add(Coordinates.label(move[0],move[1]) + "-" + move[2]);
        Collections.sort(list);
        return list;
    }

    private static void waitForScan(SetupActivity scan) throws Exception {
        for (int i = 0; i < 350 && !scan.findViewById(R.id.btn_recog_pick).isEnabled(); i++) {
            Thread.sleep(10);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
        assertTrue(scan.findViewById(R.id.btn_recog_pick).isEnabled());
    }

    @Test public void missingReadGrantAllowsReselectWithoutChangingTheStudy() throws Exception {
        MainScreenTest.Screen app=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView original=app.findViewById(R.id.boardView);
        original.loadHistory(SgfIO.parse(SAMPLE));
        original.review(6);
        Uri expired=Uri.parse("content://study/expired.png");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(expired,()->{
            throw new SecurityException("expired");
        });
        Intent send = new Intent(Intent.ACTION_SEND).setType("image/png");
        send.setClipData(android.content.ClipData.newRawUri("board",expired));
        app.onNewIntent(send);
        Intent routed=Shadows.shadowOf(app).getNextStartedActivityForResult().intent;
        assertEquals(0,routed.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        SetupActivity scan=Robolectric.buildActivity(SetupActivity.class,routed).setup().get();
        waitForScan(scan);
        android.widget.TextView pick=scan.findViewById(R.id.btn_recog_pick);
        assertEquals("重新选图",pick.getText().toString());
        assertFalse(scan.findViewById(R.id.btn_recog_import).isEnabled());
        pick.performClick();
        org.robolectric.shadows.ShadowActivity.IntentForResult selection=
                Shadows.shadowOf(scan).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,selection.intent.getAction());
        assertEquals("image/*",selection.intent.getType());
        byte[] bytes=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("../qa/samples/renju-07.png"));
        Uri replacement=Uri.parse("content://study/fresh.png");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(replacement,
                () -> new ByteArrayInputStream(bytes));
        scan.onActivityResult(selection.requestCode,Activity.RESULT_OK,new Intent().setData(replacement));
        waitForScan(scan);
        assertEquals("导入截图",pick.getText().toString());
        assertTrue(scan.findViewById(R.id.btn_recog_import).isEnabled());
        assertEquals(7,((BoardView)scan.findViewById(R.id.board_preview)).getFullHistory().size());
        scan.findViewById(R.id.back).performClick();
        assertEquals(6,original.getDisplayCount());
        assertEquals(12,original.getTotalCount());
    }

    @Test public void shareAmbiguousImageRejectReplacementUndoAndCancel() throws Exception {
        MainScreenTest.Screen app = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView original = app.findViewById(R.id.boardView);
        original.loadHistory(SgfIO.parse(SAMPLE));
        original.setShowNumbers(true);
        app.findViewById(R.id.btnStartAnalyze).performClick();
        app.callback.onAnalysisOutput(app.requests,"info move F8 visits 300 winrate 0.95 order 0 pv F8");
        Bitmap image = RenderTest.draw(RenderTest.rootOf(app),411,850,"setup-shared");
        BoardScan.Result plain=BoardImage.detect(image,null);
        assertEquals(points(original.getMoveHistory()),points(plain.stones));
        assertTrue(plain.check.toString(),plain.check.isEmpty());
        // The blue suggestion itself is a known overlay. Partially obscure F8
        // with a black square to exercise a genuinely unresolved intersection.
        float step=plain.box[2]*image.getWidth()/14f;
        float x=plain.box[0]*image.getWidth()+5*step, y=plain.box[1]*image.getHeight()+7*step;
        android.graphics.Canvas damaged=new android.graphics.Canvas(image);
        android.graphics.Paint ink=new android.graphics.Paint();
        ink.setColor(0xffecc891);
        damaged.drawCircle(x,y,.499f*step,ink);
        ink.setColor(android.graphics.Color.BLACK);
        damaged.drawRect(x,y,x+.35f*step,y+.35f*step,ink);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,bytes));

        Uri uri = Uri.parse("content://study/test.png");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(uri,
                () -> new ByteArrayInputStream(bytes.toByteArray()));
        app.onNewIntent(new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri));
        Intent routed = Shadows.shadowOf(app).getNextStartedActivityForResult().intent;
        assertEquals(SetupActivity.class.getName(),routed.getComponent().getClassName());
        assertEquals(uri,routed.getData());
        org.robolectric.android.controller.ActivityController<SetupActivity> controller =
                Robolectric.buildActivity(SetupActivity.class,routed).setup();
        SetupActivity scan = controller.get();
        waitForScan(scan);
        BoardView draft = scan.findViewById(R.id.board_preview);
        assertEquals(points(original.getMoveHistory()),points(draft.getFullHistory()));
        assertTrue(((android.widget.TextView)scan.findViewById(R.id.recog_status)).getText().toString().contains("F8"));
        scan.findViewById(R.id.compare).performClick();
        assertFalse(scan.findViewById(R.id.btn_recog_import).isEnabled());
        scan = controller.recreate().get();
        draft = scan.findViewById(R.id.board_preview);
        assertTrue(scan.findViewById(R.id.compare).isSelected());
        scan.findViewById(R.id.compare).performClick();

        scan.findViewById(R.id.btn_recog_pick).performClick();
        Intent picker = Shadows.shadowOf(scan).getNextStartedActivityForResult().intent;
        Uri bad = Uri.parse("content://study/corrupt.png");
        Shadows.shadowOf(scan.getContentResolver()).registerInputStreamSupplier(bad,
                () -> new ByteArrayInputStream(new byte[]{1,2,3}));
        Shadows.shadowOf(scan).receiveResult(picker,Activity.RESULT_OK,new Intent().setData(bad));
        waitForScan(scan);
        assertTrue(scan.findViewById(R.id.compare).isEnabled());
        assertTrue(((android.widget.TextView)scan.findViewById(R.id.recog_status)).getText().toString().contains("已保留原图"));
        scan.findViewById(R.id.btn_recog_import).performClick();
        android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        assertEquals(android.view.View.VISIBLE,dialog.findViewById(R.id.detail).getVisibility());
        dialog.findViewById(R.id.chooseBlack).performClick();
        assertEquals(13,draft.getFullHistory().size());
        assertEquals(12,original.getDisplayCount());
        scan.findViewById(R.id.undoSetup).performClick();
        assertTrue(((android.widget.TextView)scan.findViewById(R.id.recog_status)).getText().toString().contains("F8"));
        scan.findViewById(R.id.btn_recog_import).performClick();
        org.robolectric.shadows.ShadowDialog.getLatestDialog().findViewById(R.id.chooseEmpty).performClick();
        assertEquals(points(original.getMoveHistory()),points(draft.getFullHistory()));
        assertTrue(scan.findViewById(R.id.btn_recog_import).isEnabled());
        scan.findViewById(R.id.back).performClick();
        assertTrue(scan.isFinishing());
        Shadows.shadowOf(app).receiveResult(routed,Activity.RESULT_CANCELED,null);
        assertEquals(12,original.getDisplayCount());
        assertEquals(0,original.setupCount());
    }

    @Test public void tapAmbiguousPointStepBackAndFinishChecksBeforeImport() throws Exception {
        // A transparent diagram with two partial symbols and one complete stone.
        Bitmap png=Bitmap.createBitmap(588,588,Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c=new android.graphics.Canvas(png);
        android.graphics.Paint ink=new android.graphics.Paint();
        for(int i=0;i<15;i++) {
            int q=14+i*40;
            c.drawLine(14,q,574,q,ink);
            c.drawLine(q,14,q,574,ink);
        }
        c.drawCircle(294,294,18,ink);
        c.drawRect(214,214,228,228,ink);
        c.drawRect(374,374,388,388,ink);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        assertTrue(png.compress(Bitmap.CompressFormat.PNG,100,out));
        byte[] data=out.toByteArray();
        BoardScan.Result result=BoardImage.detect(decode(data),null);
        assertEquals(Arrays.asList(80,144),result.check);
        java.io.File file=new java.io.File("build/reports/screens/setup-questions.png");
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(),data);
        Uri uri=Uri.parse("content://study/check.png");
        Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication().getContentResolver())
                .registerInputStreamSupplier(uri,()->new ByteArrayInputStream(data));
        org.robolectric.android.controller.ActivityController<SetupActivity> control =
                Robolectric.buildActivity(SetupActivity.class,new Intent(Intent.ACTION_VIEW,uri)).setup();
        SetupActivity scan=control.get();
        waitForScan(scan);
        BoardView board=scan.findViewById(R.id.board_preview);
        board.play(9,9);
        android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertEquals(1,board.getFullHistory().size());
        assertTrue(((android.widget.TextView)d.findViewById(R.id.dialogHeading)).getText().toString().contains("J6"));
        d.findViewById(R.id.chooseWhite).performClick();
        assertEquals(2,board.getFullHistory().size());
        assertTrue(d.isShowing());
        assertTrue(((android.widget.TextView)d.findViewById(R.id.dialogHeading)).getText().toString().contains("F10"));
        d.findViewById(R.id.previousQuestion).performClick();
        assertEquals(1,board.getFullHistory().size());
        assertTrue(((android.widget.TextView)d.findViewById(R.id.dialogHeading)).getText().toString().contains("J6"));
        d.findViewById(R.id.chooseEmpty).performClick();
        scan=control.recreate().get();
        d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(d.isShowing());
        assertTrue(d.findViewById(R.id.previousQuestion).isEnabled());
        assertEquals(android.view.View.VISIBLE,d.findViewById(R.id.previousQuestion).getVisibility());
        d.findViewById(R.id.previousQuestion).performClick();
        assertTrue(((android.widget.TextView)d.findViewById(R.id.dialogHeading)).getText().toString().contains("J6"));
        d.findViewById(R.id.chooseEmpty).performClick();
        d.findViewById(R.id.chooseBlack).performClick();
        assertFalse(d.isShowing());
        assertFalse(scan.isFinishing());
        board=scan.findViewById(R.id.board_preview);
        assertEquals(Arrays.asList("F10-1","H8-1"),points(board.getFullHistory()));
        scan.findViewById(R.id.undoSetup).performClick();
        assertEquals(1,board.getFullHistory().size());
        scan.findViewById(R.id.btn_recog_import).performClick();
        org.robolectric.shadows.ShadowDialog.getLatestDialog().findViewById(R.id.chooseEmpty).performClick();
        scan.findViewById(R.id.btn_recog_import).performClick();
        assertTrue(scan.isFinishing());
        assertEquals(1,GameRecord.deserialize(Shadows.shadowOf(scan).getResultIntent().getStringExtra(SetupActivity.EXTRA_MOVES)).size());
    }

    @Test public void gridCalibrationSurvivesResizeAndFailureWithoutReplacingOriginal() throws Exception {
        MainScreenTest.Screen app=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView original=app.findViewById(R.id.boardView);
        original.loadHistory(SgfIO.parse(SAMPLE));
        Bitmap image=RenderTest.draw(RenderTest.rootOf(app),411,850,"grid-retry");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,bytes));
        Uri uri=Uri.parse("content://study/grid-retry.png");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(uri,
                ()->new ByteArrayInputStream(bytes.toByteArray()));
        org.robolectric.android.controller.ActivityController<SetupActivity> control =
                Robolectric.buildActivity(SetupActivity.class,new Intent(Intent.ACTION_VIEW,uri)).setup();
        SetupActivity scan=control.get();
        waitForScan(scan);
        scan.findViewById(R.id.adjust).performClick();
        android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        GridAdjustView grid=d.findViewById(R.id.view_roi_crop);
        grid.layout(0,0,411,850);
        float[] start=grid.selection();
        assertTrue(grid.performAccessibilityAction(R.id.goDown,null));
        assertEquals(start[1]+1f/image.getHeight(),grid.selection()[1],.00001f);
        assertTrue(grid.onKeyDown(android.view.KeyEvent.KEYCODE_MINUS,new android.view.KeyEvent(0,69)));
        assertTrue(grid.selection()[2]<start[2]);
        for (int action:new int[]{android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP}) {
            android.view.MotionEvent tap=android.view.MotionEvent.obtain(10,12,action,205,808,0);
            try { assertTrue(grid.onTouchEvent(tap)); } finally { tap.recycle(); }
        }
        float[] attempted=grid.selection();
        assertTrue(attempted[1]>start[1]+.15f);
        assertEquals(1f,attempted[1]+attempted[3],.00001f);
        scan=control.recreate().get();
        d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(d.isShowing());
        grid=d.findViewById(R.id.view_roi_crop);
        grid.layout(0,0,712,322);
        assertArrayEquals(attempted,grid.selection(),.00001f);
        d.findViewById(R.id.btn_roi_confirm).performClick();
        waitForScan(scan);
        BoardView board=scan.findViewById(R.id.board_preview);
        assertEquals(points(original.getMoveHistory()),points(board.getFullHistory()));
        assertTrue(scan.findViewById(R.id.compare).isEnabled());
        scan.findViewById(R.id.adjust).performClick();
        d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        grid=d.findViewById(R.id.view_roi_crop);
        grid.layout(0,0,411,850);
        assertArrayEquals(attempted,grid.selection(),.00001f);
        d.findViewById(R.id.btn_roi_reset).performClick();
        assertFalse(d.isShowing());
        assertEquals(points(original.getMoveHistory()),points(board.getFullHistory()));
    }

    @Test public void pickerToSetupAndExport() throws Exception {
        MainScreenTest.Screen app = Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        BoardView board = app.findViewById(R.id.boardView);
        board.loadHistory(SgfIO.parse(SAMPLE));
        Bitmap image = RenderTest.draw(RenderTest.rootOf(app),411,850,"recognition-picker");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(image.compress(Bitmap.CompressFormat.JPEG,88,bytes));
        SetupActivity scan = Robolectric.buildActivity(SetupActivity.class).setup().get();
        scan.findViewById(R.id.btn_recog_pick).performClick();
        Intent open = Shadows.shadowOf(scan).getNextStartedActivityForResult().intent;
        Uri uri = Uri.parse("content://study/test.jpg");
        Shadows.shadowOf(scan.getContentResolver()).registerInputStreamSupplier(uri, () -> new ByteArrayInputStream(bytes.toByteArray()));
        Shadows.shadowOf(scan).receiveResult(open,Activity.RESULT_OK,new Intent().setData(uri));
        BoardView preview = scan.findViewById(R.id.board_preview);
        for (int i = 0; i < 200 && !preview.hasHistory(); i++) {
            Thread.sleep(10);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
        System.out.println(((android.widget.TextView)scan.findViewById(R.id.recog_status)).getText());
        assertEquals(points(board.getMoveHistory()),points(preview.getFullHistory()));
        scan.findViewById(R.id.firstPlayer).performClick();
        scan.findViewById(R.id.btn_recog_import).performClick();
        Intent reply = Shadows.shadowOf(scan).getResultIntent();
        app.onActivityResult(1003,Activity.RESULT_OK,reply);
        assertFalse(board.isBlackTurn());
        assertEquals(12,board.setupCount());
        assertEquals(0,board.getTotalCount());
        assertTrue(board.play(2,2));
        SgfIO.Game game = RecordManager.decode(app.snapshot("setup"));
        String sgf = SgfIO.generate(game,"setup",false);
        assertTrue(sgf.contains("PL[W]"));
        assertTrue(sgf.contains(";W[cc]MN[1]"));
        assertEquals(12,SgfIO.parseGame(sgf).setup);
    }
}
