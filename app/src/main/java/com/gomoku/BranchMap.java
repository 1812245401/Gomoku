package com.gomoku;

import java.util.ArrayList;
import java.util.List;

/** A compact tree of lines. Store the first visible ply of each row, not an object per intersection. */
final class BranchMap {
    static final class Row {
        final String path;
        final int branch;
        int first, parent, common;

        Row(String path,int branch) {
            this.path=path;
            this.branch=branch;
        }

        boolean black(int ply) { return Coordinates.blackMove(path.charAt(ply-1)); }
        int point(int ply) { return Coordinates.movePoint(path.charAt(ply-1)); }
    }

    final List<Row> rows=new ArrayList<>();
    private int active;
    int last;

    BranchMap(SgfIO.Game game) {
        String activePath=game.key(game.moves,game.moves.size());
        List<Row> paths=new ArrayList<>();
        paths.add(new Row(activePath,-1));
        for (int i=0;i<game.alternatives.size();i++) {
            List<int[]> moves=game.alternatives.get(i);
            paths.add(new Row(game.key(moves,moves.size()),i));
        }
        // Order by moves rather than the currently selected leaf. Switching branches
        // must not reorder the other tap targets. Put an ending after its descendants.
        java.util.Collections.sort(paths,(a,b)->{
            int n=prefix(a.path,b.path);
            if (n==Math.min(a.path.length(),b.path.length())) return b.path.length()-a.path.length();
            return a.path.charAt(n)-b.path.charAt(n);
        });
        active=-1;
        for(Row row:paths) {
            int previous=rows.size()-1;
            if (previous>=0) {
                int fork=prefix(rows.get(previous).path,row.path);
                if (fork==row.path.length()) continue;
                row.first=fork+1;
                row.parent=owner(previous,fork);
            }
            row.common=prefix(activePath,row.path);
            if (row.common==activePath.length() && active<0) active=rows.size();
            rows.add(row);
            last=Math.max(last,row.path.length());
        }
    }

    private static int prefix(String a,String b) {
        int i=0;
        while (i<a.length() && i<b.length() && a.charAt(i)==b.charAt(i)) i++;
        return i;
    }

    int owner(int row,int ply) {
        while (rows.get(row).first>ply) row=rows.get(row).parent;
        return row;
    }

    int activeRow(int ply) { return owner(active,ply); }
}
