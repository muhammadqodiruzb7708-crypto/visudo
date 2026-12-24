package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.physics.Ballistics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Ender marvarid qayerga tushishini chizib ko'rsatadi. Joningiz kamayib, yaqinda dushman bo'lsa: dushmandan
 * uzoq, xavfsiz joyni topib, o'sha tomonga buriladi va marvaridni otadi. Marvarid bo'lmasa {@code surround} yoqiladi.
 */
public final class PearlEscapeModule extends Module {
    private static final double THREAT_RANGE = 10, MIN_GAIN = 8;
    /** Qochish tez bo'lishi kerak: marvarid ko'pi bilan 2 soniya uchadi va juda pastga tushirmaydi. */
    private static final int ESCAPE_TICKS = 40;
    private static final double MAX_DROP = 16;
    /** Marvarid teleporti shuncha jon oladi; bundan kam jonda otish o'limga olib boradi. */
    private static final float PEARL_DAMAGE = 5;

    /** Topilgan otish: burchaklar va kutilayotgan qo'nish joyi. */
    public record Shot(float yaw, float pitch, Vec3 landing) {
    }

    private final BoolSetting preview = add(new BoolSetting("preview", "Qo'lda marvarid bo'lsa uchish yo'lini chizadi.", true));
    private final BoolSetting auto = add(new BoolSetting("auto", "Xavfda o'zi qochadi.", true));
    private final IntSetting health = add(new IntSetting("health", "Jon shu yarim yurakka tushganda qochadi (20 = to'liq).", 8, 2, 16));

    private final Ballistics ballistics = new Ballistics();
    private final Ballistics search = new Ballistics();
    private final PlayerSimWorld world = new PlayerSimWorld();
    private final Place.Hand hand = new Place.Hand();
    private Ballistics.Hit aim;
    private Shot pending;
    private int turnTicks, cooldown, thrown;

    public PearlEscapeModule() {
        super("pearl-escape", "Marvarid yo'lini ko'rsatadi va xavfda xavfsiz joyga otib qochiradi.", Category.MOVEMENT);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    /** Qo'ldagi marvarid uchib tushadigan joy; qo'lda marvarid yo'q bo'lsa null. */
    public Ballistics.Hit aim() {
        return aim;
    }

    public Ballistics flight() {
        return ballistics;
    }

    public int thrown() {
        return thrown;
    }

    @Override
    protected void onEnable() {
        cooldown = thrown = turnTicks = 0;
        pending = null;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
        aim = null;
        pending = null;
    }

    private Ballistics.Hit fly(Ballistics b, LocalPlayer p, double yaw, double pitch) {
        double[] v = Ballistics.launch(yaw, pitch);
        Vec3 own = p.getDeltaMovement(); // o'yin otuvchining tezligini qo'shadi (yerda tik yo'nalishsiz)
        return b.fly(p.getX(), p.getEyeY() - 0.1, p.getZ(), v[0] + own.x, v[1] + (p.onGround() ? 0 : own.y), v[2] + own.z, world);
    }

    private static boolean safeSpot(ClientLevel level, double x, double y, double z) {
        BlockPos feet = BlockPos.containing(x, y + 0.01, z);
        if (level.getChunkSource().getChunkNow(feet.getX() >> 4, feet.getZ() >> 4) == null) return false;
        BlockState ground = level.getBlockState(feet.below());
        for (BlockPos at : new BlockPos[] {feet, feet.above()}) {
            BlockState s = level.getBlockState(at);
            if (!s.getCollisionShape(level, at).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        return !ground.getFluidState().is(FluidTags.LAVA) && !ground.getCollisionShape(level, feet.below()).isEmpty();
    }

    /** Dushmanlardan eng uzoqqa olib boradigan, turish xavfsiz bo'lgan otish; topilmasa null. */
    public Shot findShot(LocalPlayer p, ClientLevel level) {
        world.bind(p, level);
        var threats = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(32), e -> e instanceof Enemy && e.isAlive());
        var bodies = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48), e -> e != p && e.isAlive());
        double now = nearest(threats, p.position());
        Shot best = null;
        double bestScore = Math.min(now, 1000) + MIN_GAIN;
        for (int yaw = -180; yaw < 180; yaw += 15) {
            for (int pitch = -40; pitch <= 10; pitch += 5) {
                Ballistics.Hit hit = fly(search, p, yaw, pitch);
                if (hit == null || !hit.top() || hit.ticks() > ESCAPE_TICKS || p.getY() - hit.y() > MAX_DROP
                    || !safeSpot(level, hit.x(), hit.y(), hit.z()) || blocked(p, bodies, search)) continue;
                Vec3 to = new Vec3(hit.x(), hit.y(), hit.z());
                // Dushman bo'lmasa eng uzoq joy tanlanadi.
                double score = threats.isEmpty() ? to.distanceTo(p.position()) : nearest(threats, to);
                if (score > bestScore) {
                    bestScore = score;
                    best = new Shot(yaw, pitch, to);
                }
            }
        }
        return best;
    }

