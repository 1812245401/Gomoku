package com.gomoku;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One scrollable body with fixed actions. The header is the only swipe-to-dismiss area. */
final class UiDialog extends Dialog {
    interface OnItemClick { void onClick(int index); }
    interface OnActionClick { void onClick(); }
    private final Activity owner;
    private Blur blur;

    private UiDialog(Activity owner) {
        super(owner, R.style.UiDialogTheme);
        this.owner = owner;
        setOwnerActivity(owner);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCanceledOnTouchOutside(true);
    }

    @Override protected void onStart() {
        super.onStart();
        if (owner instanceof StudyActivity) ((StudyActivity)owner).sheets.add(this);
    }

    @Override protected void onStop() {
        if (blur!=null) { blur.detach(); blur=null; }
        if (owner instanceof StudyActivity) ((StudyActivity)owner).sheetClosed(this);
        super.onStop();
    }

    /** Let the compositor blur the underlying app only when available.
     * A translucent backdrop must fall back immediately if Android turns off blurs. */
    @android.annotation.TargetApi(31)
    private static final class Blur implements java.util.function.Consumer<Boolean> {
        private final Window window;
        private final WindowManager manager;
        private final View card;
        private final float original;
        private boolean registered;

        Blur(Window window,View card) {
            this.window=window;
            this.card=card;
            manager=window.getWindowManager();
            original=window.getAttributes().dimAmount;
        }

        void attach() {
            try {
                if (manager==null || !manager.isCrossWindowBlurEnabled()) return;
                manager.addCrossWindowBlurEnabledListener(this);
                registered=true;
                accept(true);
            } catch (RuntimeException unsupported) {
                // OEM compositors may not expose the optional blur service.
                detach();
            }
        }

        @Override public void accept(Boolean allowed) {
            if (!card.isAttachedToWindow()) return;
            WindowManager.LayoutParams lp=window.getAttributes();
            if (Boolean.TRUE.equals(allowed)) {
                int radius=Math.min(24,Math.round(6*card.getResources().getDisplayMetrics().density));
                lp.flags|=WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                lp.setBlurBehindRadius(radius);
                lp.dimAmount=original*.76f;
            } else {
                lp.flags&=~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                lp.setBlurBehindRadius(0);
                lp.dimAmount=original;
            }
            card.getBackground().mutate().setAlpha(Boolean.TRUE.equals(allowed) ? 235 : 255);
            window.setAttributes(lp);
        }

        void detach() {
            if (!registered) return;
            registered=false;
            try { manager.removeCrossWindowBlurEnabledListener(this); }
            catch (RuntimeException unsupported) { /* Optional compositor service stopped. */ }
        }
    }

    static final class Builder {
        private final Activity a;
        private final boolean narrow;
        private String title, positiveText, negativeText;
        private String[] items, subtitles;
        private OnItemClick itemClick;
        private OnActionClick positiveClick, negativeClick;
        private int dangerIndex = -1, selection = -1, panelHeight;
        private boolean destructive;
        private View input, anchor, side;
        private int sideSize, maxWidth;
        private UiDialog dialog;

        Builder(Activity activity) {
            a = activity;
            Configuration c = a.getResources().getConfiguration();
            narrow = c.screenWidthDp < 600 && c.screenHeightDp >= c.screenWidthDp;
        }

        Builder title(String value) { title = value; return this; }
        Builder items(String[] values, OnItemClick listener) { return items(values,null,listener); }
        Builder items(String[] values, String[] subs, OnItemClick listener) {
            items = values;
            subtitles = subs;
            itemClick = listener;
            return this;
        }
        Builder selected(int index) { selection=index; return this; }
        Builder dangerIndex(int index) { dangerIndex = index; return this; }
        Builder panel(View view,int heightDp) { panelHeight = heightDp; return input(view); }
        Builder input(View view) { input = view; return this; }
        Builder beside(View board,int sizeDp) {
            side = board;
            sideSize = sizeDp;
            maxWidth = sizeDp + 16 + 332;
            return this;
        }
        Builder width(int dp) { maxWidth = dp; return this; }
        Builder popover(View target) { anchor = target; return this; }
        Builder positive(String text,OnActionClick listener) {
            positiveText = text;
            positiveClick = listener;
            return this;
        }
        Builder destructive(String text,OnActionClick listener) {
            destructive = true;
            return positive(text,listener);
        }
        Builder negative(String text,OnActionClick listener) {
            negativeText = text;
            negativeClick = listener;
            return this;
        }
        private int dp(int value) { return UiTheme.dp(a,value); }
        private int color(int id) { return a.getResources().getColor(id); }

