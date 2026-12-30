package com.gomoku;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Local library and system document picker. Never require broad storage access. */
final class StudyDocuments {
    private static final int EXPORT = 1001, IMPORT = 1002, SCAN = 1003, IMAGE = 1004;
    private static final int BACKUP = 1005, RESTORE = 1006;
    final MainActivity screen;
    private LibraryTransfer transfer;
    private final RecordManager records;
    private final SharedPreferences pending;
    private String exportKey;
    private int importGeneration;

    // No activity, editor, or dialog is retained when the device rotates.
    static final class Incoming {
        final Intent intent;
        final List<SgfIO.Game> choices;
        Incoming(Intent intent,List<SgfIO.Game> choices) {
            this.intent=intent;
            this.choices=choices;
        }
    }

    private Incoming waiting, reading, visible;
    private android.app.Dialog chooser;

    Incoming retainImport() {
        if (waiting != null) return waiting;
        if (reading != null) return reading;
        return chooser != null && chooser.isShowing() ? visible : null;
    }

    void resumeImport(Incoming next) {
        if (next == null) return;
        waiting = next;
        afterSheets();
    }

    void afterSheets() {
        if (transfer!=null) transfer.present();
        if (waiting == null) return;
        // A dismiss callback may first save a draft or present another sheet.
        screen.getWindow().getDecorView().post(() -> {
            if (waiting == null || !screen.sheets.isEmpty() || screen.isFinishing()
                    || screen.isChangingConfigurations() || screen.isDestroyed()) return;
            Incoming pending = waiting;
            waiting = null;
            if (pending.intent != null) receive(pending.intent);
            else choose(pending.choices,true);
        });
    }

    StudyDocuments(MainActivity screen, RecordManager records, Bundle state) {
        this.screen = screen;
        this.records = records;
        pending = screen.getSharedPreferences("pending_document",Context.MODE_PRIVATE);
        if (state != null) exportKey = state.getString("exportKey");
    }

    void saveState(Bundle state) { state.putString("exportKey",exportKey); }
    void scan() {
        BoardView current = screen.findViewById(R.id.boardView);
        List<int[]> seed = new java.util.ArrayList<>();
        for (int[] m : current.getMoveHistory()) if (m[0] >= 0) seed.add(new int[]{m[0],m[1],m[2],0});
        Intent intent = new Intent(screen,SetupActivity.class);
        if (!seed.isEmpty()) intent.putExtra(SetupActivity.EXTRA_MOVES,GameRecord.serialize(seed))
                .putExtra(SetupActivity.FIRST,current.isBlackTurn());
        screen.startActivityForResult(intent,SCAN);
    }

    private String defaultName() {
        return "棋谱 " + new SimpleDateFormat("MM-dd HH.mm",Locale.getDefault()).format(new Date());
    }

    void save(String name) {
        if (!screen.canSave()) return;
        if (screen.libraryBusy()) { screen.tip("正在处理棋谱，请稍候"); return; }
        if (screen.linked()) {
            new UiDialog.Builder(screen).title(name)
                    .items(new String[]{"更新这份棋谱","另存副本"},new String[]{"保留当前手数、分支、注释和复盘结果",null},
                            i -> { if (i == 0) store(screen.snapshot(name)); else saveCopy(name + " · 副本"); })
                    .negative("取消",null).show();
        } else saveCopy(name);
    }

    void restoreDraft(EditorDraft draft) {
        switch (draft.kind) {
            case PASTE: paste(draft); break;
            case RENAME: rename(draft.record,draft); break;
            case COPY: saveCopy(null,draft); break;
            default: break;
        }
    }

    private void saveCopy(String name) { saveCopy(name,null); }

    private void saveCopy(String name, EditorDraft draft) {
        EditText input = nameField(name == null || name.trim().isEmpty() ? defaultName() : name);
        android.app.Dialog dialog = new UiDialog.Builder(screen).title("保存棋谱").input(UiTheme.dialogInput(screen,input))
                .negative("取消",null).positive("保存",() -> {
                    String text = input.getText().toString().trim();
                    GameRecord record = screen.snapshot(text.isEmpty() ? defaultName() : text);
                    record.id = UUID.randomUUID().toString();
                    store(record);
                }).show();
        if (draft != null) draft.restore(input);
        screen.rememberForm(dialog,()->new EditorDraft(EditorDraft.Kind.COPY,input));
    }

