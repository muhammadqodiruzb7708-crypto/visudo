package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/** A card with the biome you stand in and the nearest other biomes in the loaded area, with direction and distance. */
public final class BiomeInfoModule extends Module implements CardModule {
    private static final int[][] DIRECTIONS = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};
    private static final String[] NAMES = {"shimol", "shimoli-sharq", "sharq", "janubi-sharq", "janub", "janubi-g'arb", "g'arb", "shimoli-g'arb"};
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_LEFT, Corners.ALL));
    private List<HudCard.Row> rows = List.of();
    private int wait;

    public BiomeInfoModule() {
        super("biome-info", "Turgan biomingiz va yaqin atrofdagi boshqa biomlarni ko'rsatadi.", Category.RENDER);
    }

    @Override
    public String corner() {
        return corner.get();
    }

    @Override
    public String title() {
        return "Biomlar";
    }

    @Override
    public List<HudCard.Row> rows() {
        return rows;
    }

    private static String biome(Minecraft mc, BlockPos at) {
        String id = mc.level.getBiome(at).getRegisteredName();
        return id.substring(id.indexOf(':') + 1).replace('_', ' ');
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || wait-- > 0) return;
        wait = 40;
        BlockPos c = p.blockPosition();
        String here = biome(mc, c);
        Map<String, String> near = new LinkedHashMap<>();
        for (int d = 32; d <= 192; d += 32) {
            for (int i = 0; i < 8; i++) {
                BlockPos at = c.offset(DIRECTIONS[i][0] * d, 0, DIRECTIONS[i][1] * d);
                if (mc.level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null) continue;
                String name = biome(mc, at);
                if (!name.equals(here)) near.putIfAbsent(name, NAMES[i] + " " + (int) Math.round(Math.sqrt(at.distSqr(c))) + "m");
            }
        }
        List<HudCard.Row> out = new ArrayList<>();
        out.add(new HudCard.Row("Hozir", here, 0));
        for (Map.Entry<String, String> e : near.entrySet()) {
            if (out.size() > 5) break;
            out.add(new HudCard.Row(e.getKey(), e.getValue(), 0));
        }
        rows = out;
    }
}