        Dialog show() {
            dialog = new UiDialog(a);
            if (a.isDestroyed() || a.isFinishing()) return dialog;
            LinearLayout card = column();
            card.setBackgroundResource(anchor == null ? R.drawable.bg_dialog : R.drawable.bg_popover);
            card.setClipToOutline(true);
            LinearLayout controls = card;
            if (side != null) {
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setPadding(dp(16),dp(16),0,dp(16));
                card.addView(side,dp(sideSize),dp(sideSize));
                controls = column();
                card.addView(controls,new LinearLayout.LayoutParams(0,dp(sideSize),1f));
            }
            buildTitle(controls);
            if (items != null && items.length > 0) addBody(controls,buildItems());
            if (input != null) addBody(controls,input);
            buildActions(controls);
            dialog.setContentView(card);
            applyWindow();
            dialog.show();
            // show() returns before the decor is attached. The hardware and
            // visibility flags are not valid until the first window traversal.
            if (android.os.Build.VERSION.SDK_INT>=31 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                card.post(() -> {
                    Window win=dialog.getWindow();
                    if (!dialog.isShowing() || !card.isAttachedToWindow() || win==null) return;
                    dialog.blur=new Blur(win,card);
                    dialog.blur.attach();
                });
            }
            return dialog;
        }

        private LinearLayout column() {
            LinearLayout v = new LinearLayout(a);
            v.setOrientation(LinearLayout.VERTICAL);
            return v;
        }

        private void addBody(LinearLayout card, View contents) {
            if (side != null) {
                // The alongside content has a fixed footer and its own scrolling list.
                card.addView(contents,new LinearLayout.LayoutParams(-1,0,1f));
            } else if (panelHeight > 0) {
                card.addView(contents,new LinearLayout.LayoutParams(-1,dp(panelHeight),1f));
            } else {
                ScrollView scroller = new ScrollView(a);
                scroller.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
                scroller.setVerticalScrollBarEnabled(anchor == null);
                scroller.addView(contents);
                card.addView(scroller,new LinearLayout.LayoutParams(-1,-2,1f));
            }
        }

        private TextView label(String text, int size, int colorId) {
            TextView view = new TextView(a);
            view.setText(text);
            view.setTextSize(size);
            view.setTextColor(color(colorId));
            view.setIncludeFontPadding(false);
            return view;
        }

