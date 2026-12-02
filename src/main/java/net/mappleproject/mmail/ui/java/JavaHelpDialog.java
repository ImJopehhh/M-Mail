package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.ui.MailUIRouter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;

public class JavaHelpDialog {

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaHelpDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, MailUIRouter router) {
        int wide = config.getButtonWide();
        int slots = config.resolveMaxSlots(player);

        String body = "<color:#ffa502><b>» PANDUAN & ATURAN MMAIL «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>/mail:</gray> <white>Membuka kotak masuk & menulis surat</white><newline>"
                + "<color:#ffa502>»</color> <gray>/mail send <pemain> <subjek> | <pesan>:</gray> <white>Kirim surat cepat via chat</white><newline>"
                + "<color:#ffa502>»</color> <gray>/mail sent:</gray> <white>Lacak status baca & klaim surat terkirim</white><newline><newline>"
                + "<color:#ffa502><b>» KEAMANAN & LIMITASI ITEM «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Batas Slot Kamu:</gray> <white>" + slots + " slot per surat</white><newline>"
                + "<color:#ffa502>»</color> <gray>Hover Item:</gray> <white>Arahkan kursor ke ikon item saat membaca surat untuk melihat nama, lore, atribut, dan tekstur asli 100% utuh</white><newline>"
                + "<color:#ffa502>»</color> <gray>Klaim Aman:</gray> <white>Jika inventory penuh, klaim dibatalkan otomatis agar item tidak hilang</white><newline>"
                + "<color:#ffa502>»</color> <gray>Surat Staf:</gray> <white>Surat sanksi/resmi wajib dikonfirmasi sebelum bisa dihapus</white>";

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Kembali ke Kotak Masuk</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Bantuan & Aturan"),
                "Bantuan MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(body, config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.notice(back));
    }
}
