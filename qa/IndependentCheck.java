package com.gomoku;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Independent screenshot fixtures. Different layout, palette, raster scale, fonts,
 * disk shading and position distributions from ScreenshotCheck. No training data.
 */
public final class IndependentCheck {
    private static final boolean STRESS = Boolean.getBoolean("stress");
    private static final int[] difficult = {0x986c2c,0xffdfac,0xcfcece,0xffffff,0x333640,0x714e21};
    private static final int[] palette = {0xd4a567,0xecd69b,0xcccece,0xf7f7f7,0x555860,0x8b643e};
    private static final int[] hints = {0x227afc,0xd2e4ff,0xffc045,0x68c59d};
    private final Random random;
    private final int[] truth = new int[225];
    private final int theme, step, count;
    private final boolean numbered, compressed, suggested;
    private final double radius;

    IndependentCheck(int seed,int iteration) {
        random = new Random(419431L*iteration+seed);
        theme = iteration%palette.length;
        step = STRESS ? 17+random.nextInt(18) : 19+random.nextInt(32);
        count = STRESS ? 20+random.nextInt(122) : random.nextInt(105);
        radius = STRESS ? .34 + .15*random.nextDouble() : .39 + .081*random.nextDouble();
        numbered=random.nextBoolean();
        compressed=random.nextBoolean();
        suggested=random.nextBoolean();
    }

