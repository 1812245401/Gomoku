package com.gomoku;

import java.util.Arrays;

/** Same Renju masks as the native search, also available before the model is loaded. */
final class RenjuRules {
    static final boolean AVAILABLE;
    static {
        boolean loaded = false;
        try {
            System.loadLibrary("gomoku_rules");
            loaded = true;
        } catch (UnsatisfiedLinkError unavailable) {
            android.util.Log.w("Renju", "本机未加载 ARM64 禁手模块");
        }
        AVAILABLE = loaded;
    }
    private RenjuRules() {}
    private static native void fill(byte[] board, byte[] output);

    private static native boolean checkPoint(byte[] board, int point);

    // Both an empty trial point and a black stone in an imported record are supported.
    static boolean forbiddenAt(byte[] board, int point) {
        return AVAILABLE && checkPoint(board,point);
    }

    static boolean foul(byte[] board, int[] move) {
        return move[0] >= 0 && move[2] == 1 && forbiddenAt(board,move[1]*15 + move[0]);
    }

    static String reason(byte code) {
        return code == 1 ? "双三" : code == 2 ? "双四" : code == 3 ? "长连" : "";
    }

    static void forbidden(byte[] board, byte[] result) {
        if (AVAILABLE) fill(board, result);
        else Arrays.fill(result, (byte) 0);
    }
}
