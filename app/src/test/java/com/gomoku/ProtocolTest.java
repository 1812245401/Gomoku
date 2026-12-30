package com.gomoku;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProtocolTest {
    @Test public void roundTrip() {
        String name = "弈]谱\\甲";
        List<int[]> history = GameRecord.deserialize("0,14,1,5;-1,-1,2,6;14,0,1,7");
        SgfIO.Game game = SgfIO.parseGame(SgfIO.generate(history, name, null, null, null, true));
        assertEquals(name, game.name);
        assertEquals("renju", game.rule);
        assertEquals(GameRecord.serialize(history), GameRecord.serialize(game.moves));
    }

    @Test public void commentsPropertiesAndNestedBranches() {
        SgfIO.Game game = SgfIO.parseGame("\uFEFF(;C[fake ;B[hh\\] (RU[renju\\])]SZ[15]"
                + "RU [freestyle];MN[8]C[foo]B [aa](;W[tt](;B[bb])(;B[cc]))(;W[dd]))(;B[ee])");
        assertEquals("freestyle", game.rule);
        assertEquals("0,0,1,8;-1,-1,2,0;1,1,1,0", GameRecord.serialize(game.moves));
    }

    @Test public void noNumbersAndLegacyStorage() {
        assertEquals("7,7,1,1;8,8,2,2", GameRecord.serialize(SgfIO.parse("(;B[hh];W[ii])")));
        assertEquals("7,7,1,0;-1,-1,2,0", GameRecord.serialize(GameRecord.deserialize("7,7,1;-1,-1,2")));
        assertThrows(IllegalArgumentException.class, () -> GameRecord.deserialize("15,0,1"));
    }

    @Test public void rootOnlyAndEncodingInComments() {
        String actual="(;GM[4]FF[4]C[CA[ISO-8859-1\\] 示例]CA[UTF-8]SZ[15]GN[序盘]TR[hh])";
        String decoded=SgfIO.decode(actual.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(actual,decoded);
        SgfIO.Game g=SgfIO.parseGame(decoded);
        assertEquals("序盘",g.name);
        assertEquals("CA[ISO-8859-1] 示例",g.note(0));
        assertEquals("TR",SgfIO.parseGame(SgfIO.generate(g,g.name,false)).marks(0).get(112));
        assertFalse(SgfIO.parseGame("(;SZ[15](;W[gh])(;W[hh]))").firstBlack);
        assertTrue(SgfIO.parseGame("(;SZ[15]PL[B](;W[gh])(;W[hh]))").firstBlack);
        assertThrows(IllegalArgumentException.class,()->SgfIO.parseGame("(;SZ[15])"));
    }

    @Test public void desktopUtf16AndConsecutiveCommentNodes() {
        String content=" \n(;GM[4]GN[连珠让先]PL[W];W[hh]C[第一段];C[第二段];C[第三段])";
        for (String name:new String[]{"UTF-16LE","UTF-16BE","UTF-16","UTF-8"}) {
            String decoded=SgfIO.decode(content.getBytes(java.nio.charset.Charset.forName(name)));
            SgfIO.Game g=SgfIO.parseGame(decoded);
            assertEquals("连珠让先",g.name);
            assertFalse(g.firstBlack);
            assertEquals("第一段\n第二段\n第三段",g.note(1));
        }
        byte[] be=content.getBytes(java.nio.charset.StandardCharsets.UTF_16BE);
        assertThrows(IllegalArgumentException.class,()->SgfIO.decode(Arrays.copyOf(be,be.length-1)));
        assertThrows(IllegalArgumentException.class,()->SgfIO.collection("(;B[aa])\0(;B[bb])"));
        assertEquals(1,SgfIO.collection("(;B[aa])\0").size());
        StringBuilder notes=new StringBuilder("(;GN[长评];B[hh]");
        for(int i=0;i<3000;i++) notes.append(";C[评]");
        notes.append(")(;GN[另一局];B[hh]C[独立])");
        List<SgfIO.Game> both=SgfIO.collection(notes.toString());
        assertEquals(5999,both.get(0).note(1).length());
        assertEquals("独立",both.get(1).note(1));
    }

    @Test public void longVariationChainCanBeReopened() {
        SgfIO.Game game=new SgfIO.Game();
        for(int i=0;i<120;i++) {
            List<int[]> alternative=new ArrayList<>(game.moves);
            alternative.add(new int[]{-1,-1,i%2+1,i+1});
            game.alternatives.add(alternative);
            game.moves.add(new int[]{i%15,i/15,i%2+1,i+1});
        }
        game.note(119,"倒数第二手");
        SgfIO.Game restored=SgfIO.parseGame(SgfIO.generate(game,"长变化",false));
        assertEquals(120,restored.moves.size());
        assertEquals(120,restored.alternatives.size());
        assertEquals("倒数第二手",restored.note(119));
    }

    @Test public void malformedInputs() {
        for (String s : new String[]{"(;B[hh];W[hh])", "(;SZ[19];B[aa])", "(;B[aa];W[zz])",
                "(;B[hh]C[", "(;B[hh]", "(;B[aa]W[bb])", "(;B[aa]MN[999999999999])"}) {
            assertThrows(s, IllegalArgumentException.class, () -> SgfIO.parse(s));
        }
    }

    @Test public void independentCandidatesAndCoordinates() {
        List<Candidate> moves = Candidate.parse("info move H8 winrate bad info move I1 winrate 0.7 "
                + "info move J1 winrate 0.456 visits 120 pv H8 winrate 0.1 "
                + "info move P15 winrate 0 order 4 info move A1 winrate NaN");
        assertEquals(2, moves.size());
        assertEquals(8, moves.get(0).col);
        assertEquals(14, moves.get(0).row);
        assertEquals("45.6", moves.get(0).percent);
        assertEquals(120, moves.get(0).visits);
        assertEquals("<0.1",moves.get(1).percent);
        assertEquals(">99.9",Candidate.percentage(.99996f,false));
        assertEquals(">99.9",Candidate.percentage(1f,false));
        assertEquals("100.0",Candidate.percentage(1f,true));
        assertEquals("0.0",Candidate.percentage(0f,true));
    }
    @Test public void kataPrefix() {
        List<int[]> old = new ArrayList<>();
        for (int i = 0; i < 100; i++) old.add(new int[]{i % 15, i / 15, 1 + i % 2});
        List<int[]> next = new ArrayList<>(old);
        next.add(new int[]{10, 6, 1});
        assertEquals(100, new EngineLine(old,0).shared(new EngineLine(next,0)));
        assertEquals(100, new EngineLine(next,0).shared(new EngineLine(old,0)));
        next.set(40, new int[]{10, 2, 2});
        assertEquals(40, new EngineLine(old,0).shared(new EngineLine(next,0)));
    }
}
