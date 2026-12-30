package com.gomoku;

import android.content.Context;
import android.view.View;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.util.AttributeSet;
import java.util.List;

/** In a large window the second column replaces the candidate and review sheets. */
public final class StudyInspector extends LinearLayout {
    private MainActivity owner;
    private AnalysisController analysis;
    private BoardView board;
    private View section, annotate, close, review, analyze, runReview;
    private TextView heading;
    private Runnable detachBack;
    private View record, choices, report, current;
    private ReviewPanel panel;
    private GridView grid;
    private View empty, stones;
    private TextView info, note, branches, calculating;
    private LinearLayout rows;
    private MoveLedger ledger;
    private VariationTree tree;
    private boolean showReport, searching, reviewing, attached, recordDirty;
    private SgfIO.Game document;
    private String currentTitle,currentNote;
    private long lastRevision = -1;
    private int lastRequestCount = -1;
    private int recentRequest;
    private LinearLayout recent;

    public StudyInspector(Context c,AttributeSet attrs) { super(c,attrs); }

    void attach(MainActivity activity, AnalysisController controller) {
        owner = activity;
        analysis = controller;
        board = owner.findViewById(R.id.boardView);
        if (getVisibility() == VISIBLE) bind();
    }

    // The same window can move between a narrow split and a tablet layout.
    // Keep only the latest document until the second column is actually needed.
    private void inflatePanel() {
        owner.getLayoutInflater().inflate(R.layout.study_inspector,this,true);
        section=findViewById(R.id.section);
        heading=findViewById(R.id.sectionTitle);
        annotate=findViewById(R.id.comment);
        close=findViewById(R.id.leaveReview);
        review=owner.findViewById(R.id.btnReview);
        analyze=owner.findViewById(R.id.btnStartAnalyze);
        runReview=owner.findViewById(R.id.runReview);
        record = findViewById(R.id.recordPage);
        choices = findViewById(R.id.choicesScroll);
        rows = findViewById(R.id.choiceRows);
        calculating = findViewById(R.id.calculating);
        choices.addOnLayoutChangeListener((view,l,t,r,b,oldL,oldT,oldR,oldB) -> {
            if (b-t == oldB-oldT) return;
            for (int i=0; i<rows.getChildCount(); i++) ((CandidateRow)rows.getChildAt(i)).fit(room());
        });
        report = findViewById(R.id.reportPage);
        panel = findViewById(R.id.reportContent);
        grid = findViewById(R.id.ledger);
        tree = findViewById(R.id.branchTree);
        stones = findViewById(R.id.stoneList);
        info = findViewById(R.id.recordInfo);
        note = findViewById(R.id.annotation);
        branches = findViewById(R.id.branch);
        empty = findViewById(R.id.emptyBoard);
        recent = findViewById(R.id.recentRows);
        panel.attach(owner,analysis,this::bind,true);
        ledger = new MoveLedger(grid,board);
        annotate.setOnClickListener(v -> owner.comment());
        note.setOnClickListener(v -> owner.comment());
        branches.setOnClickListener(v -> owner.lines());
        close.setOnClickListener(v -> owner.leaveReport());
        attached = true;
    }

    void updateRecord(SgfIO.Game game,String title,String text) {
        currentTitle=title;
        currentNote=text;
        if (document!=game && document!=null) {
            showReport=false;
            if (attached) {
                report.scrollTo(0,0);
                panel.resetChoice();
            }
        }
        document = game;
        recordDirty = true;
        if (board.getTotalCount()==0) showReport = false;
        bind();
    }

    private void showSetup(SgfIO.Game game) {
        // Match reading order on the board, even if AB/AW were entered out of order.
        byte[] cells=new byte[Coordinates.SIZE*Coordinates.SIZE];
        for (int[] m:game.moves) cells[m[1]*Coordinates.SIZE+m[0]]=(byte)m[2];
        StringBuilder black=new StringBuilder(),white=new StringBuilder();
        for (int p=0;p<cells.length;p++) if (cells[p]!=0) {
            StringBuilder row=cells[p]==1 ? black : white;
            if (row.length()>0) row.append('　');
            row.append(Coordinates.label(p%Coordinates.SIZE,p/Coordinates.SIZE));
        }
        UiTheme.update(stones.findViewById(R.id.setupBlackPoints),black.length()==0 ? "—" : black.toString());
        UiTheme.update(stones.findViewById(R.id.setupWhitePoints),white.length()==0 ? "—" : white.toString());
        stones.scrollTo(0,0);
    }

