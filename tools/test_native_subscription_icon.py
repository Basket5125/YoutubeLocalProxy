#!/usr/bin/env python3
"""Exercise loading the patched client's subscription drawable without an Android SDK."""

from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/IconEndpoint.java").read_text()
start = source.index("    private static byte[] nativeSubscriptions(")
method = source[start:source.index("\n    }", start) + len("\n    }")]
manifest = ET.parse(root / "app/src/main/AndroidManifest.xml")
android_name = "{http://schemas.android.com/apk/res/android}name"
assert any(p.get(android_name) == "com.google.android.youtubelocal"
           for p in manifest.findall("./queries/package"))

java = """
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.util.Log;
import java.io.ByteArrayOutputStream;
class IconEndpoint {
    static byte[] drawSubscriptions() { return new byte[] { 0 }; }
""" + method + """
    public static void main(String[] args) {
        Context context = new Context();
        if (nativeSubscriptions(context)[0] != 1) throw new AssertionError("native drawable");
        Drawable drawable = context.manager.resources.drawable;
        if (!drawable.drawn || drawable.color != 0xff757575
                || drawable.left != 40 || drawable.right != 160)
            throw new AssertionError("drawable should be tinted and drawn");
        context.manager.resources.id = 0;
        if (nativeSubscriptions(context)[0] != 0) throw new AssertionError("missing drawable");
        context.manager.resources.id = 1;
        context.manager.resources.fail = true;
        if (nativeSubscriptions(context)[0] != 0) throw new AssertionError("unavailable drawable");
        context.manager.fail = true;
        if (nativeSubscriptions(context)[0] != 0) throw new AssertionError("missing client");
    }
}
"""

stubs = {
    "android/content/Context.java": """package android.content;
import android.content.pm.PackageManager;
public class Context {
    public PackageManager manager = new PackageManager();
    public PackageManager getPackageManager() { return manager; }
}
""",
    "android/content/pm/PackageManager.java": """package android.content.pm;
import android.content.res.Resources;
public class PackageManager {
    public static class NameNotFoundException extends Exception {}
    public Resources resources = new Resources();
    public boolean fail;
    public Resources getResourcesForApplication(String name) throws NameNotFoundException {
        if (!name.equals("com.google.android.youtubelocal")) throw new AssertionError(name);
        if (fail) throw new NameNotFoundException();
        return resources;
    }
}
""",
    "android/content/res/Resources.java": """package android.content.res;
import android.graphics.drawable.Drawable;
public class Resources {
    public static class NotFoundException extends RuntimeException {}
    public Drawable drawable = new Drawable();
    public int id = 1;
    public boolean fail;
    public int getIdentifier(String name, String type, String pkg) {
        if (!name.equals("ic_subscriptions") || !type.equals("drawable"))
            throw new AssertionError(name);
        return id;
    }
    public Drawable getDrawable(int id) {
        if (fail) throw new NotFoundException();
        return drawable;
    }
}
""",
    "android/graphics/Bitmap.java": """package android.graphics;
import java.io.OutputStream;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public enum CompressFormat { PNG }
    public static Bitmap createBitmap(int width, int height, Config config) {
        if (width != 200 || height != 200) throw new AssertionError();
        return new Bitmap();
    }
    public boolean compress(CompressFormat format, int quality, OutputStream output) {
        try { output.write(1); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        return true;
    }
    public void recycle() {}
}
""",
    "android/graphics/Canvas.java": """package android.graphics;
public class Canvas { public Canvas(Bitmap bitmap) {} }
""",
    "android/graphics/PorterDuff.java": """package android.graphics;
public class PorterDuff { public enum Mode { SRC_IN } }
""",
    "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
public class Drawable {
    public boolean drawn;
    public int color, left, right;
    public void setBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.right = right;
        if (top != 40 || bottom != 160) throw new AssertionError();
    }
    public void setColorFilter(int color, PorterDuff.Mode mode) {
        this.color = color;
        if (mode != PorterDuff.Mode.SRC_IN) throw new AssertionError();
    }
    public void draw(Canvas canvas) { drawn = true; }
}
""",
    "android/util/Log.java": """package android.util;
public class Log {
    public static int w(String tag, String message) { return 0; }
    public static int w(String tag, String message, Throwable error) { return 0; }
}
""",
}

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "IconEndpoint.java"
    test.write_text(java)
    files = [test]
    for name, contents in stubs.items():
        path = directory / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents)
        files.append(path)
    subprocess.run(["javac", "--release", "8", "-d", str(directory), *(str(p) for p in files)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "IconEndpoint"], check=True)
print("Native subscription icon checks passed")
