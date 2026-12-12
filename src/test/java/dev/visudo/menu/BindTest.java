package dev.visudo.menu;

import static org.junit.Assert.*;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import org.junit.Test;

public class BindTest {
    static final class Dummy extends Module {
        Dummy(String name) {
            super(name, "test", Category.MISC);
        }
    }

    private static Module module(String name) {
        Module m = Modules.get(name);
        if (m == null) {
            m = new Dummy(name);
            Modules.register(m);
        }
        Modules.setKey(m, -1);
        return m;
    }

    private static Model.Mod view(ClientModel model, String name) {
        for (Model.Cat c : model.categories()) {
            for (Model.Mod m : c.modules()) if (m.id().equals(name)) return m;
        }
        throw new AssertionError("module not shown: " + name);
    }

    @Test
    public void keyNames() {
        assertEquals("Yo'q", KeyNames.name(-1));
        assertEquals("G", KeyNames.name(71));
        assertEquals("5", KeyNames.name(53));
        assertEquals("F4", KeyNames.name(293));
        assertEquals("Num 3", KeyNames.name(323));
        assertEquals("Space", KeyNames.name(32));
        assertEquals("O'ng Shift", KeyNames.name(344));
        assertEquals("Tugma 999", KeyNames.name(999));
    }

    @Test
    public void pressingAKeyBindsIt() {
        module("bind-a");
        ClientModel model = new ClientModel(() -> { });
        Model.Mod v = view(model, "bind-a");
        assertEquals("Yo'q", v.bindText());
        assertFalse(model.binding());
        assertFalse("no bind is waiting, the key is not used", model.pressKey(71));

        v.startBind(false);
        assertTrue(model.binding());
        assertTrue(model.pressKey(71));
        assertFalse(model.binding());
        assertEquals("G", view(model, "bind-a").bindText());
        assertEquals(71, Modules.get("bind-a").key());
    }

    @Test
    public void escapeBackspaceAndDeleteClearTheBind() {
        for (int clear : new int[]{KeyNames.ESCAPE, KeyNames.BACKSPACE, KeyNames.DELETE}) {
            Module m = module("bind-b");
            Modules.setKey(m, 70);
            ClientModel model = new ClientModel(() -> { });
            view(model, "bind-b").startBind(true);
            assertTrue(model.pressKey(clear));
            assertEquals(-1, m.key());
            assertFalse(model.binding());
        }
    }

    @Test
    public void menuKeyCannotBeBound() {
        Module m = module("bind-c");
        ClientModel model = new ClientModel(() -> { });
        view(model, "bind-c").startBind(false);
        assertTrue(model.pressKey(KeyNames.RIGHT_SHIFT));
        assertTrue("still waiting for a real key", model.binding());
        assertEquals(-1, m.key());
        assertTrue(model.pressKey(72));
        assertEquals(72, m.key());
    }
}