    // The editable note stays intact. Never lay out a multi-megabyte SGF
    // comment just to display a three-line excerpt during a seek.
    private static String preview(String s) {
        if (s==null || s.length()<=360) return s;
        return s.substring(0,Character.isHighSurrogate(s.charAt(359)) ? 359 : 360)+"…";
    }

    private void bindRecord(SgfIO.Game game) {
        recordDirty = false;
        int cursor = board.getDisplayCount();
        String text=preview(currentNote), title=preview(currentTitle);
        if (title!=null) text=text==null ? title : title+'\n'+text;
        note.setVisibility(text == null ? GONE : VISIBLE);
        if (text != null) UiTheme.update(note,text);
        if (!game.alternatives.isEmpty()) UiTheme.update(branches,owner.getString(R.string.variation_count,game.alternatives.size()));
        boolean blank = board.getTotalCount() == 0;
        boolean branched=!game.alternatives.isEmpty(), setup=game.setupOnly();
        stones.setVisibility(setup ? VISIBLE : GONE);
        tree.setVisibility(branched ? VISIBLE : GONE);
        grid.setVisibility(blank || branched ? GONE : VISIBLE);
        if (branched) tree.bind(game,board.revision(),cursor,owner::selectFromTree);
        else tree.clear();
        if (lastRevision != board.revision() || !branched && ledger.getCount()!=board.getTotalCount()) {
            // A hidden grid can still receive framework accessibility requests.
            // Its adapter must not change under it while another page is active.
            ledger.replace(branched ? java.util.Collections.emptyList() : game.moves.subList(game.setup,game.moves.size()),cursor);
            lastRevision = board.revision();
            if (setup) showSetup(game);
            UiTheme.update(info,setup ? owner.getString(R.string.setup_only,game.setup)
                    : game.setup == 0 ? owner.getString(R.string.total_moves,board.getTotalCount())
                    : owner.getString(R.string.setup_and_moves,game.setup,board.getTotalCount()));
        } else if (!branched) ledger.seek(cursor);
    }

    boolean showingReview() { return getVisibility() == VISIBLE && showReport; }

    // The activity should only intercept Back while the report is actually on
    // screen. A split-window change can hide this rail without destruction.
    private void syncNavigation() {
        if (review==null) return;
        boolean visible=showingReview() && isAttachedToWindow();
        boolean startHere=visible && !analysis.reviewing() && !analysis.busy();
        analyze.setVisibility(startHere ? GONE : VISIBLE);
        runReview.setVisibility(startHere ? VISIBLE : GONE);
        if (review.isSelected()!=visible) {
            review.setSelected(visible);
            review.setContentDescription(getResources().getString(visible ? R.string.return_position : R.string.full_review));
        }
        if (visible && detachBack==null && android.os.Build.VERSION.SDK_INT>=33) detachBack=registerBack(owner);
        else if (!visible) releaseBack();
    }

