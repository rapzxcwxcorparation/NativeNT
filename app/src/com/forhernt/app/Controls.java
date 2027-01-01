package com.forhernt.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The one place that knows the preferences of the on-screen controls: their names, their defaults,
 * the old ones that are read differently now, and how to put them all back.
 *
 * Classes of the controls ask this instead of opening the preferences file themselves, so that a
 * default lives in one place and Reset touch controls can reach every key but the display's own.
 */
final class Controls {
    private static final String FILE = "app";
    private static final int VERSION = 1;
    private static final String VERSION_KEY = "controls version";

    private static final String KEYBOARD_CONTROLS = "keyboard controls";
    private static final String MOUSE_CONTROLS = "mouse controls";
    private static final String MOUSE_MODE = "mouse mode";
    private static final String CAPTURE = "capture";
    private static final String POINTER_SIZE = "pointer size";
    private static final String KEYBOARD_BUTTON = "keyboard button";
    private static final String KEYBOARD_BUTTON_X = "keyboard button x";
    private static final String KEYBOARD_BUTTON_Y = "keyboard button y";
    private static final String KEYBOARD_BACK = "keyboard back";
    private static final String KNOWS_BAR = "knows the bar";
    private static final String DOCK_SHOWN = "dock shown";
    private static final String DOCK_FOLDED = "dock folded";
    private static final String DOCK_X = "dock x";
    private static final String DOCK_Y = "dock y";
    private static final String SCREEN_KEYS = "screen keys";
    private static final String SCREEN_KEYS_SHOWN = "screen keys shown";
    private static final String THREE_FINGER_MENU = "three_finger_menu";
    private static final String ZOOM = "display_zoom";
    private static final String PREFERRED_BUILT_IN = "prefer built in keyboard";
    private static final String KEYBOARD_THEME = "keyboard theme";
    private static final String KEYBOARD_MODE = "keyboard mode";
    private static final String KEYBOARD_SEPARATE = "keyboard separate";
    private static final String KEYBOARD_LIFT = "keyboard lift";
    private static final String KEYBOARD_SIZE = "keyboard size";
    private static final String KEYBOARD_COLLAPSED = "keyboard collapsed";
    private static final String KEYBOARD_X = "keyboard x";
    private static final String KEYBOARD_Y = "keyboard y";
    private static final String KEYBOARD_STYLE = "keyboard style";
    private static final String KEYBOARD_AUTO_PORTRAIT = "portrait soft keyboard";
    private static final String EXTERNAL_KEYBOARD_SHARE = "external keyboard share";
    private static final String EXTERNAL_KEYBOARD_SAFE_LEFT = "external keyboard safe left";
    private static final String CAMERA_FRONT = "camera front";
    private static final String CAMERA_TORCH = "camera torch";

    static final float KEYBOARD_SIZE_MIN = 0.5f, KEYBOARD_SIZE_MAX = 1f, KEYBOARD_SIZE_DEFAULT = 0.82f;
    private static final float KEYBOARD_STYLE_COMPACT = 2f;

    private static final String[] ALL = {
            KEYBOARD_CONTROLS, MOUSE_CONTROLS, MOUSE_MODE, CAPTURE, POINTER_SIZE,
            KEYBOARD_BUTTON, KEYBOARD_BUTTON_X, KEYBOARD_BUTTON_Y, KEYBOARD_BACK, KNOWS_BAR,
            DOCK_SHOWN, DOCK_FOLDED, DOCK_X, DOCK_Y, SCREEN_KEYS, SCREEN_KEYS_SHOWN,
            THREE_FINGER_MENU, ZOOM, PREFERRED_BUILT_IN, KEYBOARD_THEME, KEYBOARD_MODE,
            KEYBOARD_SEPARATE, KEYBOARD_LIFT, KEYBOARD_SIZE, KEYBOARD_COLLAPSED, KEYBOARD_X, KEYBOARD_Y,
            KEYBOARD_STYLE, KEYBOARD_AUTO_PORTRAIT, EXTERNAL_KEYBOARD_SHARE, EXTERNAL_KEYBOARD_SAFE_LEFT,
            CAMERA_FRONT, CAMERA_TORCH,
    };

    private final SharedPreferences prefs;

    private Controls(Context ctx) {
        prefs = ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
        migrate();
    }

    static Controls of(Context ctx) {
        return new Controls(ctx);
    }

