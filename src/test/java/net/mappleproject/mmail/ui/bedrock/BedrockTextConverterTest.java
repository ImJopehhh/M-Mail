package net.mappleproject.mmail.ui.bedrock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BedrockTextConverterTest {

    @Test
    void shouldStripGradientsAndConvertBasicTagsToLegacyCodes() {
        String input = "<gradient:#f5af19:#e17055><b>MMAIL</b></gradient> <dark_gray>•</dark_gray> <gray>Kotak Masuk</gray>";

        String converted = BedrockTextConverter.toLegacy(input);

        assertFalse(converted.contains("<gradient"));
        assertFalse(converted.contains("</gradient>"));
        assertFalse(converted.contains("<gray>"));
        assertTrue(converted.contains("MMAIL"));
        assertTrue(converted.contains("§7Kotak Masuk"));
    }

    @Test
    void shouldConvertNewlineAndKnownHexColorsWithoutLeavingRawTags() {
        String input = "<color:#ffa502>»</color> <gray>Pengirim:</gray> <white>Budi</white><newline><red>Penting</red>";

        String converted = BedrockTextConverter.toLegacy(input);

        assertFalse(converted.contains("<"));
        assertFalse(converted.contains(">"));
        assertTrue(converted.contains("§6»"));
        assertTrue(converted.contains("§7Pengirim:"));
        assertTrue(converted.contains("§fBudi"));
        assertTrue(converted.contains("\n§cPenting"));
    }
}
