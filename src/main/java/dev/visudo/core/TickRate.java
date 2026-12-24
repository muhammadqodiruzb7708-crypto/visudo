package dev.visudo.core;

/**
 * Serverning haqiqiy TPS qiymatini vaqt paketlaridan baholaydi.
 * Har o'lchov z = o'tgan tiklar / o'tgan soniyalar. Bir o'lchovli Kalman filtri shovqinni (tarmoq titrashi) tekislaydi:
 * K = P / (P + R), x = x + K (z - x), P = (1 - K) P + Q.
 * Farq juda katta bo'lsa (server tezligi o'zgargan) filtr yangi qiymatdan boshlanadi.
 */
public final class TickRate {
    private static final double Q = 0.3, R = 1.5, JUMP = 4.0;
    private static final TickRate SHARED = new TickRate();

    private long lastTicks = -1, lastNanos;
    private double estimate = 20, variance = 4, jitterMillis;
    private int samples;
    private volatile boolean compensate;

    public static TickRate shared() {
        return SHARED;
    }

    public synchronized void reset() {
        lastTicks = -1;
        estimate = 20;
        variance = 4;
        jitterMillis = 0;
        samples = 0;
    }

    /** Server vaqt paketi keldi: {@code gameTime} dunyo tiki, {@code nanos} kelgan vaqti. */
    public synchronized void sample(long gameTime, long nanos) {
        long dTicks = gameTime - lastTicks;
        double seconds = (nanos - lastNanos) / 1e9;
        boolean usable = lastTicks >= 0 && dTicks > 0 && dTicks <= 200 && seconds > 0.05 && seconds < 30;
        lastTicks = gameTime;
        lastNanos = nanos;
        if (!usable) return;
        double z = Math.min(20.0, dTicks / seconds);
        double expected = dTicks / estimate;
        jitterMillis += (Math.abs(seconds - expected) * 1000 - jitterMillis) * 0.2;
        if (samples == 0 || Math.abs(z - estimate) > JUMP) {
            estimate = z;
            variance = R;
        } else {
            double gain = variance / (variance + R);
            estimate += gain * (z - estimate);
            variance = (1 - gain) * variance + Q;
        }
        samples++;
    }

    public synchronized double tps() {
        return estimate;
    }

    public synchronized double jitterMillis() {
        return jitterMillis;
    }

    public synchronized int samples() {
        return samples;
    }

    public void compensate(boolean on) {
        compensate = on;
    }

    /** Server sekinlashsa taymerlar shuncha uzayadi: 20 TPS uchun berilgan {@code ticks} → haqiqiy tezlikka mos. */
    public synchronized int scale(int ticks) {
        if (!compensate || samples == 0 || ticks <= 0) return ticks;
        return (int) Math.min(ticks * 10L, Math.round(ticks * 20.0 / Math.max(1.0, estimate)));
    }
}
