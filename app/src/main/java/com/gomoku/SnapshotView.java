package com.gomoku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import java.util.List;

/** A compact rendering of the saved cursor, without a large board bitmap per row. */
public final class SnapshotView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private byte[] cells;
    private int highlighted = -1;
    private final int wood;

    public SnapshotView(Context context, AttributeSet attrs) {
        super(context,attrs);
        wood = getResources().getColor(R.color.woodLight);
    }

    static byte[] read(GameRecord r) {
        List<int[]> moves = GameRecord.deserialize(r.movesData);
        int end = r.index == -2 ? r.setup : r.index < 0 ? moves.size() : r.index+1;
        return read(moves,end);
    }

    static byte[] read(List<int[]> moves,int end) {
        byte[] out = new byte[225];
        for (int i=0;i<Math.min(end,moves.size());i++) {
            int[] m = moves.get(i);
            if (m[0] >= 0) out[m[1]*15+m[0]] = (byte)m[2];
        }
        return out;
    }

    void setCells(byte[] cells) { this.cells = cells; highlighted=-1; invalidate(); }
    void highlight(int point) { highlighted=point; invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        float width = Math.min(getWidth(),getHeight()), step = width/16.5f;
        float left = step*1.25f, right = width-left;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(wood);
        canvas.drawRoundRect(0,0,width,width,step*2,step*2,paint);
        if (cells == null) return;
        paint.setColor(0x6149371e);
        paint.setStrokeWidth(Math.max(1f,step*.075f));
        for (int i=0;i<15;i++) {
            float p = left+i*step;
            canvas.drawLine(left,p,right,p,paint);
            canvas.drawLine(p,left,p,right,paint);
        }
        for (int p=0;p<cells.length;p++) if (cells[p] != 0) {
            float x=left+p%15*step, y=left+p/15*step;
            paint.setColor(cells[p] == 1 ? 0xff15161a : 0xff937b5b);
            canvas.drawCircle(x,y,step*.5f,paint);
            if (cells[p] == 2) {
                paint.setColor(0xfffdfdfd);
                canvas.drawCircle(x,y,step*.41f,paint);
            }
        }
        if (highlighted>=0) {
            float x=left+highlighted%15*step, y=left+highlighted/15*step;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f,step*.37f));
            paint.setColor(BoardView.HINT_COLOR);
            canvas.drawCircle(x,y,step*.86f,paint);
        }
    }
}
