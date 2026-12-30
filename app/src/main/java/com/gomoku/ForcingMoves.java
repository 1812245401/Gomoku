package com.gomoku;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Exact one-move threats, shared by live analysis and whole-game review.
 * A stone can occupy only one winning point. Blocking one of two distinct
 * points cannot change the opponent's existing run at the other point. */
final class ForcingMoves {
    static final ForcingMoves QUIET = new ForcingMoves(Collections.emptyList(),-1,0);
    final List<Candidate> lines;
    final int point;
    final int threats;

    private ForcingMoves(List<Candidate> lines,int point,int threats) {
        this.lines=lines;
        this.point=point;
        this.threats=threats;
    }

    String label() { return Coordinates.label(point%15,point/15); }
    boolean mustBlock() { return point>=0 && threats==0; }
    boolean noLegalBlock() { return threats>0 && lines.isEmpty(); }
    boolean solved() { return !lines.isEmpty() || noLegalBlock(); }

    static ForcingMoves find(GamePosition game,boolean renju,byte[] forbidden) {
        if (game.stoneCount()<4) return QUIET;
        int win=BoardResult.nextWin(game,renju,forbidden,0);
        if (win>=0) {
            List<Candidate> wins=new ArrayList<>(2);
            do {
                wins.add(Candidate.immediate(win,wins.size()));
                win=BoardResult.nextWin(game,renju,forbidden,win+1);
            } while (win>=0);
            return new ForcingMoves(wins,-1,0);
        }
        // Don't infer a forced loss if black's legality is unknown.
        if (renju && !RenjuRules.AVAILABLE) return QUIET;
        int opponent=game.black() ? BoardResult.WHITE : BoardResult.BLACK;
        int first=BoardResult.nextWin(game.board,opponent,renju,null,0);
        if (first<0) return QUIET;
        int second=BoardResult.nextWin(game.board,opponent,renju,null,first+1);
        if (second<0) {
            int lost=canBlock(game,renju,forbidden,first) ? 0 : 1;
            return new ForcingMoves(Collections.emptyList(),first,lost);
        }

        List<Candidate> blocks=new ArrayList<>(2);
        int count=0;
        for (int p=first;p>=0;p=p==first ? second : BoardResult.nextWin(game.board,opponent,renju,null,p+1)) {
            count++;
            if (canBlock(game,renju,forbidden,p))
                blocks.add(Candidate.refuted(p,p==first ? second : first,blocks.size()));
        }
        return new ForcingMoves(blocks,first,count);
    }

    private static boolean canBlock(GamePosition game,boolean renju,byte[] forbidden,int p) {
        if (!renju || !game.black()) return true;
        return forbidden!=null ? forbidden[p]==0 : !RenjuRules.forbiddenAt(game.board,p);
    }

    // Prefer the played end when two wins, or two illustrative blocks, are equivalent.
    Candidate example(int played) {
        for (Candidate c:lines) if (c.row*15+c.col==played) return c;
        return lines.isEmpty() ? null : lines.get(0);
    }
}
