package com.gomoku;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class LibraryBackupTest {
    private static String legacy(String name) throws Exception {
        return new JSONObject().put("id","legacy").put("name",name).put("movesData","0,0,2;1,1,1")
                .put("timestamp",100L).put("future","保留字段").toString();
    }

    @Test public void fullStudyAndWhiteFirstReviewSurviveOfflineTransfer() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        RecordManager manager=new RecordManager(app);
        SgfIO.Game game=SgfIO.parseGame("(;PB[棋手]PL[W]AB[hh];W[aa]C[一手](;B[gg]LB[ii:A])(;B[]N[变化]))");
        GameRecord record=new GameRecord("研究 · 🌲",game.moves);
        record.setup=game.setup;
        record.moveCount=game.moves.size()-game.setup;
        record.index=1;
        record.renju=true;
        record.firstBlack=false;
        record.extras=RecordManager.extras(game);
        ReviewReport report=new ReviewReport(game.moves,game.setup,false,true,24);
        assertTrue(report.needsSearch());
        report.append(Candidate.parse("info move P1 visits 24 winrate 0.65 pv P1 pass A15").get(0));
        record.report=new ReviewBook().encode(report);
        assertTrue(manager.save(record));
        String library=manager.libraryJson();
        byte[] data=LibraryBackup.encode(library);
        LibraryBackup.Merge plan=LibraryBackup.plan("["+legacy("旧谱")+"]",new ByteArrayInputStream(data));
        assertEquals(1,plan.added);
        assertEquals(1,plan.additions.size());
        GameRecord loaded=RecordManager.record(plan.additions.get(0));
        assertEquals(record.name,loaded.name);
        assertEquals(record.index,loaded.index);
        assertEquals(record.extras,loaded.extras);
        SgfIO.Game restored=RecordManager.decode(loaded);
        assertEquals(1,restored.alternatives.size());
        assertEquals("棋手",restored.metadata.get("PB"));
        assertEquals("一手",restored.note(1));
        ReviewBook book=new ReviewBook();
        book.open(loaded.report);
        Candidate hint=book.find(restored.moves,restored.setup,false,true).suggestion(0);
        assertEquals("O1  停  A15",hint.sequence());
        assertEquals(.65f,hint.score,.0001f);
        restored.select(0);
        assertEquals("变化",restored.title(2));
        assertEquals(library,manager.libraryJson());
    }

    @Test public void twoVersionsSurviveAndRepeatedRestoreIsIdempotent() throws Exception {
        String local="["+legacy("新名称")+"]";
        byte[] incoming=LibraryBackup.encode("["+legacy("旧名称")+"]");
        LibraryBackup.Merge plan=LibraryBackup.plan(local,new ByteArrayInputStream(incoming));
        assertEquals(1,plan.copies);
        assertEquals(1,plan.added);
        RecordManager store=new RecordManager(RuntimeEnvironment.getApplication());
        assertTrue(store.merge(LibraryBackup.plan("[]",new ByteArrayInputStream(LibraryBackup.encode(local)))));
        assertTrue(store.merge(plan));
        String saved=store.libraryJson();
        JSONArray rows=new JSONArray(saved);
        assertEquals("新名称",rows.getJSONObject(0).getString("name"));
        assertEquals("旧名称",rows.getJSONObject(1).getString("name"));
        assertEquals("保留字段",rows.getJSONObject(1).getString("future"));
        assertNotEquals("legacy",rows.getJSONObject(1).getString("id"));
        assertFalse(RecordManager.record(rows.getJSONObject(1)).firstBlack);
        assertTrue(RecordManager.record(rows.getJSONObject(1)).backupCopy);
        assertFalse(RecordManager.record(rows.getJSONObject(0)).backupCopy);
        assertEquals("legacy",rows.getJSONObject(1).getString("backupOf"));
        LibraryBackup.Merge again=LibraryBackup.plan(saved,new ByteArrayInputStream(incoming));
        assertEquals(1,again.skipped);
        assertEquals(0,again.added);
        assertTrue(again.additions.isEmpty());
        assertEquals(saved,store.libraryJson());
        rows.remove(0);
        assertEquals(0,LibraryBackup.plan(rows.toString(),new ByteArrayInputStream(incoming)).added);
        JSONObject twin=new JSONObject(legacy("旧名称")).put("id","distinct");
        String withTwin="["+legacy("新名称")+","+twin+"]";
        assertEquals(1,LibraryBackup.plan(withTwin,new ByteArrayInputStream(incoming)).added);
    }

    @Test public void confirmationRejectsAStalePreviewAndDoesNotTouchTrashOrDraft() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        RecordManager manager=new RecordManager(app);
        GameRecord scratch=new GameRecord("临时",SgfIO.parse("(;B[hh])"));
        manager.saveSession(scratch,0,true,true,null);
        manager.save(scratch);
        assertTrue(manager.delete(scratch.id));
        byte[] data=LibraryBackup.encode("["+legacy("外部")+"]");
        LibraryBackup.Merge pending=LibraryBackup.plan(manager.libraryJson(),new ByteArrayInputStream(data));
        assertTrue(manager.save(new GameRecord("不同棋谱",SgfIO.parse("(;B[gg])"))));
        assertFalse(manager.merge(pending));
        assertEquals("不同棋谱",manager.getAll().get(0).name);
        assertTrue(manager.merge(LibraryBackup.plan(manager.libraryJson(),new ByteArrayInputStream(data))));
        assertTrue(manager.hasDeleted());
        assertEquals("临时",manager.readSession(false).getString("name"));
        assertTrue(manager.undoDelete());
        assertEquals(3,manager.getAll().size());
    }

    private static byte[] custom(String body) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try (GZIPOutputStream stream=new GZIPOutputStream(out)) {
            stream.write(("Yiyan.Library/1\n"+body).getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    @Test public void damagedDuplicateOrMaliciousRowsAreRejectedBeforeMerge() throws Exception {
        String first=legacy("完整");
        String invalid=new JSONObject(legacy("坏数据")).put("id","other").put("movesData","1,1,1;1,1,2").toString();
        byte[] ok=LibraryBackup.encode("["+first+"]");
        byte[] tampered=ok.clone();
        tampered[tampered.length-8]^=1;
        for (byte[] bad : new byte[][]{Arrays.copyOf(ok,ok.length-1),tampered,custom("["+first+","+invalid+"]"),
                custom("["+first+","+first+"]"),custom("["+first+"] trailing"),custom("[]"),
                custom("["+new JSONObject(first).put("extra","[".repeat(6000)+"]".repeat(6000))+"]"),
                custom("["+new JSONObject(first).put("report","{\"x\":\"[[[[[[[[[[[[[[[[[0\"}")+"]")}) {
            assertThrows(Exception.class,()->LibraryBackup.plan("[]",new ByteArrayInputStream(bad)));
        }
        assertThrows(Exception.class,()->LibraryBackup.plan("[",new ByteArrayInputStream(ok)));
    }

    @Test public void oversizedCompressedInputIsBoundedAfterInflation() throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try (GZIPOutputStream stream=new GZIPOutputStream(out)) {
            stream.write("Yiyan.Library/1\n".getBytes(StandardCharsets.UTF_8));
            byte[] block=new byte[32768];
            for(int i=0;i<=512;i++) stream.write(block);
        }
        assertTrue(out.size()<30000);
        assertThrows(IllegalArgumentException.class,
                ()->LibraryBackup.plan("[]",new ByteArrayInputStream(out.toByteArray())));
    }
}
