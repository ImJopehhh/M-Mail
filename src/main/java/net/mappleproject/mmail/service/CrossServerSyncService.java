package net.mappleproject.mmail.service;

import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.DatabaseManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CrossServerSyncService {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MailRepository repo;
    private final MailService mailService;
    private final NotificationService notifications;
    private final Set<String> seenKeys = Collections.newSetFromMap(
            Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > 1000;
                }
            })
    );
    private BukkitTask pollTask;
    private volatile long lastPollTimestamp = System.currentTimeMillis();

    public CrossServerSyncService(Plugin plugin, ConfigManager config, MailRepository repo,
                                  MailService mailService, NotificationService notifications) {
        this.plugin = plugin;
        this.config = config;
        this.repo = repo;
        this.mailService = mailService;
        this.notifications = notifications;
    }

    public void startIfConfigured(DatabaseManager.Dialect dialect) {
        stop();
        if (dialect != DatabaseManager.Dialect.MYSQL || !config.isSyncEnabled()) {
            return;
        }
        long periodTicks = config.getSyncPollIntervalSeconds() * 20L;
        this.lastPollTimestamp = System.currentTimeMillis();
        this.pollTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::pollOnlinePlayers, periodTicks, periodTicks);
    }

    public void stop() {
        if (pollTask != null) {
            pollTask.cancel();
            pollTask = null;
        }
    }

    private void pollOnlinePlayers() {
        long windowStart = lastPollTimestamp;
        lastPollTimestamp = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            repo.fetchInboxPage(uuid, MailFilter.UNREAD, "", 0, 5).thenAccept(list -> {
                mailService.refreshCountsAsync(uuid);
                for (MailMessage msg : list) {
                    if (msg.createdAt() >= windowStart - 2000L) {
                        String key = uuid + ":" + (msg.broadcast() ? "B:" : "M:") + msg.id();
                        if (seenKeys.add(key)) {
                            notifications.notifyNewMail(player, msg.category(), msg.senderName(), msg.subject());
                        }
                    }
                }
            });
        }
    }
}
