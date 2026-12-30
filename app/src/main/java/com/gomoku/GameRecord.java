package com.gomoku;

import java.util.List;

public class GameRecord {
    public String id;
    public String name;
    public long timestamp;
    public int moveCount;
    public String movesData;
    int setup;
    int index = -1;
    boolean firstBlack = true;
    String extras, report;
    boolean backupCopy;
    public Boolean renju; // 未记录规则时，保留当前选择。

    static boolean validMove(int[] move) {
        if (move == null || move.length < 3 || (move[2] != 1 && move[2] != 2)) return false;
        return (move[0] == -1 && move[1] == -1)
                || (move[0] >= 0 && move[0] < BoardView.BOARD_SIZE
                && move[1] >= 0 && move[1] < BoardView.BOARD_SIZE);
    }

    public GameRecord() {}

    public GameRecord(String name, List<int[]> history) {
        this.id = java.util.UUID.randomUUID().toString();
        this.name = name;
        this.timestamp = System.currentTimeMillis();
        this.moveCount = history.size();
        this.movesData = serialize(history);
    }

    public static String serialize(List<int[]> history) {
        StringBuilder sb = new StringBuilder();
        for (int[] m : history) {
            if (sb.length() > 0) sb.append(";");
            /*
             * 四列：col,row,player,number
             * number 是「棋子上手序编号」：
             *   > 0 = 有手序号；= 0 = 该子不带手序号（不绘制；导出 SGF 时不写 MN）。
             * 三列数据仍可被 deserialize 读入（第 4 列按 0 处理）。
             */
            sb.append(m[0]).append(",").append(m[1]).append(",").append(m[2])
                    .append(",").append(m.length >= 4 ? m[3] : 0);
        }
        return sb.toString();
    }

    public static java.util.ArrayList<int[]> deserialize(String data) {
        java.util.ArrayList<int[]> list = new java.util.ArrayList<>();
        if (data == null || data.isEmpty()) return list;
        if (data.length() > 131072) throw new IllegalArgumentException("存档过大");
        // Avoid a row string, two split arrays and up to four substrings per move.
        // Older files may end in separators or include columns after the number.
        int limit = data.length();
        while (limit > 0 && data.charAt(limit-1) == ';') limit--;
        for (int start = 0; start < limit;) {
            if (list.size() >= GamePosition.LIMIT) throw new IllegalArgumentException("棋谱手数过多");
            int next = data.indexOf(';',start);
            if (next < 0) next = limit;
            int end = next;
            while (end > start && data.charAt(end-1) == ',') end--;
            int[] move = new int[4];
            int fields = 0;
            while (start < end && fields < move.length) {
                int stop = start;
                while (stop < end && data.charAt(stop) != ',') stop++;
                move[fields++] = field(data,start,stop);
                start = stop + 1;
            }
            if (fields < 3) throw new IllegalArgumentException("棋谱列数错误");
            if (!validMove(move)) throw new IllegalArgumentException("棋谱坐标或颜色错误");
            list.add(move);
            start = next + 1;
        }
        return list;
    }

    private static int field(String data,int start,int end) {
        // Common coordinates and move numbers fit in nine ASCII digits.
        // Preserve parseInt semantics for signed, Unicode or very long values.
        if (end == start || end-start > 9) return Integer.parseInt(data.substring(start,end));
        if (end-start == 2 && data.charAt(start) == '-' && data.charAt(start+1) == '1') return -1;
        int value = 0;
        for (int i=start; i<end; i++) {
            int digit = data.charAt(i)-'0';
            if (digit < 0 || digit > 9) return Integer.parseInt(data.substring(start,end));
            value = value*10 + digit;
        }
        return value;
    }
}