    /** Yo'lda mob yoki o'yinchi bormi: marvarid unga urilsa, sizni uning yoniga olib boradi. */
    private static boolean blocked(LocalPlayer p, java.util.List<LivingEntity> bodies, Ballistics flight) {
        double[] path = flight.path();
        Vec3 from = new Vec3(p.getX(), p.getEyeY() - 0.1, p.getZ());
        for (int i = 0; i < flight.length(); i++) {
            Vec3 to = new Vec3(path[i * 3], path[i * 3 + 1], path[i * 3 + 2]);
            for (LivingEntity e : bodies) {
                var box = e.getBoundingBox().inflate(0.3);
                if (box.contains(from) || box.clip(from, to).isPresent()) return true;
            }
            from = to;
        }
        return false;
    }

    private static double nearest(java.util.List<LivingEntity> threats, Vec3 at) {
        double best = threats.isEmpty() ? 0 : Double.MAX_VALUE;
        for (LivingEntity e : threats) best = Math.min(best, e.position().distanceTo(at));
        return best;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        aim = null;
        if (p == null || level == null || mc.gameMode == null || !p.isAlive()) return;
        world.bind(p, level);
        if (preview.get() && (p.getMainHandItem().is(Items.ENDER_PEARL) || p.getOffhandItem().is(Items.ENDER_PEARL))) {
            aim = fly(ballistics, p, p.getYRot(), p.getXRot());
        }
        if (cooldown > 0) cooldown--;
        if (pending != null) {
            turn(mc, p);
            return;
        }
        if (cooldown > 0) return;
        hand.restore(p);
        if (!auto.get() || mc.screen != null || p.isCreative() || p.isSpectator() || p.getHealth() > health.get()) return;
        if (level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(THREAT_RANGE), e -> e instanceof Enemy && e.isAlive()).isEmpty()) return;
        int slot = -1;
        for (int i = 0; i < 9 && slot < 0; i++) if (p.getInventory().getItem(i).is(Items.ENDER_PEARL)) slot = i;
        boolean canThrow = slot >= 0 && p.getHealth() + p.getAbsorptionAmount() > PEARL_DAMAGE
            && !p.getCooldowns().isOnCooldown(p.getInventory().getItem(slot));
        Shot shot = canThrow ? findShot(p, level) : null;
        if (shot == null) {
            enclose();
            cooldown = 40;
            return;
        }
        hand.select(p, slot);
        pending = shot;
        turnTicks = 0;
    }

    private void enclose() {
        Module surround = Modules.get("surround");
        if (surround != null && !surround.isEnabled() && Modules.setEnabled(surround, true)) {
            Chat.info("qochib bo'lmadi: surround yoqildi");
        }
    }

    /** Kamera tikiga ko'pi bilan 60° buriladi, keyin burchak serverga yuborilgach otiladi. */
    private void turn(Minecraft mc, LocalPlayer p) {
        float dyaw = net.minecraft.util.Mth.wrapDegrees(pending.yaw() - p.getYRot()), dpitch = pending.pitch() - p.getXRot();
        if (Math.abs(dyaw) > 0.01f || Math.abs(dpitch) > 0.01f) {
            p.setYRot(p.getYRot() + Math.max(-60, Math.min(60, dyaw)));
            p.setXRot(p.getXRot() + Math.max(-60, Math.min(60, dpitch)));
            turnTicks = 0;
            return;
        }
        if (turnTicks++ < 1) return;
        if (p.getMainHandItem().is(Items.ENDER_PEARL)) {
            mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            p.swing(InteractionHand.MAIN_HAND);
            thrown++;
        }
        pending = null;
        cooldown = 40;
    }
}
