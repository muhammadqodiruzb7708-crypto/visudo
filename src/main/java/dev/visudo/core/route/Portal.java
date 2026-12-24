package dev.visudo.core.route;

/** Ma'lum Nether portali. {@code nether} false bo'lsa u Overworld'da. */
public record Portal(boolean nether, int x, int y, int z) {
}
