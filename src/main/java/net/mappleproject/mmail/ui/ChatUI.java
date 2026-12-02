package net.mappleproject.mmail.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

public final class ChatUI {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    public static final String DIVIDER = "<dark_gray><st>----------------------------------------</st></dark_gray>";

    private ChatUI() {
    }

    public static Component parse(String miniMessageText) {
        return MM.deserialize(miniMessageText);
    }

    public static void send(CommandSender sender, String miniMessageText) {
        sender.sendMessage(parse(miniMessageText));
    }

    public static void sendHeader(CommandSender sender, String title, String subtitle) {
        send(sender, "");
        send(sender, DIVIDER);
        send(sender, "  <gradient:#f5af19:#e17055><b>" + title + "</b></gradient> <dark_gray>•</dark_gray> <color:#f5f6fa><b>" + subtitle + "</b></color>");
        send(sender, DIVIDER);
    }

    public static void sendItem(CommandSender sender, String label, String value) {
        send(sender, "  <color:#ffa502>»</color> <gray>" + label + ":</gray> " + value);
    }

    public static void sendBullet(CommandSender sender, String text) {
        send(sender, "  <color:#ffa502>»</color> " + text);
    }

    public static void sendFooter(CommandSender sender) {
        send(sender, DIVIDER);
        send(sender, "");
    }
}
