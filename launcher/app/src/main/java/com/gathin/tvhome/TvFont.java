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

/**
 * Private-build font: loads SF Pro Text / Display Medium from fonts/ in the launcher's files folder on the TV
 * (pushed over adb, never part of the repo or the APK). With no files there, nothing changes and the bundled
 * font stays. TextViews inflated from XML get it through a layout factory, every text on screen again through
 * a throttled pass over the view tree, and views built in code through {@link UiFont}.
 */
final class TvFont {
    private TvFont() {}

    private static final String TAG = "TvFont";
    private static Typeface text, display;
    private static boolean installed;

    static Typeface text() { return text; }

    static synchronized void install(Context context) {
        if (installed || context == null) return;
        installed = true;
        try {
            File base = Config.dir(context);
            Log.i(TAG, "files dir: " + base);
            if (base == null) return;
            File dir = new File(base, "fonts");
            File t = new File(dir, "SF-Pro-Text-Medium.otf"), d = new File(dir, "SF-Pro-Display-Medium.otf");
            Log.i(TAG, "text file " + t.isFile() + " " + t.length() + ", display file " + d.isFile() + " " + d.length());
            text = open(t);
            display = open(d);
            Log.i(TAG, "loaded text=" + (text != null) + " display=" + (display != null));
            if (text == null) text = display;
            if (display == null) display = text;
            if (text == null) return;
            Context app = context.getApplicationContext();
            Log.i(TAG, "application context: " + app);
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(new Callbacks());
                Log.i(TAG, "callbacks registered");
            } else if (context instanceof Application) {
                ((Application) context).registerActivityLifecycleCallbacks(new Callbacks());
                Log.i(TAG, "callbacks registered on provider context");
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "install failed", e);
            text = display = null;
        }
    }

    private static Typeface open(File f) {
        try {
            return f.isFile() ? Typeface.createFromFile(f) : null;
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot load " + f, e);
            return null;
        }
    }

    private static Typeface pick(TextView view) {
        float sp = view.getTextSize() / view.getResources().getDisplayMetrics().density;
        return sp >= 20f ? display : text;
    }

    static void apply(TextView view) {
        if (text == null) return;
        Typeface want = pick(view);
        if (view.getTypeface() != want) view.setTypeface(want);
    }

    private static void walk(View v) {
        if (v instanceof TextView) apply((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i));
        }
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
                Log.i(TAG, "pre-created " + activity.getClass().getSimpleName() + ", factory free=" + free);
                if (free) inflater.setFactory2(FACTORY);
            } catch (RuntimeException e) {
                Log.w(TAG, "factory not set", e);
            }
        }

        @Override
        public void onActivityResumed(Activity activity) {
            final View root = activity.getWindow().getDecorView();
            final Runnable pass = new Runnable() {
                @Override public void run() { walk(root); }
            };
            root.post(pass);
            root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                private boolean pending;
                @Override
                public void onGlobalLayout() {
                    if (pending) return;
                    pending = true;
                    handler.postDelayed(new Runnable() {
                        @Override public void run() { pending = false; walk(root); }
                    }, 400);
                }
            });
            Log.i(TAG, "resumed " + activity.getClass().getSimpleName() + ", font pass scheduled");
        }

        @Override public void onActivityCreated(Activity a, Bundle b) { }
        @Override public void onActivityStarted(Activity a) { }
        @Override public void onActivityPaused(Activity a) { }
        @Override public void onActivityStopped(Activity a) { }
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        @Override public void onActivityDestroyed(Activity a) { }
    }
}
