package com.forhernt.app;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Programs that are known to work, installed with one tap. Each comes from its maker's own site, in the version that Newest
 * finds, or else in the one that is here; res/raw/get.cmd then installs it inside Windows, in a window the user sees.
 */
final class Programs {
    private static final class Program {
        final String id, name, address, file, exe, sha256;
        final int what;
        final int mb, needs;  // the download, and the space installing takes

        Program(String id, String name, int what, String file, String exe, int mb, int needs, String sha256, String address) {
            this.id = id;
            this.name = name;
            this.what = what;
            this.file = file;
            this.exe = exe;
            this.mb = mb;
            this.needs = needs;
            this.sha256 = sha256;
            this.address = address;
        }
    }

    private static final Program SEVEN_ZIP = new Program("7zip", "7-Zip", R.string.program_archives, SevenZip.FILE, SevenZip.EXE,
            2, 10, SevenZip.SHA256, SevenZip.ADDRESS);

    /** Installer lives in ProgramData and runs inside Windows; not a download handled by get.cmd. */
    private static final Program OFFICE = new Program("office", "Microsoft Office LTSC 2021", R.string.program_office,
            "", "", 4500, 10000, null, "");

    /** Native ARM64 office suite; needs no 32-bit add-on and no activation, so it also runs on Tiny11. */
    private static final Program LIBREOFFICE = new Program("libreoffice", "LibreOffice", R.string.program_office,
            "libreoffice.msi", "LibreOffice/program/soffice.exe", 362, 1500,
            "87def4bd1dd8ad78cd7db9e0e16e0ee0e0035232afbca424668279a959c1e1d0",
            "https://download.documentfoundation.org/libreoffice/stable/26.8.4/win/aarch64/LibreOffice_26.8.4_Win_aarch64.msi");

    private static final Program[] COLLEGE_STOCK = { OFFICE, LIBREOFFICE };
    private static final Program[] COLLEGE_TINY = { LIBREOFFICE };

    private static final Program[] BASICS = {
        new Program("chrome", "Google Chrome", R.string.program_browser, "chrome.msi", "Google/Chrome/Application/chrome.exe",
                171, 1500, null, "https://dl.google.com/dl/chrome/install/googlechromestandaloneenterprise_arm64.msi"),  // the newest: always another one
        new Program("vlc", "VLC", R.string.program_video, "vlc.7z", "VideoLAN/VLC/vlc.exe",
                34, 350, "4c448ca4995bafc4954a4c929bc7dad756eb0a234afc9d58946ad05b8fe51389", "https://download.videolan.org/pub/videolan/vlc/3.0.24/winarm64/vlc-3.0.24-winarm64.7z"),
        new Program("notepadpp", "Notepad++", R.string.program_text, "notepadpp.zip", "Notepad++/notepad++.exe",
                8, 60, "de0c5d1f15ccbdeac05421e1c282cb3d7e2da97bac674efa576d8ace04a5f20b", "https://github.com/notepad-plus-plus/notepad-plus-plus/releases/download/v8.9.9.1/npp.8.9.9.1.portable.arm64.zip"),
        SEVEN_ZIP,
    };

    private static final Program[] EVERYDAY = {
        new Program("everything", "Everything", R.string.program_find, "everything.zip", "Everything/Everything.exe",
                2, 10, "23dca1a64574bf30c9988bbaf5f1d201a0ec7ee9a15e12270ae92a52183cccc8", "https://www.voidtools.com/Everything-1.4.1.1032.ARM64.zip"),
    };

    private final PanelActivity a;
    private final File root;
    private volatile boolean cancelled;

    private Programs(PanelActivity a, File root) {
        this.a = a;
        this.root = root;
    }

    static void show(MainActivity a, File root) {
        new Programs(a, root).show();
    }

    /** The programs in a 32-bit installer. 7-Zip takes them out, and is asked for if it is not there. */
    static void unpack(PanelActivity a, File root, String installer) {
        Programs all = new Programs(a, root);
        Runnable go = () -> a.launch("pntshell.exe\tunpack\t" + installer);
        if (SevenZip.there(root)) go.run();
        else all.ask(SEVEN_ZIP, go);  // the shell installs what was downloaded (shell/files.cpp)
    }

    private boolean has(Program p) {
        if (p == LIBREOFFICE) {
            return new File(root, "Program Files/LibreOffice/program/soffice.exe").isFile()
                    || new File(root, "Program Files (x86)/LibreOffice/program/soffice.exe").isFile();
        }
        if (p == OFFICE) {
            for (String dir : new String[] {"Program Files", "Program Files (x86)"}) {
                for (String folder : new String[] {"root/Office16", "Office16"}) {
                    for (String exe : new String[] {"WINWORD.EXE", "EXCEL.EXE", "POWERPNT.EXE"}) {
                        if (new File(root, dir + "/Microsoft Office/" + folder + "/" + exe).isFile()) return true;
                    }
                }
            }
            return false;
        }
        return new File(root, "Program Files/" + p.exe).isFile();
    }

    private void show() {
        List<CharSequence> rows = new ArrayList<>();
        List<Program> of = new ArrayList<>();  // null for a heading
        boolean tiny = WindowsImage.TINY.equals(a.getSharedPreferences("app", Context.MODE_PRIVATE)
                .getString("windows image", null));
        list(R.string.programs_college, tiny ? COLLEGE_TINY : COLLEGE_STOCK, rows, of);
        list(R.string.programs_basics, BASICS, rows, of);
        list(R.string.programs_everyday, EVERYDAY, rows, of);
        new AlertDialog.Builder(a).setTitle(R.string.bar_programs).setAdapter(new Rows(a, rows, of), (d, i) -> {
            Program p = of.get(i);
            if (p == OFFICE) askOffice();
            else if (p != null) ask(p, null);
        }).setNegativeButton(R.string.close, null).show();
    }

