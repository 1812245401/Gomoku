package com.gomoku;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Compare identical uncached, fixed-symmetry neural evaluations on this device.
 * Never benchmark an active game or persist an incomplete run. */
final class DeviceTuner extends Thread {
    interface Listener {
        void progress(int step, int total, String label);
        void complete(Result result);
        void failed();
    }

    private static final String POSITION =
            "set_position B H8 W G7 B J8 W G8 B G9 W F10 B H9 W H7 B J7 W J10";

    static final class Result {
        final int threads, recommended, count;
        final boolean spin;
        final long median;
        final String report;
        final double[] rates;
        Result(int selected,long[] times,String report,double[] rates) {
            threads = threadsAt(selected);
            spin = spinAt(selected);
            median = times[selected];
            count = times.length;
            this.report = report;
            this.rates = rates;
            recommended = recommend(rates);
        }
    }

    private final boolean lowMemory;
    private final EngineManager engine;
    private final Listener listener;
    private final int cores;
    private volatile GtpClient active;

    DeviceTuner(EngineManager engine, boolean lowMemory, Listener listener) {
        super("Zhizi-calibration");
        this.engine = engine;
        this.lowMemory = lowMemory;
        this.listener = listener;
        this.cores = SearchProfile.processors();
    }

    void cancel() {
        interrupt();
        GtpClient client = active;
        if (client != null) client.close();
    }

    // Interleave parked and spinning workers at each thread count. A single
    // thread has no pool to spin. Mixed CPUs need not peak at a power of two.
    static int combinations(int cores) { return 2 * SearchProfile.maxThreads(cores) - 1; }
    static int threadsAt(int i) { return 1 + (i + 1) / 2; }
    static boolean spinAt(int i) { return i > 0 && (i & 1) == 0; }

    static int best(long[] times) {
        long fastest = times[0];
        for (long time : times) fastest = Math.min(fastest,time);
        // Prefer the smaller pool, then parked workers, within 4% of the minimum.
        int i = 0;
        while (times[i] > fastest * 1.04) i++;
        return i;
    }

    // Prefer a less demanding mode if its measured throughput is within 4%.
    // A zero denotes an unavailable mode, never a valid measurement.
    static int recommend(double[] rates) {
        double peak = 0;
        for (int i=SearchProfile.HIGH; i<rates.length; i++) peak=Math.max(peak,rates[i]);
        for (int i=SearchProfile.HIGH; i<rates.length; i++)
            if (rates[i]>0 && rates[i]>=peak*.96) return i;
        return -1;
    }

    @Override public void run() {
        long[] times = new long[combinations(cores)];
        double[] rates = new double[SearchProfile.available(cores,lowMemory)];
        int total = times.length + rates.length - SearchProfile.HIGH;
        StringBuilder report = new StringBuilder();
        try {
            for (int i = 0; i < times.length; i++) {
                int threads = threadsAt(i);
                boolean spin = spinAt(i);
                if (isInterrupted()) return;
                listener.progress(i+1,total,threads+" 线程");
                times[i] = measure(threads,spin);
                if (isInterrupted()) return;
                if (i > 0) report.append('\n');
                report.append(threads).append(spin ? " 线程 · 加速     " : " 线程 · 标准     ").append(millis(times[i])).append(" 毫秒");
            }
            int selected = best(times);
            for (int mode=SearchProfile.HIGH; mode<rates.length; mode++) {
                if (isInterrupted()) return;
                listener.progress(times.length+1+mode-SearchProfile.HIGH,total,SearchProfile.NAMES[mode]);
                SearchProfile profile = new SearchProfile(mode,cores,lowMemory,
                        threadsAt(selected),spinAt(selected));
                try {
                    rates[mode] = throughput(profile);
                } catch (InterruptedException cancelled) {
                    return;
                } catch (Exception error) {
                    if (mode == SearchProfile.HIGH) throw error;
                    // Optional modes may be unavailable under memory pressure.
                }
            }
            if (!isInterrupted()) listener.complete(new Result(selected,times,report.toString(),rates));
        } catch (InterruptedException cancelled) {
            return;
        } catch (Exception unavailable) {
            if (!isInterrupted()) listener.failed();
        }
    }

    static String millis(long nanos) {
        long tenths = Math.max(1, Math.round(nanos / 100000.0));
        return tenths/10 + "." + tenths%10;
    }

    private long measure(int threads, boolean spin) throws Exception {
        SearchProfile test = new SearchProfile(SearchProfile.HIGH,cores,true,threads,spin);
        try (GtpClient client = new GtpClient(engine.launchEngine(test),new GtpClient.Listener() {
            public void frame(long id, String line) {}
            public void exited(String message) {}
        })) {
            active = client;
            if (isInterrupted()) throw new InterruptedException();
            client.open(false);
            client.command(POSITION);
            // KataGomo rawNN explicitly bypasses its result cache. Warm up once before timing.
            client.command("kata-raw-nn 0");
            long[] times = new long[5];
            for (int i = 0; i < times.length; i++) {
                if (isInterrupted()) throw new InterruptedException();
                long start = System.nanoTime();
                String output = client.command("kata-raw-nn " + i);
                times[i] = System.nanoTime() - start;
                if (!output.contains("whiteWin ") || !output.contains("policyPass "))
                    throw new IOException("神经网络输出不完整");
            }
            Arrays.sort(times);
            return times[times.length/2];
        } finally { active = null; }
    }

    // Measure completed network calls, not root visits, which include cache
    // hits and tactical search. Ignore launch and the first few search frames.
    private static final class Sample implements GtpClient.Listener {
        final CountDownLatch done = new CountDownLatch(1);
        private long first, start, baseline;
        private double rate;

        @Override public void frame(long id,String line) {
            if (done.getCount()==0) return;
            List<Candidate> moves=Candidate.parse(line);
            if (moves.isEmpty() || moves.get(0).evaluations<0) return;
            long now=System.nanoTime();
            long count=moves.get(0).evaluations;
            if (first==0) first=now;
            if (now-first < 450_000_000L) return;
            if (start==0) { start=now; baseline=count; return; }
            if (now-start >= 3_000_000_000L && count>baseline) {
                rate=(count-baseline)*1_000_000_000.0/(now-start);
                done.countDown();
            }
        }

        @Override public void exited(String message) { done.countDown(); }
    }

    private double throughput(SearchProfile profile) throws Exception {
        Sample sample=new Sample();
        try (GtpClient client=new GtpClient(engine.launchEngine(profile),sample)) {
            active=client;
            if (isInterrupted()) throw new InterruptedException();
            client.open(true);
            client.command(POSITION);
            client.analyze(1,true);
            if (!sample.done.await(12,TimeUnit.SECONDS) || sample.rate<=0)
                throw new IOException("未收到有效测速结果");
            return sample.rate;
        } finally { active=null; }
    }
}
