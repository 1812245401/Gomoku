package com.gomoku;

import android.content.Context;
import android.util.Log;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** A single serialized session for Zhizi b24. All process and disk I/O stays off the UI thread. */
class EngineManager {
    interface EngineCallback {
        void onReady();
        void onAnalysisOutput(long id, String line);
        void onError(String message);
        default void onProcessLost(String message) { onError(message); }
    }

    private static final String TAG = "Gomoku.Engine";
    private final ExecutorService queue = Executors.newSingleThreadExecutor(r -> new Thread(r, "Zhizi-GTP"));
    private final AtomicLong request = new AtomicLong();
    private final EngineFiles files;
    private volatile Session active;

    EngineManager(Context context) { files = new EngineFiles(context); }
    Process launchEngine(SearchProfile profile) throws Exception { return files.launch(profile); }

    private final class Session implements GtpClient.Listener {
        final EngineCallback callback;
        volatile GtpClient client;
        volatile boolean ready;
        // Only the command queue mutates the acknowledged board.
        EngineLine position;

        Session(EngineCallback cb) { callback = cb; }
        @Override public void frame(long id, String line) {
            if (current(id)) callback.onAnalysisOutput(id, line);
        }
        @Override public void exited(String message) { fail(message,true); }

        boolean current(long id) { return active == this && ready && request.get() == id; }

        void fail(String message,boolean lost) {
            synchronized (EngineManager.this) {
                if (active != this) return;
                stopEngine();
            }
            if (lost) callback.onProcessLost(message); else callback.onError(message);
        }
    }

    synchronized void startEngine(boolean renju, SearchProfile profile, EngineCallback callback) {
        stopEngine();
        Session s = new Session(callback);
        active = s;
        queue.execute(() -> {
            if (s != active) return;
            try {
                GtpClient client = new GtpClient(launchEngine(profile), s);
                s.client = client;
                if (s != active) {
                    client.close();
                    return;
                }
                client.open(renju);
                if (s != active) return;
                s.ready = true;
                callback.onReady();
            } catch (Exception error) { handle(s, error); }
        });
    }

    synchronized void stopEngine() {
        request.incrementAndGet();
        Session old = active;
        active = null;
        if (old != null && old.client != null) old.client.close();
    }

    synchronized void shutdown() {
        stopEngine();
        queue.shutdownNow();
    }

    private void handle(Session s, Exception error) {
        if (s != active) return;
        Log.e(TAG, "引擎指令失败", error);
        String what = error.getMessage();
        s.fail(what != null && !what.isEmpty() ? what : "引擎未响应，请重试",error instanceof java.io.EOFException);
    }

    void changeRule(boolean renju) {
        request.incrementAndGet();
        Session s = active;
        if (s == null || !s.ready) return;
        queue.execute(() -> {
            if (s != active) return;
            try {
                s.position = null;
                s.client.command("clear_board");
                s.client.setRule(renju);
            } catch (Exception error) { handle(s, error); }
        });
    }

    long analyze(EngineLine snapshot,boolean black,int budget) {
        long id = request.incrementAndGet();
        Session s = active;
        if (s == null || !s.ready) return id;
        queue.execute(() -> {
            if (!s.current(id)) return;
            try {
                sync(s,id,snapshot);
                if (!s.current(id)) return;
                // Before continuous search, check for a verified line ending in five.
                // No simulated visits or NN throughput are attributed to this result.
                if (snapshot.size >= 3) {
                    String solved = s.client.command("gomoku-proof " + (black ? "B" : "W"));
                    if (!s.current(id)) return;
                    if (solved.startsWith("info move ")) {
                        s.frame(id,solved);
                        return;
                    }
                }
                if (budget == 0) s.client.analyze(id, black);
                else s.client.review(id,black,budget);
            } catch (Exception error) { handle(s, error); }
        });
        return id;
    }

    private void sync(Session s,long id,EngineLine next) throws Exception {
        GtpClient client=s.client;
        EngineLine previous=s.position;
        int shared=next.shared(previous);
        if (previous!=null && next.setup==previous.setup && previous.size==shared && next.size==shared)
            return;
        // Until every command is acknowledged, a cancellation forces the next sync to rebuild.
        s.position=null;
        if (previous!=null && previous.setup==next.setup && shared>=next.setup
                && previous.size-shared<=2 && shared>0) {
            for (int i=shared;i<previous.size;i++) {
                if (!s.current(id)) return;
                client.command("undo");
            }
        } else if (previous==null || previous.size>0 || next.setup>0) {
            if (next.setup==0) client.command("clear_board");
            else {
                StringBuilder command=new StringBuilder("set_position");
                for (int i=0;i<next.setup;i++) next.append(command,i);
                client.command(command.toString());
            }
            shared=next.setup;
        }
        if (next.size>shared && s.current(id)) {
            StringBuilder command=new StringBuilder(next.size-shared==1 ? "play" : "gomoku-play");
            for (int i=shared;i<next.size;i++) next.append(command,i);
            client.command(command.toString());
        }
        if (s.current(id)) s.position=next;
    }

    void stopAnalysis() {
        long epoch = request.incrementAndGet();
        Session s = active;
        if (s == null || !s.ready) return;
        queue.execute(() -> {
            if (!s.current(epoch)) return;
            try { s.client.stopAnalysis(); }
            catch (Exception error) { handle(s, error); }
        });
    }
}
