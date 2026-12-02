package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

public class JavaSentDialog {

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaSentDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, MailUIRouter router, List<MailMessage> sentList, int page, boolean hasNext) {
        int wide = config.getButtonWide();

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» RIWAYAT SURAT TERKIRIM «</b></color><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Halaman:</gray> <white>").append(page + 1).append("</white><newline>");
        intro.append("<gray>Lacak apakah penerima sudah membaca surat atau mengklaim lampiran item.</gray>");
        if (sentList.isEmpty()) {
            intro.append("<newline><newline><dark_gray>Belum ada riwayat surat terkirim.</dark_gray>");
        }

        List<ActionButton> actions = new ArrayList<>();
        for (MailMessage msg : sentList) {
            OfflinePlayer recip = Bukkit.getOfflinePlayer(msg.recipientUuid());
            String recipName = recip.getName() != null ? recip.getName() : msg.recipientUuid().toString().substring(0, 8);
            String readTag = msg.read() ? "<green>[Dibaca]</green>" : "<yellow>[Belum Dibaca]</yellow>";
            String itemTag = msg.attachments().isEmpty()
                    ? ""
                    : (msg.hasUnclaimedItems() ? " <gold>[Menunggu Klaim]</gold>" : " <aqua>[Item Diklaim]</aqua>");

            String label = readTag + itemTag + " <white>" + TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.subject(), 20))
                    + "</white> <dark_gray>→ " + TextSanitizer.escapeMiniMessage(recipName) + "</dark_gray>";

            StringBuilder tip = new StringBuilder();
            tip.append("<color:#ffa502>»</color> <gray>Penerima:</gray> <white>").append(TextSanitizer.escapeMiniMessage(recipName)).append("</white><newline>");
            tip.append("<color:#ffa502>»</color> <gray>Dikirim:</gray> <white>").append(MailUiHelper.formatFullDate(msg.createdAt())).append("</white><newline>");
            if (msg.requiresAck()) {
                tip.append("<color:#ffa502>»</color> <gray>Konfirmasi Staf:</gray> ")
                        .append(msg.isAcknowledged() ? "<green>Sudah</green>" : "<red>Belum</red>").append("<newline>");
            }
            if (!msg.attachments().isEmpty()) {
                for (MailAttachment att : msg.attachments()) {
                    tip.append("<gray>- ").append(TextSanitizer.escapeMiniMessage(att.displayNamePlain())).append(" x").append(att.amount()).append("</gray><newline>");
                }
            }
            tip.append("<dark_gray>Klik untuk detail & opsi sembunyikan riwayat</dark_gray>");

            actions.add(JavaDialogFactory.button(label, tip.toString(), wide, plugin, player,
                    (p, view) -> showSentDetail(p, router, msg, recipName, page)));
        }

        if (page > 0) {
            actions.add(JavaDialogFactory.button("<gold><b>« Sebelumnya</b></gold>", null, wide, plugin, player,
                    (p, view) -> router.openSentBox(p, page - 1)));
        }
        if (hasNext) {
            actions.add(JavaDialogFactory.button("<gold><b>Berikutnya »</b></gold>", null, wide, plugin, player,
                    (p, view) -> router.openSentBox(p, page + 1)));
        }

        ActionButton back = JavaDialogFactory.button("<gray><b>« Kembali ke Kotak Masuk</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p));

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Riwayat Terkirim"),
                "Riwayat Terkirim MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(intro.toString(), config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, back, 1));
    }

    private void showSentDetail(Player player, MailUIRouter router, MailMessage msg, String recipName, int returnPage) {
        int wide = config.getButtonWide();
        StringBuilder body = new StringBuilder();
        body.append("<color:#ffa502><b>» DETAIL SURAT TERKIRIM «</b></color><newline>");
        body.append("<color:#ffa502>»</color> <gray>Penerima:</gray> <white>").append(TextSanitizer.escapeMiniMessage(recipName)).append("</white><newline>");
        body.append("<color:#ffa502>»</color> <gray>Waktu Kirim:</gray> <white>").append(MailUiHelper.formatFullDate(msg.createdAt())).append("</white><newline>");
        body.append("<color:#ffa502>»</color> <gray>Status Baca:</gray> ").append(msg.read() ? "<green>Sudah Dibaca</green>" : "<yellow>Belum Dibaca</yellow>").append("<newline>");
        if (!msg.attachments().isEmpty()) {
            body.append("<color:#ffa502>»</color> <gray>Status Item:</gray> ")
                    .append(msg.hasUnclaimedItems() ? "<gold>Menunggu Klaim Penerima</gold>" : "<aqua>Sudah Diklaim</aqua>").append("<newline>");
        }
        body.append("<color:#ffa502>»</color> <gray>Subjek:</gray> <white><b>").append(TextSanitizer.escapeMiniMessage(msg.subject())).append("</b></white><newline>");
        body.append("<dark_gray><st>--------------------------------</st></dark_gray><newline>");
        body.append("<white>").append(TextSanitizer.escapeMiniMessage(msg.body())).append("</white>");

        ActionButton hideBtn = JavaDialogFactory.button(
                "<red><b>Sembunyikan dari Riwayat</b></red>",
                "<gray>Hanya menyembunyikan dari riwayatmu; tidak menghapus surat di kotak masuk penerima</gray>",
                wide, plugin, player,
                (p, view) -> router.hideSentMailAndRefresh(p, msg.id(), returnPage)
        );
        ActionButton backBtn = JavaDialogFactory.button(
                "<gray><b>« Kembali ke Riwayat</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openSentBox(p, returnPage)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Detail Terkirim #" + msg.id()),
                "Detail Terkirim MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(body.toString(), config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(List.of(hideBtn), backBtn, 1));
    }
}
