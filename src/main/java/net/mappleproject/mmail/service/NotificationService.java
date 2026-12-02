package net.mappleproject.mmail.service;

import net.kyori.adventure.text.Component;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.toast.ToastBackend;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NotificationService {

    private static final class CoalesceState {
        long lastToastAtMs;
        int queuedCount;
    }

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private volatile ToastBackend toastBackend;
    private final Map<UUID, CoalesceState> coalesceMap = new ConcurrentHashMap<>();

    public NotificationService(Plugin plugin, ConfigManager config, MessageManager messages, ToastBackend toastBackend) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.toastBackend = toastBackend;
    }

    public void setToastBackend(ToastBackend toastBackend) {
        this.toastBackend = toastBackend;
    }

    public ToastBackend getToastBackend() {
        return toastBackend;
    }

    public void notifyNewMail(Player recipient, MailCategory category, String senderName, String subject) {
        if (recipient == null || !recipient.isOnline() || plugin == null) {
            return;
        }
        Runnable task = () -> {
            if (!recipient.isOnline()) {
                return;
            }
            messages.sendRaw(recipient, "messages.new-mail-chat-alert",
                    "<color:#ffa502>»</color> <gold>Surat Baru:</gold> <white>{subject}</white> <gray>dari</gray> <yellow>{sender}</yellow>",
                    Map.of("sender", senderName, "subject", subject));

            playNotificationSound(recipient);

            long now = System.currentTimeMillis();
            long windowMs = config.getToastCoalesceSeconds() * 1000L;
            CoalesceState state = coalesceMap.computeIfAbsent(recipient.getUniqueId(), ignored -> new CoalesceState());
            boolean sendToastNow;
            String title;
            String desc;

            synchronized (state) {
                if (now - state.lastToastAtMs >= windowMs) {
                    sendToastNow = true;
                    int extra = state.queuedCount;
                    state.queuedCount = 0;
                    state.lastToastAtMs = now;
                    if (extra > 0) {
                        title = (extra + 1) + " Surat Baru (/mail)";
                        desc = "Terakhir dari " + senderName;
                    } else {
                        title = switch (category) {
                            case STAFF_NOTICE, PUNISHMENT -> "Surat Resmi: " + truncate(subject, 24);
                            case ADMIN_BROADCAST, ADMIN_COMPENSATION -> "Info Server: " + truncate(subject, 24);
                            case PLAYER -> "Surat dari " + senderName;
                        };
                        desc = truncate(subject, 36);
                    }
                } else {
                    state.queuedCount++;
                    sendToastNow = false;
                    title = "";
                    desc = "";
                }
            }

            if (sendToastNow && toastBackend != null) {
                ToastBackend.ToastStyle style = switch (category) {
                    case STAFF_NOTICE, PUNISHMENT -> ToastBackend.ToastStyle.STAFF_OFFICIAL;
                    case ADMIN_BROADCAST, ADMIN_COMPENSATION -> ToastBackend.ToastStyle.ADMIN_COMPENSATION;
                    case PLAYER -> ToastBackend.ToastStyle.PLAYER_NEW_MAIL;
                };
                String icon = switch (category) {
                    case STAFF_NOTICE, PUNISHMENT -> "minecraft:shield";
                    case ADMIN_BROADCAST, ADMIN_COMPENSATION -> "minecraft:chest";
                    case PLAYER -> "minecraft:writable_book";
                };
                toastBackend.sendToast(recipient, style, title, desc, icon);
            }
        };

        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public void notifyReminder(Player player, int unread, int unclaimed, int pendingAck) {
        if (player == null || !player.isOnline() || plugin == null) {
            return;
        }
        if (unread <= 0 && unclaimed <= 0 && pendingAck <= 0) {
            return;
        }
        messages.sendRaw(player, "messages.join-reminder-chat",
                "<color:#ffa502>»</color> <gold>Pengingat Surat:</gold> <gray>{unread} belum dibaca, {unclaimed} item.</gray>",
                Map.of("unread", String.valueOf(unread), "unclaimed", String.valueOf(unclaimed)));

        if (toastBackend != null) {
            ToastBackend.ToastStyle style = pendingAck > 0
                    ? ToastBackend.ToastStyle.STAFF_OFFICIAL
                    : ToastBackend.ToastStyle.UNREAD_REMINDER;
            String title = pendingAck > 0
                    ? pendingAck + " Surat Staf Menunggu!"
                    : unread + " Surat Belum Dibaca";
            String desc = unclaimed > 0
                    ? unclaimed + " item menunggu di /mail"
                    : "Buka /mail untuk membaca";
            toastBackend.sendToast(player, style, title, desc, pendingAck > 0 ? "minecraft:shield" : "minecraft:paper");
        }
        playNotificationSound(player);
    }

    public void sendActionBar(Player player, String messagePath, Map<String, String> placeholders) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Component comp = messages.formatUnprefixed(messagePath, "", placeholders);
        player.sendActionBar(comp);
    }

    public void clearPlayer(UUID uuid) {
        coalesceMap.remove(uuid);
    }

    private void playNotificationSound(Player player) {
        String soundName = config.getToastSoundName();
        if (soundName == null || soundName.isBlank() || soundName.equalsIgnoreCase("NONE")) {
            return;
        }
        String keyPath = soundName.trim().toLowerCase(Locale.ROOT).replace('_', '.');
        NamespacedKey key = soundName.contains(":")
                ? NamespacedKey.fromString(soundName.trim().toLowerCase(Locale.ROOT))
                : NamespacedKey.minecraft(keyPath);
        if (key == null) {
            return;
        }
        Sound sound = Registry.SOUNDS.get(key);
        if (sound != null) {
            player.playSound(player.getLocation(), sound, config.getToastSoundVolume(), config.getToastSoundPitch());
        }
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }
}
