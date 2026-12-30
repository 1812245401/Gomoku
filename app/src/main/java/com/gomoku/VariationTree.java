package com.gomoku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.OverScroller;
import java.util.ArrayDeque;

/** A small, two-axis viewport. Each visible move is a real, focusable Android control. */
public final class VariationTree extends ViewGroup {
    interface Pick { void move(int branch,int ply); }

    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader black=OpeningPair.material(true), white=OpeningPair.material(false);
    private final Path link=new Path();
    private final int muted,ink,accent,line,halo;
    private final float density;
    private final int slop,limit,head,unit;
    private final OverScroller fling;
    private final ArrayDeque<Knot> spare=new ArrayDeque<>();
    private VelocityTracker velocity;
    private float startX,startY;
    private int originX,originY;
    private boolean dragging,focus;
    private int cursor,rowAtCursor,dx,dy,pad,leaves;
    private BranchMap map;
    private Pick choose;
    private long generation=-1;
    private int firstCol=-1,firstRow=-1;
    private int headerFrom=-1;
    private String[] headers;

    public VariationTree(Context context,AttributeSet attrs) {
        super(context,attrs);
        setWillNotDraw(false);
        density=getResources().getDisplayMetrics().density;
        ViewConfiguration cfg=ViewConfiguration.get(context);
        slop=cfg.getScaledTouchSlop();
        limit=cfg.getScaledMaximumFlingVelocity();
        muted=color(R.color.muted);
        ink=color(R.color.ink);
        accent=color(R.color.accent);
        line=color(R.color.rail);
        halo=color(R.color.soft);
        unit=dp(56);
        head=dp(24);
        fling=new OverScroller(context);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setHorizontalScrollBarEnabled(true);
        setVerticalScrollBarEnabled(true);
    }

    private int dp(int dp) { return Math.round(dp*density); }
    private int color(int res) { return getResources().getColor(res); }

    void clear() {
        if (map==null) return;
        map=null;
        choose=null;
        fling.forceFinished(true);
        removeAllViews();
        spare.clear();
        scrollTo(0,0);
    }

    void bind(SgfIO.Game game,long revision,int ply,Pick pick) {
        choose=pick;
        // Pruning an alternate leaf leaves the board revision and cursor alone.
        if (generation!=revision || map==null || leaves!=game.alternatives.size()) {
            map=new BranchMap(game);
            generation=revision;
            leaves=game.alternatives.size();
        } else if (cursor==ply) return;
        cursor=ply;
        rowAtCursor=map.activeRow(ply);
        focus=true;
        fling.forceFinished(true);
        requestLayout();
        invalidate();
    }

    private int x(int ply) { return pad+ply*dx+dx/2; }
    private int y(int row) { return head+row*dy+dy/2; }
    private int maxX() { return map==null ? 0 : Math.max(0,2*pad+(map.last+1)*dx-getWidth()); }
    private int maxY() { return map==null ? 0 : Math.max(0,head+map.rows.size()*dy-getHeight()); }

    @Override protected int computeHorizontalScrollRange() { return getWidth()+maxX(); }
    @Override protected int computeVerticalScrollRange() { return getHeight()+maxY(); }

    private int reveal(int center,int step,int start,int size) {
        if (center-step/2>=start && center+step/2<=start+size) return start;
        return center-size/2;
    }

    @Override protected void onMeasure(int w,int h) {
        setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        if (map==null || r==l || b==t) return;
        int width=r-l, height=b-t;
        dx=Math.max(unit,Math.min(dp(76),width/(map.last+1)));
        pad=Math.max(0,(width-dx*(map.last+1))/2);
        dy=Math.max(unit,Math.min(dp(70),(height-head)/map.rows.size()));
        if (focus || changed) {
            focus=false;
            scrollTo(reveal(x(cursor),dx,getScrollX(),width),
                    reveal(y(rowAtCursor)-head,dy,getScrollY(),height-head));
        }
        firstCol=Math.max(0,(getScrollX()-pad)/dx);
        firstRow=getScrollY()/dy;
        int visible=width/dx+3;
        if (headers==null || headers.length!=visible) {
            headers=new String[visible];
            headerFrom=-1;
        }
        if (headerFrom!=firstCol) {
            headerFrom=firstCol;
            for(int i=0;i<visible;i++) headers[i]=Integer.toString(firstCol+i);
        }
        int from=Math.max(0,firstCol-1);
        int to=(getScrollX()+width+dx-1-pad)/dx;
        int bottom=Math.min(map.rows.size()-1,(getScrollY()+height+dy-1-head)/dy);
        // Retain the same Android control for moves that stay on screen. A one-column
        // pan should only bind the incoming edge and preserve keyboard focus.
        for (int i=getChildCount()-1;i>=0;i--) {
            Knot k=(Knot)getChildAt(i);
            if (k.lane>=firstRow && k.lane<=bottom && k.ply>=from && k.ply<=to
                    && k.source==map.rows.get(k.lane)) continue;
            k.cancelPendingInputEvents();
            k.setPressed(false);
            removeViewInLayout(k);
            k.source=null;
            spare.addLast(k);
        }
        int index=0;
        for (int row=firstRow;row<=bottom;row++) {
            BranchMap.Row lane=map.rows.get(row);
            int start=Math.max(lane.first,from);
            for (int i=start;i<=lane.path.length() && i<=to;i++) {
                Knot knot=(Knot)getChildAt(index);
                if (knot==null || knot.lane!=row || knot.ply!=i) {
                    knot=obtainKnot();
                    addViewInLayout(knot,index,knot.getLayoutParams(),true);
                }
                knot.bind(row,i);
                int left=x(i)-unit/2,top=y(row)-unit/2;
                knot.layout(left,top,left+unit,top+unit);
                index++;
            }
        }
    }

