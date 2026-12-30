package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class BlockMarksTest {
    @Test
    public void savedMarksComeBack() throws IOException {
        Path file = Files.createTempFile("marks", ".json");
        BlockMarks a = new BlockMarks();
        a.all().add(new BlockMarks.Mark("w", "overworld", 1, 2, 3, "Mening sandig'im", 0xFF0000));
        a.save(file);
        BlockMarks b = new BlockMarks();
        b.load(file);
        assertEquals("Mening sandig'im", b.at("w", "overworld", 1, 2, 3).name);
        assertEquals(0xFF0000, b.at("w", "overworld", 1, 2, 3).color);
        assertNull(b.at("other", "overworld", 1, 2, 3));
        Files.delete(file);
    }
}
