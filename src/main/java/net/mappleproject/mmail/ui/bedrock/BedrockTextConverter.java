package net.mappleproject.mmail.ui.bedrock;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BedrockTextConverter {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final Pattern GRADIENT_TAG = Pattern.compile("</?gradient(?::[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLOR_TAG = Pattern.compile("<(color:)?(#[0-9a-fA-F]{6})>", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOSING_COLOR_TAG = Pattern.compile("</(?:color|#[0-9a-fA-F]{6})>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_REMAINING_TAG = Pattern.compile("</?[a-zA-Z0-9_:#'\"\\s/.-]+>");

    private static final Map<String, String> TAG_MAP = Map.ofEntries(
            Map.entry("<newline>", "\n"),
            Map.entry("<br>", "\n"),
            Map.entry("<black>", "§0"),
            Map.entry("<dark_blue>", "§1"),
            Map.entry("<dark_green>", "§2"),
            Map.entry("<dark_aqua>", "§3"),
            Map.entry("<dark_red>", "§4"),
            Map.entry("<dark_purple>", "§5"),
            Map.entry("<gold>", "§6"),
            Map.entry("<gray>", "§7"),
            Map.entry("<grey>", "§7"),
            Map.entry("<dark_gray>", "§8"),
            Map.entry("<dark_grey>", "§8"),
            Map.entry("<blue>", "§9"),
            Map.entry("<green>", "§a"),
            Map.entry("<aqua>", "§b"),
            Map.entry("<red>", "§c"),
            Map.entry("<light_purple>", "§d"),
            Map.entry("<yellow>", "§e"),
            Map.entry("<white>", "§f"),
            Map.entry("<b>", "§l"),
            Map.entry("<bold>", "§l"),
            Map.entry("<i>", "§o"),
            Map.entry("<italic>", "§o"),
            Map.entry("<u>", "§n"),
            Map.entry("<underlined>", "§n"),
            Map.entry("<st>", "§m"),
            Map.entry("<strikethrough>", "§m"),
            Map.entry("<reset>", "§r"),
            Map.entry("<r>", "§r")
    );

    private static final Map<String, String> CLOSING_RESET_MAP = Map.ofEntries(
            Map.entry("</black>", "§r"),
            Map.entry("</dark_blue>", "§r"),
            Map.entry("</dark_green>", "§r"),
            Map.entry("</dark_aqua>", "§r"),
            Map.entry("</dark_red>", "§r"),
            Map.entry("</dark_purple>", "§r"),
            Map.entry("</gold>", "§r"),
            Map.entry("</gray>", "§r"),
            Map.entry("</grey>", "§r"),
            Map.entry("</dark_gray>", "§r"),
            Map.entry("</dark_grey>", "§r"),
            Map.entry("</blue>", "§r"),
            Map.entry("</green>", "§r"),
            Map.entry("</aqua>", "§r"),
            Map.entry("</red>", "§r"),
            Map.entry("</light_purple>", "§r"),
            Map.entry("</yellow>", "§r"),
            Map.entry("</white>", "§r"),
            Map.entry("</b>", "§r"),
            Map.entry("</bold>", "§r"),
            Map.entry("</i>", "§r"),
            Map.entry("</italic>", "§r"),
            Map.entry("</u>", "§r"),
            Map.entry("</underlined>", "§r"),
            Map.entry("</st>", "§r"),
            Map.entry("</strikethrough>", "§r")
    );

    private BedrockTextConverter() {
    }

    public static String toLegacy(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String text = GRADIENT_TAG.matcher(input).replaceAll("§6");
        Matcher hexMatcher = COLOR_TAG.matcher(text);
        StringBuilder hexResolved = new StringBuilder();
        while (hexMatcher.find()) {
            String hex = hexMatcher.group(2);
            hexMatcher.appendReplacement(hexResolved, Matcher.quoteReplacement(nearestLegacyCode(hex)));
        }
        hexMatcher.appendTail(hexResolved);
        text = CLOSING_COLOR_TAG.matcher(hexResolved.toString()).replaceAll("§r");

        for (Map.Entry<String, String> entry : TAG_MAP.entrySet()) {
            text = replaceCaseInsensitive(text, entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, String> entry : CLOSING_RESET_MAP.entrySet()) {
            text = replaceCaseInsensitive(text, entry.getKey(), entry.getValue());
        }

        text = ANY_REMAINING_TAG.matcher(text).replaceAll("");
        return text.replace("\\<", "<").replace("\\>", ">");
    }

    public static String componentToLegacy(Component component) {
        if (component == null) {
            return "";
        }
        Component flattened = component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        String legacy = LEGACY.serialize(flattened);
        // Strip Adventure hex legacy sequences (§x§r§r§g§g§b§b) into nearest 16-color Bedrock codes
        return stripLegacyHexCodes(legacy);
    }

    private static String stripLegacyHexCodes(String legacy) {
        if (legacy == null || !legacy.contains("§x")) {
            return legacy != null ? legacy : "";
        }
        StringBuilder out = new StringBuilder(legacy.length());
        for (int i = 0; i < legacy.length(); i++) {
            if (i + 13 < legacy.length() && legacy.charAt(i) == '§' && legacy.charAt(i + 1) == 'x') {
                StringBuilder hex = new StringBuilder("#");
                boolean valid = true;
                for (int j = 0; j < 6; j++) {
                    if (legacy.charAt(i + 2 + (j * 2)) != '§') {
                        valid = false;
                        break;
                    }
                    hex.append(legacy.charAt(i + 3 + (j * 2)));
                }
                if (valid) {
                    out.append(nearestLegacyCode(hex.toString()));
                    i += 13;
                    continue;
                }
            }
            out.append(legacy.charAt(i));
        }
        return out.toString();
    }

    private static String nearestLegacyCode(String hex) {
        TextColor parsed = TextColor.fromHexString(hex);
        if (parsed == null) {
            return "§f";
        }
        NamedTextColor nearest = NamedTextColor.nearestTo(parsed);
        return switch (nearest.toString()) {
            case "black" -> "§0";
            case "dark_blue" -> "§1";
            case "dark_green" -> "§2";
            case "dark_aqua" -> "§3";
            case "dark_red" -> "§4";
            case "dark_purple" -> "§5";
            case "gold" -> "§6";
            case "gray" -> "§7";
            case "dark_gray" -> "§8";
            case "blue" -> "§9";
            case "green" -> "§a";
            case "aqua" -> "§b";
            case "red" -> "§c";
            case "light_purple" -> "§d";
            case "yellow" -> "§e";
            default -> "§f";
        };
    }

    private static String replaceCaseInsensitive(String source, String target, String replacement) {
        return Pattern.compile(Pattern.quote(target), Pattern.CASE_INSENSITIVE)
                .matcher(source)
                .replaceAll(Matcher.quoteReplacement(replacement));
    }
}
