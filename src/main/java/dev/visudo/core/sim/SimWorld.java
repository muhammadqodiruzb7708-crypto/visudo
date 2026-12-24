package dev.visudo.core.sim;

/** Simulyator dunyoni faqat shu interfeys orqali ko'radi (Minecraft klasslari core'ga kirmaydi). */
public interface SimWorld {
    /** Berilgan hudud bilan kesishadigan barcha qattiq qutilarni {@code out} ga qo'shadi. */
    void collisions(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, BoxBuffer out);

    /** Sirpanchiqlik: oddiy blok 0.6, muz 0.98. */
    double slipperiness(int x, int y, int z);

    /** Tezlik ko'paytuvchisi: soul sand va asal 0.4, qolganlari 1. */
    double speedFactor(int x, int y, int z);

    /** Sakrash ko'paytuvchisi: asal 0.5, qolganlari 1. */
    double jumpFactor(int x, int y, int z);

    /** Simulyator hisoblamaydigan joy (suv, lava, narvon, o'rgimchak to'ri, shilimshiq): bashorat shu yerda to'xtaydi. */
    boolean unsupported(int x, int y, int z);
}
