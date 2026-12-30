package com.gomoku;

import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** An isolated, read-only continuation. Only an explicit commit modifies the active game. */
final class VariationPreview {
    private final BoardView preview;
    private final View content;
    private final SeekBar slider;
    private View adopt;
    private MoveLedger ledger;
    private final List<int[]> moves = new ArrayList<>();

    VariationPreview(MainActivity owner,BoardView source,boolean renju,Candidate suggestion,int startPly,EditorDraft draft) {
        content = owner.getLayoutInflater().inflate(R.layout.variation,null);
        preview = content.findViewById(R.id.trial);
        slider = content.findViewById(R.id.history);
        long revision=source.revision();
        int cursor=source.getDisplayCount();
        if (startPly < 0 || startPly > source.getTotalCount()) return;
        // A paused review may only have reached an earlier position. Inspect
        // that prefix without jumping or changing the main board's bookmark.
        List<int[]> base=source.historyTo(startPly);
        boolean blackToPlay=source.blackAt(startPly);
        String position=ReviewBook.key(base,source.setupCount(),source.firstBlack(),renju);
        if (draft!=null && !position.equals(draft.positionKey)) return;
        GamePosition p=follow(base,blackToPlay,renju,suggestion);
        moves.addAll(p.entries.subList(p.setup,p.end()));
        if (moves.isEmpty()) { owner.tip("此处没有合法的后续着法"); return; }
        preview.setEnabled(false);
        preview.setShowNumbers(true);
        preview.setShowForbidden(false);
        if (draft!=null) p.seek(Math.min(draft.previewPly,moves.size()));
        preview.loadPosition(p.entries,p.setup,p.firstBlack,p.savedIndex(),renju);
        preview.setOnTurnChangeListener(black -> refresh());
        slider.setMax(moves.size());
        slider.setSaveEnabled(false);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean byUser) { if (byUser) preview.review(value); }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) { preview.review(bar.getProgress()); }
        });
        content.findViewById(R.id.btnPrev).setOnClickListener(v -> preview.prevMove());
        content.findViewById(R.id.btnNext).setOnClickListener(v -> preview.nextMove());
        content.findViewById(R.id.btnPrev).setOnLongClickListener(v -> { preview.review(0); return true; });
        content.findViewById(R.id.btnNext).setOnLongClickListener(v -> { preview.review(moves.size()); return true; });
        UiDialog.Builder builder = new UiDialog.Builder(owner).input(content);
        android.content.res.Configuration window = owner.getResources().getConfiguration();
        int size = Math.min(636,Math.min(window.screenHeightDp-124,window.screenWidthDp-396));
        if (size >= 398 && window.screenWidthDp > window.screenHeightDp) {
            ((android.view.ViewGroup)content).removeView(preview);
            builder.beside(preview,size).title(owner.getString(R.string.trial_move,suggestion.label));
            TextView context = content.findViewById(R.id.pv);
            context.setGravity(android.view.Gravity.START);
            context.setPaddingRelative(UiTheme.dp(owner,6),0,0,0);
            context.setText(suggestion.refuted() ? suggestion.refutation() : suggestion.proof > 0
                    ? owner.getString(R.string.proof_line,suggestion.label,suggestion.proof)
                    : owner.getString(blackToPlay ? R.string.trial_black : R.string.trial_white,suggestion.percent));
            android.widget.GridView steps = content.findViewById(R.id.trialMoves);
            steps.setVisibility(View.VISIBLE);
            ledger = new MoveLedger(steps,preview);
            ledger.replace(moves,preview.getDisplayCount());
        } else {
            if (window.screenWidthDp >= 600 && window.screenHeightDp >= 760)
                builder.width(Math.min(620,window.screenHeightDp-270));
            builder.title(suggestion.refuted() ? "试防 "+suggestion.label+" · "+suggestion.refutation()
                    : owner.getString(R.string.try_line,suggestion.label,suggestion.percent));
        }
        android.app.Dialog dialog=builder.negative(owner.getString(R.string.cancel),null)
                .positive(owner.getString(R.string.adopt_line),() -> {
                    if (source.revision()!=revision || cursor!=source.getDisplayCount() || renju!=owner.isRenju()) {
                        owner.tip(owner.getString(R.string.old_variation));
                        return;
                    }
                    int count = preview.getDisplayCount();
                    if (count > 0) owner.commit(startPly,moves.subList(0,count));
                }).show();
        adopt=dialog.findViewById(R.id.primaryAction);
        refresh();
        owner.rememberForm(dialog,()->{
            EditorDraft saved=new EditorDraft(EditorDraft.Kind.TRIAL);
            saved.candidate=suggestion;
            saved.previewPly=preview.getDisplayCount();
            saved.trialStart=startPly;
            saved.positionKey=position;
            return saved;
        });
    }

    // The inline glance and the trial sheet must stop at exactly the same
    // point. Setup strips historical numbers and passes, leaving ply 1 for
    // the suggested move. GamePosition.load copies each setup stone.
    static GamePosition follow(List<int[]> base,boolean blackToPlay,boolean renju,Candidate suggestion) {
        List<int[]> setup = new ArrayList<>();
        for (int[] m : base) if (m[0] >= 0) setup.add(m);
        GamePosition p = new GamePosition();
        p.load(setup,setup.size(),blackToPlay);
        BoardResult result = new BoardResult();
        for (int point : suggestion.variation) {
            if (point >= 0 && renju && p.black() && RenjuRules.forbiddenAt(p.board,point)) break;
            if (!p.play(point < 0 ? -1 : point%15,point < 0 ? -1 : point/15)) break;
            result.check(p,renju);
            if (result.code != BoardResult.NONE) break;
        }
        return p;
    }

    private void refresh() {
        int n = preview.getDisplayCount();
        content.findViewById(R.id.btnPrev).setEnabled(n > 0);
        content.findViewById(R.id.btnNext).setEnabled(n < moves.size());
        slider.setProgress(n);
        if (adopt!=null) {
            adopt.setEnabled(n>0);
            adopt.setAlpha(n>0 ? 1f : .45f);
        }
        ((TextView)content.findViewById(R.id.count)).setText(content.getContext().getString(R.string.trial_count,n,moves.size()));
        if (ledger != null) {
            ledger.seek(n);
            return;
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int[] move = moves.get(i);
            if (i > 0) text.append("  ");
            text.append(move[0] < 0 ? "停" : Coordinates.label(move[0],move[1]));
        }
        ((TextView)content.findViewById(R.id.pv)).setText(n == 0 ? "原局面" : text);
    }
}
