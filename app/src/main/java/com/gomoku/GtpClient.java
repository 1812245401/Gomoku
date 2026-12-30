package com.gomoku;

import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One command writer and one stdout reader. A streaming response is acknowledged by
 * its numbered header, not by the final blank line (which arrives only after stop).
 */
final class GtpClient implements Closeable {
    interface Listener {
        void frame(long id, String line);
        void exited(String message);
    }

    private static final String TAG = "Gomoku.GTP";
    private static final int TIMEOUT_SECONDS = 30;
    private final Process process;
    private final Listener listener;
    private final BufferedWriter writer;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicReference<Reply> expected = new AtomicReference<>();
    private volatile String lastError;
    private int serial;
    private boolean streaming;

    private static final class Reply {
        final int number;
        final long analysis;
        final CountDownLatch done = new CountDownLatch(1);
        final StringBuilder text = new StringBuilder();
        boolean success;
        Reply(int number, long analysis) { this.number = number; this.analysis = analysis; }
    }

    GtpClient(Process process, Listener listener) {
        this.process = process;
        this.listener = listener;
        writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    }

    void open(boolean renju) throws Exception {
        worker("stderr", this::readErrors);
        worker("stdout", this::readOutput);
        send("boardsize 15", 0, 120);
        setRule(renju);
    }

    void setRule(boolean renju) throws Exception {
        String rule = renju ? "RENJU" : "FREESTYLE";
        command("kata-set-rule basicrule " + rule);
        if (!command("kata-get-rules").contains(rule)) throw new IOException("规则切换未生效");
    }

    String command(String command) throws Exception {
        return send(command, 0, TIMEOUT_SECONDS);
    }

    void analyze(long request, boolean black) throws Exception {
        send("kata-analyze " + (black ? "B" : "W") + " 15 maxmoves 6", request, TIMEOUT_SECONDS);
    }

    void review(long request, boolean black, int budget) throws Exception {
        send("gomoku-review " + (black ? "B " : "W ") + budget, request, TIMEOUT_SECONDS);
    }

    void stopAnalysis() throws Exception {
        if (streaming) command("name");
    }

    private String send(String command, long analysis, int timeout) throws Exception {
        Reply reply = new Reply(++serial, analysis);
        if (!expected.compareAndSet(null, reply)) throw new IllegalStateException("并发 GTP 命令");
        try {
            if (closed.get()) throw new EOFException("引擎已停止");
            writer.write(reply.number + " " + command);
            writer.newLine();
            writer.flush();
            if (!reply.done.await(timeout, TimeUnit.SECONDS)) {
                throw new IOException("引擎响应超时");
            }
            if (closed.get()) throw new EOFException("引擎已退出");
            if (!reply.success) throw new IOException("引擎拒绝了指令 " + reply.text);
            streaming = analysis > 0;
            return reply.text.toString();
        } finally {
            expected.compareAndSet(reply, null);
        }
    }

    private void readOutput() {
        long stream = 0;
        Reply body = null;
        try (BufferedReader out = reader(process.getInputStream())) {
            String raw;
            while (!closed.get() && (raw = out.readLine()) != null) {
                String line = raw.trim();
                if (line.isEmpty()) {
                    if (body != null) {
                        body.done.countDown();
                        body = null;
                    }
                    continue;
                }
                char first = line.charAt(0);
                if (first == '=' || first == '?') {
                    int end = 1;
                    while (end < line.length() && Character.isDigit(line.charAt(end))) end++;
                    Reply reply = expected.get();
                    if (reply == null || end == 1 || !line.substring(1,end).equals(Integer.toString(reply.number))) continue;
                    reply.success = first == '=';
                    reply.text.append(line.substring(end).trim());
                    stream = reply.success ? reply.analysis : 0;
                    if (stream != 0) reply.done.countDown();
                    else body = reply;
                } else if (line.startsWith("info move ")) {
                    if (stream != 0) listener.frame(stream, line);
                } else if (body != null && body.text.length() < 65536) {
                    if (body.text.length() > 0) body.text.append('\n');
                    body.text.append(line);
                }
            }
        } catch (IOException | RuntimeException e) {
            if (!closed.get()) Log.w(TAG, "引擎输出中断", e);
        } finally {
            if (finish()) {
                Log.w(TAG, "Engine stopped, last diagnostic: " + lastError);
                listener.exited("引擎已退出，请重试");
            }
        }
    }

    private static BufferedReader reader(InputStream in) {
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    private void readErrors() {
        try (BufferedReader errors = reader(process.getErrorStream())) {
            for (String line; (line = errors.readLine()) != null;) {
                lastError = line;
                if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, line);
            }
        } catch (IOException ignored) {
            // A process shutdown closes the pipe.
        }
    }

    private static void worker(String label, Runnable job) {
        Thread t = new Thread(job, "Zhizi-" + label);
        t.setDaemon(true);
        t.start();
    }

    private boolean finish() {
        if (!closed.compareAndSet(false, true)) return false;
        Reply pending = expected.get();
        if (pending != null) pending.done.countDown();
        worker("close", () -> {
            process.destroy();
            try { writer.close(); } catch (IOException ignored) {}
        });
        return true;
    }

    @Override public void close() { finish(); }
}
