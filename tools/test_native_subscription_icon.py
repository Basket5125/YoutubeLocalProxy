#!/usr/bin/env python3
"""Render the signed-out subscription icon on a desktop JVM without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/IconEndpoint.java").read_text()
start = source.index("    private static byte[] drawNativeSubscriptions()")
method = source[start:source.index("\n    }", start) + len("\n    }")]

java = """
import android.graphics.*;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
class IconCheck {
""" + method + """
    static int pixel(BufferedImage image, int x, int y) {
        return image.getRGB(Math.round(x * 512f / 200), Math.round(y * 512f / 200));
    }
    public static void main(String[] args) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(drawNativeSubscriptions()));
        if (image == null || image.getWidth() != 512 || image.getHeight() != 512)
            throw new AssertionError("icon must be a 512x512 PNG");
        if (pixel(image, 100, 55) != 0xff757575 || pixel(image, 55, 110) != 0xff757575)
            throw new AssertionError("subscription bars and body");
        if (pixel(image, 100, 120) != 0xffffffff)
            throw new AssertionError("play triangle");
        if (pixel(image, 20, 20) != 0 || pixel(image, 65, 55) != 0)
            throw new AssertionError("transparent padding");
    }
}
"""

stubs = {
    "Bitmap.java": """package android.graphics;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import javax.imageio.ImageIO;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public enum CompressFormat { PNG }
    final BufferedImage image;
    Bitmap(int w, int h) { image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); }
    public static Bitmap createBitmap(int w, int h, Config config) { return new Bitmap(w, h); }
    public boolean compress(CompressFormat format, int quality, OutputStream output) {
        try { return ImageIO.write(image, "png", output); }
        catch (java.io.IOException e) { throw new RuntimeException(e); }
    }
    public void recycle() {}
}
""",
    "Canvas.java": """package android.graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
public class Canvas {
    final Graphics2D g;
    public Canvas(Bitmap bitmap) {
        g = bitmap.image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    }
    public void scale(float x, float y) { g.scale(x, y); }
    public void translate(float x, float y) { g.translate(x, y); }
    public void drawRect(float l, float t, float r, float b, Paint p) {
        g.setColor(p.color); g.fill(new Rectangle2D.Float(l, t, r - l, b - t));
    }
    public void drawRoundRect(RectF r, float x, float y, Paint p) {
        g.setColor(p.color);
        g.fill(new RoundRectangle2D.Float(r.l, r.t, r.r-r.l, r.b-r.t, x*2, y*2));
    }
    public void drawPath(Path path, Paint p) { g.setColor(p.color); g.fill(path.path); }
}
""",
    "Paint.java": """package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    java.awt.Color color;
    public Paint(int flags) {}
    public void setColor(int value) { color = new java.awt.Color(value, true); }
}
""",
    "Path.java": """package android.graphics;
public class Path {
    final java.awt.geom.Path2D.Float path = new java.awt.geom.Path2D.Float();
    public void moveTo(float x, float y) { path.moveTo(x, y); }
    public void lineTo(float x, float y) { path.lineTo(x, y); }
    public void close() { path.closePath(); }
}
""",
    "RectF.java": """package android.graphics;
public class RectF {
    final float l, t, r, b;
    public RectF(float l, float t, float r, float b) {
        this.l = l; this.t = t; this.r = r; this.b = b;
    }
}
""",
}

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "IconCheck.java"
    test.write_text(java)
    graphics = directory / "android/graphics"
    graphics.mkdir(parents=True)
    files = [test]
    for name, contents in stubs.items():
        path = graphics / name
        path.write_text(contents)
        files.append(path)
    subprocess.run(["javac", "--release", "8", "-d", str(directory), *(str(p) for p in files)],
                   check=True)
    subprocess.run(["java", "-Djava.awt.headless=true", "-cp", str(directory), "IconCheck"],
                   check=True)
print("High-resolution subscription icon checks passed")
