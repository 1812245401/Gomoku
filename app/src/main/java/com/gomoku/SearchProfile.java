package com.gomoku;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;

/** The user-visible budget is shared by all inference lanes, never multiplied by their count. */
final class SearchProfile {
    // Keep the first three preference values stable across installations and upgrades.
    static final int ECO=0, BALANCED=1, HIGH=2, FAST=3, FULL=4;
    static final String[] NAMES={"省电","均衡","高性能","极速","满载"};
    final int lanes;
    final int mode;
    final int workers;
    final int inference;
    final int cachePower;
    final boolean spin;

    SearchProfile(int mode, int cores, boolean lowMemory) {
        this(mode, cores, lowMemory, 0);
    }

    SearchProfile(int mode, int cores, boolean lowMemory, int tuned) {
        this(mode,cores,lowMemory,tuned,false);
    }

    SearchProfile(int mode,int cores,boolean lowMemory,int tuned,boolean fast) {
        this.mode=mode<0 || mode>=NAMES.length ? BALANCED
                : mode>=available(cores,lowMemory) ? HIGH : mode;
        int budget=maxThreads(cores);
        int target;
        switch (this.mode) {
            case ECO: target=Math.min(2,Math.max(1,cores/4)); break;
            case BALANCED: target=Math.min(3,Math.max(1,cores/2)); break;
            case FAST: target=6; break;
            case FULL: target=budget=Math.min(8,cores); break;
            default: target=tuned>0 ? tuned : 4;
        }
        inference=Math.min(budget,target);
        lanes=this.mode==FULL ? 2 : 1;
        spin=inference>1 && (this.mode>=FAST || this.mode==HIGH && (tuned<=0 || fast));
        workers=lanes==2 ? 4 : this.mode==ECO || cores<4 ? 1 : 2;
        cachePower=lowMemory ? 14 : this.mode==ECO ? 15 : this.mode==BALANCED ? 16 : 17;
    }

    static int available(int cores,boolean low) {
        if (cores<5) return HIGH+1;
        return low || cores<6 ? FAST+1 : FULL+1;
    }

    String placement() {
        if (mode==FULL) return "split";
        // Keep the three non-spinning workers off slow cores on asymmetric
        // phones. The native layer falls back when topology is unavailable.
        if (mode==FAST || (mode==BALANCED && inference==3)) return "fast";
        return "normal";
    }

    static SearchProfile current(Context context) {
        return forMode(context, prefs(context).getInt("mode", 1));
    }

    static boolean lowMemory(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(memory);
        return am.isLowRamDevice() || memory.lowMemory ||
                (memory.totalMem>0 && memory.totalMem<=(3L<<30)) ||
                (memory.availMem>0 && memory.availMem<(512L<<20));
    }

    static SearchProfile forMode(Context context, int mode) {
        return new SearchProfile(mode,processors(),lowMemory(context),tuned(context),
                prefs(context).getBoolean(tuningKey()+".spin",false));
    }

    // The single-session latency sweep keeps a core free for the interface.
    // Full load has its own end-to-end search measurement using all allowed cores.
    static int maxThreads(int cores) { return Math.max(1, Math.min(8, cores - 1)); }

    static int processors() { return Math.max(1, Runtime.getRuntime().availableProcessors()); }

    void save(Context context) {
        prefs(context).edit().putInt("mode", mode).apply();
    }

    // Commit the latency choice and its throughput comparison together. A
    // cancelled run never displaces the last successful device measurement.
    static void saveTuning(Context context,DeviceTuner.Result result) {
        String key=tuningKey();
        SharedPreferences.Editor edit=prefs(context).edit().putInt(key,result.threads)
                .putBoolean(key+".spin",result.spin);
        for (int i=HIGH;i<NAMES.length;i++) {
            int tenths=i<result.rates.length ? (int)Math.round(result.rates[i]*10) : 0;
            edit.putInt(key+".rate."+i,tenths);
        }
        edit.apply();
    }

    static int measuredTenths(Context context,int mode) {
        return prefs(context).getInt(tuningKey()+".rate."+mode,0);
    }

    static int tuned(Context context) { return prefs(context).getInt(tuningKey(), 0); }

    private static String tuningKey() {
        return "b24.v1." + EngineFiles.MODEL_SHA.substring(0, 8) + "." + processors();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("performance", Context.MODE_PRIVATE);
    }

    String overrideConfig() {
        return "numSearchThreads=" + workers + ",backendNumThreads=" + inference
                + ",numNNServerThreadsPerModel=" + lanes + ",nnCacheSizePowerOfTwo=" + cachePower;
    }
}
