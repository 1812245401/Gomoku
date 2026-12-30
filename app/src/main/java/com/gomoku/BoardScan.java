package com.gomoku;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Offline, axis-aligned 15x15 screenshots. No ordering or numeral inference. */
final class BoardScan {
    static final class Result {
        final List<int[]> stones = new ArrayList<>();
        final List<Integer> check = new ArrayList<>();
        final float[] box;
        Result(float[] box) { this.box=box; }
    }

    private final int width,height;
    private final int[] pixels;
    static final int EMPTY_LABEL=0xfffeead0;
    private static final int RAYS=24;
    private static final float[] U=new float[RAYS], V=new float[RAYS];
    static {
        // Skip both axes. Intersections, crosshairs and grid lines are not disks.
        for (int k=0;k<RAYS;k++) {
            double angle=Math.toRadians(90*(k/6)+15+12*(k%6));
            U[k]=(float)Math.cos(angle);
            V[k]=(float)Math.sin(angle);
        }
    }

    BoardScan(int width,int height,int[] pixels) {
        if (Math.min(width,height)<150 || Math.max(width,height)>2048 || width*height!=pixels.length)
            throw new IllegalArgumentException("请选择清晰的 15 路棋盘截图");
        this.width=width;
        this.height=height;
        this.pixels=pixels;
    }

    Result detect(float[] crop) {
        float[] fit=new LatticeFit(width,height,pixels).locate(crop);
        float dx=fit[2],dy=fit[3];
        Result result=new Result(new float[]{fit[0]/width,fit[1]/height,14*dx/width,14*dy/height});
        for(int row=0;row<15;row++) for(int col=0;col<15;col++){
            int stone=classify(fit[0]+col*dx,fit[1]+row*dy,dx,dy,col,row);
            if (stone<0) result.check.add(row*15+col);
            else if(stone>0) result.stones.add(new int[]{col,row,stone,0});
        }
        return result;
    }

    static int luma(int c) {
        return ((c>>16&255)*54+(c>>8&255)*183+(c&255)*19)>>8;
    }

    private static int saturation(int c) {
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
    }

    private int pixel(float x,float y) {
        int col=Math.max(0,Math.min(width-1,Math.round(x)));
        int row=Math.max(0,Math.min(height-1,Math.round(y)));
        return pixels[row*width+col];
    }

    private final int[] background=new int[16],tint=new int[16];

    private static boolean isParchment(int color) {
        int r=color>>16&255,g=color>>8&255,b=color&255;
        return r>=237 && r-g>=11 && r-g<=32 && g-b>=14 && g-b<=38
                && Math.abs(g-(EMPTY_LABEL>>8&255))<=17 && Math.abs(b-(EMPTY_LABEL&255))<=18;
    }

    private int classify(float x,float y,float dx,float dy,int col,int row) {
        // Estimate the bare surface halfway between four adjacent intersections.
        // At the edges never sample the surrounding app, coordinates or shadows.
        int n=0;
        for (int j=-2;j<2;j++) for(int i=-2;i<2;i++) {
            if (col+i<0 || col+i>=14 || row+j<0 || row+j>=14) continue;
            int c=pixel(x+(i+.5f)*dx,y+(j+.5f)*dy);
            background[n]=luma(c);
            tint[n++]=saturation(c);
        }
        Arrays.sort(background,0,n);
        Arrays.sort(tint,0,n);
        int base=background[n/2],tone=tint[n/2];
        int blue=0,blueInk=0,jade=0,jadeInk=0,parchment=0,redInk=0;
        int dark=0,pale=0,neutral=0,bright=0,outline=0,colored=0;
        for(int i=0;i<RAYS;i++) {
            float ux=dx*U[i],uy=dy*V[i];
            // Two independent samples through the body reduce sensitivity to text.
            for(float r=.227f;r<.31f;r+=.064f){
                int c=pixel(x+ux*r,y+uy*r),l=luma(c),s=saturation(c);
                int red=c>>16&255,green=c>>8&255,b=c&255;
                if (red-green>=54 && green<161 && b<145) redInk++;
                if (b-red>=13 && b-green>=5 && green-red>=3) {
                    if (l>=85) blue++;
                    if (b-red>=35 && b-green>=11 && b>=110) blueInk++;
                }
                if (green-red>=16 && b-red>=9 && green-b>=4) {
                    jade++;
                    if (green-red>=30 && green-b>=7) jadeInk++;
                }
                if(s>47 || b-red>21 || green-red>21) { colored++; continue; }
                neutral++;
                if(l<Math.min(136,base-Math.min(23,Math.max(13,base/4)))) dark++;
                if(l>155 && (l>base+13 || s+27<tone)) pale++;
                if(l>160) bright++;
            }
            // Search across the rim instead of assuming one fixed stone radius.
            // A white stone on white paper may be visible only by its thin outline.
            int min=255;
            for (int step=0;step<10;step++) {
                float t=.322f+step*.018f;
                int c=pixel(x+t*ux,y+t*uy);
                min=Math.min(min,luma(c));
                // At .358 of a grid step the label disk is visible just beyond the ink.
                if (step==2 && isParchment(c)) parchment++;
            }
            if(min<base-30)outline++;
        }
        // Empty SGF labels sit on a warm disk. A real white stone with a red
        // triangle or last-move ring has an achromatic body at the same radius.
        if (dark<8 && (parchment>=20 || parchment>=14 && redInk>=2)) return 0;
        // A low-score hint can be almost white. Look for a consistent cool
        // fill and blue ink. A white stone can have a dark rim, too.
        if (dark<8 && (blue>=21 && blueInk>=5 || jade>=23 && jadeInk>=6)) return 0;
        if (bright>=11 && (blue>=16 && blueInk>=3 || jade>=17 && jadeInk>=3)) return -1;
        // Pale blue analysis bubbles can bleach to near-white under JPEG.
        // A partly colored disk with no outer rim is not enough to assert white.
        if (colored>=18 && pale>=12 && outline<8) return -1;
        if (dark>=19 && dark>bright*1.6f) return 1;
        if (pale>=21 && bright>dark || (bright>=20 && outline>=15 && base>160 && bright>dark))return 2;
        // A tiny last-move ring may cover most of a numbered stone. Require
        // strong contrast in the remaining samples. Otherwise ask for a check.
        if (outline>=16 || base<135) {
            if (dark>=14 && dark>bright*3)return 1;
            if (bright>=14 && bright>dark*3 && (pale>=11 || base>=165))return 2;
        }
        if (colored>=21 && dark+pale<10 && !(bright>=11 && outline>=15))return 0;
        if(dark>=10 || pale>=10 || (neutral>=12 && bright>=11 && outline>=11)) return -1;
        return 0;
    }
}
