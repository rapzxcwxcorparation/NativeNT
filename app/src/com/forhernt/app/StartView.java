package com.forhernt.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/**
 * The app's opening: NativeNT's heart inside a fine instrument ring, the wordmark and a quiet loading line
 * on pure black. It draws a fixed timeline with no allocations, rests once started and fades away when the
 * desktop is there or the user touches it. While Tiny11 programs are installed before the desktop opens,
 * a status line names the program and a pulse runs along the loading line.
 */
final class StartView extends View {
    private static final float STILL = 1.30f, WORD_AT = 0.26f, WORD_END = 0.94f;
    private static final float SHINE_START = 0.30f, SHINE_END = 1.28f;
    private static final float READY_HOLD = 0.55f, FADE = 0.36f;
    private static final float RING = 110f;
    private static final String NAME = "NativeNT";

    private final Paint heartPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wordPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint statusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path heart = new Path(), light = new Path();
    private final RectF ringRect = new RectF(-RING, -RING, RING, RING);
    private final Shader fill = new LinearGradient(-86, -84, 86, 84, 0xFFFFFFFF, 0xFFB6B6B6, Shader.TileMode.CLAMP);
    private final boolean moves = ValueAnimator.areAnimatorsEnabled();

    private long since;        // when the first picture was drawn
    private boolean ready;
    private float leaving = -1;  // seconds on the timeline
    private String status;       // what the first-start installer is doing, null when not installing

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
        // The prompt mark: a chevron and an underscore cut out of the heart.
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
        // The shine that crosses the heart, in the same coordinates.
        light.moveTo(-64, 98);
        light.lineTo(-25, 98);
        light.lineTo(40, -98);
        light.lineTo(1, -98);
        light.close();

