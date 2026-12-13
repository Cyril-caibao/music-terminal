package com.cyril.app;

/** 3D 空间声场 + 多段动态均衡。只在 CYL 带 CYRILDSP 标签时执行。 */
public final class CyrDsp {

    private CyrDsp() {
    }

    public static void apply(Wav w, CyrDspCfg cfg) {
        if (w == null || cfg == null || !cfg.enabled) return;
        int ch = w.channels;
        if (ch != 2) return;
        short[] pcm = w.pcm;
        float mix = cfg.mix / 100f;
        if (cfg.spatial > 0 || cfg.width > 0) spatial(pcm, w.rate, cfg, mix);
        dynEq(pcm, w.rate, cfg, mix);
    }

    // ---------------------------------------------------------------- 3D

    private static void spatial(short[] pcm, int rate, CyrDspCfg cfg, float mix) {
        int frames = pcm.length / 2;
        double w = cfg.width / 100.0;
        double sGain = 1.0 + w * 1.15;
        float haas = 0.35f * cfg.spatial / 100f;
        int delay = (int) Math.round(rate * 0.0025 * cfg.spatial / 100.0);   // 最宽 2.5 ms
        if (delay < 1) delay = 1;
        short[] ring = new short[delay];
        int rp = 0;
        for (int i = 0; i < frames; i++) {
            float l = pcm[2 * i], r = pcm[2 * i + 1];
            float m = (l + r) * 0.5f;
            float s = (l - r) * 0.5f * (float) sGain;
            short dl = ring[rp];
            ring[rp] = (short) r;
            rp = (rp + 1) % delay;
            float left = m + s;
            float right = (m - s) * (1 - haas) + dl * haas;
            pcm[2 * i] = clip(l * (1 - mix) + left * mix);
            pcm[2 * i + 1] = clip(r * (1 - mix) + right * mix);
        }
    }

    // ------------------------------------------------------------ 动态均衡

    private static void dynEq(short[] pcm, int rate, CyrDspCfg cfg, float mix) {
        int frames = pcm.length / 2;
        int nb = cfg.bands.length;
        double[][] b = new double[nb][3];
        double[][] a = new double[nb][3];
        double[] env = new double[nb];
        double[] atk = new double[nb];
        double[] rel = new double[nb];
        for (int k = 0; k < nb; k++) {
            CyrDspCfg.Band band = cfg.bands[k];
            design(band.freq, rate, 0.9, b[k], a[k]);
            atk[k] = Math.exp(-1.0 / Math.max(1.0, band.attack * rate / 1000.0));
            rel[k] = Math.exp(-1.0 / Math.max(1.0, band.release * rate / 1000.0));
        }
        for (int c = 0; c < 2; c++) {
            double[] z1 = new double[nb];
            double[] z2 = new double[nb];
            for (int i = 0; i < frames; i++) {
                double x = pcm[2 * i + c] / 32768.0;
                double out = x;
                for (int k = 0; k < nb; k++) {
                    double bp = b[k][0] * x + z1[k];
                    z1[k] = b[k][1] * x - a[k][1] * bp + z2[k];
                    z2[k] = b[k][2] * x - a[k][2] * bp;
                    double ax = Math.abs(bp);
                    double e = env[k];
                    e = ax > e ? atk[k] * e + (1 - atk[k]) * ax : rel[k] * e + (1 - rel[k]) * ax;
                    env[k] = e;
                    CyrDspCfg.Band band = cfg.bands[k];
                    if (e > 1e-7) {
                        double db = 20 * Math.log10(e);
                        double over = db - band.threshold;
                        if (over > 0) {
                            double cut = over * (1 - 1.0 / Math.max(1.0, band.ratio));
                            if (cut > band.range) cut = band.range;
                            double g = Math.pow(10, -cut / 20.0) - 1.0;
                            out += bp * g * mix;
                        }
                    }
                }
                pcm[2 * i + c] = clip((float) (out * 32768.0));
            }
        }
    }

    /** RBJ 峰值/带通 biquad。 */
    private static void design(double f, int rate, double q, double[] b, double[] a) {
        double w0 = 2 * Math.PI * Math.min(f, rate / 2.0 - 1) / rate;
        double alpha = Math.sin(w0) / (2 * q);
        double a0 = 1 + alpha;
        b[0] = alpha / a0;
        b[1] = 0;
        b[2] = -alpha / a0;
        a[1] = -2 * Math.cos(w0) / a0;
        a[2] = (1 - alpha) / a0;
    }

    private static short clip(float v) {
        if (v > 32767) return 32767;
        if (v < -32768) return -32768;
        return (short) v;
    }
}
