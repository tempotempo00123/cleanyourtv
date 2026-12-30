package com.gathin.tvhome;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import java.io.File;

/**
 * Private-build font: loads SF Pro Text / Display Medium from fonts/ in the launcher's files folder on the TV
 * (pushed over adb, never part of the repo or the APK). With no files there, nothing changes and the bundled
 * font stays. TextViews inflated from XML get it through a layout factory; views built in code get it through
 * {@link UiFont}.
 */
final class TvFont {
    private TvFont() {}

    private static Typeface text, display;
    private static boolean installed;

    static Typeface text() { return text; }

    static synchronized void install(Context context) {
        if (installed || context == null) return;
        installed = true;
        try {
            File base = Config.dir(context);
            if (base == null) return;
            File dir = new File(base, "fonts");
            text = open(new File(dir, "SF-Pro-Text-Medium.otf"));
            display = open(new File(dir, "SF-Pro-Display-Medium.otf"));
            if (text == null) text = display;
            if (display == null) display = text;
            if (text == null) return;
            Context app = context.getApplicationContext();
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(new Callbacks());
            }
        } catch (RuntimeException e) {
            text = display = null;
        }
    }

    private static Typeface open(File f) {
        try {
            return f.isFile() ? Typeface.createFromFile(f) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void apply(TextView view) {
        if (text == null) return;
        float sp = view.getTextSize() / view.getResources().getDisplayMetrics().density;
        view.setTypeface(sp >= 20f ? display : text);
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
        @Override
        public void onActivityPreCreated(Activity activity, Bundle savedInstanceState) {
            try {
                LayoutInflater inflater = LayoutInflater.from(activity);
                if (inflater.getFactory2() == null && inflater.getFactory() == null) inflater.setFactory2(FACTORY);
            } catch (RuntimeException ignored) {
            }
        }

        @Override public void onActivityCreated(Activity a, Bundle b) { }
        @Override public void onActivityStarted(Activity a) { }
        @Override public void onActivityResumed(Activity a) { }
        @Override public void onActivityPaused(Activity a) { }
        @Override public void onActivityStopped(Activity a) { }
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        @Override public void onActivityDestroyed(Activity a) { }
    }
}
