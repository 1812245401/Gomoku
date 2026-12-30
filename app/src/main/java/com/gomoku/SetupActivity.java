package com.gomoku;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Isolated setup draft. Screenshot loading never touches a study or infers move order. */
public final class SetupActivity extends StudyActivity {
    static final String EXTRA_MOVES = "banbu_moves", FIRST = "firstBlack";
    private static final int PICK = 104;
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final ArrayDeque<Bundle> undo = new ArrayDeque<>();
    private final Map<Integer,String> questions = new LinkedHashMap<>();
    private BoardView board;
    private TextView status, counts;
    private Button apply, compare, toPlay, pickImage;
    private Bitmap source;
    private float[] region, retryBox;
    private GridAdjustView calibration;
    private final ArrayDeque<Integer> resolved = new ArrayDeque<>();
    private boolean lockedTurn, blackNext = true, busy, comparing, failed, answering;
    private int checking = -1;
    private Dialog verification;
    private Uri pending;
    private float[] pendingBox;
    private int brush = 1;
    private String prompt;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_setup);
        UiTheme.applySystemBars(this);
        int width = getResources().getConfiguration().screenWidthDp;
        // Saved view state is keyed by id. The horizontal ScrollView must never
        // inherit the vertical LinearLayout's state on rotation or split resizing.
        View side = findViewById(R.id.setupControlsScroll);
        if (side!=null)
            side.getLayoutParams().width=UiTheme.dp(this,Math.max(272,Math.min(436,width*41/100)));
        else if (width>688) findViewById(R.id.setupControlsPanel).getLayoutParams().width=UiTheme.dp(this,688);
        board = findViewById(R.id.board_preview);
        board.setPreviewMode(true);
        board.setBeforeEdit(point -> {
            if (!answering && questions.containsKey(point)) {
                verify(point);
                return false;
            }
            checkpoint();
            questions.remove(point);
            failed=false;
            prompt=null;
            return true;
        });
        board.setOnTurnChangeListener(black -> refresh());
        counts = findViewById(R.id.stoneSummary);
        status = findViewById(R.id.recog_status);
        compare = findViewById(R.id.compare);
        apply = findViewById(R.id.btn_recog_import);
        toPlay = findViewById(R.id.firstPlayer);
        apply.setOnClickListener(v -> accept());
        compare.setOnClickListener(v -> showSource(!comparing));
        findViewById(R.id.back).setOnClickListener(v -> finish());
        findViewById(R.id.undoSetup).setOnClickListener(v -> { if(!undo.isEmpty())restore(undo.pop()); });
        findViewById(R.id.adjust).setOnClickListener(v -> adjust(retryBox!=null ? retryBox : region));
        findViewById(R.id.invert).setOnClickListener(v -> invert());
        findViewById(R.id.resetSetup).setOnClickListener(v -> reset());
        pickImage = findViewById(R.id.btn_recog_pick);
        pickImage.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            try { startActivityForResult(pick,PICK); }
            catch(android.content.ActivityNotFoundException e) { status.setText("找不到图片选择器，可以手动摆子"); }
        });
        findViewById(R.id.btn_preview_place).setOnClickListener(v -> tool(1));
        findViewById(R.id.btn_preview_color).setOnClickListener(v -> tool(2));
        findViewById(R.id.btn_preview_delete).setOnClickListener(v -> tool(0));
        toPlay.setOnClickListener(v -> {
            checkpoint();
            lockedTurn=true;
            blackNext=!blackNext;
            refresh();
        });
        if (state==null) {
            String seed=getIntent().getStringExtra(EXTRA_MOVES);
            lockedTurn=seed!=null;
            blackNext=getIntent().getBooleanExtra(FIRST,true);
            tool(1);
            load(GameRecord.deserialize(seed));
            if (getIntent().getData()!=null) scan(getIntent().getData(),null);
        } else {
            source=(Bitmap)getLastNonConfigurationInstance();
            tool(state.getInt("brush",1));
            restore(state);
            failed = state.getBoolean("failed");
            prompt = state.getString("message");
            if (source == null && region != null)
                prompt = "原图已释放，已保留摆子。请重新选图或手动复核";
            if (state.getBoolean("comparing") && source != null && region != null)
                showSource(true);
            ArrayList<Bundle> steps=state.getParcelableArrayList("undo");
            if (steps!=null) undo.addAll(steps);
            if (source!=null) retryBox=state.getFloatArray("retryBox");
            if (state.getBoolean("working")) {
                Uri uri=state.getParcelable("pending");
                if(uri!=null || source!=null) scan(uri,state.getFloatArray("pendingBox"));
            } else if (source!=null && state.getBoolean("calibrating")) {
                adjust(state.getFloatArray("calibration"));
            } else if (source!=null && questions.containsKey(state.getInt("checking",-1))) {
                ArrayList<Integer> visited=state.getIntegerArrayList("resolved");
                if (visited!=null) resolved.addAll(visited);
                verify(state.getInt("checking"));
            }
            refresh();
        }
    }

    private void tool(int color) {
        brush=color;
        board.setBrush(color);
        findViewById(R.id.btn_preview_place).setSelected(color==1);
        findViewById(R.id.btn_preview_color).setSelected(color==2);
        findViewById(R.id.btn_preview_delete).setSelected(color==0);
        if(comparing) showSource(false);
    }

    private void load(List<int[]> stones) {
        board.loadPosition(stones,stones.size(),blackNext);
    }

    private void reset() {
        checkpoint();
        lockedTurn=failed=false;
        prompt=null;
        questions.clear();
        region=null;
        load(Collections.emptyList());
        tool(1);
    }

    private void invert() {
        checkpoint();
        List<int[]> flipped=new ArrayList<>();
        for (int[] m : board.getFullHistory()) flipped.add(new int[]{m[0],m[1],3-m[2],0});
        blackNext=!blackNext;
        lockedTurn=true;
        load(flipped);
    }

    private void refresh() {
        int black=0,white=0;
        for(int[] m:board.getFullHistory()) {
            if (m[2]==1) black++; else white++;
        }
        if (!lockedTurn) blackNext = black<=white;
        board.setMarks(questions);
        UiTheme.update(counts,getString(R.string.setup_count,black,white));
        toPlay.setText(blackNext ? "黑方先行" : "白方先行");
        toPlay.setContentDescription(toPlay.getText()+"，轻点切换");
        boolean editable = !busy && !comparing;
        board.setEnabled(editable);
        findViewById(R.id.btn_preview_place).setEnabled(!busy);
        findViewById(R.id.btn_preview_color).setEnabled(!busy);
        findViewById(R.id.btn_preview_delete).setEnabled(!busy);
        toPlay.setEnabled(editable);
        pickImage.setEnabled(editable);
        UiTheme.update(pickImage,getString(failed ? R.string.pick_again : R.string.screenshot));
        findViewById(R.id.adjust).setEnabled(editable && source!=null);
        findViewById(R.id.undoSetup).setEnabled(editable && !undo.isEmpty());
        findViewById(R.id.resetSetup).setEnabled(editable && (board.hasHistory() || !questions.isEmpty()));
        findViewById(R.id.invert).setEnabled(editable && board.hasHistory());
        compare.setEnabled(!busy && source!=null && region!=null);
        compare.setSelected(comparing);
        compare.setText(comparing ? "回到摆棋" : "对照原图");
        apply.setEnabled(editable && !failed && (board.hasHistory() || !questions.isEmpty()));
        apply.setText(!questions.isEmpty() ? "校对剩余 " + questions.size() + " 处" :
                region!=null ? "确认局面并开始" : "以此局面开始");
        if (busy) status.setText("正在检查网格和棋子…");
        else if (comparing) status.setText("原图对照");
        else if (prompt!=null) status.setText(prompt);
        else if (!questions.isEmpty()) {
            int p=questions.keySet().iterator().next();
            status.setText(getString(R.string.setup_question,Coordinates.label(p%15,p/15)));
        } else if (region!=null) status.setText("截图不含手顺，请核对先行方");
        else status.setText(R.string.setup_grid);
    }

    private void showSource(boolean show) {
        comparing=show && region!=null && source!=null;
        board.reference(comparing?source:null,region);
        refresh();
    }

    // Keep the original magnification and actions in one place while checking a series.
    // The last decision returns to the board. Only a separate confirmation can import it.
    private void verify(int point) {
        if ((verification!=null && verification.isShowing()) || busy || comparing || !questions.containsKey(point)) return;
        View body=getLayoutInflater().inflate(R.layout.verify_point,null);
        Dialog dialog=new UiDialog.Builder(this).title(getString(R.string.check_point))
                .input(body).negative(getString(R.string.back_to_setup),null).show();
        verification=dialog;
        dialog.setOnDismissListener(d -> {
            if (verification==d) { verification=null; checking=-1; resolved.clear(); }
        });
        PointPreview detail=body.findViewById(R.id.detail);
        TextView heading=dialog.findViewById(R.id.dialogHeading);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        View previous=body.findViewById(R.id.previousQuestion);
        int total=questions.size()+resolved.size();
        checking=point;
        Runnable draw=() -> {
            String label=Coordinates.label(checking%15,checking/15);
            heading.setText(total==1 ? getString(R.string.check_single,label) :
                    getString(R.string.check_progress,label,total-questions.size()+1,total));
            detail.bind(source,region,checking);
            previous.setVisibility(total==1 ? View.GONE : View.VISIBLE);
            previous.setEnabled(!resolved.isEmpty() && !undo.isEmpty());
            UiTheme.reveal(detail);
        };
        previous.setOnClickListener(v -> {
            if (resolved.isEmpty() || undo.isEmpty()) return;
            checking=resolved.pop();
            restore(undo.pop());
            draw.run();
        });
        int[] ids={R.id.chooseEmpty,R.id.chooseBlack,R.id.chooseWhite};
        for (int i=0;i<ids.length;i++) {
            int color=i;
            body.findViewById(ids[i]).setOnClickListener(v -> {
                if (!dialog.isShowing() || !questions.containsKey(checking)) return;
                answering=true;
                board.setBrush(color);
                try {
                    if (!board.play(checking%15,checking/15)) return;
                } finally {
                    board.setBrush(brush);
                    answering=false;
                }
                if (questions.isEmpty()) { dialog.dismiss(); return; }
                resolved.push(checking);
                checking=questions.keySet().iterator().next();
                draw.run();
            });
        }
        draw.run();
    }

    private void accept() {
        if (failed || busy || comparing) return;
        if (!questions.isEmpty()) {
            verify(questions.keySet().iterator().next());
            return;
        }
        if (!board.hasHistory()) return;
        setResult(RESULT_OK,new Intent().putExtra(EXTRA_MOVES,GameRecord.serialize(board.getFullHistory()))
                .putExtra(FIRST,blackNext));
        finish();
    }

    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code==PICK && result==RESULT_OK && data!=null && data.getData()!=null)
            scan(data.getData(),null);
    }

    private void scan(Uri uri,float[] box) {
        if (busy)return;
        pending=uri;
        pendingBox=box;
        busy=true;
        refresh();
        Bitmap current=source;
        reader.execute(() -> {
            Bitmap image=current;
            BoardScan.Result detected=null;
            String problem=null;
            long start=android.os.SystemClock.elapsedRealtime();
            try {
                if(uri!=null) image=BoardImage.read(getContentResolver(),uri);
                if(Thread.currentThread().isInterrupted()) return;
                detected=BoardImage.detect(image,box);
            } catch(SecurityException | java.io.FileNotFoundException e) {
                problem=getString(R.string.image_lost);
            } catch(IllegalArgumentException e) {
                problem=e.getMessage();
            } catch(Exception | OutOfMemoryError e) {
                problem="图片无法读取，请选择清晰的棋盘截图";
            }
            if (BuildConfig.DEBUG) android.util.Log.d("StudyGrid","decode+grid "+
                    (android.os.SystemClock.elapsedRealtime()-start)+" ms");
            String message=problem;
            BoardScan.Result result=detected;
            Bitmap input=image;
            runOnUiThread(() -> {
                if(isDestroyed() || isFinishing())return;
                busy=false;
                pending=null;
                pendingBox=null;
                boolean rejected = result==null || result.stones.isEmpty() && result.check.isEmpty();
                if (rejected) {
                    // Never pair old questions with a failed replacement image.
                    boolean keep = source!=null && region!=null;
                    if (box!=null) retryBox=box;
                    if (!keep && input!=null) {
                        if (input!=source) retryBox=null;
                        source=input;
                        region=null;
                    }
                    failed=!keep;
                    prompt=(message==null ? "未检测到棋子" : message)
                            + (keep ? "，已保留原图和摆子" : "，原局未改动");
                    refresh();
                    return;
                }
                failed=false;
                prompt=null;
                retryBox=null;
                if (input!=source) {
                    // Undo checkpoints that refer to a previous screenshot must not
                    // use coordinates from the new one. Preserve a manual seed only.
                    undo.clear();
                    source=input;
                    region=null;
                    if (questions.isEmpty()) checkpoint();
                } else checkpoint();
                questions.clear();
                for(int point:result.check) questions.put(point,"LB:?");
                region=result.box;
                lockedTurn=false;
                tool(1);
                load(result.stones);
            });
        });
    }

    private void adjust(float[] initial) {
        if (source==null || busy || calibration!=null)return;
        Dialog dialog=new Dialog(this,R.style.AppTheme);
        sheets.add(dialog);
        dialog.setContentView(R.layout.crop);
        GridAdjustView adjust=dialog.findViewById(R.id.view_roi_crop);
        calibration=adjust;
        dialog.setOnDismissListener(d -> {
            sheets.remove(dialog);
            if (calibration==adjust) calibration=null;
        });
        adjust.bind(source,initial);
        dialog.findViewById(R.id.btn_roi_reset).setOnClickListener(v -> dialog.dismiss());
        dialog.findViewById(R.id.btn_roi_confirm).setOnClickListener(v -> {
            float[] box=adjust.selection();
            if (box!=null) { dialog.dismiss(); scan(null,box); }
        });
        dialog.show();
        android.view.Window window=dialog.getWindow();
        if (window!=null) {
            window.setStatusBarColor(0xff131418);
            window.setNavigationBarColor(0xff131418);
            window.getDecorView().setSystemUiVisibility(0);
            if(android.os.Build.VERSION.SDK_INT>=30 && window.getInsetsController()!=null)
                window.getInsetsController().setSystemBarsAppearance(0,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
    }

    private void checkpoint() {
        if (undo.size()>=24) undo.removeLast();
        Bundle state=new Bundle();
        write(state);
        undo.push(state);
    }

    private void write(Bundle state) {
        state.putString(EXTRA_MOVES,GameRecord.serialize(board.getFullHistory()));
        state.putBoolean(FIRST,blackNext);
        state.putBoolean("locked",lockedTurn);
        state.putFloatArray("region",region);
        state.putIntegerArrayList("check",new ArrayList<>(questions.keySet()));
    }

    private void restore(Bundle state) {
        blackNext=state.getBoolean(FIRST,true);
        lockedTurn=state.getBoolean("locked");
        region=state.getFloatArray("region");
        questions.clear();
        for (int p: state.getIntegerArrayList("check")) questions.put(p,"LB:?");
        prompt=null;
        failed=false;
        load(GameRecord.deserialize(state.getString(EXTRA_MOVES)));
    }

    @Override public Object onRetainNonConfigurationInstance() { return source; }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        write(out);
        out.putInt("brush",brush);
        out.putBoolean("comparing",comparing);
        out.putBoolean("failed",failed);
        out.putString("message",prompt);
        out.putParcelableArrayList("undo",new ArrayList<>(undo));
        if (verification!=null && verification.isShowing()) {
            out.putInt("checking",checking);
            out.putIntegerArrayList("resolved",new ArrayList<>(resolved));
        }
        out.putFloatArray("retryBox",retryBox);
        if (calibration!=null) {
            out.putBoolean("calibrating",true);
            out.putFloatArray("calibration",calibration.selection());
        }
        out.putBoolean("working",busy);
        out.putParcelable("pending",pending);
        out.putFloatArray("pendingBox",pendingBox);
    }
    @Override protected void onDestroy() {
        reader.shutdownNow();
        super.onDestroy();
    }
}
