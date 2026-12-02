package net.mappleproject.mmail.service;

import net.mappleproject.mmail.api.BroadcastRequest;
import net.mappleproject.mmail.api.event.MailReceiveEvent;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.TextSanitizer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class BroadcastService {

    private final Plugin plugin;
    private final MailRepository repo;
    private final ConfigManager config;
    private final NotificationService notifications;

    public BroadcastService(Plugin plugin, MailRepository repo, ConfigManager config, NotificationService notifications) {
        this.plugin = plugin;
        this.repo = repo;
        this.config = config;
        this.notifications = notifications;
    }

    public CompletableFuture<Long> sendBroadcast(BroadcastRequest req) {
        String subject = TextSanitizer.sanitizeSubject(req.subject(), true, config.getMaxSubjectLength());
        String body = TextSanitizer.sanitizeBody(req.body(), true, config.getMaxBodyLength(), config.getMaxBodyLines());

        List<MailAttachment> attachments = new ArrayList<>(req.items().size());
        for (int i = 0; i < req.items().size(); i++) {
            ItemStack item = req.items().get(i);
            attachments.add(ItemSerializer.serializeAttachment(i, item));
        }

        long now = System.currentTimeMillis();
        int expDays = req.expireDays() >= 0 ? req.expireDays() : config.getBroadcastExpiryDays();
        Long expiresAt = expDays > 0 ? now + (expDays * 86_400_000L) : null;

        if (req.scope() == BroadcastScope.ONLINE_NOW) {
            return sendOnlineOnlyDirectBatch(req, subject, body, expiresAt, attachments);
        }

        long registeredBeforeTs = req.includeFuture() ? Long.MAX_VALUE : now;
        long activeSinceTs = req.scope() == BroadcastScope.ACTIVE_DAYS
                ? Math.max(0L, now - (req.activeDays() * 86_400_000L))
                : 0L;

        return repo.createBroadcast(
                req.senderUuid(),
                req.senderName(),
                req.category(),
                subject,
                body,
                req.scope(),
                registeredBeforeTs,
                activeSinceTs,
                expiresAt,
                attachments
        ).thenApply(broadcastId -> {
            if (config.isAuditEnabled()) {
                repo.recordAudit(req.senderUuid(), null, "BROADCAST_" + req.scope().name(), broadcastId,
                        "subject=" + subject + ", items=" + attachments.size() + ", includeFuture=" + req.includeFuture());
            }
            notifyEligibleOnlinePlayers(req.category(), req.senderName(), subject, broadcastId, activeSinceTs);
            return broadcastId;
        });
    }

    private CompletableFuture<Long> sendOnlineOnlyDirectBatch(
            BroadcastRequest req,
            String subject,
            String body,
            Long expiresAt,
            List<MailAttachment> attachments
    ) {
        if (plugin == null || Bukkit.getServer() == null) {
            return CompletableFuture.completedFuture(0L);
        }
        List<Player> onlineSnapshot = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (onlineSnapshot.isEmpty()) {
            return CompletableFuture.completedFuture(0L);
        }

        List<CompletableFuture<Long>> tasks = new ArrayList<>(onlineSnapshot.size());
        for (Player target : onlineSnapshot) {
            CompletableFuture<Long> fut = repo.createMail(
                    req.senderUuid(),
                    req.senderName(),
                    target.getUniqueId(),
                    req.category(),
                    subject,
                    body,
                    false,
                    expiresAt,
                    attachments
            ).thenApply(mailId -> {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (target.isOnline()) {
                        Bukkit.getPluginManager().callEvent(new MailReceiveEvent(target, mailId, false, req.category(), req.senderName(), subject));
                        notifications.notifyNewMail(target, req.category(), req.senderName(), subject);
                    }
                });
                return mailId;
            });
            tasks.add(fut);
        }

        return CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0])).thenApply(ignored -> {
            if (config.isAuditEnabled()) {
                repo.recordAudit(req.senderUuid(), null, "BROADCAST_ONLINE_NOW", null,
                        "recipients=" + onlineSnapshot.size() + ", subject=" + subject);
            }
            return (long) onlineSnapshot.size();
        });
    }

    private void notifyEligibleOnlinePlayers(MailCategory category, String senderName, String subject, long broadcastId, long activeSinceTs) {
        if (plugin == null || Bukkit.getServer() == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (activeSinceTs <= 0L || player.getLastSeen() >= activeSinceTs || player.isOnline()) {
                    Bukkit.getPluginManager().callEvent(new MailReceiveEvent(player, broadcastId, true, category, senderName, subject));
                    notifications.notifyNewMail(player, category, senderName, subject);
                }
            }
        });
    }
}
