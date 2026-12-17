package net.mappleproject.mmail.ui;

import net.mappleproject.mmail.api.BroadcastRequest;
import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.model.MailUser;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.service.BroadcastService;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.service.NotificationService;
import net.mappleproject.mmail.ui.bedrock.BedrockAdminForm;
import net.mappleproject.mmail.ui.bedrock.BedrockComposeForm;
import net.mappleproject.mmail.ui.bedrock.BedrockConfirmForm;
import net.mappleproject.mmail.ui.bedrock.BedrockHelpForm;
import net.mappleproject.mmail.ui.bedrock.BedrockInboxForm;
import net.mappleproject.mmail.ui.bedrock.BedrockReadForm;
import net.mappleproject.mmail.ui.bedrock.BedrockSentForm;
import net.mappleproject.mmail.ui.bedrock.BedrockStaffForm;
import net.mappleproject.mmail.ui.java.JavaAdminDialog;
import net.mappleproject.mmail.ui.java.JavaComposeDialog;
import net.mappleproject.mmail.ui.java.JavaConfirmDialog;
import net.mappleproject.mmail.ui.java.JavaHelpDialog;
import net.mappleproject.mmail.ui.java.JavaInboxDialog;
import net.mappleproject.mmail.ui.java.JavaReadDialog;
import net.mappleproject.mmail.ui.java.JavaSentDialog;
import net.mappleproject.mmail.ui.java.JavaStaffDialog;
import net.mappleproject.mmail.ui.picker.MultiItemPickerGui;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public class MailUIRouter {

    public record StaffRecipientCandidate(UUID uuid, String username, boolean online, long lastSeenAt) {
    }

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final MailRepository repo;
    private final MailService mailService;
    private final BroadcastService broadcastService;
    private final NotificationService notifications;
    private final FloodgateHook floodgate;
    private final MultiItemPickerGui pickerGui;
    private final Runnable reloadCallback;

    private final JavaInboxDialog javaInbox;
    private final JavaSentDialog javaSent;
    private final JavaReadDialog javaRead;
    private final JavaComposeDialog javaCompose;
    private final JavaConfirmDialog javaConfirm;
    private final JavaStaffDialog javaStaff;
    private final JavaAdminDialog javaAdmin;
    private final JavaHelpDialog javaHelp;

    private final BedrockInboxForm bedrockInbox;
    private final BedrockSentForm bedrockSent;
    private final BedrockReadForm bedrockRead;
    private final BedrockComposeForm bedrockCompose;
    private final BedrockConfirmForm bedrockConfirm;
    private final BedrockStaffForm bedrockStaff;
    private final BedrockAdminForm bedrockAdmin;
    private final BedrockHelpForm bedrockHelp;

    public MailUIRouter(Plugin plugin, ConfigManager config, MessageManager messages,
                        MailRepository repo, MailService mailService, BroadcastService broadcastService,
                        NotificationService notifications, FloodgateHook floodgate,
                        MultiItemPickerGui pickerGui, Runnable reloadCallback) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.repo = repo;
        this.mailService = mailService;
        this.broadcastService = broadcastService;
        this.notifications = notifications;
        this.floodgate = floodgate;
        this.pickerGui = pickerGui;
        this.reloadCallback = reloadCallback;

        this.javaInbox = new JavaInboxDialog(plugin, config);
        this.javaSent = new JavaSentDialog(plugin, config);
        this.javaRead = new JavaReadDialog(plugin, config);
        this.javaCompose = new JavaComposeDialog(plugin, config, messages);
        this.javaConfirm = new JavaConfirmDialog(plugin, config);
        this.javaStaff = new JavaStaffDialog(plugin, config, messages);
        this.javaAdmin = new JavaAdminDialog(plugin, config, messages);
        this.javaHelp = new JavaHelpDialog(plugin, config);

        this.bedrockInbox = new BedrockInboxForm(plugin, messages, floodgate);
        this.bedrockSent = new BedrockSentForm(plugin, messages, floodgate);
        this.bedrockRead = new BedrockReadForm(plugin, messages, floodgate);
        this.bedrockCompose = new BedrockComposeForm(plugin, config, messages, floodgate);
        this.bedrockConfirm = new BedrockConfirmForm(plugin, messages, floodgate);
        this.bedrockStaff = new BedrockStaffForm(plugin, config, messages, floodgate);
        this.bedrockAdmin = new BedrockAdminForm(plugin, config, messages, floodgate);
        this.bedrockHelp = new BedrockHelpForm(plugin, config, messages, floodgate);
    }

    public boolean isBedrock(Player player) {
        return floodgate.isBedrockPlayer(player.getUniqueId());
    }

    public void openInbox(Player player) {
        openInbox(player, MailFilter.ALL, "", 0);
    }

    public void openInbox(Player player, MailFilter filter, String searchQuery, int page) {
        int pageSize = config.getInboxPageSize();
        int offset = Math.max(0, page) * pageSize;

        var countsFuture = repo.fetchMailboxCounts(player.getUniqueId());
        var listFuture = repo.fetchInboxPage(player.getUniqueId(), filter, searchQuery, offset, pageSize + 1);

        countsFuture.thenCombine(listFuture, (counts, items) -> {
            boolean hasNext = items.size() > pageSize;
            List<MailMessage> pageItems = hasNext ? items.subList(0, pageSize) : items;
            runOnMain(player, () -> {
                if (isBedrock(player)) {
                    bedrockInbox.show(player, this, counts, pageItems, filter, searchQuery, page, hasNext);
                } else {
                    javaInbox.show(player, this, counts, pageItems, filter, searchQuery, page, hasNext);
                }
            });
            return null;
        });
    }

    public void openSentBox(Player player, int page) {
        int pageSize = config.getInboxPageSize();
        int offset = Math.max(0, page) * pageSize;

        repo.fetchSentPage(player.getUniqueId(), offset, pageSize + 1).thenAccept(items -> {
            boolean hasNext = items.size() > pageSize;
            List<MailMessage> pageItems = hasNext ? items.subList(0, pageSize) : items;
            runOnMain(player, () -> {
                if (isBedrock(player)) {
                    bedrockSent.show(player, this, pageItems, page, hasNext);
                } else {
                    javaSent.show(player, this, pageItems, page, hasNext);
                }
            });
        });
    }

    public void openRead(Player player, long mailId, boolean broadcast, MailFilter filter, String search, int page) {
        openRead(player, mailId, broadcast, 0, filter, search, page);
    }

    public void openRead(Player player, long mailId, boolean broadcast, int threadPage, MailFilter filter, String search, int page) {
        java.util.UUID viewer = player.getUniqueId();
        if (broadcast) {
            repo.markRead(mailId, true, viewer)
                    .thenCompose(ignored -> repo.fetchMailById(mailId, true, viewer))
                    .thenAccept(opt -> {
                        mailService.refreshCountsAsync(viewer);
                        runOnMain(player, () -> {
                            if (opt.isEmpty()) {
                                messages.send(player, "invalid-input", Map.of("reason", "Mail was not found or has already been removed."));
                                openInbox(player, filter, search, page);
                                return;
                            }
                            List<MailMessage> single = List.of(opt.get());
                            if (isBedrock(player)) {
                                bedrockRead.show(player, this, single, threadPage, filter, search, page);
                            } else {
                                javaRead.show(player, this, single, threadPage, filter, search, page);
                            }
                        });
                    });
            return;
        }

        repo.fetchMailById(mailId, false, viewer).thenCompose(opt -> {
            if (opt.isEmpty()) {
                return java.util.concurrent.CompletableFuture.completedFuture(List.<MailMessage>of());
            }
            long threadId = opt.get().effectiveThreadId();
            return repo.markThreadRead(threadId, viewer)
                    .thenCompose(ignored -> repo.fetchThreadMessages(threadId, viewer));
        }).thenAccept(threadMessages -> {
            mailService.refreshCountsAsync(viewer);
            runOnMain(player, () -> {
                if (threadMessages.isEmpty()) {
                    messages.send(player, "invalid-input", Map.of("reason", "Mail was not found or has already been removed."));
                    openInbox(player, filter, search, page);
                    return;
                }
                if (isBedrock(player)) {
                    bedrockRead.show(player, this, threadMessages, threadPage, filter, search, page);
                } else {
                    javaRead.show(player, this, threadMessages, threadPage, filter, search, page);
                }
            });
        });
    }

    public void openReply(Player player, List<MailMessage> threadMessages,
                          MailFilter returnFilter, String returnSearch, int returnPage) {
        if (threadMessages == null || threadMessages.isEmpty()) {
            openInbox(player, returnFilter, returnSearch, returnPage);
            return;
        }
        MailMessage latest = threadMessages.get(0);
        MailMessage root = threadMessages.get(threadMessages.size() - 1);
        java.util.UUID viewer = player.getUniqueId();

        String recipientName = null;
        for (MailMessage m : threadMessages) {
            if (m.senderUuid() != null && !m.senderUuid().equals(viewer)
                    && m.senderName() != null && !m.senderName().isBlank()) {
                recipientName = m.senderName();
                break;
            }
        }
        if (recipientName == null) {
            for (MailMessage m : threadMessages) {
                if (m.recipientUuid() != null && !m.recipientUuid().equals(viewer)) {
                    String resolved = org.bukkit.Bukkit.getOfflinePlayer(m.recipientUuid()).getName();
                    if (resolved != null && !resolved.isBlank()) {
                        recipientName = resolved;
                        break;
                    }
                }
            }
        }
        if (recipientName == null || recipientName.isBlank()) {
            recipientName = latest.senderName();
        }

        String rawSubject = root.subject() != null && !root.subject().isBlank() ? root.subject() : latest.subject();
        if (rawSubject == null || rawSubject.isBlank()) {
            rawSubject = "Conversation";
        }
        String cleanSubject = rawSubject.replaceFirst("^(?i)(Re:\\s*)+", "").trim();
        String reSubject = "Re: " + (cleanSubject.isBlank() ? rawSubject : cleanSubject);

        DraftSession draft = new DraftSession(DraftSession.Mode.PLAYER_COMPOSE);
        draft.setRecipient(recipientName);
        draft.setSubject(reSubject);
        draft.setThreadId(latest.effectiveThreadId());

        boolean latestIsSelf = latest.senderUuid() != null && latest.senderUuid().equals(viewer);
        String quoteSender = latestIsSelf ? player.getName() + " (You)" : latest.senderName();
        draft.setReplyQuoteHeader(quoteSender + " • " + MailUiHelper.formatTime(latest.createdAt()) + " (Latest)");
        draft.setReplyQuoteBody(latest.body());

        if (isBedrock(player)) {
            bedrockCompose.show(player, this, draft);
        } else {
            javaCompose.showReplyForm(player, this, draft,
                    () -> openRead(player, latest.id(), latest.broadcast(), 0, returnFilter, returnSearch, returnPage));
        }
    }

    public void openCompose(Player player, String prefilledRecipient) {
        DraftSession draft = new DraftSession(DraftSession.Mode.PLAYER_COMPOSE);
        if (prefilledRecipient != null && !prefilledRecipient.isBlank()) {
            String trimmed = prefilledRecipient.trim();
            draft.setRecipient(trimmed);
            draft.setTargetOnline(Bukkit.getPlayerExact(trimmed) != null);
            if (isBedrock(player)) {
                bedrockCompose.show(player, this, draft);
            } else {
                javaCompose.showComposeForm(player, this, draft);
            }
            return;
        }
        if (isBedrock(player)) {
            bedrockCompose.show(player, this, draft);
        } else {
            javaCompose.showPlayerSearch(player, this, draft);
        }
    }

    public List<StaffRecipientCandidate> getOnlineVisibleRecipients(Player viewer, int maxResults) {
        List<StaffRecipientCandidate> list = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(viewer.getUniqueId()) && viewer.canSee(online)) {
                list.add(new StaffRecipientCandidate(
                        online.getUniqueId(), online.getName(), true, System.currentTimeMillis()
                ));
            }
        }
        list.sort((a, b) -> a.username().compareToIgnoreCase(b.username()));
        return list.size() > maxResults ? List.copyOf(list.subList(0, maxResults)) : List.copyOf(list);
    }

    public void searchPlayerRecipients(Player viewer, String rawQuery, Consumer<List<StaffRecipientCandidate>> callback) {
        searchRecipients(viewer, rawQuery, 10, true, true, callback);
    }

    public void openStaffPanel(Player player) {
        if (isBedrock(player)) {
            DraftSession draft = new DraftSession(DraftSession.Mode.STAFF_SEND);
            bedrockStaff.show(player, this, draft);
        } else {
            javaStaff.show(player, this);
        }
    }

    public void openStaffHistory(Player player) {
        repo.fetchStaffMailHistory(20).thenAccept(list -> runOnMain(player, () -> {
            if (!isBedrock(player)) {
                javaStaff.showHistory(player, this, list);
            }
        }));
    }

    public void searchStaffRecipients(Player staff, String rawQuery, Consumer<List<StaffRecipientCandidate>> callback) {
        searchRecipients(staff, rawQuery, 15, false, false, callback);
    }

    private void searchRecipients(Player viewer, String rawQuery, int maxResults,
                                  boolean excludeSelf, boolean respectVanish,
                                  Consumer<List<StaffRecipientCandidate>> callback) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        String lowerQuery = query.toLowerCase(Locale.ROOT);
        Map<UUID, StaffRecipientCandidate> onlineMap = new LinkedHashMap<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (excludeSelf && online.getUniqueId().equals(viewer.getUniqueId())) {
                continue;
            }
            if (respectVanish && !viewer.canSee(online)) {
                continue;
            }
            if (lowerQuery.isEmpty() || online.getName().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
                onlineMap.put(online.getUniqueId(), new StaffRecipientCandidate(
                        online.getUniqueId(), online.getName(), true, System.currentTimeMillis()
                ));
            }
        }

        repo.searchRegisteredUsers(query, Math.max(30, maxResults * 2)).thenAccept(dbUsers -> {
            List<StaffRecipientCandidate> combined = new ArrayList<>();
            Set<String> seenNames = new HashSet<>();
            List<StaffRecipientCandidate> onlineList = new ArrayList<>(onlineMap.values());
            onlineList.sort((a, b) -> {
                int scoreA = matchScore(a.username(), lowerQuery);
                int scoreB = matchScore(b.username(), lowerQuery);
                return scoreA != scoreB ? Integer.compare(scoreA, scoreB) : a.username().compareToIgnoreCase(b.username());
            });
            for (StaffRecipientCandidate onlineCandidate : onlineList) {
                if (combined.size() >= maxResults) {
                    break;
                }
                if (seenNames.add(onlineCandidate.username().toLowerCase(Locale.ROOT))) {
                    combined.add(onlineCandidate);
                }
            }

            for (MailUser u : dbUsers) {
                if (combined.size() >= maxResults) {
                    break;
                }
                if (excludeSelf && (u.uuid().equals(viewer.getUniqueId()) || u.username().equalsIgnoreCase(viewer.getName()))) {
                    continue;
                }
                String lowerName = u.username().toLowerCase(Locale.ROOT);
                if (!onlineMap.containsKey(u.uuid()) && seenNames.add(lowerName)) {
                    combined.add(new StaffRecipientCandidate(u.uuid(), u.username(), false, u.lastSeenAt()));
                }
            }
            if (combined.size() > maxResults) {
                combined = combined.subList(0, maxResults);
            }
            List<StaffRecipientCandidate> finalResults = List.copyOf(combined);
            runOnMain(viewer, () -> callback.accept(finalResults));
        });
    }

    private static int matchScore(String username, String lowerQuery) {
        if (lowerQuery.isEmpty()) {
            return 0;
        }
        String lower = username.toLowerCase(Locale.ROOT);
        if (lower.equals(lowerQuery)) {
            return 0;
        }
        if (lower.startsWith(lowerQuery)) {
            return 1;
        }
        return 2;
    }

    public void openStaffPicker(Player player, DraftSession draft,
                                Consumer<DraftSession> onComplete, Consumer<DraftSession> onCancel) {
        if (!isBedrock(player)) {
            player.closeDialog();
        }
        boolean bypassByteLimit = player.hasPermission("mmail.send.item.bypass.limit") || player.hasPermission("mmail.admin");
        boolean bypassBlacklist = player.hasPermission("mmail.send.item.bypass.blacklist") || player.hasPermission("mmail.admin") || player.hasPermission("mmail.staff");
        pickerGui.open(player, draft, 27, bypassByteLimit, bypassBlacklist, onComplete, onCancel);
    }

    public void openBroadcastPicker(Player player, DraftSession draft,
                                    Consumer<DraftSession> onComplete, Consumer<DraftSession> onCancel) {
        if (!isBedrock(player)) {
            player.closeDialog();
        }
        boolean bypassLim = player.hasPermission("mmail.send.item.bypass.limit") || player.hasPermission("mmail.admin");
        boolean bypassBl = player.hasPermission("mmail.send.item.bypass.blacklist") || player.hasPermission("mmail.admin");
        pickerGui.open(player, draft, 27, bypassLim, bypassBl, onComplete, onCancel);
    }

    public void openAdminPortal(Player player) {
        repo.fetchServerStats().thenAccept(stats -> runOnMain(player, () -> {
            String toastName = notifications.getToastBackend() != null ? notifications.getToastBackend().name() : "none";
            if (isBedrock(player)) {
                bedrockAdmin.showPortal(player, this, stats, toastName);
            } else {
                javaAdmin.showPortal(player, this, stats, toastName);
            }
        }));
    }

    public void openHelp(Player player) {
        if (isBedrock(player)) {
            bedrockHelp.show(player, this);
        } else {
            javaHelp.show(player, this);
        }
    }

    public void openMultiItemPicker(Player player, DraftSession draft, int maxSlots,
                                    Consumer<DraftSession> onComplete, Consumer<DraftSession> onCancel) {
        if (!isBedrock(player)) {
            player.closeDialog();
        }
        boolean bypassLim = player.hasPermission("mmail.send.item.bypass.limit") || player.hasPermission("mmail.admin") || player.hasPermission("mmail.staff");
        boolean bypassBl = player.hasPermission("mmail.send.item.bypass.blacklist") || player.hasPermission("mmail.admin") || player.hasPermission("mmail.staff");
        pickerGui.open(player, draft, maxSlots, bypassLim, bypassBl, onComplete, onCancel);
    }

    public void claimAndRefresh(Player player, long mailId, boolean broadcast, MailFilter filter, String search, int page) {
        claimAndRefresh(player, mailId, broadcast, 0, filter, search, page);
    }

    public void claimAndRefresh(Player player, long mailId, boolean broadcast, int threadPage, MailFilter filter, String search, int page) {
        mailService.claimAttachments(player, mailId, broadcast).thenAccept(outcome -> handleClaimOutcomeAndRefresh(player, outcome, mailId, broadcast, threadPage, filter, search, page));
    }

    public void claimItemAndRefresh(Player player, long mailId, long attachmentId, boolean broadcast, int threadPage, MailFilter filter, String search, int page) {
        mailService.claimAttachment(player, mailId, attachmentId, broadcast).thenAccept(outcome -> handleClaimOutcomeAndRefresh(player, outcome, mailId, broadcast, threadPage, filter, search, page));
    }

    private void handleClaimOutcomeAndRefresh(Player player, MailService.ClaimOutcome outcome, long mailId, boolean broadcast,
                                              int threadPage, MailFilter filter, String search, int page) {
        runOnMain(player, () -> {
            switch (outcome.status()) {
                case SUCCESS -> messages.send(player, "mail-claimed-success", Map.of("count", String.valueOf(outcome.itemCount())));
                case ABORTED_INVENTORY_FULL -> messages.send(player, "mail-claim-aborted-full", Map.of("needed", String.valueOf(outcome.missingSlots())));
                case ALREADY_CLAIMED_OR_EMPTY -> messages.send(player, "invalid-input", Map.of("reason", "Items have already been claimed or attachment is empty."));
                case IN_FLIGHT_LOCKED -> messages.send(player, "invalid-input", Map.of("reason", "Claim is already in progress, please wait a moment."));
                default -> messages.send(player, "db-error");
            }
            openRead(player, mailId, broadcast, threadPage, filter, search, page);
        });
    }

    public void claimThreadAll(Player player, List<MailMessage> threadMessages, int threadPage,
                               MailFilter filter, String search, int page) {
        if (threadMessages == null || threadMessages.isEmpty()) {
            openInbox(player, filter, search, page);
            return;
        }
        MailMessage latest = threadMessages.get(0);
        java.util.UUID viewer = player.getUniqueId();
        List<MailMessage> targets = threadMessages.stream()
                .filter(m -> m.hasUnclaimedItems() && (m.broadcast() || (m.recipientUuid() != null && m.recipientUuid().equals(viewer))))
                .toList();
        if (targets.isEmpty()) {
            openRead(player, latest.id(), latest.broadcast(), threadPage, filter, search, page);
            return;
        }

        java.util.concurrent.atomic.AtomicInteger claimedTotal = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger missingSlots = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger lockErrors = new java.util.concurrent.atomic.AtomicInteger(0);

        java.util.concurrent.CompletableFuture<Void> chain = java.util.concurrent.CompletableFuture.completedFuture(null);
        for (MailMessage target : targets) {
            chain = chain.thenCompose(ignored -> {
                if (missingSlots.get() > 0) {
                    return java.util.concurrent.CompletableFuture.completedFuture(null);
                }
                return mailService.claimAttachments(player, target.id(), target.broadcast())
                        .thenAccept(outcome -> {
                            switch (outcome.status()) {
                                case SUCCESS -> claimedTotal.addAndGet(outcome.itemCount());
                                case ABORTED_INVENTORY_FULL -> missingSlots.set(outcome.missingSlots());
                                case IN_FLIGHT_LOCKED -> lockErrors.incrementAndGet();
                                default -> {}
                            }
                        });
            });
        }

        chain.thenRun(() -> runOnMain(player, () -> {
            if (claimedTotal.get() > 0) {
                messages.send(player, "mail-claimed-success", Map.of("count", String.valueOf(claimedTotal.get())));
            }
            if (missingSlots.get() > 0) {
                messages.send(player, "mail-claim-aborted-full", Map.of("needed", String.valueOf(missingSlots.get())));
            } else if (claimedTotal.get() == 0 && lockErrors.get() > 0) {
                messages.send(player, "invalid-input", Map.of("reason", "Claim is already in progress, please wait a moment."));
            }
            openRead(player, latest.id(), latest.broadcast(), threadPage, filter, search, page);
        }));
    }

    public void acknowledgeAndRefresh(Player player, long mailId, MailFilter filter, String search, int page) {
        acknowledgeAndRefresh(player, mailId, 0, filter, search, page);
    }

    public void acknowledgeAndRefresh(Player player, long mailId, int threadPage, MailFilter filter, String search, int page) {
        mailService.acknowledgeMail(player, mailId).thenAccept(ok -> runOnMain(player, () -> {
            if (ok) {
                messages.send(player, "mail-acknowledged");
            }
            openRead(player, mailId, false, threadPage, filter, search, page);
        }));
    }

    public void confirmDelete(Player player, MailMessage msg, MailFilter filter, String search, int page) {
        confirmDeleteThread(player, msg, 0, filter, search, page);
    }

    public void confirmDeleteThread(Player player, MailMessage msg, MailFilter filter, String search, int page) {
        confirmDeleteThread(player, msg, 0, filter, search, page);
    }

    public void confirmDeleteThread(Player player, MailMessage msg, int threadPage, MailFilter filter, String search, int page) {
        String summary = "<color:#ffa502><b>» CONFIRM DELETE MAIL «</b></color><newline>"
                + "<gray>Are you sure you want to delete <white><b>"
                + TextSanitizer.escapeMiniMessage(msg.subject()) + "</b></white>?</gray>";

        showConfirm(player, "Confirm Delete", summary, List.of(),
                () -> {
                    java.util.concurrent.CompletableFuture<Boolean> delFuture = msg.broadcast()
                            ? mailService.deleteByRecipient(player, msg.id(), true)
                            : mailService.deleteThreadByRecipient(player, msg.effectiveThreadId());
                    delFuture.thenAccept(ok -> runOnMain(player, () -> {
                        if (ok) {
                            messages.send(player, "mail-deleted");
                            openInbox(player, filter, search, page);
                        } else {
                            messages.send(player, msg.hasUnclaimedItems() ? "mail-delete-locked-items" : "mail-delete-locked-ack");
                            openRead(player, msg.id(), msg.broadcast(), threadPage, filter, search, page);
                        }
                    }));
                },
                () -> openRead(player, msg.id(), msg.broadcast(), threadPage, filter, search, page)
        );
    }

    public void markAllReadAndRefresh(Player player, MailFilter filter, String search, int page) {
        repo.markAllNonAckRead(player.getUniqueId()).thenAccept(count -> {
            mailService.refreshCountsAsync(player.getUniqueId());
            runOnMain(player, () -> openInbox(player, filter, search, page));
        });
    }

    public void hideSentMailAndRefresh(Player player, long mailId, int page) {
        repo.softDeleteBySender(mailId, player.getUniqueId()).thenAccept(ok -> runOnMain(player, () -> {
            if (ok) {
                messages.send(player, "mail-deleted");
            }
            openSentBox(player, page);
        }));
    }

    public void confirmAndSendPlayerDraft(Player player, DraftSession draft) {
        confirmAndSendPlayerDraft(player, draft, () -> {
            if (isBedrock(player)) {
                bedrockCompose.show(player, this, draft);
            } else {
                javaCompose.showComposeForm(player, this, draft);
            }
        });
    }

    public void confirmAndSendPlayerDraft(Player player, DraftSession draft, Runnable onCancel) {
        if (draft.getItems().isEmpty()) {
            executePlayerDraft(player, draft);
            return;
        }
        String summary = "<color:#ffa502><b>» CONFIRM DELIVERY «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>" + TextSanitizer.escapeMiniMessage(draft.getRecipient()) + "</b></white><newline>"
                + "<color:#ffa502>»</color> <gray>Subject:</gray> <white>" + TextSanitizer.escapeMiniMessage(draft.getSubject()) + "</white><newline>"
                + "<color:#ffa502>»</color> <gray>Attached Items:</gray> <gold><b>" + draft.getItems().size() + " item(s)</b></gold><newline><newline>"
                + "<gray>Review the attached items below before confirming:</gray>";

        showConfirm(player, "Confirm Delivery", summary, draft.getItems(),
                () -> executePlayerDraft(player, draft),
                onCancel);
    }

    private void executePlayerDraft(Player player, DraftSession draft) {
        if (!isBedrock(player)) {
            player.closeDialog();
        }
        MailSendRequest req = MailSendRequest.builder()
                .sender(player.getUniqueId(), player.getName())
                .recipientName(draft.getRecipient())
                .category(MailCategory.PLAYER)
                .subject(draft.getSubject())
                .body(draft.getBody())
                .threadId(draft.getThreadId())
                .items(draft.getItems())
                .bypassLimits(player.hasPermission("mmail.send.item.bypass.limit"))
                .bypassBlacklist(player.hasPermission("mmail.send.item.bypass.blacklist"))
                .bypassCooldown(player.hasPermission("mmail.send.item.bypass.cooldown"))
                .bypassCost(player.hasPermission("mmail.send.item.bypass.cost"))
                .allowFormatting(player.hasPermission("mmail.send.formatting"))
                .build();

        mailService.sendMail(
                req,
                MailUiHelper.buildInventoryWithdrawAction(player, draft.getItems()),
                refundItems -> MailUiHelper.refundItemsToPlayer(player, refundItems, mailService)
        ).thenAccept(res -> runOnMain(player, () -> MailUiHelper.sendResultFeedback(player, res, draft.getRecipient(), messages)));
    }

    public void sendStaffDraft(Player player, DraftSession draft) {
        if (!isBedrock(player)) {
            player.closeDialog();
        }
        boolean bypassByteLimit = player.hasPermission("mmail.send.item.bypass.limit") || player.hasPermission("mmail.admin");
        boolean bypassBlacklist = player.hasPermission("mmail.send.item.bypass.blacklist") || player.hasPermission("mmail.admin") || player.hasPermission("mmail.staff");
        MailSendRequest req = MailSendRequest.builder()
                .sender(player.getUniqueId(), player.getName())
                .recipientName(draft.getRecipient())
                .category(draft.getCategory() != null ? draft.getCategory() : MailCategory.PUNISHMENT)
                .subject(draft.getSubject())
                .body(draft.getBody())
                .requiresAck(draft.isRequireAck())
                .expireDays(draft.getExpireDays())
                .items(draft.getItems())
                .bypassLimits(bypassByteLimit)
                .bypassBlacklist(bypassBlacklist)
                .bypassCooldown(true)
                .bypassCost(true)
                .allowFormatting(true)
                .allowSelfSend(player.hasPermission("mmail.staff.bypass.self"))
                .build();

        mailService.sendMail(
                req,
                MailUiHelper.buildInventoryWithdrawAction(player, draft.getItems()),
                refund -> MailUiHelper.refundItemsToPlayer(player, refund, mailService)
        ).thenAccept(res -> runOnMain(player, () -> MailUiHelper.sendResultFeedback(player, res, draft.getRecipient(), messages)));
    }

    public void confirmAndSendStaffDraft(Player player, DraftSession draft) {
        String summary = "<color:#ffa502><b>» CONFIRM STAFF NOTICE «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Target:</gray> <white><b>" + TextSanitizer.escapeMiniMessage(draft.getRecipient()) + "</b></white><newline>"
                + "<color:#ffa502>»</color> <gray>Category:</gray> <red>" + draft.getCategory().label() + "</red><newline>"
                + "<color:#ffa502>»</color> <gray>Require Acknowledgement:</gray> <white>" + (draft.isRequireAck() ? "Yes" : "No") + "</white><newline>"
                + "<color:#ffa502>»</color> <gray>Items:</gray> <gold>" + draft.getItems().size() + "</gold>";

        showConfirm(player, "Confirm Staff Notice", summary, draft.getItems(),
                () -> sendStaffDraft(player, draft),
                () -> {
                    if (isBedrock(player)) {
                        bedrockStaff.show(player, this, draft);
                    } else {
                        javaStaff.showOptionsAndItems(player, this, draft);
                    }
                });
    }

    public void confirmAndSendBroadcastDraft(Player player, DraftSession draft) {
        String summary = "<color:#ffa502><b>» CONFIRM MASS BROADCAST «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Scope:</gray> <white><b>" + draft.getBroadcastScope().name() + "</b></white><newline>"
                + "<color:#ffa502>»</color> <gray>Allow Future Players:</gray> <white>" + (draft.isIncludeFuture() ? "Yes" : "No") + "</white><newline>"
                + "<color:#ffa502>»</color> <gray>Subject:</gray> <white>" + TextSanitizer.escapeMiniMessage(draft.getSubject()) + "</white><newline>"
                + "<color:#ffa502>»</color> <gray>Reward Items:</gray> <gold><b>" + draft.getItems().size() + " item(s)</b></gold>";

        showConfirm(player, "Confirm Broadcast", summary, draft.getItems(),
                () -> {
                    BroadcastRequest req = BroadcastRequest.builder()
                            .sender(player.getUniqueId(), player.getName())
                            .category(draft.getCategory() != null ? draft.getCategory() : MailCategory.ADMIN_BROADCAST)
                            .scope(draft.getBroadcastScope())
                            .activeDays(draft.getActiveDays())
                            .includeFuture(draft.isIncludeFuture())
                            .subject(draft.getSubject())
                            .body(draft.getBody())
                            .items(draft.getItems())
                            .build();

                    broadcastService.sendBroadcast(req).thenAccept(id -> runOnMain(player, () ->
                            messages.send(player, "broadcast-sent", Map.of(
                                    "subject", draft.getSubject(),
                                    "scope", draft.getBroadcastScope().name()
                            ))));
                },
                () -> {
                    if (isBedrock(player)) {
                        bedrockAdmin.showBroadcastForm(player, this, draft);
                    } else {
                        javaAdmin.showBroadcastForm(player, this, draft);
                    }
                });
    }

    public void openInspectMailbox(Player player, String targetName) {
        repo.findUserByName(targetName).thenCompose(opt -> {
            if (opt.isEmpty()) {
                return java.util.concurrent.CompletableFuture.completedFuture(List.<MailMessage>of());
            }
            return repo.inspectTargetMailbox(opt.get().uuid(), 15);
        }).thenAccept(list -> runOnMain(player, () -> {
            if (isBedrock(player)) {
                bedrockAdmin.showInspectResults(player, this, targetName, list);
            } else {
                javaAdmin.showInspectResults(player, this, targetName, list);
            }
        }));
    }

    public void openAuditLog(Player player) {
        repo.fetchRecentAudit(15).thenAccept(entries -> runOnMain(player, () -> {
            if (isBedrock(player)) {
                bedrockAdmin.showAuditLog(player, this, entries);
            } else {
                javaAdmin.showAuditLog(player, this, entries);
            }
        }));
    }

    public void reloadAndReopenAdmin(Player player) {
        reloadCallback.run();
        messages.send(player, "reload-success");
        openAdminPortal(player);
    }

    private void showConfirm(Player player, String subtitle, String summaryMini,
                             List<ItemStack> items, Runnable onConfirm, Runnable onCancel) {
        if (isBedrock(player)) {
            bedrockConfirm.show(player, summaryMini, items, onConfirm, onCancel);
        } else {
            javaConfirm.show(player, subtitle, summaryMini, items, onConfirm, onCancel);
        }
    }

    private void runOnMain(Player player, Runnable task) {
        Runnable guarded = () -> {
            if (player.isOnline()) {
                task.run();
            }
        };
        if (Bukkit.isPrimaryThread()) {
            guarded.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, guarded);
        }
    }
}
