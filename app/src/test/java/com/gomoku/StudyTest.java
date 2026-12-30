package com.gomoku;

import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StudyTest {
    @Test public void setupVariationsPassNotesAndMetadataRoundTrip() {
        String source = "(;GM[4]FF[4]CA[UTF-8]SZ[15:15]GN[测试\\]名]PB[黑方]PW[白方]DT[2025-09-19]"
                + "AB[hh:ii]AW[aa][oo]AE[ii]PL[W]C[根\\]注释];W[gg]C[共享]"
                + "(;B[fg]C[分支一];W[])(;B[gf]C[分支二](;W[tt])(;W[mm])))";
        SgfIO.Game game = SgfIO.parseGame(source);
        assertEquals(5,game.setup);
        assertFalse(game.firstBlack);
        assertEquals(8,game.moves.size());
        assertEquals(2,game.alternatives.size());
        assertEquals("根]注释",game.note(0));
        assertEquals("共享",game.note(1));
        assertEquals("分支一",game.note(2));
        game.select(1);
        assertEquals("分支二",game.note(2));
        game.note(3,"测\\试]\n延续");
        String out = SgfIO.generate(game,game.name,true);
        assertTrue(out.contains("GM[4]"));
        assertFalse(out.contains("KM["));
        SgfIO.Game reread = SgfIO.parseGame(out);
        assertEquals(game.notes,reread.notes);
        assertEquals(game.metadata,reread.metadata);
        assertEquals(game.name,reread.name);
        assertEquals(2,reread.alternatives.size());
        assertEquals(GameRecord.serialize(game.moves),GameRecord.serialize(reread.moves));
    }

    @Test public void marksAndLabelEscapesRoundTripAcrossVariations() {
        String src = "(;GM[4]SZ[15]TR[aa:bb][hh]C[开局];B[hh]SQ[gg]MA[ef]"
                + "(;W[gh]CR[ab]LB[jj:注意\\:A\\]\\\\B])(;W[gh]C[同一手];B[ij]LB[hh:B]))";
        SgfIO.Game g = SgfIO.parseGame(src);
        assertEquals(5,g.marks(0).size());
        assertEquals("SQ",g.marks(1).get(96));
        assertEquals("LB:注意:A]\\B",g.marks(2).get(9*15+9));
        SgfIO.Game restored = SgfIO.parseGame(SgfIO.generate(g,"练习",false));
        assertEquals(g.marks,restored.marks);
        assertEquals(g.notes,restored.notes);
        assertThrows(IllegalArgumentException.class,()->SgfIO.parseGame("(;B[aa]CR[qq])"));
    }

    @Test public void explicitPlayerAndNodeTitlesSurviveAnAlternateMainLine() {
        SgfIO.Game study=SgfIO.parseGame("(;GM[4]SZ[15]PL[B]N[起点]C[共享]"
                +"(;B[hh]N[实战];W[ff]N[应对])(;W[gg]N[变化\\]一]C[思路];B[ii]))");
        assertTrue(study.firstBlack);
        assertEquals("实战",study.title(1));
        study.select(0);
        assertEquals("变化]一",study.title(1));
        study.title(2,"后续\\A");
        String exported=SgfIO.generate(study,"参考",false);
        assertTrue(exported.contains("PL[B]"));
        SgfIO.Game reread=SgfIO.parseGame(exported);
        assertTrue(reread.firstBlack);
        assertEquals(study.titles,reread.titles);
        assertEquals(study.notes,reread.notes);
        assertEquals("变化]一",reread.title(1));
        reread.select(0);
        assertEquals("起点",reread.title(0));
        assertEquals("应对",reread.title(2));
        java.util.BitSet prune=new java.util.BitSet();
        prune.set(0);
        study.prune(prune);
        assertEquals(3,study.titles.size());
        assertEquals("起点",study.title(0));
        assertFalse(study.titles.containsValue("应对"));
        assertEquals("开局",SgfIO.parseGame("(;SZ[15]N[开局])").title(0));
    }

    @Test public void tabletExportHasBothLinesAndAllMoveNumbers() throws Exception {
        byte[] data=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("../qa/samples/renju.sgf"));
        SgfIO.Game g=SgfIO.parseGame(SgfIO.decode(data));
        assertEquals("Renju",g.name);
        assertEquals("renju",g.rule);
        assertEquals("Black",g.metadata.get("PB"));
        assertEquals("White",g.metadata.get("PW"));
        assertEquals(1,g.alternatives.size());
        assertEquals(10,SgfIO.Game.prefix(g.moves,g.alternatives.get(0)));
        for (String sequence : new String[]{"J7 I9","F9 F8"}) {
            assertEquals(12,g.moves.size());
            for (int i=0;i<12;i++)assertEquals(i+1,g.moves.get(i)[3]);
            int[] u=g.moves.get(10),v=g.moves.get(11);
            assertEquals(sequence,Coordinates.label(u[0],u[1])+" "+Coordinates.label(v[0],v[1]));
            assertEquals(1,u[2]);
            assertEquals(2,v[2]);
            g.select(0);
            g=SgfIO.parseGame(SgfIO.generate(g,g.name,true));
        }
    }

    @Test public void inputBoundariesAndCollection() {
        String sgf = "(;SZ[15]CA[GB2312]GN[中文打谱];B[hh])(;GN[第二局];W[ia])";
        List<SgfIO.Game> games = SgfIO.collection(SgfIO.decode(sgf.getBytes(Charset.forName("GB18030"))));
        assertEquals(2,games.size());
        assertEquals("中文打谱",games.get(0).name);
        assertFalse(games.get(1).firstBlack);
        for (String invalid : new String[]{"(;AB[aa];W[aa])","(;GM[2];B[aa])","(;B[hh];AE[hh])",
                "(;SZ[15];B[hh](;W[gg])(;W[hh]))","(;AB[oo:aa])","(;PL[X]AB[gg])"}) {
            assertThrows(invalid,IllegalArgumentException.class,() -> SgfIO.parseGame(invalid));
        }
    }

    @Test public void savedMoveDecoderAcceptsBothFormatsAndRejectsPartialRows() {
        String old="0,14,1,;14,14,2,003;2,3,1,4,ignored;-1,-1,2,5;;";
        assertEquals("0,14,1,0;14,14,2,3;2,3,1,4;-1,-1,2,5",GameRecord.serialize(GameRecord.deserialize(old)));
        assertEquals("2,9,1,2147483647",GameRecord.serialize(GameRecord.deserialize("+2,９,1,2147483647")));
        for (String bad : new String[]{"3,2", "1,2,1;;4,5,2","1,,2","8,8,0","-1,0,2",
                "5,3,1,,field","15,0,1","0,0,1,2147483648","2,3,1;5,8,"}) {
            assertThrows(bad,IllegalArgumentException.class,() -> GameRecord.deserialize(bad));
        }
        String passes="-1,-1,2;".repeat(GamePosition.LIMIT);
        assertEquals(GamePosition.LIMIT,GameRecord.deserialize(passes).size());
        assertThrows(IllegalArgumentException.class,() -> GameRecord.deserialize(passes+"1,1,1"));
    }

    @Test public void setupReviewNumberingAndAtomicInvalidLoad() {
        GamePosition p = new GamePosition();
        p.load(GameRecord.deserialize("0,0,1;1,0,2;8,5,2,13;8,6,1,14"),2,false);
        p.seek(0);
        assertFalse(p.black());
        assertEquals(1,p.board[0]);
        assertEquals(2,p.board[1]);
        assertEquals(0,p.board[83]);
        int start = p.savedIndex();
        p.seek(1);
        assertTrue(p.play(7,6));
        assertEquals(14,p.entries.get(3)[3]);
        assertEquals(0,p.at(8,6));
        p.restoreIndex(start);
        assertEquals(0,p.cursor);
        byte[] previous = p.board.clone();
        assertThrows(IllegalArgumentException.class,() -> p.load(GameRecord.deserialize("1,2,1;1,2,2"),0,true));
        assertArrayEquals(previous,p.board);
        assertEquals(2,p.total());
    }

    @Test public void winOverlineExactFiveAndWhite() {
        BoardResult r = new BoardResult();
        GamePosition p = new GamePosition();
        p.load(GameRecord.deserialize("0,0,1;1,1,1;2,2,1;3,3,1;4,4,1;5,5,1"),0,true);
        r.check(p,false);
        assertEquals(BoardResult.BLACK,r.code);
        r.check(p,true);
        assertEquals(BoardResult.FOUL,r.code);
        p.seek(5);
        r.check(p,true);
        assertEquals(BoardResult.BLACK,r.code);
        assertEquals(64,r.to);
        p.load(GameRecord.deserialize("0,0,2;1,1,2;2,2,2;3,3,2;4,4,2;5,5,2"),0,true);
        r.check(p,true);
        assertEquals(BoardResult.WHITE,r.code);
    }

    @Test public void importedStudyAtLimitCannotGrowPastTheSaveFormat() {
        SgfIO.Game g=new SgfIO.Game();
        int[] pass={-1,-1,1,1};
        for (int i=0;i<15;i++) g.alternatives.add(java.util.Collections.nCopies(4096,pass));
        assertTrue(g.fits(4096));
        g.alternatives.add(java.util.Collections.singletonList(pass));
        assertFalse(g.fits(4096));
        assertTrue(g.fits(4095));
        assertFalse(g.archive(java.util.Collections.singletonList(new int[]{1,2,1,1}),4095));
        assertTrue(g.archive(java.util.Collections.singletonList(new int[]{1,2,1,1}),4094));
    }

    @Test public void frozenEnginePrefixCannotChangeOnSeekBranchOrSetupEdit() {
        GamePosition game=new GamePosition();
        game.load(SgfIO.parse("(;B[hh];W[];B[gg];W[ii])"),0,true);
        EngineLine original=game.engineLine();
        assertEquals(3,original.size);
        assertTrue(game.seek(2));
        assertTrue(game.black());
        EngineLine afterPass=game.engineLine();
        assertEquals(1,afterPass.size);
        assertEquals(1,original.shared(afterPass));
        assertTrue(game.seek(1));
        assertFalse(game.black());
        assertEquals(1,game.engineLine().size);
        assertTrue(game.play(5,4));
        EngineLine replacement=game.engineLine();
        assertEquals(2,replacement.size);
        assertEquals(1,replacement.shared(original));
        StringBuilder commands=new StringBuilder();
        original.append(commands,1);
        replacement.append(commands,1);
        assertEquals(" B G9 W F11",commands.toString());
        game.load(SgfIO.parse("(;B[hh])"),1,false);
        EngineLine setup=game.engineLine();
        assertEquals(1,setup.setup);
        assertEquals(0,setup.shared(original));
        assertTrue(game.edit(4,3,2));
        EngineLine edited=game.engineLine();
        assertEquals(2,edited.setup);
        assertEquals(2,edited.size);
        assertEquals(1,setup.size);
    }

    @Test public void coordinatesAndScoredLine() {
        for (int p = 0; p < 225; p++) {
            StringBuilder command=new StringBuilder();
            Coordinates.appendGtp(command,p);
            assertEquals(p,Coordinates.fromGtp(command.toString()));
        }
        assertEquals("I8",Coordinates.label(8,7));
        Candidate c = Candidate.parse("info move J8 visits 5 rootVisits 17 nnEvals 79 winrate 0.5834 order 0 pv J8 K9 pass P15").get(0);
        assertEquals("I8",c.label);
        assertEquals("58.3",c.percent);
        assertEquals(17,c.total);
        assertEquals(79,c.evaluations);
        assertArrayEquals(new int[]{113,99,-1,14},c.variation);
    }
}
