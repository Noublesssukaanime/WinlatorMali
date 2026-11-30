package com.winlator.cmod.naruto;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Random;

public class NarutoStyle {

    public static void styleHeaderTitle(TextView tv, float sizeSp, int color) {
        tv.setTextColor(color);
        tv.setTextSize(sizeSp);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        tv.setLetterSpacing(0.05f);
        tv.setShadowLayer(7f, 2.5f, 2.5f, Color.argb(220, 0, 0, 0));
    }

    public static void styleMenuTitle(TextView tv, float sizeSp, int color) {
        tv.setTextColor(color);
        tv.setTextSize(sizeSp);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        tv.setLetterSpacing(0.04f);
        tv.setShadowLayer(6f, 2f, 2f, Color.argb(200, 0, 0, 0));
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
                p.setStrokeWidth(2.2f);
                p.setColor(Color.argb(175, 255, 255, 255));
                canvas.drawRoundRect(new RectF(r.left + 2.5f, r.top + 2.5f, r.right - 2.5f, r.bottom - 2.5f), 4f, 4f, p);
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
                    p.setStrokeWidth(2.4f);
                    p.setColor(strokeColor);
                    canvas.drawPath(path, p);
                }
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Shinobi box stamp drawable for ON / OFF toggles.
     */
    public static Drawable createStampDrawable(final int fillColor, final int borderColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float w = r.width();
                float h = r.height();
                if (w <= 0 || h <= 0) return;

                RectF outer = new RectF(r.left + 2f, r.top + 2f, r.right - 2f, r.bottom - 2f);
                RectF inner = new RectF(r.left + 5f, r.top + 5f, r.right - 5f, r.bottom - 5f);

                p.setStyle(Paint.Style.FILL);
                p.setColor(fillColor);
                canvas.drawRoundRect(outer, 4f, 4f, p);

                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.6f);
                p.setColor(borderColor);
                canvas.drawRoundRect(outer, 4f, 4f, p);

