package com.gomoku;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteDatabaseCorruptException;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;

/**
 * The saved library only. A positive sequence number preserves the order in
 * exported backups. Zero is the most recent deletion, in the same transaction.
 * Sessions, preferences and unsaved drafts never depend on this database.
 */
final class GameShelf extends SQLiteOpenHelper {
    private static final String NAME="study-library.db";
    private static final int PART=128*1024;
    private static final String SELECT="SELECT seq,length(body),substr(body,1,"+PART+") FROM games WHERE ";
    private static GameShelf current;
    private final java.io.File path;

    static synchronized GameShelf get(Context context) {
        Context app=context.getApplicationContext();
        if (current==null || !current.path.equals(app.getDatabasePath(NAME))) current=new GameShelf(app);
        return current;
    }

    private GameShelf(Context app) {
        // The platform's default corruption handler can delete a damaged database.
        // Leave the file intact and let the UI report the failed operation.
        super(app,NAME,null,1,db->{throw new SQLiteDatabaseCorruptException("棋谱库不可用");});
        this.path=app.getDatabasePath(NAME);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE games(seq INTEGER PRIMARY KEY AUTOINCREMENT,uid TEXT,body BLOB NOT NULL,"+
                "title TEXT,modified INTEGER,count INTEGER,setup INTEGER,ply INTEGER,renju INTEGER,"+
                "reviewed INTEGER,copy INTEGER,preview BLOB)");
        db.execSQL("CREATE INDEX games_by_date ON games(modified DESC,seq)");
        db.execSQL("CREATE INDEX games_by_uid ON games(uid)");
    }

    @Override public void onUpgrade(SQLiteDatabase db,int from,int to) {
        throw new SQLException("暂不支持此版本的棋谱库");
    }

    /** Do not fetch annotations, full moves or analysis reports while scrolling.
     * A row number is never reused, even after deleting the last study. */
    static final class Item {
        final long seq,timestamp;
        final String name,searchName;
        final int moveCount,setup,cursor;
        final Boolean renju;
        final boolean reviewed,backupCopy;
        final byte[] cells;

        Item(Cursor c) {
            seq=c.getLong(0);
            name=c.getString(1);
            searchName=name.toLowerCase(java.util.Locale.ROOT);
            timestamp=c.getLong(2);
            moveCount=c.getInt(3);
            setup=c.getInt(4);
            cursor=c.getInt(5);
            renju=c.isNull(6) ? null : c.getInt(6)!=0;
            reviewed=c.getInt(7)!=0;
            backupCopy=c.getInt(8)!=0;
            cells=c.getBlob(9);
        }
    }

    java.util.List<Item> items() { return items(false); }

    // Arriving at an empty board must not create a library.
    java.util.List<Item> recent() {
        if (!path.isFile()) return java.util.Collections.emptyList();
        return items(true);
    }

    private java.util.List<Item> items(boolean recent) {
        java.util.List<Item> items=new java.util.ArrayList<>();
        // Keep a malformed, multi-megabyte title from overflowing CursorWindow.
        try (Cursor c=getReadableDatabase().rawQuery(
                "SELECT seq,substr(title,1,2048),modified,count,setup,ply,renju,reviewed,copy,preview "+
                        "FROM games WHERE seq>0 AND title IS NOT NULL "+
                        (recent ? "AND length(preview)=225 " : "")+
                        "ORDER BY modified DESC,seq"+(recent ? " LIMIT 4" : ""),null)) {
            while (c.moveToNext()) items.add(new Item(c));
        }
        return items;
    }

    GameRecord load(Item item) throws JSONException {
        JSONObject data=at(getReadableDatabase(),item.seq);
        if (data==null) throw new JSONException("该棋谱已移除");
        return RecordManager.record(data);
    }

    private static ContentValues values(JSONObject row) {
        String id=row.optString("id",null);
        ContentValues data=raw(id,row.toString());
        if (row.isNull("name") || row.isNull("id") || row.isNull("movesData")) return data;
        // Build the 225-byte thumbnail once per write, at the saved cursor.
        try {
            GameRecord r=RecordManager.record(row);
            data.put("title",r.name);
            data.put("modified",r.timestamp);
            data.put("count",r.moveCount);
            data.put("setup",r.setup);
            data.put("ply",r.index==-2 ? 0 : r.index<0 ? r.moveCount : r.index+1-r.setup);
            data.put("renju",r.renju);
            data.put("reviewed",r.report!=null);
            data.put("copy",r.backupCopy);
            data.put("preview",SnapshotView.read(r));
        } catch (JSONException | IllegalArgumentException invalid) {
            // Keep damaged rows in the library. A missing preview is shown as a warning.
            data.putNull("preview");
        }
        return data;
    }

    private static ContentValues raw(String id,String json) {
        ContentValues values=new ContentValues(11);
        values.put("uid",id);
        values.put("body",json.getBytes(StandardCharsets.UTF_8));
        return values;
    }

    private static void insert(SQLiteDatabase db,JSONObject row) {
        db.insertOrThrow("games",null,values(row));
    }

