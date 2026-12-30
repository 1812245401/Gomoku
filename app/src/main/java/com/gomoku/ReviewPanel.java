package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Same controls are embedded beside a tablet board and opened as a sheet on phones. */
public final class ReviewPanel extends LinearLayout {
    private static final int[] BUDGETS = {8,24,64};
    private MainActivity owner;
    private AnalysisController analysis;
    private BoardView board;
    private ScoreGraph graph;
    private Button run, critical, allSwings, tryMove;
    private TextView title, compare, cost;
    private StudySegment depth;
    private Runnable onJump;
    private int choice;
    private boolean custom, embedded;

    public ReviewPanel(Context context, AttributeSet attrs) { super(context,attrs); }

    void attach(MainActivity activity, AnalysisController controller, Runnable jump,boolean embedded) {
        this.embedded=embedded;
        owner = activity;
        analysis = controller;
        board = activity.findViewById(R.id.boardView);
        onJump = jump;
        graph = findViewById(R.id.chart);
        title = findViewById(R.id.reviewTitle);
        compare = findViewById(R.id.compare);
        tryMove = findViewById(R.id.tryReview);
        tryMove.setOnClickListener(v -> owner.reviewVariation(graph.current()));
        if (embedded) run=owner.findViewById(R.id.runReview);
        else {
            run=new Button(owner,null,0,R.style.Control_Action);
            run.setId(R.id.runReview);
            LayoutParams lp=new LayoutParams(LayoutParams.MATCH_PARENT,UiTheme.dp(owner,52));
            lp.topMargin=UiTheme.dp(owner,6);
            addView(run,lp);
        }
        depth=findViewById(R.id.reviewDepth);
        cost=findViewById(R.id.reviewCost);
        for (int i=0;i<BUDGETS.length;i++) {
            int index=i;
            Button option=(Button)depth.getChildAt(i);
            option.setContentDescription(option.getText()+"，"+getResources().getString(R.string.review_cost,BUDGETS[i]));
            option.setOnClickListener(v -> {
                if (analysis.reviewing() || choice==index) return;
                choice=index;
                custom=true;
                refresh();
            });
        }
        critical = findViewById(R.id.critical);
        allSwings = findViewById(R.id.allSwings);
        allSwings.setOnClickListener(v -> showSwings());
        run.setOnClickListener(v -> {
            custom = false;
            analysis.review(BUDGETS[choice]);
            refresh();
        });
        critical.setOnClickListener(v -> {
            ReviewReport r = analysis.report();
            if (r != null && r.critical() > 0) jump(r.critical()-1);
        });
        refresh();
    }

    void resetChoice() {
        custom=false;
        choice=0;
    }

    private void jump(int index) {
        board.review(index);
        ReviewReport data=analysis.report();
        if (!analysis.active() && data!=null && index>=0 && index<data.size && data.moves[index]>=0 && data.proofs[index]!=Candidate.REFUTED) {
            int actual=-1;
            if (index<data.game.total()) {
                int[] move=data.played(index);
                actual=move[0]<0 ? -1 : move[1]*15+move[0];
            }
            owner.compare(actual,data.moves[index]);
        }
        onJump.run();
    }

    private String drop(ReviewReport r,int ply) {
        return "第 " + ply + " 手  ·  " + (r.played(ply-1)[2] == 1 ? "黑" : "白")
                + "方下降 " + ReviewReport.points(r.loss(ply)) + " 个百分点";
    }

    private void showSwings() {
        ReviewReport r = analysis.report();
        if (r == null || r.swingCount() == 0) return;
        int count = r.swingCount();
        int[] before = new int[count];
        String[] titles = new String[count], details = new String[count];
        for (int i = 0; i < count; i++) {
            int ply = r.swing(i);
            before[i] = ply - 1;
            titles[i] = drop(r,ply);
            details[i] = "实战 " + r.actual(ply-1) + "    " + (r.proofs[ply-1]==Candidate.REFUTED
                    ? "对方可成五" : "建议 "+r.recommended(ply-1));
        }
        new UiDialog.Builder(owner).title("得分率回落前 " + count + " 手")
                .items(titles,details,i -> {
                    // Keep tap targets stable if another score arrives while the sheet is open.
                    if (r == analysis.report()) jump(before[i]);
                }).negative("返回",null).show();
    }

