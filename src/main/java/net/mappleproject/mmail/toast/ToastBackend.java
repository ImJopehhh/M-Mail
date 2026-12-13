package net.mappleproject.mmail.toast;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

public interface ToastBackend {

    enum ToastStyle {
        PLAYER_NEW_MAIL,
        STAFF_OFFICIAL,
        ADMIN_COMPENSATION,
        UNREAD_REMINDER
    }

    void sendToast(org.bukkit.entity.Player player, ToastStyle style, String title, String description, String iconMaterial);

    String name();

    static JsonObject buildDisplayObject(String iconKey, String title, String description, String frame) {
        JsonObject icon = new JsonObject();
        icon.addProperty("id", iconKey);

        String safeTitle = title != null ? title : "";
        String safeDesc = description != null ? description : "";
        String combinedTitle = (safeTitle.contains("\n") || safeTitle.contains("<newline>") || safeDesc.isBlank())
                ? safeTitle
                : safeTitle + "<newline><white>" + safeDesc + "</white>";

        MiniMessage mm = MiniMessage.miniMessage();
        JsonElement titleJson = GsonComponentSerializer.gson().serializeToTree(mm.deserialize(combinedTitle));
        JsonElement descJson = GsonComponentSerializer.gson().serializeToTree(
                safeDesc.isBlank() ? Component.empty() : mm.deserialize(safeDesc)
        );

        JsonObject display = new JsonObject();
        display.add("icon", icon);
        display.add("title", titleJson);
        display.add("description", descJson);
        display.addProperty("frame", frame);
        display.addProperty("show_toast", true);
        display.addProperty("announce_to_chat", false);
        display.addProperty("hidden", true);
        return display;
    }
}
