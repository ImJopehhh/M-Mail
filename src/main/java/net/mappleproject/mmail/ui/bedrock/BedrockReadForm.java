package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.SimpleForm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class BedrockReadForm {

    private final Plugin plugin;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockReadForm(Plugin plugin, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, MailUIRouter router, List<MailMessage> threadMessages,
                     int threadPage, MailFilter returnFilter, String returnSearch, int returnPage) {
        if (threadMessages == null || threadMessages.isEmpty()) {
            router.openInbox(player, returnFilter, returnSearch, returnPage);
            return;
        }
        MailMessage latest = threadMessages.get(0);
        StringBuilder content = new StringBuilder();
        content.append("§6§l[ ").append(latest.category().label()).append(" ]");
        if (threadMessages.size() > 1) {
            content.append(" §b(").append(threadMessages.size()).append(" messages)");
        }
        content.append("§r\n");
        content.append("§e» §7Subject: §f§l").append(BedrockTextConverter.toLegacy(latest.subject())).append("§r\n");

        int totalUnclaimed = 0;
        MailMessage ackTarget = null;
        boolean hasRecipientMsg = false;
        boolean allDeletable = true;

        for (int i = 0; i < threadMessages.size(); i++) {
            MailMessage msg = threadMessages.get(i);
            boolean isSelf = msg.senderUuid() != null && msg.senderUuid().equals(player.getUniqueId());
            boolean isRecipient = msg.broadcast()
                    || (msg.recipientUuid() != null && msg.recipientUuid().equals(player.getUniqueId()));
            if (!msg.broadcast() && msg.recipientUuid() != null && msg.recipientUuid().equals(player.getUniqueId())) {
                hasRecipientMsg = true;
                if (!msg.canDeleteByRecipient()) {
                    allDeletable = false;
                }
            }
            if (isRecipient && msg.hasUnclaimedItems()) {
                totalUnclaimed += msg.unclaimedCount();
            }
            if (ackTarget == null && !msg.broadcast() && msg.recipientUuid() != null
                    && msg.recipientUuid().equals(player.getUniqueId())
                    && msg.requiresAck() && !msg.isAcknowledged()) {
                ackTarget = msg;
            }

            content.append("\n§8──────────────────────────\n");
            if (i == 0 && threadMessages.size() > 1) {
                content.append("§b[Latest] ");
            }
            content.append(isSelf ? "§bYou" : "§e" + BedrockTextConverter.toLegacy(msg.senderName()))
                    .append(" §7• ").append(MailUiHelper.formatFullDate(msg.createdAt())).append("§r\n");
            if (msg.requiresAck()) {
                content.append("§e» §7Confirmation: ").append(msg.isAcknowledged() ? "§aAcknowledged" : "§c§lAwaiting Confirmation").append("§r\n");
            }
            content.append("§f").append(BedrockTextConverter.toLegacy(msg.body())).append("§r\n");

            if (!msg.attachments().isEmpty()) {
                content.append("§6[ Attached Items ]§r\n");
                for (MailAttachment att : msg.attachments()) {
                    String state = att.isClaimed() ? "§a[Claimed]" : "§e[Ready to Claim]";
                    content.append("§e» §f").append(BedrockTextConverter.toLegacy(att.displayNamePlain()))
                            .append(" §7x").append(att.amount()).append(" ").append(state).append("§r\n");
                    for (String tipLine : MailUiHelper.extractBedrockTooltipLines(att, player)) {
                        content.append("  §7").append(tipLine).append("§r\n");
                    }
                }
            }
        }

        String title = messages.formatBedrock("bedrock.read-title", "§8» §6§lMMAIL §8• §7Read Mail #{id}§r",
                Map.of("id", String.valueOf(latest.id())));
        SimpleForm.Builder form = SimpleForm.builder().title(title).content(content.toString());

        List<Runnable> actions = new ArrayList<>();
        if (totalUnclaimed > 0) {
            form.button("§a§lClaim All Items (" + totalUnclaimed + ")§r");
            actions.add(() -> router.claimThreadAll(player, threadMessages, threadPage, returnFilter, returnSearch, returnPage));
            if (totalUnclaimed > 1) {
                for (MailMessage msg : threadMessages) {
                    boolean isRecipient = msg.broadcast()
                            || (msg.recipientUuid() != null && msg.recipientUuid().equals(player.getUniqueId()));
                    if (!isRecipient) {
                        continue;
                    }
                    for (MailAttachment att : msg.attachments()) {
                        if (att.isClaimed()) {
                            continue;
                        }
                        form.button("§aClaim: §f" + BedrockTextConverter.toLegacy(att.displayNamePlain()) + " §7x" + att.amount() + "§r");
                        actions.add(() -> router.claimItemAndRefresh(player, msg.id(), att.id(), msg.broadcast(), threadPage, returnFilter, returnSearch, returnPage));
                    }
                }
            }
        }
        if (ackTarget != null) {
            long ackId = ackTarget.id();
            form.button("§6§lI Understand & Acknowledge§r");
            actions.add(() -> router.acknowledgeAndRefresh(player, ackId, threadPage, returnFilter, returnSearch, returnPage));
        }
        if (latest.category() == MailCategory.PLAYER) {
            form.button("§b§lReply§r");
            actions.add(() -> router.openReply(player, threadMessages, returnFilter, returnSearch, returnPage));
        }
        if ((latest.broadcast() && !latest.hasUnclaimedItems()) || (!latest.broadcast() && hasRecipientMsg && allDeletable)) {
            form.button("§c§lDelete Mail§r");
            actions.add(() -> router.confirmDeleteThread(player, latest, threadPage, returnFilter, returnSearch, returnPage));
        }

        form.button("§7« Back to Inbox§r");
        actions.add(() -> router.openInbox(player, returnFilter, returnSearch, returnPage));

        form.validResultHandler(response -> {
            int idx = response.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        floodgate.sendForm(player.getUniqueId(), form.build());
    }
}
