package com.gomoku;

import java.util.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public final class SgfBench {
    static volatile long sink;
    static final com.sun.management.ThreadMXBean bean =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    static long allocated() { return bean.getThreadAllocatedBytes(Thread.currentThread().getId()); }

    static String sample(int leaves,int length) {
        StringBuilder b=new StringBuilder("(;GM[4]FF[4]SZ[15]RU[renju]GN[分支与注释]C[根节点]");
        for(int leaf=0;leaf<leaves;leaf++) {
            b.append('(');
            for(int i=0;i<length;i++) {
                b.append(i%2==0 ? ";B[" : ";W[");
                if (i<124) {
                    int point=(i*53+leaf)%225;
                    b.append((char)(97+point%15)).append((char)(97+point/15));
                }
                b.append(']');
                if (i==16 || i==101 || i==length-1)
                    b.append("N[第").append(i+1).append("手]C[实战与分支 ").append(leaf+1).append("]TR[dd]LB[ib:X]");
            }
            b.append(')');
        }
        return b.append(')').toString();
    }

    static void export(String version,String title,int leaves,int length,int runs,int batch) throws Exception {
        SgfIO.Game game=SgfIO.parseGame(sample(leaves,length));
        String out=null;
        long[] ns=new long[runs];
        long[] heap=new long[runs];
        for(int j=-3;j<runs;j++) {
            long bytes=allocated(), start=System.nanoTime();
            for(int i=0;i<batch;i++) {out=SgfIO.generate(game,game.name,true);sink+=out.length();}
            long elapsed=System.nanoTime()-start;
            if(j>=0){ns[j]=elapsed/batch;heap[j]=(allocated()-bytes)/batch;}
        }
        SgfIO.Game actual=SgfIO.parseGame(out);
        if(!game.notes.equals(actual.notes)||!game.marks.equals(actual.marks)||!game.titles.equals(actual.titles)||
           actual.alternatives.size()!=leaves-1 || game.moves.size()!=length)throw new AssertionError();
        Files.write(Paths.get(version+"-"+title+".sgf"),out.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
        Arrays.sort(ns);Arrays.sort(heap);
        System.out.printf(Locale.ROOT,"%s %-9s %dx%d runs %dx%d wall median=%.3f ms allocated=%,d bytes%n",version,title,
                leaves,length,runs,batch,ns[runs/2]/1e6,heap[runs/2]);
    }
    public static void main(String[] args) throws Exception {
        export(args[0],"match",1,110,13,50);
        export(args[0],"branches",20,120,11,10);
        export(args[0],"stress",30,2000,7,1);
    }
}
