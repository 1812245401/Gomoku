package com.gomoku;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;

public class BoardView extends View {
    static final int HINT_COLOR=0xff116858;

    public static final int BOARD_SIZE = 15;

    private float cellSize;
    private float padding;

    private Paint boardPaint;
    private Paint linePaint;
    private Paint borderPaint;
    private Paint starPaint;
    private Paint blackPaint;
    private Paint whitePaint;
    private Paint whiteStrokePaint;
    private Paint textPaint;
    private Paint analysisPaint;
    private Paint analysisRingPaint;
    private Paint bestRingPaint;
    private Paint numberPaint;
    private Paint moveNumberPaint;
    private Paint shadowPaint;
    private Paint lastMovePaint;
    /* Cache immutable gradients; update only their local transform per stone. */
    private Shader boardShader;
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap grid;
    private BoardPicture picture;

    // Replay the grid in both the board and loupe without keeping a full-size
    // bitmap or re-recording the 30 lines and 30 labels on each input event.
    @android.annotation.TargetApi(29)
    private static final class BoardPicture {
        private final android.graphics.RenderNode node=new android.graphics.RenderNode("Grid");
        private android.graphics.RenderNode pieces,numbers;
        private int[] lastFixed;

        BoardPicture(int w,int h) { node.setPosition(0,0,w,h); }

        private android.graphics.RenderNode layer(String name) {
            android.graphics.RenderNode result=new android.graphics.RenderNode(name);
            result.setPosition(0,0,node.getWidth(),node.getHeight());
            return result;
        }

        // Record complete groups of eight, leaving the newest stone free to
        // animate. Play only appends or replaces a suffix. GamePosition.load
        // copies every entry, so the last shared array identifies the prefix.
        // Setup editing and temporary trial boards never use these layers.
        int drawPieces(BoardView board,Canvas target) {
            int count=(board.position.stoneCount()-1)/8*8;
            int[] key=board.position.stone(count-1);
            if (pieces==null) pieces=layer("Stones");
            if (!pieces.hasDisplayList() || lastFixed!=key) {
                Canvas c=pieces.beginRecording();
                try { board.paintPieces(c,board.position,0,count); }
                finally { pieces.endRecording(); }
                lastFixed=key;
                if (numbers!=null) numbers.discardDisplayList();
            }
            target.drawRenderNode(pieces);
            return count;
        }

        // Numbers belong above the hints. Positions with custom marks draw
        // them directly so an edited mark can never cover a cached number.
        void drawNumbers(BoardView board,Canvas target,int count) {
            if (numbers==null) numbers=layer("Numbers");
            if (!numbers.hasDisplayList()) {
                Canvas c=numbers.beginRecording();
                try { board.drawMoveNumbers(c,board.position,0,count); }
                finally { numbers.endRecording(); }
            }
            target.drawRenderNode(numbers);
        }
        void draw(BoardView board,Canvas target) {
            if (!node.hasDisplayList()) {
                Canvas recording=node.beginRecording();
                try { board.renderGrid(recording); }
                finally { node.endRecording(); }
            }
            target.drawRenderNode(node);
        }
    }
    private Bitmap stones;
    private final android.graphics.Rect blackTile=new android.graphics.Rect(),whiteTile=new android.graphics.Rect();
    private final android.graphics.Rect blackZoom=new android.graphics.Rect(),whiteZoom=new android.graphics.Rect();
    private final RectF destination=new RectF();
    private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
    private float tileScale;
    private static final String[] FILES = {"A","B","C","D","E","F","G","H","I","J","K","L","M","N","O"};
    private static final int[][] STARS = {{3,3},{11,3},{3,11},{11,11},{7,7}};
    private static final String[] NUMBERS = new String[226];
    static {
        for (int i = 0; i < NUMBERS.length; i++) NUMBERS[i] = Integer.toString(i);
    }
    private float touchDownX;
    private float touchDownY;
    private final float touchSlop;
    private static final int RECALL_DELAY_MS=300;

    private boolean analyzing = false;
    private GamePosition glance;
    private boolean showNumbers = false;

    interface BeforeEdit { boolean prepare(int point); }
    private boolean previewMode;
    private int brush = 1;
    private BeforeEdit beforeEdit;
    private Bitmap reference;
    private float[] referenceGrid;
    private final RectF originalArea = new RectF();

    // The engine normally returns at most six moves. Only revisit those points on redraw.
    private final android.util.SparseArray<Candidate> hints = new android.util.SparseArray<>(6);
    private int recommended = -1;

    private int animatedCol = -1;
    private int animatedRow = -1;
    private float animatedScale = 1f;

    private OnTurnChangeListener listener;

