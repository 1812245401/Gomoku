package com.gomoku;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Picture;
import java.io.IOException;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/** A self-contained visible position. Pending exports never persist a bitmap or hidden continuations. */
final class BoardDiagram {
    static final int SIDE=1600;
    private BoardDiagram() {}

    static String freeze(BoardView board,boolean renju,boolean numbers,Map<Integer,String> marks) {
        try {
            JSONObject labels=new JSONObject();
            for (Map.Entry<Integer,String> entry:marks.entrySet()) {
                String value=entry.getValue();
                // BoardView draws at most three UTF-16 units following "LB:".
                if (value.length()>6) value=value.substring(0,Character.isHighSurrogate(value.charAt(5))?5:6);
                labels.put(entry.getKey().toString(),value);
            }
            return new JSONObject().put("history",GameRecord.serialize(board.getMoveHistory()))
                    .put("setup",board.setupCount()).put("black",board.firstBlack())
                    .put("rule",renju).put("numbers",numbers).put("marks",labels).toString();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    // Run on the UI thread. Record a small, immutable set of vector drawing commands
    // using the actual board renderer. Retain no Activity or View on the worker.
    static Picture record(Context context,String text) throws JSONException {
        JSONObject input=new JSONObject(text), labels=input.getJSONObject("marks");
        Map<Integer,String> marks=new LinkedHashMap<>();
        for (int p=0;p<225;p++) {
            String key=Integer.toString(p);
            if (labels.has(key)) marks.put(p,labels.getString(key));
        }
        BoardView board=new BoardView(context,null);
        board.setEnabled(false);
        board.setShowForbidden(false);
        board.loadPosition(GameRecord.deserialize(input.getString("history")),input.getInt("setup"),
                input.getBoolean("black"),-1,input.getBoolean("rule"));
        board.setShowNumbers(input.getBoolean("numbers"));
        board.setMarks(marks);
        board.layout(0,0,SIDE,SIDE);
        Picture picture=new Picture();
        Canvas canvas=picture.beginRecording(SIDE,SIDE);
        try { board.draw(canvas); }
        finally { picture.endRecording(); }
        return picture;
    }

    static void write(Picture picture,OutputStream out) throws IOException {
        Bitmap target=Bitmap.createBitmap(SIDE,SIDE,Bitmap.Config.ARGB_8888);
        try {
            new Canvas(target).drawPicture(picture);
            if (!target.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException("PNG");
        } finally { target.recycle(); }
    }
}
