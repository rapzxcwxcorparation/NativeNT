package com.forhernt.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.StatFs;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Locale;

/**
 * Before setup, and before Windows starts: the checks that decide whether this phone can run it.
 * Android 10 or newer, an ARM64 processor, 4 KB memory pages, enough memory and free storage. Each
 * check shows what was found; a failed one stops setup, a note lets it go on with a warning.
 */
final class Requirements extends ScrollView {
    static final String PASSED = "requirements passed";

    private static final long GB = 1_000_000_000L;
    private static final long MIN_RAM = 3 * GB, GOOD_RAM = 6 * GB;
    private static final long MIN_SPACE = 11 * GB, GOOD_SPACE = 22 * GB;

    private static final class Check {
        final String name, detail, state;
        final int level;  // 0 ok, 1 note, 2 not met

        Check(String name, String detail, String state, int level) {
            this.name = name;
            this.detail = detail;
            this.state = state;
            this.level = level;
        }
    }

    private final Activity activity;
    private final Runnable onPass;
    private final LinearLayout col;

    Requirements(Activity activity, Runnable onPass) {
        super(activity);
        this.activity = activity;
        this.onPass = onPass;
        setFillViewport(true);
        setBackgroundColor(color(R.color.back));
        col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        int side = Math.max(dp(32), (activity.getResources().getDisplayMetrics().widthPixels - dp(640)) / 2);
        col.setPadding(side, dp(20), side, dp(20));
        addView(col, new LayoutParams(-1, -2));
        recheck();
    }

    /** Runs the checks again and shows what they found now. */
    void recheck() {
        col.removeAllViews();
        Check[] checks = checks();
        boolean failed = false;
        boolean warned = false;
        for (Check c : checks) {
            failed |= c.level == 2;
            warned |= c.level == 1;
        }
        TextView title = text(activity.getString(R.string.req_title), 26, R.color.ink);
        title.setAccessibilityHeading(true);
        col.addView(title);
        TextView about = text(activity.getString(R.string.req_about), 15, R.color.faint);
        about.setPadding(0, dp(4), 0, dp(12));
        col.addView(about);
        for (Check c : checks) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            col.addView(card(c), lp);
        }
        TextView summary = text(activity.getString(failed ? R.string.req_fail : warned ? R.string.req_warn : R.string.req_ok), 15,
                failed || warned ? R.color.warning : R.color.ink);
        summary.setPadding(0, dp(8), 0, dp(12));
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(summary);
        LinearLayout row = new LinearLayout(activity);
        Button again = button(R.string.req_again, v -> recheck());
        add(row, again);
        if (!failed) add(row, mainButton(R.string.req_pass, v -> onPass.run()));
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private Check[] checks() {
        Check[] all = new Check[6];
        // 1. Android
        boolean android = Build.VERSION.SDK_INT >= 29;
        all[0] = new Check(activity.getString(R.string.req_android),
                activity.getString(android ? R.string.req_android_ok : R.string.req_android_bad, Build.VERSION.RELEASE),
                state(android ? 0 : 2), android ? 0 : 2);
        // 2. Processor
        boolean arm = Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "?";
        all[1] = new Check(activity.getString(R.string.req_cpu),
                activity.getString(arm ? R.string.req_cpu_ok : R.string.req_cpu_bad, abi), state(arm ? 0 : 2), arm ? 0 : 2);
        // 3. Memory pages
        long page = Kernel.pageSize();
        boolean pages = page == 4096;
        all[2] = new Check(activity.getString(R.string.req_pages),
                activity.getString(pages ? R.string.req_pages_ok : R.string.req_pages_bad, (int) (page / 1024)),
                state(pages ? 0 : 2), pages ? 0 : 2);
        // 4. Memory
        long ram = 0;
        try {
            ActivityManager am = activity.getSystemService(ActivityManager.class);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            ram = info.totalMem;
        } catch (RuntimeException ignored) {
            // unknown: said so below
        }
        String ramGb = ram > 0 ? gb(ram) : "?";
        int ramLevel = ram == 0 || ram >= GOOD_RAM ? 0 : ram >= MIN_RAM ? 1 : 2;
        all[3] = new Check(activity.getString(R.string.req_ram),
                activity.getString(ramLevel == 0 ? R.string.req_ram_ok : ramLevel == 1 ? R.string.req_ram_warn : R.string.req_ram_bad, ramGb),
                state(ramLevel), ramLevel);
        // 5. Free storage
        long free = 0;
        try {
            free = new StatFs(activity.getFilesDir().getPath()).getAvailableBytes();
        } catch (RuntimeException ignored) {
            // unknown
        }
        String freeGb = free > 0 ? gb(free) : "?";
        int spaceLevel = free == 0 || free >= GOOD_SPACE ? 0 : free >= MIN_SPACE ? 1 : 2;
        all[4] = new Check(activity.getString(R.string.req_space),
                activity.getString(spaceLevel == 0 ? R.string.req_space_ok : spaceLevel == 1 ? R.string.req_space_warn : R.string.req_space_bad, freeGb),
                state(spaceLevel), spaceLevel);
        // 6. Graphics: a note only, since the processor can draw
        boolean gpuBad = Gpu.unfit();
        String gpu = Gpu.name();
        if (gpu == null || gpu.isEmpty()) gpu = "GPU";
        all[5] = new Check(activity.getString(R.string.req_gpu),
                activity.getString(gpuBad ? R.string.req_gpu_warn : R.string.req_gpu_ok, gpu), state(gpuBad ? 1 : 0), gpuBad ? 1 : 0);
        return all;
    }

    private String state(int level) {
        return activity.getString(level == 0 ? R.string.req_state_ok : level == 1 ? R.string.req_state_warn : R.string.req_state_bad);
    }

    private static String gb(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1e9);
    }

    // ---- Small view helpers, as in Setup ----

    private LinearLayout card(Check c) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(R.color.card));
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(c.name, 16, R.color.ink);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView state = text(c.state, 12, c.level == 0 ? R.color.faint : R.color.warning);
        state.setTypeface(Typeface.DEFAULT_BOLD);
        state.setPadding(dp(8), 0, 0, 0);
        top.addView(state);
        card.addView(top);
        TextView detail = text(c.detail, 14, c.level == 0 ? R.color.faint : R.color.warning);
        detail.setPadding(0, dp(3), 0, 0);
        card.addView(detail);
        return card;
    }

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
