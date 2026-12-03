package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.ui.MailUIRouter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.SimpleForm;

import java.util.Map;

public class BedrockHelpForm {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockHelpForm(Plugin plugin, ConfigManager config, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, MailUIRouter router) {
        int slots = config.resolveMaxSlots(player);
        String content = "§6§l[ MMAIL GUIDE & RULES ]§r\n"
                + "§e» §7/mail: §fOpen your inbox and compose mail§r\n"
                + "§e» §7/mail send <player> <subject> | <message>: §fQuick send§r\n"
                + "§e» §7/mail sent: §fTrack read and claim status§r\n\n"
                + "§6§l[ SAFETY & LIMITS ]§r\n"
                + "§e» §7Your Slot Limit: §f" + slots + " slot(s) per mail§r\n"
                + "§e» §7Safe Claim: §fIf your inventory is full, claiming aborts safely§r\n"
                + "§e» §7Staff Notices: §fOfficial notices require confirmation before deletion§r";

        SimpleForm form = SimpleForm.builder()
                .title(messages.formatBedrock("bedrock.help-title", "§8» §6§lMMAIL §8• §7Help & Rules§r", Map.of()))
                .content(content)
                .button("§7« Back to Inbox§r")
                .validResultHandler(response -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        router.openInbox(player);
                    }
                }))
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }
}
