package net.mappleproject.mmail.toast;

import com.google.gson.JsonObject;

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

        JsonObject display = new JsonObject();
        display.add("icon", icon);
        display.addProperty("title", title);
        display.addProperty("description", description);
        display.addProperty("frame", frame);
        display.addProperty("show_toast", true);
        display.addProperty("announce_to_chat", false);
        display.addProperty("hidden", true);
        return display;
    }
}
