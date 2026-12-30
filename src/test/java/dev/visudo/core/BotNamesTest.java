package dev.visudo.core;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class BotNamesTest {
    @Test
    public void badOrTakenNamesFallBack() {
        BotNames.setOffline(List.of("Ali", "a b", "Vali"));
        assertEquals("Ali", BotNames.offline(0, "B_1", n -> false));
        assertEquals("B_2", BotNames.offline(1, "B_2", n -> false));
        assertEquals("B_3", BotNames.offline(2, "B_3", n -> n.equals("Vali")));
        assertEquals("B_4", BotNames.offline(3, "B_4", n -> false));
    }

    @Test
    public void armyNamesAreUsedOnceInOrder() {
        BotNames.queueArmy(List.of("Sardor", "Botir"));
        assertEquals("Sardor", BotNames.army("x", n -> false));
        assertEquals("Botir", BotNames.army("x", n -> false));
        assertEquals("x", BotNames.army("x", n -> false));
    }
}
