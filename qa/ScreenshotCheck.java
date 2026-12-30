package com.gomoku;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.geom.*;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Desktop-only image fixtures with independent rendering and ground-truth intersections. */
public final class ScreenshotCheck {
    static final int[] colors = {0xe5b77b,0xf9d8a8,0xc29055,0xd7d6cf,0xf9fafb,0x686975};
    static final String[] names = {"honey","cream","ochre","grey","paper","slate"};
    static final int[] overlay = {0x3161fc,0x94c0ff,0x5acf89,0xf88552,0xff3c30,0xffdf63};
    static final int[] sizes = {17,23,31,45,60};
    static final class Case {
        int[] truth = new int[225];
        float[] rect;
        BufferedImage image;
        Case(int n,int style,int step,int amount,int flags,Random r) throws Exception {
            double cell = step + r.nextDouble()-.5;
            double radius = cell*(.365+r.nextDouble()*.11);
            double span = (n-1)*cell;
            double left = cell*(1.2+r.nextDouble()*.95);
            double top = cell*(1.1+r.nextDouble()*5);
            int width = (int)(left*2+span), height=(int)(top+span+cell*(2+r.nextDouble()*7));
            image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
            rect = new float[]{(float)left/width,(float)top/height,(float)span/width,(float)span/height};
            Graphics2D g=image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0xeeeef3));
            g.fillRect(0,0,width,height);
            g.setColor(new Color(0x145fe0));
            g.fillRoundRect(step,height-step,width-2*step,step,step/2,step/2);
            g.setColor(Color.BLACK);
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,step/2));
            g.drawString("Black    White       21 / 38",step,step/2);
            Color board = new Color(colors[style]);
            g.setPaint(new GradientPaint(0,0,board,width,height,new Color(colors[style]-0x080805)));
            g.fill(new Rectangle2D.Double(left-cell,top-cell,span+2*cell,span+2*cell));
            g.setColor(new Color(style == 5 ? 0xdedee3 : 0x604227));
            g.setStroke(new BasicStroke((float)Math.max(.72,cell*(.022+r.nextDouble()*.023))));
            for (int i=0;i<n;i++) {
                double x=left+cell*i, y=top+cell*i;
                g.draw(new Line2D.Double(left,y,left+span,y));
                g.draw(new Line2D.Double(x,top,x,top+span));
            }
            for(int i : new int[]{3,11}) for(int j : new int[]{3,11})
                circle(g,left+i*cell,top+j*cell,cell*.087);
            circle(g,left+7*cell,top+7*cell,cell*.087);
            ArrayList<Integer> points = new ArrayList<>();
            for(int i=0;i<225;i++) points.add(i);
            Collections.shuffle(points,r);
            if(n==15) for (int k=0;k<amount+((flags&2)>0?6:0);k++) {
                int p=points.get(k), color=k%2+1;
                double x=left+cell*(p%15), y=top+cell*(p/15);
                if(k>=amount) {
                    g.setColor(new Color(overlay[k-amount]));
                    circle(g,x,y,cell*.435);
                    g.setColor(Color.WHITE);
                    g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,(int)(cell*.28)));
                    g.drawString("75.1",(float)(x-cell*.32),(float)(y+cell*.09));
                    continue;
                }
                truth[p]=color;
                g.setColor(new Color(0,0,0,45));
                circle(g,x+cell*.03,y+cell*.065,radius);
                g.setColor(new Color(0x414248));
                circle(g,x,y,radius);
                if ((flags&4)>0) g.setPaint(new RadialGradientPaint((float)(x-radius*.3),(float)(y-radius*.36),
                        (float)(radius*1.4),new float[]{0f,1f},color==1 ?
                        new Color[]{new Color(0x545463),new Color(0x090912)} :
                        new Color[]{Color.WHITE,new Color(0xc9cad2)}));
                else g.setColor(color==1?new Color(0x15151a):Color.WHITE);
                circle(g,x,y,radius-Math.max(.72,cell*.019));
                if((flags&1)>0) {
                    g.setColor(color==1 ? Color.WHITE : Color.BLACK);
                    String text = Integer.toString(k+1);
                    g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,(int)Math.round(cell*(k>=99 ? .32 : .42))));
                    FontMetrics fm=g.getFontMetrics();
                    g.drawString(text,(float)(x-fm.stringWidth(text)*.5),(float)(y+(fm.getAscent()-fm.getDescent())*.5));
                }
                if(k==amount-1) {
                    g.setColor(new Color(0xff3333));
                    if((flags&1)>0) {
                        double d = radius*.89;
                        g.setStroke(new BasicStroke((float)Math.max(1,cell*.045)));
                        g.draw(new Ellipse2D.Double(x-d,y-d,2*d,2*d));
                    } else circle(g,x,y,cell*.12);
                }
            }
            g.dispose();
            if ((flags&8)>0) {
                ByteArrayOutputStream b=new ByteArrayOutputStream();
                ImageIO.write(image,"jpg",b);
                image=ImageIO.read(new ByteArrayInputStream(b.toByteArray()));
            }
        }
    }
    private static void circle(Graphics2D g,double x,double y,double r) {
        g.fill(new Ellipse2D.Double(x-r,y-r,2*r,2*r));
    }
    private static BoardScan read(BufferedImage b) {
        int w=b.getWidth(), h=b.getHeight();
        return new BoardScan(w,h,b.getRGB(0,0,w,h,null,0,w));
    }

    static final class Stats {
        int n, exact, rejected, flagged, fp, missed, wrong, silent, ambiguous;
        void record(BoardScan scan, float[] box, int[] truth, String label) {
            n++;
            try {
                BoardScan.Result result=scan.detect(box);
                int[] stones=new int[225];
                for(int[] m:result.stones) stones[m[0]+15*m[1]]=m[2];
                int count=0;
                StringBuilder issues=new StringBuilder();
                for(int p=0;p<225;p++) if(stones[p]!=truth[p]) {
                    if(truth[p]==0) fp++;
                    else if(stones[p]==0) missed++;
                    else wrong++;
                    count++;
                    issues.append(" ").append((char)('A'+p%15)).append(15-p/15).append('/').append(truth[p]).append("->").append(stones[p]);
                }
                if(count==0) exact++;
                if(result.check.size()>0) flagged++;
                if(count>0&&result.check.size()==0) silent++;
                ambiguous+=result.check.size();
                if(Boolean.getBoolean("verbose") && (count!=0 || result.check.size()>0))
                    System.out.println(label+" errors "+count+" flags "+result.check.size()+" "+Arrays.toString(result.box)+issues);
            } catch(IllegalArgumentException e) {
                rejected++;
                if(Boolean.getBoolean("verbose"))System.out.println(label+" rejected "+e.getMessage());
            }
        }
        public String toString() {
            return "n="+n+" exact="+exact+" rejected="+rejected+" flagged="+flagged+" uncertainPoints="+ambiguous+" fp="+fp+" miss="+missed+" wrong="+wrong+" unflaggedWrongBoards="+silent;
        }
    }

    static void samples(String[] args) throws Exception {
        for(int i=2;i<args.length;i++) {
            File file=new File(args[i]);
            BufferedImage image=ImageIO.read(file);
            int w=image.getWidth(),h=image.getHeight();
            double k=Math.min(1,1600.0/Math.max(w,h));
            BufferedImage scaled=new BufferedImage((int)(w*k),(int)(h*k),BufferedImage.TYPE_INT_RGB);
            Graphics2D g=scaled.createGraphics();
            // A transparent diagram has black strokes over clear pixels.
            g.setColor(Color.WHITE);
            g.fillRect(0,0,scaled.getWidth(),scaled.getHeight());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image,0,0,scaled.getWidth(),scaled.getHeight(),null);
            g.dispose();
            try {
                BoardScan.Result result=read(scaled).detect(null);
                StringBuilder text = new StringBuilder(file.getName());
                text.append(" ").append(Arrays.toString(result.box)).append(" flags ").append(result.check.size()).append(" stones ").append(result.stones.size());
                for(int[] move:result.stones) text.append(" ").append(move[2]==1?"B":"W").append((char)(65+move[0])).append(15-move[1]);
                System.out.println(text);
            } catch(IllegalArgumentException e){System.out.println(file.getName()+" rejected "+e.getMessage());}
        }
    }
    public static void main(String[] args) throws Exception {
        int rounds=args.length==0 ? 1 : Integer.parseInt(args[0]);
        Random rng=new Random(args.length<2 ? 4429 : Integer.parseInt(args[1]));
        samples(args);
        if(rounds==0) return;
        int[] density={0,6,34,81,132};
        Stats total=new Stats(), manual=new Stats(), off=new Stats(), bad=new Stats(), shifted=new Stats();
        for(int style=0;style<colors.length;style++){
            Stats stat=new Stats();
            for(int cycle=0;cycle<rounds;cycle++) for(int i=0;i<sizes.length;i++) for(int j=0;j<density.length;j++) {
                int flags=(j+5*i+cycle*3)%16;
                Case c=new Case(15,style,sizes[i],density[j],flags,rng);
                BoardScan scan=read(c.image);
                String id=names[style]+"-"+i+"-"+j+"-"+flags;
                stat.record(scan,null,c.truth,id);
                total.record(scan,null,c.truth,id);
                if(j==2 || j==4){
                    manual.record(scan,c.rect,c.truth,"box-"+id);
                    float[] offset=c.rect.clone();
                    offset[0]+=offset[2]*.16f/14;
                    offset[1]-=offset[3]*.21f/14;
                    off.record(scan,offset,c.truth,"off-"+id);
                    offset[0]+=offset[2]*.75f/14;
                    offset[1]+=offset[3]*.70f/14;
                    shifted.record(scan,offset,c.truth,"largeOffset-"+id);
                }
            }
            System.out.println(names[style]+" "+stat);
        }
        for(int n:new int[]{9,13,17,19})for(int style=0;style<6;style++)for(int size:new int[]{21,45}){
            Case c=new Case(n,style,size,0,0,rng);
            bad.record(read(c.image),null,c.truth,n+"x"+n+"-"+style+"-"+size);
        }
        System.out.println("Automatic "+total);
        System.out.println("ExactBox "+manual);
        System.out.println("OffsetBox "+off);
        System.out.println("LargeOffset "+shifted);
        System.out.println("Non15 "+bad);
    }
}
