package dev.visudo.core.net;

/**
 * Ping (RTT) ni kuzatadi: silliqlangan o'rtacha va jitter (RFC 3550 usuli: J += (|D| − J) / 16, D — ketma-ket
 * ping farqi). Faqat o'lchaydi va ko'rsatadi; o'yin vaqtini o'zgartirmaydi.
 */
public final class Jitter {
    /** Ping shu muddatdan oshsa, ulanish "sekin" deb belgilanadi (ms). */
    public static final double SLOW_MS = 200;
    private static final double MEAN_ALPHA = 1.0 / 8.0, JITTER_ALPHA = 1.0 / 16.0;

    private double mean, jitter, last;
    private int samples;

    /** Yangi o'lchov (ms). Manfiy yoki juda katta qiymatlar tashlanadi. */
    public void add(double rttMillis) {
        if (rttMillis < 0 || rttMillis > 60_000) return;
        if (samples == 0) {
            mean = rttMillis;
        } else {
            double d = Math.abs(rttMillis - last);
            jitter += (d - jitter) * JITTER_ALPHA;
            mean += (rttMillis - mean) * MEAN_ALPHA;
        }
        last = rttMillis;
        samples++;
    }

    public double mean() {
        return mean;
    }

    public double jitter() {
        return jitter;
    }

    public int samples() {
        return samples;
    }

    /** Tavsiya etilgan bufer (ms): o'rtacha ping + 2 × jitter, 0..250 oralig'ida. */
    public double bufferMillis() {
        return Math.max(0, Math.min(250, mean + 2 * jitter));
    }

    public boolean slow() {
        return samples > 0 && mean >= SLOW_MS;
    }

    public void reset() {
        mean = jitter = last = 0;
        samples = 0;
    }
}
