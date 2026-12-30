package com.gomoku;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** The unmodified source, centered on a single disputed point. */
public final class PointPreview extends View {
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();
    private Bitmap source;
    private int point;
    private float[] grid;

    public PointPreview(Context context,AttributeSet attrs) { super(context,attrs); setClipToOutline(true); }

    void bind(Bitmap source,float[] grid,int p) {
        this.source = source;
        this.grid = grid;
        this.point = p;
        setVisibility(source==null || grid==null ? GONE : VISIBLE);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if(source==null || grid==null)return;
        float cell=Math.min(getWidth()/3.3f,getHeight()/2.45f);
        float w=cell*14/grid[2],h=cell*14/grid[3],cx=getWidth()*.5f,cy=getHeight()*.5f;
        float x=cx-w*grid[0]-cell*(point%15), y=cy-h*grid[1]-cell*(point/15);
        area.set(x,y,x+w,y+h);
        paint.setColor(0xffffffff);
        paint.setStyle(Paint.Style.FILL);
        c.drawBitmap(source,null,area,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xffffffff);
        paint.setStrokeWidth(cell*.091f);
        c.drawCircle(cx,cy,.54f*cell,paint);
        paint.setColor(BoardView.HINT_COLOR);
        paint.setStrokeWidth(cell*.048f);
        c.drawCircle(cx,cy,.54f*cell,paint);
    }
}
