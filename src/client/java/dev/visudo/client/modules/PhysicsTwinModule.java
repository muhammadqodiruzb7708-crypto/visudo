package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.sim.Body;
import dev.visudo.core.sim.MoveInput;
import dev.visudo.core.sim.PhysicsTwin;
import dev.visudo.menu.HudCard;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Hozirgi tugmalar bosib turilsa, o'yinchi qayerda bo'lishini oldindan hisoblaydi: yo'l chizig'i, qo'nish joyi va
 * yiqilish zarari. Faqat o'qiydi, o'yinga hech narsa yubormaydi.
 */
public final class PhysicsTwinModule extends Module {
    public static final int MAX_TICKS = 100;
    private static final int CHECK = 10; // necha tik oldingi bashorat haqiqat bilan solishtiriladi

    private final IntSetting ticks = add(new IntSetting("ticks", "Necha tik oldinni hisoblaydi (20 = 1 soniya).", 40, 10, MAX_TICKS));
    private final BoolSetting line = add(new BoolSetting("line", "Kutilayotgan yo'lni ekranda chizadi.", true));
    private final BoolSetting card = add(new BoolSetting("card", "Qo'nish vaqti va zararini kartada ko'rsatadi.", true));

    private final PhysicsTwin twin = new PhysicsTwin();
    private final Body body = new Body();
    private final PlayerSimWorld world = new PlayerSimWorld();
    private final double[] path = new double[MAX_TICKS * 3];
    private final double[] expected = new double[CHECK * 3];
    private final boolean[] expectedSet = new boolean[CHECK];
    private int length, landingAt = -1, damage, age;
    private boolean blind;
    private double error = -1;
    private double lastX, lastY, lastZ;
    private MoveInput lastInput = MoveInput.IDLE;

    public PhysicsTwinModule() {
        super("physics-twin", "Harakatingizni oldindan hisoblaydi: yo'l, qo'nish joyi va yiqilish zarari.", Category.RENDER);
    }

    public boolean showLine() {
        return line.get();
    }

    public boolean showCard() {
        return card.get();
    }

    /** Bashorat qilingan nuqtalar soni; koordinatalar {@link #path()} da ketma-ket x, y, z. */
    public int length() {
        return length;
    }

    public double[] path() {
        return path;
    }

    /** Qo'nishgacha tiklar; -1 = bashorat ichida qo'nish yo'q. */
    public int landingAt() {
        return landingAt;
    }

    /** Qo'nishdagi zarar, yarim yurakda. */
    public int damage() {
        return damage;
    }

    /** {@value #CHECK} tik oldingi bashoratning haqiqiy joydan farqi (blok); -1 = hali o'lchanmagan. */
    public double error() {
        return error;
    }

    /** Berilgan boshqaruv bilan hozirgi holatdan simulyatsiya. Boshqa modullar rejani tekshirish uchun chaqiradi. */
    public Body simulate(LocalPlayer p, ClientLevel level, MoveInput input, int steps) {
        Body b = new Body();
        read(p, b);
        world.bind(p, level);
        for (int i = 0; i < steps; i++) if (twin.tick(b, input, world) == PhysicsTwin.Outcome.UNSUPPORTED) return null;
        return b;
    }

    @Override
    protected void onEnable() {
        clear();
        error = -1;
        age = 0;
        java.util.Arrays.fill(expectedSet, false);
    }

    @Override
    protected void onDisable() {
        clear();
    }

    private void clear() {
        length = 0;
        landingAt = -1;
        damage = 0;
        blind = false;
    }

    private static void read(LocalPlayer p, Body b) {
        Vec3 v = p.getDeltaMovement();
        b.at(p.getX(), p.getY(), p.getZ());
        b.vx = v.x;
        b.vy = v.y;
        b.vz = v.z;
        b.onGround = p.onGround();
        b.fallDistance = p.fallDistance;
        b.jumpDelay = 0;
        b.width = p.getBbWidth();
        b.height = p.getBbHeight();
        b.speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        b.jumpPower = p.getAttributeValue(Attributes.JUMP_STRENGTH) + p.getJumpBoostPower();
        b.gravity = p.getAttributeValue(Attributes.GRAVITY);
        b.stepHeight = p.maxUpStep();
        b.safeFall = p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        b.fallMultiplier = p.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
        b.slowFalling = p.hasEffect(MobEffects.SLOW_FALLING);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        clear();
        if (p == null || level == null || p.getAbilities().flying || p.isFallFlying() || p.isPassenger() || p.onClimbable()
            || p.isInWater() || p.isInLava() || p.hasEffect(MobEffects.LEVITATION)) {
            blind = p != null;
            java.util.Arrays.fill(expectedSet, false);
            return;
        }
        MoveInput input = new MoveInput(p.xxa, p.zza, mc.screen == null && mc.options.keyJump.isDown(), p.isSprinting(), p.getYRot());
        // Xato faqat simulyatorni o'lchashi kerak: teleport yoki boshqaruv o'zgarsa eski bashoratlar bekor qilinadi.
        boolean teleported = p.distanceToSqr(lastX, lastY, lastZ) > 16;
        if (teleported || !input.equals(lastInput)) java.util.Arrays.fill(expectedSet, false);
        if (teleported) error = -1;
        lastX = p.getX();
        lastY = p.getY();
        lastZ = p.getZ();
        lastInput = input;
        int slot = age++ % CHECK;
        if (expectedSet[slot]) {
            double dx = p.getX() - expected[slot * 3], dy = p.getY() - expected[slot * 3 + 1], dz = p.getZ() - expected[slot * 3 + 2];
            error = Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        expectedSet[slot] = false;

        read(p, body);
        world.bind(p, level);
        boolean falling = !body.onGround;
        for (int i = 0; i < ticks.get(); i++) {
            PhysicsTwin.Outcome out = twin.tick(body, input, world);
            if (out == PhysicsTwin.Outcome.UNSUPPORTED) {
                blind = true;
                break;
            }
            path[length * 3] = body.x;
            path[length * 3 + 1] = body.y;
            path[length * 3 + 2] = body.z;
            length++;
            if (i == CHECK - 1) {
                expected[slot * 3] = body.x;
                expected[slot * 3 + 1] = body.y;
                expected[slot * 3 + 2] = body.z;
                expectedSet[slot] = true;
            }
            if (out == PhysicsTwin.Outcome.LANDED && landingAt < 0 && falling) {
                landingAt = i + 1;
                damage = twin.lastDamage();
            }
            falling |= !body.onGround;
        }
    }

    public List<HudCard.Row> rows() {
        String land = landingAt < 0 ? "-" : String.format(Locale.ROOT, "%.1f s", landingAt / 20.0);
        String hurt = damage == 0 ? "yo'q" : String.format(Locale.ROOT, "%.1f yurak", damage / 2.0);
        String accuracy = error < 0 ? "-" : String.format(Locale.ROOT, "%.3f blok", error);
        HudCard.Row state = new HudCard.Row("Holat", blind ? "hisoblanmaydi" : "tayyor", blind ? 0xFFFFD84A : 0);
        return List.of(new HudCard.Row("Qo'nish", land, 0), new HudCard.Row("Zarar", hurt, damage > 0 ? 0xFFFF6B6B : 0),
            new HudCard.Row("Xato (0.5 s)", accuracy, 0), state);
    }
}
