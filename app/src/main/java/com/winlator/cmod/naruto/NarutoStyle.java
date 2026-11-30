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
        private static final int STYLE_SUNSET = 0;
        private static final int STYLE_CRIMSON_MOON = 1;
        private static final int STYLE_VIOLET_MOON = 2;
        private static final int STYLE_AZURE_MOON = 3;
        private static final int STYLE_RAIN_MOON = 4;

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint waterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private int topColor = Color.parseColor("#3D1E08");
        private int midColor = Color.parseColor("#180C06");
        private int accentColor = Color.parseColor("#FF7A1A");
        private int stageStyle = STYLE_SUNSET;
        private boolean active = true;

        private int cachedW = -1;
        private int cachedH = -1;
        private int cachedAccent = 0;
        private Shader skyShader;
        private Shader waterShader;
        private Shader horizonGlowShader;
        private Shader orbGlowShader;
        private Shader footShadowShader;

        private static final int SPARK_COUNT = 14;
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
                speed[i] = 0.03f + rnd.nextFloat() * 0.05f;
                radius[i] = 1.8f + rnd.nextFloat() * 3.0f;
            }
        }

        public void setThemeColors(int topHex, int midHex, int accentHex) {
            this.topColor = topHex;
            this.midColor = midHex;
            this.accentColor = accentHex;
            this.stageStyle = detectStageStyle(accentHex);
            this.cachedW = -1;
            invalidate();
        }

        public void setActive(boolean active) {
            this.active = active;
            if (active) invalidate();
        }

        private static int detectStageStyle(int accent) {
            int r = Color.red(accent);
            int g = Color.green(accent);
            int b = Color.blue(accent);
            if (r > 200 && g > 105 && b < 80) return STYLE_SUNSET;      // Naruto / Minato / Jiraiya
            if (r > 200 && g < 105) return STYLE_CRIMSON_MOON;           // Itachi / Madara
            if (b > 200 && r > 110) return STYLE_VIOLET_MOON;            // Sasuke
            if (b > 200 && r < 100) return STYLE_AZURE_MOON;             // Kakashi
            if (g > 150 && r < 80) return STYLE_RAIN_MOON;               // Pain (Amegakure)
            return STYLE_SUNSET;
        }

        private int getOrbCoreColor() {
            switch (stageStyle) {
                case STYLE_CRIMSON_MOON: return Color.rgb(255, 218, 214);
                case STYLE_VIOLET_MOON: return Color.rgb(242, 232, 255);
                case STYLE_AZURE_MOON: return Color.rgb(228, 246, 255);
                case STYLE_RAIN_MOON: return Color.rgb(218, 250, 240);
                default: return Color.rgb(255, 244, 210);
            }
        }

        private int getOrbHaloColor() {
            switch (stageStyle) {
                case STYLE_CRIMSON_MOON: return Color.rgb(235, 58, 68);
                case STYLE_VIOLET_MOON: return Color.rgb(154, 102, 248);
                case STYLE_AZURE_MOON: return Color.rgb(72, 185, 248);
                case STYLE_RAIN_MOON: return Color.rgb(42, 195, 148);
                default: return Color.rgb(255, 162, 62);
            }
        }

        private void ensureShaders(int w, int h) {
            if (cachedW == w && cachedH == h && cachedAccent == accentColor && skyShader != null) {
                return;
            }
            cachedW = w;
            cachedH = h;
            cachedAccent = accentColor;

            float horizonY = h * 0.405f;
            float orbCx = w * 0.50f;
            float orbCy = h * 0.255f;
            float footY = h * 0.462f;

            int halo = getOrbHaloColor();
            int hr = Color.red(halo);
            int hg = Color.green(halo);
            int hb = Color.blue(halo);

            int zenith = blendColors(topColor, Color.rgb(8, 9, 14), 0.58f);
            int midSky = blendColors(topColor, halo, 0.34f);
            int horizonSky = blendColors(halo, Color.rgb(255, 236, 200), stageStyle == STYLE_SUNSET ? 0.35f : 0.16f);

            skyShader = new LinearGradient(
                    0, 0, 0, horizonY,
                    new int[]{zenith, midSky, Color.argb(235, Color.red(horizonSky), Color.green(horizonSky), Color.blue(horizonSky))},
                    new float[]{0f, 0.58f, 1f},
                    Shader.TileMode.CLAMP
            );

            int waterTop = blendColors(midColor, halo, 0.28f);
            int waterMid = blendColors(midColor, Color.rgb(8, 14, 22), 0.55f);
            int waterDeep = Color.rgb(6, 7, 11);
            waterShader = new LinearGradient(
                    0, horizonY, 0, h,
                    new int[]{waterTop, waterMid, waterDeep},
                    new float[]{0f, 0.34f, 1f},
                    Shader.TileMode.CLAMP
            );

            float orbR = Math.max(w, h) * 0.44f;
            orbGlowShader = new RadialGradient(
                    orbCx, orbCy, orbR,
                    new int[]{
                            Color.argb(stageStyle == STYLE_SUNSET ? 195 : 155, 255, 246, 226),
                            Color.argb(stageStyle == STYLE_SUNSET ? 145 : 105, hr, hg, hb),
                            Color.argb(42, hr, hg, hb),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.28f, 0.62f, 1f},
                    Shader.TileMode.CLAMP
            );

            horizonGlowShader = new LinearGradient(
                    0, horizonY - h * 0.08f, 0, horizonY + h * 0.11f,
                    new int[]{Color.TRANSPARENT, Color.argb(105, hr, hg, hb), Color.TRANSPARENT},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP
            );

            footShadowShader = new RadialGradient(
                    orbCx, footY, w * 0.26f,
                    new int[]{Color.argb(165, 0, 0, 0), Color.argb(75, 0, 0, 0), Color.TRANSPARENT},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP
            );
        }

        private static int blendColors(int c1, int c2, float ratio) {
            float inv = 1f - ratio;
            int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
            int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
            int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
            return Color.rgb(
                    Math.max(0, Math.min(255, r)),
                    Math.max(0, Math.min(255, g)),
                    Math.max(0, Math.min(255, b))
            );
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ensureShaders(w, h);
            long now = SystemClock.uptimeMillis();
            float dt = lastFrame == 0 ? 0.03f : Math.min(0.08f, (now - lastFrame) / 1000f);
            lastFrame = now;

            float horizonY = h * 0.405f;
            float orbCx = w * 0.50f;
            float orbCy = h * 0.255f;
            float footY = h * 0.462f;

            // 1) Sky backdrop + atmospheric sun/moon glow
            bgPaint.setShader(skyShader);
            canvas.drawRect(0, 0, w, horizonY + 2f, bgPaint);

            float orbBloomR = Math.max(w, h) * 0.44f;
            bgPaint.setShader(orbGlowShader);
            canvas.drawCircle(orbCx, orbCy, orbBloomR, bgPaint);

            // 2) Celestial Sun or Moon disc behind character
            float discR = Math.min(w, h) * (stageStyle == STYLE_SUNSET ? 0.135f : 0.118f);
            int coreCol = getOrbCoreColor();
            int haloCol = getOrbHaloColor();

            orbPaint.setStyle(Paint.Style.FILL);
            orbPaint.setShader(new RadialGradient(
                    orbCx, orbCy, discR * 1.45f,
                    new int[]{coreCol, Color.argb(180, Color.red(haloCol), Color.green(haloCol), Color.blue(haloCol)), Color.TRANSPARENT},
                    new float[]{0.52f, 0.78f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawCircle(orbCx, orbCy, discR * 1.45f, orbPaint);
            orbPaint.setShader(null);

            orbPaint.setColor(Color.argb(stageStyle == STYLE_SUNSET ? 220 : 210,
                    Color.red(coreCol), Color.green(coreCol), Color.blue(coreCol)));
            canvas.drawCircle(orbCx, orbCy, discR * 0.72f, orbPaint);

            if (stageStyle != STYLE_SUNSET) {
                // Subtle lunar mare texture patches so Moon reads cleanly apart from Sun
                orbPaint.setColor(Color.argb(26, 30, 34, 48));
                canvas.drawCircle(orbCx - discR * 0.22f, orbCy - discR * 0.14f, discR * 0.24f, orbPaint);
                canvas.drawCircle(orbCx + discR * 0.19f, orbCy + discR * 0.16f, discR * 0.18f, orbPaint);
                orbPaint.setColor(Color.argb(18, 25, 28, 40));
                canvas.drawCircle(orbCx + discR * 0.10f, orbCy - discR * 0.28f, discR * 0.13f, orbPaint);
            }

            // Soft drifting mist clouds near horizon
            float drift = (float) Math.sin(now * 0.00022) * (w * 0.06f);
            orbPaint.setColor(Color.argb(26, 255, 248, 236));
            canvas.drawOval(new RectF(-w * 0.12f + drift, horizonY - h * 0.055f, w * 0.58f + drift, horizonY + h * 0.015f), orbPaint);
            canvas.drawOval(new RectF(w * 0.42f - drift, horizonY - h * 0.045f, w * 1.12f - drift, horizonY + h * 0.018f), orbPaint);

            // 3) Realistic water surface from horizon down behind the menu
            bgPaint.setShader(waterShader);
            canvas.drawRect(0, horizonY, w, h, bgPaint);

            bgPaint.setShader(horizonGlowShader);
            canvas.drawRect(0, horizonY - h * 0.08f, w, horizonY + h * 0.11f, bgPaint);
            bgPaint.setShader(null);

            // Crisp horizon shimmer line
            waterPaint.setStyle(Paint.Style.STROKE);
            waterPaint.setStrokeWidth(2.2f);
            waterPaint.setColor(Color.argb(120, Color.red(coreCol), Color.green(coreCol), Color.blue(coreCol)));
            canvas.drawLine(0, horizonY, w, horizonY, waterPaint);

            // Subtle dark ambient wave bands across the lake
            waterPaint.setStyle(Paint.Style.FILL);
            float tSec = now * 0.0014f;
            for (int wv = 0; wv < 9; wv++) {
                float p = (wv + 0.5f) / 9.0f;
                float wy = horizonY + (h - horizonY) * (p * p * 0.85f);
                float shift = (float) Math.sin(tSec * 0.85f + wv * 1.1f) * w * 0.03f;
                int darkA = (int) (32 * (1f - p * 0.5f));
                waterPaint.setColor(Color.argb(darkA, 4, 6, 12));
                canvas.drawRect(shift - w * 0.1f, wy, w * 1.1f + shift, wy + 2.5f + p * 5.0f, waterPaint);
            }

            // Vertical perspective Sun/Moon reflection glitter column on the water
            int cr = Color.red(coreCol);
            int cg = Color.green(coreCol);
            int cb = Color.blue(coreCol);
            int hr = Color.red(haloCol);
            int hg = Color.green(haloCol);
            int hb = Color.blue(haloCol);

            for (int i = 0; i < 24; i++) {
                float t = i / 23.0f;
                float ry = horizonY + 4f + (h * 0.44f) * (t * t);
                float wave = (float) Math.sin(tSec * 1.65f + i * 1.45f);
                float wave2 = (float) Math.cos(tSec * 1.10f + i * 2.15f);
                float halfW = (w * (0.045f + t * 0.17f)) * (0.78f + 0.25f * wave2);
                float rx = orbCx + wave * (4f + t * 18f);
                float thickness = 1.6f + t * 4.4f;
                int a = (int) ((1.0f - t * 0.62f) * (95f + 50f * Math.abs(wave)));

                waterPaint.setColor(Color.argb(Math.max(12, Math.min(185, a)),
                        (cr + hr) / 2, (cg + hg) / 2, (cb + hb) / 2));
                canvas.drawRoundRect(new RectF(rx - halfW, ry, rx + halfW, ry + thickness),
                        thickness * 0.5f, thickness * 0.5f, waterPaint);

                if ((i & 1) == 0) {
                    waterPaint.setColor(Color.argb(Math.max(8, a / 2), cr, cg, cb));
                    canvas.drawRoundRect(new RectF(rx - halfW * 0.48f, ry, rx + halfW * 0.48f, ry + thickness * 0.65f),
                            thickness * 0.4f, thickness * 0.4f, waterPaint);
                }
            }

            // 4) Grounding contact shadow + water reflection silhouette + concentric ripples under character feet
            float puddleW = w * 0.40f;
            float puddleH = h * 0.048f;

            // Subtle mirrored reflection shadow stretching down from character feet
            orbPaint.setStyle(Paint.Style.FILL);
            orbPaint.setColor(Color.argb(56, 6, 8, 12));
            canvas.drawOval(new RectF(orbCx - w * 0.065f, footY, orbCx + w * 0.065f, footY + h * 0.135f), orbPaint);

            bgPaint.setShader(footShadowShader);
            canvas.drawOval(new RectF(orbCx - w * 0.24f, footY - h * 0.025f, orbCx + w * 0.24f, footY + h * 0.032f), bgPaint);
            bgPaint.setShader(null);

            ringPaint.setStyle(Paint.Style.STROKE);
            for (int r = 0; r < 3; r++) {
                float phase = ((now / 2800.0f) + (r / 3.0f)) % 1.0f;
                float scale = 0.24f + phase * 0.76f;
                int alpha = (int) ((1.0f - phase) * (1.0f - phase) * 130f);
                if (alpha > 4) {
                    ringPaint.setStrokeWidth(2.2f - phase * 1.2f);
                    ringPaint.setColor(Color.argb(alpha,
                            Math.min(255, hr + 55),
                            Math.min(255, hg + 55),
                            Math.min(255, hb + 65)));
                    float rw = puddleW * scale;
                    float rh = puddleH * scale;
                    canvas.drawOval(new RectF(orbCx - rw, footY - rh, orbCx + rw, footY + rh), ringPaint);
                }
            }

            // 5) Subtle floating embers / moonlight dust motes
            sparkPaint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < SPARK_COUNT; i++) {
                sy[i] -= speed[i] * dt;
                if (sy[i] < 0.06f) sy[i] = 0.72f;
                int alpha = (int) (135 * Math.sin(sy[i] * Math.PI));
                sparkPaint.setColor(Color.argb(Math.max(16, alpha), cr, cg, cb));
                canvas.drawCircle(sx[i] * w, sy[i] * h, radius[i], sparkPaint);
            }

            if (active) {
                postInvalidateDelayed(33);
            }
        }
    }
}
