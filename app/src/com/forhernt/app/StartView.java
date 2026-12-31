package com.forhernt.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/**
 * What is seen while the app starts: ForHerNT's white heart with the prompt cut out of it on a black ground.
 * It fades in once, rests without redrawing, and fades away when Windows is ready or the user touches it.
 *
 * The picture is a function of the time alone, in units of its own, the heart's middle at x = 200, y = 217.
 */
final class StartView extends View {
    private static final float MIDDLE = 200, CENTER_Y = 217, SCALE = 3.5f;
    /** The heart's middle in the icon's 108 units; the marks below are the same as ic_launcher_foreground.xml. */
    private static final float ICON_X = 54, ICON_Y = 55.25f;
    private static final float ENTER = 0.75f, SHINE_END = 1.2f, HOLD = 0.65f, FADE = 0.22f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path heart = new Path(), light = new Path();
    private final Shader fill = new LinearGradient(x(30), y(28), x(80), y(84), 0xFFFFFFFF, 0xFFBFBFBF, Shader.TileMode.CLAMP);
    private final boolean moves = ValueAnimator.areAnimatorsEnabled();
    private long since;        // when the first picture was drawn
    private boolean ready;
    private float leaving = -1;  // since when, in seconds

    StartView(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setBackgroundColor(0xFF000000);
        heart.setFillType(Path.FillType.EVEN_ODD);
        heart.moveTo(x(54), y(82));
        heart.cubicTo(x(54), y(82), x(24), y(65), x(24), y(45.5f));
        heart.cubicTo(x(24), y(35.5f), x(32), y(28.5f), x(41), y(28.5f));
        heart.cubicTo(x(47), y(28.5f), x(51.5f), y(31.8f), x(54), y(36.2f));
        heart.cubicTo(x(56.5f), y(31.8f), x(61), y(28.5f), x(67), y(28.5f));
        heart.cubicTo(x(76), y(28.5f), x(84), y(35.5f), x(84), y(45.5f));
        heart.cubicTo(x(84), y(65), x(54), y(82), x(54), y(82));
        heart.close();
        // The prompt mark: a chevron and an underscore, cut out of the heart.
        heart.moveTo(x(44), y(50));
        heart.lineTo(x(52), y(56));
        heart.lineTo(x(44), y(62));
        heart.lineTo(x(41.48f), y(58.64f));
        heart.lineTo(x(45), y(56));
        heart.lineTo(x(41.48f), y(53.36f));
        heart.close();
        heart.moveTo(x(55.5f), y(59.9f));
        heart.lineTo(x(64.5f), y(59.9f));
        heart.lineTo(x(64.5f), y(64.1f));
        heart.lineTo(x(55.5f), y(64.1f));
        heart.close();
        light.moveTo(0, 70);
        light.lineTo(42, 70);
        light.lineTo(-10, 370);
        light.lineTo(-52, 370);
        light.close();
    }

    /** What is behind this can be seen; from any thread. */
    void ready() {
        post(() -> {
            if (ready) return;
            ready = true;
            invalidate();
        });
    }

    private static float x(float icon) {
        return MIDDLE + (icon - ICON_X) * SCALE;
    }

    private static float y(float icon) {
        return CENTER_Y + (icon - ICON_Y) * SCALE;
    }

    /** How far t is from a to b, 0 to 1. */
    private static float part(float t, float a, float b) {
        return Math.max(0, Math.min(1, (t - a) / (b - a)));
    }

    /** The same with a soft start and end. */
    private static float soft(float t, float a, float b) {
        float v = part(t, a, b);
        return v * v * (3 - 2 * v);
    }

    private static float mix(float a, float b, float k) {
        return a + (b - a) * k;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN && leaving < 0) {
            if (since == 0) since = SystemClock.uptimeMillis();
            leaving = seconds();
        }
        invalidate();
        return true;
    }

    private float seconds() {
        return since == 0 ? 0 : (SystemClock.uptimeMillis() - since) / 1000f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (since == 0) since = SystemClock.uptimeMillis();
        float now = seconds();
        if (leaving < 0 && ready && (now >= HOLD || !moves)) leaving = now;
        if (leaving >= 0) {
            float gone = moves ? part(now, leaving, leaving + FADE) : 1;
            setAlpha(1 - gone);
            if (gone >= 1) {
                setAlpha(0);
                post(() -> {
                    if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
                });
                return;
            }
        }
        canvas.drawColor(0xFF000000);
        float t = moves ? now : ENTER;
        float unit = Math.min(getHeight() * .35f, getWidth() * .5f) / 270;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(unit, unit);
        canvas.translate(-MIDDLE, -CENTER_Y);
        drawHeart(canvas, t);
        canvas.restore();
        if (leaving >= 0 || (moves && t < SHINE_END)) postInvalidateOnAnimation();
    }

    private void drawHeart(Canvas c, float t) {
        float pop = soft(t, 0, 0.6f);
        float arrived = 1 - (1 - pop) * (1 - pop) * (1 - pop);
        c.save();
        c.translate(MIDDLE, CENTER_Y - 24 * (1 - arrived));
        float s = mix(1.06f, 1, arrived);
        c.scale(s, s);
        c.translate(-MIDDLE, -CENTER_Y);
        paint.setShader(fill);
        paint.setAlpha(Math.round(255 * soft(t, 0, ENTER)));
        c.drawPath(heart, paint);
        paint.setShader(null);
        paint.setAlpha(255);
        float shine = part(t, 0.35f, SHINE_END);
        if (shine > 0 && shine < 1) {
            c.save();
            c.clipPath(heart);
            c.translate(mix(70, 350, shine), 0);
            paint.setColor(0x99FFFFFF);
            c.drawPath(light, paint);
            c.restore();
        }
        c.restore();
    }
}
