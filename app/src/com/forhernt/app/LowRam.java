package com.forhernt.app;

import android.app.ActivityManager;
import android.content.Context;

/** Phones that are tight on memory: up to 4 GB, or Android's own low-RAM mark. */
final class LowRam {
    // 4 GB phones report a little less than 4 GB of total memory.
    private static final long LIMIT = 4_400L * 1024 * 1024;
    private static volatile Boolean low;

    private LowRam() { }

    static boolean is(Context ctx) {
        Boolean known = low;
        if (known != null) return known;
        boolean value = false;
        try {
            ActivityManager am = ctx.getApplicationContext().getSystemService(ActivityManager.class);
            if (am != null) {
                value = am.isLowRamDevice();
                if (!value) {
                    ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                    am.getMemoryInfo(info);
                    value = info.totalMem > 0 && info.totalMem <= LIMIT;
                }
            }
        } catch (RuntimeException ignored) {
        }
        low = value;
        return value;
    }
}
