package net.mappleproject.mmail.security;

import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.regex.Pattern;

public final class TextSanitizer {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final Pattern LEGACY_SECTION_PATTERN = Pattern.compile("§[0-9a-fA-Fk-oK-OrRxX]?");
    private static final Pattern CONTROL_CHARS_PATTERN = Pattern.compile("[\\p{Cntrl}&&[^\n\t]]");

    private TextSanitizer() {
    }

    public static String sanitizeSubject(String raw, boolean allowFormatting, int maxLength) {
        if (raw == null) {
            return "";
        }
        String cleaned = stripUnsafeCharacters(raw)
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim();
        String truncated = truncate(cleaned, Math.max(1, maxLength));
        return allowFormatting ? truncated : MM.escapeTags(truncated);
    }

    public static String sanitizeBody(String raw, boolean allowFormatting, int maxLength, int maxLines) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        String cleaned = stripUnsafeCharacters(normalized).trim();
        String lineLimited = limitLines(cleaned, Math.max(1, maxLines));
        String truncated = truncate(lineLimited, Math.max(1, maxLength));
        return allowFormatting ? truncated : MM.escapeTags(truncated);
    }

    public static String escapeMiniMessage(String raw) {
        return raw == null ? "" : MM.escapeTags(raw);
    }

    private static String stripUnsafeCharacters(String text) {
        String withoutLegacy = LEGACY_SECTION_PATTERN.matcher(text).replaceAll("");
        return CONTROL_CHARS_PATTERN.matcher(withoutLegacy).replaceAll("");
    }

    private static String limitLines(String text, int maxLines) {
        String[] lines = text.split("\n", -1);
        if (lines.length <= maxLines) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < maxLines; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }

    private static String truncate(String text, int maxLength) {
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }
}
