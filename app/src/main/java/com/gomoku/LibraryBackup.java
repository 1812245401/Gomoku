package com.gomoku;

import android.util.JsonReader;
import android.util.JsonToken;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** One versioned gzip member with an integrity trailer and the library JSON, never the session. */
final class LibraryBackup {
    private static final byte[] HEADER = "Yiyan.Library/1\n".getBytes(StandardCharsets.US_ASCII);
    static final int LIMIT = 16 * 1024 * 1024;
    private static final int MAX_GAMES = 10000;
    static final String SIZE_ERROR = "棋谱库超出备份上限（16 MB 或 1 万份）";

    static final class Merge {
        final String original;
        final List<JSONObject> additions;
        final int added, skipped, copies;
        Merge(String original,List<JSONObject> additions,int skipped,int copies) {
            this.original=original;
            this.additions=Collections.unmodifiableList(additions);
            this.added=additions.size();
            this.skipped=skipped;
            this.copies=copies;
        }
    }

    static byte[] encode(String library) throws IOException, JSONException {
        byte[] data = bytes(library);
        if (rows(library).length()==0) throw new IllegalArgumentException("请先保存棋谱");
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(packed,16384)) {
            out.write(HEADER);
            out.write(data);
        }
        return packed.toByteArray();
    }

    private static byte[] bytes(String json) {
        if (json.length() > LIMIT) throw new IllegalArgumentException(SIZE_ERROR);
        byte[] data=json.getBytes(StandardCharsets.UTF_8);
        if (data.length > LIMIT) throw new IllegalArgumentException(SIZE_ERROR);
        return data;
    }

    private static String unpack(InputStream source) throws IOException {
        if (source==null) throw new IOException();
        try (InputStream in = new GZIPInputStream(source,16384)) {
            for (byte b : HEADER) if (in.read()!=b) throw new IOException();
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            for (int n; (n=in.read(buffer))!=-1;) {
                if (data.size()+n > LIMIT) throw new IllegalArgumentException(SIZE_ERROR);
                data.write(buffer,0,n);
            }
            // Read through EOF so gzip checks the length and CRC before any preview.
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data.toByteArray())).toString();
        }
    }

    // Bound depth and node count before handing untrusted documents to the recursive Android JSON parser.
    private static int check(JsonReader in,int depth,int left) throws IOException {
        if (depth>12 || left<=0) throw new IOException();
        JsonToken token=in.peek();
        boolean object=token==JsonToken.BEGIN_OBJECT;
        if (object || token==JsonToken.BEGIN_ARRAY) {
            if (object) in.beginObject(); else in.beginArray();
            while (in.hasNext()) {
                if (object) in.nextName();
                left=check(in,depth+1,left);
            }
            if (object) in.endObject(); else in.endArray();
        } else in.skipValue();
        return left-1;
    }

    private static void check(String text) throws IOException {
        try (JsonReader reader=new JsonReader(new StringReader(text))) {
            check(reader,0,300000);
            if (reader.peek()!=JsonToken.END_DOCUMENT) throw new IOException();
        }
    }

    private static JSONArray rows(String text) throws IOException,JSONException {
        check(text);
        JSONArray array=new JSONArray(text);
        if (array.length()>MAX_GAMES) throw new IllegalArgumentException(SIZE_ERROR);
        Set<String> ids=new HashSet<>();
        for (int i=0;i<array.length();i++) {
            JSONObject row=array.getJSONObject(i);
            if (!(row.opt("id") instanceof String) || !(row.opt("name") instanceof String)
                    || !(row.opt("movesData") instanceof String)) throw new IOException();
            GameRecord game=RecordManager.record(row);
            if (game.id.isEmpty() || !ids.add(game.id)) throw new IOException();
            if (game.extras!=null && !game.extras.isEmpty()) check(game.extras);
            RecordManager.decode(game);
            if (game.report==null || game.report.isEmpty()) continue;
            check(game.report);
            JSONObject book=new JSONObject(game.report);
            for (Iterator<String> keys=book.keys();keys.hasNext();) check(book.getString(keys.next()));
        }
        return array;
    }

    // Preserve unknown fields and intentionally separate saves, even when their moves are identical.
    private static String content(JSONObject row) throws JSONException {
        Map<String,Object> fields=new TreeMap<>();
        for (Iterator<String> keys=row.keys();keys.hasNext();) {
            String key=keys.next();
            if (!"id".equals(key) && !"backupOf".equals(key)) fields.put(key,row.get(key));
        }
        return new JSONObject(fields).toString();
    }

    static Merge plan(String original,InputStream source) throws IOException,JSONException {
        JSONArray incoming=rows(unpack(source));
        if (incoming.length()==0) throw new IOException();
        JSONArray local=rows(original);
        Map<String,JSONObject> existing=new HashMap<>();
        Map<String,Set<String>> restored=new HashMap<>();
        for (int i=0;i<local.length();i++) {
            JSONObject row=local.getJSONObject(i);
            existing.put(row.getString("id"),row);
            if (row.opt("backupOf") instanceof String) {
                String sourceId=row.getString("backupOf");
                Set<String> versions=restored.get(sourceId);
                if (versions==null) restored.put(sourceId,versions=new HashSet<>());
                versions.add(content(row));
            }
        }
        List<JSONObject> additions=new ArrayList<>();
        int size=bytes(original).length;
        int copies=0;
        for (int i=0;i<incoming.length();i++) {
            JSONObject row=incoming.getJSONObject(i);
            String id=row.getString("id");
            JSONObject previous=existing.get(id);
            Set<String> versions=restored.get(id);
            if (previous!=null && previous.toString().equals(row.toString())) continue;
            if (versions!=null && versions.contains(content(row))) continue;
            if (previous!=null) {
                if (content(previous).equals(content(row))) continue;
                row.put("backupOf",id).put("id",UUID.randomUUID().toString());
                copies++;
            }
            int count=local.length()+additions.size();
            size+=bytes(row.toString()).length+(count>0 ? 1 : 0);
            if (count>=MAX_GAMES || size>LIMIT) throw new IllegalArgumentException(SIZE_ERROR);
            additions.add(row);
        }
        return new Merge(original,additions,incoming.length()-additions.size(),copies);
    }
}
