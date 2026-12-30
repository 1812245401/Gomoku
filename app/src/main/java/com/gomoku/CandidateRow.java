package com.gomoku;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Used by both the live rail and the sheet. Pin the move under a finger until release. */
public final class CandidateRow extends LinearLayout {
    private Candidate value, pressed, pending;
    private boolean pendingFirst;
    private final Runnable release = () -> {
        pressed = null;
        if (pending != null) {
            Candidate next = pending;
            pending = null;
            bind(next,pendingFirst);
        }
    };
    private TextView point, score, visits, pv;
    private boolean first;

    public CandidateRow(Context c,AttributeSet attrs) { super(c,attrs); }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        point = findViewById(R.id.coordinate);
        score = findViewById(R.id.estimate);
        visits = findViewById(R.id.samples);
        pv = findViewById(R.id.sequence);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            removeCallbacks(release);
            release.run();
            pressed = value;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) release.run();
        boolean handled = super.onTouchEvent(e);
        if (!handled) release.run();
        else if (e.getActionMasked() == MotionEvent.ACTION_UP) post(release);
        return handled;
    }

    @Override public boolean performClick() {
        try { return super.performClick(); }
        finally {
            // Match touch clicks, keyboard activation and assistive actions.
            // The listener has consumed the pinned move before refreshing the row.
            removeCallbacks(release);
            release.run();
        }
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(release);
        pending = pressed = null;
        super.onDetachedFromWindow();
    }

    Candidate selection() { return pressed == null ? value : pressed; }

    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        Candidate move=selection();
        if (move==null) return;
        // Announce the pinned move when queried, without speaking every search update.
        info.setClassName("android.widget.Button");
        info.setContentDescription((move.refuted() ? "试防 " : first ? "首选 " : "候选 ")+move.label+"，"+move.spokenScore()+"，点按试走");
    }

    void unbind() {
        cancelPendingInputEvents();
        removeCallbacks(release);
        setPressed(false);
        pressed = pending = value = null;
        setVisibility(GONE);
    }

    // Keep six tap targets stable as candidates arrive. Larger type can still
    // expand a row beyond its minimum height and the parent remains scrollable.
    void fit(int available) {
        float dp=getResources().getDisplayMetrics().density;
        int h=Math.max(Math.round(48*dp),Math.min(Math.round(66*dp),available/6));
        if (h==getMinimumHeight()) return;
        setMinimumHeight(h);
        int inset=Math.max(Math.round(2*dp),(h-Math.round(48*dp))/2);
        setPaddingRelative(getPaddingStart(),inset,getPaddingEnd(),inset);
    }

    void emphasize(CandidateRow active) {
        boolean highlighted=active==null ? first : this==active;
        setSelected(highlighted);
        point.setTextColor(getResources().getColor(highlighted ? R.color.accent : R.color.ink));
    }

    void bind(Candidate candidate,boolean top) {
        if (pressed != null) {
            pending = candidate;
            pendingFirst = top;
            return;
        }
        if (value == candidate && first == top) return;
        if (value == null || first != top) {
            first = top;
            emphasize(null);
        }
        if (value == null || !candidate.label.equals(value.label)) point.setText(candidate.label);
        // For a verified line the consequence is more useful than repeating
        // its identical 0% or 100% score in every row.
        boolean proof=candidate.proof>0;
        if (proof) {
            UiTheme.update(score,candidate.refuted() ? candidate.refutation()
                    : candidate.proof==1 ? "落子成五" : candidate.proof+" 手成五");
            visits.setVisibility(GONE);
        } else {
            if (value==null || value.proof!=0 || !candidate.percent.equals(value.percent))
                UiTheme.update(score,candidate.percent+"%");
            visits.setVisibility(VISIBLE);
            if (value==null || value.proof!=0 || value.visits!=candidate.visits)
                UiTheme.update(visits,candidate.visitLabel+" 次");
        }
        if (value == null || value.proof != candidate.proof || !java.util.Arrays.equals(value.variation,candidate.variation)) {
            boolean hasLine = candidate.variation.length > 1 && !candidate.refuted();
            pv.setVisibility(hasLine ? VISIBLE : GONE);
            UiTheme.update(pv,hasLine ? candidate.sequence() : "");
        }
        value = candidate;
    }
}