    private void display(ReviewReport data,int index) {
        UiTheme.update(title,getResources().getString(R.string.black_score)+"  "+data.format(index));
        String point = index == 0 ? "开局" : "第 " + index + " 手后";
        String actual=data.actual(index), next=data.recommended(index);
        String played=index<data.game.total() ? "    实战 "+actual : "";
        String detail;
        if (data.proofs[index]==Candidate.REFUTED) {
            if (data.moves[index]<0) detail="    黑方禁手，无法防守";
            else {
                String block=actual.equals(next) ? "" : "    试防 "+next;
                detail=block+"，"+data.suggestion(index).refutation();
            }
        } else if (data.moves[index]<0) detail="    终局";
        else {
            detail=actual.equals(next) ? "    符合建议" : "    建议 "+next;
            int proof=data.proofs[index];
            if (proof>0) detail+=proof==1 ? "    落子成五" : "    已验证 "+proof+" 手成五";
        }
        UiTheme.update(compare,point+played+detail);
        // Never put a moving target under the user's finger while the chart
        // automatically follows a review that hasn't reached the cursor yet.
        boolean available = data.moves[index] >= 0 && (!analysis.reviewing() || index == board.getDisplayCount());
        tryMove.setVisibility(available ? VISIBLE : GONE);
        if (available) tryMove.setContentDescription(data.proofs[index]==Candidate.REFUTED
                ? "试防 "+data.recommended(index) : getResources().getString(
                R.string.try_recommendation,index+1,data.recommended(index)));
    }

    void refresh() {
        if (analysis == null) return;
        ReviewReport r = analysis.report();
        boolean active = analysis.reviewing();
        if (r != null && !custom)
            for (int i = 0; i < BUDGETS.length; i++) if (r.budget == BUDGETS[i]) choice = i;
        int step = r == null || r.size == 0 ? 0 : Math.min(board.getDisplayCount(),r.size-1);
        graph.bind(r,step,(index,confirmed) -> {
            if (confirmed) jump(index);
            else display(r,index);
        });
        boolean plotted=r!=null && r.size>0;
        graph.setVisibility(plotted ? VISIBLE : GONE);
        findViewById(R.id.playedPoints).setVisibility(plotted ? VISIBLE : GONE);
        if (plotted) display(r,graph.current());
        else {
            tryMove.setVisibility(GONE);
            UiTheme.update(title,board.getTotalCount() == 0 ? "暂无可复盘的棋步"
                    : "当前线路 · " + board.getTotalCount() + " 手");
        }
        depth.setVisibility(active ? GONE : VISIBLE);
        cost.setVisibility(active ? GONE : VISIBLE);
        if (!active) {
            for (int i=0;i<BUDGETS.length;i++) depth.getChildAt(i).setSelected(i==choice);
            UiTheme.update(cost,getResources().getString(R.string.review_cost,BUDGETS[choice]));
        }
        int peak = r == null ? 0 : r.critical();
        findViewById(R.id.swings).setVisibility(peak > 0 ? VISIBLE : GONE);
        if (peak > 0) {
            UiTheme.update(critical,drop(r,peak) + "  ›");
            allSwings.setVisibility(r.swingCount() > 1 ? VISIBLE : GONE);
            UiTheme.update(allSwings,"前 " + r.swingCount() + " 手");
            allSwings.setContentDescription("查看得分率回落前 " + r.swingCount() + " 手");
        }
        boolean canRun = board.getTotalCount() > 0 && !analysis.busy();
        run.setEnabled(canRun);
        run.setAlpha(canRun ? 1f : .5f);
        UiTheme.update(run,active && r != null ? "暂停  ·  " + r.size + " / " + r.total()
                : r == null ? "开始复盘" : r.complete() || r.budget != BUDGETS[choice] ? "重新复盘" : "继续复盘");
        if (!embedded) run.setActivated(active);
    }
}
