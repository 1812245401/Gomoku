package com.gomoku;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** A retained, single operation. The worker only receives storage and immutable inputs. */
final class LibraryTransfer {
    interface Result { void deliver(StudyDocuments owner); }
    interface Work { Result run(RecordManager storage); }
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final Executor IO=Executors.newSingleThreadExecutor(r->new Thread(r,"Study-library"));
    // Reuse the library queue so a preview never races a just-finished save
    // or merge. It doesn't occupy the foreground operation slot.
    static void recent(StudyInspector view,int generation) {
        java.lang.ref.WeakReference<StudyInspector> target=new java.lang.ref.WeakReference<>(view);
        GameShelf shelf=GameShelf.get(view.getContext());
        IO.execute(()->{
            List<GameShelf.Item> items=previewItems(shelf);
            main.post(()->{
                StudyInspector panel=target.get();
                if (panel!=null) panel.recentLoaded(generation,items);
            });
        });
    }

    private static List<GameShelf.Item> previewItems(GameShelf shelf) {
        try { return shelf.recent(); }
        catch (RuntimeException failure) {
            // Library actions still present the full error; an optional preview can be omitted.
            return Collections.emptyList();
        }
    }

    private StudyDocuments listener;
    private boolean shown;
    private final Runnable progress=()->feedback(true);
    private Result ready;
    boolean saving, openAfterSave;
    private LibraryBackup.Merge preview;
    private String message;
    private android.app.Dialog sheet;

    void attach(StudyDocuments listener) {
        this.listener=listener;
        if (listener!=null) {
            if (message==null && preview==null && ready==null) main.postDelayed(progress,280);
            present();
        }
    }

    private void feedback(boolean visible) {
        if (listener==null || visible==shown) return;
        shown=visible;
        TextView button=listener.screen.findViewById(saving ? R.id.btnSave : R.id.btnLibrary);
        int progressText=saving ? R.string.processing_save : R.string.processing_library;
        button.setText(visible ? progressText : saving ? R.string.save : R.string.library);
        button.setContentDescription(listener.screen.getString(visible ? progressText :
                saving ? R.string.save_record : R.string.my_library));
    }

    private void endProgress() {
        main.removeCallbacks(progress);
        feedback(false);
    }

    void detach(StudyDocuments old) {
        if (old!=listener) return;
        endProgress();
        listener=null;
        sheet=null;
    }

    void submit(RecordManager records,Work work) {
        IO.execute(()->{
            try {
                Result result=work.run(records);
                main.post(()->{
                    ready=result;
                    present();
                });
            } catch (RuntimeException | OutOfMemoryError error) {
                complete(null,"无法处理棋谱库，原存档已保留");
            }
        });
    }

    void start(ContentResolver resolver,Uri uri,RecordManager records,boolean export) {
        IO.execute(()->{
            LibraryBackup.Merge merge=null;
            String text=null;
            try {
                String snapshot=records.libraryJson();
                if (export) {
                    byte[] data=LibraryBackup.encode(snapshot);
                    try (OutputStream out=resolver.openOutputStream(uri,"wt")) {
                        if (out==null) throw new IOException();
                        out.write(data);
                    }
                    text="已备份我的棋谱";
                } else try (InputStream in=resolver.openInputStream(uri)) {
                    merge=LibraryBackup.plan(snapshot,in);
                    if (merge.added==0) text="这些棋谱已全部保存";
                }
            } catch (Exception | OutOfMemoryError error) {
                text=export ? "备份失败，请检查棋谱与存储空间" : "无法读取备份，请选择完整的弈研备份文件";
                if (error instanceof IllegalArgumentException && LibraryBackup.SIZE_ERROR.equals(error.getMessage()))
                    text=LibraryBackup.SIZE_ERROR;
            }
            complete(merge,text);
        });
    }

    private void complete(LibraryBackup.Merge result,String status) {
        main.post(()->{
            preview=result;
            message=status;
            present();
        });
    }

    void present() {
        StudyDocuments docs=listener;
        if (docs==null || sheet!=null || (preview==null && message==null && ready==null)) return;
        endProgress();
        MainActivity owner=docs.screen;
        if (owner.isFinishing() || owner.isDestroyed() || owner.isChangingConfigurations()) return;
        if (message!=null) {
            docs.transferEnded(this);
            owner.tip(message);
            return;
        }
        if (!owner.sheets.isEmpty()) return;
        if (ready!=null) {
            Result result=ready;
            ready=null;
            docs.transferEnded(this);
            result.deliver(docs);
            if (openAfterSave) docs.library();
            return;
        }
        LibraryBackup.Merge plan=preview;
        StringBuilder summary=new StringBuilder("保留本机棋谱和当前对局");
        if (plan.skipped>0) summary.append("\n跳过 ").append(plan.skipped).append(" 份相同棋谱");
        if (plan.copies>0) summary.append("\n另存 ").append(plan.copies).append(" 份不同版本");
        TextView description=new TextView(owner);
        description.setText(summary);
        description.setTextSize(15);
        description.setTextColor(owner.getResources().getColor(R.color.muted));
        int gap=UiTheme.dp(owner,20);
        description.setPadding(gap,0,gap,gap);
        description.setLineSpacing(UiTheme.dp(owner,5),1f);
        sheet=new UiDialog.Builder(owner).title("恢复 "+plan.added+" 份棋谱？").input(description)
                .negative("取消",null).positive("恢复",()->{
                    docs.transferEnded(this);
                    docs.restore(plan);
                }).show();
        sheet.setOnDismissListener(d->{ if (d==sheet) docs.transferEnded(this); });
    }
}
