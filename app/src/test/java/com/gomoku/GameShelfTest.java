package com.gomoku;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class GameShelfTest {
    private final Context context=RuntimeEnvironment.getApplication();

    private static JSONObject row(String id,String name) throws Exception {
        return new JSONObject().put("id",id).put("name",name).put("movesData","7,7,1,1;6,8,2,2")
                .put("moveCount",2).put("firstBlack",true).put("future","私有注释 ([]) \"quote\"\n🎋");
    }

    private SQLiteDatabase db() { return GameShelf.get(context).getWritableDatabase(); }

    @Test public void recentStaysLazyAndSkipsDeletedOrBrokenEntries() throws Exception {
        GameShelf shelf=GameShelf.get(context);
        assertTrue(shelf.recent().isEmpty());
        assertFalse(context.getDatabasePath("study-library.db").exists());
        RecordManager records=new RecordManager(context);
        assertTrue(records.items().isEmpty());
        for(int i=0;i<6;i++) {
            GameRecord r=new GameRecord("棋局"+i,SgfIO.parse("(;B[hh];W[gg])"));
            r.timestamp=1_900_000_000_000L+i;
            r.id="id"+i;
            assertTrue(records.save(r));
        }
        assertTrue(records.delete("id5"));
        db().execSQL("UPDATE games SET preview=NULL WHERE uid='id4'");
        List<GameShelf.Item> visible=shelf.recent();
        assertEquals(4,visible.size());
        for (int i=0;i<4;i++) assertEquals("棋局"+(3-i),visible.get(i).name);
        assertTrue(records.hasDeleted());
    }

    private void restore(String json) throws Exception {
        RecordManager manager=new RecordManager(context);
        byte[] payload=LibraryBackup.encode(json);
        assertTrue(manager.merge(LibraryBackup.plan(manager.libraryJson(),new ByteArrayInputStream(payload))));
    }

    @Test public void shelfRetainsTrashAndRenameAfterReopen() throws Exception {
        RecordManager manager=new RecordManager(context);
        GameRecord first=new GameRecord("布局",SgfIO.parse("(;B[hh];W[ii])"));
        GameRecord second=new GameRecord("实战",SgfIO.parse("(;B[cc])"));
        assertTrue(manager.save(first));
        assertTrue(manager.save(second));
        assertTrue(manager.rename(first,"开局"));
        assertTrue(manager.delete(second.id));
        GameShelf.get(context).close();
        RecordManager reopened=new RecordManager(context);
        assertTrue(reopened.hasDeleted());
        assertEquals("开局",reopened.getAll().get(0).name);
        assertTrue(reopened.undoDelete());
        assertEquals(2,reopened.getAll().size());
        assertFalse(reopened.hasDeleted());
    }

    @Test public void chunkedUtf8SurvivesRenameSaveBackupAndDeletion() throws Exception {
        StringBuilder longNote=new StringBuilder();
        while(longNote.length()<1_100_000) longNote.append("棋🟢谱测试，演变。");
        String json=new JSONArray().put(row("huge","超长").put("unrecognized",longNote))
                .put(row("next","下一份")).toString();
        assertTrue(json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>2*1024*1024);
        restore(json);
        RecordManager manager=new RecordManager(context);
        assertEquals(json,manager.libraryJson());
        assertEquals(2,manager.getAll().size());
        GameRecord r=manager.getAll().get(0);
        assertTrue(manager.rename(r,"注释 🌿"));
        assertTrue(manager.save(r));
        List<GameShelf.Item> index=manager.items();
        assertEquals(2,index.size());
        assertEquals("注释 🌿",index.get(0).name);
        assertEquals(225,index.get(0).cells.length);
        assertEquals("注释 🌿",manager.load(index.get(0)).name);
        String updated=manager.libraryJson();
        assertEquals(longNote.toString(),new JSONArray(updated).getJSONObject(0).getString("unrecognized"));
        byte[] transferred=LibraryBackup.encode(updated);
        assertTrue(manager.delete(r.id));
        assertEquals("下一份",manager.getAll().get(0).name);
        assertTrue(manager.undoDelete());
        assertEquals(2,LibraryBackup.plan(manager.libraryJson(),new ByteArrayInputStream(transferred)).skipped);
        assertEquals(longNote.toString(),new JSONArray(manager.libraryJson()).getJSONObject(1).getString("unrecognized"));
    }

    @Test public void rejectedSecondImportAndInterruptedDeleteLeaveLibraryUnchanged() throws Exception {
        RecordManager manager=new RecordManager(context);
        GameRecord first=new GameRecord("第一份",new ArrayList<>());
        GameRecord active=new GameRecord("研究",new ArrayList<>());
        assertTrue(manager.save(first));
        assertTrue(manager.save(active));
        assertTrue(manager.delete(first.id));
        String current=manager.libraryJson();
        db().execSQL("CREATE TRIGGER failed_delete BEFORE UPDATE OF seq ON games BEGIN SELECT RAISE(ABORT,'failed'); END");
        assertFalse(manager.delete(active.id));
        assertTrue(manager.hasDeleted());
        assertEquals(current,manager.libraryJson());
        db().execSQL("DROP TRIGGER failed_delete");
        byte[] incoming=LibraryBackup.encode(new JSONArray().put(row("other","另一份")).put(row("bad","模拟失败")).toString());
        LibraryBackup.Merge plan=LibraryBackup.plan(current,new ByteArrayInputStream(incoming));
        db().execSQL("CREATE TRIGGER block_one BEFORE INSERT ON games WHEN NEW.uid='bad' BEGIN SELECT RAISE(ABORT,'failed'); END");
        assertFalse(manager.merge(plan));
        assertEquals(current,manager.libraryJson());
        assertTrue(manager.hasDeleted());
        db().execSQL("DROP TRIGGER block_one");
        assertTrue(manager.merge(plan));
        assertTrue(manager.undoDelete());
        assertEquals(4,manager.getAll().size());
        assertFalse(manager.hasDeleted());
        assertEquals(first.id,new JSONArray(manager.libraryJson()).getJSONObject(3).getString("id"));
    }

    @Test public void changedTitleOfSameLengthInvalidatesBackupButCanBeRetried() throws Exception {
        RecordManager manager=new RecordManager(context);
        GameRecord active=new GameRecord("第一局",new ArrayList<>());
        assertTrue(manager.save(active));
        byte[] archive=LibraryBackup.encode("["+row("next","测试")+"]");
        LibraryBackup.Merge pending=LibraryBackup.plan(manager.libraryJson(),new ByteArrayInputStream(archive));
        assertTrue(manager.rename(active,"第二局"));
        assertEquals(pending.original.length(),manager.libraryJson().length());
        assertFalse(manager.merge(pending));
        assertEquals(1,manager.items().size());
        assertEquals("第二局",manager.items().get(0).name);
        assertTrue(manager.merge(LibraryBackup.plan(manager.libraryJson(),new ByteArrayInputStream(archive))));
        assertEquals(2,manager.items().size());
    }

    @Test public void oversizedArchiveIsRefusedBeforeLoadingBlobsAndLibraryStillWorks() {
        RecordManager manager=new RecordManager(context);
        db().execSQL("INSERT INTO games(uid,body) VALUES('oversize',zeroblob(16777216))");
        IllegalArgumentException error=assertThrows(IllegalArgumentException.class,manager::libraryJson);
        assertEquals(LibraryBackup.SIZE_ERROR,error.getMessage());
        assertTrue(manager.save(new GameRecord("仍能保存",new ArrayList<>())));
        assertEquals("仍能保存",manager.items().get(0).name);
    }

    @Test public void projectedLibraryTracksCursorPassAndNeverOpensAReusedKey() throws Exception {
        RecordManager manager=new RecordManager(context);
        GameRecord entry=new GameRecord("变化",SgfIO.parse("(;B[hh];W[];B[jj])"));
        entry.renju=true;
        entry.index=1;
        entry.report="{}";
        assertTrue(manager.save(entry));
        GameShelf.Item item=manager.items().get(0);
        assertTrue(item.renju);
        assertEquals(2,item.cursor);
        assertTrue(item.reviewed);
        assertEquals(3,item.moveCount);
        assertEquals(1,item.cells[7+7*15]);
        assertEquals(0,item.cells[9+9*15]);
        assertEquals(entry.movesData,manager.load(item).movesData);
        assertTrue(manager.delete(entry.id));
        assertTrue(manager.items().isEmpty());
        assertTrue(manager.save(new GameRecord("后来的",new ArrayList<>())));
        try {
            manager.load(item);
            fail("stale selection opened a different game");
        } catch (org.json.JSONException expected) { /* safe */ }
        assertTrue(manager.undoDelete());
        List<GameShelf.Item> current=manager.items();
        assertEquals(2,current.size());
        for (GameShelf.Item latest:current) assertNotEquals(latest.seq,item.seq);
        GameRecord newest=manager.load(current.get(0));
        assertTrue(manager.rename(newest,"编辑标题"));
        assertEquals("编辑标题",manager.items().get(0).name);
    }

    @Test public void undoCollisionKeepsBothVersionsAndUpdatesPreserveForeignFields() throws Exception {
        String initial=new JSONArray().put(row("alpha","保留")).put(row("beta","另一个")).toString();
        restore(initial);
        RecordManager records=new RecordManager(context);
        GameRecord r=records.getAll().get(0);
        r.name="研究 1";
        assertTrue(records.save(r));
        assertEquals(row("alpha","保留").getString("future"),new JSONArray(records.libraryJson()).getJSONObject(0).getString("future"));
        assertTrue(records.delete(r.id));
        byte[] restored=LibraryBackup.encode(initial);
        assertTrue(records.merge(LibraryBackup.plan(records.libraryJson(),new ByteArrayInputStream(restored))));
        assertTrue(records.undoDelete());
        JSONArray result=new JSONArray(records.libraryJson());
        assertEquals(3,result.length());
        assertEquals("保留",result.getJSONObject(1).getString("name"));
        assertEquals("研究 1",result.getJSONObject(2).getString("name"));
        assertNotEquals("alpha",result.getJSONObject(2).getString("id"));
    }
}
