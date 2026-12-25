// From client/ after desktopLibs: java -cp 'build/runtime/*' tools/Launcher.java
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import org.jetbrains.skia.*;

class Launcher {
    static void star(Graphics2D g, int x, int y, int radius) {
        Path2D p = new Path2D.Double();
        for (int i=0;i<8;i++) {
            double a = i*Math.PI/4, r = (i%2==0 ? 1 : .34)*radius;
            double px = x+.8*r*Math.cos(a), py = y+r*Math.sin(a);
            if(i==0) p.moveTo(px,py); else p.lineTo(px,py);
        }
        p.closePath();
        g.setColor(new java.awt.Color(0xffedab)); g.fill(p);
    }
    public static void main(String[] args) throws Exception {
        byte[] bytes = Files.readAllBytes(Paths.get("src/pet/idle.webp"));
        var data = Data.Companion.makeFromBytes(bytes,0,bytes.length);
        var codec = Codec.Companion.makeFromData(data);
        var bitmap = codec.readPixels();
        var png = org.jetbrains.skia.Image.Companion.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG,100);
        var pet = ImageIO.read(new ByteArrayInputStream(png.getBytes()));
        for (boolean android : new boolean[]{true,false}) {
            int side = android ? 432 : 512;
            var canvas = new BufferedImage(side,side,BufferedImage.TYPE_INT_ARGB);
            var g = canvas.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if(android) { g.translate(216,216); g.scale(.59,.59); g.translate(-256,-256); }
            else {
                g.setPaint(new GradientPaint(0,0,new java.awt.Color(0x8772ec),140,490,new java.awt.Color(0x493594)));
                g.fillRoundRect(4,4,504,504,145,145);
            }
            star(g,99,124,32); star(g,392,86,19);
            g.setColor(new java.awt.Color(0x50302664,true)); g.fillOval(114,410,284,32);
            g.drawImage(pet,-92,-116,696,588,null);
            g.dispose();
            ImageIO.write(canvas,"png",new File(android ?
                "src/androidMain/res/drawable-nodpi/zaglotus_foreground.png" : "src/desktopMain/resources/zaglotus.png"));
        }
    }
}
