package com.gomoku;

/** Evaluate complete contiguous runs; a black overline alone never wins in Renju. */
final class BoardResult {
    private static final int[][] AXES = {{1,0}, {0,1}, {1,1}, {1,-1}};
    static final int NONE = 0, BLACK = 1, WHITE = 2, DRAW = 3, FOUL = 4, BOTH = 5, FORBIDDEN = 6;
    int code, from, to;

    void check(GamePosition position, boolean renju) {
        code = NONE;
        from = to = -1;
        byte[] board = position.board;
        int full = position.stoneCount();
        if (full < 5) return;
        boolean overline = false;
        for (int i=0; i<full; i++) {
            int[] stone=position.stone(i);
            int x=stone[0], y=stone[1], color=stone[2];
            for (int[] axis : AXES) {
                int dx = axis[0], dy = axis[1];
                if (same(board, x-dx, y-dy, color)) continue;
                int len = 1;
                while (same(board, x+len*dx, y+len*dy, color)) len++;
                if (len < 5) continue;
                if (renju && color == BLACK && len > 5) {
                    overline = true;
                    continue;
                }
                if (code != NONE && code != color) {
                    code = BOTH;
                    from = to = -1;
                    return;
                }
                code = color;
                // Preserve the same highlight for diagrams with several wins.
                if (y * 15 + x < from) continue;
                from = y * 15 + x;
                to = (y + dy * (len - 1)) * 15 + x + dx * (len - 1);
            }
        }
        if (code == NONE && overline) code = FOUL;
        if (code == NONE && full == 225) code = DRAW;
    }

    // Exact wins are inexpensive and independent of neural estimates. The
    // live board already has a mask; review only checks the few matching points.
    static int nextWin(GamePosition game,boolean renju,byte[] forbidden,int from) {
        if (game.stoneCount()<4) return -1;
        return nextWin(game.board,game.black() ? BLACK : WHITE,renju,forbidden,from);
    }

    static int nextWin(byte[] board,int side,boolean renju,byte[] forbidden,int from) {
        boolean check=renju && side==BLACK;
        // Without JNI let the native GTP engine adjudicate, never guess a foul.
        if (check && !RenjuRules.AVAILABLE) return -1;
        for (int p=from;p<board.length;p++) {
            if (!completes(board,p,side,renju)) continue;
            if (check && (forbidden==null ? RenjuRules.forbiddenAt(board,p) : forbidden[p]!=0)) continue;
            return p;
        }
        return -1;
    }

    static boolean completes(byte[] board, int p, int color, boolean renju) {
        if (p < 0 || p >= 225 || board[p] != 0) return false;
        int x = p % 15, y = p / 15;
        for (int[] axis : AXES) {
            int count = 1;
            for (int sign = -1; sign <= 1; sign += 2) {
                int dx = axis[0]*sign, dy = axis[1]*sign;
                for (int i = 1; same(board,x+i*dx,y+i*dy,color); i++) count++;
            }
            if (count == 5 || (count > 5 && (color == WHITE || !renju))) return true;
        }
        return false;
    }

    private static boolean same(byte[] b, int x, int y, int c) {
        return x >= 0 && x < 15 && y >= 0 && y < 15 && b[y * 15 + x] == c;
    }

    String title() {
        switch (code) {
            case BLACK: return "黑方成五";
            case WHITE: return "白方成五";
            case DRAW: return "棋盘已满";
            case FOUL: return "黑方长连禁手";
            case FORBIDDEN: return "黑方禁手";
            case BOTH: return "双方均已成五";
            default: return "";
        }
    }
}
