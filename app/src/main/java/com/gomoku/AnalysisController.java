package com.gomoku;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** UI state belongs to one engine generation and one reviewed position at a time. */
final class AnalysisController {
    private final MainActivity activity;
    private final ReviewBook reviews = new ReviewBook();
    private long revision = -1;
    private boolean reviewRule;
    private ReviewReport report;
    private boolean reviewing;
    private final BoardView board;
    private final StudyLayout layout;
    private final EngineManager engine;
    final VariationHold hold;
    private final Button action, power;
    private final TextView status, best, score, label, visits, sampleLabel, pointLabel;
    private long displayedVisits;
    private final View light;
    private final ScoreBalance balance;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable queued = this::search;
    private final Runnable nextLocal = this::nextReview;
    private final Runnable stalled = this::timeout;
    private SearchProfile profile;
    private DeviceTuner tuner;
    private ThermalGuard thermal;
    private boolean hot;
    private long generation, request = -1, started, initialEvals;
    private boolean recovered;
    private Runnable coveredFrame;
    private boolean ready, running, resume, renju, live, failed;
    private List<Candidate> candidates = Collections.emptyList();

    // Only trusted live results from this study. Never persist them as review
    // scores or count their visits as work done by the current search.
    private static final class Frame {
        final List<Candidate> choices;
        final long visits;
        final boolean solved;
        Frame(List<Candidate> choices,long visits,boolean solved) {
            this.choices=choices;
            this.visits=visits;
            this.solved=solved;
        }
    }

