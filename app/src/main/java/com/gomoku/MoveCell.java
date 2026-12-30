package com.gomoku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** One move, one touch target. Neither the badge nor the coordinate needs a text layout. */
final class MoveCell extends View {
    private final Paint digit=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink,accent,diameter,gap,pointWidth;
    private final float numberSize,pointSize;
    private Drawable stone;
    private String number,point;
    private int ply,x,y,color;

    MoveCell(Context context) {
        super(context);
        diameter=UiTheme.dp(context,26);
        gap=UiTheme.dp(context,6);
        pointWidth=UiTheme.dp(context,38);
        numberSize=sp(12);
        pointSize=sp(15);
        ink=getResources().getColor(R.color.ink);
        accent=getResources().getColor(R.color.accent);
        digit.setTextAlign(Paint.Align.CENTER);
        digit.setFontFeatureSettings("tnum");
        label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        setBackgroundResource(R.drawable.bg_menu);
    }

    private float sp(int value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,getResources().getDisplayMetrics());
    }

    int ply() { return ply; }

    void bind(int[] move,int index,boolean active) {
        highlight(active);
        if (ply==index+1 && x==move[0] && y==move[1] && color==move[2]) return;
        ply=index+1;
        number=Integer.toString(ply);
        x=move[0];
        y=move[1];
        point=x<0 ? "停" : Coordinates.label(x,y);
        if (color!=move[2]) {
            color=move[2];
            stone=getContext().getDrawable(color==1 ? R.drawable.bg_stone_black : R.drawable.bg_stone_white);
            digit.setColor(color==1 ? 0xffffffff : 0xff17171b);
        }
        setContentDescription("第 "+ply+" 手，"+(color==1 ? "黑" : "白")+point);
        invalidate();
    }

    void highlight(boolean active) {
        if (active==isActivated()) return;
        setActivated(active);
        setBackgroundResource(active ? R.drawable.bg_selected_ply : R.drawable.bg_menu);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setSelected(isActivated());
    }

    private static void fit(Paint p,String text,float size,int width,int height) {
        p.setTextSize(size);
        float scale=Math.min(width/Math.max(1f,p.measureText(text)),height/(p.descent()-p.ascent()));
        if (scale<1) p.setTextSize(Math.max(1,size*scale));
    }

    @Override protected void onDraw(Canvas canvas) {
        if (stone==null) return;
        int side=ply>=1000 ? diameter+gap : diameter;
        int left=Math.max(0,(getWidth()-side-gap-pointWidth)/2);
        int cy=getHeight()/2,top=cy-side/2;
        stone.setBounds(left,top,left+side,top+side);
        stone.draw(canvas);
        fit(digit,number,numberSize,side-gap,side-gap);
        canvas.drawText(number,left+side*.5f,cy-(digit.ascent()+digit.descent())*.5f,digit);
        int start=left+side+gap;
        fit(label,point,pointSize,Math.min(pointWidth,getWidth()-start),getHeight()-gap);
        label.setColor(isActivated() ? accent : ink);
        canvas.drawText(point,start,cy-(label.ascent()+label.descent())*.5f,label);
    }
}
