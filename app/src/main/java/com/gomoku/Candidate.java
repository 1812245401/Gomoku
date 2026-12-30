package com.gomoku;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** A b24 root move. Winrate here is expected score (a draw is half a win). */
final class Candidate {
    // The only even proof is a local two-ply refutation, never an engine estimate.
    static final int REFUTED = 2;
    static final int MAX_PLIES = 12;
    private static final Pattern INFO = Pattern.compile("info move\\s+");
    private static final Pattern SPACE = Pattern.compile("\\s+");
    final int col, row, order, proof;
    final float score;
    final long visits, total, evaluations;
    final String percent, boardLabel, visitLabel, label;
    final int[] variation;

    private Candidate(int position, int order, float score, long visits, long total, long evaluations, int proof, int[] pv) {
        this.col = position % 15;
        this.row = position / 15;
        this.order = order;
        this.score = score;
        this.visits = visits;
        this.total = total;
        this.evaluations = evaluations;
        this.proof = proof;
        variation = pv;
        percent = percentage(score,proof > 0);
        boardLabel = refuted() ? "防" : proof > 0 ? proof == 1 ? "成五" : proof + "手" : percent;
        visitLabel = compact(visits);
        label = Coordinates.label(col, row);
    }

    static Candidate immediate(int point,int order) {
        return new Candidate(point,order,1f,0,0,-1,1,new int[]{point});
    }

    static Candidate refuted(int block,int reply,int order) {
        return new Candidate(block,order,0f,0,0,-1,REFUTED,new int[]{block,reply});
    }

    boolean refuted() { return proof==REFUTED; }

    String refutation() {
        int p=variation[1];
        return "对方在 "+Coordinates.label(p%15,p/15)+" 成五";
    }

    static Candidate reviewed(int point,float score,int proof,int[] line) {
        // Old reports may store a proof length but no continuation. Never invent
        // missing stones, or label a truncated line as a complete verification.
        return new Candidate(point,0,score,0,0,-1,proof == line.length ? proof : 0,line);
    }

    // A rounded estimate is not proof of a win, even at the precision of GTP output.
    static String percentage(float value, boolean certain) {
        int tenths = Math.round(value * 1000);
        if (!certain && tenths == 0) return "<0.1";
        if (!certain && tenths == 1000) return ">99.9";
        return tenths / 10 + "." + tenths % 10;
    }

    String spokenScore() {
        if (refuted()) return "试防后，"+refutation();
        return proof>0 ? proof+"手成五" : "得分率"+percent+"%，访问"+visits+"次";
    }

    String sequence() {
        StringBuilder pv = new StringBuilder();
        for (int p : variation) {
            if (pv.length() != 0) pv.append("  ");
            pv.append(p < 0 ? "停" : Coordinates.label(p%15,p/15));
        }
        return pv.toString();
    }

    static String compact(long value) {
        if (value < 10000) return Long.toString(value);
        if (value < 1000000) return (value / 1000) + "k";
        return (value / 1000000) + "." + (value / 100000) % 10 + "M";
    }

    static List<Candidate> parse(String line) {
        List<Candidate> moves = new ArrayList<>(6);
        for (String block : INFO.split(line)) {
            if (block.isEmpty()) continue;
            try {
                Candidate move = parseMove(SPACE.split(block.trim()));
                if (move != null) moves.add(move);
            } catch (NumberFormatException ignored) {
                // One malformed candidate must not hide other moves in a frame.
            }
        }
        return moves;
    }

    private static Candidate parseMove(String[] t) {
        if (t.length < 3) return null;
        int point = Coordinates.fromGtp(t[0]);
        if (point < 0) return null;
        float score = -1;
        int order = Integer.MAX_VALUE, proof = 0;
        long visits = 0, total = 0, evals = -1;
        int[] pv = new int[MAX_PLIES];
        pv[0] = point;
        int count = 1;
        for (int i = 1; i + 1 < t.length; i++) {
            if ("pv".equals(t[i])) {
                for (int j = i + 1; j < t.length && count < pv.length; j++) {
                    int value = Coordinates.fromGtp(t[j]);
                    if (value < Coordinates.PASS || (j == i + 1 && value != point)) break;
                    if (j > i + 1) pv[count++] = value;
                }
                break;
            }
            switch (t[i]) {
                case "winrate": score = Float.parseFloat(t[++i]); break;
                case "visits": visits = Long.parseLong(t[++i]); break;
                case "proof": proof = Integer.parseInt(t[++i]); break;
                case "order": order = Integer.parseInt(t[++i]); break;
                case "rootVisits": total = Long.parseLong(t[++i]); break;
                case "nnEvals": evals = Long.parseLong(t[++i]); break;
            }
        }
        if (!(score >= 0 && score <= 1) || visits < 0 || order < 0 || total < 0) return null;
        if (proof != 0 && (proof != count || proof%2 != 1 || score != 1))return null;
        return new Candidate(point, order, score, visits, total, evals, proof, Arrays.copyOf(pv, count));
    }
}
