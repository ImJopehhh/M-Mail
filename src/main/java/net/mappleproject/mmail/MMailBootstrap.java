package net.mappleproject.mmail;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.mappleproject.mmail.toast.StaticAdvancementToastBackend;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class MMailBootstrap implements PluginBootstrap {

    private static final Gson GSON = new Gson();

    @Override
    public void bootstrap(BootstrapContext context) {
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY, event -> {
            try {
                Path datapackDir = context.getDataDirectory().resolve("toast-datapack");
                generateToastDatapack(context.getDataDirectory(), datapackDir);
                event.registrar().discoverPack(datapackDir, "mmail_toast", cfg -> cfg.autoEnableOnServerStart(true));
            } catch (IOException ex) {
                context.getLogger().warn("Failed to register MMail toast datapack: {}", ex.getMessage());
            }
        });
    }

    private void generateToastDatapack(Path dataDir, Path datapackDir) throws IOException {
        Files.createDirectories(datapackDir);
        Files.writeString(datapackDir.resolve("pack.mcmeta"), buildPackMcmeta(), StandardCharsets.UTF_8);

        Path advDir = datapackDir.resolve("data").resolve("mmail").resolve("advancement");
        Files.createDirectories(advDir);

        YamlConfiguration messages = loadMessagesIfExists(dataDir.resolve("messages.yml"));

        writeHiddenRoot(advDir);

        writeAdvancement(advDir, "toast_player.json",
                messages.getString("toast.player-icon", "minecraft:writable_book"),
                messages.getString("toast.player-title", "New Mail (/mail)"),
                messages.getString("toast.player-desc", "Open your inbox to read"),
                messages.getString("toast.player-frame", "task"));

        writeAdvancement(advDir, "toast_staff.json",
                messages.getString("toast.staff-icon", "minecraft:shield"),
                messages.getString("toast.staff-title", "Official Staff Notice (/mail)"),
                messages.getString("toast.staff-desc", "Read and acknowledge notice"),
                messages.getString("toast.staff-frame", "challenge"));

        writeAdvancement(advDir, "toast_broadcast.json",
                messages.getString("toast.broadcast-icon", "minecraft:chest"),
                messages.getString("toast.broadcast-title", "Server Compensation (/mail)"),
                messages.getString("toast.broadcast-desc", "Check inbox for items or news"),
                messages.getString("toast.broadcast-frame", "goal"));

        writeAdvancement(advDir, "toast_reminder.json",
                messages.getString("toast.reminder-icon", "minecraft:paper"),
                messages.getString("toast.reminder-title", "Unread Mail Waiting"),
                messages.getString("toast.reminder-desc", "Run /mail to open inbox"),
                messages.getString("toast.reminder-frame", "task"));
    }

    private static YamlConfiguration loadMessagesIfExists(Path messagesPath) {
        if (Files.isRegularFile(messagesPath)) {
            return YamlConfiguration.loadConfiguration(messagesPath.toFile());
        }
        return new YamlConfiguration();
    }

    private static void writeHiddenRoot(Path advDir) throws IOException {
        JsonObject triggerObj = new JsonObject();
        triggerObj.addProperty("trigger", "minecraft:impossible");
        JsonObject criteria = new JsonObject();
        criteria.add("trigger", triggerObj);

        JsonArray reqInner = new JsonArray();
        reqInner.add("trigger");
        JsonArray reqOuter = new JsonArray();
        reqOuter.add(reqInner);

        JsonObject root = new JsonObject();
        root.add("criteria", criteria);
        root.add("requirements", reqOuter);
        Files.writeString(advDir.resolve("root.json"), GSON.toJson(root), StandardCharsets.UTF_8);
    }

    private static void writeAdvancement(Path advDir, String fileName, String icon,
                                         String title, String desc, String frame) throws IOException {
        String normalizedIcon = normalizeNamespacedKey(icon, "minecraft:paper");
        String normalizedFrame = normalizeFrame(frame);
        String json = StaticAdvancementToastBackend.buildAdvancementJson(normalizedIcon, title, desc, normalizedFrame);
        JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
        obj.addProperty("parent", "mmail:root");
        Files.writeString(advDir.resolve(fileName), GSON.toJson(obj), StandardCharsets.UTF_8);
    }

    private static String normalizeNamespacedKey(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim().toLowerCase();
        return trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
    }

    private static String normalizeFrame(String raw) {
        if (raw == null) {
            return "task";
        }
        return switch (raw.trim().toLowerCase()) {
            case "challenge", "goal", "task" -> raw.trim().toLowerCase();
            default -> "task";
        };
    }

    private static String buildPackMcmeta() {
        JsonObject supported = new JsonObject();
        supported.addProperty("min_inclusive", 48);
        supported.addProperty("max_inclusive", 999);

        JsonArray minFormat = new JsonArray();
        minFormat.add(48);
        minFormat.add(0);

        JsonArray maxFormat = new JsonArray();
        maxFormat.add(999);
        maxFormat.add(0);

        JsonObject pack = new JsonObject();
        pack.addProperty("pack_format", 71);
        pack.add("supported_formats", supported);
        pack.add("min_format", minFormat);
        pack.add("max_format", maxFormat);
        pack.addProperty("description", "MMail static toast advancements");

        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return GSON.toJson(root);
    }
}
