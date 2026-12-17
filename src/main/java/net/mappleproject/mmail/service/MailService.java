package net.mappleproject.mmail.service;

import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.api.event.MailAcknowledgeEvent;
import net.mappleproject.mmail.api.event.MailClaimEvent;
import net.mappleproject.mmail.api.event.MailDeleteEvent;
import net.mappleproject.mmail.api.event.MailReceiveEvent;
import net.mappleproject.mmail.api.event.MailSendEvent;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.integration.VaultHook;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.model.MailSendResult;
import net.mappleproject.mmail.security.InventoryCapacityChecker;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.ItemValidator;
import net.mappleproject.mmail.security.RateLimiter;
import net.mappleproject.mmail.security.TextSanitizer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public class MailService {

    public record ClaimOutcome(Status status, int itemCount, int missingSlots) {
        public enum Status {
            SUCCESS,
            ALREADY_CLAIMED_OR_EMPTY,
            ABORTED_INVENTORY_FULL,
            IN_FLIGHT_LOCKED,
            CANCELLED_BY_EVENT,
            ERROR
        }
    }

    private final Plugin plugin;
    private final MailRepository repo;
    private final ConfigManager config;
    private final RateLimiter rateLimiter;
    private final NotificationService notifications;
    private final VaultHook vaultHook;
    private final Set<String> inFlightClaims = ConcurrentHashMap.newKeySet();
    private final Map<UUID, MailRepository.MailboxCounts> cachedCounts = new ConcurrentHashMap<>();

    public MailService(Plugin plugin, MailRepository repo, ConfigManager config,
                       RateLimiter rateLimiter, NotificationService notifications, VaultHook vaultHook) {
        this.plugin = plugin;
        this.repo = repo;
        this.config = config;
        this.rateLimiter = rateLimiter;
        this.notifications = notifications;
        this.vaultHook = vaultHook;
    }

    public CompletableFuture<MailSendResult> sendMail(
            MailSendRequest req,
            BooleanSupplier withdrawAction,
            Consumer<List<ItemStack>> refundAction
    ) {
        String subject = TextSanitizer.sanitizeSubject(req.subject(), req.allowFormatting(), config.getMaxSubjectLength());
        String body = TextSanitizer.sanitizeBody(req.body(), req.allowFormatting(), config.getMaxBodyLength(), config.getMaxBodyLines());

        if (subject.isBlank() || body.isBlank()) {
            return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.INVALID_INPUT, "Subject and message body are required."));
        }

        boolean hasItems = !req.items().isEmpty();
        if (req.senderUuid() != null && !req.category().isStaffOrSystem()) {
            long cd = hasItems
                    ? rateLimiter.checkItemCooldownSeconds(req.senderUuid(), config.getItemSendCooldownSeconds(), req.bypassCooldown())
                    : rateLimiter.checkTextCooldownSeconds(req.senderUuid(), config.getTextSendCooldownSeconds(), req.bypassCooldown());
            if (cd > 0) {
                return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.COOLDOWN_ACTIVE, String.valueOf(cd)));
            }
            if (hasItems && !rateLimiter.canSendItemQuota(req.senderUuid(), req.items().size(), config.getMaxSentItemsPerHour(), req.bypassLimits())) {
                return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.QUOTA_EXCEEDED, String.valueOf(config.getMaxSentItemsPerHour())));
            }
        }

        // Validate every item before touching database or economy
        List<MailAttachment> serializedAttachments = new ArrayList<>();
        if (hasItems) {
            for (int i = 0; i < req.items().size(); i++) {
                ItemStack item = req.items().get(i);
                ItemValidator.Result check = ItemValidator.validateItem(item, req.bypassLimits(), req.bypassBlacklist(), config.getItemRules());
                if (!check.valid()) {
                    return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.ITEM_REJECTED, check.reason()));
                }
                serializedAttachments.add(ItemSerializer.serializeAttachment(i, item));
            }
        }

        return resolveRecipientUuid(req).thenCompose(recipientUuid -> {
            if (recipientUuid == null) {
                return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.RECIPIENT_NOT_FOUND, req.recipientName()));
            }
            if (req.senderUuid() != null && req.senderUuid().equals(recipientUuid) && !req.allowSelfSend()) {
                return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.SELF_SEND_FORBIDDEN, ""));
            }

            CompletableFuture<Boolean> mailboxCheck = (!hasItems || req.category().isStaffOrSystem() || req.bypassLimits())
                    ? CompletableFuture.completedFuture(true)
                    : repo.countPendingUnclaimedMailsForRecipient(recipientUuid)
                    .thenApply(count -> count < config.getMaxPendingUnclaimedPerRecipient());

            return mailboxCheck.thenCompose(hasSpace -> {
                if (!hasSpace) {
                    return CompletableFuture.completedFuture(MailSendResult.failure(MailSendResult.Status.MAILBOX_FULL, req.recipientName()));
                }

                CompletableFuture<MailSendResult> mainThreadGate = new CompletableFuture<>();
                runOnMainThread(() -> {
                    if (plugin != null && Bukkit.getServer() != null) {
                        MailSendEvent event = new MailSendEvent(req.senderUuid(), req.senderName(), recipientUuid, req.category(), subject, serializedAttachments.size());
                        Bukkit.getPluginManager().callEvent(event);
                        if (event.isCancelled()) {
                            mainThreadGate.complete(MailSendResult.failure(MailSendResult.Status.CANCELLED_BY_EVENT, ""));
                            return;
                        }
                    }

                    double cost = computeVaultCost(req);
                    if (cost > 0 && vaultHook != null && req.senderUuid() != null) {
                        OfflinePlayer senderPlayer = Bukkit.getOfflinePlayer(req.senderUuid());
                        if (!vaultHook.has(senderPlayer, cost)) {
                            mainThreadGate.complete(MailSendResult.failure(MailSendResult.Status.INSUFFICIENT_FUNDS, vaultHook.format(cost)));
                            return;
                        }
                    }

                    if (!withdrawAction.getAsBoolean()) {
                        mainThreadGate.complete(MailSendResult.failure(MailSendResult.Status.ITEM_REJECTED, "Inventory items no longer match or were moved."));
                        return;
                    }

                    if (cost > 0 && vaultHook != null && req.senderUuid() != null) {
                        if (!vaultHook.withdraw(Bukkit.getOfflinePlayer(req.senderUuid()), cost)) {
                            refundAction.accept(req.items());
                            mainThreadGate.complete(MailSendResult.failure(MailSendResult.Status.INSUFFICIENT_FUNDS, vaultHook.format(cost)));
                            return;
                        }
                    }

                    mainThreadGate.complete(MailSendResult.success(0L));
                });

                return mainThreadGate.thenCompose(gate -> {
                    if (!gate.isSuccess()) {
                        return CompletableFuture.completedFuture(gate);
                    }
                    Long expiresAt = computeExpiryTimestamp(req.category(), req.expireDays());
                    CompletableFuture<Long> createFuture = req.threadId() != null
                            ? repo.createMail(req.senderUuid(), req.senderName(), recipientUuid, req.category(),
                                    subject, body, req.requiresAck(), expiresAt, serializedAttachments, req.threadId())
                            : repo.createMail(req.senderUuid(), req.senderName(), recipientUuid, req.category(),
                                    subject, body, req.requiresAck(), expiresAt, serializedAttachments);
                    return createFuture.handle((mailId, err) -> {
                        if (err != null) {
                            runOnMainThread(() -> {
                                refundAction.accept(req.items());
                                double cost = computeVaultCost(req);
                                if (cost > 0 && vaultHook != null && req.senderUuid() != null) {
                                    vaultHook.deposit(Bukkit.getOfflinePlayer(req.senderUuid()), cost);
                                }
                            });
                            return MailSendResult.failure(MailSendResult.Status.DATABASE_ERROR, err.getMessage());
                        }

                        if (req.senderUuid() != null && !req.category().isStaffOrSystem()) {
                            if (hasItems) {
                                rateLimiter.recordItemSend(req.senderUuid(), req.items().size());
                            } else {
                                rateLimiter.recordTextSend(req.senderUuid());
                            }
                        }

                        if (config.isAuditEnabled() && (hasItems || req.category().isStaffOrSystem())) {
                            repo.recordAudit(req.senderUuid(), recipientUuid, "SEND_" + req.category().name(), mailId,
                                    "subject=" + subject + ", items=" + serializedAttachments.size());
                        }

                        refreshCountsAsync(recipientUuid);
                        runOnMainThread(() -> {
                            if (plugin != null && Bukkit.getServer() != null) {
                                Player onlineRecipient = Bukkit.getPlayer(recipientUuid);
                                if (onlineRecipient != null && onlineRecipient.isOnline()) {
                                    Bukkit.getPluginManager().callEvent(new MailReceiveEvent(onlineRecipient, mailId, false, req.category(), req.senderName(), subject));
                                    notifications.notifyNewMail(onlineRecipient, req.category(), req.senderName(), subject);
                                }
                            }
                        });
                        return MailSendResult.success(mailId);
                    });
                });
            });
        });
    }

    public CompletableFuture<ClaimOutcome> claimAttachments(Player player, long mailId, boolean broadcast) {
        return claimInternal(player, mailId, null, broadcast);
    }

    public CompletableFuture<ClaimOutcome> claimAttachment(Player player, long mailId, long attachmentId, boolean broadcast) {
        return claimInternal(player, mailId, attachmentId, broadcast);
    }

    private CompletableFuture<ClaimOutcome> claimInternal(Player player, long mailId, Long targetAttachmentId, boolean broadcast) {
        UUID playerUuid = player.getUniqueId();
        String lockKey = playerUuid + ":" + (broadcast ? "B:" : "M:") + mailId;
        if (!inFlightClaims.add(lockKey)) {
            return CompletableFuture.completedFuture(new ClaimOutcome(ClaimOutcome.Status.IN_FLIGHT_LOCKED, 0, 0));
        }

        return repo.fetchMailById(mailId, broadcast, playerUuid).thenCompose(opt -> {
            if (opt.isEmpty()) {
                inFlightClaims.remove(lockKey);
                return CompletableFuture.completedFuture(new ClaimOutcome(ClaimOutcome.Status.ALREADY_CLAIMED_OR_EMPTY, 0, 0));
            }
            MailMessage mail = opt.get();
            List<MailAttachment> targetAttachments = mail.attachments().stream()
                    .filter(att -> !att.isClaimed() && (targetAttachmentId == null || att.id() == targetAttachmentId))
                    .toList();
            if (targetAttachments.isEmpty()) {
                inFlightClaims.remove(lockKey);
                return CompletableFuture.completedFuture(new ClaimOutcome(ClaimOutcome.Status.ALREADY_CLAIMED_OR_EMPTY, 0, 0));
            }

            List<ItemStack> previewItems;
            try {
                previewItems = deserializeAll(targetAttachments);
            } catch (Throwable ex) {
                inFlightClaims.remove(lockKey);
                return CompletableFuture.completedFuture(new ClaimOutcome(ClaimOutcome.Status.ERROR, 0, 0));
            }

            CompletableFuture<ClaimOutcome> preCheck = new CompletableFuture<>();
            runOnMainThread(() -> {
                if (!player.isOnline()) {
                    preCheck.complete(new ClaimOutcome(ClaimOutcome.Status.ERROR, 0, 0));
                    return;
                }
                if (plugin != null && Bukkit.getServer() != null) {
                    MailClaimEvent event = new MailClaimEvent(player, mailId, broadcast, previewItems.size());
                    Bukkit.getPluginManager().callEvent(event);
                    if (event.isCancelled()) {
                        preCheck.complete(new ClaimOutcome(ClaimOutcome.Status.CANCELLED_BY_EVENT, 0, 0));
                        return;
                    }
                }
                int needed = InventoryCapacityChecker.requiredAdditionalSlots(player.getInventory().getStorageContents(), previewItems);
                if (needed > 0) {
                    preCheck.complete(new ClaimOutcome(ClaimOutcome.Status.ABORTED_INVENTORY_FULL, 0, needed));
                    return;
                }
                preCheck.complete(new ClaimOutcome(ClaimOutcome.Status.SUCCESS, previewItems.size(), 0));
            });

            return preCheck.thenCompose(pre -> {
                if (pre.status() != ClaimOutcome.Status.SUCCESS) {
                    inFlightClaims.remove(lockKey);
                    return CompletableFuture.completedFuture(pre);
                }

                long now = System.currentTimeMillis();
                CompletableFuture<List<MailAttachment>> atomicClaim;
                if (targetAttachmentId != null) {
                    atomicClaim = broadcast
                            ? repo.claimSingleBroadcastAttachmentAtomically(mailId, targetAttachmentId, playerUuid, now)
                            : repo.claimSingleMailAttachmentAtomically(mailId, targetAttachmentId, playerUuid, now);
                } else {
                    atomicClaim = broadcast
                            ? repo.claimBroadcastAttachmentsAtomically(mailId, playerUuid, now)
                            : repo.claimMailAttachmentsAtomically(mailId, playerUuid, now);
                }

                return atomicClaim.thenCompose(claimedAttachments -> {
                    if (claimedAttachments.isEmpty()) {
                        inFlightClaims.remove(lockKey);
                        return CompletableFuture.completedFuture(new ClaimOutcome(ClaimOutcome.Status.ALREADY_CLAIMED_OR_EMPTY, 0, 0));
                    }
                    List<Long> claimedIds = claimedAttachments.stream().map(MailAttachment::id).toList();
                    List<ItemStack> itemsToGive;
                    try {
                        itemsToGive = deserializeAll(claimedAttachments);
                    } catch (Throwable ex) {
                        rollbackClaimIds(mailId, broadcast, playerUuid, claimedIds);
                        inFlightClaims.remove(lockKey);
                        return CompletableFuture.completedFuture(new ClaimOutcome(ClaimOutcome.Status.ERROR, 0, 0));
                    }
                    CompletableFuture<ClaimOutcome> deliveryFuture = new CompletableFuture<>();

                    runOnMainThread(() -> {
                        try {
                            if (!player.isOnline()) {
                                rollbackClaimIds(mailId, broadcast, playerUuid, claimedIds);
                                deliveryFuture.complete(new ClaimOutcome(ClaimOutcome.Status.ERROR, 0, 0));
                                return;
                            }
                            int neededNow = InventoryCapacityChecker.requiredAdditionalSlots(player.getInventory().getStorageContents(), itemsToGive);
                            if (neededNow > 0) {
                                rollbackClaimIds(mailId, broadcast, playerUuid, claimedIds);
                                deliveryFuture.complete(new ClaimOutcome(ClaimOutcome.Status.ABORTED_INVENTORY_FULL, 0, neededNow));
                                return;
                            }
                            for (ItemStack item : itemsToGive) {
                                player.getInventory().addItem(item);
                            }
                            if (config.isAuditEnabled()) {
                                String auditAction = targetAttachmentId != null
                                        ? (broadcast ? "CLAIM_BROADCAST_ITEM" : "CLAIM_MAIL_ITEM")
                                        : (broadcast ? "CLAIM_BROADCAST" : "CLAIM_MAIL");
                                repo.recordAudit(playerUuid, playerUuid, auditAction, mailId, "items=" + itemsToGive.size());
                            }
                            refreshCountsAsync(playerUuid);
                            deliveryFuture.complete(new ClaimOutcome(ClaimOutcome.Status.SUCCESS, itemsToGive.size(), 0));
                        } finally {
                            inFlightClaims.remove(lockKey);
                        }
                    });

                    return deliveryFuture;
                });
            });
        }).whenComplete((res, err) -> {
            if (err != null) {
                inFlightClaims.remove(lockKey);
            }
        });
    }

    public CompletableFuture<Boolean> acknowledgeMail(Player player, long mailId) {
        return repo.acknowledgeMail(mailId, player.getUniqueId(), System.currentTimeMillis()).thenApply(ok -> {
            if (ok) {
                if (config.isAuditEnabled()) {
                    repo.recordAudit(player.getUniqueId(), player.getUniqueId(), "ACK_STAFF_MAIL", mailId, "acknowledged");
                }
                refreshCountsAsync(player.getUniqueId());
                runOnMainThread(() -> {
                    if (plugin != null && Bukkit.getServer() != null) {
                        Bukkit.getPluginManager().callEvent(new MailAcknowledgeEvent(player, mailId));
                    }
                });
            }
            return ok;
        });
    }

    public CompletableFuture<Boolean> deleteByRecipient(Player player, long mailId, boolean broadcast) {
        CompletableFuture<Boolean> eventGate = new CompletableFuture<>();
        runOnMainThread(() -> {
            if (plugin != null && Bukkit.getServer() != null) {
                MailDeleteEvent event = new MailDeleteEvent(player, mailId, broadcast);
                Bukkit.getPluginManager().callEvent(event);
                if (event.isCancelled()) {
                    eventGate.complete(false);
                    return;
                }
            }
            eventGate.complete(true);
        });

        return eventGate.thenCompose(allowed -> {
            if (!allowed) {
                return CompletableFuture.completedFuture(false);
            }
            CompletableFuture<Boolean> dbDelete = broadcast
                    ? repo.softDeleteBroadcastByRecipient(mailId, player.getUniqueId(), System.currentTimeMillis())
                    : repo.softDeleteByRecipient(mailId, player.getUniqueId());
            return dbDelete.thenApply(ok -> {
                if (ok) {
                    refreshCountsAsync(player.getUniqueId());
                }
                return ok;
            });
        });
    }

    public CompletableFuture<Boolean> deleteThreadByRecipient(Player player, long threadId) {
        CompletableFuture<Boolean> eventGate = new CompletableFuture<>();
        runOnMainThread(() -> {
            if (plugin != null && Bukkit.getServer() != null) {
                MailDeleteEvent event = new MailDeleteEvent(player, threadId, false);
                Bukkit.getPluginManager().callEvent(event);
                if (event.isCancelled()) {
                    eventGate.complete(false);
                    return;
                }
            }
            eventGate.complete(true);
        });

        return eventGate.thenCompose(allowed -> {
            if (!allowed) {
                return CompletableFuture.completedFuture(false);
            }
            return repo.softDeleteThreadByRecipient(threadId, player.getUniqueId()).thenApply(ok -> {
                if (ok) {
                    refreshCountsAsync(player.getUniqueId());
                }
                return ok;
            });
        });
    }

    public CompletableFuture<Void> refreshCountsAsync(UUID playerUuid) {
        CompletableFuture<MailRepository.MailboxCounts> future = repo.fetchMailboxCounts(playerUuid);
        if (future == null) {
            return CompletableFuture.completedFuture(null);
        }
        return future.thenAccept(counts -> cachedCounts.put(playerUuid, counts));
    }

    public MailRepository.MailboxCounts getCachedCounts(UUID playerUuid) {
        return cachedCounts.getOrDefault(playerUuid, new MailRepository.MailboxCounts(0, 0, 0));
    }

    public void evictPlayerCache(UUID playerUuid) {
        cachedCounts.remove(playerUuid);
    }

    public void persistEmergencyRefund(UUID playerUuid, List<ItemStack> items) {
        if (plugin == null || items == null || items.isEmpty()) {
            return;
        }
        File refundFile = new File(plugin.getDataFolder(), "pending-refunds.yml");
        YamlConfiguration yaml = refundFile.exists() ? YamlConfiguration.loadConfiguration(refundFile) : new YamlConfiguration();
        String key = playerUuid.toString() + "." + System.currentTimeMillis();
        List<ItemStack> existing = new ArrayList<>();
        List<?> raw = yaml.getList(key);
        if (raw != null) {
            for (Object obj : raw) {
                if (obj instanceof ItemStack is) {
                    existing.add(is);
                }
            }
        }
        existing.addAll(items);
        yaml.set(key, existing);
        try {
            yaml.save(refundFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to persist emergency refund for " + playerUuid + ": " + ex.getMessage());
        }
    }

    public void processPendingRefundsOnJoin(Player player) {
        if (plugin == null || player == null || !player.isOnline()) {
            return;
        }
        File refundFile = new File(plugin.getDataFolder(), "pending-refunds.yml");
        if (!refundFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(refundFile);
        var section = yaml.getConfigurationSection(player.getUniqueId().toString());
        if (section == null) {
            return;
        }
        List<ItemStack> toReturn = new ArrayList<>();
        for (String ts : section.getKeys(false)) {
            List<?> raw = section.getList(ts);
            if (raw != null) {
                for (Object obj : raw) {
                    if (obj instanceof ItemStack is) {
                        toReturn.add(is);
                    }
                }
            }
        }
        if (toReturn.isEmpty()) {
            return;
        }
        if (!InventoryCapacityChecker.canFitAll(player.getInventory().getStorageContents(), toReturn)) {
            return;
        }
        for (ItemStack item : toReturn) {
            player.getInventory().addItem(item);
        }
        yaml.set(player.getUniqueId().toString(), null);
        try {
            yaml.save(refundFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not update pending-refunds.yml: " + ex.getMessage());
        }
    }

    private void rollbackClaimIds(long mailId, boolean broadcast, UUID playerUuid, List<Long> attachmentIds) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return;
        }
        if (broadcast) {
            repo.rollbackBroadcastItemClaims(mailId, attachmentIds, playerUuid);
        } else {
            repo.rollbackMailAttachments(mailId, attachmentIds, playerUuid);
        }
    }

    private CompletableFuture<UUID> resolveRecipientUuid(MailSendRequest req) {
        if (req.recipientUuid() != null) {
            return CompletableFuture.completedFuture(req.recipientUuid());
        }
        String name = req.recipientName();
        if (name == null || name.isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        if (plugin != null && Bukkit.getServer() != null) {
            Player online = Bukkit.getPlayerExact(name);
            if (online != null) {
                return CompletableFuture.completedFuture(online.getUniqueId());
            }
            OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
            if (cached != null) {
                return CompletableFuture.completedFuture(cached.getUniqueId());
            }
        }
        return repo.findUserByName(name).thenApply(opt -> opt.map(u -> u.uuid()).orElse(null));
    }

    private double computeVaultCost(MailSendRequest req) {
        if (req.bypassCost() || req.category().isStaffOrSystem() || !config.isVaultCostEnabled()) {
            return 0.0;
        }
        return config.getVaultCostPerMail() + (req.items().size() * config.getVaultCostPerItem());
    }

    private Long computeExpiryTimestamp(MailCategory category, int requestedDays) {
        int days = requestedDays >= 0
                ? requestedDays
                : (category.isStaffCategory() ? config.getStaffExpiryDays() : config.getPlayerExpiryDays());
        if (days <= 0) {
            return null;
        }
        return System.currentTimeMillis() + (days * 86_400_000L);
    }

    private static List<ItemStack> deserializeAll(List<MailAttachment> attachments) {
        List<ItemStack> items = new ArrayList<>(attachments.size());
        for (MailAttachment att : attachments) {
            items.add(ItemSerializer.deserializeAttachment(att));
        }
        return items;
    }

    private void runOnMainThread(Runnable runnable) {
        if (plugin == null || Bukkit.getServer() == null || Bukkit.isPrimaryThread()) {
            runnable.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }
}
