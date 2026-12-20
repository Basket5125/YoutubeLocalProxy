#!/usr/bin/env python3
"""Compile and exercise the Create setting without Gradle or an Android SDK."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/SettingsActivity.java").read_text()
listeners = source[source.index("    private static final class TokenWatcher"):
                   source.index("    /**\n     * The listeners")]
categories = source[source.index("    private void categories("):
                    source.index("    /** One category")]

java = """
import android.widget.*;
import java.util.*;
class SettingsActivity {
    static final String PLAYBACK = "", WATCH = "", DATA = "", STORAGE = "";
    static class InstanceWatcher { void update() {} }
    static class Config {
        Map<String, Boolean> values = new HashMap<>();
        Map<String, Boolean> saved = new HashMap<>();
        boolean fail;
        void setBool(String key, boolean value) { values.put(key, value); }
        boolean getBool(String key, boolean fallback) { return values.getOrDefault(key, fallback); }
        void save() throws java.io.IOException {
            if (fail) throw new java.io.IOException();
            saved = new HashMap<>(values);
        }
    }
    Config config = new Config();
    int dp(int value) { return value; }
    TextView hint(String text) { return new TextView(); }
    void row(LinearLayout screen, String id, String label, int icon, String description) {}
""" + listeners + categories + """
    public static void main(String[] args) {
        SettingsActivity activity = new SettingsActivity();
        LinearLayout screen = new LinearLayout();
        activity.categories(screen);
        CheckBox checkbox = (CheckBox) screen.last;
        CheckBox home = (CheckBox) screen.views.get(1);
        if (!home.text.equals("Enable YouTube Premium (Adds the Music app and Originals button in homepage and more)"))
            throw new AssertionError("Premium preference label");
        CheckBox account = (CheckBox) screen.views.get(2);
        if (account.checked) throw new AssertionError("new account menu disabled by default");
        account.setChecked(true);
        if (!activity.config.getBool("new_account_menu", false)
                || !activity.config.saved.get("new_account_menu"))
            throw new AssertionError("account menu preference not saved");
        activity.config.fail = true;
        account.setChecked(false);
        if (!account.checked || !activity.config.getBool("new_account_menu", false))
            throw new AssertionError("failed account menu save must restore preference");
        activity.config.fail = false;
        if (!home.checked) throw new AssertionError("home shortcuts enabled by default");
        home.setChecked(false);
        if (activity.config.getBool("home_music_originals", true)
                || activity.config.saved.get("home_music_originals"))
            throw new AssertionError("disabled home shortcut setting was not saved");
        activity.config.fail = true;
        home.setChecked(true);
        if (home.checked || activity.config.getBool("home_music_originals", true))
            throw new AssertionError("failed home setting save must restore previous setting");
        activity.config.fail = false;
        if (checkbox.checked) throw new AssertionError("disabled by default");
        checkbox.setChecked(true);
        if (!activity.config.getBool("second_create_menu", false)
                || !activity.config.saved.get("second_create_menu"))
            throw new AssertionError("enabled setting was not saved");
        activity.config.fail = true;
        checkbox.setChecked(false);
        if (!checkbox.checked || !activity.config.getBool("second_create_menu", false)
                || !activity.config.saved.get("second_create_menu"))
            throw new AssertionError("failed save must restore previous setting");
        activity.config.fail = false;
        screen.views.clear();
        activity.categories(screen);
        if (!((CheckBox) screen.last).checked || ((CheckBox) screen.views.get(1)).checked
                || !((CheckBox) screen.views.get(2)).checked)
            throw new AssertionError("saved setting was not restored");
    }
}
"""

stubs = {
    "android/R.java": """package android;
public class R { public static class drawable {
    public static int ic_media_play, ic_menu_agenda, ic_menu_upload, ic_menu_delete;
} }
""",
    "android/widget/CompoundButton.java": """package android.widget;
public class CompoundButton {
    public interface OnCheckedChangeListener {
        void onCheckedChanged(CompoundButton button, boolean checked);
    }
    public boolean checked;
    OnCheckedChangeListener listener;
    public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
        this.listener = listener;
    }
    public void setChecked(boolean value) {
        checked = value;
        if (listener != null) listener.onCheckedChanged(this, value);
    }
}
""",
    "android/widget/CheckBox.java": """package android.widget;
public class CheckBox extends CompoundButton {
    public CheckBox(Object context) {}
    public String text;
    public void setText(String text) { this.text = text; }
}
""",
    "android/widget/LinearLayout.java": """package android.widget;
public class LinearLayout {
    public Object last;
    public java.util.List<Object> views = new java.util.ArrayList<Object>();
    public void addView(Object view) { last = view; views.add(view); }
}
""",
    "android/widget/TextView.java": """package android.widget;
public class TextView { public void setPadding(int a, int b, int c, int d) {} }
""",
    "android/widget/Toast.java": """package android.widget;
public class Toast {
    public static final int LENGTH_LONG = 1;
    public static Toast makeText(Object context, String text, int duration) { return new Toast(); }
    public void show() {}
}
""",
}

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "SettingsActivity.java"
    test.write_text(java)
    files = [test]
    for name, contents in stubs.items():
        path = directory / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents)
        files.append(path)
    subprocess.run(["javac", "--release", "8", "-d", str(directory), *(str(p) for p in files)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "SettingsActivity"], check=True)
print("Create menu settings checks passed")
