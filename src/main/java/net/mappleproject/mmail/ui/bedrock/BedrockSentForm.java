package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.SimpleForm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class BedrockSentForm {

    private final Plugin plugin;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockSentForm(Plugin plugin, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, MailUIRouter router, List<MailMessage> sentList, int page, boolean hasNext) {
        StringBuilder content = new StringBuilder();
        content.append("§6§l[ SENT MAIL HISTORY ]§r\n");
        content.append("§e» §7Page: §f").append(page + 1).append("§r\n");
        content.append("§7Select a mail entry to check read and item claim status.§r\n");
        if (sentList.isEmpty()) {
            content.append("\n§8No sent mail history yet.§r\n");
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(messages.formatBedrock("bedrock.sent-title", "§8» §6§lMMAIL §8• §7Sent Box§r", Map.of()))
                .content(content.toString());

        List<Runnable> actions = new ArrayList<>();
        for (MailMessage msg : sentList) {
            OfflinePlayer recip = Bukkit.getOfflinePlayer(msg.recipientUuid());
            String recipName = recip.getName() != null ? recip.getName() : msg.recipientUuid().toString().substring(0, 8);
            String status = msg.read() ? "§a[Read]" : "§e[Unread]";
            String itemStatus = msg.attachments().isEmpty()
                    ? ""
                    : (msg.hasUnclaimedItems() ? " §6[Pending]" : " §b[Claimed]");
            form.button(status + itemStatus + " §f" + BedrockTextConverter.toLegacy(MailUiHelper.previewSnippet(msg.subject(), 18))
                    + "§r\n§7To: " + recipName + "§r");
            actions.add(() -> showDetail(player, router, msg, recipName, page));
        }

        if (page > 0) {
            form.button("§6§l« Previous§r");
            actions.add(() -> router.openSentBox(player, page - 1));
        }
        if (hasNext) {
            form.button("§6§lNext »§r");
            actions.add(() -> router.openSentBox(player, page + 1));
        }
        form.button("§7« Back to Inbox§r");
        actions.add(() -> router.openInbox(player));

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

    private void showDetail(Player player, MailUIRouter router, MailMessage msg, String recipName, int returnPage) {
        StringBuilder content = new StringBuilder();
        content.append("§6§l[ SENT MAIL DETAILS ]§r\n");
        content.append("§e» §7Recipient: §f").append(recipName).append("§r\n");
        content.append("§e» §7Sent: §f").append(MailUiHelper.formatFullDate(msg.createdAt())).append("§r\n");
        content.append("§e» §7Read Status: ").append(msg.read() ? "§aRead" : "§eUnread").append("§r\n");
        if (!msg.attachments().isEmpty()) {
            content.append("§e» §7Item Status: ").append(msg.hasUnclaimedItems() ? "§6Awaiting Claim" : "§bClaimed").append("§r\n");
            for (MailAttachment att : msg.attachments()) {
                content.append("  §7- §f").append(BedrockTextConverter.toLegacy(att.displayNamePlain())).append(" §7x").append(att.amount()).append("§r\n");
            }
        }
        content.append("§e» §7Subject: §f§l").append(BedrockTextConverter.toLegacy(msg.subject())).append("§r\n\n");
        content.append("§f").append(BedrockTextConverter.toLegacy(msg.body())).append("§r");

        SimpleForm form = SimpleForm.builder()
                .title("§8» §6§lMMAIL §8• §7Detail #" + msg.id() + "§r")
                .content(content.toString())
                .button("§c§lHide from History§r")
                .button("§7« Back§r")
                .validResultHandler(response -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (response.clickedButtonId() == 0) {
                        router.hideSentMailAndRefresh(player, msg.id(), returnPage);
                    } else {
                        router.openSentBox(player, returnPage);
                    }
                }))
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }
}
