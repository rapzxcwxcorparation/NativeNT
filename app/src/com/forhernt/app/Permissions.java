package com.forhernt.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Before setup, and before Windows starts: the Android permissions that every feature of the app uses. Each one has a
 * box that is ticked once Android allows it; Continue is available only when all of them are ticked. The list comes
 * back at the next start if a permission was revoked.
 */
final class Permissions extends ScrollView {
    private static final int CAMERA = 0, MIC = 1, NOTIFY = 2, FILES = 3;
    private static final int[] REQUEST = {20, 21, 22, 23};
    private static final int ALL = 24;
    private static final String[] KEYS = {"camera", "microphone", "notifications", "files"};
    private static final String ASKED = "asked permission ";

    private final Activity activity;
    private final Runnable onDone;
    private final SharedPreferences prefs;
    private final LinearLayout col;

    Permissions(Activity activity, Runnable onDone) {
        super(activity);
        this.activity = activity;
        this.onDone = onDone;
        prefs = activity.getSharedPreferences("app", Context.MODE_PRIVATE);
        setFillViewport(true);
        setBackgroundColor(color(R.color.back));
        col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        int side = Math.max(dp(32), (activity.getResources().getDisplayMetrics().widthPixels - dp(640)) / 2);
        col.setPadding(side, dp(20), side, dp(20));
        addView(col, new LayoutParams(-1, -2));
        rebuild();
    }

    /** Whether Android allows everything the features of the app need. */
    static boolean allGranted(Context ctx) {
        for (int i = 0; i < KEYS.length; i++) if (!granted(ctx, i)) return false;
        return true;
    }

    private static String permission(int which) {
        switch (which) {
            case CAMERA: return Manifest.permission.CAMERA;
            case MIC: return Manifest.permission.RECORD_AUDIO;
            case NOTIFY: return Manifest.permission.POST_NOTIFICATIONS;
            default: return Manifest.permission.WRITE_EXTERNAL_STORAGE;
        }
    }

    /** Whether Android asks for it with a dialog on this version; phone files is a settings page on Android 11 and later. */
    private static boolean runtime(int which) {
        if (which == FILES) return Build.VERSION.SDK_INT < 30;
        if (which == NOTIFY) return Build.VERSION.SDK_INT >= 33;
        return true;
    }

