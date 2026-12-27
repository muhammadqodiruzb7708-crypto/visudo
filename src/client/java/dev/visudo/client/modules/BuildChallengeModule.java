package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Gives a random building task with a ten minute timer each time it is switched on. */
public final class BuildChallengeModule extends Module {
    private static final String[] THINGS = {"ko'prik", "minora", "baliqchi kulbasi", "bozor rastasi", "favvora",
        "tegirmon", "daraxt uyi", "qal'a darvozasi", "mayoq", "choyxona"};
    private static final String[] RULES = {"faqat yog'ochdan", "faqat toshdan", "kamida 3 xil rangda",
        "suv ustida", "balandligi 10 blokdan oshmasin", "ichini ham bezang"};
    private final Random random = new Random();
    private String task;
    private int ticks;

    public BuildChallengeModule() {
        super("build-challenge", "Tasodifiy qurilish topshirig'i va 10 daqiqalik taymer.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        if (task == null) {
            task = THINGS[random.nextInt(THINGS.length)] + ", " + RULES[random.nextInt(RULES.length)];
            ticks = 12000;
            p.displayClientMessage(Component.literal("Topshiriq: " + task), false);
        }
        if (ticks <= 0) return;
        ticks--;
        if (ticks == 0) {
            p.displayClientMessage(Component.literal("Vaqt tugadi! Topshiriq: " + task), false);
        } else if (ticks % 1200 == 0 || ticks == 200) {
            p.displayClientMessage(Component.literal("Qolgan vaqt: " + ticks / 20 + " s"), true);
        }
    }

    @Override
    protected void onDisable() {
        task = null;
    }
}
