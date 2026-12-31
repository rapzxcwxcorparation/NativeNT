package com.forhernt.app;

/**
 * The one table of touch gestures that turn fingers on the desktop into Windows' input.
 *
 * Thresholds live here so that direct touch, the virtual mouse and a captured trackpad agree on
 * how long a tap is and how far a finger goes before it is a drag. The chords are plain data, no
 * Android types, so a test can read them without a phone. The help and docs follow this table:
 * three fingers tap for Start (or the menu bar, when the user chose that in Display), four for
 * the notification area; three fingers swipe to switch windows or show the desktop, four to snap.
 */
final class Gestures {
    // Windows virtual keys.
    static final int VK_TAB = 0x09, VK_SHIFT = 0x10, VK_MENU = 0x12, VK_LWIN = 0x5B;
    static final int VK_LEFT = 0x25, VK_UP = 0x26, VK_RIGHT = 0x27, VK_DOWN = 0x28;
    static final int VK_D = 0x44, VK_N = 0x4E;

    // Time, in milliseconds, shared by every surface.
    static final long TAP_MS = 300;
    static final long LONG_PRESS_MS = 400;
    static final long TWO_FINGER_LONG_PRESS_MS = 320;
    static final long MULTI_TAP_MS = 380;
    static final long DOUBLE_TAP_MS = 400;
    static final long AWAY_TAP_DELAY_MS = 300;

    // Distances in dp.
    static final float MOUSE_MOVE_SLOP_DP = 3;
    static final float PAD_MOVE_DP = 6;
    static final float MULTI_MOVE_DP = 16;
    static final float MULTI_SWIPE_DP = 48;
    static final float TWO_FINGER_SLOP_DP = 12;
    static final float TWO_FINGER_ZOOM_SLOP_DP = 10;
    static final float PAN_SLOP_DP = 12;

    static final int TAP_NONE = 0, TAP_START = 1, TAP_NOTIFICATIONS = 2, TAP_MENU = 3;

    private static final int[] START = {0, 0, VK_LWIN};
    private static final int[] NOTIFICATIONS = {VK_LWIN, 0, VK_N};

    private Gestures() { }

    /** What a quick tap with this many fingers does. */
    static int tap(int fingers, boolean threeFingerMenu) {
        if (fingers >= 4) return TAP_NOTIFICATIONS;
        if (fingers == 3) return threeFingerMenu ? TAP_MENU : TAP_START;
        return TAP_NONE;
    }

    /** The keys a tap sends: {modifier, extra modifier, key}, or null when the app itself handles it. */
    static int[] tapChord(int tap) {
        if (tap == TAP_START) return START;
        if (tap == TAP_NOTIFICATIONS) return NOTIFICATIONS;
        return null;
    }

    /** What a three- or four-finger swipe sends: {modifier, extra modifier, key}. */
    static int[] swipeChord(int fingers, boolean sidewards, float way) {
        if (fingers >= 4) {
            if (sidewards) return new int[] {VK_LWIN, 0, way < 0 ? VK_LEFT : VK_RIGHT};
            return new int[] {VK_LWIN, 0, way < 0 ? VK_UP : VK_DOWN};
        }
        if (fingers == 3) {
            if (sidewards) return new int[] {VK_MENU, way < 0 ? VK_SHIFT : 0, VK_TAB};
            return new int[] {VK_LWIN, 0, way < 0 ? VK_TAB : VK_D};
        }
        return null;
    }
}
