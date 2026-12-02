package net.mappleproject.mmail.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.mappleproject.mmail.ui.bedrock.BedrockTextConverter;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Map;

public class MessageManager {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private FileConfiguration messages;

    public MessageManager(FileConfiguration messages) {
        this.messages = messages;
    }

    public void reload(FileConfiguration messages) {
        this.messages = messages;
    }

    public String raw(String path, String fallback) {
        return messages.getString(path, fallback);
    }

    public String rawMessage(String key, String fallback) {
        return messages.getString("messages." + key, fallback);
    }

    public String prefix() {
        return messages.getString("prefix", "<dark_gray>[<gradient:#f5af19:#e17055><b>MMail</b></gradient>]</dark_gray> ");
    }

    public Component parse(String miniMessage) {
        return MM.deserialize(miniMessage);
    }

    public Component format(String key, Map<String, String> placeholders) {
        String template = applyPlaceholders(rawMessage(key, key), placeholders);
        return MM.deserialize(prefix() + template);
    }

    public Component formatUnprefixed(String path, String fallback, Map<String, String> placeholders) {
        String template = applyPlaceholders(raw(path, fallback), placeholders);
        return MM.deserialize(template);
    }

    public String formatBedrock(String path, String fallback, Map<String, String> placeholders) {
        String template = applyPlaceholders(raw(path, fallback), placeholders);
        return BedrockTextConverter.toLegacy(template);
    }

    public void send(CommandSender target, String key) {
        send(target, key, Map.of());
    }

    public void send(CommandSender target, String key, Map<String, String> placeholders) {
        if (target == null) {
            return;
        }
        target.sendMessage(format(key, placeholders));
    }

    public void sendRaw(CommandSender target, String path, String fallback, Map<String, String> placeholders) {
        if (target == null) {
            return;
        }
        target.sendMessage(formatUnprefixed(path, fallback, placeholders));
    }

    public static String applyPlaceholders(String template, Map<String, String> placeholders) {
        if (template == null) {
            return "";
        }
        if (placeholders == null || placeholders.isEmpty()) {
            return template;
        }
        String result = template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue() != null ? entry.getValue() : "");
        }
        return result;
    }
}
