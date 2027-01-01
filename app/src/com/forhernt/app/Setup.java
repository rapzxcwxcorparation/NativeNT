package com.forhernt.app;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.Checkable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The first screens: the language, the license, the file with Windows, from Microsoft's server or from the user, and
 * then the work. libpntsetup.so (setup/ in the repository) reads the file and unpacks what NativeNT uses.
 *
 * The work belongs to the app, not to a screen: it goes on while the user is in another app or has swiped NativeNT
 * away, and a screen that comes back takes it over where it is. When it is done, Windows opens by itself.
 */
final class Setup {
    static final int PICK = 2;  // the request code of the file chooser
    private static final String TERMS = "https://www.microsoft.com/useterms";
    private static final long ROOT = 5_200_000_000L;  // the files of the Lite root, with some room to start

    private enum Page { CHOICE, LANGUAGE, AGREE, LOOK, GET, WORK }

    private static Setup active;  // the install there is, also while no screen shows it

    /** The install that is at work or waits for the user, null if there is none. */
    static Setup current() {
        return active;
    }

    private final Context app;
    private final Kernel kernel;
    final boolean reinstall;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;

    private volatile MainActivity activity;
    private Runnable done, back;
    private ScrollView scroll;
    private String problem;            // why the work stopped, for the page with the file
    private boolean problemIsSpace;
    private boolean visible;           // the screen is in front
    private boolean completed;         // the work is done, the desktop waits for the screen
    private boolean needsShow;         // the page changed while no screen was there

    private Page page;
    private WindowsImage image;
    private WindowsImage stock;        // the Microsoft image for the language last chosen

    private volatile Process process;
    private volatile boolean cancelled, working;
    private volatile boolean discard;  // the user does not want the rest of the download

