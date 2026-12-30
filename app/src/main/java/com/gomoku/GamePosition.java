package com.gomoku;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The prefix contains unsequenced setup stones, then an ordered line of moves.
 * cursor counts only played moves; reviewing to zero never removes the initial setup. */
final class GamePosition {
    static final int CAPACITY = Coordinates.SIZE * Coordinates.SIZE;
    static final int LIMIT = 4096;
    final List<int[]> entries = new ArrayList<>();
    final byte[] board = new byte[CAPACITY];
    int setup, cursor;
    boolean firstBlack = true;
    // Entry indices for the visible stones, in play order. Passes count in
    // the timeline, but never cost a draw or a hit-test on the board.
    private final short[] stones = new short[CAPACITY];
    private int stoneCount;
    private int[] maxNumber = new int[CAPACITY + 1];

    boolean black() { return blackAt(cursor); }
    boolean blackAt(int ply) { return ply == 0 ? firstBlack : entries.get(setup+ply-1)[2] == 2; }
    int total() { return entries.size() - setup; }
    int end() { return setup + cursor; }
    int savedIndex() { return cursor == total() ? -1 : cursor == 0 ? -2 : end() - 1; }
    int at(int x, int y) { return board[y * Coordinates.SIZE + x]; }

    void restoreIndex(int index) {
        if (index == -2) seek(0);
        else if (index >= 0) seek(Math.max(0, Math.min(total(), index + 1 - setup)));
        else seek(total());
    }

    // Validation is also used for inactive branches, which never need a mutable
    // cursor, move numbers cache, or a second copy of every move.
    static byte[] validate(List<int[]> moves, int setupSize) {
        if (setupSize < 0 || setupSize > moves.size() || setupSize > CAPACITY || moves.size() > LIMIT) {
            throw new IllegalArgumentException("棋谱长度无效");
        }
        byte[] check = new byte[CAPACITY];
        int i = 0;
        for (int[] m : moves) {
            if (!GameRecord.validMove(m) || (i++ < setupSize && m[0] < 0)) {
                throw new IllegalArgumentException("落子坐标或颜色无效");
            }
            if (m[0] < 0) continue;
            int pt = m[1] * Coordinates.SIZE + m[0];
            if (check[pt] != 0) throw new IllegalArgumentException("棋谱存在重复落子");
            check[pt] = (byte) m[2];
        }
        return check;
    }

    void load(List<int[]> moves, int setupSize, boolean black) {
        byte[] check = validate(moves,setupSize);
        frozen=null;
        entries.clear();
        setup = setupSize;
        firstBlack = black;
        for (int[] m : moves) {
            int number = m.length < 4 || entries.size() < setup ? 0 : Math.max(0, m[3]);
            entries.add(new int[]{m[0], m[1], m[2], number});
        }
        System.arraycopy(check, 0, board, 0, CAPACITY);
        cursor = total();
        rebuildIndexes();
    }

    private void rebuildIndexes() {
        if (maxNumber.length <= total()) maxNumber = new int[total() + 1];
        maxNumber[0] = 0;
        stoneCount = 0;
        for (int i = 0; i < entries.size(); i++) {
            int[] m=entries.get(i);
            if (m[0]>=0) stones[stoneCount++]=(short)i;
            if (i>=setup) maxNumber[i-setup+1]=Math.max(maxNumber[i-setup],m[3]);
        }
    }

    boolean seek(int count) {
        if (count < 0 || count > total() || count == cursor) return false;
        while (cursor > count) {
            int[] move = entries.get(setup + --cursor);
            if (move[0] >= 0) {
                board[move[1] * Coordinates.SIZE + move[0]] = 0;
                stoneCount--;
            }
        }
        while (cursor < count) {
            int[] move = entries.get(setup + cursor++);
            if (move[0] >= 0) {
                board[move[1] * Coordinates.SIZE + move[0]] = (byte) move[2];
                stoneCount++;
            }
        }
        return true;
    }

    boolean play(int x, int y) {
        boolean pass = x == -1 && y == -1;
        if (!pass && (x < 0 || y < 0 || x >= Coordinates.SIZE || y >= Coordinates.SIZE || at(x, y) != 0)) {
            return false;
        }
        if (end() >= LIMIT) return false;
        int color = black() ? 1 : 2;
        frozen=null;
        if (cursor < total()) entries.subList(end(), entries.size()).clear();
        // Imported MN labels can reach the integer limit. Continue by ply
        // without overflowing the label or rejecting an otherwise legal move.
        int number = maxNumber[cursor] == Integer.MAX_VALUE ? cursor + 1 : maxNumber[cursor] + 1;
        if (cursor + 1 >= maxNumber.length) maxNumber = Arrays.copyOf(maxNumber, maxNumber.length * 2);
        entries.add(new int[]{x, y, color, number});
        maxNumber[cursor+1] = Math.max(number,maxNumber[cursor]);
        cursor++;
        if (!pass) {
            board[y * Coordinates.SIZE + x] = (byte) color;
            stones[stoneCount++]=(short)(end()-1);
        }
        return true;
    }

    boolean edit(int x, int y, int color) {
        if (x < 0 || y < 0 || x >= Coordinates.SIZE || y >= Coordinates.SIZE
                || color < 0 || color > 2 || at(x, y) == color) return false;
        if (at(x, y) != 0) {
            for (int i = entries.size() - 1; i >= 0; i--) {
                int[] m = entries.get(i);
                if (m[0] == x && m[1] == y) {
                    entries.remove(i);
                    break;
                }
            }
        }
        frozen=null;
        board[y * Coordinates.SIZE + x] = (byte) color;
        if (color != 0) entries.add(new int[]{x, y, color, 0});
        setup = entries.size();
        cursor = 0;
        rebuildIndexes();
        return true;
    }

    int stoneCount() { return stoneCount; }
    int[] stone(int index) { return entries.get(stones[index]); }
    int lastStone() { return stoneCount>setup ? stones[stoneCount-1] : -1; }

    // -1 for empty, 0 for setup. A custom SGF MN is a label, never a cursor.
    int plyAt(int point) {
        if (point<0 || point>=CAPACITY || board[point]==0) return -1;
        for (int i=stoneCount-1; i>=setup; i--) {
            int[] m=stone(i);
            if (m[1]*Coordinates.SIZE+m[0]==point) return stones[i]-setup+1;
        }
        return 0;
    }

    private EngineLine frozen;
    EngineLine engineLine() {
        if (frozen==null) frozen=new EngineLine(entries,setup);
        return frozen.through(end());
    }
    List<int[]> visible() { return new ArrayList<>(entries.subList(0,end())); }

    static boolean guessBlack(List<int[]> setup) {
        int balance = 0;
        for (int[] m : setup) if (m[0] >= 0) balance += m[2] == 1 ? 1 : -1;
        return balance <= 0;
    }
}