    /** Moves what older versions kept in another shape to the one of now. Runs once per version. */
    private void migrate() {
        int version = prefs.getInt(VERSION_KEY, 0);
        if (version < 1 && prefs.getFloat(KEYBOARD_STYLE, 0f) < KEYBOARD_STYLE_COMPACT) {
            // 0.5.8 and earlier: move to the smaller, clear-bottom keyboard once.
            prefs.edit()
                    .putFloat(KEYBOARD_X, 0.5f)
                    .putFloat(KEYBOARD_Y, 1f)
                    .putFloat(KEYBOARD_SIZE, KEYBOARD_SIZE_DEFAULT)
                    .putFloat(KEYBOARD_STYLE, KEYBOARD_STYLE_COMPACT)
                    .apply();
        }
        if (version < VERSION) prefs.edit().putInt(VERSION_KEY, VERSION).apply();
    }

    /** Puts every control preference back to its default, and keeps the one-time keyboard move done. */
    void reset() {
        SharedPreferences.Editor e = prefs.edit();
        for (String key : ALL) e.remove(key);
        e.remove(VERSION_KEY).apply();
        migrate();
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    // ---- Master switches and the virtual mouse ----

    boolean keyboardControls() {
        return prefs.getBoolean(KEYBOARD_CONTROLS, true);
    }

    boolean mouseControls() {
        return prefs.getBoolean(MOUSE_CONTROLS, true);
    }

    void setControls(boolean keyboard, boolean mouse) {
        prefs.edit().putBoolean(KEYBOARD_CONTROLS, keyboard).putBoolean(MOUSE_CONTROLS, mouse).apply();
    }

    boolean mouseMode() {
        return prefs.getBoolean(MOUSE_MODE, false);
    }

    void setMouseMode(boolean on) {
        prefs.edit().putBoolean(MOUSE_MODE, on).apply();
    }

    boolean capture() {
        return prefs.getBoolean(CAPTURE, false);
    }

    void setCapture(boolean on) {
        prefs.edit().putBoolean(CAPTURE, on).apply();
    }

    int pointerSize() {
        int size = prefs.getInt(POINTER_SIZE, 100);
        return size > 0 ? size : 100;
    }

    void setPointerSize(int percent) {
        prefs.edit().putInt(POINTER_SIZE, percent).apply();
    }

    // ---- Keyboard button and keyboard choices ----

    boolean keyboardButton() {
        return prefs.getBoolean(KEYBOARD_BUTTON, false);
    }

    void setKeyboardButton(boolean on) {
        prefs.edit().putBoolean(KEYBOARD_BUTTON, on).apply();
    }

    boolean hasKeyboardButtonX() {
        return prefs.contains(KEYBOARD_BUTTON_X);
    }

    boolean hasKeyboardButtonY() {
        return prefs.contains(KEYBOARD_BUTTON_Y);
    }

    float keyboardButtonX() {
        return prefs.getFloat(KEYBOARD_BUTTON_X, 1f);
    }

    float keyboardButtonY() {
        return prefs.getFloat(KEYBOARD_BUTTON_Y, 1f);
    }

    void setKeyboardButtonPosition(float x, float y) {
        prefs.edit().putFloat(KEYBOARD_BUTTON_X, x).putFloat(KEYBOARD_BUTTON_Y, y).apply();
    }

    boolean keyboardBack() {
        return prefs.getBoolean(KEYBOARD_BACK, false);
    }

    void setKeyboardBack(boolean on) {
        prefs.edit().putBoolean(KEYBOARD_BACK, on).apply();
    }

    boolean knowsBar() {
        return prefs.getBoolean(KNOWS_BAR, false);
    }

    void setKnowsBar(boolean on) {
        prefs.edit().putBoolean(KNOWS_BAR, on).apply();
    }

    /** Android's keyboard is the human default; the full PC keyboard is there when asked for. */
    boolean preferredBuiltIn() {
        return prefs.getBoolean(PREFERRED_BUILT_IN, false);
    }

    void setPreferredBuiltIn(boolean on) {
        prefs.edit().putBoolean(PREFERRED_BUILT_IN, on).apply();
    }

    // ---- Floating Windows keyboard ----

    int keyboardTheme() {
        return prefs.getInt(KEYBOARD_THEME, 0);
    }

    int keyboardMode() {
        return prefs.getInt(KEYBOARD_MODE, 0);
    }

    void setKeyboardMode(int mode) {
        prefs.edit().putInt(KEYBOARD_MODE, mode).apply();
    }

    /** Whether the built-in keyboard gets its own pane below Windows instead of floating over it. */
    boolean keyboardSeparate() {
        return prefs.getBoolean(KEYBOARD_SEPARATE, false);
    }

    void setKeyboardSeparate(boolean on) {
        prefs.edit().putBoolean(KEYBOARD_SEPARATE, on).apply();
    }

    float keyboardSize() {
        float size = prefs.getFloat(KEYBOARD_SIZE, KEYBOARD_SIZE_DEFAULT);
        return Math.max(KEYBOARD_SIZE_MIN, Math.min(KEYBOARD_SIZE_MAX, size));
    }

    void setKeyboardSize(float size) {
        prefs.edit().putFloat(KEYBOARD_SIZE, Math.max(KEYBOARD_SIZE_MIN, Math.min(KEYBOARD_SIZE_MAX, size))).apply();
    }

    boolean keyboardCollapsed() {
        return prefs.getBoolean(KEYBOARD_COLLAPSED, false);
    }

    void setKeyboardCollapsed(boolean collapsed) {
        prefs.edit().putBoolean(KEYBOARD_COLLAPSED, collapsed).apply();
    }

    float keyboardX() {
        return clamp01(prefs.getFloat(KEYBOARD_X, 0.5f));
    }

    /** Where the keyboard was last put down; 1 is the bottom, as in the old lift preference. */
    float keyboardY() {
        if (prefs.contains(KEYBOARD_Y)) return clamp01(prefs.getFloat(KEYBOARD_Y, 1f));
        return 1f - clamp01(prefs.getFloat(KEYBOARD_LIFT, 0f));
    }

    void setKeyboardPosition(float x, float y) {
        prefs.edit().putFloat(KEYBOARD_X, clamp01(x)).putFloat(KEYBOARD_Y, clamp01(y)).apply();
    }

    boolean portraitSoftKeyboard() {
        return prefs.getBoolean(KEYBOARD_AUTO_PORTRAIT, false);
    }

    // ---- The mouse dock, keys on the screen and the external touchpad keyboard ----

    boolean dockShown() {
        return prefs.getBoolean(DOCK_SHOWN, true);
    }

    void setDockShown(boolean on) {
        prefs.edit().putBoolean(DOCK_SHOWN, on).apply();
    }

    boolean dockFolded() {
        return prefs.getBoolean(DOCK_FOLDED, false);
    }

    float dockX() {
        return clamp01(prefs.getFloat(DOCK_X, 0.5f));
    }

    float dockY() {
        return clamp01(prefs.getFloat(DOCK_Y, 0.9f));
    }

    void setDockState(boolean folded, float x, float y) {
        prefs.edit().putBoolean(DOCK_FOLDED, folded).putFloat(DOCK_X, clamp01(x)).putFloat(DOCK_Y, clamp01(y)).apply();
    }

    String screenKeys() {
        return prefs.getString(SCREEN_KEYS, "");
    }

    void setScreenKeys(String value) {
        prefs.edit().putString(SCREEN_KEYS, value).apply();
    }

    boolean screenKeysShown() {
        return prefs.getBoolean(SCREEN_KEYS_SHOWN, false);
    }

    void setScreenKeysShown(boolean on) {
        prefs.edit().putBoolean(SCREEN_KEYS_SHOWN, on).apply();
    }

    float externalKeyboardShare() {
        float share = prefs.getFloat(EXTERNAL_KEYBOARD_SHARE, 0.71f);
        return Math.max(0.54f, Math.min(0.80f, share));
    }

    void setExternalKeyboardShare(float share) {
        prefs.edit().putFloat(EXTERNAL_KEYBOARD_SHARE, Math.max(0.54f, Math.min(0.80f, share))).apply();
    }

    boolean externalKeyboardSafeLeft() {
        return prefs.getBoolean(EXTERNAL_KEYBOARD_SAFE_LEFT, true);
    }

    // ---- The phone camera Windows programs see ----

    /** The front camera is the default, as it is the one a video call wants. */
    boolean cameraFront() {
        return prefs.getBoolean(CAMERA_FRONT, true);
    }

    void setCameraFront(boolean on) {
        prefs.edit().putBoolean(CAMERA_FRONT, on).apply();
    }

    boolean cameraTorch() {
        return prefs.getBoolean(CAMERA_TORCH, false);
    }

    void setCameraTorch(boolean on) {
        prefs.edit().putBoolean(CAMERA_TORCH, on).apply();
    }

    // ---- Gestures ----

    /** Whether a three-finger tap opens the menu bar instead of Start. */
    boolean threeFingerMenu() {
        return prefs.getBoolean(THREE_FINGER_MENU, false);
    }

    void setThreeFingerMenu(boolean on) {
        prefs.edit().putBoolean(THREE_FINGER_MENU, on).apply();
    }

    /** Whether two fingers zoom the picture. They scroll in any case. */
    boolean zoom() {
        return prefs.getBoolean(ZOOM, true);
    }

    void setZoom(boolean on) {
        prefs.edit().putBoolean(ZOOM, on).apply();
    }
}