        heartPaint.setShader(fill);
        shimmerPaint.setColor(0xA6FFFFFF);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(1.05f);
        ringPaint.setColor(0xFFFFFFFF);
        wordPaint.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        wordPaint.setTextSize(17.5f);
        wordPaint.setLetterSpacing(0.26f);
        wordPaint.setColor(0xFFFFFFFF);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(1.4f);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setColor(0xFFFFFFFF);
        statusPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        statusPaint.setTextSize(14f);
        statusPaint.setTextAlign(Paint.Align.CENTER);
        statusPaint.setLetterSpacing(0.02f);
        statusPaint.setColor(0xFFFFFFFF);
    }

    /** What is behind this can be seen; from any thread. */
    void ready() {
        post(() -> {
            if (ready) return;
            ready = true;
            invalidate();
        });
    }

    /** The install step shown under the loading line; null clears it. From any thread. */
    void status(String text) {
        post(() -> {
            if (text == null ? status == null : text.equals(status)) return;
            status = text;
            invalidate();
        });
    }

    private static float x(float icon) {
        return (icon - 54f) * 3.2f;
    }

    private static float y(float icon) {
        return (icon - 55.25f) * 3.2f;
    }

    private static float part(float t, float a, float b) {
        return Math.max(0, Math.min(1, (t - a) / (b - a)));
    }

    private static float soft(float t, float a, float b) {
        float v = part(t, a, b);
        return v * v * (3 - 2 * v);
    }

    private static float mix(float a, float b, float k) {
        return a + (b - a) * k;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (leaving >= 0) return false;
        if (status != null) return true;  // keep the install progress in view and swallow the touch
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (since == 0) since = SystemClock.uptimeMillis();
            leaving = Math.min(seconds(), 0.9f);
            invalidate();
        }
        return true;
    }

    private float seconds() {
        return since == 0 ? 0 : (SystemClock.uptimeMillis() - since) / 1000f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (since == 0) since = SystemClock.uptimeMillis();
        float now = seconds();
        if (leaving < 0 && ready && (now >= READY_HOLD || !moves)) leaving = now;
        if (leaving >= 0) {
            float gone = moves ? part(now, leaving, leaving + FADE) : 1;
            setAlpha(1 - gone);
            if (gone >= 1) {
                setAlpha(0);
                setVisibility(GONE);
                post(() -> {
                    if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
                });
                return;
            }
            postInvalidateOnAnimation();
        }

        canvas.drawColor(0xFF000000);
        float t = moves ? now : STILL;
        float unit = Math.min(getWidth(), getHeight()) / 560f;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        canvas.save();
        if (leaving >= 0) {
            float gone = moves ? part(now, leaving, leaving + FADE) : 1;
            float s = 1f - 0.035f * gone * gone;
            canvas.scale(s, s, cx, cy);
        }
        canvas.translate(cx, cy - 3f * unit);
        canvas.scale(unit, unit);

        drawMark(canvas, t);
        drawWord(canvas, t);
        drawLine(canvas, t);
        drawStatus(canvas, t);
        canvas.restore();

        // The short opening moves, and the line pulses while chosen programs install; otherwise rest until Windows is ready or touched.
        if (leaving < 0 && moves && (t < SHINE_END || status != null)) postInvalidateOnAnimation();
    }

    private void drawMark(Canvas canvas, float t) {
        float arrived = soft(t, 0, 0.78f);
        float alpha = soft(t, 0, 0.42f);
        canvas.save();
        canvas.translate(0, -28f);

        // A thin instrument ring with two brighter arcs.
        float rot = mix(-24, 8, arrived);
        ringPaint.setAlpha(Math.round(42 * alpha));
        canvas.drawCircle(0, 0, RING, ringPaint);
        canvas.save();
        canvas.rotate(rot);
        ringPaint.setAlpha(Math.round(150 * alpha));
        canvas.drawArc(ringRect, -52, 68, false, ringPaint);
        ringPaint.setAlpha(Math.round(96 * alpha));
        canvas.drawArc(ringRect, 142, 46, false, ringPaint);
        canvas.restore();

        // The heart rises and settles; a soft mirror shine passes over it.
        float rise = 1 - arrived;
        float scale = mix(0.84f, 1f, arrived);
        canvas.translate(0, 26f * rise * rise * rise);
        canvas.scale(scale, scale);
        int heartAlpha = Math.round(255 * alpha);
        heartPaint.setAlpha(heartAlpha);
        canvas.drawPath(heart, heartPaint);
        float shine = part(t, SHINE_START, SHINE_END);
        if (shine > 0 && shine < 1) {
            canvas.save();
            canvas.clipPath(heart);
            canvas.translate(mix(-190, 190, shine), 0);
            shimmerPaint.setAlpha(Math.round(166 * (1 - Math.abs(shine * 2 - 1))));
            canvas.drawPath(light, shimmerPaint);
            canvas.restore();
        }
        canvas.restore();
    }

    private void drawWord(Canvas canvas, float t) {
        float a = soft(t, WORD_AT, WORD_END);
        float rise = 1 - soft(t, WORD_AT, WORD_END);
        wordPaint.setAlpha(Math.round(236 * a));
        float width = wordPaint.measureText(NAME);
        canvas.drawText(NAME, -width / 2f, 128f + 7f * rise * rise, wordPaint);
    }

    private void drawLine(Canvas canvas, float t) {
        float a = soft(t, 0.40f, 1.05f);
        float half = 54f;
        linePaint.setAlpha(Math.round(36 * a));
        canvas.drawLine(-half, 148f, half, 148f, linePaint);
        if (a <= 0) return;
        linePaint.setAlpha(Math.round(198 * a));
        if (status != null) {
            // A short pulse runs along the track while the chosen programs are downloaded and installed.
            float span = 34f;
            float phase = (t * 0.55f) % 1f;
            float from = -half + (2f * half - span) * phase;
            canvas.drawLine(from, 148f, from + span, 148f, linePaint);
            return;
        }
        float target = ready ? 1f : 0.74f;
        float done = soft(t, 0.38f, 1.12f) * target;
        if (done <= 0) return;
        canvas.drawLine(-half, 148f, -half + 2f * half * done, 148f, linePaint);
    }

    private void drawStatus(Canvas canvas, float t) {
        if (status == null) return;
        statusPaint.setAlpha(Math.round(198 * soft(t, 0.25f, 0.9f)));
        canvas.drawText(status, 0, 181f, statusPaint);
    }
}
