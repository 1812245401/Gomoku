package com.gomoku;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.List;

/** One score for the position before each move and a final score after the last.
 * All graph points have the same perspective: black win + half the draw probability. */
final class ReviewReport {
    final GamePosition game = new GamePosition();
    final boolean renju;
    final int budget;
    final String key;
    boolean changed;
    final float[] black;
    final int[] moves;
    final byte[] proofs;
    private final String[] continuations;
    // Each subsequent move, including pass, fits one non-control UTF-16 unit.
    // The first move is already encoded with its score in older reports.
    private static final int POINT_BASE = 257;
    int size;
    private boolean ended;
    private final BoardResult outcome = new BoardResult();

    ReviewReport(List<int[]> history,int setup,boolean firstBlack,boolean renju,int visits) {
        game.load(history,setup,firstBlack);
        this.renju = renju;
        if (visits < 2 || visits > 128) throw new IllegalArgumentException("复盘预算无效");
        key = ReviewBook.key(history,setup,firstBlack,renju);
        budget = visits;
        black = new float[game.total()+1];
        moves = new int[black.length];
        proofs = new byte[black.length];
        continuations = new String[black.length];
        game.seek(0);
    }

    int total() { return black.length; }
    boolean complete() { return ended || size >= total(); }
    int[] played(int index) { return game.entries.get(game.setup+index); }

    // Handle terminal positions locally. Sending a "no moves" board to GTP can yield no output.
    boolean needsSearch() {
        if (complete()) return false;
        game.seek(size);
        outcome.check(game,renju);
        if (outcome.code == BoardResult.NONE && renju && size > 0) {
            int[] last = played(size-1);
            if (RenjuRules.foul(game.board,last))
                outcome.code = BoardResult.FORBIDDEN;
        }
        if (outcome.code == BoardResult.NONE) return true;
        ended = true;
        changed = true;
        if (outcome.code != BoardResult.BOTH) {
            black[size] = outcome.code == BoardResult.BLACK ? 1 : outcome.code == BoardResult.DRAW ? .5f : 0;
            moves[size++] = -1;
        }
        return false;
    }

    void noLegalBlock() {
        // The current position isn't terminal. It is still the player's
        // turn, but every immediate block is a forbidden black move.
        changed=true;
        black[size]=0f;
        proofs[size]=Candidate.REFUTED;
        moves[size++]=-1;
    }

    void append(Candidate best) {
        int point = best.row*15 + best.col;
        if (complete() || game.cursor != size || game.board[point] != 0)
            throw new IllegalStateException("分析结果与棋盘不匹配");
        changed = true;
        black[size] = game.black() ? best.score : 1f - best.score;
        proofs[size] = (byte)best.proof;
        if (best.variation.length > 1) {
            StringBuilder tail=new StringBuilder(best.variation.length-1);
            for (int i=1; i<best.variation.length; i++) tail.append((char)(POINT_BASE+best.variation[i]));
            continuations[size]=tail.toString();
        }
        moves[size++] = point;
    }

    Candidate suggestion(int ply) {
        if (ply < 0 || ply >= size || moves[ply] < 0) return null;
        int point=moves[ply];
        int[] line={point};
        String tail=continuations[ply];
        if (tail != null && !tail.isEmpty() && tail.length() < Candidate.MAX_PLIES) {
            line=new int[1+tail.length()];
            line[0]=point;
            for (int i=0; i<tail.length(); i++) {
                int p=tail.charAt(i)-POINT_BASE;
                if (p<Coordinates.PASS || p>=GamePosition.CAPACITY) { line=new int[]{point}; break; }
                line[i+1]=p;
            }
        }
        float score=game.blackAt(ply) ? black[ply] : 1f-black[ply];
        return Candidate.reviewed(point,score,proofs[ply],line);
    }

    float loss(int ply) {
        if (ply <= 0 || ply >= size) return 0;
        // The change in the estimate is descriptive. It is not a proof of a mistake.
        return (black[ply-1] - black[ply]) * (played(ply-1)[2] == 1 ? 100f : -100f);
    }

    // Scores are append-only within a report. Maintain a short stable ranking
    // incrementally so cursor scrubbing and live analysis don't sort the game.
    private final int[] swings = new int[5];
    private int ranked, swingCount;