    private void list(int heading, Program[] programs, List<CharSequence> rows, List<Program> of) {
        rows.add(a.getString(heading));
        of.add(null);
        for (Program p : programs) {
            String status;
            if (has(p)) status = a.getString(R.string.program_there);
            else if (p == OFFICE) status = a.getString(R.string.program_office_size);
            else status = a.getString(R.string.program_size, p.mb);
            rows.add(MainActivity.twoLines(a.getString(p.what), p.name + " \u00b7 " + status));
            of.add(p);
        }
    }

    private void askOffice() {
        boolean there = has(OFFICE);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(R.string.program_office_title)
                .setMessage(R.string.program_office_about)
                .setPositiveButton(there ? R.string.program_again : R.string.program_get, (d, w) -> openOffice())
                .setNegativeButton(R.string.cancel, null);
        if (Programs32.missing(a.session.kernel)) b.setNeutralButton(R.string.bar_32, (d, w) -> Programs32.show(a));
        b.show();
    }

    private void openOffice() {
        if (Programs32.missing(a.session.kernel)) {
            new AlertDialog.Builder(a).setTitle(R.string.program_office_title).setMessage(R.string.program_office_32)
                    .setPositiveButton(R.string.bar_32, (d, w) -> Programs32.show(a))
                    .setNegativeButton(R.string.close, null).show();
            return;
        }
        File script = new File(root, "ProgramData/NativeNT/Office/install.ps1");
        if (!script.isFile()) a.session.kernel.updatePrograms();
        if (!script.isFile()) {
            fail(OFFICE, a.getString(R.string.program_office_missing));
            return;
        }
        a.launch("C:\\Windows\\System32\\cmd.exe\t/c\tC:\\Users\\user\\Desktop\\Install Office.bat");
    }

    /** What can be chosen, below headings that cannot. */
    private static final class Rows extends ArrayAdapter<CharSequence> {
        private final List<Program> of;

        Rows(Context ctx, List<CharSequence> rows, List<Program> of) {
            super(ctx, android.R.layout.select_dialog_item, rows);
            this.of = of;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int i) {
            return of.get(i) != null;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int i) {
            return isEnabled(i) ? 0 : 1;
        }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            TextView t = (TextView) super.getView(i, old, parent);
            if (old != null) return t;
            t.setTextSize(18);
            if (isEnabled(i)) return t;
            t.setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setMinHeight(0);
            t.setPadding(t.getPaddingLeft(), t.getPaddingLeft() / 2, t.getPaddingRight(), 0);
            t.setAccessibilityHeading(true);
            return t;
        }
    }

    private void ask(Program p, Runnable then) {
        String from = Newest.host(p.id, p.address);
        new AlertDialog.Builder(a).setTitle(p.name).setMessage(a.getString(R.string.program_about, from, p.mb, p.needs))
                .setPositiveButton(has(p) ? R.string.program_again : R.string.program_get, (d, w) -> get(p, then))
                .setNegativeButton(R.string.cancel, null).show();
    }

    @SuppressWarnings("deprecation")
    private void get(Program p, Runnable then) {
        if (root.getUsableSpace() < (p.needs + p.mb) * 1_000_000L) {
            fail(p, a.getString(R.string.program_space, p.needs + p.mb));
            return;
        }
        ProgressDialog shown = new ProgressDialog(a);
        shown.setTitle(p.name);
        shown.setMessage(a.getString(R.string.program_loading));
        shown.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        shown.setMax(p.mb);
        shown.setProgressNumberFormat("%1d / %2d MB");
        shown.setCancelable(false);
        shown.setButton(AlertDialog.BUTTON_NEGATIVE, a.getString(R.string.cancel), (d, w) -> cancelled = true);
        shown.show();
        cancelled = false;
        Flow flow = new Flow();
        android.os.Handler main = new android.os.Handler(a.getMainLooper());
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (a.isDestroyed() || !shown.isShowing()) return;
                main.postDelayed(this, 1000);
                flow.look();
                Integer wrong = flow.problem(a);
                shown.setMessage(a.getString(wrong != null ? wrong : R.string.program_loading));
            }
        }, 1000);
        new Thread(() -> {
            String wrong = null, line = null;
            try {
                File to = new File(SevenZip.folder(a, root), p.file);
                String first = p == SEVEN_ZIP ? "" : SevenZip.first(a, root, (done, all) -> !cancelled);
                Newest.get(a, p.id, p.address, p.sha256, to, (done, all) -> {
                    flow.at(done);
                    if (all > 0) shown.setMax((int) (all >> 20));
                    shown.setProgress((int) (done >> 20));
                    return !cancelled;
                });
                line = first + SevenZip.install(p.id);
            } catch (IOException e) {
                wrong = String.valueOf(e.getMessage());
            }
            String why = wrong, run = line;
            a.runOnUiThread(() -> {
                if (a.isDestroyed()) return;
                shown.dismiss();
                if (cancelled) return;
                if (why != null) {
                    new AlertDialog.Builder(a).setTitle(a.getString(R.string.program_failed, p.name)).setMessage(why)
                            .setPositiveButton(R.string.net_retry, (d, w) -> get(p, then))
                            .setNegativeButton(R.string.close, null).show();
                    return;
                }
                if (then != null) then.run();
                else a.launch("C:\\Windows\\System32\\cmd.exe\t/c\t" + run);
            });
        }, "pocketnt-program").start();
    }

    private void fail(Program p, String why) {
        new AlertDialog.Builder(a).setTitle(a.getString(R.string.program_failed, p.name)).setMessage(why)
                .setPositiveButton(R.string.close, null).show();
    }
}
