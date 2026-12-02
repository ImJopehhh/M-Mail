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
        String content = "§6§l[ PANDUAN & ATURAN MMAIL ]§r\n"
                + "§e» §7/mail: §fMembuka kotak masuk & menulis surat§r\n"
                + "§e» §7/mail send <pemain> <subjek> | <pesan>: §fKirim cepat§r\n"
                + "§e» §7/mail sent: §fLacak status baca & klaim§r\n\n"
                + "§6§l[ KEAMANAN & LIMITASI ]§r\n"
                + "§e» §7Batas Slot Kamu: §f" + slots + " slot per surat§r\n"
                + "§e» §7Klaim Aman: §fJika inventory penuh, klaim dibatalkan otomatis§r\n"
                + "§e» §7Surat Staf: §fSurat sanksi wajib dikonfirmasi sebelum dihapus§r";

        SimpleForm form = SimpleForm.builder()
                .title(messages.formatBedrock("bedrock.help-title", "§8» §6§lMMAIL §8• §7Bantuan§r", Map.of()))
                .content(content)
                .button("§7« Kembali ke Kotak Masuk§r")
                .validResultHandler(response -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        router.openInbox(player);
                    }
                }))
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }
}