    private static boolean granted(Context ctx, int which) {
        if (which == NOTIFY && Build.VERSION.SDK_INT < 33) return true;
        if (which == FILES && Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return ctx.checkSelfPermission(permission(which)) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean granted(int which) {
        return granted(activity, which);
    }

    /** After the settings or the permission dialog, to show what is allowed now. */
    void onResume() {
        if (!activity.isDestroyed()) rebuild();
    }

    /** From MainActivity's onRequestPermissionsResult. True when the request belongs to this screen. */
    boolean onResult(int code, String[] permissions, int[] results) {
        if (code < REQUEST[0] || code > ALL) return false;
        if (!activity.isDestroyed()) {
            rebuild();
            if (code == ALL && Build.VERSION.SDK_INT >= 30 && granted(CAMERA) && granted(MIC) && granted(NOTIFY)
                    && !granted(FILES)) openFiles();
        }
        return true;
    }

    private void rebuild() {
        col.removeAllViews();
        int missing = 0;
        for (int i = 0; i < KEYS.length; i++) if (!granted(i)) missing++;
        boolean all = missing == 0;

        TextView title = text(activity.getString(R.string.perm_title), 26, R.color.ink);
        title.setAccessibilityHeading(true);
        col.addView(title);
        TextView about = text(activity.getString(R.string.perm_about), 15, R.color.faint);
        about.setPadding(0, dp(4), 0, dp(12));
        col.addView(about);

        int[] names = {R.string.perm_camera, R.string.perm_mic, R.string.perm_notify, R.string.perm_files};
        int[] notes = {R.string.perm_camera_about, R.string.perm_mic_about, R.string.perm_notify_about, R.string.perm_files_about};
        for (int i = 0; i < KEYS.length; i++) card(i, names[i], notes[i]);

        TextView summary = text(activity.getString(all ? R.string.perm_all : R.string.perm_left, missing), 15,
                all ? R.color.ink : R.color.warning);
        summary.setPadding(0, dp(8), 0, dp(12));
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(summary);

        LinearLayout row = new LinearLayout(activity);
        if (!all) add(row, button(R.string.perm_allow_all, v -> askAll()));
        Button next = mainButton(R.string.next, v -> {
            if (allGranted(activity)) onDone.run();
            else rebuild();
        });
        next.setEnabled(all);
        next.setAlpha(all ? 1f : 0.45f);
        add(row, next);
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void card(int which, int name, int note) {
        boolean ok = granted(which);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(8), dp(16), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(R.color.card));
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        col.addView(card, lp);

        CheckBox box = new CheckBox(activity);
        box.setText(activity.getString(name));
        box.setTextColor(color(R.color.ink));
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        box.setTypeface(Typeface.DEFAULT_BOLD);
        box.setMinHeight(dp(48));
        box.setChecked(ok);
        box.setOnClickListener(v -> ask(which));
        card.addView(box, new LinearLayout.LayoutParams(-1, -2));
        card.setOnClickListener(v -> box.performClick());

        TextView detail = text(activity.getString(note), 13, R.color.faint);
        detail.setPadding(dp(32), 0, 0, dp(2));
        card.addView(detail);

        String status;
        if (ok) status = activity.getString(R.string.perm_allowed);
        else if (runtime(which) && prefs.getBoolean(ASKED + KEYS[which], false)
                && !activity.shouldShowRequestPermissionRationale(permission(which)))
            status = activity.getString(R.string.perm_allow_settings);
        else status = activity.getString(R.string.perm_allow_tap);
        TextView line = text(status, 12, ok ? R.color.faint : R.color.warning);
        line.setTypeface(Typeface.DEFAULT_BOLD);
        line.setPadding(dp(32), 0, 0, 0);
        card.addView(line);
    }

    private void ask(int which) {
        if (granted(which)) {
            rebuild();
            return;
        }
        if (which == FILES && Build.VERSION.SDK_INT >= 30) {
            openFiles();
            return;
        }
        String p = permission(which);
        if (prefs.getBoolean(ASKED + KEYS[which], false)
                && !activity.shouldShowRequestPermissionRationale(p)) {
            openAppSettings();
            return;
        }
        prefs.edit().putBoolean(ASKED + KEYS[which], true).apply();
        activity.requestPermissions(new String[] {p}, REQUEST[which]);
    }

    /** Asks for everything that is still missing; phone files is opened in Android's settings after the dialogs. */
    private void askAll() {
        ArrayList<String> ask = new ArrayList<>();
        boolean blocked = false;
        for (int i = 0; i < KEYS.length; i++) {
            if (!runtime(i) || granted(i)) continue;
            String p = permission(i);
            if (prefs.getBoolean(ASKED + KEYS[i], false) && !activity.shouldShowRequestPermissionRationale(p)) {
                blocked = true;
            } else {
                prefs.edit().putBoolean(ASKED + KEYS[i], true).apply();
                ask.add(p);
            }
        }
        if (!ask.isEmpty()) {
            activity.requestPermissions(ask.toArray(new String[0]), ALL);
            return;
        }
        if (blocked) openAppSettings();
        else if (!granted(FILES)) openFiles();
    }

    private void openFiles() {
        try {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + activity.getPackageName())));
        } catch (ActivityNotFoundException | SecurityException e) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (ActivityNotFoundException | SecurityException again) {
                openAppSettings();
            }
        }
    }

    private void openAppSettings() {
        try {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.getPackageName(), null)));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // nothing else to open
        }
    }

    // ---- Small view helpers, as in Requirements ----

    private TextView text(String s, int sp, int colorId) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color(colorId));
        return t;
    }

    private Button button(int label, View.OnClickListener l) {
        Button b = new Button(activity);
        b.setText(activity.getString(label));
        b.setAllCaps(false);
        b.setTextColor(color(R.color.ink));
        b.setBackgroundTintList(ColorStateList.valueOf(color(R.color.button)));
        b.setOnClickListener(l);
        return b;
    }

    private Button mainButton(int label, View.OnClickListener l) {
        Button b = button(label, l);
        b.setTextColor(color(R.color.on_accent));
        b.setBackgroundTintList(ColorStateList.valueOf(color(R.color.accent)));
        return b;
    }

    private void add(LinearLayout row, Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(row.getChildCount() > 0 ? dp(4) : -around(b));
        row.addView(b, lp);
    }

    private static int around(Button b) {
        Drawable d = b.getBackground();
        int space = d.getOpticalInsets().left;
        if (d instanceof LayerDrawable && ((LayerDrawable) d).getNumberOfLayers() > 0) {
            LayerDrawable all = (LayerDrawable) d;
            space = Math.max(space, all.getLayerInsetLeft(0) + all.getDrawable(0).getOpticalInsets().left);
        }
        return space;
    }

    private int color(int id) {
        return activity.getColor(id);
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