    @android.annotation.TargetApi(33)
    private static Runnable registerBack(MainActivity activity) {
        android.window.OnBackInvokedDispatcher dispatcher=activity.getOnBackInvokedDispatcher();
        android.window.OnBackInvokedCallback back=activity::leaveReport;
        dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,back);
        return () -> dispatcher.unregisterOnBackInvokedCallback(back);
    }

    private void releaseBack() {
        if (detachBack!=null) detachBack.run();
        detachBack=null;
    }

    @Override protected void onVisibilityChanged(View view,int visibility) {
        super.onVisibilityChanged(view,visibility);
        if (view==this) syncNavigation();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncNavigation();
    }

    @Override protected void onDetachedFromWindow() {
        releaseBack();
        recentRequest++;
        super.onDetachedFromWindow();
    }

    void showSteps() {
        showReport=false;
        bind();
    }

    void showReview() {
        showReport=true;
        bind();
    }

    void bind() {
        if (owner == null || getVisibility() != VISIBLE) return;
        if (!attached) inflatePanel();
        if (analysis.active() && !searching) showReport = false;
        searching = analysis.active();
        if (analysis.reviewing() && !reviewing) showReport = true;
        reviewing = analysis.reviewing();
        syncNavigation();
        boolean opening = !searching && !owner.canSave();
        boolean moves = !showReport && !searching && !opening;
        boolean branched = document!=null && !document.alternatives.isEmpty();
        int title=opening ? R.string.recent_games : showReport ? R.string.full_review :
                searching && analysis.tactics().noLegalBlock() ? R.string.blocked_heading :
                searching && analysis.tactics().threats>0 ? R.string.reply_lines :
                searching ? R.string.candidate_lines : branched ? R.string.variation_tree :
                document!=null && document.setupOnly() ? R.string.setup_position : R.string.moves;
        UiTheme.update(heading,getResources().getString(title));
        section.setVisibility(opening && recent.getChildCount()==0 ? GONE : VISIBLE);
        annotate.setVisibility(moves ? VISIBLE : GONE);
        branches.setVisibility(moves && branched ? VISIBLE : GONE);
        close.setVisibility(showReport ? VISIBLE : GONE);
        info.setVisibility(moves && (board.getTotalCount()>0 || board.setupCount()>0) ? VISIBLE : INVISIBLE);
        empty.setVisibility(!showReport && opening ? VISIBLE : GONE);
        record.setVisibility(moves ? VISIBLE : GONE);
        report.setVisibility(showReport ? VISIBLE : GONE);
        choices.setVisibility(!showReport && searching ? VISIBLE : GONE);
        if (searching && analysis.choices().isEmpty()) UiTheme.update(calculating,analysis.tactics().noLegalBlock()
                ? analysis.blockReason() : getResources().getString(R.string.calculating));
        calculating.setVisibility(!showReport && searching && analysis.choices().isEmpty() ? VISIBLE : GONE);
        if (recordDirty && !searching && !showReport) bindRecord(document);
        View page = showReport ? report : searching ? choices : opening ? empty : record;
        if (page != current && current != null) UiTheme.reveal(page);
        boolean entering=page!=current;
        current = page;
        if (entering && opening) refreshRecent();
        if (showReport) panel.refresh();
        else if (searching) render(analysis.choices());
    }

    void refreshRecent() {
        if (attached && current==empty) LibraryTransfer.recent(this,++recentRequest);
    }

    void recentLoaded(int request,List<GameShelf.Item> items) {
        if (request!=recentRequest || current!=empty || owner.isDestroyed()) return;
        int count=items.size();
        if (recent.getChildCount()>count) recent.removeViews(count,recent.getChildCount()-count);
        java.text.DateFormat dates=LibraryDialog.dateFormat();
        for (int i=0;i<count;i++) {
            GameShelf.Item item=items.get(i);
            View row=recent.getChildAt(i);
            if (row==null) {
                row=owner.getLayoutInflater().inflate(R.layout.library_item,recent,false);
                row.findViewById(R.id.recordMenu).setVisibility(GONE);
                row.setFocusable(true);
                recent.addView(row);
            }
            LibraryDialog.fill(row,item,dates);
            row.setOnClickListener(v -> owner.openRecent(item));
        }
        boolean reveal=count>0 && section.getVisibility()!=VISIBLE;
        section.setVisibility(count>0 ? VISIBLE : GONE);
        empty.findViewById(R.id.openingArt).setVisibility(count>0 ? GONE : VISIBLE);
        empty.findViewById(R.id.recentGames).setVisibility(count>0 ? VISIBLE : GONE);
        if (reveal) UiTheme.reveal(recent);
    }

    // A live frame does not change the move ledger or the review graph.
    void candidatesUpdated() {
        if (!attached || getVisibility()!=VISIBLE || !searching || showReport) return;
        calculating.setVisibility(GONE);
        render(analysis.choices());
    }

    private int room() {
        return choices.getHeight()-choices.getPaddingTop()-rows.getPaddingBottom();
    }

    private void render(List<Candidate> list) {
        if (list.isEmpty() && lastRequestCount==0) return;
        if (list.isEmpty()) choices.scrollTo(0,0);
        for (int i = 0; i < list.size(); i++) {
            if (i >= rows.getChildCount()) {
                CandidateRow row = (CandidateRow)owner.getLayoutInflater().inflate(R.layout.candidate_row,rows,false);
                row.setOnClickListener(v -> {
                    Candidate choice=row.selection();
                    if (choice!=null && row.isShown()) owner.variation(choice);
                });
                analysis.hold.bind(row);
                row.fit(room());
                rows.addView(row);
            }
            CandidateRow row = (CandidateRow)rows.getChildAt(i);
            row.setVisibility(VISIBLE);
            row.bind(list.get(i),i == 0);
        }
        for (int i = list.size(); i < lastRequestCount; i++) ((CandidateRow)rows.getChildAt(i)).unbind();
        lastRequestCount = list.size();
    }
}
