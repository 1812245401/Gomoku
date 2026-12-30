package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Only user annotations and a selected review point have a row of their own. */
public final class PositionSummary extends LinearLayout {
    private TextView heading, detail, action;
    private ImageView icon;
    private boolean available, comparing, populated;
    private int glyph;

    public PositionSummary(Context context, AttributeSet attrs) { super(context,attrs); }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        heading=findViewById(R.id.summaryTitle);
        detail=findViewById(R.id.summaryDetail);
        action=findViewById(R.id.summaryAction);
        icon=findViewById(R.id.summaryIcon);
    }

    boolean comparing() { return comparing; }

    void setAvailable(boolean value) {
        available=value;
        setVisibility(available && populated ? VISIBLE : GONE);
    }

    void bind(SgfIO.Game game,int ply,String title,String comment,int marks,int best) {
        comparing=best>=0;
        populated=comparing || title!=null || comment!=null || marks>0;
        setAvailable(available);
        if (!populated) return;
        int nextGlyph=comparing ? R.drawable.ic_replay : R.drawable.ic_notes;
        if (glyph!=nextGlyph) {
            glyph=nextGlyph;
            icon.setImageResource(glyph);
        }
        if (comparing) {
            int index=game.setup+ply;
            String point=Coordinates.label(best%15,best/15);
            String caption="推荐 "+point;
            if (index<game.moves.size()) {
                String actual=label(game.moves.get(index));
                caption=actual.equals(point) ? "实战 "+actual+"，符合推荐" : "实战 "+actual+"　"+caption;
            }
            UiTheme.update(heading,"第 "+(ply+1)+" 手 · "+(index<game.moves.size() ? "走法对照" : "下一手建议"));
            UiTheme.update(detail,caption);
            UiTheme.update(action,getResources().getString(R.string.variation));
        } else {
            String where;
            if (ply==0) where=getResources().getString(R.string.opening);
            else {
                int[] move=game.moves.get(game.setup+ply-1);
                where=getResources().getString(R.string.note_location,ply,(move[2]==1 ? "黑 " : "白 ")+label(move));
            }
            UiTheme.update(heading,title==null ? where : snippet(title));
            UiTheme.update(detail,comment!=null ? snippet(comment) :
                    marks>0 ? getResources().getString(R.string.annotated_point,marks) : where);
            UiTheme.update(action,getResources().getString(R.string.open_note));
        }
    }

    private String label(int[] move) {
        return move[0]<0 ? getResources().getString(R.string.pass) : Coordinates.label(move[0],move[1]);
    }

    private static String snippet(String text) {
        int end=Math.min(84,text.length());
        if (end>0 && Character.isHighSurrogate(text.charAt(end-1))) end--;
        return text.substring(0,end).replace('\n',' ').replace('\r',' ');
    }
}
