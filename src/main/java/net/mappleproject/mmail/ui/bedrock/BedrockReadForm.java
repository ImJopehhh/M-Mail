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

    public void show(Player player, MailUIRouter router, MailMessage msg,
                     MailFilter returnFilter, String returnSearch, int returnPage) {
        StringBuilder content = new StringBuilder();
        content.append("§6§l[ ").append(msg.category().label()).append(" ]§r\n");
        content.append("§e» §7Pengirim: §e").append(BedrockTextConverter.toLegacy(msg.senderName())).append("§r\n");
        content.append("§e» §7Waktu: §f").append(MailUiHelper.formatFullDate(msg.createdAt())).append("§r\n");
        content.append("§e» §7Subjek: §f§l").append(BedrockTextConverter.toLegacy(msg.subject())).append("§r\n");
        if (msg.requiresAck()) {
            content.append("§e» §7Status Konfirmasi: ").append(msg.isAcknowledged() ? "§aSudah" : "§c§lMenunggu Konfirmasi").append("§r\n");
        }
        content.append("\n§f").append(BedrockTextConverter.toLegacy(msg.body())).append("§r\n");

        if (!msg.attachments().isEmpty()) {
            content.append("\n§6§l[ LAMPIRAN ITEM ]§r\n");
            for (MailAttachment att : msg.attachments()) {
                String state = att.isClaimed() ? "§a[Diklaim]" : "§e[Siap Diklaim]";
                content.append("§e» §f").append(BedrockTextConverter.toLegacy(att.displayNamePlain()))
                        .append(" §7x").append(att.amount()).append(" ").append(state).append("§r\n");
                for (String tipLine : MailUiHelper.extractBedrockTooltipLines(att, player)) {
                    content.append("  §7").append(tipLine).append("§r\n");
                }
            }
        }

        String title = messages.formatBedrock("bedrock.read-title", "§8» §6§lMMAIL §8• §7Baca Surat #{id}§r",
                Map.of("id", String.valueOf(msg.id())));
        SimpleForm.Builder form = SimpleForm.builder().title(title).content(content.toString());

        List<Runnable> actions = new ArrayList<>();
        if (msg.hasUnclaimedItems()) {
            form.button("§a§lKlaim Semua Item (" + msg.unclaimedCount() + ")§r");
            actions.add(() -> router.claimAndRefresh(player, msg.id(), msg.broadcast(), returnFilter, returnSearch, returnPage));
        }
        if (msg.requiresAck() && !msg.isAcknowledged()) {
            form.button("§6§lSaya Mengerti & Konfirmasi§r");
            actions.add(() -> router.acknowledgeAndRefresh(player, msg.id(), returnFilter, returnSearch, returnPage));
        }
        if (msg.category() == MailCategory.PLAYER) {
            form.button("§b§lBalas Surat§r");
            actions.add(() -> router.openCompose(player, msg.senderName()));
        }
        if (msg.canDeleteByRecipient()) {
            form.button("§c§lHapus Surat§r");
            actions.add(() -> router.confirmDelete(player, msg, returnFilter, returnSearch, returnPage));
        }

        form.button("§7« Kembali ke Kotak Masuk§r");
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