    private EditText nameField(String text) {
        EditText input = new EditText(screen);
        input.setSingleLine();
        input.setHint("棋谱名");
        input.setText(text);
        input.selectAll();
        return input;
    }

    private void run(LibraryTransfer.Work work) {
        if (transfer!=null) { screen.tip("正在处理棋谱，请稍候"); return; }
        reattach(new LibraryTransfer());
        transfer.submit(records,work);
    }

    boolean busy() { return transfer!=null; }

    private void store(GameRecord record) {
        if (transfer!=null) { screen.tip("正在处理棋谱，请稍候"); return; }
        record.timestamp=System.currentTimeMillis();
        long study=screen.studyNumber();
        String title=screen.studyTitle();
        reattach(new LibraryTransfer());
        transfer.saving=true;
        transfer.submit(records,storage->{
            boolean ok=storage.save(record);
            return docs->{
                if (ok) docs.screen.savedIfCurrent(record,study,title);
                docs.screen.tip(ok ? "已保存到我的棋谱" : "保存失败，原棋谱库已保留");
            };
        });
    }

    void library() {
        if (transfer!=null) {
            if (transfer.saving) transfer.openAfterSave=true;
            return;
        }
        run(storage->{
            List<GameShelf.Item> rows=storage.items();
            boolean undo=storage.hasDeleted();
            return docs->docs.display(rows,undo);
        });
    }

    void load(GameShelf.Item item,boolean menu) {
        long study=screen.studyNumber();
        boolean opening=!screen.canSave();
        run(storage->{
            try {
                GameRecord record=storage.load(item);
                SgfIO.Game parsed=menu ? null : RecordManager.decode(record);
                return docs->{
                    if (study!=docs.screen.studyNumber() || !menu && opening && docs.screen.canSave()) return;
                    if (menu) docs.options(record);
                    else docs.screen.openRecord(record,parsed);
                };
            } catch (org.json.JSONException | IllegalArgumentException badRecord) {
                return docs->docs.screen.tip("无法打开棋谱，原记录已保留");
            }
        });
    }

    private void display(List<GameShelf.Item> rows,boolean canUndo) {
        new LibraryDialog(screen,rows,canUndo,new LibraryDialog.Actions() {
            public void open(GameShelf.Item item) { load(item,false); }
            public void more(GameShelf.Item item) { load(item,true); }
            public void importGames() { libraryMenu(!rows.isEmpty()); }
            public void undo() {
                run(storage->{
                    boolean ok=storage.undoDelete();
                    return docs->{
                        docs.screen.tip(ok ? "已恢复棋谱" : "恢复失败，原记录已保留");
                        docs.library();
                    };
                });
            }
        });
    }

    private void rename(GameRecord r) { rename(r,null); }

