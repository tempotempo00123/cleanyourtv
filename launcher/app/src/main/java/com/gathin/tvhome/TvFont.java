package com.gathin.tvhome;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.TextView;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Private-build font: loads SF Pro Text / Display Medium from the launcher's files folder on the TV (pushed over
 * adb, never part of the repo or the APK). The files must sit in a folder the launcher created itself: Android
 * hides files that the adb shell put into an app's data folder unless the folder is the app's own, so fonts/
 * is created here at start-up. With no files found, nothing changes and the bundled font stays. TextViews
 * inflated from XML get the font through a layout factory, every text on screen again through a throttled pass
 * over the view tree, and views built in code through {@link UiFont}. Each step is noted in fonts/status.txt,
 * because some TV firmware hides an app's info logs.
 */
final class TvFont {
    private TvFont() {}

    private static final String TAG = "TvFont";
    private static final String TEXT = "SF-Pro-Text-Medium.otf", DISPLAY = "SF-Pro-Display-Medium.otf";
    private static Typeface text, display;
    private static boolean installed;
    private static File status;
    private static int passes;

    static Typeface text() { return text; }

    private static synchronized void note(String line) {
        Log.e(TAG, line);
        if (status == null) return;
        try (FileWriter w = new FileWriter(status, true)) {
            w.write(line + "\n");
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private static File find(File base, String name) {
        File[] where = {new File(base, "fonts"), new File(base, "wallpapers"), base};
        for (File dir : where) {
            File f = new File(dir, name);
            if (f.isFile() && f.length() > 0) return f;
        }
        return null;
    }

    static synchronized void install(Context context) {
        if (installed || context == null) return;
        installed = true;
        try {
            File base = Config.dir(context);
            if (base == null) {
                Log.e(TAG, "no files dir");
                return;
            }
            File dir = new File(base, "fonts");
            dir.mkdirs();
            if (dir.isDirectory()) {
                status = new File(dir, "status.txt");
                status.delete();
            }
            note("install: files dir " + base);
            File t = find(base, TEXT), d = find(base, DISPLAY);
            note("text file " + t + ", display file " + d);
            text = open(t);
            display = open(d);
            note("loaded text=" + (text != null) + " display=" + (display != null));
            if (text == null) text = display;
            if (display == null) display = text;
            if (text == null) return;
            Context app = context.getApplicationContext();
            note("application context: " + app);
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(new Callbacks());
                note("callbacks registered");
            } else if (context instanceof Application) {
                ((Application) context).registerActivityLifecycleCallbacks(new Callbacks());
                note("callbacks registered on provider context");
            }
        } catch (RuntimeException e) {
            note("install failed: " + e);
            text = display = null;
        }
    }

    private static Typeface open(File f) {
        if (f == null) return null;
        try {
            return Typeface.createFromFile(f);
        } catch (RuntimeException e) {
            note("cannot load " + f + ": " + e);
            return null;
        }
    }

    private static Typeface pick(TextView view) {
        float sp = view.getTextSize() / view.getResources().getDisplayMetrics().density;
        return sp >= 20f ? display : text;
    }

    private static boolean apply(TextView view) {
        if (text == null) return false;
        Typeface want = pick(view);
        if (view.getTypeface() == want) return false;
        view.setTypeface(want);
        return true;
    }

    private static int walk(View v) {
        int n = 0;
        if (v instanceof TextView && apply((TextView) v)) n++;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) n += walk(g.getChildAt(i));
        }
        return n;
    }

    private static final LayoutInflater.Factory2 FACTORY = new LayoutInflater.Factory2() {
        @Override
        public View onCreateView(View parent, String name, Context context, AttributeSet attrs) {
            if ("TextView".equals(name)) {
                TextView v = new TextView(context, attrs);
                apply(v);
                return v;
            }
            if ("Button".equals(name)) {
                Button v = new Button(context, attrs);
                apply(v);
                return v;
            }
            return null;
        }

        @Override
        public View onCreateView(String name, Context context, AttributeSet attrs) {
            return onCreateView(null, name, context, attrs);
        }
    };

    private static final class Callbacks implements Application.ActivityLifecycleCallbacks {
        private final Handler handler = new Handler(Looper.getMainLooper());

        @Override
        public void onActivityPreCreated(Activity activity, Bundle savedInstanceState) {
            try {
                LayoutInflater inflater = LayoutInflater.from(activity);
                boolean free = inflater.getFactory2() == null && inflater.getFactory() == null;
                note("pre-created " + activity.getClass().getSimpleName() + ", factory free=" + free);
                if (free) inflater.setFactory2(FACTORY);
            } catch (RuntimeException e) {
                note("factory not set: " + e);
            }
        }

        @Override
        public void onActivityResumed(Activity activity) {
            final View root = activity.getWindow().getDecorView();
            root.post(new Runnable() {
                @Override public void run() {
                    int n = walk(root);
                    if (passes++ < 6) note("font pass: " + n + " text views changed");
                }
            });
            root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                private boolean pending;
                @Override
                public void onGlobalLayout() {
                    if (pending) return;
                    pending = true;
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            pending = false;
                            int n = walk(root);
                            if (passes++ < 6) note("layout pass: " + n + " text views changed");
                        }
                    }, 400);
                }
            });
            note("resumed " + activity.getClass().getSimpleName() + ", font pass scheduled");
        }

        @Override public void onActivityCreated(Activity a, Bundle b) { }
        @Override public void onActivityStarted(Activity a) { }
        @Override public void onActivityPaused(Activity a) { }
        @Override public void onActivityStopped(Activity a) { }
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        @Override public void onActivityDestroyed(Activity a) { }
    }
}
