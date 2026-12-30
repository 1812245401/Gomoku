package com.gomoku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** The opening mark uses the same two materials as the board, at illustration scale. */
public final class OpeningPair extends View {
    static Shader material(boolean dark) {
        if (dark) return new RadialGradient(-.34f,-.48f,1.54f,
                new int[]{0xff55575e,0xff35373d,0xff1b1d21,0xff111216,0xff090a0c},
                new float[]{0f,.19f,.45f,.74f,1f},Shader.TileMode.CLAMP);
        return new RadialGradient(-.32f,-.44f,1.52f,
                new int[]{0xffffffff,0xfffdfdfb,0xfff3f3f0,0xffdadad6,0xffb9b7b2},
                new float[]{0f,.22f,.55f,.83f,1f},Shader.TileMode.CLAMP);
    }

    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader black=material(true),white=material(false);
    private final Shader shadow=new RadialGradient(0,0,1.38f,
            new int[]{0x582b362f,0x452b362f,0x002b362f},new float[]{0,.51f,1},Shader.TileMode.CLAMP);
    private final Shader lines;

    public OpeningPair(Context c,AttributeSet attrs) {
        super(c,attrs);
        int line=getResources().getColor(R.color.muted)&0xffffff;
        lines=new RadialGradient(0,0,142,new int[]{line|0x49000000,line|0x2a000000,line},
                new float[]{0,.45f,1},Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        float scale=Math.min(getWidth()/290f,getHeight()/156f);
        int save=c.save();
        c.translate(getWidth()*.5f,getHeight()-Math.min(getHeight()*.5f,scale*94));
        c.scale(scale,scale);
        c.save();
        c.scale(1,.56f);
        brush.setStrokeWidth(.9f);
        brush.setShader(lines);
        for(int i=-120;i<=120;i+=30) {
            c.drawLine(-144,i,144,i,brush);
            c.drawLine(i,-144,i,144,brush);
        }
        brush.setShader(null);
        brush.setColor(getResources().getColor(R.color.muted));
        brush.setAlpha(95);
        c.scale(1,1/.56f);
        c.drawCircle(-90,-33.6f,2.1f,brush);
        c.drawCircle(90,33.6f,2.1f,brush);
        c.restore();
        brush.setAlpha(255);
        piece(c,-24,8,black);
        piece(c,24,-10,white);
        c.restoreToCount(save);
    }

    private void piece(Canvas c,float x,float y,Shader material) {
        c.save();
        c.translate(x,y);
        c.scale(31f,31f);
        brush.setShader(shadow);
        c.translate(.04f,.18f);
        c.drawCircle(0,0,1.38f,brush);
        c.translate(-.04f,-.18f);
        brush.setShader(material);
        c.drawCircle(0,0,1,brush);
        c.restore();
    }
}
