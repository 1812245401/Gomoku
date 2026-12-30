package com.gomoku;

/** All internal positions use a top-left origin. Only GTP omits the letter I. */
final class Coordinates {
    static final int SIZE = 15;
    static final int PASS = -1;
    private static final String BOARD = "ABCDEFGHIJKLMNO";
    private static final String GTP = "ABCDEFGHJKLMNOP";
    private Coordinates() {}

    // Branches, review keys and annotations must agree on both pass and color.
    private static final int MOVE_BASE=256, COLOR_STRIDE=SIZE*SIZE+1;
    static char encodeMove(int[] m) {
        return (char)(MOVE_BASE+m[2]*COLOR_STRIDE+(m[0]<0 ? SIZE*SIZE : m[1]*SIZE+m[0]));
    }
    static boolean blackMove(char token) { return token<MOVE_BASE+2*COLOR_STRIDE; }
    static int movePoint(char token) {
        int point=(token-MOVE_BASE)%COLOR_STRIDE;
        return point==SIZE*SIZE ? PASS : point;
    }

    static String label(int x, int y) { return BOARD.charAt(x) + Integer.toString(SIZE - y); }
    static void appendGtp(StringBuilder out,int point) {
        out.append(GTP.charAt(point%SIZE)).append(SIZE-point/SIZE);
    }
    static int fromGtp(String s) {
        if ("pass".equalsIgnoreCase(s)) return PASS;
        if (s == null || s.length() < 2 || s.length() > 3) return -2;
        int x = GTP.indexOf(Character.toUpperCase(s.charAt(0)));
        int y = s.charAt(1) - '0';
        if (x < 0 || y < 1 || y > 9) return -2;
        if (s.length() == 3) {
            int digit = s.charAt(2) - '0';
            if (digit < 0 || digit > 9) return -2;
            y = y * 10 + digit;
        }
        return y > SIZE ? -2 : (SIZE - y) * SIZE + x;
    }
}
