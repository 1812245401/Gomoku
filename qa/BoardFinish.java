import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Generate both opaque finishes off device. Run from the root with java qa/BoardFinish.java. */
public final class BoardFinish {
    private static final int W = 768, H = 384;
    private static final Path RES = Path.of("app/src/main/res");

    public static void main(String[] args) throws Exception {
        for (String theme : new String[]{"","-night"}) {
            Path xml = RES.resolve("values" + theme).resolve("colors.xml");
            NodeList colors = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(xml.toFile()).getElementsByTagName("color");
            BufferedImage wood = create(color(colors,"woodLight"),theme.isEmpty() ? 0xE7BD82 : 0xB68F67);
            Path dir = RES.resolve("drawable"+theme+"-nodpi");
            Files.createDirectories(dir);
            ImageIO.write(wood,"png",dir.resolve("wood.png").toFile());
        }
    }

    private static int color(NodeList colors,String name) {
        for (int i=0;i<colors.getLength();i++) {
            Element item=(Element)colors.item(i);
            if (item.getAttribute("name").equals(name)) return Integer.decode(item.getTextContent().trim());
        }
        throw new IllegalArgumentException("Missing palette color " + name);
    }

    private static BufferedImage create(int light,int dark) {
        // Vary the width of fine parallel fibers over longer, irregular growth bands.
        java.util.Random rng = new java.util.Random(1547);
        int[] grain = new int[W+96];
        float[] bend = new float[W];
        float band = 0;
        for(int i=0;i<grain.length;i++) {
            band = band*.89f + (rng.nextFloat()-.5f)*2.8f;
            grain[i] = Math.round(band + (rng.nextFloat()-.5f)*6 - (rng.nextInt(21)==0 ? 6 : 0));
            if (i<W) bend[i]=(float)(Math.sin(i*.018)*2.8 + Math.sin(i*.039)*1.2);
        }
        int[] colors=new int[W*H];
        int seed=19;
        for(int y=0;y<H;y++) {
            float phase = 36 + (float)(4*Math.sin(y*.012)+1.3*Math.sin(y*.027)) + y*.019f;
            float wave = (float)Math.sin(y*.014);
            for(int x=0;x<W;x++) {
                float u=x+phase+bend[x]*wave;
                int index=(int)u;
                seed=1664525*seed+1013904223;
                int texture = grain[index] + Math.round((grain[index+1]-grain[index])*(u-index)) + (seed>>>30)-1;
                int shade = 42*x/W+58*y/H;
                int r=channel(light,dark,16,shade,texture);
                int g=channel(light,dark,8,shade,texture);
                int b=channel(light,dark,0,shade,texture);
                colors[y*W+x]=0xff000000 | r<<16 | g<<8 | b;
            }
        }
        BufferedImage image = new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,W,H,colors,0,W);
        return image;
    }

    private static int channel(int a,int b,int shift,int shade,int texture) {
        int value = (((a>>shift)&255)*(100-shade) + ((b>>shift)&255)*shade)/100;
        return Math.min(255,Math.max(0,value+texture));
    }
}
