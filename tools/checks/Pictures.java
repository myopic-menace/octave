import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** Six made-up album covers for the tests: java Pictures.java folder */
class Pictures {
    public static void main(String[] a) throws Exception {
        String[] names = {"ferry", "lant", "orch", "slow", "salt", "atlas"};
        int[][] colors = {{0x283B8C, 0xD9633A}, {0x1E5E63, 0xB0336E}, {0x7A1F52, 0xF2C14E}, {0x241A4D, 0x8F86E0}, {0x123C3A, 0x5FC49A}, {0x4A2A1A, 0xE8A87C}};
        new File(a[0]).mkdirs();
        for (int i = 0; i < names.length; i++) {
            BufferedImage b = new BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.setPaint(new GradientPaint(0, 0, new Color(colors[i][0]), 0, 600, new Color(colors[i][1]))); g.fillRect(0, 0, 600, 600);
            g.setColor(new Color(colors[i][0])); g.fillOval(180, 180, 240, 240); g.dispose();
            javax.imageio.ImageIO.write(b, "png", new File(a[0], "cover-" + names[i] + ".png"));
        }
    }
}
