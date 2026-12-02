package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.AuditEntry;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class JavaAdminDialog {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    public JavaAdminDialog(Plugin plugin, ConfigManager config, MessageManager messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    public void showPortal(Player player, MailUIRouter router, MailRepository.ServerStats stats, String toastBackendName) {
        int wide = config.getButtonWide();
        String intro = "<color:#ffa502><b>» PORTAL ADMINISTRASI MMAIL «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Pemain Terdaftar:</gray> <white><b>" + stats.registeredUsers() + "</b></white><newline>"
                + "<color:#ffa502>»</color> <gray>Total Surat:</gray> <white>" + stats.totalDirectMails() + "</white> <dark_gray>|</dark_gray> <gray>Broadcast Aktif:</gray> <gold>" + stats.activeBroadcasts() + "</gold><newline>"
                + "<color:#ffa502>»</color> <gray>Mesin Toast:</gray> <aqua>" + toastBackendName + "</aqua>";

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#f5af19:#e17055><b>Buat Broadcast / Kompensasi</b></gradient>",
                        "<gray>Kirim pesan atau item kompensasi ke seluruh pemain terdaftar</gray>",
                        wide, plugin, player,
                        (p, view) -> showBroadcastForm(p, router, new DraftSession(DraftSession.Mode.ADMIN_BROADCAST))
                ),
                JavaDialogFactory.button(
                        "<aqua><b>Inspeksi Mailbox Pemain</b></aqua>",
                        "<gray>Periksa riwayat surat pemain tertentu</gray>",
                        wide, plugin, player,
                        (p, view) -> showInspectLookup(p, router)
                ),
                JavaDialogFactory.button(
                        "<yellow><b>Log Audit Terbaru</b></yellow>",
                        "<gray>Lihat 15 transaksi item dan surat staf terakhir</gray>",
                        wide, plugin, player,
                        (p, view) -> router.openAuditLog(p)
                ),
                JavaDialogFactory.button(
                        "<green><b>Reload Konfigurasi</b></green>",
                        "<gray>Muat ulang config.yml dan messages.yml</gray>",
                        wide, plugin, player,
                        (p, view) -> router.reloadAndReopenAdmin(p)
                )
        );

        ActionButton close = JavaDialogFactory.closeButton("<red><b>✕ Tutup Portal Admin</b></red>", wide, plugin, player, null);
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Portal Administrasi"),
                "Portal Admin MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(intro, config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, close, 1));
    }

    public void showBroadcastForm(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        int maxSlots = config.resolveMaxSlots(player);

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» BROADCAST KOMPENSASI MASSAL «</b></color><newline>");
        intro.append("<gray>Gunakan pola Template + Claim Ledger agar pengiriman ke ribuan pemain tetap instan.</gray>");
        if (!draft.getItems().isEmpty()) {
            intro.append("<newline><color:#ffa502>»</color> <gray>Item Kompensasi:</gray> <green>").append(draft.getItems().size()).append(" item terpilih</green>");
        }

        List<SingleOptionDialogInput.OptionEntry> scopeEntries = List.of(
                SingleOptionDialogInput.OptionEntry.create(BroadcastScope.ALL_REGISTERED.name(),
                        JavaDialogFactory.MM.deserialize("<gold>Seluruh Pemain Terdaftar</gold>"),
                        draft.getBroadcastScope() == BroadcastScope.ALL_REGISTERED),
                SingleOptionDialogInput.OptionEntry.create(BroadcastScope.ONLINE_NOW.name(),
                        JavaDialogFactory.MM.deserialize("<green>Hanya Pemain Online Saat Ini</green>"),
                        draft.getBroadcastScope() == BroadcastScope.ONLINE_NOW),
                SingleOptionDialogInput.OptionEntry.create(BroadcastScope.ACTIVE_DAYS.name(),
                        JavaDialogFactory.MM.deserialize("<aqua>Aktif Dalam N Hari Terakhir</aqua>"),
                        draft.getBroadcastScope() == BroadcastScope.ACTIVE_DAYS)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.singleOption("scope", wide, scopeEntries,
                        JavaDialogFactory.MM.deserialize("<gray>Cakupan Penerima</gray>"), true),
                DialogInput.numberRange("active_days", JavaDialogFactory.MM.deserialize("<gray>Batas Hari Aktif (Mode Active Days)</gray>"), 1f, 365f)
                        .width(wide).step(1f).initial((float) draft.getActiveDays())
                        .labelFormat("%s: %s hari").build(),
                DialogInput.bool("include_future", JavaDialogFactory.MM.deserialize("<yellow>Izinkan akun baru pasca-broadcast ikut klaim</yellow>"))
                        .initial(draft.isIncludeFuture()).build(),
                DialogInput.text("subject", wide, JavaDialogFactory.MM.deserialize("<gray>Subjek Broadcast</gray>"),
                        true, draft.getSubject() != null ? draft.getSubject() : "", config.getMaxSubjectLength(), null),
                DialogInput.text("body", wide, JavaDialogFactory.MM.deserialize("<gray>Isi Pesan Broadcast</gray>"),
                        true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                        TextDialogInput.MultilineOptions.create(5, 85)),
                DialogInput.bool("attach_hand", JavaDialogFactory.MM.deserialize("<aqua>Lampirkan item di tangan utama</aqua>"))
                        .initial(false).build()
        );

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#2ed573:#1e90ff><b>✔ Tinjau & Kirim Broadcast</b></gradient>",
                        "<gray>Masuk ke layar konfirmasi sebelum broadcast disiarkan</gray>",
                        wide, plugin, player, (p, view) -> {
                            String scopeKey = view.getText("scope");
                            BroadcastScope scope = scopeKey != null ? BroadcastScope.valueOf(scopeKey) : BroadcastScope.ALL_REGISTERED;
                            Float days = view.getFloat("active_days");
                            draft.setBroadcastScope(scope);
                            draft.setActiveDays(days != null ? Math.round(days) : 30);
                            draft.setIncludeFuture(Boolean.TRUE.equals(view.getBoolean("include_future")));
                            draft.setSubject(view.getText("subject"));
                            draft.setBody(view.getText("body"));

                            if (Boolean.TRUE.equals(view.getBoolean("attach_hand")) && draft.getItems().isEmpty()) {
                                ItemStack hand = p.getInventory().getItemInMainHand();
                                if (!hand.getType().isAir()) {
                                    draft.getItems().add(hand.clone());
                                }
                            }
                            draft.setCategory(draft.getItems().isEmpty() ? MailCategory.ADMIN_BROADCAST : MailCategory.ADMIN_COMPENSATION);

                            if (draft.getSubject() == null || draft.getSubject().isBlank()
                                    || draft.getBody() == null || draft.getBody().isBlank()) {
                                messages.send(p, "invalid-input", Map.of("reason", "Subjek dan isi broadcast wajib diisi."));
                                showBroadcastForm(p, router, draft);
                                return;
                            }

                            router.confirmAndSendBroadcastDraft(p, draft);
                        }
                ),
                JavaDialogFactory.button(
                        "<gold><b>Pilih Multi-Item Kompensasi</b></gold>",
                        "<gray>Pilih hingga " + maxSlots + " item untuk dibagikan</gray>",
                        wide, plugin, player, (p, view) -> {
                            draft.setSubject(view.getText("subject"));
                            draft.setBody(view.getText("body"));
                            router.openMultiItemPicker(p, draft, maxSlots,
                                    saved -> showBroadcastForm(p, router, saved),
                                    cancelled -> showBroadcastForm(p, router, cancelled));
                        }
                )
        );

        ActionButton back = JavaDialogFactory.button("<gray><b>« Kembali ke Portal Admin</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Broadcast Massal"),
                "Broadcast Admin MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(intro.toString(), config)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, back, 1));
    }

    private void showInspectLookup(Player player, MailUIRouter router) {
        int wide = config.getButtonWide();
        ActionButton go = JavaDialogFactory.button("<aqua><b>Cari Mailbox</b></aqua>", null, wide, plugin, player,
                (p, view) -> {
                    String target = view.getText("target");
                    if (target != null && !target.isBlank()) {
                        router.openInspectMailbox(p, target.trim());
                    }
                });
        ActionButton back = JavaDialogFactory.button("<gray><b>« Kembali</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Inspeksi Mailbox"),
                "Inspeksi Mailbox",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body("<color:#ffa502><b>» INSPEKSI MAILBOX PEMAIN «</b></color><newline><gray>Masukkan nama pemain untuk melihat riwayat suratnya.</gray>", config)),
                List.of(DialogInput.text("target", wide, JavaDialogFactory.MM.deserialize("<gray>Nama Pemain</gray>"), true, "", 16, null))
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(List.of(go), back, 1));
    }

    public void showInspectResults(Player player, MailUIRouter router, String targetName, List<MailMessage> mails) {
        int wide = config.getButtonWide();
        StringBuilder sb = new StringBuilder();
        sb.append("<color:#ffa502><b>» HASIL INSPEKSI: ").append(TextSanitizer.escapeMiniMessage(targetName)).append(" «</b></color><newline>");
        if (mails.isEmpty()) {
            sb.append("<gray>Tidak ada data surat langsung untuk pemain ini.</gray>");
        } else {
            for (MailMessage m : mails) {
                sb.append("<color:#ffa502>»</color> <white>#").append(m.id()).append("</white> ")
                        .append("<yellow>[").append(m.category().name()).append("]</yellow> ")
                        .append("<white>").append(TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(m.subject(), 28))).append("</white>")
                        .append(" <dark_gray>(").append(m.read() ? "Dibaca" : "Baru")
                        .append(m.deletedByRecipient() ? ", Dihapus" : "").append(")</dark_gray><newline>");
            }
        }
        ActionButton back = JavaDialogFactory.button("<gray><b>« Kembali ke Portal Admin</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Inspeksi: " + targetName),
                "Hasil Inspeksi MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(sb.toString(), config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.notice(back));
    }

    public void showAuditLog(Player player, MailUIRouter router, List<AuditEntry> entries) {
        int wide = config.getButtonWide();
        StringBuilder sb = new StringBuilder();
        sb.append("<color:#ffa502><b>» LOG AUDIT TERBARU «</b></color><newline>");
        if (entries.isEmpty()) {
            sb.append("<gray>Belum ada aktivitas tercatat.</gray>");
        } else {
            for (AuditEntry e : entries) {
                sb.append("<color:#ffa502>»</color> <white>").append(e.action()).append("</white> <dark_gray>• ")
                        .append(MailUiHelper.formatTime(e.createdAt())).append("</dark_gray> <gray>")
                        .append(TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(e.detail(), 45))).append("</gray><newline>");
            }
        }
        ActionButton back = JavaDialogFactory.button("<gray><b>« Kembali ke Portal Admin</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Log Audit"),
                "Log Audit MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(sb.toString(), config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.notice(back));
    }
}
