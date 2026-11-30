package com.winlator.cmod.naruto;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

public class NarutoStyle {

    public static void styleHeaderTitle(TextView tv, float sizeSp, int color) {
        tv.setTextColor(color);
        tv.setTextSize(sizeSp);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        tv.setLetterSpacing(0.05f);
        tv.setShadowLayer(6f, 2f, 2f, Color.argb(200, 0, 0, 0));
    }

    public static void styleMenuTitle(TextView tv, float sizeSp, int color) {
        tv.setTextColor(color);
        tv.setTextSize(sizeSp);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        tv.setLetterSpacing(0.04f);
        tv.setShadowLayer(5f, 2f, 2f, Color.argb(180, 0, 0, 0));
    }

    public static TextView createKanjiSeal(Context ctx, String kanji, int bgColor) {
        TextView tv = new TextView(ctx);
        tv.setText(kanji);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(createSealDrawable(bgColor));
        return tv;
    }

    public static Drawable createSealDrawable(final int bgColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                p.setStyle(Paint.Style.FILL);
                p.setColor(bgColor);
                canvas.drawRoundRect(new RectF(r), 6f, 6f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f);
                p.setColor(Color.argb(140, 255, 255, 255));
                canvas.drawRoundRect(new RectF(r.left + 2, r.top + 2, r.right - 2, r.bottom - 2), 4f, 4f, p);
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static Drawable createSkewTagDrawable(final int fillColor, final int strokeColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float skew = Math.min(18f, r.height() * 0.35f);
                Path path = new Path();
                path.moveTo(r.left + skew, r.top + 1);
                path.lineTo(r.right - 1, r.top + 1);
                path.lineTo(r.right - skew, r.bottom - 1);
                path.lineTo(r.left + 1, r.bottom - 1);
                path.close();

                if (Color.alpha(fillColor) > 0) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(fillColor);
                    canvas.drawPath(path, p);
                }
                if (Color.alpha(strokeColor) > 0) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.2f);
                    p.setColor(strokeColor);
                    canvas.drawPath(path, p);
                }
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static Drawable createBrushDrawable(final int accentColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float w = r.width();
                float h = r.height();
                if (w <= 0 || h <= 0) return;

                int cStart = Color.argb(235, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
                int cMid = Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
                int cEnd = Color.argb(0, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));

                p.setShader(new LinearGradient(0, 0, w, 0,
                        new int[]{cStart, cMid, cEnd},
                        new float[]{0f, 0.65f, 1f},
                        Shader.TileMode.CLAMP));
                p.setStyle(Paint.Style.FILL);

                Path path = new Path();
                path.moveTo(0f, h * 0.10f);
                path.lineTo(w * 0.88f, h * 0.04f);
                path.lineTo(w * 0.98f, h * 0.24f);
                path.lineTo(w * 0.84f, h * 0.38f);
                path.lineTo(w * 0.99f, h * 0.56f);
                path.lineTo(w * 0.82f, h * 0.72f);
                path.lineTo(w * 0.94f, h * 0.90f);
                path.lineTo(0f, h * 0.94f);
                path.lineTo(w * 0.02f, h * 0.50f);
                path.close();
                canvas.drawPath(path, p);

                p.setShader(null);
                p.setColor(Color.argb(90, 255, 255, 255));
                canvas.drawRect(0, h * 0.14f, w * 0.45f, h * 0.18f, p);
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static Drawable createOvalRingDrawable(final int ringColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float w = r.width();
                float h = r.height();
                if (w <= 0 || h <= 0) return;

                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(Math.max(4f, h * 0.09f));
                p.setColor(ringColor);

                canvas.save();
                canvas.rotate(-4f, w / 2f, h / 2f);
                RectF oval = new RectF(4f, 4f, w - 4f, h - 4f);
                canvas.drawArc(oval, 15f, 325f, false, p);
                p.setStrokeWidth(Math.max(2f, h * 0.045f));
                p.setAlpha(150);
                canvas.drawArc(new RectF(7f, 6f, w - 7f, h - 6f), 190f, 120f, false, p);
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static class NinjaStageView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int topColor = Color.parseColor("#3D1E08");
        private int midColor = Color.parseColor("#180C06");
        private int accentColor = Color.parseColor("#FF7A1A");
        private boolean active = true;

        private static final int SPARK_COUNT = 18;
        private final float[] sx = new float[SPARK_COUNT];
        private final float[] sy = new float[SPARK_COUNT];
        private final float[] speed = new float[SPARK_COUNT];
        private final float[] radius = new float[SPARK_COUNT];
        private long lastFrame = 0;

        public NinjaStageView(Context context) {
            super(context);
            Random rnd = new Random(42);
            for (int i = 0; i < SPARK_COUNT; i++) {
                sx[i] = rnd.nextFloat();
                sy[i] = rnd.nextFloat();
                speed[i] = 0.04f + rnd.nextFloat() * 0.08f;
                radius[i] = 2.5f + rnd.nextFloat() * 4.5f;
            }
        }

        public void setThemeColors(int topHex, int midHex, int accentHex) {
            this.topColor = topHex;
            this.midColor = midHex;
            this.accentColor = accentHex;
            invalidate();
        }

        public void setActive(boolean active) {
            this.active = active;
            if (active) invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            bgPaint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{topColor, midColor, Color.parseColor("#08070B")},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, bgPaint);

            float cx = w * 0.52f;
            float cy = h * 0.34f;
            float glowR = Math.max(w, h) * 0.45f;
            bgPaint.setShader(new RadialGradient(cx, cy, glowR,
                    Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, glowR, bgPaint);
            bgPaint.setShader(null);

            long now = SystemClock.uptimeMillis();
            float dt = lastFrame == 0 ? 0.03f : Math.min(0.08f, (now - lastFrame) / 1000f);
            lastFrame = now;

            // Chakra floor ellipse under stage
            float floorY = h * 0.45f;
            float pulse = 0.92f + 0.08f * (float) Math.sin(now / 700.0);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setColor(Color.argb(90, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
            ringPaint.setStrokeWidth(3f);
            float rw = w * 0.38f * pulse;
            float rh = h * 0.045f * pulse;
            canvas.drawOval(new RectF(cx - rw, floorY - rh, cx + rw, floorY + rh), ringPaint);

            ringPaint.setColor(Color.argb(45, 255, 255, 255));
            ringPaint.setStrokeWidth(1.5f);
            canvas.drawOval(new RectF(cx - rw * 0.68f, floorY - rh * 0.68f, cx + rw * 0.68f, floorY + rh * 0.68f), ringPaint);

            // Floating ninja embers
            sparkPaint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < SPARK_COUNT; i++) {
                sy[i] -= speed[i] * dt;
                if (sy[i] < 0.05f) sy[i] = 0.95f;
                int alpha = (int) (170 * Math.sin(sy[i] * Math.PI));
                sparkPaint.setColor(Color.argb(Math.max(20, alpha), Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
                canvas.drawCircle(sx[i] * w, sy[i] * h, radius[i], sparkPaint);
            }

            if (active) {
                postInvalidateDelayed(33);
            }
        }
    }
  }
