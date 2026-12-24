package dev.visudo.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Records one frame of drawing calls and a fingerprint of them. The picture only has to be painted and uploaded again
 * when the fingerprint changes, which makes an idle menu almost free.
 */
public final class FrameCache implements Gfx {
    private final Gfx measure;
    private final List<Consumer<Gfx>> calls = new ArrayList<>();
    private long key = 1;

    public FrameCache(Gfx measure) {
        this.measure = measure;
    }

    public long key() {
        return key;
    }

    public void replay(Gfx g) {
        for (Consumer<Gfx> c : calls) c.accept(g);
    }

    private void add(Consumer<Gfx> call, Object... args) {
        for (Object a : args) key = key * 1_000_003 + a.hashCode();
        calls.add(call);
    }

    @Override
    public void layer(int layer) {
        add(g -> g.layer(layer), 1, layer);
    }

    @Override
    public void round(double x, double y, double w, double h, double r, int argb) {
        add(g -> g.round(x, y, w, h, r, argb), 2, x, y, w, h, r, argb);
    }

    @Override
    public void stroke(double x, double y, double w, double h, double r, double t, int argb) {
        add(g -> g.stroke(x, y, w, h, r, t, argb), 3, x, y, w, h, r, t, argb);
    }

    @Override
    public void gradient(double x, double y, double w, double h, double r, int top, int bottom) {
        add(g -> g.gradient(x, y, w, h, r, top, bottom), 4, x, y, w, h, r, top, bottom);
    }

    @Override
    public void clip(double x, double y, double w, double h) {
        add(g -> g.clip(x, y, w, h), 5, x, y, w, h);
    }

    @Override
    public void unclip() {
        add(Gfx::unclip, 6);
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        add(g -> g.text(s, x, centerY, size, argb, bold), 7, s, x, centerY, size, argb, bold);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        return measure.width(s, size, bold);
    }

    @Override
    public void icon(int id, double x, double y, double size, int argb) {
        add(g -> g.icon(id, x, y, size, argb), 8, id, x, y, size, argb);
    }

    @Override
    public void logo(double x, double y, double size) {
        add(g -> g.logo(x, y, size), 9, x, y, size);
    }

    @Override
    public void scrim(double w, double h, int top, int bottom) {
        add(g -> g.scrim(w, h, top, bottom), 10, w, h, top, bottom);
    }
}
