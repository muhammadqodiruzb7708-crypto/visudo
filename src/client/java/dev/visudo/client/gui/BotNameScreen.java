package dev.visudo.client.gui;

import dev.visudo.core.BotNames;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Botlarga ism yozish oynasi. Bo'sh qoldirilgan bot odatdagi ismini oladi. */
public final class BotNameScreen extends Screen {
    private final List<String> names = new ArrayList<>();
    private final Consumer<List<String>> done;

    public BotNameScreen(int count, List<String> current, Consumer<List<String>> done) {
        super(Component.literal("Bot ismlari"));
        for (int i = 0; i < count; i++) names.add(i < current.size() ? current.get(i) : "");
        this.done = done;
    }

    @Override
    protected void init() {
        for (int i = 0; i < names.size(); i++) {
            int index = i;
            int x = width / 2 - 155 + (i % 2) * 160, y = 20 + (i / 2) * 22;
            EditBox box = new EditBox(font, x, y, 150, 18, Component.literal("bot " + (i + 1)));
            box.setMaxLength(16);
            box.setHint(Component.literal((i + 1) + "-bot ismi"));
            box.setValue(names.get(i));
            box.setTextColor(names.get(i).isEmpty() || BotNames.valid(names.get(i)) ? 0xFFFFFFFF : 0xFFFF7777);
            box.setResponder(text -> {
                names.set(index, text);
                box.setTextColor(text.isEmpty() || BotNames.valid(text) ? 0xFFFFFFFF : 0xFFFF7777);
            });
            addRenderableWidget(box);
        }
        addRenderableWidget(Button.builder(Component.literal("Tayyor"), b -> {
            onClose();
            done.accept(List.copyOf(names));
        }).bounds(width / 2 - 50, height - 28, 100, 20).build());
    }
}