    /** `reinstall` replaces the Windows there is, and can still go back to it. */
    Setup(Context context, Kernel kernel, boolean reinstall) {
        app = context.getApplicationContext();
        this.kernel = kernel;
        this.reinstall = reinstall;
        prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE);
        String language = prefs.getString("windows stock language", prefs.getString("windows language", null));
        stock = language != null ? WindowsImage.of(language)
                : WindowsImage.of(app.getResources().getConfiguration().getLocales().get(0));
        image = WindowsImage.TINY.equals(prefs.getString("windows image", null)) ? WindowsImage.TINY11 : stock;
        // After an interrupted download the user has been through the first pages; a step without an end means Android
        // ended the app while it worked.
        boolean goOn = !reinstall && prefs.getBoolean("terms accepted", false) && image.part(app) > 0;
        int ended = prefs.getInt("setup step", -1);
        if (ended >= 0 && prefs.getBoolean("terms accepted", false)) {
            story(-1, "ended by Android " + prefs.getString("setup story", ""));
            problem = string(R.string.setup_killed, string(STEPS[Math.min(ended, 2)]));
            problemIsSpace = false;
            page = Page.GET;
        } else {
            page = goOn ? Page.GET : Page.CHOICE;
        }
        active = this;
    }

    void attach(MainActivity a, Runnable done, Runnable back) {
        activity = a;
        this.done = done;
        this.back = back;
    }

    /** The screen is gone; the work, if there is any, stays. */
    void detach(MainActivity a) {
        if (activity != a) return;
        activity = null;
        visible = false;
        done = null;
        back = null;
        main.removeCallbacks(watch);
        cancelWallLoads();
        scroll = null;
        col = null;
        net = null;
        pause = null;
        retry = null;
        Arrays.fill(amounts, null);
        Arrays.fill(bars, null);
        if (!working) active = null;
    }

    boolean working() {
        return working;
    }

    /** The user went back to the Windows there was; this setup is no longer needed. */
    void release() {
        if (active == this) active = null;
        activity = null;
        visible = false;
        done = back = null;
        cancelWallLoads();
    }

    void onResume() {
        boolean returned = !visible;
        visible = true;
        if (completed) {
            openDesktop();
            return;
        }
        MainActivity a = activity;
        if (a == null) return;
        if (working) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (returned && (needsShow || page == Page.WORK)) {
            needsShow = false;
            show(page);
        }
    }

    void onPause() {
        visible = false;
        main.removeCallbacks(watch);
    }

    View view() {
        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        show(page);
        return scroll;
    }

    /** The Back button. False if there is no page before this one. */
    boolean goBack() {
        if (working || (page == Page.CHOICE && (!reinstall || back == null))) return false;
        switch (page) {
            case CHOICE: back.run(); break;
            case LANGUAGE: show(Page.CHOICE); break;
            case AGREE: show(image == WindowsImage.TINY11 ? Page.CHOICE : Page.LANGUAGE); break;
            case LOOK: show(Page.AGREE); break;
            case GET: show(Page.LOOK); break;
            default: show(Page.AGREE); break;
        }
        return true;
    }

    /** The app has another language or theme now. The page at work goes on as it is. */
    void onLook() {
        if (activity != null && page != Page.WORK) show(page);
    }

    private int color(int id) {
        return activity.getColor(id);
    }

    // ---- The pages ----

    private LinearLayout col;
    private ExecutorService wallLoader;  // one page's wallpaper thumbnails and previews
    private volatile int wallToken;      // bumped whenever a load belongs to a page that is gone

    private void cancelWallLoads() {
        wallToken++;
        ExecutorService loader = wallLoader;
        wallLoader = null;
        if (loader != null) loader.shutdownNow();
    }

    private void show(Page p) {
        if (p != Page.GET) problem = null;
        page = p;
        needsShow = false;
        cancelWallLoads();
        if (activity == null) return;
        scroll.setBackgroundColor(color(R.color.back));
        col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        int side = Math.max(dp(32), (activity.getResources().getDisplayMetrics().widthPixels - dp(640)) / 2);
        col.setPadding(side, dp(20), side, dp(20));
        switch (p) {
            case CHOICE: choice(); break;
            case LANGUAGE: language(); break;
            case AGREE: agree(); break;
            case LOOK: lookPage(); break;
            case GET: get(); break;
            case WORK: work(); break;
        }
        scroll.removeAllViews();
        scroll.addView(col);
        scroll.scrollTo(0, 0);
        if (ValueAnimator.areAnimatorsEnabled()) {
            col.setAlpha(0f);
            col.setTranslationY(dp(14));
            col.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    /** The Microsoft image or Tiny11. */
    private void choice() {
        title(reinstall ? R.string.again_title : R.string.choice_title);
        about(string(reinstall ? R.string.again_about : R.string.choice_about));
        String unfit = Kernel.unfit(activity);
        if (unfit != null) card().addView(text(unfit, 15, R.color.warning));  // better to know before the download
        option(string(R.string.choice_stock_name), string(R.string.choice_stock_about),
                mainButton(R.string.choice_pick, v -> {
                    remember(stock);
                    show(Page.LANGUAGE);
                }));
        option(string(R.string.choice_tiny_name), string(R.string.choice_tiny_about),
                mainButton(R.string.choice_pick, v -> {
                    remember(WindowsImage.TINY11);
                    show(Page.AGREE);
                }));
        LinearLayout trim = card();
        CheckBox optimize = check(R.string.choice_opt, FirstBoot.optimize(app));
        trim.addView(optimize);
        TextView optAbout = text(string(R.string.choice_opt_about), 13, R.color.faint);
        optAbout.setPadding(dp(30), 0, 0, 0);
        trim.addView(optAbout);
        optimize.setOnCheckedChangeListener((b, on) ->
                FirstBoot.save(app, on, FirstBoot.bloat(app), FirstBoot.services(app), FirstBoot.visuals(app), FirstBoot.wallpaper(app)));
        if (reinstall && back != null) row(col, button(R.string.again_back, v -> back.run()));
    }

    /** For the screens to come and for the app's next start. */
    private void remember(WindowsImage chosen) {
        image = chosen;
        SharedPreferences.Editor e = prefs.edit().putString("windows image", chosen.flavor);
        if (chosen == WindowsImage.TINY11) {
            e.apply();
        } else {
            stock = chosen;
            e.putString("windows language", chosen.language).putString("windows stock language", chosen.language).apply();
        }
    }

    private void language() {
        if (Language.canChoose()) {
            Button b = button(R.string.language_name, v -> Language.choose(activity));
            b.setText(string(R.string.language_sign, b.getText()));
            b.setContentDescription(string(R.string.language_app) + ": " + string(R.string.language_name));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2);
            at.gravity = Gravity.END;
            col.addView(b, at);
        }
        title(R.string.language_title);
        about(string(R.string.language_about));
        Button choice = button(R.string.get_change, v -> chooseWindows());
        choice.setText(image.name + "  \u25BE");
        choice.setContentDescription(string(R.string.get_change) + ": " + image.name);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2);
        at.setMarginStart(-around(choice));
        col.addView(choice, at);
        TextView note = text(string(R.string.language_note), 13, R.color.faint);
        note.setPadding(0, dp(4), 0, dp(16));
        col.addView(note);
        Button next = mainButton(R.string.next, v -> {
            remember(image);
            show(Page.AGREE);
        });
        row(col, next, button(R.string.help, v -> Help.show(activity)));
    }

    /** All languages there are images in: a list that scrolls. */
    private void chooseWindows() {
        String[] names = new String[WindowsImage.ALL.length];
        for (int i = 0; i < names.length; i++) names[i] = WindowsImage.ALL[i].name;
        new AlertDialog.Builder(activity).setTitle(R.string.get_change)
                .setSingleChoiceItems(names, Arrays.asList(WindowsImage.ALL).indexOf(image), (d, i) -> {
                    d.dismiss();
                    remember(WindowsImage.ALL[i]);
                    show(Page.LANGUAGE);
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void agree() {
        title(R.string.agree_title);
        LinearLayout card = card();
        card.addView(text(string(image == WindowsImage.TINY11 ? R.string.agree_windows_tiny : R.string.agree_windows), 15, R.color.ink));
        TextView space = text(string(R.string.agree_space, gb(needed()), gb(free())), 15, needed() > free() ? R.color.warning : R.color.faint);
        space.setPadding(0, dp(6), 0, 0);
        card.addView(space);
        TextView lite = text(string(image == WindowsImage.TINY11 ? R.string.agree_lite_tiny : R.string.agree_lite), 13, R.color.faint);
        lite.setPadding(0, dp(8), 0, dp(4));
        card.addView(lite);
        CheckBox box = new CheckBox(activity);
        box.setText(string(R.string.agree_box));
        box.setTextColor(color(R.color.ink));
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.setMinHeight(dp(48));
        box.setChecked(prefs.getBoolean("terms accepted", false));
        col.addView(box);
        TextView first = text("", 13, R.color.warning);
        first.setPadding(0, 0, 0, dp(8));
        first.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(first);
        box.setOnCheckedChangeListener((b, on) -> first.setText(""));
        row(col, mainButton(R.string.next, v -> {
            if (!box.isChecked()) {
                first.setText(string(R.string.agree_first));
                return;
            }
            prefs.edit().putBoolean("terms accepted", true).apply();
            show(Page.LOOK);
        }), button(R.string.agree_read, v -> open(TERMS)), button(R.string.back, v -> goBack()));
    }

    /** First-start trimming: registry, services, bloatware, wallpaper and theme. */
    private void lookPage() {
        title(R.string.setup_look_title);
        about(string(R.string.setup_look_about));

        LinearLayout trim = card();
        trim.addView(section(R.string.setup_opt_title));
        CheckBox master = check(R.string.setup_opt_on, FirstBoot.optimize(app));
        trim.addView(master);
        TextView onAbout = text(string(R.string.setup_opt_on_about), 13, R.color.faint);
        onAbout.setPadding(0, 0, 0, dp(8));
        trim.addView(onAbout);
        int[] labels = {R.string.setup_opt_bloat, R.string.setup_opt_services, R.string.setup_opt_visuals};
        boolean[] on = {FirstBoot.bloat(app), FirstBoot.services(app), FirstBoot.visuals(app)};
        CheckBox[] subs = new CheckBox[labels.length];
        for (int i = 0; i < labels.length; i++) {
            CheckBox sub = check(labels[i], on[i]);
            sub.setPadding(dp(12), 0, 0, 0);
            sub.setEnabled(master.isChecked());
            sub.setAlpha(master.isChecked() ? 1f : 0.45f);
            trim.addView(sub);
            subs[i] = sub;
        }
        master.setOnCheckedChangeListener((b, checked) -> {
            for (CheckBox sub : subs) {
                sub.setEnabled(checked);
                sub.setAlpha(checked ? 1f : 0.45f);
            }
        });
        TextView optNote = text(string(R.string.setup_opt_note), 12, R.color.faint);
        optNote.setPadding(0, dp(6), 0, 0);
        trim.addView(optNote);

        LinearLayout wallCard = card();
        wallCard.addView(section(R.string.setup_wallpaper_title));

        final ImageView wallPreview = new WideImageView(activity);
        wallPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallPreview.setClipToOutline(true);
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setColor(color(R.color.button));
        previewBg.setCornerRadius(dp(10));
        wallPreview.setBackground(previewBg);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(-1, -2);
        previewLp.topMargin = dp(4);
        previewLp.bottomMargin = dp(10);
        wallCard.addView(wallPreview, previewLp);

        int[] wallLabels = {R.string.setup_wallpaper_nativent, R.string.setup_wallpaper_w02,
                R.string.setup_wallpaper_w03, R.string.setup_wallpaper_w04, R.string.setup_wallpaper_w05,
                R.string.setup_wallpaper_w06, R.string.setup_wallpaper_w07, R.string.setup_wallpaper_w08,
                R.string.setup_wallpaper_w09, R.string.setup_wallpaper_w10, R.string.setup_wallpaper_w11,
                R.string.setup_wallpaper_w12, R.string.setup_wallpaper_w13, R.string.setup_wallpaper_w14,
                R.string.setup_wallpaper_windows};
        final String[] wallIds = FirstBoot.WALLPAPERS;
        final String[] wallNames = new String[wallLabels.length];
        for (int i = 0; i < wallLabels.length; i++) wallNames[i] = string(wallLabels[i]);
        String savedWall = FirstBoot.wallpaper(app);
        final int[] wallChoice = {0};
        for (int i = 0; i < wallIds.length; i++) if (wallIds[i].equals(savedWall)) wallChoice[0] = i;

        final int cols = activity.getResources().getConfiguration().smallestScreenWidthDp >= 600 ? 4 : 3;
        final WallTile[] tiles = new WallTile[wallIds.length];
        LinearLayout row = null;
        for (int i = 0; i < wallIds.length; i++) {
            if (i % cols == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rowLp.topMargin = dp(4);
                wallCard.addView(row, rowLp);
            }
            WallTile tile = new WallTile(wallLabels[i], wallNames[i]);
            LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i % cols > 0) tileLp.setMarginStart(dp(4));
            row.addView(tile, tileLp);
            tiles[i] = tile;
        }
        for (int i = wallIds.length % cols; i != 0 && i < cols; i++) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, 1, 1f);
            gap.setMarginStart(dp(4));
            row.addView(new View(activity), gap);
        }

        final TextView wallAbout = text("", 13, R.color.faint);
        wallAbout.setPadding(0, dp(8), 0, 0);
        wallCard.addView(wallAbout);

        final ExecutorService loader = Executors.newSingleThreadExecutor();
        wallLoader = loader;
        final int token = wallToken;
        final int[] previewToken = {0};
        final Runnable[] showPick = new Runnable[1];
        showPick[0] = () -> {
            int sel = wallChoice[0];
            for (int i = 0; i < tiles.length; i++) tiles[i].setChecked(i == sel);
            wallAbout.setText(string(sel == tiles.length - 1 ? R.string.setup_wallpaper_windows_about
                    : R.string.setup_wallpaper_mono_about));
            wallPreview.setContentDescription(wallNames[sel]);
            previewToken[0]++;
            final int want = sel, pv = previewToken[0];
            Drawable thumb = tiles[sel].image.getDrawable();
            if (thumb != null) wallPreview.setImageDrawable(thumb);
            loader.execute(() -> {
                if (loader.isShutdown() || token != wallToken) return;
                Bitmap full = decodeWallpaper(wallIds[want], 800);
                if (full == null) return;
                main.post(() -> {
                    if (loader.isShutdown() || token != wallToken || pv != previewToken[0] || activity == null) return;
                    wallPreview.setImageBitmap(full);
                });
            });
        };
        for (int i = 0; i < tiles.length; i++) {
            final int at = i;
            final WallTile tile = tiles[i];
            tile.setOnClickListener(v -> {
                if (wallChoice[0] == at) return;
                wallChoice[0] = at;
                showPick[0].run();
            });
        }
        showPick[0].run();  // the big preview of the saved choice goes first
        for (int i = 0; i < tiles.length; i++) {
            final int at = i;
            final WallTile tile = tiles[i];
            loader.execute(() -> {
                if (loader.isShutdown() || token != wallToken) return;
                Bitmap thumb = decodeWallpaper(wallIds[at], 360);
                if (thumb == null) return;
                main.post(() -> {
                    if (loader.isShutdown() || token != wallToken) return;
                    tile.image.setImageBitmap(thumb);
                });
            });
        }

        LinearLayout look = card();
        look.addView(section(R.string.setup_theme_title));
        RadioGroup themes = new RadioGroup(activity);
        int current = prefs.getInt("theme", UiModeManager.MODE_NIGHT_AUTO);
        int[] modes = {UiModeManager.MODE_NIGHT_AUTO, UiModeManager.MODE_NIGHT_YES, UiModeManager.MODE_NIGHT_NO};
        int[] names = {R.string.setup_theme_follow, R.string.setup_theme_dark, R.string.setup_theme_light};
        for (int i = 0; i < modes.length; i++) {
            RadioButton b = radio(names[i], i + 1);
            themes.addView(b);
            if (modes[i] == current) themes.check(i + 1);
        }
        if (themes.getCheckedRadioButtonId() < 0) themes.check(1);
        look.addView(themes);
        TextView themeNote = text(string(R.string.setup_theme_note), 13, R.color.faint);
        themeNote.setPadding(0, dp(2), 0, 0);
        look.addView(themeNote);

        CheckBox[] picked = null;
        if (image == WindowsImage.TINY11) {
            LinearLayout prog = card();
            prog.addView(section(R.string.setup_prog_title));
            TextView progAbout = text(string(R.string.setup_prog_about), 13, R.color.faint);
            progAbout.setPadding(0, 0, 0, dp(4));
            prog.addView(progAbout);
            int[] progLabels = {R.string.setup_prog_libre, R.string.setup_prog_chrome, R.string.setup_prog_7zip,
                    R.string.setup_prog_vlc, R.string.setup_prog_npp, R.string.setup_prog_everything};
            picked = new CheckBox[progLabels.length];
            for (int i = 0; i < progLabels.length; i++) {
                CheckBox b = check(progLabels[i], FirstBoot.hasProgram(app, FirstBoot.ALL_PROGRAMS[i]));
                prog.addView(b);
                picked[i] = b;
            }
            TextView progNote = text(string(R.string.setup_prog_note), 12, R.color.faint);
            progNote.setPadding(0, dp(4), 0, 0);
            prog.addView(progNote);
        }
        final CheckBox[] chosenPrograms = picked;

        row(col, mainButton(R.string.next, v -> {
            String chosenWall = wallIds[wallChoice[0]];
            FirstBoot.save(app, master.isChecked(), subs[0].isChecked(), subs[1].isChecked(), subs[2].isChecked(), chosenWall);
            if (chosenPrograms != null) {
                StringBuilder list = new StringBuilder();
                for (int i = 0; i < chosenPrograms.length; i++) {
                    if (!chosenPrograms[i].isChecked()) continue;
                    if (list.length() > 0) list.append(',');
                    list.append(FirstBoot.ALL_PROGRAMS[i]);
                }
                FirstBoot.savePrograms(app, list.toString());
            }
            int checked = themes.getCheckedRadioButtonId();
            int chosen = modes[checked >= 1 && checked <= modes.length ? checked - 1 : 0];
            prefs.edit().putInt("theme", chosen).apply();
            show(Page.GET);
            // Before Android 12 a theme change restarts the screen; showDesktop() does that once the setup is done.
            if (activity != null && Build.VERSION.SDK_INT >= 31) Older.theme(activity, chosen);
        }), button(R.string.back, v -> goBack()));
    }

    private TextView section(int label) {
        TextView t = text(string(label), 13, R.color.faint);
        t.setPadding(0, 0, 0, dp(2));
        return t;
    }

    private CheckBox check(int label, boolean on) {
        CheckBox b = new CheckBox(activity);
        b.setText(string(label));
        b.setTextColor(color(R.color.ink));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setMinHeight(dp(44));
        b.setChecked(on);
        return b;
    }

    private RadioButton radio(int label, int id) {
        RadioButton b = new RadioButton(activity);
        b.setId(id);
        b.setText(string(label));
        b.setTextColor(color(R.color.ink));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setMinHeight(dp(44));
        return b;
    }

    /** A 16:9 picture that takes the whole width its parent gives it. */
    private static final class WideImageView extends ImageView {
        WideImageView(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) width = getSuggestedMinimumWidth();
            int height = Math.max(1, Math.round(width * 9f / 16f));
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    private static final int[] CHECKED_STATE = {android.R.attr.state_checked};

    /** One wallpaper choice: its picture, its name, and a frame that marks the one picked. */
    private final class WallTile extends LinearLayout implements Checkable {
        final ImageView image;
        final TextView label;
        final GradientDrawable frame;
        boolean checked;

        WallTile(int labelId, String name) {
            super(activity);
            setOrientation(VERTICAL);
            setClickable(true);
            setFocusable(true);
            setContentDescription(name);
            setPadding(dp(4), dp(4), dp(4), dp(5));
            frame = new GradientDrawable();
            frame.setColor(color(R.color.back));
            frame.setCornerRadius(dp(10));
            setBackground(frame);
            image = new WideImageView(activity);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setClipToOutline(true);
            GradientDrawable placeholder = new GradientDrawable();
            placeholder.setColor(color(R.color.button));
            placeholder.setCornerRadius(dp(6));
            image.setBackground(placeholder);
            addView(image, new LinearLayout.LayoutParams(-1, -2));
            label = text(name, 12, R.color.ink);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setMinLines(2);
            label.setPadding(0, dp(4), 0, 0);
            addView(label, new LinearLayout.LayoutParams(-1, -2));
            setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName("android.widget.RadioButton");
                    info.setCheckable(true);
                    info.setChecked(checked);
                }
            });
            setChecked(false);
        }

        @Override
        public void setChecked(boolean on) {
            checked = on;
            frame.setStroke(dp(on ? 2 : 1), color(on ? R.color.accent : R.color.bar_line));
            label.setTextColor(color(on ? R.color.ink : R.color.faint));
            label.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            image.setAlpha(on ? 1f : 0.82f);
            refreshDrawableState();
        }

        @Override
        public boolean isChecked() {
            return checked;
        }

        @Override
        public void toggle() {
            setChecked(!checked);
        }

        @Override
        protected int[] onCreateDrawableState(int extraSpace) {
            int[] state = super.onCreateDrawableState(extraSpace + 1);
            if (checked) mergeDrawableStates(state, CHECKED_STATE);
            return state;
        }
    }

    /** The picture of a wallpaper choice, sampled near maxWidth pixels wide; null if it cannot be read. */
    private Bitmap decodeWallpaper(String id, int maxWidth) {
        String asset = FirstBoot.NATIVENT.equals(id) ? "nativent-wallpaper.jpg"
                : FirstBoot.WINDOWS.equals(id) ? "wallpaper-windows-preview.jpg" : "wallpaper-" + id + ".jpg";
        // On a root that already has Windows, preview the real saved stock picture instead of the drawn stand-in.
        File stock = FirstBoot.WINDOWS.equals(id)
                ? new File(kernel.root(), "ProgramData/NativeNT/wallpaper-windows.jpg") : null;
        File file = stock != null && stock.isFile() ? stock : null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        if (file != null) BitmapFactory.decodeFile(file.getPath(), bounds);
        else decodeAsset(asset, bounds);
        int width = bounds.outWidth;
        if (width <= 0) return null;
        int sample = 1;
        while (maxWidth > 0 && width / (sample * 2) >= maxWidth) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return file != null ? BitmapFactory.decodeFile(file.getPath(), opts) : decodeAsset(asset, opts);
    }

    private Bitmap decodeAsset(String name, BitmapFactory.Options opts) {
        try (InputStream in = app.getAssets().open(name)) {
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (IOException | OutOfMemoryError e) {
            return null;
        }
    }

    private void get() {
        boolean tiny = image == WindowsImage.TINY11;
        title(tiny ? R.string.get_title_tiny : R.string.get_title);
        about(tiny ? string(R.string.get_about_tiny, image.version, image.name) : string(R.string.get_about, image.version, image.name));
        if (problem != null) {
            LinearLayout card = card();
            TextView t = text(problem, 15, R.color.warning);
            t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            card.addView(t);
            Button report = button(R.string.help_report, v -> Report.show(activity));
            if (problemIsSpace) row(card, button(R.string.error_space_button, v ->
                    start(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), null)), report);
            else row(card, report);
        }
        Uri here = image.here(app);
        long part = here != null ? 0 : image.part(app);
        int download = tiny ? R.string.get_download_tiny : R.string.get_download;
        if (here != null) {
            option(string(R.string.get_here), string(R.string.get_here_about, WindowsImage.FOLDER, gb(image.size)),
                    mainButton(R.string.get_here_button, v -> begin(here, true)));
        } else if (part > 0) {
            option(string(download), string(R.string.get_part_about, gb(part), gb(image.size)),
                    mainButton(R.string.get_part_button, v -> askForData()));
        } else {
            option(string(download), string(R.string.get_download_about, gb(image.size)),
                    mainButton(R.string.get_download_button, v -> askForData()));
        }
        option(string(tiny ? R.string.get_own_tiny : R.string.get_own), string(R.string.get_own_about),
                button(R.string.get_own_link, v -> {
                    activity.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newRawUri("Windows", Uri.parse(image.url)));
                    toast(tiny ? R.string.link_copied_tiny : R.string.link_copied);
                }), button(R.string.get_own_button, v -> pick()));
        Button change = button(tiny ? R.string.change_windows : R.string.get_change, v -> show(tiny ? Page.CHOICE : Page.LANGUAGE));
        if (kernel.importTar().isFile()) row(col, button(R.string.get_tar, v -> importTar()), change);
        else row(col, change);
    }

    // The three lines of the page at work, and what is behind them.
    private final TextView[] amounts = new TextView[3];
    private final ProgressBar[] bars = new ProgressBar[3];
    private final int[] barAt = new int[3];         // 0..1000 for each step
    private final String[] lineAmount = new String[3];
    private TextView net;  // what is wrong with the connection
    private Button pause, retry;
    private boolean downloads;
    private volatile Flow flow;
    private volatile String amount = "";  // of the download

    private void work() {
        title(R.string.work_title);
        about(string(R.string.work_about));
        int[] names = STEPS;
        LinearLayout card = card();
        for (int i = 0; i < 3; i++) {
            LinearLayout line = new LinearLayout(activity);
            line.setPadding(0, dp(4), 0, 0);
            line.addView(text(string(names[i]), 15, R.color.ink), new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(amounts[i] = text("", 15, R.color.faint));
            bars[i] = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bars[i].setMax(1000);
            bars[i].setProgress(barAt[i]);
            bars[i].setProgressTintList(ColorStateList.valueOf(color(R.color.accent)));
            if (i == 0 && !downloads) continue;
            card.addView(line);
            card.addView(bars[i], new LinearLayout.LayoutParams(-1, -2));
        }
        for (int i = 0; i < 3; i++) {
            if (i < step) {
                bars[i].setProgress(1000);
                amounts[i].setText("✓");
            } else if (i == step && lineAmount[i] != null) {
                amounts[i].setText(i == 0 && flow != null ? lineAmount[i] + flow.speedText() : lineAmount[i]);
            }
        }
        card.addView(net = text("", 15, R.color.warning));
        net.setPadding(0, dp(8), 0, 0);
        net.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        net.setVisibility(View.GONE);
        retry = button(R.string.net_retry, v -> {
            Flow f = flow;
            if (f == null) return;
            if (Flow.metered(activity)) f.paid = true;  // the button says so
            f.now = true;
        });
        retry.setVisibility(View.GONE);
        pause = button(R.string.work_pause, v -> cancel());
        Button cancel = button(R.string.cancel, v -> stop());
        if (downloads) {
            row(col, pause, cancel, retry);  // last: the others stay where they are
            pause.setVisibility(downloading ? View.VISIBLE : View.GONE);
        } else {
            row(col, cancel);
        }
        main.removeCallbacks(watch);
        if (downloads && working) watch.run();
    }

    /** Puts what is known of the work on the lines, for a screen that came back meanwhile. */
    private void paint(int line) {
        for (int i = 0; i < line; i++) {
            bars[i].setProgress(1000);
            amounts[i].setText("✓");
        }
        bars[line].setProgress(barAt[line]);
        String text = lineAmount[line];
        if (text != null) amounts[line].setText(line == 0 && flow != null ? text + flow.speedText() : text);
    }

    /** Nothing calls while nothing comes: this looks by itself. */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (!visible || activity == null || page != Page.WORK || !working) return;
            main.postDelayed(this, 1000);
            Flow f = flow;
            boolean on = downloading && f != null;
            Integer wrong = null;
            boolean costs = false;
            if (on) {
                f.look();
                wrong = f.problem(activity);
                costs = f.stalled() && !f.paid && Flow.metered(activity);
                if (!amount.isEmpty() && amounts[0] != null) amounts[0].setText(amount + f.speedText());
            }
            String say = costs ? string(R.string.metered_about, gb(image.size - image.part(app))) : wrong == null ? "" : string(wrong);
            if (!say.contentEquals(net.getText())) net.setText(say);
            net.setVisibility(say.isEmpty() ? View.GONE : View.VISIBLE);
            retry.setText(string(costs ? R.string.metered_button : R.string.net_retry));
            retry.setVisibility(on && f.stalled() ? View.VISIBLE : View.GONE);
        }
    };

    // ---- What the buttons do ----

    private void askForData() {
        ConnectivityManager net = activity.getSystemService(ConnectivityManager.class);
        metered = false;
        if (net.getActiveNetwork() == null || !net.isActiveNetworkMetered()) {
            begin(null, true);
            return;
        }
        new AlertDialog.Builder(activity).setTitle(string(R.string.metered_title))
                .setMessage(string(R.string.metered_about, gb(image.size - image.part(app))))
                .setPositiveButton(R.string.metered_button, (d, w) -> {
                    metered = true;
                    begin(null, true);
                }).setNegativeButton(R.string.cancel, null).show();
    }

    private boolean metered;  // the user agreed to a connection that may cost money

    private void pick() {
        // Image files have no type of their own that every file manager knows. The chooser opens straight at the file
        // in Download/NativeNT when it is there, else at that folder, so nothing has to be looked for.
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, image.pickStart())
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try {
            activity.startActivityForResult(i, PICK);
        } catch (ActivityNotFoundException e) {
            fail(string(R.string.error_no_chooser), false);
        }
    }

    /** The file the user chose. */
    void picked(Uri file) {
        if (working || page != Page.GET) return;
        long size = WindowsImage.sizeOf(app, file);
        WindowsImage is = WindowsImage.ofSize(size);
        if (is == null) {
            fail(size < 0 ? string(R.string.error_open)
                    : image == WindowsImage.TINY11 ? string(R.string.error_other_tiny, WindowsImage.TINY11.version)
                            : string(R.string.error_other_file, WindowsImage.VERSION), false);
            return;
        }
        if (is == image) {
            begin(file, false);
            return;
        }
        new AlertDialog.Builder(activity).setTitle(string(is == WindowsImage.TINY11 ? R.string.other_file_title_any : R.string.other_file_title, is))
                .setMessage(string(R.string.other_file_about, image, is))
                .setPositiveButton(R.string.install, (d, w) -> {
                    remember(is);
                    begin(file, false);
                }).setNegativeButton(R.string.cancel, null).show();
    }

    private void stop() {
        if (!downloading) {
            cancel();
            return;
        }
        new AlertDialog.Builder(activity).setTitle(string(R.string.discard_title)).setMessage(string(R.string.discard_about))
                .setPositiveButton(R.string.discard_button, (d, w) -> {
                    if (!downloading) return;  // complete by now
                    discard = true;
                    cancel();
                }).setNegativeButton(R.string.back, null).show();
    }

    private void fail(String why, boolean space) {
        problem = why;
        problemIsSpace = space;
        page = Page.GET;
        needsShow = false;
        if (activity != null && visible) show(Page.GET);
        else needsShow = true;
    }

    private long needed() {
        return ROOT + (image.here(app) != null ? 0 : image.size - Math.min(image.size, image.part(app)));
    }

    private long free() {
        return new StatFs(app.getFilesDir().getPath()).getAvailableBytes();
    }

    // ---- The work ----

    /** Ends the work; what was downloaded stays. */
    void cancel() {
        cancelled = true;
        Process p = process;
        if (p != null) p.destroy();
    }

    private volatile boolean downloading;

    /** Installs from this file, or from the image's server if it is null. */
    private void begin(Uri file, boolean ours) {
        long need = ROOT + (file != null ? 0 : image.size - Math.min(image.size, image.part(app)));
        if (need > free()) {
            fail(string(R.string.error_space, gb(need), gb(free())), true);
            return;
        }
        remember(image);
        MainActivity a = activity;
        if (a != null) a.askForNotifications();
        WindowsImage from = image;
        Flow way = new Flow();
        way.paid = metered;
        flow = way;
        amount = "";
        run(file == null, () -> {
            Uri f = file;
            if (f == null) {
                downloading = true;
                f = from.download(app, way, (at, of, waiting) -> {
                    way.at(at);
                    return progress(0, at, of, waiting);
                });
                downloading = false;
                main.post(() -> {
                    if (pause != null) pause.setVisibility(View.GONE);
                });
            }
            try {
                from.check(app, f, (at, of, waiting) -> progress(1, at, of, waiting));
            } catch (WindowsImage.Damaged e) {
                if (ours) WindowsImage.delete(app, f);
                throw e;
            }
            if (file == null) WindowsImage.publish(app, f);
            install(f, edition(f));
            prefs.edit().putString("windows version", from.version).putString("windows language", from.language).apply();
        });
    }

    private String edition(Uri file) throws IOException, InterruptedException {
        for (String line : tool(file, null, "list", "-")) {
            String[] f = line.split("\t", -1);  // index, id, name, language, architecture, build, type
            if (f.length >= 7 && f[1].equals(WindowsImage.EDITION) && f[6].equals("Client") && f[4].equals("12")) return f[0];
        }
        throw new IOException(image == WindowsImage.TINY11 ? string(R.string.error_other_tiny, WindowsImage.TINY11.version)
                : string(R.string.error_other_file, WindowsImage.VERSION));
    }

    private void install(Uri file, String edition) throws IOException, InterruptedException {
        File tmp = fresh();
        long[] total = {0};
        tool(file, line -> {
            if (line.startsWith("total ")) total[0] = Long.parseLong(line.substring(6));
            else if (line.startsWith("done ") && total[0] > 0) progress(2, Long.parseLong(line.substring(5)), total[0], false);
        }, "install", "-", edition, tmp.getAbsolutePath());  // Lite: no Edge, no 32-bit part; the bar adds the 32-bit part later
        kernel.replaceRoot(tmp);
    }

    private long shown;
    private volatile int step, told;  // of STEPS, and how far, in %

    private static final int[] STEPS = {R.string.work_download, R.string.work_check, R.string.work_install};

    /** For the report, and for the next start if the app is ended. `at` is of STEPS, -1 when nothing goes on. */
    private void story(int at, String what) {
        prefs.edit().putInt("setup step", at).putString("setup story", what).apply();
    }

    /** Called by the thread at work, often. */
    private boolean progress(int line, long at, long of, boolean waiting) {
        long now = System.nanoTime();
        if (now - shown > 300e6 || at == of) {
            shown = now;
            int permille = (int) (at * 1000 / of);
            int percent = permille / 10;
            if (line != step || Math.abs(percent - told) >= 5) {
                step = line;
                told = percent;
                story(line, "at " + new String[] {"download", "check", "install"}[line] + ", " + percent + " %, with " + gb(free()) + " of storage left");
            }
            String text = string(R.string.work_amount, gb(at), gb(of));
            main.post(() -> {
                barAt[line] = permille;
                lineAmount[line] = text;
                if (line == 0) amount = text;
                if (!visible || activity == null || page != Page.WORK) return;
                paint(line);
            });
            SessionService.progress(app, percent, waiting ? R.string.work_waiting : STEPS[line]);
        }
        return !cancelled;
    }

    private java.util.List<String> tool(Uri file, Consumer<String> each, String... args) throws IOException, InterruptedException {
        try (ParcelFileDescriptor f = app.getContentResolver().openFileDescriptor(file, "r")) {
            if (f == null) throw new IOException(string(R.string.error_open));
            return Unpacker.run(app, f, p -> {
                process = p;
                return !cancelled;
            }, each, args);
        } catch (java.io.FileNotFoundException | SecurityException e) {
            throw new IOException(string(R.string.error_open) + " " + e.getMessage());
        } finally {
            process = null;
        }
    }

    // ---- A root made on a computer ----

    void importTar() {
        run(false, () -> {
            File tar = kernel.importTar(), tmp = fresh();
            Process p = process = new ProcessBuilder("/system/bin/tar", "-xf", tar.getAbsolutePath(), "-C",
                    tmp.getAbsolutePath()).redirectErrorStream(true).start();
            String out;
            try {
                out = Link.readAll(p.getInputStream());
            } catch (IOException e) {
                out = e.getMessage();
            }
            int code = p.waitFor();
            process = null;
            if (cancelled) throw new InterruptedException();
            if (code != 0) throw new IOException("tar: " + out);
            kernel.replaceRoot(tmp);
            prefs.edit().putString("windows version", "from rootfs.tar").apply();
            if (!tar.delete()) tar.deleteOnExit();
        });
    }

    // ---- Both ----

    private File fresh() throws IOException {
        File tmp = kernel.newRoot();
        Kernel.deleteTree(tmp);
        if (!tmp.mkdirs()) throw new IOException("mkdir " + tmp);
        return tmp;
    }

    private interface Work {
        void run() throws IOException, InterruptedException;
    }

    private void run(boolean download, Work work) {
        if (reinstall) Session.get(app).stop();  // its files are about to go
        working = true;
        active = this;
        completed = false;
        cancelled = discard = false;
        downloads = download;
        problem = null;
        needsShow = false;
        WindowsImage from = image;
        Arrays.fill(barAt, 0);
        Arrays.fill(lineAmount, null);
        amount = "";
        MainActivity a = activity;
        if (a != null) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        SessionService.startSetup(app);
        step = download ? 0 : 1;
        told = 0;
        story(step, "at the start");
        show(Page.WORK);
        new Thread(() -> {
            // The screen may go off once the user is elsewhere; the processor should not.
            PowerManager.WakeLock awake = app.getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, Brand.NAME + ":setup");
            awake.acquire(6 * 3600 * 1000L);
            String why = null;
            boolean space = false, ok = false;
            Exception reason = null;
            try {
                work.run();
                ok = true;
            } catch (InterruptedException e) {
                reason = e;
                if (discard) from.delete(app);
            } catch (WindowsImage.Gone e) {
                reason = e;
                why = string(from == WindowsImage.TINY11 ? R.string.error_gone_tiny : R.string.error_gone);
            } catch (WindowsImage.NoConnection e) {
                reason = e;
                why = string(from == WindowsImage.TINY11 ? R.string.error_connection_tiny : R.string.error_connection);
            } catch (WindowsImage.Damaged e) {
                reason = e;
                why = string(R.string.error_damaged);
            } catch (IOException | RuntimeException e) {
                Log.i(Kernel.TAG, "setup", e);
                reason = e;
                space = free() < 100_000_000;
                why = space ? string(R.string.error_space, gb(ROOT), gb(free())) : string(R.string.error_setup, string(STEPS[step]) + ": " + e.getMessage());
            }
            process = null;
            downloading = false;
            story(-1, ok ? "done" : (reason instanceof InterruptedException ? "stopped by the user " : "stopped by " + reason + " ") + prefs.getString("setup story", ""));
            if (!ok) Kernel.deleteTree(kernel.newRoot());
            awake.release();
            final boolean finished = ok, isSpace = space;
            final String message = why;
            main.post(() -> finishWork(finished, message, isSpace));
        }, "pocketnt-setup").start();
    }

    /** The work ended, here or while the user was elsewhere. */
    private void finishWork(boolean ok, String message, boolean space) {
        working = false;
        SessionService.stop(app);
        MainActivity a = activity;
        if (a != null) a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (ok) {
            active = null;
            completed = true;
            if (visible && a != null && !a.isDestroyed()) {
                openDesktop();
            } else {
                SessionService.tell(app, string(R.string.ready_title));
            }
        } else if (message != null) {
            fail(message, space);
            if (!(visible && a != null)) SessionService.tell(app, message);
        } else {
            problem = null;
            page = Page.GET;
            needsShow = false;
            if (visible && a != null) show(Page.GET);
            else needsShow = true;
        }
    }

    /** Boom: the desktop, as soon as the screen is there to show it. */
    private void openDesktop() {
        if (!completed) return;
        completed = false;
        Runnable d = done;
        done = back = null;
        activity = null;
        visible = false;
        if (d != null) d.run();
    }

    // ---- Small view helpers ----

    private String string(int id, Object... with) {
        Context c = activity;
        return (c != null ? c : app).getString(id, with);
    }

    private static String gb(long bytes) {
        return String.format(Locale.getDefault(), "%.1f GB", bytes / 1e9);
    }

    private void toast(int id) {
        Toast.makeText(activity, id, Toast.LENGTH_SHORT).show();
    }

    private void open(String page) {
        Help.open(activity, page);
    }

    private void start(Intent i, String otherwise) {
        try {
            activity.startActivity(i);
        } catch (ActivityNotFoundException e) {
            if (otherwise != null) Toast.makeText(activity, otherwise, Toast.LENGTH_LONG).show();
        }
    }

    private void title(int id) {
        TextView t = text(string(id), 26, R.color.ink);
        t.setAccessibilityHeading(true);
        col.addView(t);
    }

    private void about(String s) {
        TextView t = text(s, 15, R.color.faint);
        t.setPadding(0, dp(4), 0, dp(12));
        col.addView(t);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(R.color.card));
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(8);
        col.addView(card, lp);
        return card;
    }

    /** A card with a name and a line about it at the left, and its buttons at the right. */
    private void option(String name, String about, Button... buttons) {
        LinearLayout card = card(), words = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView n = text(name, 16, R.color.ink);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        words.addView(n);
        words.addView(text(about, 14, R.color.faint));
        card.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        for (Button b : buttons) add(card, b);
    }

    private void row(LinearLayout to, Button... buttons) {
        LinearLayout row = new LinearLayout(activity);
        for (Button b : buttons) add(row, b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        to.addView(row, lp);
    }

    private void add(LinearLayout to, Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(to.getChildCount() > 0 ? dp(4) : -around(b));
        to.addView(b, lp);
    }

    /** The empty space around a button: 4 dp on most phones, none on Samsung's, where a button moved by it is cut off. */
    private static int around(Button b) {
        Drawable d = b.getBackground();
        int space = d.getOpticalInsets().left;
        if (d instanceof LayerDrawable && ((LayerDrawable) d).getNumberOfLayers() > 0) {  // the space is that of the shape in the ripple
            LayerDrawable all = (LayerDrawable) d;
            space = Math.max(space, all.getLayerInsetLeft(0) + all.getDrawable(0).getOpticalInsets().left);
        }
        return space;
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
        b.setText(string(label));
        b.setAllCaps(false);
        b.setTextColor(color(R.color.ink));
        b.setBackgroundTintList(ColorStateList.valueOf(color(R.color.button)));
        b.setOnClickListener(l);
        return b;
    }

    /** The one most people want. */
    private Button mainButton(int label, View.OnClickListener l) {
        Button b = button(label, l);
        b.setTextColor(color(R.color.on_accent));
        b.setBackgroundTintList(ColorStateList.valueOf(color(R.color.accent)));
        return b;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
