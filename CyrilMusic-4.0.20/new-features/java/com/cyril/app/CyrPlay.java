package com.cyril.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Base64;
import android.os.Looper;
import android.widget.Toast;

import com.cyril.codec.Codec;
import com.cyril.codec.CylCodec;
import com.cyril.codec.NeuralCodec;
import com.cyril.codec.NeuralContainer;
import com.multitrack.app.player.data.SongEntity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 主播放器的 CYR / CYL 解码层：解到 cache 里的 WAV（或 HiFi 原媒体），再交给 ExoPlayer。 */
public final class CyrPlay {

    private static volatile NeuralCodec neural;
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ExecutorService DECODE_POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "cyr-decode");
        t.setPriority(Thread.NORM_PRIORITY);
        return t;
    });
    private static final ConcurrentHashMap<String, Future<?>> DECODE_JOBS = new ConcurrentHashMap<>();
    /** 解码实现变化时必须换缓存键，否则会复用旧版本生成的静音 WAV。 */
    private static final String CACHE_VERSION = "4.0.20";

    private CyrPlay() {
    }

    /** 给 PlaybackManager.toMediaItem 用：返回真正可以播的 uri。 */
    public static String uri(SongEntity s) {
        try {
            String path = s.getPath();
            if (path == null) return s.getUri();
            String low = path.toLowerCase(Locale.US);
            if (!low.endsWith(".cyr") && !low.endsWith(".cyl")) return s.getUri();
            // 交给 ContentProvider 在 ExoPlayer 的读取线程里按需解码，避免主线程/建队列被阻塞。
            String p64 = Base64.encodeToString(path.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            return new Uri.Builder().scheme("content").authority(CyrAudioProvider.AUTHORITY)
                    .appendPath("play")
                    .appendQueryParameter("p", p64)
                    .appendQueryParameter("m", String.valueOf(s.getMtime()))
                    .appendQueryParameter("s", String.valueOf(s.getSizeBytes()))
                    .appendQueryParameter("t", s.getTitle() == null ? "" : s.getTitle())
                    .build().toString();
        } catch (Throwable t) {
            return s.getUri();
        }
    }

    public static boolean isCyrFile(String path) {
        if (path == null) return false;
        String l = path.toLowerCase(Locale.US);
        return l.endsWith(".cyr") || l.endsWith(".cyl");
    }

    /** 3D/EQ 参数改变后清掉解码缓存，下一次播放重新生成并应用新参数。 */
    public static void invalidateDspCache() {
        try {
            Context c = AppCtxProvider.app();
            if (c == null) return;
            File dir = new File(c.getFilesDir(), "cyr_cache");
            File[] fs = dir.listFiles();
            if (fs == null) return;
            for (File f : fs) {
                if (f != null && f.isFile()) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ cache 命名

    static File cacheFile(SongEntity s) {
        if (s == null) return null;
        return cacheFile(s.getPath(), s.getMtime(), s.getSizeBytes());
    }

    static File cacheFile(String path, long mtime, long size) {
        Context c = AppCtxProvider.app();
        if (c == null || path == null) return null;
        String suffix = suffixOf(path);
        String key = Integer.toHexString((CACHE_VERSION + ":" + path + ":" + mtime + ":" + size).hashCode());
        File dir = new File(c.getFilesDir(), "cyr_cache");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "c" + key + suffix);
    }

    /** ContentProvider 用：阻塞解到缓存（在 ExoPlayer 读取线程执行）。 */
    static void decodeToCache(String path, File out, String title) throws Exception {
        if (out == null) throw new Exception("缓存路径为空");
        if (out.exists() && out.length() > 0) return;
        String ext = path.toLowerCase(Locale.US).endsWith(".cyl") ? "CYL" : "CYR";
        lastProgressAt = 0L;
        toast("正在解码 " + ext + "，首次播放请稍候…");
        final boolean[] done = {false};
        Thread heartbeat = new Thread(() -> {
            while (!done[0]) {
                try { Thread.sleep(2000L); } catch (InterruptedException e) { return; }
                if (!done[0]) progress("解码中，请稍候…");
            }
        }, "cyr-heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();
        try {
            decode(path, out, title);
        } finally {
            done[0] = true;
            heartbeat.interrupt();
        }
        toast(ext + " 解码完成");
    }

    /** 提前把缓存解出来（续播 / 列表预热用），不阻塞；同一文件不会重复解码。 */
    public static void prefetch(final SongEntity s) {
        ensureDecode(s);
    }

    private static Future<?> ensureDecode(final SongEntity s) {
        if (s == null || !isCyrFile(s.getPath())) return null;
        final File cache = cacheFile(s);
        if (cache == null) return null;
        if (cache.exists() && cache.length() > 0) return null;
        final String path = s.getPath();
        String key = path + ":" + s.getMtime() + ":" + s.getSizeBytes();
        Future<?> old = DECODE_JOBS.get(key);
        if (old != null && !old.isDone()) return old;
        final String title = s.getTitle();
        Future<?> f = DECODE_POOL.submit(() -> {
            try {
                decode(path, cache, title);
            } catch (Throwable ignored) {
            } finally {
                DECODE_JOBS.remove(key, DECODE_JOBS.get(key));
            }
        });
        DECODE_JOBS.put(key, f);
        return f;
    }

    private static String suffixOf(String path) {
        if (path.toLowerCase(Locale.US).endsWith(".cyl")) return ".wav";
        try (RandomAccessFile r = new RandomAccessFile(path, "r")) {
            byte[] h = new byte[48];
            if (r.read(h) == 48 && h[0] == 'C' && h[1] == 'Y' && h[2] == 'R' && h[3] == '1') {
                int ver = CyrFmt.le16(h, 4), flags = CyrFmt.le16(h, 6);
                if (ver == 2 && (flags & 2) != 0) {
                    byte[] e = new byte[8];
                    r.seek(48);
                    if (r.read(e) == 8) {
                        String ext = new String(e, java.nio.charset.StandardCharsets.US_ASCII).trim();
                        ext = ext.replace("\\u0000", "");
                        if (ext.matches("[A-Za-z0-9]{1,8}")) return "." + ext.toLowerCase(Locale.US);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return ".wav";
    }

    // ---------------------------------------------------------------- 解码

    private static synchronized void decode(String path, File out, String title) throws Exception {
        try {
            File part = new File(out.getParentFile(), out.getName() + ".part2");
            if (path.toLowerCase(Locale.US).endsWith(".cyl")) decodeCyl(path, part);
            else decodeCyr(path, part);
            if (!part.exists() || part.length() == 0) throw new Exception("解码输出为空");
            if (out.exists()) //noinspection ResultOfMethodCallIgnored
                out.delete();
            if (!part.renameTo(out)) {
                copyFile(part, out);
                //noinspection ResultOfMethodCallIgnored
                part.delete();
            }
            if (!out.exists() || out.length() == 0) throw new Exception("写入缓存失败");
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            toast("解码失败：" + msg);
            if (t instanceof Exception) throw (Exception) t;
            throw new Exception(t);
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (java.io.InputStream in = new java.io.FileInputStream(src);
             java.io.FileOutputStream o = new java.io.FileOutputStream(dst)) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
        }
    }

    private static void decodeCyl(String path, File out) throws Exception {
        File tmp = new File(out.getParentFile(), out.getName() + ".part");
        long h = CylCodec.nativeOpen(path);
        if (h == 0) throw new Exception("CYL 打不开：" + CylCodec.lastError());
        final boolean[] stop = {false};
        Thread watcher = null;
        try {
            int nStems;
            long expected = 0;
            try (RandomAccessFile r = new RandomAccessFile(path, "r")) {
                byte[] hb = new byte[64];
                if (r.read(hb) < 64) throw new Exception("CYL 文件过短");
                nStems = CyrFmt.le16(hb, 30);
                int ch = Math.max(1, hb[9] & 0xff);
                long total = CyrFmt.le64(hb, 16);
                if (total > 0) expected = 44L + total * ch * 2L;
                if (nStems <= 0) throw new Exception("CYL 轨道数异常");
            }
            if (expected > 0) {
                final long exp = expected;
                watcher = new Thread(() -> {
                    while (!stop[0]) {
                        try {
                            long n = tmp.length();
                            int pct = (int) Math.min(99L, n * 100L / exp);
                            progress("CYL 解码中 " + pct + "%");
                        } catch (Throwable ignored) {
                        }
                        try { Thread.sleep(650L); } catch (InterruptedException e) { return; }
                    }
                }, "cyl-progress");
                watcher.setDaemon(true);
                watcher.start();
            }
            float[] gains = new float[nStems];
            for (int i = 0; i < nStems; i++) gains[i] = 1f;
            int rc = CylCodec.nativeDecodeToWav(h, tmp.getAbsolutePath(), gains, -1);
            if (rc != 0) throw new Exception("CYL 解码失败：" + CylCodec.lastError());
        } finally {
            stop[0] = true;
            if (watcher != null) watcher.interrupt();
            CylCodec.nativeClose(h);
        }
        Wav w = Wav.read(tmp);
        Map<String, String> tags = CyrTag.read(path);
        String dsp = tags.get(CyrTag.DSP_KEY);
        CyrDspCfg dspCfg = null;
        if (dsp != null && dsp.length() > 4) {
            dspCfg = CyrDspCfg.parse(dsp);
        } else {
            // 面板里点“保存参数”时还没写进 CYL：先用全局参数，下一次解码也能听到变化。
            dspCfg = CyrDspTag.loadPrefs(AppCtxProvider.app());
        }
        if (dspCfg != null && dspCfg.enabled) {
            progress("应用 3D / 动态均衡…");
            CyrDsp.apply(w, dspCfg);
        }
        progress("写出 " + (w.pcm.length / 2 / 1024) + "K 帧…");
        Wav.write(out, w.pcm, w.rate, w.channels);
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
    }

    private static void decodeCyr(String path, File out) throws Exception {
        byte[] head = new byte[48];
        try (RandomAccessFile r = new RandomAccessFile(path, "r")) {
            if (r.read(head) < 48) throw new Exception("CYR 文件过短");
        }
        int ver = CyrFmt.le16(head, 4);
        int flags = CyrFmt.le16(head, 6);
        int payloadLen = CyrFmt.le32(head, 30);

        if (ver == 2 && (flags & NeuralContainer.FLAG_HIFI) != 0) {
            try (RandomAccessFile r = new RandomAccessFile(path, "r")) {
                r.seek(48);
                byte[] e = new byte[8];
                r.readFully(e);
                byte[] l = new byte[4];
                r.readFully(l);
                int len = CyrFmt.le32(l, 0);
                if (len <= 0) throw new Exception("CYR 内嵌媒体为空");
                byte[] buf = new byte[1 << 16];
                try (FileOutputStream o = new FileOutputStream(out)) {
                    int left = len;
                    while (left > 0) {
                        int n = r.read(buf, 0, Math.min(buf.length, left));
                        if (n <= 0) break;
                        o.write(buf, 0, n);
                        left -= n;
                    }
                }
                if (out.length() == 0) throw new Exception("CYR 内嵌媒体解包失败");
            }
            return;
        }

        byte[] all = new byte[(int) new File(path).length()];
        try (RandomAccessFile r = new RandomAccessFile(path, "r")) {
            r.readFully(all);
        }

        if (ver == 2) {
            NeuralContainer.Parsed p = NeuralContainer.read(all);
            if (neural == null) neural = new NeuralCodec(AppCtxProvider.app());
            NeuralCodec nc = neural;
            NeuralCodec.Progress cb = msg -> progress(msg);
            if (!nc.isLoaded()) nc.load(cb);
            int k = p.header.codebooks;
            int nf = p.header.frameCount;
            float[] l = nc.decode(p.codes, k, nf, cb);
            float[] rr = p.codesR != null ? nc.decode(p.codesR, k, nf, cb) : null;
            float g = p.header.gain > 0 ? p.header.gain : 1f;
            int n = l.length;
            short[] pcm = new short[n * 2];
            for (int i = 0; i < n; i++) {
                pcm[2 * i] = clip(l[i] * g);
                pcm[2 * i + 1] = clip((rr != null ? rr[i] : l[i]) * g);
            }
            Wav.write(out, pcm, NeuralCodec.SR, 2);
            return;
        }

        Codec.Decoded d = Codec.decode(all, null);
        Wav.write(out, d.pcm, d.sampleRate, Math.max(1, d.channels));
    }

    private static short clip(float v) {
        if (v > 1f) v = 1f;
        if (v < -1f) v = -1f;
        return (short) Math.round(v * 32767f);
    }

    private static volatile long lastProgressAt;

    /** 神经解码按“第 N/M 窗”回报，限制 Toast 频率，避免刷屏。 */
    private static void progress(String msg) {
        long now = SystemClock.uptimeMillis();
        if (now - lastProgressAt < 1200L) return;
        lastProgressAt = now;
        toast(msg);
    }

    private static void toast(final String s) {
        UI.post(() -> {
            try {
                Context c = AppCtxProvider.app();
                if (c != null) Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }
}
