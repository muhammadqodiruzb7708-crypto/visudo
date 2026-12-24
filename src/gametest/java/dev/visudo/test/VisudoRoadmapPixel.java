package dev.visudo.test;

import dev.visudo.client.modules.AutoBuilderModule;
import dev.visudo.client.modules.PixelArtModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.art.PixelArt;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;

/** pixel-art: a PNG from visudo/pixelart becomes a floor of concrete blocks, built by auto-builder. */
@SuppressWarnings("UnstableApiUsage")
final class VisudoRoadmapPixel {
    private static final int X = 11000, Y = 120, Z = 11000;

    private VisudoRoadmapPixel() {
    }

    static void run(ClientGameTestContext context, Consumer<String> server) {
        server.accept("forceload add " + (X - 16) + " " + (Z - 16) + " " + (X + 16) + " " + (Z + 16));
        server.accept("gamemode creative @a");
        server.accept("fill " + (X - 12) + " " + (Y - 1) + " " + (Z - 12) + " " + (X + 12) + " " + (Y - 1) + " " + (Z + 12) + " minecraft:stone");
        server.accept("fill " + (X - 12) + " " + Y + " " + (Z - 12) + " " + (X + 12) + " " + (Y + 4) + " " + (Z + 12) + " minecraft:air");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 0");
        server.accept("item replace entity @a hotbar.0 with minecraft:white_concrete 4");
        server.accept("item replace entity @a hotbar.1 with minecraft:black_concrete 4");
        server.accept("item replace entity @a hotbar.2 with minecraft:red_concrete 4");
        server.accept("item replace entity @a hotbar.3 with minecraft:lime_concrete 4");
        context.waitTicks(40);
        server.accept("gamemode survival @a");
        // 4x4 picture: row 0 = white, black, red, lime; row 1 = lime, transparent, white, black
        context.runOnClient(client -> {
            try {
                BufferedImage img = new BufferedImage(4, 2, BufferedImage.TYPE_INT_ARGB);
                int white = 0xFF000000 | PixelArt.rgb(0), black = 0xFF000000 | PixelArt.rgb(15), red = 0xFF000000 | PixelArt.rgb(14), lime = 0xFF000000 | PixelArt.rgb(5);
                img.setRGB(0, 0, white);
                img.setRGB(1, 0, black);
                img.setRGB(2, 0, red);
                img.setRGB(3, 0, lime);
                img.setRGB(0, 1, lime);
                img.setRGB(1, 1, 0x00000000);
                img.setRGB(2, 1, white);
                img.setRGB(3, 1, black);
                Path dir = FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("pixelart");
                Files.createDirectories(dir);
                ImageIO.write(img, "png", dir.resolve("test.png").toFile());
                Modules.setEnabled(module("pixel-art"), true);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        context.waitFor(client -> !module("pixel-art").isEnabled(), 200);
        // the far corner is out of reach from the spot the picture is placed in: auto-builder has to walk there itself
        for (int i = 0; i < 20 && module("auto-builder").isEnabled(); i++) {
            context.waitTicks(30);
            context.runOnClient(client -> {
                AutoBuilderModule b = (AutoBuilderModule) module("auto-builder");
                System.out.println("VISUDO-ROAD pixel build trace done=" + b.done() + "/" + b.total() + " skipped=" + b.skipped() + " pos=" + client.player.position());
                BlockPos o = ((PixelArtModule) module("pixel-art")).origin();
                for (int row = 0; row < 2; row++) {
                    for (int col = 0; col < 4; col++) {
                        var st = client.level.getBlockState(o.offset(col, 0, row));
                        if (!st.isAir()) System.out.print(" (" + col + "," + row + ")=" + BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath());
                    }
                }
                System.out.println();
                System.out.println("VISUDO-ROAD pixel inventory " + java.util.stream.IntStream.range(0, 4).mapToObj(k -> client.player.getInventory().getItem(k).toString()).toList());
            });
        }
        if (module("auto-builder").isEnabled()) throw new AssertionError("the picture build did not finish");
        context.takeScreenshot("52-pixel-art");
        context.runOnClient(client -> {
            BlockPos o = ((PixelArtModule) module("pixel-art")).origin();
            if (o == null) throw new AssertionError("the picture was not started");
            String[][] want = {
                {"minecraft:white_concrete", "minecraft:black_concrete", "minecraft:red_concrete", "minecraft:lime_concrete"},
                {"minecraft:lime_concrete", null, "minecraft:white_concrete", "minecraft:black_concrete"}};
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 4; col++) {
                    var state = client.level.getBlockState(o.offset(col, 0, row));
                    String got = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    String expect = want[row][col];
                    System.out.println("VISUDO-ROAD pixel (" + col + "," + row + ") got=" + got + " want=" + expect);
                    if (expect == null ? !state.isAir() : !got.equals(expect)) {
                        throw new AssertionError("pixel (" + col + "," + row + ") is " + got + ", want " + expect);
                    }
                }
            }
            System.out.println("VISUDO-ROAD pixel done at " + o);
        });
        server.accept("fill " + (X - 12) + " " + Y + " " + (Z - 12) + " " + (X + 12) + " " + (Y + 4) + " " + (Z + 12) + " minecraft:air");
        server.accept("clear @a");
    }

    private static Module module(String name) {
        Module m = Modules.get(name);
        if (m == null) throw new AssertionError("module is not registered: " + name);
        return m;
    }
}
