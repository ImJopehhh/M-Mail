package net.mappleproject.mmail.toast;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.EnumMap;
import java.util.Map;

public class StaticAdvancementToastBackend implements ToastBackend {

    private static final Gson GSON = new Gson();
    private static final String CRITERION_KEY = "trigger";

    private final Plugin plugin;
    private final Map<ToastStyle, NamespacedKey> registeredKeys = new EnumMap<>(ToastStyle.class);

    public StaticAdvancementToastBackend(Plugin plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("deprecation")
    public void registerStaticPool(String playerTitle, String playerDesc,
                                   String staffTitle, String staffDesc,
                                   String broadcastTitle, String broadcastDesc,
                                   String reminderTitle, String reminderDesc) {
        registerOne(ToastStyle.PLAYER_NEW_MAIL, "toast_player", "minecraft:writable_book", playerTitle, playerDesc, "task");
        registerOne(ToastStyle.STAFF_OFFICIAL, "toast_staff", "minecraft:shield", staffTitle, staffDesc, "challenge");
        registerOne(ToastStyle.ADMIN_COMPENSATION, "toast_broadcast", "minecraft:chest", broadcastTitle, broadcastDesc, "goal");
        registerOne(ToastStyle.UNREAD_REMINDER, "toast_reminder", "minecraft:paper", reminderTitle, reminderDesc, "task");
    }

    @SuppressWarnings("deprecation")
    private void registerOne(ToastStyle style, String keyName, String icon, String title, String description, String frame) {
        NamespacedKey key = new NamespacedKey(plugin, keyName);
        registeredKeys.put(style, key);
        if (Bukkit.getAdvancement(key) == null) {
            String json = buildAdvancementJson(icon, title, description, frame);
            Bukkit.getUnsafe().loadAdvancement(key, json);
        }
    }

    public static String buildAdvancementJson(String iconMaterialKey, String title, String description, String frame) {
        JsonObject root = new JsonObject();
        root.add("display", ToastBackend.buildDisplayObject(iconMaterialKey, title, description, frame));

        JsonObject triggerObj = new JsonObject();
        triggerObj.addProperty("trigger", "minecraft:impossible");
        JsonObject criteria = new JsonObject();
        criteria.add(CRITERION_KEY, triggerObj);
        root.add("criteria", criteria);

        JsonArray reqInner = new JsonArray();
        reqInner.add(CRITERION_KEY);
        JsonArray reqOuter = new JsonArray();
        reqOuter.add(reqInner);
        root.add("requirements", reqOuter);

        return GSON.toJson(root);
    }

    @Override
    public void sendToast(Player player, ToastStyle style, String title, String description, String iconMaterial) {
        if (player == null || !player.isOnline()) {
            return;
        }
        NamespacedKey key = registeredKeys.get(style);
        if (key == null) {
            return;
        }
        Advancement advancement = Bukkit.getAdvancement(key);
        if (advancement == null) {
            return;
        }
        AdvancementProgress progress = player.getAdvancementProgress(advancement);
        if (!progress.isDone()) {
            progress.awardCriteria(CRITERION_KEY);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            AdvancementProgress latest = player.getAdvancementProgress(advancement);
            if (latest.getAwardedCriteria().contains(CRITERION_KEY)) {
                latest.revokeCriteria(CRITERION_KEY);
            }
        }, 2L);
    }

    @Override
    public String name() {
        return "static-advancement";
    }
}
