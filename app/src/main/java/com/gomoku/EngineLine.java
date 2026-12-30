package com.gomoku;

import java.util.List;

/** Immutable GTP snapshot. Passes change the explicit side argument, not the native stone list. */
final class EngineLine {
    private final char[] stones;
    private final short[] counts;
    final int size, setup;

    EngineLine(List<int[]> history,int setup) {
        if (setup<0 || setup>history.size()) throw new IllegalArgumentException("摆子数量无效");
        this.setup=setup;
        stones=new char[Math.min(history.size(),Coordinates.SIZE*Coordinates.SIZE)];
        counts=new short[history.size()+1];
        int n=0;
        for(int i=0;i<history.size();i++) {
            int[] move=history.get(i);
            if (!GameRecord.validMove(move)) throw new IllegalArgumentException("棋谱坐标无效");
            if (move[0]<0) {
                if (i<setup) throw new IllegalArgumentException("摆子不能停手");
                counts[i+1]=(short)n;
                continue;
            }
            if (n==stones.length) throw new IllegalArgumentException("棋盘已满");
            stones[n++]=Coordinates.encodeMove(move);
            counts[i+1]=(short)n;
        }
        size=n;
    }

    private EngineLine(EngineLine full,int length) {
        stones=full.stones;
        counts=full.counts;
        setup=full.setup;
        size=length;
    }

    // Frozen siblings share stone data. A new move, edit or branch creates a new backing line.
    EngineLine through(int end) {
        if (end<setup || end>=counts.length || counts[end]>size) throw new IllegalArgumentException();
        return counts[end]==size ? this : new EngineLine(this,counts[end]);
    }

    int shared(EngineLine previous) {
        if (previous==null || previous.setup!=setup) return 0;
        int limit=Math.min(size,previous.size);
        if (stones==previous.stones) return limit;
        int i=0;
        while (i<limit && stones[i]==previous.stones[i]) i++;
        return i;
    }

    void append(StringBuilder command,int index) {
        char stone=stones[index];
        int p=Coordinates.movePoint(stone);
        command.append(Coordinates.blackMove(stone) ? " B " : " W ");
        Coordinates.appendGtp(command,p);
    }
}
