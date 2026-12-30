package dev.visudo.client.gui;

import dev.visudo.client.modules.BlockMarkModule;
import dev.visudo.core.BlockMarks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The list of block marks of this world: type to rename, click the colour to change it, X deletes. */
public final class BlockMarkScreen extends Screen {
    private static final int[] COLORS = {0xFFC857, 0xFF5555, 0x55FF55, 0x5599FF, 0xFF55FF, 0x55FFFF, 0xFF8800, 0xFFFFFF};
    private static final String[] COLOR_NAMES = {"sariq", "qizil", "yashil", "ko'k", "pushti", "havorang", "to'q sariq", "oq"};

    private final BlockMarks.Mark first;
    private int page = -1;

    public BlockMarkScreen() {
        this(null);
    }

    public BlockMarkScreen(BlockMarks.Mark first) {
        super(Component.literal("Belgilar"));
        this.first = first;
    }

    private static int colorIndex(int color) {
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == color) return i;
        return 0;
    }

    private static Component colorLabel(int color) {
        return Component.literal(COLOR_NAMES[colorIndex(color)]).withColor(color);
    }

    @Override
    protected void init() {
        List<BlockMarks.Mark> marks = new ArrayList<>();
        String world = BlockMarkModule.world(), dim = BlockMarkModule.dimension();
        for (BlockMarks.Mark m : BlockMarkModule.marks().all()) {
            if (m.world.equals(world) && m.dim.equals(dim)) marks.add(m);
        }
        int rows = Math.max(1, (height - 80) / 24);
        int pages = Math.max(1, (marks.size() + rows - 1) / rows);
        if (page < 0) page = first == null ? 0 : Math.max(0, marks.indexOf(first)) / rows;
        page = Math.min(page, pages - 1);
        int left = width / 2 - 155, y = 20;
        for (int i = page * rows; i < Math.min(marks.size(), (page + 1) * rows); i++) {
            BlockMarks.Mark m = marks.get(i);
            EditBox name = new EditBox(font, left, y, 140, 20, Component.literal("nom"));
            name.setMaxLength(BlockMarks.MAX_NAME);
            name.setValue(m.name);
            name.setResponder(text -> m.name = text);
            addRenderableWidget(name);
            if (m == first) setInitialFocus(name);
            addRenderableWidget(Button.builder(colorLabel(m.color), b -> {
                m.color = COLORS[(colorIndex(m.color) + 1) % COLORS.length];
                b.setMessage(colorLabel(m.color));
            }).bounds(left + 144, y, 70, 20).build());
            addRenderableWidget(Button.builder(Component.literal(m.x + " " + m.y + " " + m.z), b -> { })
                .bounds(left + 218, y, 70, 20).build()).active = false;
            addRenderableWidget(Button.builder(Component.literal("X"), b -> {
                BlockMarkModule.marks().all().remove(m);
                rebuildWidgets();
            }).bounds(left + 292, y, 20, 20).build());
            y += 24;
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("Keyingi " + (page + 1) + "/" + pages), b -> {
                page = (page + 1) % pages;
                rebuildWidgets();
            }).bounds(width / 2 - 155, height - 30, 100, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal(marks.isEmpty() ? "Belgi yo'q - yopish" : "Tayyor"), b -> onClose())
            .bounds(width / 2 - 50, height - 30, 100, 20).build());
    }

    @Override
    public void removed() {
        BlockMarkModule.save();
    }
}
