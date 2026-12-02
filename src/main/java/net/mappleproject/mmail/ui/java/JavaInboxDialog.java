package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

public class JavaInboxDialog {

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaInboxDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, MailUIRouter router,
                     MailRepository.MailboxCounts counts,
                     List<MailMessage> pageItems,
                     MailFilter activeFilter,
                     String searchQuery,
                     int page,
                     boolean hasNextPage) {
        int wide = config.getButtonWide();

        StringBuilder bodyText = new StringBuilder();
        bodyText.append("<color:#ffa502><b>» KOTAK MASUK PEMAIN «</b></color><newline>");
        bodyText.append("<color:#ffa502>»</color> <gray>Belum Dibaca:</gray> <white><b>").append(counts.unreadCount()).append("</b></white>");
        bodyText.append(" <dark_gray>|</dark_gray> <gray>Item Menunggu:</gray> <gold><b>").append(counts.unclaimedCount()).append("</b></gold><newline>");
        bodyText.append("<color:#ffa502>»</color> <gray>Halaman:</gray> <white>").append(page + 1).append("</white>");
        bodyText.append(" <dark_gray>|</dark_gray> <gray>Filter:</gray> <yellow>").append(activeFilter.displayName()).append("</yellow>");
        if (searchQuery != null && !searchQuery.isBlank()) {
            bodyText.append(" <dark_gray>|</dark_gray> <gray>Cari:</gray> <white>").append(TextSanitizer.escapeMiniMessage(searchQuery)).append("</white>");
        }
        if (counts.pendingAckCount() > 0) {
            bodyText.append("<newline><red><b>! Kamu memiliki ").append(counts.pendingAckCount()).append(" surat resmi staf yang wajib dikonfirmasi.</b></red>");
        }
        if (pageItems.isEmpty()) {
            bodyText.append("<newline><newline><dark_gray>Tidak ada surat yang cocok pada halaman ini.</dark_gray>");
        }

        List<SingleOptionDialogInput.OptionEntry> filterEntries = new ArrayList<>();
        for (MailFilter f : MailFilter.values()) {
            filterEntries.add(SingleOptionDialogInput.OptionEntry.create(
                    f.name(),
                    JavaDialogFactory.MM.deserialize("<white>" + f.displayName() + "</white>"),
                    f == activeFilter
            ));
        }

        List<DialogInput> inputs = List.of(
                DialogInput.singleOption("filter", wide, filterEntries, JavaDialogFactory.MM.deserialize("<gray>Filter Surat</gray>"), true),
                DialogInput.text("search", wide, JavaDialogFactory.MM.deserialize("<gray>Cari Pengirim / Subjek</gray>"), true,
                        searchQuery != null ? searchQuery : "", 32, null)
        );

        List<ActionButton> actions = new ArrayList<>();
        actions.add(JavaDialogFactory.button(
                "<yellow><b>Terapkan Filter & Cari</b></yellow>",
                "<gray>Muat ulang daftar surat sesuai filter dan kata kunci di atas</gray>",
                wide, plugin, player, (p, view) -> {
                    MailFilter chosen = MailFilter.fromKey(view.getText("filter"));
                    String q = view.getText("search");
                    router.openInbox(p, chosen, q != null ? q : "", 0);
                }
        ));

        if (player.hasPermission("mmail.send")) {
            actions.add(JavaDialogFactory.button(
                    "<gradient:#2ed573:#1e90ff><b>Tulis Surat Baru</b></gradient>",
                    "<gray>Kirim pesan atau item ke pemain lain</gray>",
                    wide, plugin, player, (p, view) -> router.openCompose(p, null)
            ));
        }

        for (MailMessage msg : pageItems) {
            String badge = MailUiHelper.statusBadgeJava(msg);
            String subjectSafe = TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.subject(), 24));
            String senderSafe = TextSanitizer.escapeMiniMessage(msg.senderName());
            String label = badge + " <white>" + subjectSafe + "</white> <dark_gray>• " + senderSafe + "</dark_gray>";

            StringBuilder tip = new StringBuilder();
            tip.append("<color:#ffa502>»</color> <gray>Kategori:</gray> <white>").append(msg.category().label()).append("</white><newline>");
            tip.append("<color:#ffa502>»</color> <gray>Dari:</gray> <yellow>").append(senderSafe).append("</yellow><newline>");
            tip.append("<color:#ffa502>»</color> <gray>Waktu:</gray> <white>").append(MailUiHelper.formatTime(msg.createdAt())).append("</white><newline>");
            if (!msg.attachments().isEmpty()) {
                tip.append("<color:#ffa502>»</color> <gray>Lampiran:</gray> <gold>").append(msg.unclaimedCount()).append(" item belum diklaim</gold><newline>");
            }
            tip.append("<gray>").append(TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.body(), 64))).append("</gray>");

            actions.add(JavaDialogFactory.button(label, tip.toString(), wide, plugin, player,
                    (p, view) -> router.openRead(p, msg.id(), msg.broadcast(), activeFilter, searchQuery, page)));
        }

        if (page > 0) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>« Halaman Sebelumnya</b></gold>",
                    "<gray>Kembali ke halaman " + page + "</gray>",
                    wide, plugin, player, (p, view) -> router.openInbox(p, activeFilter, searchQuery, page - 1)
            ));
        }
        if (hasNextPage) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>Halaman Berikutnya »</b></gold>",
                    "<gray>Lanjut ke halaman " + (page + 2) + "</gray>",
                    wide, plugin, player, (p, view) -> router.openInbox(p, activeFilter, searchQuery, page + 1)
            ));
        }

        actions.add(JavaDialogFactory.button(
                "<aqua><b>Kotak Terkirim (Sent Box)</b></aqua>",
                "<gray>Lihat status dibaca dan klaim surat yang pernah kamu kirim</gray>",
                wide, plugin, player, (p, view) -> router.openSentBox(p, 0)
        ));

        if (counts.unreadCount() > 0) {
            actions.add(JavaDialogFactory.button(
                    "<green><b>Tandai Semua Dibaca</b></green>",
                    "<gray>Menandai surat biasa sebagai terbaca (surat wajib konfirmasi tidak berubah)</gray>",
                    wide, plugin, player, (p, view) -> router.markAllReadAndRefresh(p, activeFilter, searchQuery, page)
            ));
        }

        actions.add(JavaDialogFactory.button(
                "<gray><b>? Bantuan & Aturan</b></gray>",
                "<gray>Lihat panduan, batas item, dan kebijakan MMail</gray>",
                wide, plugin, player, (p, view) -> router.openHelp(p)
        ));

        ActionButton exit = JavaDialogFactory.closeButton("<red><b>✕ Tutup Kotak Masuk</b></red>", wide, plugin, player, null);

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Kotak Masuk"),
                "Kotak Masuk MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(bodyText.toString(), config)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, exit, 1));
    }
}