    // An annotated study can exceed the platform's CursorWindow size. Split
    // UTF-8 bytes in SQL, then decode once after assembling the complete row.
    private static String read(SQLiteDatabase db,Cursor row) {
        byte[] data=row.getBlob(2);
        int size=row.getInt(1);
        if (data.length<size) {
            String key=row.getString(0);
            byte[] all=new byte[size];
            int at=data.length;
            System.arraycopy(data,0,all,0,at);
            while (at<size) {
                try (Cursor c=db.rawQuery("SELECT substr(body,?,"+PART+") FROM games WHERE seq=?",
                        new String[]{Integer.toString(at+1),key})) {
                    if (!c.moveToFirst()) throw new SQLException("棋谱已改变");
                    byte[] part=c.getBlob(0);
                    if (part.length==0 || at+part.length>size) throw new SQLException("无法读取完整棋谱");
                    System.arraycopy(part,0,all,at,part.length);
                    at+=part.length;
                }
            }
            data=all;
        }
        return new String(data,StandardCharsets.UTF_8);
    }

    interface Visitor { void row(String json); }

    private static void visit(SQLiteDatabase db,Visitor visitor) {
        try (Cursor c=db.rawQuery(SELECT+"seq>0 ORDER BY seq",null)) {
            while (c.moveToNext()) visitor.row(read(db,c));
        }
    }

    void visit(Visitor visitor) { visit(getReadableDatabase(),visitor); }

    private static String snapshot(SQLiteDatabase db) {
        // A library may be larger than one transferable archive. Reject it
        // before building a large intermediate string in the worker.
        long length=DatabaseUtils.longForQuery(db,"SELECT coalesce(sum(length(body)+1),1)+1 FROM games WHERE seq>0",null);
        if (length>LibraryBackup.LIMIT) throw new IllegalArgumentException(LibraryBackup.SIZE_ERROR);
        StringBuilder rows=new StringBuilder("[");
        visit(db,s->{
            if (rows.length()>1) rows.append(',');
            rows.append(s);
        });
        return rows.append(']').toString();
    }

    String snapshot() { return snapshot(getReadableDatabase()); }

    boolean hasDeleted() {
        return DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM games WHERE seq=0",null)>0;
    }

    private interface Change { boolean write(SQLiteDatabase db) throws JSONException; }

    private boolean transaction(Change op) {
        try {
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                if (!op.write(db)) return false;
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            return true;
        } catch (SQLException | JSONException failed) { return false; }
    }

    private static long find(SQLiteDatabase db,String id) {
        return DatabaseUtils.longForQuery(db,"SELECT coalesce(min(seq),0) FROM games WHERE seq>0 AND uid=?",new String[]{id});
    }

    private static JSONObject at(SQLiteDatabase db,long key) throws JSONException {
        try (Cursor c=db.rawQuery(SELECT+"seq=?",new String[]{Long.toString(key)})) {
            return c.moveToFirst() ? new JSONObject(read(db,c)) : null;
        }
    }

    interface Edit { void apply(JSONObject row) throws JSONException; }

    boolean edit(String id,boolean create,Edit edit) {
        if (id==null || id.isEmpty()) return false;
        return transaction(db->{
            long key=find(db,id);
            if (key==0 && !create) return false;
            JSONObject row=key==0 ? new JSONObject() : at(db,key);
            if (row==null) return false;
            edit.apply(row);
            if (key==0) insert(db,row);
            else if (db.update("games",values(row),"seq=?",new String[]{Long.toString(key)})!=1)
                return false;
            return true;
        });
    }

    boolean delete(String id) {
        if (id==null) return false;
        return transaction(db->{
            long key=find(db,id);
            if (key==0) return false;
            db.delete("games","seq=0",null);
            db.execSQL("UPDATE games SET seq=0 WHERE seq=?",new Object[]{key});
            return true;
        });
    }

    boolean undo() {
        return transaction(db->{
            JSONObject row=at(db,0);
            if (row==null) return false;
            String id=row.getString("id");
            if (find(db,id)!=0) row.put("id",java.util.UUID.randomUUID().toString());
            insert(db,row);
            return db.delete("games","seq=0",null)==1;
        });
    }

    // Confirm the same snapshot the user previewed, without building another
    // full-library string or parsing all the unaffected studies in a write lock.
    private static boolean matches(SQLiteDatabase db,String original) {
        int pos=1;
        try (Cursor c=db.rawQuery(SELECT+"seq>0 ORDER BY seq",null)) {
            while (c.moveToNext()) {
                if (pos>1 && (pos>=original.length() || original.charAt(pos++)!=',')) return false;
                String json=read(db,c);
                if (!original.startsWith(json,pos)) return false;
                pos+=json.length();
            }
        }
        return pos==original.length()-1;
    }

    boolean merge(LibraryBackup.Merge plan) {
        return transaction(db->{
            if (!matches(db,plan.original)) return false;
            for (JSONObject row : plan.additions) insert(db,row);
            return true;
        });
    }
}
