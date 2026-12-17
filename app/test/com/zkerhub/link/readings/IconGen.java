package com.zkerhub.link.readings;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Makes the launcher icon: the Zker Hub Z drawn from the two paths of Zker Hub's ic_launcher_foreground.xml, mapped from
 * the 72 units a launcher shows (18-90 of 108) onto the whole square, on the brand colour sampled from
 * app/branding/zker-hub-icon-1024.png, with a small "link" badge in the bottom-right corner, so the two apps look
 * related but distinct. Writes res/mipmap-*dpi/ic_launcher.png. Run from app/ after a build:
 * java -cp "build\test-classes" com.zkerhub.link.readings.IconGen branding\zker-hub-icon-1024.png res
 */
public final class IconGen {
    /**
     * One large icon in mipmap-nodpi, never scaled up: the head unit is hdpi (240 dpi) and would otherwise get the
     * 72 px icon, which App Lab enlarges and blurs. A launcher only ever shrinks this one.
     */
    static final int SIZE = 512;

    public static void main(String[] args) throws IOException {
        BufferedImage source = ImageIO.read(new File(args[0]));
        BufferedImage big = badge(source);
        new File(args[1]).mkdirs();
        ImageIO.write(big, "png", new File(args[1], "../branding/zker-hub-link-icon-1024.png"));
        File dir = new File(args[1], "mipmap-nodpi");
        dir.mkdirs();
        ImageIO.write(scale(big, SIZE), "png", new File(dir, "ic_launcher.png"));
        System.out.println("wrote " + SIZE + " px icon to " + dir);
    }

    /** The source at 1024 px with the link badge drawn over its bottom-right corner. */
    static BufferedImage badge(BufferedImage source) {
        int n = 1024;
        BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        Color brand = new Color(source.getRGB(source.getWidth() / 20, source.getHeight() / 20), true);
        g.setColor(brand);
        g.fillRect(0, 0, n, n);
        g.setColor(new Color(0xBDE5F1));
        g.fill(zPath(n, 30.96, 35.28, 77.04, 35.28, 62.86, 46.80, 30.96, 46.80));
        g.setColor(Color.WHITE);
        g.fill(zPath(n, 45.14, 61.20, 77.04, 61.20, 77.04, 72.72, 30.96, 72.72));

        // Badge: a white disc with a ring of the background colour, so it reads as a separate mark
        double cx = 890;
        double cy = 890;
        double r = 86;
        double ring = 16;
        g.setColor(brand);
        g.fill(new Ellipse2D.Double(cx - r - ring, cy - r - ring, 2 * (r + ring), 2 * (r + ring)));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));

        // Link: two interlocked rounded links at 45 degrees, in the brand colour
        AffineTransform keep = g.getTransform();
        g.translate(cx, cy);
        g.rotate(Math.toRadians(-45));
        g.scale(r / 150, r / 150);
        g.setColor(brand);
        g.setStroke(new BasicStroke(24, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double w = 150;
        double h = 88;
        double gap = 58;
        g.draw(new RoundRectangle2D.Double(-gap - w / 2, -h / 2, w, h, h, h));
        g.draw(new RoundRectangle2D.Double(gap - w / 2, -h / 2, w, h, h, h));
        g.setTransform(keep);
        g.dispose();
        return out;
    }

    /** A four-point polygon from Zker Hub's 108-unit viewport, mapped from the visible units 18-90 onto n px. */
    private static Path2D zPath(int n, double... p) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < p.length; i += 2) {
            double x = (p[i] - 18) / 72 * n;
            double y = (p[i + 1] - 18) / 72 * n;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.closePath();
        return path;
    }

    /** Downscales in halving steps for a clean small icon. */
    static BufferedImage scale(BufferedImage src, int size) {
        BufferedImage cur = src;
        int s = src.getWidth();
        while (s / 2 >= size) {
            s /= 2;
            cur = draw(cur, s);
        }
        return s == size ? cur : draw(cur, size);
    }

    private static BufferedImage draw(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    private IconGen() {
    }
}
