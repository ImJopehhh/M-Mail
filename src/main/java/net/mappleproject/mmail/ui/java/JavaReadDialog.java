package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

public class JavaReadDialog {

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaReadDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, MailUIRouter router, MailMessage msg,
                     MailFilter returnFilter, String returnSearch, int returnPage) {
        int wide = config.getButtonWide();
        int half = config.getButtonWidth();
        boolean trustedFormatting = msg.category().isStaffOrSystem();

        StringBuilder header = new StringBuilder();
        header.append("<color:#ffa502><b>» ").append(msg.category().label()).append(" «</b></color><newline>");
        header.append("<color:#ffa502>»</color> <gray>Pengirim:</gray> <yellow>").append(TextSanitizer.escapeMiniMessage(msg.senderName())).append("</yellow><newline>");
        header.append("<color:#ffa502>»</color> <gray>Waktu:</gray> <white>").append(MailUiHelper.formatFullDate(msg.createdAt())).append("</white><newline>");
        header.append("<color:#ffa502>»</color> <gray>Subjek:</gray> <white><b>")
                .append(trustedFormatting ? msg.subject() : TextSanitizer.escapeMiniMessage(msg.subject())).append("</b></white><newline>");
        if (msg.requiresAck()) {
            header.append("<color:#ffa502>»</color> <gray>Status Konfirmasi:</gray> ")
                    .append(msg.isAcknowledged() ? "<green>Sudah Dikonfirmasi</green>" : "<red><b>Menunggu Konfirmasi Anda</b></red>")
                    .append("<newline>");
        }
        header.append("<dark_gray><st>--------------------------------</st></dark_gray><newline>");
        header.append("<white>").append(trustedFormatting ? msg.body() : TextSanitizer.escapeMiniMessage(msg.body())).append("</white>");

        if (!msg.attachments().isEmpty()) {
            header.append("<newline><newline><gold><b>» LAMPIRAN ITEM (Arahkan kursor untuk lihat detail asli):</b></gold>");
        }

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(JavaDialogFactory.body(header.toString(), config));

        for (MailAttachment att : msg.attachments()) {
            ItemStack item = ItemSerializer.deserializeAttachment(att);
            String stateText = att.isClaimed() ? "<green>[Sudah Diklaim]</green>" : "<gold>[Siap Diklaim]</gold>";
            PlainMessageDialogBody desc = DialogBody.plainMessage(
                    JavaDialogFactory.MM.deserialize("<white><b>" + TextSanitizer.escapeMiniMessage(att.displayNamePlain())
                            + "</b></white> <gray>x" + att.amount() + "</gray> " + stateText),
                    240
            );
            bodies.add(DialogBody.item(item)
                    .description(desc)
                    .showDecorations(true)
                    .showTooltip(true)
                    .width(16)
                    .height(16)
                    .build());
        }

        List<ActionButton> actions = new ArrayList<>();
        if (msg.hasUnclaimedItems()) {
            actions.add(JavaDialogFactory.button(
                    "<gradient:#2ed573:#1e90ff><b>✔ Klaim Semua Item (" + msg.unclaimedCount() + ")</b></gradient>",
                    "<gray>Pastikan inventory cukup; jika penuh klaim akan dibatalkan otomatis demi keamanan</gray>",
                    wide, plugin, player,
                    (p, view) -> router.claimAndRefresh(p, msg.id(), msg.broadcast(), returnFilter, returnSearch, returnPage)
            ));
        }

        if (msg.requiresAck() && !msg.isAcknowledged()) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>✔ Saya Mengerti & Konfirmasi</b></gold>",
                    "<gray>Wajib dikonfirmasi untuk menandai bahwa surat staf telah dibaca</gray>",
                    wide, plugin, player,
                    (p, view) -> router.acknowledgeAndRefresh(p, msg.id(), returnFilter, returnSearch, returnPage)
            ));
        }

        if (msg.category() == MailCategory.PLAYER) {
            actions.add(JavaDialogFactory.button(
                    "<aqua><b>↩ Balas Surat</b></aqua>",
                    "<gray>Kirim balasan ke " + TextSanitizer.escapeMiniMessage(msg.senderName()) + "</gray>",
                    half, plugin, player,
                    (p, view) -> router.openCompose(p, msg.senderName())
            ));
        }

        if (msg.canDeleteByRecipient()) {
            actions.add(JavaDialogFactory.button(
                    "<red><b>Hapus Surat</b></red>",
                    "<gray>Menghapus surat dari kotak masukmu</gray>",
                    msg.category() == MailCategory.PLAYER ? half : wide,
                    plugin, player,
                    (p, view) -> router.confirmDelete(p, msg, returnFilter, returnSearch, returnPage)
            ));
        } else {
            String lockReason = msg.hasUnclaimedItems()
                    ? "Klaim seluruh item terlebih dahulu"
                    : "Konfirmasi surat staf terlebih dahulu";
            actions.add(JavaDialogFactory.button(
                    "<dark_gray><b>[Terkunci] Hapus</b></dark_gray>",
                    "<red>" + lockReason + "</red>",
                    msg.category() == MailCategory.PLAYER ? half : wide,
                    plugin, player,
                    (p, view) -> router.openRead(p, msg.id(), msg.broadcast(), returnFilter, returnSearch, returnPage)
            ));
        }

        ActionButton backBtn = JavaDialogFactory.button(
                "<gray><b>« Kembali ke Kotak Masuk</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p, returnFilter, returnSearch, returnPage)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Baca Surat #" + msg.id()),
                "Baca Surat MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, backBtn, 1));
    }
}
