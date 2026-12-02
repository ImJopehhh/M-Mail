package net.mappleproject.mmail.toast;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToastJsonSchemaTest {

    @Test
    void shouldBuildValidPaper121AdvancementJson() {
        String json = StaticAdvancementToastBackend.buildAdvancementJson(
                "minecraft:writable_book",
                "Surat Baru (/mail)",
                "Buka kotak masuk",
                "task"
        );

        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonObject display = root.getAsJsonObject("display");
        assertNotNull(display);
        assertEquals("minecraft:writable_book", display.getAsJsonObject("icon").get("id").getAsString());
        assertEquals("task", display.get("frame").getAsString());
        assertTrue(display.get("show_toast").getAsBoolean());
        assertFalse(display.get("announce_to_chat").getAsBoolean());
        assertTrue(display.get("hidden").getAsBoolean());
        assertTrue(root.has("criteria"));
    }
}