    private void rename(GameRecord r,EditorDraft draft) {
        EditText input = nameField(r.name);
        android.app.Dialog dialog = new UiDialog.Builder(screen).title("重命名").input(UiTheme.dialogInput(screen,input))
                .negative("取消",this::library).positive("保存",() -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty() && !name.equals(r.name)) {
                        run(storage->{
                            boolean ok=storage.rename(r,name);
                            return docs->{
                                if (ok) docs.screen.renameIfOpen(r);
                                else docs.screen.tip("重命名失败，原棋谱已保留");
                                docs.library();
                            };
                        });
                    } else library();
                }).show();
        if (draft!=null) draft.restore(input);
        screen.rememberForm(dialog,()->{
            EditorDraft data=new EditorDraft(EditorDraft.Kind.RENAME,input);
            data.record=r;
            return data;
        });
    }

    private void options(GameRecord r) {
        new UiDialog.Builder(screen).title(r.name)
                .items(new String[]{"重命名","导出","删除"},new String[]{
                        null,"SGF 棋谱","可恢复最近一条删除记录"},i -> {
                    if (i == 0) rename(r);
                    else if (i == 2) {
                        new UiDialog.Builder(screen).title("删除「" + r.name + "」？")
                                .negative("取消",this::library).destructive("删除",() -> {
                                    run(storage->{
                                        boolean ok=storage.delete(r.id);
                                        return docs->{
                                            if (ok) docs.screen.detached(r.id);
                                            else docs.screen.tip("删除失败");
                                            docs.library();
                                        };
                                    });
                                }).show();
                    } else export(r);
                }).dangerIndex(2).negative("返回",this::library).show();
    }

    void exportOptions(GameRecord r) {
        new UiDialog.Builder(screen).title("导出当前棋谱")
                .items(new String[]{"棋谱文件 · SGF","棋盘图片 · PNG"},
                        new String[]{"全部棋步、变化与注释","当前局面与标记 · 1600 × 1600 · 隐藏分析提示"},
                        i -> { if (i==1) exportImage(r.name); else export(r); })
                .negative("取消",null).show();
    }

    private void exportImage(String title) {
        try {
            String name=title==null || title.trim().isEmpty() ? defaultName() : title;
            pickDestination(name,screen.diagram(),true);
        } catch (RuntimeException e) {
            clearPending();
            screen.tip("无法保存图片，请检查文件管理器");
        }
    }

    static String fileName(String name,boolean png) {
        String clean=name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) clean="弈研";
        int end=clean.offsetByCodePoints(0,Math.min(60,clean.codePointCount(0,clean.length())));
        return clean.substring(0,end)+(png ? ".png" : ".sgf");
    }

    // Keep large documents out of the saved-state Binder transaction.
    private void pickDestination(String name,String text,boolean png) {
        exportKey=UUID.randomUUID().toString();
        pending.edit().putString(exportKey,text).apply();
        Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(png ? "image/png" : "application/x-go-sgf")
                .putExtra(Intent.EXTRA_TITLE,fileName(name,png));
        screen.startActivityForResult(create,png?IMAGE:EXPORT);
    }

    private void export(GameRecord r) {
        String name = r.name == null || r.name.isEmpty() ? defaultName() : r.name;
        try {
            SgfIO.Game game = RecordManager.decode(r);
            String text = SgfIO.generate(game,name,r.renju != null ? r.renju : screen.isRenju());
            if (text.getBytes(StandardCharsets.UTF_8).length > SgfIO.MAX_INPUT)
                throw new IllegalArgumentException("导出文件超过 2 MB");
            try { pickDestination(name,text,false); }
            catch (ActivityNotFoundException error) {
                clearPending();
                if (text.length() > 160000) { screen.tip("未找到可用的文件管理器"); return; }
                screen.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT,fileName(name,false)).putExtra(Intent.EXTRA_TEXT,text),"分享棋谱"));
            }
        } catch (Exception e) { clearPending(); screen.tip("无法导出，请检查棋谱内容或文件管理器"); }
    }

    private void clearPending() {
        if (exportKey != null) pending.edit().remove(exportKey).apply();
        exportKey = null;
    }

    // External files or shared strings are previews until the user selects the game.
    void receive(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_VIEW.equals(action) && !Intent.ACTION_SEND.equals(action)) return;
        boolean image = Intent.ACTION_SEND.equals(action) && intent.getType()!=null
                && intent.getType().regionMatches(true,0,"image/",0,6);
        importGeneration++;
        reading = null;
        if (!screen.sheets.isEmpty()) {
            // Never let a new share replace a game under an unsaved editor.
            waiting = new Incoming(intent,null);
            screen.tip("完成当前操作后打开分享内容");
            return;
        }
        waiting = null;
        try {
            Uri uri = intent.getData();
            if (Intent.ACTION_SEND.equals(action)) {
                Object stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream instanceof Uri) uri = (Uri)stream;
                if (uri == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0)
                    uri = intent.getClipData().getItemAt(0).getUri();
                if (image) {
                    if (uri==null || !"content".equals(uri.getScheme()) || uri.getAuthority()==null) {
                        screen.tip(screen.getString(R.string.invalid_share));
                        return;
                    }
                    // The private setup screen runs under this same app UID. Asking the
                    // system to grant the URI again can fail before we can offer a retry.
                    screen.startActivityForResult(new Intent(screen,SetupActivity.class).setData(uri),SCAN);
                    return;
                }
                if (uri == null) {
                    CharSequence raw = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                    if (raw != null && raw.length() <= SgfIO.MAX_INPUT) {
                        String text = raw.toString();
                        reading = new Incoming(intent,null);
                        readAsync(() -> text,true);
                        return;
                    }
                }
            }
            if (uri != null && "content".equals(uri.getScheme())) {
                Uri content = uri;
                reading = new Incoming(intent,null);
                readAsync(() -> read(content),true);
                return;
            }
        } catch (RuntimeException bad) { /* invalid parcel or missing grant */ }
        screen.tip(image ? screen.getString(R.string.invalid_share) : "请分享 SGF 文件或棋谱文本");
    }

    void importMenu() {
        new UiDialog.Builder(screen).title("导入棋谱")
                .items(new String[]{"从文件导入 (.sgf)","粘贴文本导入"},this::importSgf)
                .negative("取消",null).show();
    }

    void importSgf(int index) {
        if (index == 1) { paste(); return; }
        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { screen.startActivityForResult(open,IMPORT); }
        catch (ActivityNotFoundException error) { paste(); }
    }

    private void libraryMenu(boolean saved) {
        String[] titles=saved
                ? new String[]{"从文件导入 (.sgf)","粘贴文本导入","备份全部棋谱","从备份恢复"}
                : new String[]{"从文件导入 (.sgf)","粘贴文本导入","从备份恢复"};
        String backup="保留分支、注释、进度和复盘结果";
        String restore="选择 .yybk 文件 · 保留本机棋谱";
        new UiDialog.Builder(screen).title(saved ? "导入与备份" : "导入棋谱")
                .items(titles,saved ? new String[]{null,null,backup,restore} : new String[]{null,null,restore},i->{
                    if (i<2) { importSgf(i); return; }
                    if (transfer!=null) { screen.tip("正在处理棋谱，请稍候"); return; }
                    boolean save=saved && i==2;
                    Intent pick=new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType(save ? "application/octet-stream" : "*/*");
                    if (save) pick.putExtra(Intent.EXTRA_TITLE,"弈研棋谱-"
                            +new SimpleDateFormat("yyyyMMdd-HHmm",Locale.ROOT).format(new Date())+".yybk");
                    try { screen.startActivityForResult(pick,save ? BACKUP : RESTORE); }
                    catch (ActivityNotFoundException error) { screen.tip("未找到可用的文件管理器"); }
                }).negative("返回",this::library).show();
    }

    void reattach(LibraryTransfer job) {
        transfer=job;
        if (job!=null) job.attach(this);
    }

    LibraryTransfer detach() {
        LibraryTransfer job=transfer;
        if (job!=null) job.detach(this);
        transfer=null;
        return job;
    }

    void transferEnded(LibraryTransfer job) {
        if (job==transfer) {
            detach();
            screen.libraryChanged();
        }
    }

    void restore(LibraryBackup.Merge plan) {
        run(storage->{
            boolean ok=storage.merge(plan);
            return docs->{
                if (!ok) { docs.screen.tip("未能恢复，请检查棋谱库后重试"); return; }
                docs.screen.tip("已恢复 "+plan.added+" 份棋谱");
                docs.library();
            };
        });
    }

    private void paste() { paste(null); }

    private void paste(EditorDraft draft) {
        EditText input = new EditText(screen);
        input.setHint("(;GM[4]SZ[15];B[hh];W[gi])");
        input.setMinLines(3);
        input.setMaxLines(7);
        android.app.Dialog dialog = new UiDialog.Builder(screen).title("粘贴 SGF").input(UiTheme.dialogInput(screen,input))
                .negative("取消",null).positive("导入",() -> {
                    String text = input.getText().toString();
                    if (text.length() > 16384) readAsync(() -> text);
                    else {
                        try { choose(SgfIO.collection(text),false); }
                        catch (IllegalArgumentException error) { screen.tip(error.getMessage()); }
                    }
                }).show();
        if (draft!=null) draft.restore(input);
        screen.rememberForm(dialog,()->new EditorDraft(EditorDraft.Kind.PASTE,input));
    }

    private void choose(List<SgfIO.Game> games,boolean preview) {
        if (!screen.sheets.isEmpty()) {
            waiting = new Incoming(null,games);
            return;
        }
        if (!preview && games.size() == 1) { screen.open(games.get(0)); return; }
        String[] names = new String[games.size()];
        for (int i = 0; i < names.length; i++) {
            SgfIO.Game g = games.get(i);
            names[i] = (g.name == null ? "棋谱 " + (i+1) : g.name) + "  ·  " + (g.moves.size() - g.setup) + " 手";
        }
        visible = new Incoming(null,games);
        chooser = new UiDialog.Builder(screen).title(games.size() == 1 ? "打开分享的棋谱" : "选择一局")
                .items(names,i -> screen.open(games.get(i))).negative("取消",null).show();
        chooser.setOnDismissListener(dialog -> {
            if (chooser == dialog) { visible = null; chooser = null; }
        });
    }

    private interface Source { String text() throws Exception; }

    private void readAsync(Source source) { readAsync(source,false); }

    private void readAsync(Source source,boolean preview) {
        int generation = ++importGeneration;
        BoardView board = screen.findViewById(R.id.boardView);
        long revision = board.revision();
        new Thread(() -> {
            try {
                List<SgfIO.Game> result = SgfIO.collection(source.text());
                screen.runOnUiThread(() -> {
                    if (generation != importGeneration || screen.isDestroyed() || screen.isFinishing()) return;
                    reading = null;
                    choose(result,preview || revision != board.revision());
                });
            } catch (IllegalArgumentException e) { importError(generation,e.getMessage()); }
            catch (Exception error) { importError(generation,"读取失败，请检查文件权限"); }
        },"SGF-reader").start();
    }

    private void importError(int generation,String message) {
        screen.runOnUiThread(() -> {
            if (generation != importGeneration || screen.isDestroyed() || screen.isFinishing()) return;
            reading = null;
            screen.tip(message);
        });
    }

    private String read(Uri uri) throws Exception {
        try (InputStream in = screen.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1;) {
                if (bytes.size()+n > SgfIO.MAX_INPUT) throw new IllegalArgumentException("仅支持 2 MB 以内的棋谱");
                bytes.write(buffer,0,n);
            }
            return SgfIO.decode(bytes.toByteArray());
        }
    }

    private void report(String message) {
        screen.runOnUiThread(() -> { if (!screen.isDestroyed()) screen.tip(message); });
    }

    void result(int code, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null) {
            if (code == EXPORT || code == IMAGE) clearPending();
            return;
        }
        if (code == SCAN) {
            try {
                SgfIO.Game game = new SgfIO.Game();
                game.moves.addAll(GameRecord.deserialize(data.getStringExtra(SetupActivity.EXTRA_MOVES)));
                game.setup = game.moves.size();
                if (game.setup == 0) throw new IllegalArgumentException();
                game.firstBlack = data.getBooleanExtra(SetupActivity.FIRST,GamePosition.guessBlack(game.moves));
                screen.open(game);
            } catch (IllegalArgumentException e) { screen.tip("摆子数据无效，请检查棋盘"); }
            return;
        }
        Uri uri = data.getData();
        if (uri == null) { if (code == EXPORT || code == IMAGE) clearPending(); return; }
        if (code==BACKUP || code==RESTORE) {
            if (!"content".equals(uri.getScheme()) || transfer!=null) {
                screen.tip("请选择可访问的备份文件");
                return;
            }
            reattach(new LibraryTransfer());
            transfer.start(screen.getApplicationContext().getContentResolver(),uri,records,code==BACKUP);
            return;
        }
        if (code == IMPORT) {
            reading=new Incoming(new Intent(Intent.ACTION_VIEW,uri),null);
            readAsync(() -> read(uri));
        }
        if ((code==EXPORT || code==IMAGE) && exportKey != null) {
            String content=pending.getString(exportKey,null);
            clearPending();
            if (content==null) { screen.tip("导出内容已失效，请重试"); return; }
            android.graphics.Picture image;
            try { image=code==IMAGE ? BoardDiagram.record(screen,content) : null; }
            catch (Exception | OutOfMemoryError bad) { screen.tip("无法生成棋盘图片"); return; }
            new Thread(() -> {
                try {
                    try (OutputStream out = screen.getContentResolver().openOutputStream(uri,"wt")) {
                        if (out == null) throw new IOException();
                        if (image!=null) BoardDiagram.write(image,out);
                        else out.write(content.getBytes(StandardCharsets.UTF_8));
                    }
                    report(image==null ? "棋谱已导出" : "棋盘图片已保存");
                } catch (Exception | OutOfMemoryError e) { report("导出失败，请检查文件权限与存储空间"); }
            },"Study-writer").start();
        }
    }
}