        private void buildTitle(LinearLayout card) {
            if (TextUtils.isEmpty(title)) return;
            LinearLayout header = column();
            if (narrow) {
                View grip = new View(a);
                grip.setBackgroundResource(R.drawable.grip);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36),dp(5));
                lp.gravity = Gravity.CENTER_HORIZONTAL;
                lp.topMargin = dp(8);
                header.addView(grip,lp);
                header.setOnTouchListener(new SheetDrag(dialog,card,dp(68)));
            }
            TextView heading = label(title,20,R.color.ink);
            heading.setId(R.id.dialogHeading);
            heading.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
            heading.setMaxLines(2);
            heading.setEllipsize(TextUtils.TruncateAt.END);
            heading.setPadding(dp(20),dp(side!=null ? 10 : narrow ? 12 : 21),dp(20),dp(side!=null ? 6 : 16));
            if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            header.addView(heading,-1,-2);
            card.addView(header,-1,-2);
        }

        private LinearLayout buildItems() {
            LinearLayout list = column();
            for (int i = 0; i < items.length; i++) {
                final int index = i;
                if (i > 0) divider(list,20);
                LinearLayout row = column();
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackgroundResource(R.drawable.bg_dialog_item);
                row.setFocusable(true);
                row.setMinimumHeight(dp(52));
                row.setPadding(dp(20),dp(12),dp(20),dp(12));
                TextView primary = label(items[i],16,i == dangerIndex ? R.color.danger : R.color.ink);
                if (selection == i) {
                    row.setSelected(true);
                    primary.setTextColor(color(R.color.accent));
                    primary.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
                    primary.setCompoundDrawablePadding(dp(8));
                    primary.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,R.drawable.ic_selected,0);
                }
                primary.setMaxLines(3);
                primary.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(primary,-1,-2);
                if (subtitles != null && i < subtitles.length && !TextUtils.isEmpty(subtitles[i])) {
                    TextView sub = label(subtitles[i],13,R.color.muted);
                    sub.setPadding(0,dp(5),0,0);
                    row.addView(sub,-1,-2);
                }
                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (itemClick != null) itemClick.onClick(index);
                });
                list.addView(row,-1,-2);
            }
            return list;
        }

        private void buildActions(LinearLayout card) {
            if (positiveText == null && negativeText == null) return;
            divider(card,0);
            LinearLayout bar = new LinearLayout(a);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(12),dp(9),dp(12),dp(11));
            if (negativeText != null) bar.addView(action(negativeText,false,negativeClick));
            if (positiveText != null) bar.addView(action(positiveText,true,positiveClick));
            card.addView(bar,-1,-2);
        }

        private TextView action(String text,boolean primary,OnActionClick callback) {
            TextView button = label(text,16,primary ? R.color.onAction : R.color.accent);
            if (primary && destructive) button.setTextColor(Color.WHITE);
            button.setId(primary ? R.id.primaryAction : R.id.secondaryAction);
            button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            button.setGravity(Gravity.CENTER);
            button.setFocusable(true);
            button.setMinHeight(dp(48));
            button.setPadding(dp(8),dp(10),dp(8),dp(10));
            button.setBackgroundResource(!primary ? R.drawable.bg_dialog_item :
                    destructive ? R.drawable.bg_danger : R.drawable.bg_button_primary);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-2,primary ? 1.25f : 1f);
            if (primary && negativeText != null) lp.setMarginStart(dp(8));
            button.setLayoutParams(lp);
            button.setOnClickListener(v -> {
                dialog.dismiss();
                if (callback != null) callback.onClick();
            });
            return button;
        }

        private void applyWindow() {
            Window win = dialog.getWindow();
            if (win == null) return;
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = win.getAttributes();
            View decor = a.getWindow().getDecorView();
            int width = decor.getWidth() > 0 ? decor.getWidth() : a.getResources().getDisplayMetrics().widthPixels;
            lp.width = Math.min(width-dp(narrow ? 20 : 40),dp(maxWidth > 0 ? maxWidth : panelHeight > 0 ? 508 : 446));
            lp.dimAmount = .30f;
            lp.windowAnimations = R.style.Motion_card;
            if (anchor != null) {
                Rect frame = new Rect();
                anchor.getWindowVisibleDisplayFrame(frame);
                int[] point = new int[2];
                anchor.getLocationOnScreen(point);
                int usable = frame.width() > 0 ? frame.width() : width;
                lp.width = Math.min(dp(244),usable-dp(20));
                lp.gravity = Gravity.TOP | Gravity.LEFT;
                lp.x = Math.max(dp(10),Math.min(usable-dp(10),point[0]-frame.left+anchor.getWidth()+dp(6))-lp.width);
                lp.y = Math.max(dp(6),point[1]-frame.top+anchor.getHeight()+dp(8));
                int available = frame.height()-lp.y-dp(10);
                if (available > 0) {
                    input.measure(View.MeasureSpec.makeMeasureSpec(lp.width,View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                    lp.height = Math.min(input.getMeasuredHeight(),available);
                }
                lp.dimAmount = .13f;
                lp.windowAnimations = R.style.Motion_popover;
            } else if (narrow) {
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(8);
                lp.windowAnimations = R.style.Motion_sheet;
            }
            win.setAttributes(lp);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }

        private void divider(LinearLayout parent,int inset) {
            View line = new View(a);
            line.setBackgroundColor(color(R.color.line));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)/2));
            lp.leftMargin = lp.rightMargin = dp(inset);
            parent.addView(line,lp);
        }
    }

    private static final class SheetDrag implements View.OnTouchListener {
        private final Dialog dialog;
        private final View card;
        private final int threshold;
        private float start;

        SheetDrag(Dialog dialog,View card,int threshold) {
            this.dialog = dialog;
            this.card = card;
            this.threshold = threshold;
        }

        @Override public boolean onTouch(View v,MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    card.animate().cancel();
                    start = e.getRawY()-card.getTranslationY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    card.setTranslationY(Math.max(0,e.getRawY()-start));
                    return true;
                case MotionEvent.ACTION_UP:
                    if (card.getTranslationY() > threshold) { dialog.cancel(); return true; }
                    // fall through to return to rest after an incomplete drag
                case MotionEvent.ACTION_CANCEL:
                    card.animate().translationY(0).setDuration(165).start();
                    return true;
                default: return true;
            }
        }
    }
}