    private Knot obtainKnot() {
        Knot knot=spare.pollFirst();
        if (knot!=null) return knot;
        knot=new Knot();
        knot.setLayoutParams(new LayoutParams(unit,unit));
        int spec=MeasureSpec.makeMeasureSpec(unit,MeasureSpec.EXACTLY);
        knot.measure(spec,spec);
        return knot;
    }

    @Override public void scrollTo(int sx,int sy) {
        super.scrollTo(Math.max(0,Math.min(sx,maxX())),Math.max(0,Math.min(sy,maxY())));
        if (dx>0 && !isInLayout() && (Math.max(0,(getScrollX()-pad)/dx)!=firstCol || getScrollY()/dy!=firstRow))
            requestLayout();
        invalidate();
    }

    private void stroke(boolean selected) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(selected ? accent : line);
        paint.setStrokeWidth(density*(selected ? 2.1f : 1.6f));
    }

    private void edges(Canvas canvas,boolean selected) {
        // A fork can start above the viewport and join the current row within it.
        int right=getScrollX()+getWidth(),bottom=getScrollY()+getHeight();
        stroke(selected);
        for(int n=0;n<map.rows.size();n++) {
            BranchMap.Row row=map.rows.get(n);
            int py=y(n), start=row.first;
            if (py<getScrollY()+head) continue;
            int end=selected ? Math.min(cursor,row.common) : row.path.length();
            if (end<start || x(end)<getScrollX() || x(Math.max(0,start-1))>right) continue;
            if (start>0 && y(row.parent)<=bottom) {
                float ox=x(start-1),oy=y(row.parent),mx=ox+dx*.5f;
                float bend=dx*.21f;
                link.rewind();
                link.moveTo(ox,oy);
                link.lineTo(mx-bend,oy);
                link.quadTo(mx,oy,mx,oy+bend);
                link.lineTo(mx,py-bend);
                link.quadTo(mx,py,mx+bend,py);
                link.lineTo(x(start),py);
                canvas.drawPath(link,paint);
            }
            if (py<=bottom && end>start)
                canvas.drawLine(x(start),py,x(end),py,paint);
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (map==null || dx==0 || headers==null) return;
        int left=getScrollX(), top=getScrollY();
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(11*density);
        paint.setTypeface(Typeface.DEFAULT);
        for (int i=Math.max(1,firstCol);i<=map.last && i<headerFrom+headers.length && x(i)-dx/2<left+getWidth();i++) {
            paint.setColor(i==cursor ? accent : muted);
            canvas.drawText(headers[i-headerFrom],x(i),top+head*.7f,paint);
        }
        canvas.save();
        canvas.clipRect(left,top+head,left+getWidth(),top+getHeight());
        edges(canvas,false);
        edges(canvas,true);
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    private final class Knot extends View {
        private String name;
        private int lane,ply,branch;
        private BranchMap.Row source;
        private boolean dark,selected;

        Knot() {
            super(VariationTree.this.getContext());
            setFocusable(true);
            setOnClickListener(v->{
                if (choose!=null && source!=null && lane<map.rows.size() && map.rows.get(lane)==source)
                    choose.move(branch,ply);
            });
        }

        @Override public CharSequence getAccessibilityClassName() { return "android.widget.Button"; }

        void bind(int row,int index) {
            BranchMap.Row path=map.rows.get(row);
            boolean current=cursor==index && rowAtCursor==row;
            if (source==path && ply==index && selected==current) return;
            source=path;
            lane=row;
            branch=path.common>=index ? -1 : path.branch;
            ply=index;
            selected=current;
            setSelected(selected);
            dark=ply>0 && path.black(ply);
            int point=ply==0 ? -1 : path.point(ply);
            name=ply==0 ? "开局" : point<0 ? "停" : Coordinates.label(point%15,point/15);
            setContentDescription(ply==0 ? name : "第 "+ply+" 手，"+(dark?"黑 ":"白 ")
                    +(point<0 ? "停一手" : name)+(branch<0?"，当前线路":"，变化"));
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float x=getWidth()*.5f,y=getHeight()*.5f,r=19*density;
            if (isPressed()) r*=.91f;
            if (selected || isFocused()) {
                stroke(true);
                c.drawCircle(x,y,r+4*density,paint);
            }
            paint.setStyle(Paint.Style.FILL);
            if (ply==0) {
                paint.setColor(halo);
                c.drawCircle(x,y,r,paint);
            } else {
                c.save();
                c.translate(x,y);
                c.scale(r,r);
                paint.setColor(0x25433621);
                c.drawCircle(.04f,.09f,1.02f,paint);
                paint.setColor(0xffffffff);
                paint.setShader(dark ? black : white);
                c.drawCircle(0,0,1,paint);
                paint.setShader(null);
                c.restore();
                if (!dark) {
                    paint.setColor(0x454f5e5a);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(density*.8f);
                    c.drawCircle(x,y,r,paint);
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(12*density);
            paint.setColor(dark ? 0xffffffff : ply==0 ? ink : 0xff171d1b);
            c.drawText(name,x,y-(paint.ascent()+paint.descent())*.5f,paint);
        }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int action=e.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) {
            dragging=!fling.isFinished();
            fling.forceFinished(true);
            originX=getScrollX(); originY=getScrollY();
            startX=e.getX(); startY=e.getY();
            if (velocity==null) velocity=VelocityTracker.obtain(); else velocity.clear();
            velocity.addMovement(e);
            getParent().requestDisallowInterceptTouchEvent(true);
            // Canvas clipping does not affect hit testing. Never pass taps on
            // the pinned move numbers through to a partly covered stone.
            if (e.getY()<head) return true;
        } else if (action==MotionEvent.ACTION_MOVE && !dragging) {
            dragging=Math.abs(startX-e.getX())>slop || Math.abs(startY-e.getY())>slop;
        }
        return dragging;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (velocity==null) return false;
        velocity.addMovement(e);
        if (e.getActionMasked()==MotionEvent.ACTION_MOVE) {
            if (!dragging && Math.abs(startX-e.getX())<=slop && Math.abs(startY-e.getY())<=slop) return true;
            dragging=true;
            scrollTo(originX+Math.round(startX-e.getX()),originY+Math.round(startY-e.getY()));
        } else if (e.getActionMasked()==MotionEvent.ACTION_UP && dragging) {
            velocity.computeCurrentVelocity(1000,limit);
            fling.fling(getScrollX(),getScrollY(),-(int)velocity.getXVelocity(),-(int)velocity.getYVelocity(),
                    0,maxX(),0,maxY());
            postInvalidateOnAnimation();
        }
        return true;
    }

    // A wheel normally moves down the branch list. Shift or a horizontal
    // wheel follows the moves, as does a vertical wheel on a single line.
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked()==MotionEvent.ACTION_SCROLL && map!=null) {
            float horizontal=e.getAxisValue(MotionEvent.AXIS_HSCROLL);
            float vertical=-e.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if ((maxY()==0 || (e.getMetaState() & android.view.KeyEvent.META_SHIFT_ON)!=0) && maxX()>0) {
                horizontal+=vertical;
                vertical=0;
            }
            if (pan(Math.round(dx*horizontal),Math.round(dy*vertical))) return true;
        }
        return super.onGenericMotionEvent(e);
    }

    private boolean pan(int byX,int byY) {
        int x=getScrollX(),y=getScrollY();
        fling.forceFinished(true);
        scrollTo(x+byX,y+byY);
        return x!=getScrollX() || y!=getScrollY();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(node);
        node.setScrollable(maxX()>0 || maxY()>0);
        if (Build.VERSION.SDK_INT>=23) {
            if (getScrollX()>0) node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT);
            if (getScrollX()<maxX()) node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT);
            if (getScrollY()>0) node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP);
            if (getScrollY()<maxY()) node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN);
        } else {
            if (getScrollY()<maxY() || getScrollX()<maxX()) node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            if (getScrollY()>0 || getScrollX()>0) node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override public boolean performAccessibilityAction(int action,android.os.Bundle args) {
        int w=Math.max(unit,getWidth()-dx),h=Math.max(unit,getHeight()-dy-head);
        if (Build.VERSION.SDK_INT>=23) {
            if (action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId()) return pan(-w,0);
            if (action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId()) return pan(w,0);
            if (action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId()) return pan(0,-h);
            if (action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId()) return pan(0,h);
        }
        if (action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return pan(w,0) || pan(0,h);
        if (action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return pan(-w,0) || pan(0,-h);
        return super.performAccessibilityAction(action,args);
    }

    @Override public void computeScroll() {
        if (fling.computeScrollOffset()) {
            scrollTo(fling.getCurrX(),fling.getCurrY());
            postInvalidateOnAnimation();
        }
    }

    @Override protected void onDetachedFromWindow() {
        fling.forceFinished(true);
        if (velocity!=null) { velocity.recycle(); velocity=null; }
        super.onDetachedFromWindow();
    }
}
