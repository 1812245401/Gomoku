package com.gomoku;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w1164dp-h730dp-land-mdpi")
public class BranchMapTest {
    private static void verify(SgfIO.Game game,BranchMap tree) {
        for(int i=-1;i<game.alternatives.size();i++) {
            List<int[]> line=i<0 ? game.moves : game.alternatives.get(i);
            String path=game.key(line,line.size());
            int leaf=0;
            while (!tree.rows.get(leaf).path.startsWith(path)) leaf++;
            for(int ply=0;ply<=path.length();ply++) {
                int index=tree.owner(leaf,ply);
                BranchMap.Row row=tree.rows.get(index);
                assertTrue(row.first<=ply && row.path.startsWith(path.substring(0,ply)));
                if (i<0) assertEquals(index,tree.activeRow(ply));
                if (ply==0) continue;
                int[] m=line.get(game.setup+ply-1);
                assertEquals(m[2]==1,row.black(ply));
                assertEquals(m[0]<0?-1:m[0]+m[1]*15,row.point(ply));
            }
        }
    }

    @Test public void mapHandlesSetupPassSharedEndingAndStableRowsAfterSelection() {
        SgfIO.Game game=SgfIO.parseGame("(;SZ[15]PL[W]AB[hh];W[gi](;B[hi](;W[ii])(;W[];B[oo]))"
                +"(;B[gg]C[变化]))");
        game.alternatives.add(new ArrayList<>(game.moves.subList(0,game.setup+1)));
        BranchMap tree=new BranchMap(game);
        assertEquals(3,tree.rows.size());
        verify(game,tree);
        for(int i=0;i<game.alternatives.size();i++) {
            game.select(i);
            BranchMap changed=new BranchMap(game);
            verify(game,changed);
            for(int j=0;j<tree.rows.size();j++)
                assertEquals(tree.rows.get(j).path,changed.rows.get(j).path);
        }
    }

    private static SgfIO.Game large() {
        SgfIO.Game game=new SgfIO.Game();
        int length=SgfIO.MAX_ENTRIES/SgfIO.MAX_LINES;
        for(int i=0;i<SgfIO.MAX_LINES;i++) {
            List<int[]> line=i==0?game.moves:new ArrayList<>();
            if (i!=0) game.alternatives.add(line);
            for (int j=0;j<length;j++) {
                int point=j==1?i%16:j==2?16+i/16:-1;
                line.add(new int[]{point<0?-1:point%15,point<0?-1:point/15,j%2+1,j+1});
            }
        }
        return game;
    }

