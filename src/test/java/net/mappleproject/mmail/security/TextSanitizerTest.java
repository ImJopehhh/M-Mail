package net.mappleproject.mmail.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextSanitizerTest {

    @Test
    void shouldEscapeMiniMessageTagsForRegularPlayers() {
        String malicious = "<click:run_command:'/pay Attacker 1000'><red>Claim Reward</red></click>";

        String result = TextSanitizer.sanitizeBody(malicious, false, 1000, 20);
        var parsed = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(result);

        assertTrue(result.contains("\\<click:run_command:'/pay Attacker 1000'>"));
        assertNull(parsed.clickEvent());
        assertTrue(parsed.children().stream().allMatch(c -> c.clickEvent() == null));
    }

    @Test
    void shouldAllowMiniMessageTagsWhenPermitted() {
        String formatted = "<gold>Pengumuman Resmi</gold>";

        String result = TextSanitizer.sanitizeBody(formatted, true, 1000, 20);

        assertEquals("<gold>Pengumuman Resmi</gold>", result);
    }

    @Test
    void shouldStripNewlinesFromSubjectAndTruncate() {
        String raw = "Judul\nInjeksi\r\nBarisPanjangSekali1234567890";

        String result = TextSanitizer.sanitizeSubject(raw, false, 16);

        assertFalse(result.contains("\n"));
        assertFalse(result.contains("\r"));
        assertEquals(16, result.length());
    }

    @Test
    void shouldEnforceMaxLinesOnBody() {
        String raw = "L1\nL2\nL3\nL4\nL5";

        String result = TextSanitizer.sanitizeBody(raw, false, 1000, 3);

        assertEquals("L1\nL2\nL3", result);
    }

    @Test
    void shouldStripControlCharactersAndSectionColorsFromRawInput() {
        String raw = "Halo \u0007§cAdmin";

        String result = TextSanitizer.sanitizeSubject(raw, false, 64);

        assertFalse(result.contains("\u0007"));
        assertFalse(result.contains("§"));
        assertEquals("Halo Admin", result);
    }
}
