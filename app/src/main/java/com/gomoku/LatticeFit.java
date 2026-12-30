package com.gomoku;

import java.util.Arrays;

/**
 * Fit both axes of a 15-line square lattice. The crop is a hint, never permission to
 * invent intersections. Works with either polarity and tolerates covered line ends.
 */
final class LatticeFit {
    private final int width, height, probe;
    private final byte[] gray;
    private final int[] vertical, horizontal;

    LatticeFit(int width,int height,int[] pixels) {
        this.width = width;
        this.height = height;
        gray = new byte[pixels.length];
        for (int i = 0; i < pixels.length; i++) gray[i] = (byte)BoardScan.luma(pixels[i]);
        vertical = new int[width];
        horizontal = new int[height];
        probe = Math.min(6,Math.max(2,Math.min(width,height)/305));
    }

    // Signed ridge energy. Ignore steps that have no corresponding opposite edge.
    private static int ridge(int a,int b) {
        if (a > 7 && b > 7) return Math.min(128,Math.min(a,b));
        if (a < -7 && b < -7) return Math.max(-128,Math.max(a,b));
        return 0;
    }

    private void project(int left,int top,int right,int bottom) {
        int shift = width*probe;
        Arrays.fill(vertical,0);
        Arrays.fill(horizontal,0);
        for (int y = Math.max(probe,top); y < Math.min(height-probe,bottom); y++) {
            int x0 = Math.max(probe,left), end = Math.min(width-probe,right), sum = 0;
            for (int x=x0, p=y*width+x0; x<end; x++,p++) {
                int l = gray[p] & 255;
                vertical[x] += ridge((gray[p-probe]&255)-l,(gray[p+probe]&255)-l);
                sum += ridge((gray[p-shift]&255)-l,(gray[p+shift]&255)-l);
            }
            horizontal[y] = sum;
        }
    }

    float[] locate(float[] hint) {
        int side = Math.min(width,height);
        float x0 = -1,y0 = -1,x1 = -1,y1 = -1;
        if (hint != null) {
            if (hint.length != 4) throw badGrid();
            x0=hint[0]*width;
            y0=hint[1]*height;
            x1=x0+hint[2]*width;
            y1=y0+hint[3]*height;
            if (!(x0>=0 && y0>=0 && x1<=width+1 && y1<=height+1 && x1-x0>=120 && y1-y0>=120))
                throw badGrid();
            side = (int)Math.min(x1-x0,y1-y0);
            int margin = side/5;
            project((int)x0-margin,(int)y0-margin,(int)x1+margin,(int)y1+margin);
        } else project(0,0,width,height);

        Fit fx=null, fy=null;
        float strength=0;
        for (int sign : new int[]{1,-1}) {
            Fit a = new Fit(vertical,sign,probe,side,x0,x1);
            if (!a.good()) continue;
            Fit b = new Fit(horizontal,sign,probe,side,y0,y1);
            if (!b.good() || Math.abs(a.step-b.step) > .047f*Math.min(a.step,b.step)) continue;
            if (a.score*b.score > strength) {
                strength = a.score*b.score;
                fx = a;
                fy = b;
            }
        }
        if (fx == null) throw badGrid();
        // A decorative frame one cell outside the board may be stronger than a true
        // outer line. A real interval has perpendicular lines crossing its midpoint.
        if (hint==null) {
            fx.start+=offset(fx,fy,true)*fx.step;
            fy.start+=offset(fy,fx,false)*fy.step;
        }
        // A 19x19 grid contains many convincing 15x15 subgrids.
        if (extra(fx,fy,true)+extra(fy,fx,false) >= 2)
            throw new IllegalArgumentException("检测到额外网格线，请使用完整的 15 路棋盘截图");
        if (!verified(fx,fy)) throw badGrid();
        return new float[]{fx.start,fy.start,fx.step,fy.step};
    }

    // Score the fifteen rows at a given column gap (or vice versa).
    // Sampling between intersections avoids move numbers and most stone rims.
    private int cross(Fit along,Fit across,boolean xAxis,int gap) {
        int index=Math.round(along.start+(gap+.5f)*along.step);
        if (index<0 || index>=(xAxis ? width : height)) return 0;
        int coverage=0;
        for (int i=0;i<15;i++) {
            int at=Math.round(across.start+i*across.step);
            int e=xAxis ? edge(index+at*width,width,across.sign) : edge(at+index*width,1,across.sign);
            coverage+=Math.min(36,e);
        }
        return coverage;
    }

    private int offset(Fit along,Fit across,boolean xAxis) {
        int shift=0;
        int n=xAxis?width:height;
        // Only the outermost gaps differ between adjacent hypotheses.
        for (int i=0;i<2;i++) {
            int before=cross(along,across,xAxis,shift-1);
            int after=cross(along,across,xAxis,shift+14);
            if (before>=110 && before>after && along.start+(shift-1)*along.step>=0 &&
                    cross(along,across,xAxis,shift+13)<before*.46f) shift--;
            else if (after>=110 && after>before && along.start+(shift+15)*along.step<n-1 &&
                    cross(along,across,xAxis,shift)<after*.46f) shift++;
            else break;
        }
        return shift;
    }

    private int extra(Fit along,Fit across,boolean xAxis) {
        int count=0;
        for(int dir:new int[]{-1,1}) for(int i=1;i<=2;i++) {
            int d=dir<0 ? -i : 14+i;
            int p=along.peak(along.start+d*along.step,along.range);
            if (along.at(p)<Math.max(along.limit*2,along.score/48)
                    || cross(along,across,xAxis,dir<0?d:d-1)<96) break;
            count++;
        }
        return count;
    }

