package com.gomoku;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EngineSessionTest {
    // 使用真实命令队列、编号与输出读取线程。仅替换原生 GTP 进程。
    static class GtpProcess extends Process {
        final PipedInputStream reader = new PipedInputStream();
        final PrintStream reply;
        final List<String> commands = new CopyOnWriteArrayList<>();

        GtpProcess() throws IOException {
            reply = new PrintStream(new PipedOutputStream(reader), true);
        }

        public InputStream getInputStream() { return reader; }
        public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }
        public OutputStream getOutputStream() {
            return new ByteArrayOutputStream() {
                public void flush() {
                    String line = toString().trim();
                    reset();
                    if (line.isEmpty()) return;
                    String[] parts = line.split(" ", 2);
                    commands.add(parts[1]);
                    String rules = parts[1].equals("kata-get-rules") ? " FREESTYLE" : "";
                    reply.println("=" + parts[0] + rules);
                    reply.println();
                    if (parts[1].startsWith("kata-analyze")) {
                        reply.println("info move H8 visits 4 winrate 0.6 order 0");
                    }
                }
            };
        }
        public int waitFor() { return 0; }
        public int exitValue() { return 0; }
        public void destroy() { reply.close(); }
    }

    @Test public void syncAppendAndRewind() throws Exception {
        GtpProcess process = new GtpProcess();
        EngineManager manager = new EngineManager(RuntimeEnvironment.getApplication()) {
            Process launchEngine(SearchProfile profile) { return process; }
        };
        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        try {
            manager.startEngine(false, new SearchProfile(1,8,false), new EngineManager.EngineCallback() {
                public void onReady() { events.add("ready"); }
                public void onError(String message) { events.add(message); }
                public void onAnalysisOutput(long id, String text) { events.add(String.valueOf(id)); }
            });
            assertEquals("ready", events.poll(5, TimeUnit.SECONDS));
            List<int[]> moves = new ArrayList<>();
            for (int i = 0; i < 100; i++) moves.add(new int[]{i % 15, i / 15, 1 + i % 2});
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves,0),true,0)), events.poll(5, TimeUnit.SECONDS));
            assertEquals(1, count(process.commands, "gomoku-play "));
            assertTrue(process.commands.get(process.commands.size()-2).startsWith("gomoku-proof "));
            String batch = process.commands.get(process.commands.size()-3);
            assertEquals(201,batch.split(" ").length);
            assertTrue(batch.startsWith("gomoku-play B A15 W B15"));
            process.commands.clear();
            manager.stopAnalysis();
            moves.add(new int[]{10, 6, 1});
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves,0),false,0)), events.poll(5, TimeUnit.SECONDS));
            assertEquals(1, count(process.commands, "play "));
            assertTrue(process.commands.contains("play B L9"));
            assertTrue(process.commands.contains("kata-analyze W 15 maxmoves 6"));
            assertFalse(process.commands.contains("clear_board"));
            process.commands.clear();
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves.subList(0, 3),0),false,0)),
                    events.poll(5, TimeUnit.SECONDS));
            assertTrue(process.commands.contains("clear_board"));
            assertTrue(process.commands.contains("gomoku-play B A15 W B15 B C15"));
        } finally {
            manager.shutdown();
        }
    }

    @Test public void switchingAfterPassUsesTheExplicitPlayerAndOnlyUpdatesRealStones() throws Exception {
        GtpProcess process=new GtpProcess();
        EngineManager manager=new EngineManager(RuntimeEnvironment.getApplication()) {
            Process launchEngine(SearchProfile profile) { return process; }
        };
        BlockingQueue<String> events=new LinkedBlockingQueue<>();
        try {
            manager.startEngine(false,new SearchProfile(1,8,false),new EngineManager.EngineCallback() {
                public void onReady() { events.add("ready"); }
                public void onError(String message) { events.add(message); }
                public void onAnalysisOutput(long id,String text) { events.add(String.valueOf(id)); }
            });
            assertEquals("ready",events.poll(5,TimeUnit.SECONDS));
            List<int[]> moves=new ArrayList<>();
            moves.add(new int[]{7,7,1,0});
            moves.add(new int[]{8,7,2,0});
            moves.add(new int[]{6,7,1,11});
            moves.add(new int[]{-1,-1,2,12});
            moves.add(new int[]{9,7,1,13});
            long id=manager.analyze(new EngineLine(moves,2),false,0);
            moves.get(4)[0]=10;
            assertEquals(String.valueOf(id),events.poll(5,TimeUnit.SECONDS));
            assertTrue(process.commands.contains("set_position B H8 W J8"));
            assertTrue(process.commands.contains("gomoku-play B G8 B K8"));
            process.commands.clear();
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves,2),false,0)),events.poll(5,TimeUnit.SECONDS));
            assertEquals(1,count(process.commands,"undo"));
            assertTrue(process.commands.contains("play B L8"));
            assertEquals(0,count(process.commands,"set_position"));
            process.commands.clear();
            moves.remove(4);
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves,2),true,0)),events.poll(5,TimeUnit.SECONDS));
            assertEquals(1,count(process.commands,"undo"));
            assertTrue(process.commands.contains("kata-analyze B 15 maxmoves 6"));
            process.commands.clear();
            moves.get(2)[3]=987;
            moves.remove(3);
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves,2),false,0)),events.poll(5,TimeUnit.SECONDS));
            assertTrue(process.commands.contains("kata-analyze W 15 maxmoves 6"));
            assertEquals(0,count(process.commands,"undo"));
            assertEquals(0,count(process.commands,"set_position"));
            assertEquals(0,count(process.commands,"play"));
            process.commands.clear();
            assertEquals(String.valueOf(manager.analyze(new EngineLine(moves,0),false,0)),events.poll(5,TimeUnit.SECONDS));
            assertTrue(process.commands.contains("clear_board"));
            assertTrue(process.commands.contains("gomoku-play B H8 W J8 B G8"));
        } finally { manager.shutdown(); }
    }

    private int count(List<String> lines, String prefix) {
        int result = 0;
        for (String line : lines) if (line.startsWith(prefix)) result++;
        return result;
    }
}