    int swingCount() {
        while (ranked + 1 < size) {
            int ply = ++ranked;
            float delta = loss(ply);
            if (delta < .1f) continue;
            int index = 0;
            while (index < swingCount && delta <= loss(swings[index])) index++;
            if (index == swings.length) continue;
            if (swingCount < swings.length) swingCount++;
            System.arraycopy(swings,index,swings,index+1,swingCount-index-1);
            swings[index] = ply;
        }
        return swingCount;
    }

    int swing(int rank) { return rank < 0 || rank >= swingCount() ? 0 : swings[rank]; }
    int critical() { return swing(0); }

    String format(int index) {
        return Candidate.percentage(black[index], moves[index] < 0 || proofs[index] > 0) + "%";
    }

    static String points(float value) {
        int n = Math.round(10f*value);
        return n/10 + "." + n%10;
    }

    String recommended(int ply) {
        if (ply < 0 || ply >= size || moves[ply] < 0) return "—";
        return Coordinates.label(moves[ply]%15,moves[ply]/15);
    }

    String actual(int ply) {
        if (ply < 0 || ply >= game.total()) return "—";
        int[] move = played(ply);
        return move[0] == -1 ? "停一手" : Coordinates.label(move[0],move[1]);
    }

    String encode() {
        try {
            JSONArray data = new JSONArray();
            JSONObject checks = new JSONObject();
            JSONArray lines = new JSONArray();
            boolean hasLines=false;
            for (int i = 0; i < size; i++) {
                data.put(Math.round(black[i]*100000f)*226 + moves[i]+1);
                if (continuations[i] != null) hasLines=true;
                lines.put(continuations[i] == null ? "" : continuations[i]);
                if (proofs[i] > 0) checks.put(Integer.toString(i), proofs[i]);
            }
            JSONObject page = new JSONObject().put("model",EngineFiles.MODEL_SHA).put("visits",budget)
                    .put("ended",ended).put("scores",data);
            if (hasLines) page.put("lines",lines);
            if (checks.length() > 0) page.put("proofs",checks);
            return page.toString();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    static ReviewReport restore(List<int[]> moves,int setup,boolean firstBlack,boolean renju,String text,int shared) {
        if (text == null) return null;
        try {
            JSONObject saved = new JSONObject(text);
            if (!EngineFiles.MODEL_SHA.equals(saved.optString("model"))) return null;
            ReviewReport report = new ReviewReport(moves,setup,firstBlack,renju,saved.getInt("visits"));
            JSONArray data = saved.getJSONArray("scores");
            JSONObject checks = saved.optJSONObject("proofs");
            JSONArray lines = saved.optJSONArray("lines");
            int count = Math.min(data.length(),shared);
            if (count == 0 || count > report.total()) return null;
            for (int i = 0; i < count; i++) {
                int n = data.getInt(i);
                if (n < 0 || n / 226 > 100000) return null;
                report.black[i] = (n/226)/100000f;
                report.moves[i] = n%226-1;
                report.game.seek(i);
                if (report.moves[i]>=0 && report.game.board[report.moves[i]]!=0) return null;
                if (lines != null && lines.opt(i) instanceof String) {
                    String tail=lines.getString(i);
                    if (!tail.isEmpty() && tail.length()<Candidate.MAX_PLIES) report.continuations[i]=tail;
                }
                if (checks != null) {
                    int proof = checks.optInt(Integer.toString(i),0);
                    boolean attackerBlack = report.game.blackAt(i);
                    if (proof==Candidate.REFUTED) {
                        // Never turn foreign or damaged data into a guaranteed loss.
                        ForcingMoves forcing=ForcingMoves.find(report.game,renju,null);
                        if (forcing.threats==0 || report.black[i]!=(attackerBlack ? 0f : 1f)) return null;
                        if (forcing.noLegalBlock()) {
                            if (report.moves[i]>=0) return null;
                        } else {
                            Candidate example=forcing.example(report.moves[i]);
                            String tail=report.continuations[i];
                            if (report.moves[i]!=example.variation[0] || tail==null || tail.length()!=1
                                    || tail.charAt(0)-POINT_BASE!=example.variation[1]) return null;
                        }
                        report.proofs[i]=Candidate.REFUTED;
                    } else if (report.moves[i]>=0 && proof > 0 && proof <= 11 && proof%2 == 1 && report.black[i] == (attackerBlack ? 1f : 0f))
                        report.proofs[i] = (byte)proof;
                }
            }
            report.size = count;
            report.ended = count == data.length() && saved.optBoolean("ended",false);
            return report;
        } catch (IllegalArgumentException | JSONException invalid) { return null; }
    }
}
