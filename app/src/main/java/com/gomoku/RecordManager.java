package com.gomoku;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Position saves never rewrite the library. */
final class RecordManager {
    private static final String AUTO = "autosave", PREVIOUS = "previous";
    private static final Object PREVIOUS_LOCK = new Object();
    private final SharedPreferences session,line,bookmark;
    private static final String BASE="base", MOVES="movesData";
    private final GameShelf shelf;
    private GameRecord last;
    private String lastUndo;
    private int lastIndex;
    private boolean lastNumbers, lastForbidden;
    private static final String CURSOR = "cursor", GENERATION = "generation";
    private long generation;

    RecordManager(Context context) {
        shelf = GameShelf.get(context);
        session = context.getSharedPreferences("gomoku_session", Context.MODE_PRIVATE);
        line = context.getSharedPreferences("gomoku_line", Context.MODE_PRIVATE);
        bookmark = context.getSharedPreferences("gomoku_bookmark", Context.MODE_PRIVATE);
    }

    static String extras(SgfIO.Game game) {
        if (!game.needsExtras()) return null;
        try {
            JSONArray lines = new JSONArray();
            for (List<int[]> line : game.alternatives) lines.put(GameRecord.serialize(line));
            JSONObject marks = new JSONObject();
            for (java.util.Map.Entry<String,java.util.Map<Integer,String>> at : game.marks.entrySet()) {
                JSONObject points = new JSONObject();
                for (java.util.Map.Entry<Integer,String> e : at.getValue().entrySet())
                    points.put(e.getKey().toString(),e.getValue());
                marks.put(at.getKey(),points);
            }
            return new JSONObject().put("marks",marks).put("lines",lines).put("notes",new JSONObject(game.notes))
                    .put("titles",game.titles.isEmpty() ? null : new JSONObject(game.titles))
                    .put("meta",new JSONObject(game.metadata)).toString();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    private static void readMap(JSONObject object, java.util.Map<String,String> out) throws JSONException {
        if (object == null) return;
        for (Iterator<String> it = object.keys(); it.hasNext();) {
            String key = it.next();
            out.put(key, object.getString(key));
        }
    }

    static SgfIO.Game decode(GameRecord r) throws JSONException {
        SgfIO.Game game = new SgfIO.Game();
        game.name = r.name;
        game.setup = r.setup;
        game.firstBlack = r.firstBlack;
        game.moves.addAll(GameRecord.deserialize(r.movesData));
        GamePosition.validate(game.moves,game.setup);
        if (r.renju != null) game.rule = r.renju ? "renju" : "freestyle";
        if (r.extras != null && !r.extras.isEmpty()) {
            JSONObject data = new JSONObject(r.extras);
            readMap(data.optJSONObject("meta"),game.metadata);
            readMap(data.optJSONObject("notes"),game.notes);
            readMap(data.optJSONObject("titles"),game.titles);
            JSONObject marks = data.optJSONObject("marks");
            if (marks != null) for (Iterator<String> it=marks.keys();it.hasNext();) {
                String key = it.next();
                JSONObject values = marks.getJSONObject(key);
                java.util.Map<Integer,String> points = new java.util.LinkedHashMap<>();
                for (Iterator<String> names=values.keys();names.hasNext();) {
                    String name = names.next();
                    int p = Integer.parseInt(name);
                    if (p < 0 || p >= 225) throw new IllegalArgumentException("标记坐标无效");
                    points.put(p,values.getString(name));
                }
                game.marks.put(key,points);
            }
            JSONArray lines = data.getJSONArray("lines");
            int count = game.moves.size();
            for (int i = 0; i < lines.length(); i++) {
                List<int[]> line = GameRecord.deserialize(lines.getString(i));
                count += line.size();
                if (i >= SgfIO.MAX_LINES - 1 || count > SgfIO.MAX_ENTRIES
                        || SgfIO.Game.prefix(game.moves,line) < game.setup) {
                    throw new IllegalArgumentException("变化分支数据无效");
                }
                GamePosition.validate(line,game.setup);
                game.alternatives.add(line);
            }
        }
        return game;
    }

    static GameRecord record(JSONObject o) throws JSONException {
        GameRecord r = new GameRecord();
        r.id = o.optString("id",null);
        r.name = o.optString("name",null);
        r.timestamp = o.optLong("timestamp",0);
        r.moveCount = o.optInt("moveCount",0);
        r.movesData = o.getString("movesData");
        if (o.has("renju")) r.renju = o.getBoolean("renju");
        r.setup = o.optInt("setup",0);
        r.index = o.optInt("currentIndex",-1);
        r.firstBlack = o.optBoolean("firstBlack",true);
        if (!o.has("firstBlack") || !o.has("moveCount")) {
            List<int[]> history = GameRecord.deserialize(r.movesData);
            if (r.setup < 0 || r.setup > history.size()) throw new IllegalArgumentException("无效摆子数量");
            if (!o.has("firstBlack"))
                r.firstBlack = history.size() > r.setup ? history.get(r.setup)[2] == 1
                        : GamePosition.guessBlack(history);
            r.moveCount = history.size() - r.setup;
        }
        if (r.index >= 0 && r.index < r.setup) r.index = -2;
        r.extras = o.optString("extra",null);
        r.report = o.optString("report",null);
        r.backupCopy = o.opt("backupOf") instanceof String;
        return r;
    }

    private static JSONObject encode(GameRecord r) throws JSONException {
        return new JSONObject().put("id",r.id).put("name",r.name).put("timestamp",r.timestamp)
                .put("movesData",r.movesData).put("moveCount",r.moveCount).put("renju",r.renju)
                .put("currentIndex",r.index).put("setup",r.setup).put("firstBlack",r.firstBlack).put("extra",r.extras).put("report",r.report);
    }

    private String current() {
        return session.getString(AUTO,null);
    }

    // Only a validated restore of the active draft can inherit its generation.
    // A previous game still needs a fresh write.
    void resumed(GameRecord record,boolean numbers,boolean forbidden,String undo) {
        if (!session.contains(AUTO)) return;
        long saved=activeGeneration();
        if (saved<=0) return;
        generation=saved;
        remember(record,numbers,forbidden,undo);
        lastIndex=record.index;
    }

    private void remember(GameRecord record,boolean numbers,boolean forbidden,String undo) {
        last=record;
        lastNumbers=numbers;
        lastForbidden=forbidden;
        lastUndo=undo;
    }

    // A line belongs to one full snapshot. The bookmark belongs to one
    // specific revision of that line. If a process stops between writes,
    // neither an older line nor an older cursor can attach to a new game.
    private long activeGeneration() {
        long base=session.getLong(GENERATION,0);
        if (base>0 && line.getLong(BASE,0)==base && line.contains(MOVES))
            return Math.max(base,line.getLong(GENERATION,0));
        return base;
    }

    private long nextGeneration() {
        long latest=Math.max(session.getLong(GENERATION,0),line.getLong(GENERATION,0));
        return Math.max(latest,bookmark.getLong(GENERATION,0))+1;
    }

    void saveSession(GameRecord r, int index, boolean numbers, boolean forbidden, String undo) {
        boolean sameStudy=last!=null && last.id==r.id && last.name==r.name
                && last.extras==r.extras && last.report==r.report && last.renju==r.renju
                && last.firstBlack==r.firstBlack && last.setup==r.setup
                && lastNumbers==numbers && lastForbidden==forbidden && undo==lastUndo;
        if (sameStudy && last.movesData==r.movesData && last.moveCount==r.moveCount) {
            if (lastIndex!=index && generation==activeGeneration())
                bookmark.edit().putLong(GENERATION,generation).putInt(CURSOR,index).apply();
        } else if (sameStudy && generation>0 && generation==activeGeneration()) {
            // On a new move, retain one complete, independently readable line.
            // Avoid re-escaping the notes, variations, reports and previous game.
            generation=nextGeneration();
            line.edit().putLong(BASE,session.getLong(GENERATION,0)).putLong(GENERATION,generation)
                    .putString(MOVES,r.movesData).putInt("moveCount",r.moveCount)
                    .putInt(CURSOR,index).apply();
            last=r;
        } else {
            try {
                String value = encode(r).put("currentIndex",index).put("showNumbers",numbers)
                        .put("showForbidden",forbidden).put("undoPruning",undo).toString();
                generation=nextGeneration();
                session.edit().putString(AUTO,value).putInt(CURSOR,index).putLong(GENERATION,generation).apply();
            } catch (JSONException e) { throw new IllegalStateException(e); }
            remember(r,numbers,forbidden,undo);
        }
        lastIndex = index;
    }

    private boolean hasLine() {
        return activeGeneration()!=session.getLong(GENERATION,0);
    }

    private int currentCursor(int fallback) {
        long saved=activeGeneration();
        if (saved>0 && saved==bookmark.getLong(GENERATION,0)) return bookmark.getInt(CURSOR,fallback);
        return (saved==session.getLong(GENERATION,0) ? session : line).getInt(CURSOR,fallback);
    }

    JSONObject readSession(boolean previous) throws JSONException {
        String json = previous ? session.getString(PREVIOUS,null) : current();
        if (json == null || json.isEmpty()) return null;
        JSONObject data = new JSONObject(json);
        if (!previous && hasLine()) {
            data.put(MOVES,line.getString(MOVES,null));
            data.put("moveCount",line.getInt("moveCount",0));
        }
        int fallback=data.optInt("currentIndex",-1);
        data.put("currentIndex",previous ? session.getInt(PREVIOUS+CURSOR,fallback) : currentCursor(fallback));
        return data;
    }

    boolean canRestore() { return session.contains(PREVIOUS); }
    void keepPrevious() {
        String json=current();
        if (json==null) return;
        synchronized (PREVIOUS_LOCK) {
            if (hasLine()) {
                // The previous game must be self-contained before reusing the line file.
                try { json=readSession(false).toString(); }
                catch (JSONException bad) { protectDamagedSession(); return; }
            }
            SharedPreferences.Editor editor=session.edit().putString(PREVIOUS,json);
            if (session.contains(CURSOR)) editor.putInt(PREVIOUS+CURSOR,currentCursor(-1));
            else editor.remove(PREVIOUS+CURSOR);
            editor.apply();
            last=null;
        }
    }

    void protectDamagedSession() {
        String json=current();
        if (json==null || session.contains("damaged")) return;
        SharedPreferences.Editor safe=session.edit().putString("damaged",json);
        if (hasLine()) safe.putString("damagedLine",line.getString(MOVES,null));
        safe.apply();
    }

    String libraryJson() { return shelf.snapshot(); }

    boolean merge(LibraryBackup.Merge plan) { return shelf.merge(plan); }

    List<GameShelf.Item> items() { return shelf.items(); }
    GameRecord load(GameShelf.Item item) throws JSONException { return shelf.load(item); }

    List<GameRecord> getAll() {
        List<GameRecord> list=new ArrayList<>();
        shelf.visit(json->{
            try {
                JSONObject row=new JSONObject(json);
                if (!row.isNull("name") && !row.isNull("id") && !row.isNull("movesData")) list.add(record(row));
            } catch (JSONException | IllegalArgumentException ignored) { /* preserve invalid rows */ }
        });
        Collections.sort(list,(a,b)->Long.compare(b.timestamp,a.timestamp));
        return list;
    }

    // Only replace the name. A stale list item must not overwrite newer moves.
    boolean rename(GameRecord record,String name) {
        String[] old=new String[1];
        if (!shelf.edit(record.id,false,row->{
            old[0]=row.getString("name");
            row.put("name",name);
        })) return false;
        updatePrevious(record.id,old[0],name);
        record.name=name;
        return true;
    }

    // A previous draft can contain branches newer than the library. Retain it
    // verbatim except for the link or a title still matching the renamed row.
    private void updatePrevious(String id,String oldName,String name) {
        String json = session.getString(PREVIOUS,null);
        if (json == null || id == null) return;
        try {
            JSONObject draft = new JSONObject(json);
            if (!id.equals(draft.optString("id",null))) return;
            if (name == null) draft.remove("id");
            else if (oldName.equals(draft.optString("name",null))) draft.put("name",name);
            else return;
            // Only the compare-and-set needs to share a lock with keepPrevious.
            // A new draft may have replaced this one while we parsed a large tree.
            String updated=draft.toString();
            synchronized (PREVIOUS_LOCK) {
                if (json.equals(session.getString(PREVIOUS,null)))
                    session.edit().putString(PREVIOUS,updated).apply();
            }
        } catch (JSONException invalid) { /* Leave the damaged draft untouched. */ }
    }

    boolean save(GameRecord record) {
        return shelf.edit(record.id,true,row->{
            // Retain unknown fields and the identity of restored copies.
            JSONObject data=encode(record);
            row.remove("extra");
            row.remove("report");
            for (Iterator<String> keys=data.keys();keys.hasNext();) {
                String key=keys.next();
                row.put(key,data.get(key));
            }
        });
    }

    boolean hasDeleted() { return shelf.hasDeleted(); }

    boolean delete(String id) {
        if (!shelf.delete(id)) return false;
        updatePrevious(id,null,null);
        return true;
    }

    boolean undoDelete() { return shelf.undo(); }
}
