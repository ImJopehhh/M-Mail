package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class BedrockInboxForm {

    private final Plugin plugin;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockInboxForm(Plugin plugin, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, MailUIRouter router,
                     MailRepository.MailboxCounts counts,
                     List<MailMessage> pageItems,
                     MailFilter activeFilter,
                     String searchQuery,
                     int page,
                     boolean hasNextPage) {
        StringBuilder content = new StringBuilder();
        content.append("§6§l[ KOTAK MASUK PEMAIN ]§r\n");
        content.append("§e» §7Belum Dibaca: §f§l").append(counts.unreadCount()).append("§r\n");
        content.append("§e» §7Item Menunggu: §6§l").append(counts.unclaimedCount()).append("§r\n");
        content.append("§e» §7Halaman: §f").append(page + 1).append(" §8| §7Filter: §e").append(activeFilter.displayName()).append("§r\n");
        if (searchQuery != null && !searchQuery.isBlank()) {
            content.append("§e» §7Cari: §f").append(BedrockTextConverter.toLegacy(searchQuery)).append("§r\n");
        }
        if (counts.pendingAckCount() > 0) {
            content.append("\n§c§l! Kamu memiliki ").append(counts.pendingAckCount()).append(" surat staf menunggu konfirmasi!§r\n");
        }
        if (pageItems.isEmpty()) {
            content.append("\n§8Tidak ada surat pada halaman ini.§r\n");
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(messages.formatBedrock("bedrock.inbox-title", "§8» §6§lMMAIL §8• §7Kotak Masuk§r", Map.of()))
                .content(content.toString());

        List<Runnable> actions = new ArrayList<>();

        if (player.hasPermission("mmail.send")) {
            form.button("§a§lTulis Surat Baru§r\n§7Kirim pesan atau item§r");
            actions.add(() -> router.openCompose(player, null));
        }

        form.button("§e§lFilter & Cari Surat§r\n§7Filter aktif: " + activeFilter.displayName() + "§r");
        actions.add(() -> showFilterForm(player, router, activeFilter, searchQuery));

        for (MailMessage msg : pageItems) {
            String badge = MailUiHelper.statusBadgeBedrock(msg);
            String subj = BedrockTextConverter.toLegacy(MailUiHelper.previewSnippet(msg.subject(), 20));
            String sender = BedrockTextConverter.toLegacy(msg.senderName());
            form.button(badge + " §f" + subj + "§r\n§7Dari: " + sender + " • " + MailUiHelper.formatTime(msg.createdAt()) + "§r");
            actions.add(() -> router.openRead(player, msg.id(), msg.broadcast(), activeFilter, searchQuery, page));
        }

        if (page > 0) {
            form.button("§6§l« Halaman Sebelumnya§r");
            actions.add(() -> router.openInbox(player, activeFilter, searchQuery, page - 1));
        }
        if (hasNextPage) {
            form.button("§6§lHalaman Berikutnya »§r");
            actions.add(() -> router.openInbox(player, activeFilter, searchQuery, page + 1));
        }

        form.button("§b§lRiwayat Terkirim (Sent Box)§r\n§7Lacak status baca & klaim§r");
        actions.add(() -> router.openSentBox(player, 0));

        if (counts.unreadCount() > 0) {
            form.button("§a§lTandai Semua Dibaca§r");
            actions.add(() -> router.markAllReadAndRefresh(player, activeFilter, searchQuery, page));
        }

        form.button("§7Bantuan & Aturan§r");
        actions.add(() -> router.openHelp(player));

        form.button("§c§l[ Tutup ]§r");
        actions.add(() -> {});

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

    private void showFilterForm(Player player, MailUIRouter router, MailFilter currentFilter, String currentQuery) {
        List<String> filterLabels = Arrays.stream(MailFilter.values()).map(MailFilter::displayName).toList();
        int initialIdx = currentFilter.ordinal();

        CustomForm form = CustomForm.builder()
                .title("§8» §6§lMMAIL §8• §7Filter & Cari§r")
                .dropdown("§7Pilih Kategori Filter", filterLabels, initialIdx)
                .input("§7Cari Pengirim atau Subjek", "Kosongkan untuk semua", currentQuery != null ? currentQuery : "")
                .validResultHandler(response -> {
                    int filterIndex = response.asDropdown(0);
                    String query = response.asInput(1);
                    MailFilter chosen = filterIndex >= 0 && filterIndex < MailFilter.values().length
                            ? MailFilter.values()[filterIndex]
                            : MailFilter.ALL;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            router.openInbox(player, chosen, query != null ? query : "", 0);
                        }
                    });
                })
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }
}
