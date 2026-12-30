package com.gomoku;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.PowerManager;
import android.os.Bundle;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Coordinates study state, review, and persistence. Search and file I/O own separate lifecycles. */
public class MainActivity extends StudyActivity {
    private BoardView board;
    private TextView count, turn, brand, returnButton;
    private int returnPly;
    private MoveSlider history;
    private View setupTurn;
    private AnalysisController analysis;
    private StudyInspector inspector;
    private PositionSummary summary;
    private ContinuationBar continuations;
    private MoveStrip moveStrip;
    private ReviewPanel sheet;
    private android.app.Dialog reviewDialog;
    private StudyDocuments documents;
    private LaunchMotion opening;
    private RecordManager records;
    private SgfIO.Game game = new SgfIO.Game();
    private boolean renju, numbers, showForbidden = true, applying, dragging, resume;
    private String extras,recordId,serialized;
    private java.util.BitSet annotatedPlies;
    private long documentRevision = -1, studyNumber;
    private Toast message;
    private android.app.Dialog form;
    private EditorDraft.Capture capture;

    private static final class Retained {
        EditorDraft draft;
        StudyDocuments.Incoming incoming;
        LibraryTransfer transfer;
        AnalysisController.Recent recent;
        long study;
        int returnPly;
    }
    // Session-only. Never copy a removed variation into a library row or an export.
    private String undoPruning;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        UiTheme.applySystemBars(this);
        opening=LaunchMotion.install(this,state);
        board = findViewById(R.id.boardView);
        history = findViewById(R.id.history);
        // The model owns the cursor. Framework view-state restoration is otherwise applied a second time.
        history.setSaveEnabled(false);
        count = findViewById(R.id.count);
        turn = findViewById(R.id.tvTurnStatus);
        brand = findViewById(R.id.brand);
        returnButton = findViewById(R.id.btnReturnPly);
        records = new RecordManager(this);
        documents = new StudyDocuments(this,records,state);
        analysis = new AnalysisController(this,createEngineManager());
        summary = findViewById(R.id.positionSummary);
        continuations = findViewById(R.id.continuations);
        moveStrip = findViewById(R.id.moveStrip);
        summary.setOnClickListener(v -> {
            if (summary.comparing()) reviewVariation(board.getDisplayCount());
            else comment();
        });
        inspector = findViewById(R.id.inspector);
        inspector.attach(this,analysis);
        resume = state != null && state.getBoolean("analyzing");
        bind();
        if (!restore(false)) {
            setRule(false);
            refresh();
        }
        if (state != null && state.getBoolean("reviewing")) analysis.resumeReview();
        if (state != null && state.getBoolean("reportVisible")) {
            android.content.res.Configuration config = getResources().getConfiguration();
            if (StudyLayout.tablet(config.screenWidthDp,config.screenHeightDp)) inspector.showReview();
            else reviewSheet();
        }
        if (state == null) documents.receive(getIntent());
        Retained retained = (Retained)getLastNonConfigurationInstance();
        if (retained == null) return;
        if (retained.draft != null) {
            EditorDraft draft = retained.draft;
            if (draft.kind == EditorDraft.Kind.NOTE)
                new AnnotationSheet(this,board,game,this::edited,draft);
            else if (draft.kind == EditorDraft.Kind.DETAILS)
                StudyDetails.show(this,game,this::edited,draft);
            else if (draft.kind == EditorDraft.Kind.TRIAL)
                new VariationPreview(this,board,renju,draft.candidate,draft.trialStart,draft);
            else documents.restoreDraft(draft);
        }
        studyNumber=retained.study;
        analysis.recent=retained.recent;
        returnPly=retained.returnPly;
        bindReturn();
        documents.reattach(retained.transfer);
        documents.resumeImport(retained.incoming);
    }

    void rememberForm(android.app.Dialog dialog,EditorDraft.Capture source) {
        form=dialog;
        capture=source;
        dialog.setOnDismissListener(d -> {
            if (form==dialog) { form=null; capture=null; }
        });
    }

    @Override public Object onRetainNonConfigurationInstance() {
        Retained state = new Retained();
        if (form != null && form.isShowing()) state.draft = capture.collect();
        state.incoming = documents.retainImport();
        state.transfer = documents.detach();
        state.study=studyNumber;
        state.recent=analysis.recent;
        state.returnPly=returnPly;
        return state;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        documents.receive(intent);
    }

    EngineManager createEngineManager() { return new EngineManager(this); }

    // One anchor for nested inspections. A real edit or a switch to another
    // variation clears it. A short tap on a stone never seeks.
    private void bindReturn() {
        if (returnPly>board.getTotalCount() || (!dragging && returnPly==board.getDisplayCount()))
            returnPly=0;
        if (returnPly<=0) {
            returnButton.setVisibility(View.GONE);
            return;
        }
        if (returnButton.getVisibility()==View.VISIBLE) return;
        returnButton.setText(getString(R.string.return_to_ply,returnPly));
        returnButton.setVisibility(View.VISIBLE);
        UiTheme.reveal(returnButton);
    }

    private void bind() {
        board.onRecall(ply -> {
            if (dragging) return;
            if (returnPly==0) returnPly=board.getDisplayCount();
            board.review(ply);
        });
        returnButton.setOnClickListener(v -> {
            if (returnPly>0 && !dragging) board.review(returnPly);
        });
        board.setBeforeBranch((x,y,color) -> {
            int end=game.setup+board.getDisplayCount();
            int existing=game.continuation(end,x,y,color);
            if (existing>=0) {
                game.select(existing);
                apply(game,end);
                return false;
            }
            if (end >= GamePosition.LIMIT) {
                tip("已达棋谱手数上限，可回退后继续研究");
                return false;
            }
            if (end == game.moves.size()) {
                if (game.fits(end+1)) return true;
                tip("棋谱已满，请先整理分支");
                return false;
            }
            if (!game.archive(game.moves,end+1)) {
                tip("变化已满，请另存或整理分支后继续");
                return false;
            }
            invalidateExtras();
            UiTheme.reveal(count);
            count.announceForAccessibility("原线路已保留");
            return true;
        });
        board.setOnTurnChangeListener(black -> {
            if (applying) return;
            boolean edited = documentRevision != board.revision();
            if (edited) {
                returnPly=0;
                undoPruning = null;
                game.setup = board.setupCount();
                game.firstBlack = board.firstBlack();
                game.moves.clear();
                game.moves.addAll(board.getFullHistory());
                documentRevision = board.revision();
                serialized = null;
            }
            refresh();
            // Cursor changes during a scrub are previews. Visiting the last move
            // on the way back must not end a previously active analysis.
            if (edited || !dragging) analysis.position(true);
            if (!dragging) persist();
        });
        findViewById(R.id.btnScan).setOnClickListener(v -> documents.scan());
        findViewById(R.id.btnLibrary).setOnClickListener(v -> documents.library());
        findViewById(R.id.btnSave).setOnClickListener(v -> documents.save(game.name));
        findViewById(R.id.btnMenu).setOnClickListener(this::menu);
        findViewById(R.id.btnPrev).setOnClickListener(v -> board.prevMove());
        findViewById(R.id.btnPrev).setOnLongClickListener(v -> { board.review(0); return true; });
        findViewById(R.id.btnNext).setOnClickListener(v -> board.nextMove());
        findViewById(R.id.btnNext).setOnLongClickListener(v -> { board.review(board.getTotalCount()); return true; });
        findViewById(R.id.btnClear).setOnClickListener(v -> {
            if (canSave()) open(new SgfIO.Game());
            else if (records.canRestore()) restore(true);
        });
        findViewById(R.id.btnShowNumbers).setOnClickListener(v -> {
            numbers = !numbers;
            board.setShowNumbers(numbers);
            v.setSelected(numbers);
            persist();
        });
        findViewById(R.id.quickOpen).setOnClickListener(v -> documents.importSgf(0));
        findViewById(R.id.quickPaste).setOnClickListener(v -> documents.importSgf(1));
        findViewById(R.id.btnReview).setOnClickListener(v -> {
            if (board.getTotalCount()==0) return;
            if (inspector.showingReview()) leaveReport();
            else if (inspector.getVisibility()==View.VISIBLE) {
                if (analysis.active() && !analysis.busy()) analysis.stop();
                inspector.showReview();
            } else reviewSheet();
        });
        findViewById(R.id.btnPass).setOnClickListener(v -> board.passTurn());
        findViewById(R.id.btnFreestyle).setOnClickListener(v -> changeRule(false));
        findViewById(R.id.btnRenju).setOnClickListener(v -> changeRule(true));
        count.setOnClickListener(v -> lines());
        findViewById(R.id.showTree).setOnClickListener(v -> tree());
        turn.setOnClickListener(v -> comment());
        brand.setOnClickListener(v -> details());
        history.onPrecisionChanged(this::previewPly);
        history.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) { board.review(value); previewPly(); }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
                analysis.pauseDrag();
                previewPly();
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                // On interruption MoveSlider has rolled its progress back.
                board.review(bar.getProgress());
                dragging = false;
                bindReturn();
                ((StudyLayout)findViewById(R.id.studyLayout)).previewPly(null,0f);
                persist();
                analysis.position(false);
            }
        });
    }

    boolean seeking() { return dragging; }

    private void previewPly() {
        if (!dragging)return;
        int cursor=board.getDisplayCount();
        String label="开局";
        if(cursor>0) {
            int[] m=game.moves.get(game.setup+cursor-1);
            label="第 "+cursor+" 手  ·  "+(m[2]==1?"黑 ":"白 ")+(m[0]<0?"停一手":Coordinates.label(m[0],m[1]));
        }
        if (history.precise())label="细调   "+label;
        ((StudyLayout)findViewById(R.id.studyLayout)).previewPly(label,cursor/(float)history.getMax());
    }

    private void menu(View anchor) {
        StudyMenu menu = new StudyMenu(this);
        menu.add(R.drawable.ic_import_file,"导入 SGF",documents::importMenu);
        if (canSave()) menu.add(R.drawable.ic_export_file,"导出当前棋谱",() -> documents.exportOptions(snapshot(game.name)));
        menu.add(R.drawable.ic_info,"棋局信息",this::details);
        menu.group();
        menu.add(R.drawable.ic_pencil,"注释与标记",this::comment);
        if (game.annotated()) menu.add(R.drawable.ic_notes,getString(R.string.annotation_index),this::annotations);
        if (!game.alternatives.isEmpty())
            menu.add(R.drawable.ic_branch,"变化分支  ·  " + game.alternatives.size(),this::lines);
        if (undoPruning != null) menu.add(R.drawable.ic_revert,"撤销移除变化",this::undoRemoval);
        if (renju) menu.add(R.drawable.ic_eye,showForbidden ? "隐藏禁手标记" : "显示禁手标记",() -> {
            showForbidden = !showForbidden;
            board.setShowForbidden(showForbidden);
            persist();
        });
        if (findViewById(R.id.btnPass).getVisibility() != View.VISIBLE && board.outcome().code == BoardResult.NONE)
            menu.add(R.drawable.ic_pass,"停一手",board::passTurn);
        if (canSave() && records.canRestore()) menu.add(R.drawable.ic_revert,"恢复上一局",() -> restore(true));
        menu.group();
        menu.add(R.drawable.ic_manual,"关于弈研",() -> startActivity(new Intent(this,AboutActivity.class)));
        menu.show(anchor);
    }

    private void details() { StudyDetails.show(this,game,this::edited,null); }

    private void invalidateExtras() {
        extras=null;
        annotatedPlies=null;
    }

    private void edited() {
        undoPruning = null;
        invalidateExtras();
        refresh();
        persist();
    }

    private void undoRemoval() {
        if (undoPruning==null) return;
        GameRecord old=snapshot(game.name);
        old.extras=undoPruning;
        try {
            // Validate the entire saved tree before modifying the current study.
            game=RecordManager.decode(old);
        } catch (org.json.JSONException | IllegalArgumentException e) {
            tip("无法撤销，当前棋谱已保留");
            return;
        }
        extras=undoPruning;
        undoPruning=null;
        refresh();
        persist();
        tip("已恢复移除的变化");
    }

    private void reviewSheet() {
        if (reviewDialog != null && reviewDialog.isShowing()) return;
        ReviewPanel panel = (ReviewPanel)getLayoutInflater().inflate(R.layout.review_report,null);
        sheet = panel;
        panel.attach(this,analysis,() -> {
            if (reviewDialog != null) reviewDialog.dismiss();
        },false);
        reviewDialog = new UiDialog.Builder(this).title("整局复盘").input(panel).negative("关闭",null).show();
        reviewDialog.setOnDismissListener(d -> {
            if (reviewDialog == d) { sheet = null; reviewDialog = null; }
        });
    }

    void variation(Candidate move) {
        new VariationPreview(this,board,renju,move,board.getDisplayCount(),null);
    }

    void reviewVariation(int ply) {
        ReviewReport report = analysis.report();
        Candidate move = report == null ? null : report.suggestion(ply);
        if (move != null) new VariationPreview(this,board,renju,move,ply,null);
        else tip(getString(R.string.old_variation));
    }

    void commit(int startPly,List<int[]> additions) {
        GamePosition trial = new GamePosition();
        trial.load(game.moves.subList(0,game.setup+startPly),game.setup,game.firstBlack);
        for (int[] move : additions) {
            if (!trial.play(move[0],move[1])) { tip("无法加入这条变化"); return; }
        }
        int shared = SgfIO.Game.prefix(game.moves,trial.entries);
        if (shared == trial.entries.size()) {
            leaveReport();
            board.review(trial.total());
            return;
        }
        int existing=game.continuation(trial.entries);
        if (existing>=0) {
            leaveReport();
            game.select(existing);
            apply(game,trial.end()-1);
            return;
        }
        if (shared < game.moves.size() ? !game.archive(game.moves,trial.entries.size()) : !game.fits(trial.entries.size())) {
            tip("变化已满，未改动棋盘");
            return;
        }
        leaveReport();
        game.moves.clear();
        game.moves.addAll(trial.entries);
        apply(game,-1);
    }

    @Override public void onBackPressed() {
        if (inspector.showingReview()) leaveReport();
        else super.onBackPressed();
    }

    void leaveReport() {
        if (reviewDialog != null) reviewDialog.dismiss();
        if (inspector.showingReview()) inspector.showSteps();
        if (board.comparisonPoint()>=0) compare(-1,-1);
    }

    void compare(int actual,int best) {
        board.compare(actual,best);
        refresh();
    }

    @Override void onSheetsClosed() {
        if (analysis != null) analysis.onSheetsClosed();
        if (documents != null) documents.afterSheets();
    }

    void candidatesUpdated() { inspector.candidatesUpdated(); }

    void analysisUpdated() {
        if (summary.comparing() && board.comparisonPoint()<0) refresh();
        inspector.bind();
        if (sheet != null) sheet.refresh();
    }
    void reviewSaved() { if (!applying) persist(); }
    String diagram() { return BoardDiagram.freeze(board,renju,numbers,game.marks(board.getDisplayCount())); }

    void comment() {
        new AnnotationSheet(this,board,game,this::edited,null);
    }

    private void annotations() {
        SgfIO.Game document=game;
        long revision=board.revision();
        new AnnotationIndex(this,game,board.getDisplayCount(),(branch,ply,edit) -> {
            if (document!=game || revision!=board.revision()) return;
            if (branch<0) board.review(ply);
            else {
                game.select(branch);
                apply(game,ply==0 ? -2 : game.setup+ply-1);
            }
            if (edit) comment();
        });
    }

    void follow(int point,long revision,int ply) {
        if (revision!=board.revision() || ply!=board.getDisplayCount() || ply>=board.getTotalCount()) return;
        int end=game.setup+ply;
        int x=point<0 ? -1 : point%15, y=point<0 ? -1 : point/15;
        int[] move=game.moves.get(end);
        if (move[0]==x && move[1]==y) { board.nextMove(); return; }
        int alternate=game.continuation(end,x,y,board.isBlackTurn()?1:2);
        if (alternate<0) return;
        game.select(alternate);
        apply(game,end);
    }

    void selectFromTree(int branch,int ply) {
        if (branch<0) {
            board.review(ply);
            return;
        }
        if (branch>=game.alternatives.size()) return;
        game.select(branch);
        apply(game,ply==0 ? -2 : game.setup+ply-1);
    }

    void tree() {
        if (game.alternatives.isEmpty()) return;
        if (inspector.getVisibility()==View.VISIBLE && !analysis.active()) {
            inspector.showSteps();
            return;
        }
        long revision=board.revision();
        VariationTree map=new VariationTree(this,null);
        map.setId(R.id.branchTree);
        int height=getResources().getConfiguration().screenHeightDp;
        android.app.Dialog dialog=new UiDialog.Builder(this).title(getString(R.string.variation_tree))
                .width(620).panel(map,Math.max(102,Math.min(height-182,Math.min(470,40+(game.alternatives.size()+1)*68))))
                .negative("关闭",null).positive("整理分支",this::lines).show();
        map.bind(game,revision,board.getDisplayCount(),(branch,ply)->{
            dialog.dismiss();
            if (revision==board.revision()) selectFromTree(branch,ply);
        });
    }

    boolean hasTree() { return inspector.getVisibility()==View.VISIBLE && !analysis.active(); }

    void lines() {
        int n = game.alternatives.size();
        if (n == 0) {
            if (game.annotated()) { annotations(); return; }
            return;
        }
        SgfIO.Game document=game;
        long revision=board.revision();
        new BranchDialog(this,document,new BranchDialog.Actions() {
            private boolean current() { return game==document && board.revision()==revision; }
            public void select(int i) {
                if (!current()) return;
                int shared=SgfIO.Game.prefix(game.moves,game.alternatives.get(i));
                game.select(i);
                apply(game,shared < game.moves.size() ? shared : -1);
            }
            public void remove(java.util.BitSet indices) {
                if (!current() || indices.isEmpty()) return;
                undoPruning=snapshot(game.name).extras;
                game.prune(indices);
                invalidateExtras();
                refresh();
                persist();
                tip("已移除 " + indices.cardinality() + " 条变化，可在“更多”中撤销");
            }
        });
    }

    private void changeFirst(boolean black) {
        if (!game.setupOnly() || game.firstBlack==black || board.outcome().code!=BoardResult.NONE) return;
        game.firstBlack=black;
        apply(game,-1);
    }

    // Import, side selection and playback occupy the same row. Never move
    // the board when a first move is made or when a photograph is opened.
    private void bindPlayback(int total) {
        boolean setup=game.setupOnly();
        boolean opening=total==0 && !setup && game.alternatives.isEmpty();
        int timeline=setup || opening ? View.GONE : View.VISIBLE;
        findViewById(R.id.openingTools).setVisibility(opening ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnReview).setVisibility(total>0 ? View.VISIBLE : View.GONE);
        history.setVisibility(timeline);
        count.setVisibility(timeline);
        findViewById(R.id.btnPrev).setVisibility(timeline);
        findViewById(R.id.btnNext).setVisibility(timeline);
        if (!setup) {
            if (setupTurn!=null) setupTurn.setVisibility(View.GONE);
            return;
        }
        if (setupTurn==null) {
            setupTurn=this.<android.view.ViewStub>findViewById(R.id.turnStub).inflate();
            setupTurn.findViewById(R.id.chooseBlack).setOnClickListener(v->changeFirst(true));
            setupTurn.findViewById(R.id.chooseWhite).setOnClickListener(v->changeFirst(false));
        }
        setupTurn.setVisibility(View.VISIBLE);
        int black=0;
        for (int[] m:game.moves) if (m[2]==1) black++;
        TextView b=setupTurn.findViewById(R.id.setupBlackCount);
        TextView w=setupTurn.findViewById(R.id.setupWhiteCount);
        UiTheme.update(b,Integer.toString(black));
        UiTheme.update(w,Integer.toString(game.setup-black));
        b.setContentDescription(getString(R.string.black_total,black));
        w.setContentDescription(getString(R.string.white_total,game.setup-black));
        View first=setupTurn.findViewById(R.id.chooseBlack),second=setupTurn.findViewById(R.id.chooseWhite);
        first.setSelected(game.firstBlack);
        second.setSelected(!game.firstBlack);
        boolean playable=board.outcome().code==BoardResult.NONE;
        first.setEnabled(playable);
        second.setEnabled(playable);
    }

    private void refresh() {
        int current = board.getDisplayCount(), total = board.getTotalCount();
        boolean black = board.isBlackTurn();
        String title = board.outcome().code == BoardResult.NONE ? black ? "黑方落子" : "白方落子" : board.outcome().title();
        if (annotatedPlies==null) annotatedPlies=game.annotationPlies();
        String path=annotatedPlies.get(current) ? game.key(game.moves,game.setup+current) : null;
        java.util.Map<Integer,String> marks = path==null ? null : game.marks.get(path);
        if (marks==null) marks=java.util.Collections.emptyMap();
        String note=game.notes.get(path),name=game.titles.get(path);
        board.setMarks(marks);
        int[] junction=game.junction(current,black ? 1 : 2);
        board.setJunction(junction);
        continuations.bind(this,board.comparisonPoint()<0 ? junction : null,board.revision(),current);
        summary.bind(game,current,name,note,marks.size(),board.comparisonPoint());
        boolean annotated = !marks.isEmpty() || note!=null || name!=null;
        UiTheme.update(turn,title);
        turn.setContentDescription(title + (annotated ? "，查看注释" : "，添加注释与标记"));
        int result = board.outcome().code;
        View disk = findViewById(R.id.turnStone);
        disk.setVisibility(result == BoardResult.BOTH || result == BoardResult.DRAW ? View.INVISIBLE : View.VISIBLE);
        boolean blackLabel = result == BoardResult.NONE ? black : result != BoardResult.WHITE;
        disk.setBackgroundResource(blackLabel ? R.drawable.bg_stone_black : R.drawable.bg_stone_white);
        findViewById(R.id.btnShowNumbers).setSelected(numbers);
        boolean hasContent=canSave();
        // A blank board makes room for Undo in the same place as New Game.
        TextView fresh=findViewById(R.id.btnClear);
        boolean recover=!hasContent && records.canRestore();
        int titleRes=recover ? R.string.restore_game : R.string.new_game;
        if (!Integer.valueOf(titleRes).equals(fresh.getTag())) {
            fresh.setTag(titleRes);
            fresh.setText(titleRes);
            fresh.setContentDescription(recover ? "恢复上一局" : "新局，自动保留上一局");
            fresh.setCompoundDrawablesRelativeWithIntrinsicBounds(0,recover ? R.drawable.ic_revert : R.drawable.ic_plus,0,0);
        }
        fresh.setEnabled(hasContent || recover);
        fresh.setVisibility(hasContent || recover ? View.VISIBLE : View.GONE);
        View save=findViewById(R.id.btnSave);
        save.setEnabled(hasContent);
        save.setVisibility(hasContent ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnPass).setEnabled(board.outcome().code == BoardResult.NONE);
        findViewById(R.id.btnPrev).setEnabled(current > 0);
        findViewById(R.id.btnNext).setEnabled(current < total);
        bindPlayback(total);
        bindReturn();
        int oldTotal=history.getMax();
        if (oldTotal != Math.max(1,total)) history.setMax(Math.max(1,total));
        history.setEnabled(total > 0);
        if (!dragging && history.getProgress() != current) history.setProgress(current);
        boolean hasBranches = !game.alternatives.isEmpty();
        boolean menu = hasBranches || game.annotated();
        String suffix = " / " + total + (menu ? " ▾" : "");
        // Reserve both sides of the fraction for the longest step. Otherwise the
        // track moves under the finger when going from 100 to 99 or 10 to 9.
        if (oldTotal!=total || count.isClickable()!=menu) {
            int widest=(int)Math.ceil(count.getPaint().measureText(total+suffix))+UiTheme.dp(this,2);
            count.setMinWidth(Math.max(UiTheme.dp(this,48),widest));
        }
        UiTheme.update(count,current+suffix);
        count.setClickable(menu);
        count.setFocusable(menu);
        count.setTextColor(getResources().getColor(menu ? R.color.accent : R.color.muted));
        count.setContentDescription("第 " + current + " 手，共 " + total + " 手"
                + (hasBranches ? "，切换变化分支" : menu ? "，打开注释目录" : ""));
        UiTheme.update(brand,game.name == null || game.name.trim().isEmpty() ? "弈研" : game.name);
        brand.setContentDescription(brand.getText() + "，编辑棋局信息");
        moveStrip.bind(game,board);
        inspector.updateRecord(game,name,note);
    }

    private void setRule(boolean value) {
        renju = value;
        game.rule = value ? "renju" : "freestyle";
        board.setRenju(value);
        analysis.rule(value);
        findViewById(R.id.btnRenju).setSelected(value);
        findViewById(R.id.btnFreestyle).setSelected(!value);
    }

    private void changeRule(boolean value) {
        if (renju == value) return;
        setRule(value);
        refresh();
        analysis.position(false);
        persist();
    }

    private boolean ruleOf(SgfIO.Game next) {
        if (next.rule == null) return renju;
        String value = next.rule.trim().toLowerCase(Locale.US);
        if (value.contains("renju") || value.contains("有禁手") || value.contains("连珠")) return true;
        if (value.contains("free") || value.contains("无禁手") || value.equals("gomoku")) return false;
        return renju;
    }

    void open(SgfIO.Game next) { open(next,null); }

    void open(SgfIO.Game next,String reportText) { open(next,reportText,null,-1); }

    void openRecord(GameRecord record) throws org.json.JSONException {
        openRecord(record,RecordManager.decode(record));
    }

    void openRecord(GameRecord record,SgfIO.Game parsed) {
        open(parsed,record.report,record.id,record.index);
    }

    private void open(SgfIO.Game next,String reportText,String id,int cursor) {
        if (canSave()) {
            persist();
            records.keepPrevious();
        }
        boolean clear = next.moves.isEmpty() && !next.needsExtras() && android.text.TextUtils.isEmpty(next.name);
        if (clear) analysis.stop();
        studyNumber++;
        recordId = id;
        apply(next,cursor,reportText);
    }

    private void apply(SgfIO.Game next,int index) { apply(next,index,null); }

    private void apply(SgfIO.Game next, int index,String reportText) {
        displayPosition(next,index,reportText,null);
        persist();
    }

    private void displayPosition(SgfIO.Game next,int index,String reportText,String undo) {
        applying = true;
        try {
            boolean rule=ruleOf(next);
            board.loadPosition(next.moves,next.setup,next.firstBlack,index,rule);
            returnPly=0;
            undoPruning = undo;
            if (game != next) analysis.openReports(reportText);
            game = next;
            serialized = null;
            documentRevision = board.revision();
            invalidateExtras();
            board.setShowNumbers(numbers);
            board.setShowForbidden(showForbidden);
            setRule(rule);
        } finally { applying = false; }
        refresh();
        analysis.position(false);
    }

    private boolean restore(boolean previous) {
        try {
            JSONObject data = records.readSession(previous);
            if (data == null) return false;
            GameRecord saved = RecordManager.record(data);
            SgfIO.Game next = RecordManager.decode(saved);
            if (previous && canSave()) {
                persist();
                records.keepPrevious();
            }
            numbers = data.optBoolean("showNumbers",false);
            showForbidden = data.optBoolean("showForbidden",true);
            studyNumber++;
            recordId = saved.id;
            displayPosition(next,saved.index,saved.report,data.optString("undoPruning",null));
            // The validated strings are the exact history and annotations just loaded.
            // Keep them until the corresponding edit invalidates the cached snapshot.
            serialized=saved.movesData;
            extras=saved.extras;
            if (!previous) records.resumed(saved,numbers,showForbidden,undoPruning);
            persist();
            return true;
        } catch (Exception error) {
            if (!previous) records.protectDamagedSession();
            tip("存档无法读取，已保留原始内容");
            return false;
        }
    }

    GameRecord snapshot(String title) {
        GameRecord record = new GameRecord();
        record.name = title;
        record.id = recordId;
        if (serialized == null) serialized = GameRecord.serialize(game.moves);
        record.movesData = serialized;
        record.index = board.getCurrentIndex();
        record.moveCount = game.moves.size() - game.setup;
        record.setup = game.setup;
        record.firstBlack = game.firstBlack;
        record.renju = renju;
        if (extras == null && game.needsExtras()) extras = RecordManager.extras(game);
        record.extras = extras;
        record.report = analysis.saveReports();
        return record;
    }

    void openRecent(GameShelf.Item item) {
        if (!canSave()) documents.load(item,false);
    }
    void libraryChanged() { inspector.refreshRecent(); }
    boolean libraryBusy() { return documents.busy(); }
    long studyNumber() { return studyNumber; }
    String studyTitle() { return game.name; }
    void savedIfCurrent(GameRecord record,long study,String title) {
        // A write can finish after a new game or a shared document has opened.
        if (study!=studyNumber) return;
        if (android.text.TextUtils.equals(game.name,title)) saved(record);
        else { recordId=record.id; persist(); }
    }

    boolean linked() { return recordId != null; }
    void saved(GameRecord record) { recordId = record.id; game.name = record.name; refresh(); persist(); }
    void detached(String id) { if (id.equals(recordId)) { recordId = null; persist(); } }
    void renameIfOpen(GameRecord record) { if (record.id.equals(recordId)) saved(record); }
    boolean canSave() { return board.hasHistory() || game.needsExtras() || !android.text.TextUtils.isEmpty(game.name); }
    boolean isRenju() { return renju; }

    private void persist() {
        records.saveSession(snapshot(game.name),board.getCurrentIndex(),numbers,showForbidden,undoPruning);
    }

    void tip(String text) {
        if (message != null) message.cancel();
        message = Toast.makeText(this,text,Toast.LENGTH_SHORT);
        message.show();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code,result,data);
        documents.result(code,result,data);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("analyzing",analysis.active());
        state.putBoolean("reviewing",analysis.reviewing());
        state.putBoolean("reportVisible",inspector.showingReview() ||
                (reviewDialog != null && reviewDialog.isShowing()));
        documents.saveState(state);
    }
    // A secondary window may remain STARTED while the handset goes to sleep.
    // Release the child before the OS suspends our UID, without taking a wake lock.
    private final BroadcastReceiver screenState=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent event) {
            if (Intent.ACTION_SCREEN_OFF.equals(event.getAction())) {
                history.cancelTracking();
                analysis.background();
                persist();
            } else if (Intent.ACTION_SCREEN_ON.equals(event.getAction())) {
                startIfInteractive();
            }
        }
    };

    private void startIfInteractive() {
        PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
        if (power!=null && !power.isInteractive()) return;
        analysis.start(resume);
        resume=false;
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter events=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        events.addAction(Intent.ACTION_SCREEN_ON);
        if (Build.VERSION.SDK_INT>=33) registerReceiver(screenState,events,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenState,events);
        startIfInteractive();
    }
    @Override public void onUserInteraction() {
        super.onUserInteraction();
        finishOpening();
    }

    private void finishOpening() {
        if (opening==null) return;
        opening.finish();
        opening=null;
    }

    @Override protected void onPause() {
        analysis.hold.finish(true);
        history.cancelTracking();
        finishOpening();
        persist();
        super.onPause();
    }
    @Override protected void onStop() {
        unregisterReceiver(screenState);
        analysis.background();
        super.onStop();
    }
    @Override protected void onDestroy() {
        if (reviewDialog != null) reviewDialog.dismiss();
        documents.detach();
        analysis.destroy();
        super.onDestroy();
    }
}
