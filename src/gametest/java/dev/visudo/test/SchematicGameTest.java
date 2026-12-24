package dev.visudo.test;

import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** schematic-builder builds a small wall, and a block it cannot place (stairs) does not stop the layer above. */
@SuppressWarnings("UnstableApiUsage")
public class SchematicGameTest implements FabricClientGameTest {
    private static void named(DataOutputStream o, int type, String name) throws IOException {
        o.writeByte(type);
        o.writeUTF(name);
    }

    /** 2 wide, 2 high: stone and stairs below, stone and air above. */
    private static void write(Path file) {
        try {
            Files.createDirectories(file.getParent());
            try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
                named(o, 10, "Schematic");
                String[] sizes = {"Width", "Height", "Length"};
                int[] values = {2, 2, 1};
                for (int i = 0; i < 3; i++) {
                    named(o, 2, sizes[i]);
                    o.writeShort(values[i]);
                }
                named(o, 10, "Palette");
                String[] names = {"minecraft:air", "minecraft:stone", "minecraft:oak_stairs"};
                for (int i = 0; i < names.length; i++) {
                    named(o, 3, names[i]);
                    o.writeInt(i);
                }
                o.writeByte(0);
                named(o, 7, "BlockData");
                o.writeInt(4);
                o.write(new byte[] {1, 2, 1, 0});
                o.writeByte(0);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void set(ClientGameTestContext context, boolean on) {
        context.runOnClient(client -> {
            Module m = Modules.get("schematic-builder");
            if (m == null) throw new AssertionError("schematic-builder is not registered");
            Modules.setEnabled(m, on);
        });
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("visudo").resolve("build.schem");
        write(file);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            world.getServer().runCommand("gamemode survival @p");
            world.getServer().runCommand("fill -3 150 -3 7 150 7 minecraft:stone");
            world.getServer().runCommand("tp @p 0.5 151 0.5");
            world.getServer().runCommand("item replace entity @p hotbar.0 with minecraft:stone 16");
            context.waitTicks(20);
            set(context, true);
            context.waitTicks(100);
            context.runOnClient(client -> {
                for (BlockPos at : new BlockPos[] {new BlockPos(2, 151, 2), new BlockPos(2, 152, 2)}) {
                    if (!client.level.getBlockState(at).is(Blocks.STONE)) {
                        throw new AssertionError("VISUDO-SCHEM: no stone at " + at + ", player at " + client.player.position());
                    }
                }
            });
            set(context, false);
            System.out.println("VISUDO-SCHEM SUMMARY build=ok");
        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