    private static void layout(View map) {
        map.measure(View.MeasureSpec.makeMeasureSpec(358,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(306,View.MeasureSpec.EXACTLY));
        map.layout(0,0,358,306);
    }

    private static void send(View map,int action,long delta,int x,int y) {
        MotionEvent event=MotionEvent.obtain(200,200+delta,action,x,y,0);
        map.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void deletingANonActiveLineInvalidatesTheVisibleMapAtTheSameCursor() {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        SgfIO.Game game=SgfIO.parseGame("(;B[hh](;W[gi])(;W[gg])(;W[]C[停一手]))");
        VariationTree tree=new VariationTree(screen,null);
        int[] target={-2};
        VariationTree.Pick choose=(branch,ply)->target[0]=branch;
        tree.bind(game,1,1,choose);
        layout(tree);
        assertEquals(5,tree.getChildCount());
        java.util.BitSet removed=new java.util.BitSet();
        removed.set(0);
        game.prune(removed);
        tree.bind(game,1,1,choose);
        layout(tree);
        assertEquals(4,tree.getChildCount());
        View pass=tree.getChildAt(3);
        assertTrue(pass.getContentDescription().toString().contains("停一手"));
        assertTrue(pass.performClick());
        assertEquals(0,target[0]);
        tree.clear();
        assertEquals(0,tree.getChildCount());
    }

    @Test public void wheelAndAccessibilityScrollBothAxesWithoutChangingTheStudy() {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        VariationTree tree=new VariationTree(a,null);
        ((ViewGroup)a.findViewById(android.R.id.content)).addView(tree);
        tree.bind(large(),1,0,(branch,ply)->fail("scroll selected a move"));
        layout(tree);
        android.view.accessibility.AccessibilityNodeInfo node=tree.createAccessibilityNodeInfo();
        assertTrue(node.isScrollable());
        assertTrue(node.getActionList().contains(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT));
        assertFalse(node.getActionList().contains(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP));
        node.recycle();
        for (int modifiers:new int[]{0,android.view.KeyEvent.META_SHIFT_ON}) {
            MotionEvent.PointerProperties properties=new MotionEvent.PointerProperties();
            properties.id=0;
            properties.toolType=MotionEvent.TOOL_TYPE_MOUSE;
            MotionEvent.PointerCoords coords=new MotionEvent.PointerCoords();
            coords.setAxisValue(MotionEvent.AXIS_VSCROLL,-1);
            MotionEvent event=MotionEvent.obtain(200,210,MotionEvent.ACTION_SCROLL,1,
                    new MotionEvent.PointerProperties[]{properties},new MotionEvent.PointerCoords[]{coords},
                    modifiers,0,1,1,0,0,android.view.InputDevice.SOURCE_MOUSE,0);
            assertTrue(tree.onGenericMotionEvent(event));
            event.recycle();
        }
        assertTrue(tree.getScrollX()>0 && tree.getScrollY()>0);
        assertTrue(tree.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId(),null));
        assertTrue(tree.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId(),null));
        assertEquals(0,tree.getScrollX());
        assertEquals(0,tree.getScrollY());
        assertFalse(tree.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,null));
    }

    @Test public void panKeepsTheFocusedControlAndReusesTheWholeViewport() {
        MainScreenTest.Screen a=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        VariationTree tree=new VariationTree(a,null);
        ((ViewGroup)a.findViewById(android.R.id.content)).addView(tree);
        tree.bind(large(),1,0,(branch,ply)->{});
        layout(tree);
        int cell=tree.getChildAt(0).getWidth();
        assertTrue(cell>0);
        tree.scrollTo(10*cell,10*cell);
        layout(tree);
        java.util.Set<View> pool=new java.util.HashSet<>();
        for (int i=0;i<tree.getChildCount();i++) pool.add(tree.getChildAt(i));
        assertTrue(pool.size()>5);
        View pinned=tree.getChildAt(3);
        assertTrue(pinned.requestFocus());
        CharSequence label=pinned.getContentDescription();
        tree.scrollTo(11*cell,10*cell);
        layout(tree);
        assertSame(pinned,tree.getChildAt(2));
        assertTrue(pinned.isFocused());
        assertEquals(label,pinned.getContentDescription());
        for (int direction=0;direction<2;direction++) for(int i=0;i<=120;i++) {
            int step=direction==0?i:120-i;
            tree.scrollTo((10+step)*cell,(10+step)*cell);
            layout(tree);
            assertEquals(pool.size(),tree.getChildCount());
            for(int j=0;j<tree.getChildCount();j++) assertTrue(pool.contains(tree.getChildAt(j)));
        }
    }

    @Test public void panningBehindPinnedHeadersNeverActivatesAHiddenNode() {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        VariationTree tree=new VariationTree(screen,null);
        ((ViewGroup)screen.findViewById(android.R.id.content)).addView(tree);
        int[] hits={0};
        tree.bind(large(),1,0,(branch,ply)->hits[0]++);
        layout(tree);
        View knot=tree.getChildAt(1);
        int x=knot.getLeft()+knot.getWidth()/2;
        int header=tree.getChildAt(0).getTop();
        tree.scrollTo(0,knot.getTop()+knot.getHeight()/2-header/2);
        layout(tree);
        send(tree,MotionEvent.ACTION_DOWN,0,x,header/2);
        send(tree,MotionEvent.ACTION_UP,35,x,header/2);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(0,hits[0]);
        tree.scrollTo(0,0);
        layout(tree);
        send(tree,MotionEvent.ACTION_DOWN,70,x,knot.getTop()+knot.getHeight()/2);
        send(tree,MotionEvent.ACTION_UP,110,x,knot.getTop()+knot.getHeight()/2);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(1,hits[0]);
    }

    @Test public void largeMapsOnlyCreateVisibleButtonsAndDiagonalPanNeverPlays() {
        MainScreenTest.Screen screen=Robolectric.buildActivity(MainScreenTest.Screen.class).setup().get();
        SgfIO.Game game=large();
        int[] picked={-2,-1};
        VariationTree map=new VariationTree(screen,null);
        ((ViewGroup)screen.findViewById(android.R.id.content)).addView(map);
        VariationTree.Pick pick=(branch,ply)->{ picked[0]=branch; picked[1]=ply; };
        map.bind(game,1,0,pick);
        layout(map);
        assertTrue(map.getChildCount()>0 && map.getChildCount()<80);
        send(map,MotionEvent.ACTION_DOWN,0,256,204);
        send(map,MotionEvent.ACTION_MOVE,20,180,158);
        send(map,MotionEvent.ACTION_MOVE,46,94,84);
        send(map,MotionEvent.ACTION_UP,62,58,46);
        assertTrue(map.getScrollX()>100 && map.getScrollY()>60);
        assertEquals(-2,picked[0]);
        map.scrollTo(999999,999999);
        layout(map);
        assertTrue(map.getChildCount()<80);
        View last=map.getChildAt(map.getChildCount()-1);
        assertTrue(last.performClick());
        assertEquals(254,picked[0]);
        assertEquals(256,picked[1]);
        game.select(picked[0]);
        map.bind(game,2,256,pick);
        layout(map);
        assertTrue(map.getChildAt(map.getChildCount()-1).isSelected());
        map.bind(game,2,0,pick);
        layout(map);
        assertEquals(0,map.getScrollX());
        assertEquals(0,map.getScrollY());
        assertTrue(map.getChildAt(0).isSelected());
        assertTrue(map.getChildAt(0).performClick());
        assertEquals(-1,picked[0]);
        assertEquals(0,picked[1]);
    }
}
