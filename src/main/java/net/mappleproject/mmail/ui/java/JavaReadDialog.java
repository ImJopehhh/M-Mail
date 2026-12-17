package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class JavaReadDialog {

    private static final int DIALOG_BODY_WIDTH = 420;
    private static final int ITEM_DESC_WIDTH = 240;
    static final int MESSAGES_PER_PAGE = 6;
    private static final ClickCallback.Options CLICK_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaReadDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, MailUIRouter router, List<MailMessage> threadMessages, int threadPage,
                     MailFilter returnFilter, String returnSearch, int returnPage) {
        if (threadMessages == null || threadMessages.isEmpty()) {
            router.openInbox(player, returnFilter, returnSearch, returnPage);
            return;
        }

        int half = config.getButtonWidth();
        UUID viewerUuid = player.getUniqueId();
        MailMessage latest = threadMessages.get(0);
        MailMessage root = threadMessages.get(threadMessages.size() - 1);

        int totalCount = threadMessages.size();
        int totalPages = Math.max(1, (totalCount + MESSAGES_PER_PAGE - 1) / MESSAGES_PER_PAGE);
        int safePage = Math.max(0, Math.min(totalPages - 1, threadPage));
        int fromIdx = safePage * MESSAGES_PER_PAGE;
        int toIdx = Math.min(totalCount, fromIdx + MESSAGES_PER_PAGE);
        List<MailMessage> pageSlice = threadMessages.subList(fromIdx, toIdx);

        long totalUnclaimed = 0L;
        MailMessage pendingAckMsg = null;
        boolean hasDeletableReceived = false;
        boolean deleteLockedByItems = false;
        boolean deleteLockedByAck = false;

        for (MailMessage m : threadMessages) {
            boolean viewerIsRecip = m.broadcast() || viewerUuid.equals(m.recipientUuid());
            if (viewerIsRecip) {
                totalUnclaimed += m.unclaimedCount();
                if (m.requiresAck() && !m.isAcknowledged() && pendingAckMsg == null) {
                    pendingAckMsg = m;
                }
                if (!m.deletedByRecipient()) {
                    if (m.hasUnclaimedItems()) {
                        deleteLockedByItems = true;
                    } else if (m.requiresAck() && !m.isAcknowledged()) {
                        deleteLockedByAck = true;
                    } else {
                        hasDeletableReceived = true;
                    }
                }
            }
        }
        boolean canDeleteThread = !deleteLockedByItems && !deleteLockedByAck && hasDeletableReceived;

        boolean subjectTrusted = root.category().isStaffOrSystem() || player.hasPermission("mmail.send.formatting");
        String displaySubject = root.subject().replaceFirst("^(?i)(Re:\\s*)+", "");
        String subjectFormatted = subjectTrusted ? displaySubject : TextSanitizer.escapeMiniMessage(displaySubject);

        StringBuilder headerSb = new StringBuilder();
        headerSb.append("<color:#ffa502><b>» ").append(latest.category().label());
        if (totalCount > 1) {
            headerSb.append(" • THREAD (").append(totalCount).append(")");
        }
        headerSb.append(" «</b></color><newline>");
        headerSb.append("<color:#ffa502>»</color> <gray>Subject:</gray> <white><b>").append(subjectFormatted).append("</b></white>");
        if (pendingAckMsg != null) {
            headerSb.append("<newline><red><b>! Acknowledgement Required before deletion</b></red>");
        }

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(headerSb.toString()), DIALOG_BODY_WIDTH));

        Component actionBar = buildHeaderActionBar(
                player, router, latest, threadMessages, safePage, totalPages,
                totalUnclaimed, canDeleteThread, deleteLockedByItems, deleteLockedByAck,
                returnFilter, returnSearch, returnPage
        );
        if (!actionBar.equals(Component.empty())) {
            bodies.add(DialogBody.plainMessage(actionBar, DIALOG_BODY_WIDTH));
        }

        for (int i = 0; i < pageSlice.size(); i++) {
            MailMessage msg = pageSlice.get(i);
            boolean isVeryLatest = (safePage == 0 && i == 0 && totalCount > 1);
            boolean isViewerSender = !msg.broadcast() && msg.senderUuid() != null && msg.senderUuid().equals(viewerUuid);
            boolean trustedBody = msg.category().isStaffOrSystem();

            StringBuilder msgSb = new StringBuilder();
            msgSb.append("<dark_gray><st>----------------------------------------</st></dark_gray><newline>");
            msgSb.append("<color:#ffa502>»</color> <yellow><b>").append(TextSanitizer.escapeMiniMessage(msg.senderName())).append("</b></yellow>");
            if (isViewerSender) {
                msgSb.append(" <gray>(You)</gray>");
            }
            msgSb.append(" <dark_gray>•</dark_gray> <white>").append(MailUiHelper.formatTime(msg.createdAt())).append("</white>");
            if (isVeryLatest) {
                msgSb.append(" <green>(Latest)</green>");
            }
            msgSb.append("<newline><white>").append(trustedBody ? msg.body() : TextSanitizer.escapeMiniMessage(msg.body())).append("</white>");

            bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(msgSb.toString()), DIALOG_BODY_WIDTH));

            boolean viewerCanClaim = msg.broadcast() || viewerUuid.equals(msg.recipientUuid());
            for (MailAttachment att : msg.attachments()) {
                ItemStack item = ItemSerializer.deserializeAttachment(att);
                Component itemDesc = JavaDialogFactory.MM.deserialize("<white><b>"
                        + TextSanitizer.escapeMiniMessage(att.displayNamePlain())
                        + "</b></white> <gray>x" + att.amount() + "</gray> ");
                if (att.isClaimed()) {
                    itemDesc = itemDesc.append(JavaDialogFactory.MM.deserialize(
                            viewerCanClaim ? "<green>[Claimed]</green>" : "<gray>[Claimed]</gray>"
                    ));
                } else if (viewerCanClaim) {
                    Component claimLink = JavaDialogFactory.MM.deserialize("<green><b><u>[✔ Claim]</u></b></green>")
                            .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>Click to claim only this item</gray>")))
                            .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                                if (player.isOnline()) {
                                    router.claimItemAndRefresh(player, msg.id(), att.id(), msg.broadcast(), safePage, returnFilter, returnSearch, returnPage);
                                }
                            }), CLICK_OPTIONS));
                    itemDesc = itemDesc.append(claimLink);
                } else {
                    itemDesc = itemDesc.append(JavaDialogFactory.MM.deserialize("<gray>[Sent]</gray>"));
                }

                PlainMessageDialogBody desc = DialogBody.plainMessage(itemDesc, ITEM_DESC_WIDTH);
                bodies.add(DialogBody.item(item)
                        .description(desc)
                        .showDecorations(true)
                        .showTooltip(true)
                        .width(16)
                        .height(16)
                        .build());
            }
        }

        ActionButton backBtn = JavaDialogFactory.button(
                "<gray><b>« Back to Inbox</b></gray>", null, half, plugin, player,
                (p, view) -> router.openInbox(p, returnFilter, returnSearch, returnPage)
        );

        ActionButton leftBtn;
        if (latest.category() == MailCategory.PLAYER) {
            leftBtn = JavaDialogFactory.button(
                    "<aqua><b>↩ Reply</b></aqua>",
                    "<gray>Reply to continue this conversation thread</gray>",
                    half, plugin, player,
                    (p, view) -> router.openReply(p, threadMessages, returnFilter, returnSearch, returnPage)
            );
        } else if (pendingAckMsg != null) {
            long ackId = pendingAckMsg.id();
            leftBtn = JavaDialogFactory.button(
                    "<gold><b>✔ Acknowledge</b></gold>",
                    "<gray>Confirm that you have read this official staff notice</gray>",
                    half, plugin, player,
                    (p, view) -> router.acknowledgeAndRefresh(p, ackId, safePage, returnFilter, returnSearch, returnPage)
            );
        } else if (totalUnclaimed > 0) {
            long claimCount = totalUnclaimed;
            leftBtn = JavaDialogFactory.button(
                    "<gradient:#2ed573:#1e90ff><b>✔ Claim All (" + claimCount + ")</b></gradient>",
                    "<gray>Claim all pending items in your inventory</gray>",
                    half, plugin, player,
                    (p, view) -> router.claimThreadAll(p, threadMessages, safePage, returnFilter, returnSearch, returnPage)
            );
        } else if (canDeleteThread) {
            leftBtn = JavaDialogFactory.button(
                    "<red><b>Delete Mail</b></red>",
                    "<gray>Remove this mail from your inbox</gray>",
                    half, plugin, player,
                    (p, view) -> router.confirmDeleteThread(p, latest, returnFilter, returnSearch, returnPage)
            );
        } else {
            leftBtn = JavaDialogFactory.button(
                    "<dark_gray>[Locked] Delete</dark_gray>",
                    "<red>" + (deleteLockedByItems ? "Claim all items first" : "Acknowledge staff notice first") + "</red>",
                    half, plugin, player, (p, view) -> {}
            );
        }

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Read Mail #" + latest.effectiveThreadId()),
                "Read Mail",
                true,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.confirmation(leftBtn, backBtn));
    }

    private Component buildHeaderActionBar(Player player, MailUIRouter router, MailMessage latest,
                                           List<MailMessage> threadMessages, int safePage, int totalPages,
                                           long totalUnclaimed, boolean canDeleteThread,
                                           boolean deleteLockedByItems, boolean deleteLockedByAck,
                                           MailFilter returnFilter, String returnSearch, int returnPage) {
        List<Component> parts = new ArrayList<>();

        if (totalUnclaimed > 0) {
            parts.add(JavaDialogFactory.MM.deserialize("<green><b><u>[✔ Claim All (" + totalUnclaimed + ")]</u></b></green>")
                    .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>Claim all pending items in this thread</gray>")))
                    .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                        if (player.isOnline()) {
                            router.claimThreadAll(player, threadMessages, safePage, returnFilter, returnSearch, returnPage);
                        }
                    }), CLICK_OPTIONS)));
        } else {
            parts.add(JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>[✔ Claim All]</!underlined></b></dark_gray>")
                    .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>No unclaimed items in this thread</gray>"))));
        }

        if (canDeleteThread) {
            parts.add(JavaDialogFactory.MM.deserialize("<red><b><u>[🗑 Delete Mail]</u></b></red>")
                    .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>Delete this conversation from your inbox</gray>")))
                    .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                        if (player.isOnline()) {
                            router.confirmDeleteThread(player, latest, safePage, returnFilter, returnSearch, returnPage);
                        }
                    }), CLICK_OPTIONS)));
        } else {
            String reason = deleteLockedByItems
                    ? "Claim all items first"
                    : (deleteLockedByAck ? "Acknowledge this staff notice first" : "Only received mail can be deleted here");
            parts.add(JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>[🗑 Delete Mail]</!underlined></b></dark_gray>")
                    .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<red>" + reason + "</red>"))));
        }

        Component newer = safePage > 0
                ? JavaDialogFactory.MM.deserialize("<gold><b><u>« Newer</u></b></gold>")
                .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>Go to page " + safePage + "</gray>")))
                .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                    if (player.isOnline()) {
                        show(player, router, threadMessages, safePage - 1, returnFilter, returnSearch, returnPage);
                    }
                }), CLICK_OPTIONS))
                : JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>« Newer</!underlined></b></dark_gray>");

        Component older = safePage < totalPages - 1
                ? JavaDialogFactory.MM.deserialize("<gold><b><u>Older »</u></b></gold>")
                .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>Go to page " + (safePage + 2) + "</gray>")))
                .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                    if (player.isOnline()) {
                        show(player, router, threadMessages, safePage + 1, returnFilter, returnSearch, returnPage);
                    }
                }), CLICK_OPTIONS))
                : JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>Older »</!underlined></b></dark_gray>");

        parts.add(buildPageSwitcher(safePage, totalPages, newer, older));

        Component bar = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                bar = bar.append(JavaDialogFactory.MM.deserialize("   "));
            }
            bar = bar.append(parts.get(i));
        }
        return bar;
    }

    static Component buildPageSwitcher(int safePage, int totalPages, Component newerOverride, Component olderOverride) {
        Component newer = newerOverride != null
                ? newerOverride
                : JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>« Newer</!underlined></b></dark_gray>");
        Component counter = JavaDialogFactory.MM.deserialize(
                "<reset><!bold><!underlined><gray> " + (safePage + 1) + "/" + totalPages + " </gray></!underlined></!bold>"
        );
        Component older = olderOverride != null
                ? olderOverride
                : JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>Older »</!underlined></b></dark_gray>");
        return Component.empty()
                .append(newer)
                .append(counter)
                .append(older);
    }

    private void runMain(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
}
