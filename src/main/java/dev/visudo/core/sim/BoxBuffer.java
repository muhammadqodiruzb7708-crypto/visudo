package dev.visudo.core.sim;

import java.util.Arrays;

/** To'qnashuv qutilari ro'yxati. Bitta massiv qayta-qayta ishlatiladi, shuning uchun har tikda yangi obyekt yaratilmaydi. */
public final class BoxBuffer {
    static final int STRIDE = 6; // minX, minY, minZ, maxX, maxY, maxZ
    double[] data = new double[STRIDE * 32];
    int size;

    public void clear() {
        size = 0;
    }

    public int size() {
        return size;
    }

    /** i-quti koordinatasi: 0..2 = minX, minY, minZ; 3..5 = maxX, maxY, maxZ. */
    public double get(int i, int k) {
        return data[i * STRIDE + k];
    }

    public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if ((size + 1) * STRIDE > data.length) data = Arrays.copyOf(data, data.length * 2);
        int i = size++ * STRIDE;
        data[i] = minX;
        data[i + 1] = minY;
        data[i + 2] = minZ;
        data[i + 3] = maxX;
        data[i + 4] = maxY;
        data[i + 5] = maxZ;
    }
}
