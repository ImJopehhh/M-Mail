package net.mappleproject.mmail.listener;

import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.service.NotificationService;
import net.mappleproject.mmail.ui.picker.MultiItemPickerGui;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

public class PlayerLifecycleListener implements Listener {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MailRepository repo;
    private final MailService mailService;
    private final NotificationService notifications;
    private final FloodgateHook floodgate;
    private final MultiItemPickerGui pickerGui;

    public PlayerLifecycleListener(Plugin plugin, ConfigManager config, MailRepository repo,
                                   MailService mailService, NotificationService notifications,
                                   FloodgateHook floodgate, MultiItemPickerGui pickerGui) {
        this.plugin = plugin;
        this.config = config;
        this.repo = repo;
        this.mailService = mailService;
        this.notifications = notifications;
        this.floodgate = floodgate;
        this.pickerGui = pickerGui;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        boolean bedrock = floodgate.isBedrockPlayer(uuid);

        repo.upsertUser(uuid, player.getName(), bedrock, System.currentTimeMillis())
                .thenCompose(ignored -> repo.fetchMailboxCounts(uuid))
                .thenAccept(counts -> {
                    mailService.refreshCountsAsync(uuid);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            mailService.processPendingRefundsOnJoin(player);
                        }
                    });
                    if (config.isJoinReminderEnabled() && (counts.unreadCount() > 0 || counts.unclaimedCount() > 0 || counts.pendingAckCount() > 0)) {
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                notifications.notifyReminder(player, counts.unreadCount(), counts.unclaimedCount(), counts.pendingAckCount());
                            }
                        }, config.getJoinReminderDelayTicks());
                    }
                });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        pickerGui.cleanupOnQuit(player);
        notifications.clearPlayer(uuid);
        mailService.evictPlayerCache(uuid);
        repo.upsertUser(uuid, player.getName(), floodgate.isBedrockPlayer(uuid), System.currentTimeMillis());
    }
}
