package com.gomoku;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class PositionIndexTest {
    @Test public void immediateWinScanHonorsLineEndsDiagonalsAndOverlines() {
        for (int side=1;side<=2;side++) {
            GamePosition g=new GamePosition();
            for(int x:new int[]{0,1,2,4,5})g.edit(x,0,side);
            g.firstBlack=side==1;
            assertEquals(3,BoardResult.nextWin(g,false,null,0));
            assertEquals(-1,BoardResult.nextWin(g,false,null,4));
            assertEquals(side==2,BoardResult.completes(g.board,3,side,true));
            if (side==2) assertEquals(3,BoardResult.nextWin(g,true,null,0));
        }
        for (int dx:new int[]{-1,0,1}) {
            GamePosition g=new GamePosition();
            for (int y=0;y<4;y++) g.edit(7+y*dx,y,1);
            int p=4*15+7+4*dx;
            assertEquals(p,BoardResult.nextWin(g,false,null,0));
            assertEquals(-1,BoardResult.nextWin(g,false,null,p+1));
            assertEquals(4,g.stoneCount());
            assertTrue(g.edit(7+4*dx,4,2));
            assertEquals(-1,BoardResult.nextWin(g,false,null,0));
        }
    }

    @Test public void allOpenFoursHaveARealReplyInBothDirections() {
        // Every pair of empty endpoints of a four, in both colors.
        int cases=0;
        for (int[] d:new int[][]{{1,0},{0,1},{1,1},{1,-1}}) {
            for (int x=0;x<15;x++) for (int y=0;y<15;y++) {
                int endX=x+5*d[0],endY=y+5*d[1];
                if (endX>=15 || endY<0 || endY>=15) continue;
                int a=y*15+x,b=endY*15+endX;
                for (int side=1;side<=2;side++) {
                    GamePosition g=new GamePosition();
                    for(int i=1;i<=4;i++) g.edit(x+i*d[0],y+i*d[1],side);
                    g.firstBlack=side==2;
                    byte[] before=g.board.clone();
                    ForcingMoves t=ForcingMoves.find(g,false,null);
                    assertEquals(2,t.threats);
                    assertEquals(2,t.lines.size());
                    for (int p:new int[]{a,b}) {
                        Candidate c=t.example(p);
                        assertTrue(c.refuted());
                        assertArrayEquals(new int[]{p,p==a ? b:a},c.variation);
                        assertEquals(0,c.visits);
                        GamePosition trial=new GamePosition();
                        trial.load(g.entries,g.setup,g.firstBlack);
                        BoardResult result=new BoardResult();
                        for (int v:c.variation) {
                            assertEquals(BoardResult.NONE,result.code);
                            assertTrue(trial.play(v%15,v/15));
                            result.check(trial,false);
                        }
                        assertEquals(side,result.code);
                    }
                    assertArrayEquals(before,g.board);
                    assertTrue(g.edit(x,y,3-side));
                    t=ForcingMoves.find(g,false,null);
                    assertTrue(t.mustBlock());
                    assertFalse(t.solved());
                    assertEquals(b,t.point);
                    cases++;
                }
            }
        }
        assertEquals(1000,cases);
    }

    @Test public void crossingThreatsShareOneBlockAndOwnWinTakesPriority() {
        GamePosition g=new GamePosition();
        for(int n:new int[]{5,6,8,9}) {
            g.edit(7,n,2);
            g.edit(n,7,2);
        }
        ForcingMoves t=ForcingMoves.find(g,false,null);
        assertTrue(t.mustBlock());
        assertEquals("H8",t.label());
        g.edit(7,7,1);
        assertSame(ForcingMoves.QUIET,ForcingMoves.find(g,false,null));
        for (int i=5;i<=8;i++) {
            g.edit(i,2,2);
            g.edit(i,4,2);
        }
        t=ForcingMoves.find(g,false,null);
        // Two open rows and a vertical gap at H12 yield five distinct ends.
        assertEquals(5,t.threats);
        java.util.Set<String> ends=new java.util.HashSet<>();
        for(Candidate line:t.lines) {
            assertNotEquals(line.variation[0],line.variation[1]);
            assertTrue(ends.add(line.label));
        }
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("E13","J13","E11","J11","H12")),ends);
        for(int x=0;x<4;x++)g.edit(x,0,1);
        t=ForcingMoves.find(g,false,null);
        assertEquals(1,t.lines.size());
        assertEquals(1,t.lines.get(0).proof);
        assertEquals("E15",t.lines.get(0).label);
    }

    @Test public void randomEditsSeeksAndBranchesMatchFreshBoards() {
        Random rng=new Random(0x1700b24);
        for (int round=0;round<40;round++) {
            GamePosition g=new GamePosition();
            for (int i=0;i<18;i++) {
                g.edit(rng.nextInt(5),rng.nextInt(5),rng.nextInt(3));
                check(g);
            }
            ArrayList<Integer> available=new ArrayList<>();
            for (int p=0;p<225;p++) if (g.board[p]==0) available.add(p);
            Collections.shuffle(available,rng);
            for (int p:available) {
                if (rng.nextBoolean()) assertTrue(g.play(-1,-1));
                assertTrue(g.play(p%15,p/15));
            }
            check(g);
            ArrayList<int[]> saved=new ArrayList<>(g.entries);
            g.load(saved,g.setup,g.firstBlack);
            for (int i=0;i<36;i++) {
                g.seek(rng.nextInt(g.total()+1));
                check(g);
            }
            g.seek(0);
            g.seek(22);
            for (int i=0;i<60;i++) {
                g.play(rng.nextInt(15),rng.nextInt(15));
                check(g);
            }
        }
    }

    private static void check(GamePosition g) {
        byte[] cells=new byte[225];
        int[] times=new int[225];
        int count=0, last=-1;
        for (int i=0;i<g.end();i++) {
            int[] m=g.entries.get(i);
            if (m[0]<0) continue;
            int p=m[1]*15+m[0];
            assertEquals(0,cells[p]);
            cells[p]=(byte)m[2];
            times[p]=Math.max(0,i+1-g.setup);
            if (i>=g.setup) last=i;
            assertSame(m,g.stone(count++));
        }
        assertArrayEquals(cells,g.board);
        assertEquals(last,g.lastStone());
        assertEquals(count,g.stoneCount());
        for (int p=0;p<225;p++) assertEquals(cells[p]==0 ? -1 : times[p],g.plyAt(p));
        for (boolean renju:new boolean[]{false,true}) {
            BoardResult r=new BoardResult();
            r.check(g,renju);
            // An independent scan considers all four axes from every square.
            int expected=0,from=-1,to=-1;
            boolean overline=false;
            for (int p=0;p<225 && expected!=BoardResult.BOTH;p++) {
                int c=cells[p];
                if (c==0) continue;
                for (int d:new int[]{1,15,16,-14}) {
                    if (same(cells,p,-d,c)) continue;
                    int q=p,length=1;
                    while (same(cells,q,d,c)) { q+=d; length++; }
                    if (length<5) continue;
                    if (renju && c==1 && length>5) { overline=true; continue; }
                    if (expected!=0 && expected!=c) {
                        expected=BoardResult.BOTH;
                        from=to=-1;
                        break;
                    }
                    expected=c;
                    from=p;
                    to=q;
                }
            }
            if (expected==0 && overline) expected=BoardResult.FOUL;
            if (expected==0 && count==225) expected=BoardResult.DRAW;
            assertEquals(expected,r.code);
            assertEquals(from,r.from);
            assertEquals(to,r.to);
        }
    }

    private static boolean same(byte[] cells,int p,int d,int c) {
        int q=p+d;
        return q>=0 && q<225 && Math.abs(p%15-q%15)<=1 && cells[q]==c;
    }

    @Test public void longPassSequenceCanBranchAndRetainsActualPly() {
        GamePosition g=new GamePosition();
        for (int i=0;i<GamePosition.LIMIT-1;i++) assertTrue(g.play(-1,-1));
        assertTrue(g.play(7,7));
        assertFalse(g.play(9,8));
        assertEquals(4096,g.plyAt(112));
        g.seek(4091);
        assertEquals(-1,g.plyAt(112));
        assertTrue(g.play(3,4));
        assertEquals(4092,g.plyAt(63));
        check(g);
    }

    @Test public void biggestImportedNumberCanBeExtendedAndExported() {
        SgfIO.Game game=SgfIO.parseGame("(;B[hh]MN[2147483646])");
        GamePosition g=new GamePosition();
        g.load(game.moves,0,true);
        assertTrue(g.play(3,4));
        assertTrue(g.play(4,5));
        assertTrue(g.play(5,6));
        assertEquals(Integer.MAX_VALUE,g.stone(1)[3]);
        assertEquals(3,g.stone(2)[3]);
        assertEquals(4,g.stone(3)[3]);
        game.moves.clear();
        game.moves.addAll(g.entries);
        String sgf=SgfIO.generate(game,"",false);
        assertEquals(GameRecord.serialize(g.entries),GameRecord.serialize(SgfIO.parse(sgf)));
    }
}
