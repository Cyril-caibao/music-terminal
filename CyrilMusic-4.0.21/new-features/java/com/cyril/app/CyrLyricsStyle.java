package com.cyril.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.compose.ui.unit.TextUnitKt;

import java.io.File;

/**
 * 歌词样式：字号缩放 + 依据当前封面亮度自适应的歌词配色。
 *
 * <p>播放页歌词压在同一张封面模糊放大后的背景上（alpha 0.72），封面偏亮时
 * 原来的 #7C7C7C / #00C853 会糊在背景里。这里按封面的平均相对亮度算出背景亮度，
 * 再把歌词颜色朝黑/白推到足够的对比度（WCAG 对比度），保证深色、浅色封面都看得清。</p>
 *
 * <p>颜色以 Compose 的 packed Color（ARGB 放在高 32 位）返回，直接替换
 * {@code PColors.getTextWeak-0d7_KjU()} 这类调用。</p>
 */
public final class CyrLyricsStyle {

    private static final String FILE = "cyr_lyrics";
    private static final String KEY_SCALE = "scale";
    private static final String KEY_AUTO = "auto_color";

    public static final float SCALE_MIN = 0.80f;
    public static final float SCALE_MAX = 1.80f;
    public static final float SCALE_DEFAULT = 1.00f;

    /** 播放页当前解析到的封面文件，由 CommonKt.rememberArt 写入。 */
    public static volatile File art;

    // PColors 原始值：Text 0xFFF2F2F2 / TextDim 0xFFB3B3B3 / TextWeak 0xFF7C7C7C / Accent 0xFF00C853
    private static final int BASE_DIM = 0xFFB3B3B3;
    private static final int BASE_WEAK = 0xFF7C7C7C;
    private static final int BASE_ACCENT = 0xFF00C853;

    /** 背景在亮/暗之间切换的阈值（相对亮度）。 */
    private static final double DARK_BG_MAX = 0.18;

    private static volatile String lumKey;
    private static volatile double lumValue = 0.06;

    private CyrLyricsStyle() {
    }

    // ------------------------------------------------------------ 偏好

    private static SharedPreferences prefs() {
        try {
            Context c = AppCtxProvider.app();
            if (c == null) return null;
            return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        } catch (Throwable t) {
            return null;
        }
    }

    public static float scale() {
        try {
            SharedPreferences p = prefs();
            if (p == null) return SCALE_DEFAULT;
            float v = p.getFloat(KEY_SCALE, SCALE_DEFAULT);
            if (Float.isNaN(v)) return SCALE_DEFAULT;
            return clamp(v);
        } catch (Throwable t) {
            return SCALE_DEFAULT;
        }
    }

    public static void setScale(Context c, float v) {
        try {
            c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                    .putFloat(KEY_SCALE, clamp(v)).apply();
        } catch (Throwable ignored) {
        }
    }

    public static boolean autoColor() {
        try {
            SharedPreferences p = prefs();
            if (p == null) return true;
            return p.getBoolean(KEY_AUTO, true);
        } catch (Throwable t) {
            return true;
        }
    }

