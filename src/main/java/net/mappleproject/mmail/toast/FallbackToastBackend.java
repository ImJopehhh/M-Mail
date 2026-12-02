package net.mappleproject.mmail.toast;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

public class FallbackToastBackend implements ToastBackend {

    @Override
    public void sendToast(Player player, ToastStyle style, String title, String description, String iconMaterial) {
        if (player == null || !player.isOnline()) {
            return;
        }
        NamedTextColor accent = switch (style) {
            case STAFF_OFFICIAL -> NamedTextColor.RED;
            case ADMIN_COMPENSATION -> NamedTextColor.AQUA;
            case PLAYER_NEW_MAIL, UNREAD_REMINDER -> NamedTextColor.GOLD;
        };
        Component bar = Component.text("» ", NamedTextColor.GOLD)
                .append(Component.text(title, accent))
                .append(Component.text(" - ", NamedTextColor.DARK_GRAY))
                .append(Component.text(description, NamedTextColor.GRAY));
        player.sendActionBar(bar);
    }

    @Override
    public String name() {
        return "actionbar";
    }
}
