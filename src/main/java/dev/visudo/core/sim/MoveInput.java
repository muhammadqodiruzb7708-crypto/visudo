package dev.visudo.core.sim;

/**
 * Bir tikdagi boshqaruv. {@code sideways} (+ chapga) va {@code forward} o'yin o'zi ishlatadigan qiymatlar
 * (odatda 0.98 ga teng), {@code yaw} darajada: 0 = janub (+z), 90 = g'arb (-x).
 */
public record MoveInput(double sideways, double forward, boolean jump, boolean sprint, double yaw) {
    public static final MoveInput IDLE = new MoveInput(0, 0, false, false, 0);
}