    public static void setAutoColor(Context c, boolean on) {
        try {
            c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_AUTO, on).apply();
        } catch (Throwable ignored) {
        }
    }

    private static float clamp(float v) {
        if (v < SCALE_MIN) return SCALE_MIN;
        if (v > SCALE_MAX) return SCALE_MAX;
        return v;
    }

    // ------------------------------------------------------------ 字号

    /** 替换 TextUnitKt.getSp(int)：按用户缩放返回 TextUnit。 */
    public static long sp(int base) {
        return TextUnitKt.getSp(base * scale());
    }

    /** 替换 TextUnitKt.getSp(double)：按用户缩放返回 TextUnit。 */
    public static long spD(double base) {
        return TextUnitKt.getSp(base * scale());
    }

    // ------------------------------------------------------------ 颜色

    /** 未打拍歌词（原 TextDim），目标对比度 3.0。 */
    public static long dim() {
        return fix(BASE_DIM, 3.0);
    }

    /** 普通歌词（原 TextWeak），目标对比度 3.6。 */
    public static long weak() {
        return fix(BASE_WEAK, 3.6);
    }

    /** 当前行强调色（原 Accent），目标对比度 4.0。 */
    public static long accent() {
        return fix(BASE_ACCENT, 4.0);
    }

    /** 歌词区背景亮度（已考虑封面的 0.72 alpha 与黑色遮罩）。 */
    public static double bgLum() {
        if (!autoColor()) return 0.06;
        File f = art;
        if (f == null) return 0.06;
        try {
            String key = f.getAbsolutePath() + ":" + f.lastModified() + ":" + f.length();
            if (key.equals(lumKey)) return lumValue;
            // 首次遇到这张封面：后台算，先用上一次（或默认）的值，下一句歌词刷新时就是准的，
            // 避免在合成的主线程里解码图片。
            schedule(f, key);
            return 0.06;
        } catch (Throwable t) {
            return 0.06;
        }
    }

    private static final java.util.concurrent.ExecutorService POOL =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "cyr-lyrics-lum");
                t.setPriority(Thread.MIN_PRIORITY);
                t.setDaemon(true);
                return t;
            });

    private static void schedule(final File f, final String key) {
        try {
            POOL.execute(() -> {
                try {
                    double l = sample(f);
                    lumValue = l;
                    lumKey = key;
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** 把颜色朝黑/白推动，直到与背景的对比度达标。 */
    private static long fix(int argb, double need) {
        if (!autoColor()) return pack(argb);
        try {
            double bg = bgLum();
            int a = (argb >>> 24) & 0xFF;
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            boolean lighten = bg <= DARK_BG_MAX;
            double l = rel(r, g, b);
            int guard = 0;
            while (contrast(l, bg) < need && guard++ < 40) {
                if (lighten) {
                    if (r == 255 && g == 255 && b == 255) break;
                    r = r + (int) Math.ceil((255 - r) * 0.22);
                    g = g + (int) Math.ceil((255 - g) * 0.22);
                    b = b + (int) Math.ceil((255 - b) * 0.22);
                } else {
                    if (r == 0 && g == 0 && b == 0) break;
                    r = (int) Math.floor(r * 0.80);
                    g = (int) Math.floor(g * 0.80);
                    b = (int) Math.floor(b * 0.80);
                }
                if (r > 255) r = 255;
                if (g > 255) g = 255;
                if (b > 255) b = 255;
                l = rel(r, g, b);
            }
            return pack((a << 24) | (r << 16) | (g << 8) | b);
        } catch (Throwable t) {
            return pack(argb);
        }
    }

    private static long pack(int argb) {
        return ((long) argb) << 32;
    }

    /** WCAG 相对亮度。 */
    private static double rel(int r, int g, int b) {
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
    }

    private static double lin(int c) {
        double s = c / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static double contrast(double a, double bg) {
        double hi = Math.max(a, bg);
        double lo = Math.min(a, bg);
        return (hi + 0.05) / (lo + 0.05);
    }

    /** 取封面缩略图算平均亮度，再按背景合成折算成屏幕上的亮度。 */
    private static double sample(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int w = o.outWidth, h = o.outHeight;
        if (w <= 0 || h <= 0) return 0.06;

        int sample = 1;
        while (w / (sample * 2) >= 32 && h / (sample * 2) >= 32) sample *= 2;

        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        d.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), d);
        if (bmp == null) return 0.06;

        double sum = 0;
        long n = 0;
        try {
            int bw = bmp.getWidth(), bh = bmp.getHeight();
            int stepX = Math.max(1, bw / 24);
            int stepY = Math.max(1, bh / 24);
            for (int y = 0; y < bh; y += stepY) {
                for (int x = 0; x < bw; x += stepX) {
                    int px = bmp.getPixel(x, y);
                    if (((px >>> 24) & 0xFF) < 32) continue;
                    sum += rel((px >> 16) & 0xFF, (px >> 8) & 0xFF, px & 0xFF);
                    n++;
                }
            }
        } finally {
            bmp.recycle();
        }
        if (n == 0) return 0.06;

        // 背景 = 封面 blur 后 alpha 0.72，再叠 8% 黑色遮罩，底色为纯黑。
        double cover = sum / n;
        double screen = cover * 0.72 * 0.92;
        return Math.max(0.0, Math.min(1.0, screen));
    }
}