    public BoardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        result.from = -1;
        initPaints();
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
        setFocusable(true);
        new BoardNavigator(this);
    }

    private void initPaints() {
        boardPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        edge.setStyle(Paint.Style.STROKE);

        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setColor(Color.argb(155, 91, 60, 33));
        linePaint.setStrokeWidth(1.2f);
        linePaint.setStyle(Paint.Style.STROKE);

        borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setColor(Color.argb(90, 93, 66, 40));
        borderPaint.setStrokeWidth(1.5f);
        borderPaint.setStyle(Paint.Style.STROKE);

        starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        starPaint.setColor(Color.rgb(72, 52, 34));
        starPaint.setStyle(Paint.Style.FILL);

        blackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        blackPaint.setStyle(Paint.Style.FILL);

        whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        whitePaint.setStyle(Paint.Style.FILL);
        blackPaint.setShader(OpeningPair.material(true));
        whitePaint.setShader(OpeningPair.material(false));

        whiteStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        whiteStrokePaint.setStyle(Paint.Style.STROKE);
        whiteStrokePaint.setColor(Color.argb(120, 50, 50, 50));
        whiteStrokePaint.setStrokeWidth(1.2f);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.argb(185, 76, 61, 45));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.NORMAL));

        analysisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        analysisPaint.setStyle(Paint.Style.FILL);

        analysisRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        analysisRingPaint.setStyle(Paint.Style.STROKE);
        analysisRingPaint.setColor(0xFF498975);

        bestRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bestRingPaint.setStyle(Paint.Style.STROKE);
        bestRingPaint.setStrokeWidth(2.5f);
        bestRingPaint.setColor(Color.WHITE);

        numberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        numberPaint.setColor(Color.WHITE);
        numberPaint.setTextAlign(Paint.Align.CENTER);
        numberPaint.setFakeBoldText(true);

        moveNumberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        moveNumberPaint.setTextAlign(Paint.Align.CENTER);
        moveNumberPaint.setFakeBoldText(true);

        shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadowPaint.setColor(Color.argb(55, 0, 0, 0));
        shadowPaint.setStyle(Paint.Style.FILL);

        lastMovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        lastMovePaint.setStyle(Paint.Style.STROKE);
        lastMovePaint.setStrokeWidth(2f);
        lastMovePaint.setColor(Color.rgb(218, 74, 61));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);

        int size;
        if (widthMode == MeasureSpec.EXACTLY && heightMode == MeasureSpec.EXACTLY) {
            size = Math.min(width, height);
        } else if (widthMode == MeasureSpec.EXACTLY) {
            size = width;
        } else if (heightMode == MeasureSpec.EXACTLY) {
            size = height;
        } else {
            size = width > 0 ? width : (height > 0 ? height : 480);
        }

        size = Math.max(1, size);
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);

        if (w <= 0 || h <= 0) return;
        padding = w * 0.072f;
        cellSize = (w - padding * 2f) / (BOARD_SIZE - 1);
        boardShader = BoardSurface.shader(getResources(),w);
        linePaint.setStrokeWidth(Math.max(1f, cellSize * 0.024f));
        borderPaint.setStrokeWidth(Math.max(1.5f, cellSize * 0.045f));
        // A full tablet bitmap would cost ~13 MiB plus a second copy as a GPU texture.
        picture=android.os.Build.VERSION.SDK_INT>=29 && isHardwareAccelerated() ? new BoardPicture(w,h) : null;
        grid = picture==null && w * (long)h <= 1_500_000 ? Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) : null;
        if (grid != null) renderGrid(new Canvas(grid));
        if (isHardwareAccelerated()) prepareStones();
        else stones=null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        drawGrid(canvas);
        if (reference != null) { drawReference(canvas); return; }
        GamePosition visible=glance==null ? position : glance;
        int fixed=0;
        if (android.os.Build.VERSION.SDK_INT>=29 && picture!=null && canvas.isHardwareAccelerated()
                && !previewMode && glance==null && position.stoneCount()>8)
            fixed=picture.drawPieces(this,canvas);
        drawStones(canvas,visible,fixed);
        if (glance!=null) {
            drawMoveNumbers(canvas,visible,0,visible.stoneCount());
            return;
        }
        drawAnalysis(canvas);
        drawStudyHints(canvas);
        if (showNumbers) {
            if (fixed>visible.setup && marks.isEmpty() && android.os.Build.VERSION.SDK_INT>=29)
                picture.drawNumbers(this,canvas,fixed);
            else fixed=0;
            drawMoveNumbers(canvas,visible,fixed,visible.stoneCount());
        }
        drawMarks(canvas);
        drawGuides(canvas);
    }

    void reference(Bitmap source,float[] bounds) {
        reference = source;
        referenceGrid = bounds;
        invalidate();
    }

    private void drawReference(Canvas canvas) {
        float w = cellSize*14/referenceGrid[2], h = cellSize*14/referenceGrid[3];
        float x = padding-w*referenceGrid[0], y = padding-h*referenceGrid[1];
        originalArea.set(x,y,x+w,y+h);
        float border = padding - cellSize*.54f;
        canvas.save();
        canvas.clipRect(border,border,getWidth()-border,getHeight()-border);
        canvas.drawBitmap(reference,null,originalArea,boardPaint);
        canvas.restore();
    }

    private void drawGrid(Canvas canvas) {
        if (android.os.Build.VERSION.SDK_INT>=29 && picture!=null && canvas.isHardwareAccelerated()) picture.draw(this,canvas);
        else if (grid!=null) canvas.drawBitmap(grid,0,0,null);
        else renderGrid(canvas);
    }

    private void renderGrid(Canvas canvas) {
        float left = padding;
        float top = padding;
        float right = padding + (BOARD_SIZE - 1) * cellSize;
        float bottom = top + (BOARD_SIZE - 1) * cellSize;

        boardPaint.setShader(boardShader);
        float radius = Math.min(cellSize*.91f,28f*getResources().getDisplayMetrics().density);
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, boardPaint);
        float inset = Math.max(.65f,cellSize*.019f);
        edge.setStrokeWidth(inset*1.5f);
        edge.setColor(0x52fff9eb);
        canvas.drawRoundRect(inset,inset,getWidth()-inset,getHeight()-inset,radius,radius,edge);
        canvas.drawRect(left, top, right, bottom, borderPaint);

        for (int i = 0; i < BOARD_SIZE; i++) {
            float x = left + i * cellSize;
            float y = top + i * cellSize;

            canvas.drawLine(left, y, right, y, linePaint);
            canvas.drawLine(x, top, x, bottom, linePaint);
        }

        float starRadius = Math.max(2.2f, cellSize * 0.075f);
        for (int[] p : STARS) {
            canvas.drawCircle(xOf(p[0]), yOf(p[1]), starRadius, starPaint);
        }

        drawCoordinates(canvas);
    }

    private void drawCoordinates(Canvas canvas) {
        textPaint.setTextSize(cellSize * 0.386f);
        textPaint.setColor(getResources().getColor(R.color.woodInk));

        for (int i = 0; i < BOARD_SIZE; i++) {
            canvas.drawText(
                    FILES[i],
                    xOf(i),
                    padding + 14.89f * cellSize,
                    textPaint);
        }

        textPaint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < BOARD_SIZE; i++) {
            canvas.drawText(
                    NUMBERS[15 - i],
                    padding - cellSize * 0.62f,
                    yOf(i) + cellSize * 0.11f,
                    textPaint);
        }
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    private void paintPieces(Canvas canvas,GamePosition position,int from,int end) {
        for (int k=from; k<end; k++) {
            int[] m=position.stone(k);

            float cx = xOf(m[0]);
            float cy = yOf(m[1]);
            float scale = 1f;

            if (m[0] == animatedCol && m[1] == animatedRow) {
                scale = animatedScale;
            }

            drawStone(canvas, cx, cy, cellSize * 0.449f * scale, m[2] == 1,false);
        }
    }

    private void drawStones(Canvas canvas,GamePosition position,int from) {
        paintPieces(canvas,position,from,position.stoneCount());
        int last = position.lastStone();
        if (glance!=null && last>=0) {
            int[] first=position.entries.get(position.setup);
            float x=xOf(first[0]),y=yOf(first[1]);
            bestRingPaint.setStrokeWidth(.085f*cellSize);
            canvas.drawCircle(x,y,.465f*cellSize,bestRingPaint);
            analysisRingPaint.setStrokeWidth(.05f*cellSize);
            canvas.drawCircle(x,y,.465f*cellSize,analysisRingPaint);
        } else if (!previewMode && last >= 0) {
            int[] m = position.entries.get(last);
            float cx = xOf(m[0]);
            float cy = yOf(m[1]);

            lastMovePaint.setStrokeWidth(Math.max(1.5f, cellSize * 0.035f));
            canvas.drawCircle(cx, cy, cellSize * ((showNumbers && m[3] > 0) || marks.containsKey(m[1]*15+m[0]) ? 0.41f : 0.14f), lastMovePaint);
        }
    }

    // The same two pieces can appear in hundreds of places each frame.
    // A native resolution pair avoids undersampling the edge on GPUs that
    // ignore mipmap hints. The loupe uses the 2x pair in the same texture.
    private void prepareStones() {
        float radius=cellSize*.449f;
        int half=Math.max(2,(int)Math.ceil(radius*1.22f)+1);
        int side=2*half;
        tileScale=half/radius;
        blackTile.set(0,0,side,side);
        whiteTile.set(side,0,2*side,side);
        blackZoom.set(0,side,2*side,3*side);
        whiteZoom.set(2*side,side,4*side,3*side);
        stones=Bitmap.createBitmap(4*side,3*side,Bitmap.Config.ARGB_8888);
        Canvas source=new Canvas(stones);
        paintStone(source,half,half,radius,true);
        paintStone(source,3*half,half,radius,false);
        source.translate(0,side);
        source.scale(2,2);
        paintStone(source,half,half,radius,true);
        paintStone(source,3*half,half,radius,false);
    }

    private void drawStone(Canvas canvas, float cx, float cy, float radius, boolean black,boolean zoom) {
        if (stones==null || !canvas.isHardwareAccelerated()) {
            // Keep diagram export and software canvases at their native precision.
            paintStone(canvas,cx,cy,radius,black);
            return;
        }
        float half=tileScale*radius;
        destination.set(cx-half,cy-half,cx+half,cy+half);
        android.graphics.Rect src=zoom ? (black ? blackZoom : whiteZoom) : (black ? blackTile : whiteTile);
        canvas.drawBitmap(stones,src,destination,filter);
    }

    private void paintStone(Canvas canvas, float cx, float cy, float radius, boolean black) {
        shadowPaint.setColor(0x1f4d3014);
        canvas.drawCircle(cx + radius*.07f,cy + radius*.14f,radius*1.045f,shadowPaint);
        shadowPaint.setColor(0x394f321d);
        canvas.drawCircle(cx + radius*.055f,cy + radius*.09f,radius,shadowPaint);
        // Reuse both shaders without creating a new native shader per stone.
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(radius, radius);
        canvas.drawCircle(0, 0, 1f, black ? blackPaint : whitePaint);
        canvas.restore();
        if (!black) canvas.drawCircle(cx, cy, radius, whiteStrokePaint);
        edge.setColor(black ? 0x20f2f5ff : 0x6cffffff);
        edge.setStrokeWidth(Math.max(.75f,radius*.034f));
        canvas.drawArc(cx-radius*.93f,cy-radius*.93f,cx+radius*.93f,cy+radius*.93f,
                184,112,false,edge);
    }

    private int neededBlock=-1;
    void markBlock(int p) {
        neededBlock=p;
        invalidate();
    }

    private void drawAnalysis(Canvas canvas) {
        if (analyzing && neededBlock>=0 && hints.size()==0) tag(canvas,neededBlock,"防",HINT_COLOR);
        if (!analyzing || hints.size()==0) return;
        boolean room = cellSize >= 32 * getResources().getDisplayMetrics().density;
        for (int i=0; i<hints.size(); i++) {
            int p = hints.keyAt(i);
            if (position.board[p] != 0) continue;
            Candidate move = hints.valueAt(i);
            float cx = xOf(move.col), cy = yOf(move.row);
            boolean best = p == recommended;
            int tint = (int)(28*move.score);
            analysisPaint.setColor(best ? HINT_COLOR : Color.rgb(211-tint,245-tint/3,232-tint/2));
            canvas.drawCircle(cx, cy, cellSize * .47f, analysisPaint);
            Paint ring = best ? bestRingPaint : analysisRingPaint;
            ring.setStrokeWidth(Math.max(1f, cellSize * (best ? .04f : .022f)));
            canvas.drawCircle(cx, cy, cellSize * .465f, ring);
            numberPaint.setColor(best ? Color.WHITE : 0xFF104437);
            boolean twoLines = room && move.proof == 0;
            // Never round extreme estimates up to a proven win.
            String label = move.boardLabel;
            float size = Math.min(twoLines ? .36f : .44f, (label.startsWith(">") ? 1.43f : 1.52f) / label.length());
            numberPaint.setTextSize(cellSize * size);
            if (twoLines) {
                canvas.drawText(label, cx, cy - cellSize * .02f, numberPaint);
                numberPaint.setTextSize(cellSize * Math.min(.26f, 1.25f / move.visitLabel.length()));
                canvas.drawText(move.visitLabel, cx, cy + cellSize * .27f, numberPaint);
            } else {
                canvas.drawText(label, cx, cy - (numberPaint.ascent()+numberPaint.descent())*.5f, numberPaint);
            }
        }
    }

    private void drawMoveNumbers(Canvas canvas,GamePosition position,int from,int end) {
        for (int k=Math.max(from,position.setup); k<end; k++) {
            int[] m=position.stone(k);
            if (m[3]<=0) continue;

            float cx = xOf(m[0]);
            float cy = yOf(m[1]);

            if (!marks.isEmpty() && marks.containsKey(m[1]*15+m[0])) continue;
            moveNumberPaint.setColor(
                    m[2] == 1 ? Color.WHITE : Color.rgb(35, 35, 35));
            String label = m[3] < NUMBERS.length ? NUMBERS[m[3]] : String.valueOf(m[3]);
            float size = cellSize * Math.min(.46f,1.08f/label.length());
            moveNumberPaint.setTextSize(size);
            canvas.drawText(
                    label,
                    cx,
                    cy + size * .335f,
                    moveNumberPaint);
        }
    }


    interface MarkEditor { void edit(int point); }
    private MarkEditor markEditor;
    private java.util.Map<Integer,String> marks = java.util.Collections.emptyMap();
    private final Paint symbol = new Paint(Paint.ANTI_ALIAS_FLAG);

    void editMarks(MarkEditor editor) { markEditor = editor; }
    void setMarks(java.util.Map<Integer,String> value) { marks = value; invalidate(); }

    private void drawMarks(Canvas canvas) {
        if (marks.isEmpty()) return;
        symbol.setTextAlign(Paint.Align.CENTER);
        symbol.setStrokeWidth(cellSize*.075f);
        symbol.setStrokeCap(Paint.Cap.ROUND);
        symbol.setStrokeJoin(Paint.Join.ROUND);
        for (java.util.Map.Entry<Integer,String> e : marks.entrySet()) {
            int p = e.getKey();
            if (analyzing && hints.get(p) != null) continue;
            float x=xOf(p%15), y=yOf(p/15), r=cellSize*.22f;
            if (position.board[p] == 0) {
                symbol.setStyle(Paint.Style.FILL);
                symbol.setColor(BoardScan.EMPTY_LABEL);
                canvas.drawCircle(x,y,cellSize*.396f,symbol);
            }
            symbol.setStyle(Paint.Style.STROKE);
            symbol.setColor(position.board[p] == 1 ? 0xffffda86 : 0xffa32220);
            String value = e.getValue();
            switch (value) {
                case "CR": canvas.drawCircle(x,y,r,symbol); break;
                case "SQ": canvas.drawRect(x-r,y-r,x+r,y+r,symbol); break;
                case "MA":
                    canvas.drawLine(x-r,y-r,x+r,y+r,symbol);
                    canvas.drawLine(x-r,y+r,x+r,y-r,symbol);
                    break;
                case "TR":
                    canvas.drawLine(x,y-r*1.2f,x-r*1.15f,y+r*.88f,symbol);
                    canvas.drawLine(x,y-r*1.2f,x+r*1.15f,y+r*.88f,symbol);
                    canvas.drawLine(x-r*1.15f,y+r*.88f,x+r*1.15f,y+r*.88f,symbol);
                    break;
                default:
                    if (value.startsWith("LB:") && value.length() > 3) {
                        symbol.setStyle(Paint.Style.FILL);
                        symbol.setTextSize(cellSize*.55f);
                        int end = value.length() <= 6 ? value.length() : (Character.isHighSurrogate(value.charAt(5)) ? 5 : 6);
                        float w = symbol.measureText(value,3,end);
                        if (w > cellSize*.7f) symbol.setTextSize(cellSize*.55f*cellSize*.7f/w);
                        canvas.drawText(value,3,end,x,y-(symbol.ascent()+symbol.descent())*.5f,symbol);
                    }
            }
        }
    }

    private long revision;
    long revision() { return revision; }
    private final GamePosition position = new GamePosition();
    private final BoardResult result = new BoardResult();
    private final byte[] forbidden = new byte[225];
    private final Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bubble = new RectF();
    private boolean renju;
    private boolean showForbidden = true;
    private int target = -1;
    private String aimLabel, aimDetail;
    private boolean aiming, cancelled, touching, inspecting;
    private int inspectedPly = -1;
    interface OnRecall { void seek(int ply); }
    private OnRecall recall;

    void onRecall(OnRecall callback) { recall=callback; }

    private boolean canInspect() {
        return recall!=null && !previewMode && markEditor==null && isEnabled();
    }

    int recallPly(int p) {
        if (!canInspect()) return -1;
        int ply=position.plyAt(p);
        return ply>0 && ply<position.cursor ? ply : -1;
    }

    boolean recall(int p) {
        int ply=recallPly(p);
        if (ply<0) return false;
        recall.seek(ply);
        return true;
    }
    private final android.graphics.Path lens = new android.graphics.Path();
    interface OnBranch { boolean allow(int x,int y,int color); }
    private OnBranch beforeBranch;
    private ValueAnimator animation;
    private final Runnable revealAim = () -> {
        if (touching && !cancelled && (target>=0 || inspecting)) {
            aiming = true;
            if (inspecting && inspectedPly>0)
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            invalidate();
        }
    };

    private float xOf(int col) { return padding + col * cellSize; }
    private float yOf(int row) { return padding + row * cellSize; }

    private int[] junction;
    private int comparedActual=-1, comparedBest=-1;

    void setJunction(int[] points) {
        junction=points;
        invalidate();
    }

    int comparisonPoint() { return comparedBest; }

    void compare(int actual,int best) {
        comparedActual=actual;
        comparedBest=best;
        invalidate();
    }

    private void drawStudyHints(Canvas c) {
        if (analyzing || previewMode || result.code!=BoardResult.NONE)return;
        if (comparedActual>=0 || comparedBest>=0) {
            if (comparedActual!=comparedBest) tag(c,comparedActual,"实",0xffb94826);
            tag(c,comparedBest,"荐",HINT_COLOR);
        } else if (junction!=null) {
            for (int i=0;i<junction.length;i++) {
                int p=junction[i];
                if (p<0 || marks.containsKey(p) || forbidden[p]!=0 || position.board[p]!=0)continue;
                float x=xOf(p%15), y=yOf(p/15);
                guide.setStyle(Paint.Style.FILL);
                guide.setColor(i==0?HINT_COLOR:0xffd4f1e5);
                c.drawCircle(x,y,cellSize*.225f,guide);
                guide.setStyle(Paint.Style.STROKE);
                guide.setStrokeWidth(cellSize*.056f);
                guide.setColor(i==0?0xffffffff:HINT_COLOR);
                c.drawCircle(x,y,cellSize*.225f,guide);
            }
            guide.setStyle(Paint.Style.FILL);
        }
    }

    private void tag(Canvas c,int p,String text,int color) {
        if(p<0 || p>=225 || position.board[p]!=0 || marks.containsKey(p) || forbidden[p]!=0)return;
        float x=xOf(p%15), y=yOf(p/15);
        guide.setStyle(Paint.Style.FILL);
        guide.setColor(Color.WHITE);
        c.drawCircle(x,y,cellSize*.438f,guide);
        guide.setColor(color);
        c.drawCircle(x,y,cellSize*.397f,guide);
        guide.setColor(Color.WHITE);
        guide.setTextAlign(Paint.Align.CENTER);
        guide.setTextSize(cellSize*.46f);
        c.drawText(text,x,y-(guide.ascent()+guide.descent())*.5f,guide);
    }

    private void drawGuides(Canvas canvas) {
        if (result.from >= 0) {
            guide.setColor(0xFFED584D);
            guide.setStrokeCap(Paint.Cap.ROUND);
            guide.setStrokeWidth(cellSize * .09f);
            float startX=xOf(result.from%15), startY=yOf(result.from/15);
            float dx=xOf(result.to%15)-startX, dy=yOf(result.to/15)-startY;
            if (showNumbers || !marks.isEmpty()) {
                int count=Math.max(Math.abs(result.to%15-result.from%15),Math.abs(result.to/15-result.from/15));
                dx/=count;
                dy/=count;
                float offset=(float)(cellSize*.325/Math.hypot(dx,dy));
                for(int i=0;i<count;i++)
                    canvas.drawLine(startX+dx*(i+offset),startY+dy*(i+offset),
                            startX+dx*(i+1-offset),startY+dy*(i+1-offset),guide);
            } else canvas.drawLine(startX,startY,startX+dx,startY+dy,guide);
        }
        if (renju && showForbidden && !previewMode && isBlackTurn() && result.code == 0) {
            guide.setColor(0xFFC03631);
            guide.setStrokeWidth(Math.max(1.5f, cellSize * .06f));
            float d = cellSize * .15f;
            for (int p = 0; p < forbidden.length; p++) if (forbidden[p] != 0) {
                float x = xOf(p % 15), y = yOf(p / 15);
                canvas.drawLine(x-d, y-d, x+d, y+d, guide);
                canvas.drawLine(x-d, y+d, x+d, y-d, guide);
            }
        }
        if (!aiming || target < 0) return;
        float x = xOf(target % 15), y = yOf(target / 15);
        guide.setColor(inspecting ? (inspectedPly>0 ? HINT_COLOR : 0xFF46544F)
                : legal(target) ? HINT_COLOR : 0xFFD53834);
        guide.setStrokeWidth(Math.max(2, cellSize * .06f));
        canvas.drawLine(padding, y, xOf(14), y, guide);
        canvas.drawLine(x, padding, x, yOf(14), guide);
        guide.setStyle(Paint.Style.STROKE);
        canvas.drawCircle(x, y, cellSize * .49f, guide);
        guide.setStyle(Paint.Style.FILL);
        if (touching && getWidth() >= 214*getResources().getDisplayMetrics().density) {
            drawLoupe(canvas,x,y,guide.getColor());
            return;
        }
        String text=inspecting ? aimDetail : aimLabel;
        guide.setTextSize(cellSize * .66f);
        float w = Math.max(cellSize*1.08f,guide.measureText(text)*.5f+cellSize*.32f), h = cellSize * .62f;
        float mid = Math.max(w, Math.min(getWidth()-w, x));
        float cy = y < cellSize * 2.6f ? y + cellSize * 1.7f : y - cellSize * 1.8f;
        bubble.set(mid-w, cy-h, mid+w, cy+h);
        canvas.drawRoundRect(bubble, h, h, guide);
        guide.setColor(Color.WHITE);
        guide.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, mid, cy + cellSize * .23f, guide);
    }

    // Render the actual grid and nearby intersections, without copying the window
    // or allocating a bitmap per motion event. The fingertip stays outside the lens.
    private void drawLoupe(Canvas c,float x,float y,int accent) {
        float dp=getResources().getDisplayMetrics().density;
        float r=Math.min(getWidth()*.146f,Math.min(72*dp,Math.max(50*dp,cellSize*1.78f)));
        float step=Math.max(cellSize*1.34f,r*.73f);
        float mid=Math.max(r+4*dp,Math.min(getWidth()-r-4*dp,x));
        float gap=Math.min(60*dp,getHeight()*.5f-r*2-7*dp);
        boolean above=y>=2*r+gap+4*dp;
        float cy=above ? y-r-gap : y+r+gap;
        guide.setColor(0x27000000);
        c.drawCircle(mid,cy+dp*2,r+dp*3,guide);
        c.drawCircle(mid,cy+dp,r+dp*1.6f,guide);
        lens.rewind();
        lens.addCircle(mid,cy,r,android.graphics.Path.Direction.CW);
        c.save();
        c.clipPath(lens);
        c.drawColor(getResources().getColor(R.color.woodLight));
        c.translate(mid,cy);
        c.scale(step/cellSize,step/cellSize);
        c.translate(-x,-y);
        drawGrid(c);
        int col=target%15,row=target/15;
        for(int j=Math.max(0,row-2);j<=Math.min(14,row+2);j++)
            for(int i=Math.max(0,col-2);i<=Math.min(14,col+2);i++) {
                int color=position.at(i,j);
                if(color!=0) drawStone(c,xOf(i),yOf(j),cellSize*.449f,color==1,true);
            }
        drawAnalysis(c);
        drawMarks(c);
        c.restore();
        guide.setStyle(Paint.Style.STROKE);
        guide.setStrokeWidth(dp*2.5f);
        guide.setColor(Color.WHITE);
        c.drawCircle(mid,cy,r,guide);
        guide.setStrokeWidth(dp*4);
        c.drawCircle(mid,cy,step*.49f,guide);
        guide.setColor(accent);
        guide.setStrokeWidth(dp*2.25f);
        c.drawCircle(mid,cy,step*.49f,guide);
        guide.setStyle(Paint.Style.FILL);
        guide.setTextAlign(Paint.Align.CENTER);
        String label = aimDetail != null ? aimDetail : aimLabel;
        guide.setTextSize(Math.min((aimDetail == null ? 15 : 13)*dp,r*.34f));
        float width = guide.measureText(label);
        if (width > getWidth()-32*dp) {
            guide.setTextSize(guide.getTextSize()*(getWidth()-32*dp)/width);
            width = guide.measureText(label);
        }
        float half=Math.max(21*dp,width*.5f+10*dp);
        float labelX=Math.max(half+4*dp,Math.min(getWidth()-half-4*dp,mid));
        float h=Math.min(12*dp,r*.26f);
        float baseline=cy+(above ? r : -r);
        bubble.set(labelX-half,baseline-h,labelX+half,baseline+h);
        c.drawRoundRect(bubble,h,h,guide);
        guide.setColor(Color.WHITE);
        c.drawText(label,labelX,baseline-(guide.ascent()+guide.descent())*.5f,guide);
    }

    // Format only when the engine or target changes, outside the draw loop.
    private void refreshAim() {
        if (inspecting) {
            // The label follows the chronological move, even in a renumbered study.
            if (target<0) { aimDetail=null; return; }
            if (inspectedPly<0) aimDetail="松开取消";
            else if (inspectedPly==0) aimDetail=aimLabel+"  ·  初始摆子";
            else aimDetail=aimLabel+"  ·  "+(inspectedPly==position.cursor ? "第 " : "回到第 ")+inspectedPly+" 手";
            return;
        }
        Candidate move = target >= 0 && analyzing ? hints.get(target) : null;
        aimDetail = move == null ? null : move.label + "  ·  " + (move.refuted() ? move.refutation() : move.proof > 0
                ? move.proof + " 手成五" : move.percent + "%  ·  " + move.visitLabel + " 次");
    }

    int cursor() { return aiming ? target : -1; }

    void cursor(int p) {
        if (p<0) { finishAim(); return; }
        target=p;
        aimLabel=Coordinates.label(p%15,p/15);
        refreshAim();
        aiming=true;
        invalidate();
    }

    String forbiddenReason(int p) { return RenjuRules.reason(forbidden[p]); }

    String describe(int p) {
        String state=position.board[p]==1 ? "黑子" : position.board[p]==2 ? "白子" :
                forbidden[p]!=0 ? RenjuRules.reason(forbidden[p])+"禁手" : "空点";
        if (comparedBest >= 0) {
            if (p==comparedActual) state += "，实战";
            if (p==comparedBest) state += "，推荐";
        }
        Candidate move = analyzing ? hints.get(p) : null;
        if (move != null) state += "，"+move.spokenScore();
        return Coordinates.label(p%15,p/15)+"，"+state;
    }

    int point(float x, float y) {
        if (cellSize <= 0) return -1;
        int col = Math.round((x-padding)/cellSize), row = Math.round((y-padding)/cellSize);
        return col < 0 || col >= 15 || row < 0 || row >= 15 ? -1 : row * 15 + col;
    }

    private void aim(MotionEvent event) {
        int p = point(event.getX(), event.getY());
        if (p == target) return;
        target = p;
        if (inspecting) inspectedPly=position.plyAt(p);
        if (p >= 0) aimLabel = Coordinates.label(p % 15, p / 15);
        refreshAim();
        if (aiming) invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        if (glance!=null) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if(aiming)finishAim();
                touching = true;
                touchDownX = e.getX();
                touchDownY = e.getY();
                int start=point(touchDownX,touchDownY);
                cancelled = start<0;
                if (!cancelled) {
                    // A quick, deliberate drag can still correct a missed tap.
                    // After the recall loupe opens, this gesture is read-only.
                    inspecting=canInspect() && position.board[start]!=0;
                    aim(e);
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    postDelayed(revealAim, inspecting ? RECALL_DELAY_MS : 160);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (cancelled || !touching) return true;
                aim(e);
                if (!aiming) {
                    float dx=e.getX()-touchDownX, dy=e.getY()-touchDownY;
                    float distance2=dx*dx+dy*dy;
                    float correctAt=Math.max(touchSlop,cellSize*.65f);
                    if (inspecting && target>=0 && position.board[target]==0
                            && e.getEventTime()-e.getDownTime()<RECALL_DELAY_MS
                            && distance2>correctAt*correctAt) {
                        inspecting=false;
                        inspectedPly=-1;
                        refreshAim();
                    }
                    if (!inspecting && distance2>touchSlop*touchSlop) {
                        removeCallbacks(revealAim);
                        aiming = true;
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancelled = true;
                finishAim();
                return true;
            case MotionEvent.ACTION_UP:
                int p = cancelled || !touching ? -1 : point(e.getX(), e.getY());
                boolean inspect=inspecting, held=aiming && p==target;
                finishAim();
                if (inspect) {
                    if (held && recall(p)) performClick();
                } else if (p >= 0) {
                    performClick();
                    if (play(p % 15, p / 15)) performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                }
                return true;
            default: return true;
        }
    }

    private void finishAim() {
        removeCallbacks(revealAim);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        if (aiming) invalidate();
        aiming = touching = inspecting = false;
        inspectedPly = target = -1;
        aimDetail=null;
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    ForcingMoves tactics() {
        return result.code==BoardResult.NONE && !previewMode
                ? ForcingMoves.find(position,renju,forbidden) : ForcingMoves.QUIET;
    }

    boolean completes(int point) {
        return legal(point) && BoardResult.completes(position.board,point,isBlackTurn() ? 1 : 2,renju);
    }

    boolean legal(int p) {
        if (p < 0 || p >= 225) return false;
        if (markEditor != null) return true;
        if (previewMode) return brush != 0 || position.board[p] != 0 || marks.containsKey(p);
        return result.code == BoardResult.NONE && position.board[p] == 0 && forbidden[p] == 0;
    }

    boolean play(int col, int row) {
        if (col < 0 || row < 0 || col >= 15 || row >= 15) return false;
        int p = row * 15 + col;
        if (markEditor != null) { markEditor.edit(p); return true; }
        if (previewMode) {
            if (reference != null || (position.board[p] == brush && !marks.containsKey(p))) return false;
            if (beforeEdit != null && !beforeEdit.prepare(p)) return false;
            position.edit(col,row,brush);
            if (picture!=null) picture.lastFixed=null;
        } else {
            if (renju && isBlackTurn() && !RenjuRules.AVAILABLE && position.end() >= 4) {
                tip("禁手检测不可用，请检查 ARM64 安装包");
                return false;
            }
            if (!legal(p)) {
                if (forbidden[p] != 0) tip(Coordinates.label(col,row) + " · 黑方" + RenjuRules.reason(forbidden[p]) + "禁手");
                else if (result.code != BoardResult.NONE) tip("棋局已结束，可退回上一手继续推演");
                return false;
            }
            int before=position.cursor;
            if (replayOrBlocked(col,row)) return position.cursor>before;
            if (!position.play(col, row)) return false;
        }
        revision++;
        if (!previewMode || brush != 0) animateStone(col, row);
        changed();
        return true;
    }

    private void tip(String text) {
        android.widget.Toast.makeText(getContext(), text, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void animateStone(int x, int y) {
        if (!UiTheme.motion(this)) { animatedCol = -1; return; }
        if (animation == null) {
            animation = ValueAnimator.ofFloat(.79f, 1f);
            animation.setDuration(108);
            animation.setInterpolator(new DecelerateInterpolator());
            animation.addUpdateListener(a -> {
                animatedScale = (float) a.getAnimatedValue();
                invalidate();
            });
        }
        animation.cancel();
        animatedCol = x;
        animatedRow = y;
        animation.start();
    }

    @Override protected void onDetachedFromWindow() {
        finishAim();
        if (animation != null) animation.cancel();
        animatedCol=-1;
        super.onDetachedFromWindow();
    }

    private void changed() {
        glance=null;
        if (touching) finishAim();
        comparedActual=comparedBest=-1;
        junction=null;
        clearAnalysis();
        refreshRules();
        if (listener != null) listener.onTurnChanged(isBlackTurn());
    }

    private void refreshRules() {
        if (!previewMode) result.check(position, renju);
        else { result.code = BoardResult.NONE; result.from = -1; }
        if (renju && !previewMode && result.code == BoardResult.NONE && !isBlackTurn()
                && RenjuRules.AVAILABLE && position.cursor > 0 && position.end() >= 5) {
            // Imported games can contain a forbidden black move. Check before it was played.
            int[] last = position.entries.get(position.end()-1);
            if (RenjuRules.foul(position.board,last)) result.code = BoardResult.FORBIDDEN;
        }
        // Read-only PV boards have already validated the whole continuation.
        if (renju && !previewMode && (isEnabled() || showForbidden) && isBlackTurn()
                && position.end() >= 4 && result.code == BoardResult.NONE) {
            RenjuRules.forbidden(position.board, forbidden);
        } else java.util.Arrays.fill(forbidden, (byte) 0);
        invalidate();
    }

    void setRenju(boolean value) {
        if (renju == value) return;
        renju = value;
        comparedActual=comparedBest=-1;
        refreshRules();
    }
    void setShowForbidden(boolean value) { showForbidden = value; invalidate(); }
    BoardResult outcome() { return result; }
    int setupCount() { return position.setup; }
    boolean firstBlack() { return position.firstBlack; }
    boolean hasHistory() { return !position.entries.isEmpty(); }
    int getTotalCount() { return position.total(); }
    int getDisplayCount() { return position.cursor; }
    boolean isBlackTurn() { return position.black(); }
    boolean blackAt(int ply) { return position.blackAt(ply); }
    int getCurrentIndex() { return position.savedIndex(); }
    List<int[]> getMoveHistory() { return position.visible(); }
    EngineLine engineLine() { return position.engineLine(); }
    String analysisKey() {
        return ReviewBook.key(position.entries,position.end(),position.setup,position.firstBlack,renju);
    }
    List<int[]> historyTo(int ply) { return new ArrayList<>(position.entries.subList(0,position.setup+ply)); }
    List<int[]> getFullHistory() { return new ArrayList<>(position.entries); }
    void setBeforeBranch(OnBranch callback) { beforeBranch = callback; }

    private boolean replayOrBlocked(int x, int y) {
        if (position.cursor == position.total())
            return beforeBranch != null && !beforeBranch.allow(x,y,isBlackTurn()?1:2);
        int[] next = position.entries.get(position.end());
        if (next[0] == x && next[1] == y && next[2] == (isBlackTurn() ? 1 : 2)) {
            nextMove();
            return true;
        }
        return beforeBranch != null && !beforeBranch.allow(x,y,isBlackTurn()?1:2);
    }

    void passTurn() {
        if (result.code != 0) return;
        if (replayOrBlocked(-1, -1)) return;
        if (position.play(-1, -1)) { revision++; changed(); }
    }

    void prevMove() { review(position.cursor - 1); }
    void nextMove() { review(position.cursor + 1); }
    void review(int count) {
        if (!position.seek(count)) return;
        animatedCol = -1;
        changed();
    }
    void clearBoard() { loadHistory(java.util.Collections.emptyList()); }
    void loadHistory(List<int[]> moves) { loadPosition(moves, 0, true); }
    void loadPosition(List<int[]> moves, int setup, boolean black) {
        loadPosition(moves,setup,black,-1,renju);
    }

    // Resolve the saved cursor and rule before evaluating anything. Only the
    // displayed position should reach the listener and the forbidden-point map.
    void loadPosition(List<int[]> moves,int setup,boolean black,int index,boolean rule) {
        position.load(moves,setup,black);
        position.restoreIndex(index);
        renju = rule;
        revision++;
        animatedCol = -1;
        analyzing = false;
        changed();
    }

    // Only a drawing substitution. The real line, bookmark, annotations
    // and live search never see these temporary moves.
    void glance(GamePosition line) {
        if (glance==line) return;
        if (line!=null) finishAim();
        glance=line;
        invalidate();
    }

    boolean glancing() { return glance!=null; }
    GamePosition continuation(Candidate choice) {
        return VariationPreview.follow(getMoveHistory(),isBlackTurn(),renju,choice);
    }

    void setShowNumbers(boolean show) { showNumbers = show; invalidate(); }
    void setAnalyzing(boolean active) {
        if (active) comparedActual=comparedBest=-1;
        analyzing = active;
        clearAnalysis();
        invalidate();
    }

    void clearAnalysis() {
        recommended = neededBlock = -1;
        hints.clear();
        if (!inspecting) aimDetail = null;
    }

    void showCandidates(List<Candidate> moves, Candidate best) {
        clearAnalysis();
        recommended = best.row*15 + best.col;
        for (Candidate move : moves) {
            int p = move.row*15 + move.col;
            if (legal(p)) hints.put(p, move);
        }
        if (target >= 0 && !inspecting) refreshAim();
        postInvalidateOnAnimation();
    }

    void setPreviewMode(boolean preview) { previewMode = preview; refreshRules(); }
    void setBrush(int color) { brush = color; }
    void setBeforeEdit(BeforeEdit listener) { beforeEdit = listener; }

    interface OnTurnChangeListener { void onTurnChanged(boolean isBlack); }
    void setOnTurnChangeListener(OnTurnChangeListener l) { listener = l; }
}