    // Independently confirm that the two line families overlap, rather than e.g.
    // a row of buttons above an unrelated vertical list in the screenshot.
    private boolean verified(Fit fx,Fit fy) {
        int horizontalLines=0,verticalLines=0;
        for(int i=0;i<15;i++) {
            int x = Math.round(fx.start+i*fx.step), y = Math.round(fy.start+i*fy.step);
            int horizontalEnergy=0, verticalEnergy=0;
            for(int j=0;j<14;j++) {
                int a=Math.round(fx.start+(j+.5f)*fx.step);
                int b=Math.round(fy.start+(j+.5f)*fy.step);
                horizontalEnergy+=edge(a+y*width,width,fx.sign);
                verticalEnergy+=edge(x+b*width,1,fx.sign);
            }
            if ((i==0 || i==14) && (horizontalEnergy<105 || verticalEnergy<105))return false;
            if(horizontalEnergy>=110)horizontalLines++;
            if(verticalEnergy>=110)verticalLines++;
        }
        return horizontalLines>=14 && verticalLines>=14;
    }

    private int edge(int p,int step,int sign) {
        int hi=0;
        if (step==1 && (p%width<probe+1 || p%width>=width-probe-1)) return 0;
        for(int offset=-1;offset<=1;offset++){
            int index=p+offset*step;
            if(index-probe*step<0 || index+probe*step>=gray.length) continue;
            int l=gray[index]&255;
            int v=ridge((gray[index-probe*step]&255)-l,(gray[index+probe*step]&255)-l);
            hi=Math.max(hi,sign*v);
        }
        return hi;
    }

    private static IllegalArgumentException badGrid() {
        return new IllegalArgumentException("未能确认完整的 15 路网格，请框选外侧交叉点或手动摆子");
    }

    private static final class Fit {
        final int[] profile;
        final int sign,limit,range;
        float start,step,score;

        Fit(int[] profile,int sign,int probe,int side,float low,float high) {
            this.profile=profile;
            this.sign=sign;
            range=Math.max(1,probe/2);
            limit=Math.max(350,(int)(side*3.4f));
            int[] peaks=new int[profile.length];
            int count=0;
            for(int i=1;i<profile.length-1;i++) {
                int value=at(i);
                if(value<limit || value<at(i-1) || value<=at(i+1)) continue;
                if(count>0 && i-peaks[count-1]<Math.max(4,probe*2)) {
                    if(value>at(peaks[count-1])) peaks[count-1]=i;
                } else peaks[count++]=i;
            }
            if(count<12) return;
            // A complete screenshot must provide pretty regular peaks. Bound work
            // on unrelated or adversarial images with hundreds of stripes.
            if(count>84) {
                int[] sorted=new int[count];
                for(int i=0;i<count;i++) sorted[i]=at(peaks[i]);
                Arrays.sort(sorted);
                int cut=sorted[count-84], k=0;
                for(int i=0;i<count && k<84;i++) if(at(peaks[i])>=cut) peaks[k++]=peaks[i];
                count=k;
            }
            if(low>=0) {
                estimate(low,(high-low)/14,(high-low)/32);
            }
            // Vote from wide baselines including interior lines. Then fit all inliers.
            for (int i=0;i<count;i++) for(int j=i+8;j<count;j++) {
                int gap=peaks[j]-peaks[i];
                for(int n=14;n>=10;n--) {
                    float delta=gap/(float)n;
                    if(delta<9 || delta<side/42f || delta*14>profile.length)continue;
                    for(int k=0;k<=14-n;k++) {
                        float origin=peaks[i]-k*delta, end=origin+14*delta;
                        if(origin<0 || end>=profile.length)continue;
                        if(low>=0 && (Math.abs(low-origin)>.44f*delta || Math.abs(high-end)>.44f*delta))
                            continue;
                        estimate(origin,delta,range);
                    }
                }
            }
            if (score<=0) return;
            refine();
            refine();
            if (start<0 || start+14*step>=profile.length || step<8.95f ||
                    (low>=0 && (Math.abs(start-low)>.45f*step || Math.abs(start+14*step-high)>.45f*step)))
                score=0;
        }

        boolean good(){return score>0;}
        int at(int i){return i<0||i>=profile.length ? 0 : sign*profile[i];}

        int peak(float x,int near) {
            int point=Math.round(x),best=point;
            for(int j=1;j<=near;j++){
                if(at(point+j)>at(best))best=point+j;
                if(at(point-j)>at(best))best=point-j;
            }
            return best;
        }

        void estimate(float origin,float delta,float tolerance) {
            float quality=0;
            int found=0;
            for(int i=0;i<15;i++){
                float expected=origin+delta*i;
                int point=peak(expected,(int)tolerance), value=at(point);
                if(value>=limit) {
                    found++;
                    quality+=Math.min(value,delta*860)/(1+.06f*Math.abs(expected-point));
                } else if(i-found>=2) return;
            }
            if(found>=14 && quality>score) {
                start=origin;
                step=delta;
                score=quality;
            }
        }

        void refine() {
            double sx=0,sy=0,sxx=0,sxy=0,n=0;
            for(int i=0;i<15;i++) {
                int p=peak(start+i*step,Math.min(6,Math.max(range,(int)(step*.15f))));
                if(at(p)<limit) continue;
                double mass=0,center=0;
                for(int q=p-range;q<=p+range;q++){
                    double w=Math.max(0,at(q)-.08*at(p));
                    mass+=w; center+=q*w;
                }
                double y=center/mass;
                sx+=i; sy+=y; sxx+=i*i; sxy+=i*y; n++;
            }
            if(n<12){score=0;return;}
            step=(float)((n*sxy-sx*sy)/(n*sxx-sx*sx));
            start=(float)((sy-step*sx)/n);
        }
    }
}