    BoardScan create(){
        int d=step*2, w=(18+random.nextInt(3))*d, h=(19+random.nextInt(9))*d;
        BufferedImage high=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=high.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0xf0f2f4));
        g.fillRect(0,0,w,h);
        int x0=d+d/2+random.nextInt(d), y0=(h-14*d)/2+random.nextInt(d)-d/2;
        g.setColor(new Color(0x323242));
        g.setFont(new Font("Serif",Font.BOLD,d/2));
        g.drawString("Study    01     02    03    04    05",d,d*3/4);
        Color bg=new Color((STRESS?difficult:palette)[theme]);
        g.setColor(bg);
        g.fillRoundRect(x0-d,y0-d,16*d,16*d,d/3,d/3);
        for (int i=x0-d+4;i<x0+15*d-4;i+=2) {
            int c=random.nextBoolean()?0:255;
            g.setColor(new Color(c,c,c,random.nextInt(13)));
            g.drawLine(i,y0-d+10,i,y0+15*d-10);
        }
        g.setColor(new Color(theme==4?0xcac9bc:theme==5?0x251a10:0x645336));
        g.setStroke(new BasicStroke((float)(1.65+.018*d)));
        for (int i=0;i<15;i++) {
            g.drawLine(x0,y0+i*d,x0+14*d,y0+i*d);
            g.drawLine(x0+i*d,y0,x0+i*d,y0+14*d);
        }
        int star=d/11;
        for(int p:new int[]{48,56,112,168,176})
            g.fillOval(x0+p%15*d-star,y0+p/15*d-star,star*2,star*2);
        ArrayList<Integer> order=new ArrayList<>();
        for(int p=0;p<225;p++) order.add(p);
        Collections.shuffle(order,random);
        int r=(int)Math.round(d*radius);
        for(int n=0;n<count+(suggested?4:0);n++){
            int p=order.get(n), x=x0+p%15*d, y=y0+p/15*d;
            if(n>=count) {
                g.setColor(new Color(hints[n-count]));
                g.fillOval(x-r,y-r,2*r,2*r);
                g.setColor(n==count ? Color.WHITE : new Color(0x163562));
                g.setFont(new Font("SansSerif",Font.PLAIN,(int)(.31*d)));
                g.drawString("42",x-d/5,y+d/10);
                continue;
            }
            boolean black=(n%2==0);
            truth[p]=black?1:2;
            g.setColor(new Color(0,0,0,42));
            g.fillOval(x-r+d/19,y-r+d/16,r*2,r*2);
            g.setColor(black ? new Color(0x0b0d0c) : new Color(0x60646b));
            g.fillOval(x-r,y-r,r*2,r*2);
            Color light=black ? new Color(0x414146) : Color.WHITE;
            Color shade=black ? new Color(0x030303) : new Color(0xe0e0df);
            g.setPaint(new GradientPaint(x-r,y-r,light,x+r,y+r,shade));
            double border=black ? 1 : Math.max(1.5,d*.032);
            g.fill(new Ellipse2D.Double(x-r+border,y-r+border,(r-border)*2,(r-border)*2));
            if(numbered) {
                String s=Integer.toString(n+1);
                g.setColor(black ? Color.WHITE : new Color(0x1d2030));
                g.setFont(new Font("Serif",Font.BOLD,(int)(d*(n>=99?.34:.46))));
                g.drawString(s,x-g.getFontMetrics().stringWidth(s)/2,y+d/7);
            }
            if(n==count-1) {
                g.setColor(new Color(0xe6373d));
                if(!numbered)g.fillOval(x-star,y-star,star*2,star*2);
                else {
                    g.setStroke(new BasicStroke((float)(.033*d)));
                    g.drawOval(x-r+2,y-r+2,2*r-4,2*r-4);
                }
            }
        }
        g.dispose();
        double scale=random.nextDouble()*.25+.39;
        w=(int)(w*scale);h=(int)(h*scale);
        BufferedImage source=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D output=source.createGraphics();
        output.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        output.drawImage(high,0,0,w,h,null);
        output.dispose();
        if(compressed) {
            try {
                ByteArrayOutputStream mem=new ByteArrayOutputStream();
                ImageIO.write(source,"jpeg",mem);
                source=ImageIO.read(new ByteArrayInputStream(mem.toByteArray()));
            } catch(java.io.IOException e){throw new IllegalStateException(e);}
        }
        return new BoardScan(w,h,source.getRGB(0,0,w,h,null,0,w));
    }

    public static void main(String[] args) {
        int n=Integer.parseInt(args[0]), seed=Integer.parseInt(args[1]);
        int exact=0,accepted=0,wrong=0,undetected=0,missed=0,opposite=0,extra=0,checks=0,markers=0,stones=0;
        for(int i=0;i<n;i++) {
            IndependentCheck test=new IndependentCheck(seed,i);
            BoardScan source=test.create();
            String info=i+" t"+test.theme+" size"+test.step+" stones"+test.count+
                    " num="+test.numbered+" jpeg="+test.compressed+" hints="+test.suggested;
            try {
                BoardScan.Result result=source.detect(null);
                int[] output=new int[225];
                for(int[] stone:result.stones)output[stone[1]*15+stone[0]]=stone[2];
                boolean ok=true,silent=false;
                int errors=0;
                for(int p=0;p<225;p++) {
                    if(output[p]==test.truth[p])continue;
                    if(output[p]==0)missed++;
                    else if(test.truth[p]==0)extra++;
                    else opposite++;
                    ok=false;
                    errors++;
                    if(!result.check.contains(p)){silent=true;wrong++;}
                }
                if(ok) exact++;
                if(silent)undetected++;
                if(!ok)System.out.println(info+" mismatch="+errors+" asked="+result.check.size()+" unflagged="+silent);
                if(!result.check.isEmpty())checks++;
                markers+=result.check.size();
                stones+=test.count;
                accepted++;
            } catch(IllegalArgumentException e) {
                System.out.println(info+" rejected");
            }
        }
        System.out.println("n="+n+" seed="+seed+" exact="+exact+" accepted="+accepted+" rejected="+(n-accepted)+
                " stones="+stones+" askedBoards="+checks+" askedPoints="+markers+" missed="+missed+
                " extra="+extra+" wrongColor="+opposite+" unflaggedBoards="+undetected+" unflaggedPoints="+wrong);
    }
}