                p.setStrokeWidth(1.2f);
                p.setAlpha(135);
                canvas.drawRoundRect(inner, 2f, 2f, p);
                p.setAlpha(255);
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Full expressive Shadow-style ink brush stroke for active menu rows & headers.
     */
    public static Drawable createBrushDrawable(final int accentColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float w = r.width();
                float h = r.height();
                if (w <= 0 || h <= 0) return;

                int red = Color.red(accentColor);
                int green = Color.green(accentColor);
                int blue = Color.blue(accentColor);

                int cDark = Color.argb(245, Math.max(0, red - 30), Math.max(0, green - 30), Math.max(0, blue - 30));
                int cMain = Color.argb(240, red, green, blue);
                int cFade = Color.argb(115, red, green, blue);
                int cEnd = Color.argb(0, red, green, blue);

                p.setShader(new LinearGradient(0, 0, w, 0,
                        new int[]{cDark, cMain, cFade, cEnd},
                        new float[]{0f, 0.56f, 0.84f, 1f},
                        Shader.TileMode.CLAMP));
                p.setStyle(Paint.Style.FILL);

                Path path = new Path();
                path.moveTo(w * 0.015f, h * 0.06f);
                path.lineTo(w * 0.90f, h * 0.02f);
                path.lineTo(w * 0.99f, h * 0.16f);
                path.lineTo(w * 0.87f, h * 0.28f);
                path.lineTo(w * 0.98f, h * 0.44f);
                path.lineTo(w * 0.85f, h * 0.58f);
                path.lineTo(w * 0.97f, h * 0.74f);
                path.lineTo(w * 0.83f, h * 0.88f);
                path.lineTo(w * 0.92f, h * 0.96f);
                path.lineTo(w * 0.01f, h * 0.95f);
                path.lineTo(w * 0.035f, h * 0.66f);
                path.lineTo(0f, h * 0.45f);
                path.lineTo(w * 0.03f, h * 0.22f);
                path.close();
                canvas.drawPath(path, p);

                // Bold ink edge & top highlight streak
                p.setShader(null);
                p.setColor(Color.argb(120, 255, 255, 255));
                canvas.drawRect(w * 0.02f, h * 0.10f, w * 0.58f, h * 0.15f, p);

                p.setColor(Color.argb(110, 0, 0, 0));
                canvas.drawRect(w * 0.02f, h * 0.88f, w * 0.74f, h * 0.93f, p);
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Hand-drawn double ink brush oval ring around active selected options.
     */
    public static Drawable createOvalRingDrawable(final int ringColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float w = r.width();
                float h = r.height();
                if (w <= 0 || h <= 0) return;

                // Soft tinted interior
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(46, Color.red(ringColor), Color.green(ringColor), Color.blue(ringColor)));
                canvas.drawOval(new RectF(3f, 3f, w - 3f, h - 3f), p);

                // Outer brush ring
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(Math.max(4.5f, h * 0.11f));
                p.setColor(ringColor);

                canvas.save();
                canvas.rotate(-3.5f, w / 2f, h / 2f);
                canvas.drawArc(new RectF(3f, 3f, w - 3f, h - 3f), 10f, 338f, false, p);
                p.setStrokeWidth(Math.max(2.2f, h * 0.055f));
                p.setColor(Color.argb(200, 255, 255, 255));
                canvas.drawArc(new RectF(6f, 5f, w - 6f, h - 5f), 195f, 130f, false, p);
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Vector shinobi cover emblem fallback for the Game Selector skewed cover card.
     */
    public static Drawable createGameCoverDrawable(final String profileId, final String title, final int accentColor) {
        String id = profileId != null ? profileId.toLowerCase(Locale.ROOT) : "";
        final String kanji;
        final String code;
        if (id.contains("storm2")) {
            kanji = "二";
            code = "S2";
        } else if (id.contains("storm3")) {
            kanji = "三";
            code = "S3";
        } else if (id.contains("rev")) {
            kanji = "革";
            code = "REV";
        } else if (id.contains("storm4")) {
            kanji = "四";
            code = "S4";
        } else if (id.contains("conn")) {
            kanji = "絆";
            code = "CON";
        } else {
            kanji = "忍";
            code = (title != null && title.length() >= 2) ? title.substring(0, 2).toUpperCase(Locale.ROOT) : "MOD";
        }

        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect r = getBounds();
                float w = r.width();
                float h = r.height();
                if (w <= 0 || h <= 0) return;

                int darkBg = Color.rgb(
                        Math.max(12, Color.red(accentColor) / 5),
                        Math.max(10, Color.green(accentColor) / 5),
                        Math.max(18, Color.blue(accentColor) / 5));

                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0, 0, w, h, accentColor, darkBg, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(new RectF(r), 8f, 8f, p);
                p.setShader(null);

                // Diagonal energy slash
                p.setColor(Color.argb(70, 255, 255, 255));
                Path slash = new Path();
                slash.moveTo(w * 0.65f, 0);
                slash.lineTo(w, 0);
                slash.lineTo(w * 0.38f, h);
                slash.lineTo(0, h);
                slash.close();
                canvas.drawPath(slash, p);

                // Bold kanji watermark
                p.setColor(Color.argb(235, 255, 255, 255));
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(h * 0.44f);
                p.setShadowLayer(4f, 1.5f, 1.5f, Color.argb(200, 0, 0, 0));
                canvas.drawText(kanji, w * 0.50f, h * 0.56f, p);

                // Series code pill at bottom
                p.setShadowLayer(0f, 0f, 0f, 0);
                p.setColor(Color.argb(190, 8, 9, 14));
                canvas.drawRect(0, h * 0.72f, w, h, p);
                p.setColor(Color.WHITE);
                p.setTextSize(h * 0.21f);
                canvas.drawText(code, w * 0.50f, h * 0.91f, p);

                // Outer border
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f);
                p.setColor(Color.argb(210, 255, 255, 255));
                canvas.drawRoundRect(new RectF(1.5f, 1.5f, w - 1.5f, h - 1.5f), 8f, 8f, p);
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(@Nullable ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Safely scans a Windows PE .exe (.rsrc section) for an embedded PNG icon.
     * Returns null if none is found or on any I/O error (never crashes).
     */
    public static Bitmap extractExeIconBitmap(String exePath) {
        if (exePath == null || exePath.isEmpty()) return null;
        File exe = new File(exePath);
        if (!exe.isFile() || exe.length() < 1024) return null;

        try (RandomAccessFile raf = new RandomAccessFile(exe, "r")) {
            if (raf.readUnsignedByte() != 'M' || raf.readUnsignedByte() != 'Z') return null;
            raf.seek(0x3C);
            int peOffset = readIntLE(raf);
            if (peOffset < 0x40 || peOffset > exe.length() - 256) return null;

            raf.seek(peOffset);
            if (raf.readUnsignedByte() != 'P' || raf.readUnsignedByte() != 'E'
                    || raf.readUnsignedByte() != 0 || raf.readUnsignedByte() != 0) {
                return null;
            }
            raf.skipBytes(2); // Machine
            int numSections = readShortLE(raf);
            raf.skipBytes(12); // TimeDateStamp + PointerToSymbolTable + NumberOfSymbols
            int optHeaderSize = readShortLE(raf);
            raf.skipBytes(2); // Characteristics

            long secTablePos = peOffset + 24L + optHeaderSize;
            long rsrcRawPtr = -1;
            long rsrcRawSize = 0;

            byte[] nameBuf = new byte[8];
            for (int i = 0; i < Math.min(numSections, 32); i++) {
                raf.seek(secTablePos + i * 40L);
                raf.readFully(nameBuf);
                String secName = new String(nameBuf, StandardCharsets.US_ASCII).trim();
                raf.skipBytes(8); // VirtualSize + VirtualAddress
                long rawSize = readIntLE(raf) & 0xFFFFFFFFL;
                long rawPtr = readIntLE(raf) & 0xFFFFFFFFL;
                if (secName.startsWith(".rsrc")) {
                    rsrcRawPtr = rawPtr;
                    rsrcRawSize = rawSize;
                    break;
                }
            }

            if (rsrcRawPtr <= 0 || rsrcRawSize <= 64 || rsrcRawPtr >= exe.length()) return null;
            int maxScan = (int) Math.min(rsrcRawSize, Math.min(1536 * 1024L, exe.length() - rsrcRawPtr));
            byte[] buf = new byte[maxScan];
            raf.seek(rsrcRawPtr);
            raf.readFully(buf);

            // Look for largest PNG embedded in .rsrc (Vista+ 256x256 / 128x128 app icons)
            Bitmap best = null;
            int bestPixels = 0;
            for (int i = 0; i < buf.length - 32; i++) {
                if (buf[i] == (byte) 0x89 && buf[i + 1] == 'P' && buf[i + 2] == 'N' && buf[i + 3] == 'G'
                        && buf[i + 4] == 0x0D && buf[i + 5] == 0x0A && buf[i + 6] == 0x1A && buf[i + 7] == 0x0A) {
                    int end = findPngEnd(buf, i, Math.min(buf.length, i + 512 * 1024));
                    if (end > i + 32) {
                        Bitmap bmp = BitmapFactory.decodeByteArray(buf, i, end - i);
                        if (bmp != null) {
                            int px = bmp.getWidth() * bmp.getHeight();
                            if (px > bestPixels) {
                                if (best != null) best.recycle();
                                best = bmp;
                                bestPixels = px;
                            } else {
                                bmp.recycle();
                            }
                        }
                        i = end;
                    }
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int findPngEnd(byte[] buf, int start, int limit) {
        for (int i = start + 8; i < limit - 12; i++) {
            if (buf[i] == 'I' && buf[i + 1] == 'E' && buf[i + 2] == 'N' && buf[i + 3] == 'D'
                    && buf[i + 4] == (byte) 0xAE && buf[i + 5] == 0x42 && buf[i + 6] == 0x60 && buf[i + 7] == (byte) 0x82) {
                return i + 8;
            }
        }
        return -1;
    }

    private static int readShortLE(RandomAccessFile raf) throws Exception {
        int b0 = raf.readUnsignedByte();
        int b1 = raf.readUnsignedByte();
        return b0 | (b1 << 8);
    }

    private static int readIntLE(RandomAccessFile raf) throws Exception {
        int b0 = raf.readUnsignedByte();
        int b1 = raf.readUnsignedByte();
        int b2 = raf.readUnsignedByte();
        int b3 = raf.readUnsignedByte();
        return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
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
                    new int[]{topColor, midColor, Color.parseColor("#07060A")},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, bgPaint);

            float cx = w * 0.52f;
            float cy = h * 0.34f;
            float glowR = Math.max(w, h) * 0.48f;
            bgPaint.setShader(new RadialGradient(cx, cy, glowR,
                    Color.argb(105, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, glowR, bgPaint);
            bgPaint.setShader(null);

            long now = SystemClock.uptimeMillis();
            float dt = lastFrame == 0 ? 0.03f : Math.min(0.08f, (now - lastFrame) / 1000f);
            lastFrame = now;

            // Shinobi water puddle with soft reflection & expanding ripples under character feet
            float floorY = h * 0.45f;
            float puddleW = w * 0.45f;
            float puddleH = h * 0.064f;

            ringPaint.setStyle(Paint.Style.FILL);
            ringPaint.setShader(new RadialGradient(cx, floorY, puddleW,
                    new int[]{
                            Color.argb(155, Math.min(255, Color.red(accentColor) / 2 + 20), Math.min(255, Color.green(accentColor) / 2 + 34), Math.min(255, Color.blue(accentColor) / 2 + 60)),
                            Color.argb(125, 10, 22, 36),
                            Color.argb(0, 8, 12, 18)
                    },
                    new float[]{0.0f, 0.58f, 1.0f},
                    Shader.TileMode.CLAMP));
            canvas.drawOval(new RectF(cx - puddleW, floorY - puddleH, cx + puddleW, floorY + puddleH), ringPaint);
            ringPaint.setShader(null);

            float shimmer = 0.88f + 0.12f * (float) Math.sin(now / 420.0);
            ringPaint.setColor(Color.argb(60, 220, 240, 255));
            canvas.drawOval(new RectF(cx - puddleW * 0.34f * shimmer, floorY - puddleH * 0.28f,
                    cx + puddleW * 0.34f * shimmer, floorY + puddleH * 0.28f), ringPaint);

            ringPaint.setStyle(Paint.Style.STROKE);
            for (int r = 0; r < 3; r++) {
                float phase = ((now / 2600.0f) + (r / 3.0f)) % 1.0f;
                float scale = 0.22f + phase * 0.78f;
                int alpha = (int) ((1.0f - phase) * (1.0f - phase) * 148f);
                if (alpha > 4) {
                    ringPaint.setStrokeWidth(2.5f - phase * 1.4f);
                    ringPaint.setColor(Color.argb(alpha,
                            Math.min(255, Color.red(accentColor) + 95),
                            Math.min(255, Color.green(accentColor) + 115),
                            Math.min(255, Color.blue(accentColor) + 140)));
                    float rw = puddleW * scale;
                    float rh = puddleH * scale;
                    canvas.drawOval(new RectF(cx - rw, floorY - rh, cx + rw, floorY + rh), ringPaint);
                }
            }

            sparkPaint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < SPARK_COUNT; i++) {
                sy[i] -= speed[i] * dt;
                if (sy[i] < 0.05f) sy[i] = 0.95f;
                int alpha = (int) (175 * Math.sin(sy[i] * Math.PI));
                sparkPaint.setColor(Color.argb(Math.max(20, alpha), Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
                canvas.drawCircle(sx[i] * w, sy[i] * h, radius[i], sparkPaint);
            }

            if (active) {
                postInvalidateDelayed(33);
            }
        }
    }
}