    static final class Recent extends java.util.LinkedHashMap<String,Frame> {
        Recent() { super(32,.75f,true); }
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String,Frame> entry) {
            return size()>24;
        }
    }

    Recent recent=new Recent();
    private String positionKey;
    private ForcingMoves forcing=ForcingMoves.QUIET;
    ForcingMoves tactics() { return forcing; }

    String blockReason() {
        return activity.getString(R.string.blocked_reason,forcing.label(),board.forbiddenReason(forcing.point));
    }

    AnalysisController(MainActivity a, EngineManager engine) {
        activity = a;
        this.engine = engine;
        board = a.findViewById(R.id.boardView);
        layout = a.findViewById(R.id.studyLayout);
        action = a.findViewById(R.id.btnStartAnalyze);
        power = a.findViewById(R.id.btnPower);
        status = a.findViewById(R.id.tvStatus);
        best = a.findViewById(R.id.bestPoint);
        pointLabel = a.findViewById(R.id.pointLabel);
        score = a.findViewById(R.id.score);
        balance = a.findViewById(R.id.scoreBalance);
        label = a.findViewById(R.id.scoreLabel);
        visits = a.findViewById(R.id.visits);
        sampleLabel = a.findViewById(R.id.sampleLabel);
        light = a.findViewById(R.id.light);
        View line = a.findViewById(R.id.btnLine);
        profile = SearchProfile.current(a);
        action.setOnClickListener(v -> {
            if (!live) return;
            if (tuner != null) { finishTuning(); return; }
            if (reviewing) { stop(); return; }
            if (board.outcome().code != BoardResult.NONE) {
                // Seek, never truncate. Imported diagrams may already be terminal.
                if (board.getDisplayCount()==0) return;
                board.prevMove();
                if (board.outcome().code != BoardResult.NONE) return;
            }
            if (failed) {
                recovered = false;
                running = true;
                boot();
            } else if (running) stop();
            else {
                running = true;
                position(false);
            }
        });
        power.setOnClickListener(v -> performance());
        hold=new VariationHold(this,board,status);
        hold.bind(line);
        hold.bind(status);
        line.setOnClickListener(v -> variations());
        status.setOnClickListener(v -> {
            if (!candidates.isEmpty()) variations();
            else if (!running) performance();
        });
    }

    ReviewReport report() { return report; }
    boolean reviewing() { return reviewing; }
    List<Candidate> choices() { return candidates; }
    boolean busy() { return tuner != null; }

    String saveReports() { return reviews.encode(report); }

    void openReports(String text) {
        if (reviewing) engine.stopAnalysis();
        request = -1;
        reviewing = false;
        report = null;
        revision = -1;
        recent.clear();
        reviews.open(text);
    }

    void resumeReview() {
        reviewing = report != null && !report.complete();
        if (reviewing) running = false;
    }

    void review(int budget) {
        if (reviewing) { stop(); return; }
        if (tuner != null || !live || !board.hasHistory()) return;
        if (report == null || budget != report.budget || report.complete()) {
            // A new pass cannot keep the recommendation overlay from the previous pass.
            board.compare(-1,-1);
            report = new ReviewReport(board.getFullHistory(),board.setupCount(),board.firstBlack(),renju,budget);
        }
        if (running && ready) engine.stopAnalysis();
        request = -1;
        running = false;
        reviewing = true;
        if (failed) { recovered=false; boot(); } else position(false);
    }

    // The native search acknowledges the command before it returns a result.
    // A stalled child must not leave a review running (and the screen lit) forever.
    private void expectFrame() {
        ui.removeCallbacks(stalled);
        ui.postDelayed(stalled,30000);
    }

    private void timeout() {
        if (!live || !ready || hot || request<0 || (!running && !reviewing)) return;
        generation++;
        engine.stopEngine();
        ready=false;
        failed=true;
        stop();
        status.setText(R.string.engine_timeout);
    }

    private void nextReview() {
        if (!reviewing || !live || !ready || hot || request>=0) return;
        if (!report.needsSearch()) {
            reviewing = false;
            position(false);
            activity.reviewSaved();
            return;
        }
        status.setText(activity.getString(R.string.review_running,report.size,report.total()));
        ForcingMoves local=ForcingMoves.find(report.game,renju,null);
        if (local.solved()) {
            int point=-1;
            if (report.size<report.game.total()) {
                int[] played=report.played(report.size);
                if (played[0]>=0 && played[2]==(report.game.black()?1:2)) point=played[1]*15+played[0];
            }
            if (local.noLegalBlock()) report.noLegalBlock();
            else report.append(local.example(point));
            stepFinished();
            // A study may pass repeatedly with a win on the board. Yield
            // between local results instead of recursing on the UI thread.
            ui.post(nextLocal);
            return;
        }
        request = engine.analyze(report.game.engineLine(),report.game.black(),report.budget);
        expectFrame();
    }

    private void consumeReview(List<Candidate> moves) {
        if (moves.isEmpty()) {
            stop();
            activity.tip("此处没有可分析的着法");
            return;
        }
        Candidate top = moves.get(0);
        if (report.game.at(top.col,top.row) != 0 ||
                (renju && report.game.black() && RenjuRules.forbiddenAt(report.game.board,top.row*15+top.col))) {
            stop();
            activity.tip("局面已变化，请重新复盘");
            return;
        }
        report.append(top);
        stepFinished();
        nextReview();
    }

    private void stepFinished() {
        request = -1;
        if (report.size % 12 == 0) activity.reviewSaved();
        activity.analysisUpdated();
    }

    private void updateScreenAwake() {
        layout.setKeepScreenOn(live && !hot && (reviewing || tuner != null));
    }

    void start(boolean analyze) {
        if (live) return;
        live = true;
        recovered = false;
        running = !reviewing && (resume || analyze);
        resume = false;
        hot = false;
        thermal = ThermalGuard.observe(activity,this::thermal);
        boot();
    }

    private void boot() {
        long token = ++generation;
        ready = failed = false;
        power.setText(SearchProfile.NAMES[profile.mode]);
        power.setContentDescription(activity.getString(R.string.performance_state,SearchProfile.NAMES[profile.mode]));
        position(false);
        engine.startEngine(renju,profile,new EngineManager.EngineCallback() {
            public void onReady() {
                activity.runOnUiThread(() -> {
                    if (token != generation || !live) return;
                    ready = true;
                    position(false);
                });
            }
            public void onAnalysisOutput(long id, String frame) {
                List<Candidate> parsed = Candidate.parse(frame);
                activity.runOnUiThread(() -> {
                    if (token != generation || id < 0 || id != request || !live) return;
                    if (reviewing) consumeReview(parsed);
                    else if (running && !parsed.isEmpty()) display(parsed);
                });
            }
            public void onProcessLost(String reason) {
                activity.runOnUiThread(() -> {
                    if (token != generation || !live) return;
                    // Android can reclaim a child when the tablet wakes. Retry once
                    // per foreground session, without replaying the last stale frame.
                    if (hot || recovered || (!ready && profile.mode>=SearchProfile.FAST)) {
                        fail(reason);
                        return;
                    }
                    recovered=true;
                    boot();
                });
            }
            public void onError(String reason) { activity.runOnUiThread(() -> fail(reason)); }
            private void fail(String reason) {
                if (token != generation || !live) return;
                if (!hot && profile.mode>=SearchProfile.FAST) {
                    // Preserve the selected preference. Fall back only for this session.
                    recovered=true;
                    profile=SearchProfile.forMode(activity,SearchProfile.HIGH);
                    activity.tip("当前档位不可用，已临时切回高性能");
                    boot();
                    return;
                }
                generation++;
                ready = false;
                failed = true;
                stop();
                status.setText(activity.getString(R.string.engine_failure,reason));
            }
        });
    }

    void rule(boolean value) {
        boolean changed = renju != value;
        renju = value;
        if (!live || !changed || tuner != null) return;
        // Loading may still be waiting for the handshake with the previous rule.
        if (!ready) boot();
        else engine.changeRule(value);
    }

    void position(boolean debounce) {
        hold.finish(false);
        coveredFrame = null;
        boolean dragging = activity.seeking();
        if (revision != board.revision() || reviewRule != renju) {
            if (reviewing) engine.stopAnalysis();
            reviews.keep(report);
            reviewing = false;
            revision = board.revision();
            reviewRule = renju;
            report = reviews.isEmpty() ? null : reviews.find(board.getFullHistory(),board.setupCount(),board.firstBlack(),renju);
        } else if (reviewing && ready && !hot && request >= 0) {
            // Moving the review cursor must not restart an in-flight bounded search.
            activity.analysisUpdated();
            return;
        }
        updateScreenAwake();
        if (tuner != null) return;
        request = -1;
        ui.removeCallbacks(queued);
        ui.removeCallbacks(nextLocal);
        ui.removeCallbacks(stalled);
        candidates = Collections.emptyList();
        positionKey=null;
        boolean finished = !dragging && board.outcome().code != BoardResult.NONE;
        if (finished && running) {
            engine.stopAnalysis();
            running = false;
        }
        forcing=running && live && !dragging && !hot && !failed ? board.tactics() : ForcingMoves.QUIET;
        layout.setAnalyzing(running);
        board.setAnalyzing(running);
        boolean canRewind = finished && board.getDisplayCount()>0;
        action.setEnabled(reviewing || !finished || canRewind);
        action.setAlpha(action.isEnabled() ? 1f : .5f);
        action.setText(reviewing ? "暂停复盘" : canRewind ? "回看分析" : finished ? "棋局已结束"
                : failed ? "重试分析" : running ? "停止分析" : "开始分析");
        actionStyle(running || reviewing);
        light.getBackground().setTint(activity.getResources().getColor(
                failed ? R.color.danger : !ready ? R.color.inactive : running ? R.color.accent : R.color.ready));
        if (finished && !reviewing) status.setText(canRewind ? "第 " + board.getDisplayCount() + " 手 · 终局" : "摆棋局面 · 终局");
        else if (hot) status.setText("设备过热 · 冷却后恢复");
        else if (failed) status.setText("智子启动失败，请重试");
        else if (!ready) status.setText(R.string.loading);
        else if (running) status.setText(dragging ? "松手后分析" : "智子 b24 思考中…");
        else UiTheme.update(status,"智子 b24");
        activity.analysisUpdated();
        if (reviewing) { nextReview(); return; }
        if (!running) return;
        UiTheme.update(pointLabel,activity.getString(R.string.recommend));
        best.setText("—");
        score.setText("—");
        balance.update(-1);
        label.setText(board.isBlackTurn() ? "黑方得分率" : "白方得分率");
        visits.setText("—");
        UiTheme.update(sampleLabel,activity.getString(R.string.visits));
        layout.trialAvailable(false);
        if (dragging || hot || !live || failed) return;
        if (forcing.noLegalBlock()) {
            // The only block is itself forbidden. Never put an illegal move
            // in the candidate list or send the player to an empty trial.
            if (ready) engine.stopAnalysis();
            status.setText(activity.getString(R.string.impossible,forcing.label(),board.forbiddenReason(forcing.point)));
            action.setText("收起分析");
            pointLabel.setText(R.string.threat);
            best.setText(forcing.label());
            score.setText("0.0%");
            balance.update(0f);
            sampleLabel.setText(R.string.prohibited);
            visits.setText(board.forbiddenReason(forcing.point));
            return;
        }
        if (!forcing.lines.isEmpty()) {
            if (ready) engine.stopAnalysis();
            render(forcing.lines,0,-1,0,true);
            return;
        }
        if (forcing.mustBlock()) {
            String point=forcing.label();
            pointLabel.setText(R.string.must_block);
            best.setText(point);
            status.setText(activity.getString(R.string.only_block,point));
            board.markBlock(forcing.point);
        }
        positionKey=board.analysisKey();
        Frame previous=recent.get(positionKey);
        if (previous!=null) {
            render(previous.choices,previous.visits,-1,0,previous.solved);
            if (previous.solved) {
                // Even when no new search is needed, stop the one on the old board.
                if (ready) engine.stopAnalysis();
                return;
            }
            UiTheme.update(status,ready ? "上次结果 · 更新中" : "上次结果 · 载入中");
        }
        if (!ready) return;
        if (debounce) ui.postDelayed(queued,85);
        else search();
    }

    private void actionStyle(boolean active) {
        // Keep a single background through the press and the change to Stop.
        if (action.isActivated()==active) return;
        action.setActivated(active);
        action.setCompoundDrawablesRelativeWithIntrinsicBounds(active ? R.drawable.ic_halt : R.drawable.ic_start,0,0,0);
    }

    private void search() {
        if (!running || !ready || !live || hot || activity.seeking()) return;
        started = SystemClock.elapsedRealtime();
        initialEvals = -1;
        request = engine.analyze(board.engineLine(),board.isBlackTurn(),0);
        expectFrame();
    }

    void onSheetsClosed() {
        // A button may open another sheet or commit a variation in this same event.
        if (coveredFrame == null) return;
        ui.post(() -> {
            if (!live || !running || board.glancing() || !activity.sheets.isEmpty() || coveredFrame == null) return;
            Runnable last = coveredFrame;
            coveredFrame = null;
            last.run();
        });
    }

    private void display(List<Candidate> moves) {
        List<Candidate> legal = new ArrayList<>(moves.size());
        long total = 0;
        for (Candidate move : moves) {
            int point=move.row*15+move.col;
            if (!board.legal(point) || (forcing.mustBlock() && forcing.point!=point)) continue;
            legal.add(move);
            total += move.visits;
        }
        if (legal.isEmpty()) return;
        Collections.sort(legal,(x,y) -> Integer.compare(x.order,y.order));
        Candidate top = legal.get(0);
        Candidate root = moves.get(0);
        boolean solved = top.proof > 0 || board.completes(top.row*15+top.col);
        if (solved) {
            // Stop even while the board is covered by a modal preview.
            ui.removeCallbacks(stalled);
            request = -1;
            engine.stopAnalysis();
        } else expectFrame();
        long now = SystemClock.elapsedRealtime();
        if (initialEvals < 0) {
            initialEvals = root.evaluations;
            started = now;
        }
        long elapsed = now - started;
        long count = root.total > 0 ? root.total : total;
        if (positionKey!=null) recent.put(positionKey,new Frame(legal,count,solved));
        if (board.glancing() || !activity.sheets.isEmpty()) {
            // Freeze the visible line during a hold or a modal preview. Search
            // continues and only its most recent valid frame needs to be drawn.
            coveredFrame = () -> render(legal,count,root.evaluations,elapsed,solved);
            return;
        }
        coveredFrame = null;
        render(legal,count,root.evaluations,elapsed,solved);
    }

    private void render(List<Candidate> legal,long count,long evaluations,long elapsed,boolean solved) {
        Candidate top = legal.get(0);
        candidates = legal;
        activity.candidatesUpdated();
        board.showCandidates(legal,top);
        displayedVisits=count;
        metrics(null);
        layout.trialAvailable(true);
        String speed = "";
        if (elapsed >= 1000 && evaluations >= initialEvals && initialEvals >= 0) {
            long rate = Math.round((evaluations - initialEvals) * 1000.0 / elapsed);
            speed = " · " + rate + " 次/秒";
        }
        if (solved) {
            String result;
            if (top.refuted()) result=activity.getString(R.string.unanswerable,
                    board.isBlackTurn() ? "白方" : "黑方",forcing.threats);
            else if (top.proof>1) result=activity.getString(R.string.proof_line,top.label,top.proof);
            else if (top.proof==1 && legal.size()>1 && legal.get(1).proof==1)
                result=activity.getString(R.string.direct_wins,legal.size());
            else result=activity.getString(R.string.proof_move,top.label);
            status.setText(layout.isCompact() ? result+" · "+activity.getString(R.string.variation) : result);
            action.setText("收起分析");
            return;
        }
        boolean compact = layout.isCompact();
        if (forcing.mustBlock()) {
            UiTheme.update(status,compact ? "必防 "+top.label+"  "+top.percent+"% · 试走 ›"
                    : activity.getString(R.string.only_block,top.label)+speed);
            return;
        }
        UiTheme.update(status,compact ? top.label + "  " + top.percent + "% · " + legal.size() + "点  试走 ›"
                : "智子 b24 · " + legal.size() + "点" + speed);
    }

    // A held alternative has its own score and visits. Do not pair the
    // main recommendation's numbers with a different line on the board.
    void metrics(Candidate preview) {
        boolean focused=preview!=null;
        Candidate c=focused ? preview : candidates.get(0);
        UiTheme.update(pointLabel,activity.getString(c.refuted() ? R.string.try_block
                : forcing.mustBlock() ? R.string.must_block : focused ? R.string.held_candidate : R.string.recommend));
        UiTheme.update(sampleLabel,activity.getString(c.proof>0 ? R.string.verified_line
                : focused ? R.string.held_visits : R.string.visits));
        UiTheme.update(best,c.label);
        balance.update(board.isBlackTurn() ? c.score : 1f-c.score);
        UiTheme.update(score,c.percent+"%");
        UiTheme.update(visits,c.proof>0 ? c.proof+" 手" : Candidate.compact(focused ? c.visits : displayedVisits));
    }

    private void variations() {
        List<Candidate> snapshot = candidates;
        if (!live || !running || snapshot.isEmpty()) return;
        if (snapshot.size()==1) {
            activity.variation(snapshot.get(0));
            return;
        }
        long snapshotRevision = board.revision();
        int cursor = board.getDisplayCount();
        boolean rule = renju;
        android.widget.LinearLayout list = new android.widget.LinearLayout(activity);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        int inset = UiTheme.dp(activity,12);
        list.setPadding(inset,0,inset,inset);
        android.app.Dialog dialog = new UiDialog.Builder(activity).title(snapshot.get(0).refuted() ? "选择防点" : "选择试走变化")
                .input(list).negative("关闭",null).show();
        for (int i = 0; i < snapshot.size(); i++) {
            CandidateRow row = (CandidateRow)activity.getLayoutInflater().inflate(R.layout.candidate_row,list,false);
            row.bind(snapshot.get(i),i == 0);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                // A solved position has no live request, but the selected line is still valid.
                if (live && running && snapshotRevision == board.revision()
                        && cursor == board.getDisplayCount() && renju == rule) activity.variation(row.selection());
                else activity.tip(activity.getString(R.string.old_variation));
            });
            list.addView(row);
        }
    }

    private void performance() {
        if (tuner != null) return;
        PowerSheet.show(activity,profile,hot || reviewing ? null : this::tune,this::chooseProfile);
    }

    private void chooseProfile(int mode) {
        if (tuner!=null) return;
        if (mode==profile.mode) {
            // Confirming a temporary fallback makes that user's choice persistent.
            profile.save(activity);
            return;
        }
        SearchProfile next=SearchProfile.forMode(activity,mode);
        if (next.mode!=mode) {
            activity.tip("可用资源不足，已保留当前档位");
            return;
        }
        profile=next;
        recovered=false;
        profile.save(activity);
        if (live) boot();
    }

    private void tune() {
        if (!live || tuner != null || hot) return;
        boolean resumeSearch = running;
        stop();
        running = resumeSearch;
        ready = false;
        engine.stopEngine();
        long token = ++generation;
        tuner = new DeviceTuner(engine,SearchProfile.lowMemory(activity),new DeviceTuner.Listener() {
            public void progress(int step, int total, String test) {
                activity.runOnUiThread(() -> {
                    if (token == generation && live && tuner != null)
                        status.setText(activity.getString(R.string.tuning_progress,step,total,test));
                });
            }
            public void complete(DeviceTuner.Result result) {
                activity.runOnUiThread(() -> {
                    if (token != generation || !live || tuner == null) return;
                    SearchProfile.saveTuning(activity,result);
                    profile = SearchProfile.current(activity);
                    finishTuning();
                    PowerSheet.results(activity,profile,result,AnalysisController.this::chooseProfile);
                });
            }
            public void failed() {
                activity.runOnUiThread(() -> {
                    if (token != generation || !live || tuner == null) return;
                    finishTuning();
                    android.widget.Toast.makeText(activity,"测速未完成，继续使用原配置",android.widget.Toast.LENGTH_SHORT).show();
                });
            }
        });
        power.setEnabled(false);
        actionStyle(true);
        action.setText("取消测速");
        action.setEnabled(true);
        action.setAlpha(1f);
        status.setText("准备本机测速…");
        activity.analysisUpdated();
        updateScreenAwake();
        tuner.start();
    }

    private void finishTuning() {
        DeviceTuner current = tuner;
        if (current == null) return;
        tuner = null;
        current.cancel();
        power.setEnabled(true);
        if (live) boot();
    }

    private void thermal(boolean severe) {
        if (!live || hot == severe) return;
        hot = severe;
        if (hot && tuner != null) {
            finishTuning();
            return;
        }
        if (hot && (running || reviewing)) engine.stopAnalysis();
        position(false);
    }

    void pauseDrag() {
        if (!running) return;
        if (ready) engine.stopAnalysis();
        position(false);
    }
    boolean active() { return running || resume; }
    void stop() {
        boolean wasReview = reviewing;
        if ((running || reviewing) && ready) engine.stopAnalysis();
        reviewing = false;
        running = resume = false;
        position(false);
        if (wasReview) activity.reviewSaved();
    }
    void background() {
        if (!live) return;
        boolean restart = running;
        live = false;
        if (thermal != null) thermal.close();
        thermal = null;
        finishTuning();
        generation++;
        stop();
        resume = restart;
        ready = false;
        engine.stopEngine();
    }
    void destroy() {
        live = false;
        generation++;
        if (thermal != null) thermal.close();
        finishTuning();
        ui.removeCallbacksAndMessages(null);
        engine.shutdown();
    }
}
