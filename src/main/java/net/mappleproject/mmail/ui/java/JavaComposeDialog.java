package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.ItemValidator;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class JavaComposeDialog {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    public JavaComposeDialog(Plugin plugin, ConfigManager config, MessageManager messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    public void show(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        int maxSlots = config.resolveMaxSlots(player);
        boolean canAttach = player.hasPermission("mmail.send.item") && config.getItemRules().enabled();

        ItemStack handItem = player.getInventory().getItemInMainHand();
        boolean hasValidHand = !handItem.getType().isAir();
        String handStatus = hasValidHand
                ? "<white>" + TextSanitizer.escapeMiniMessage(ItemSerializer.extractPlainDisplayName(handItem)) + " x" + handItem.getAmount() + "</white>"
                : "<dark_gray>Kosong</dark_gray>";

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» TULIS SURAT BARU «</b></color><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Maks Lampiran:</gray> <white>").append(canAttach ? maxSlots + " Slot" : "Dinonaktifkan").append("</white><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Item Tangan Utama:</gray> ").append(handStatus);
        if (!draft.getItems().isEmpty()) {
            intro.append("<newline><color:#ffa502>»</color> <gray>Item Multi-Picker:</gray> <green>").append(draft.getItems().size()).append(" item terpilih</green>");
        }

        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.text("recipient", wide,
                JavaDialogFactory.MM.deserialize("<gray>Nama Penerima</gray>"),
                true, draft.getRecipient() != null ? draft.getRecipient() : "", 16, null));
        inputs.add(DialogInput.text("subject", wide,
                JavaDialogFactory.MM.deserialize("<gray>Subjek Surat</gray>"),
                true, draft.getSubject() != null ? draft.getSubject() : "", config.getMaxSubjectLength(), null));
        inputs.add(DialogInput.text("body", wide,
                JavaDialogFactory.MM.deserialize("<gray>Isi Pesan</gray>"),
                true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                TextDialogInput.MultilineOptions.create(6, 95)));

        if (canAttach && draft.getItems().isEmpty()) {
            inputs.add(DialogInput.bool("attach_hand",
                    JavaDialogFactory.MM.deserialize("<gold>Lampirkan item di tangan utama</gold>")).initial(false).build());
        }

        List<ActionButton> actions = new ArrayList<>();
        actions.add(JavaDialogFactory.button(
                "<gradient:#2ed573:#1e90ff><b>✔ Tinjau & Kirim Surat</b></gradient>",
                "<gray>Validasi penerima, isi, dan lampiran sebelum dikirim</gray>",
                wide, plugin, player, (p, view) -> {
                    draft.setRecipient(view.getText("recipient"));
                    draft.setSubject(view.getText("subject"));
                    draft.setBody(view.getText("body"));

                    boolean attachHand = Boolean.TRUE.equals(view.getBoolean("attach_hand"));
                    if (attachHand && draft.getItems().isEmpty()) {
                        ItemStack currentHand = p.getInventory().getItemInMainHand();
                        if (currentHand.getType().isAir()) {
                            messages.send(p, "item-rejected", Map.of("reason", "Tangan utama kamu sedang kosong."));
                            show(p, router, draft);
                            return;
                        }
                        ItemValidator.Result check = ItemValidator.validateItem(
                                currentHand,
                                p.hasPermission("mmail.send.item.bypass.limit"),
                                p.hasPermission("mmail.send.item.bypass.blacklist"),
                                config.getItemRules()
                        );
                        if (!check.valid()) {
                            messages.send(p, "item-rejected", Map.of("reason", check.reason()));
                            show(p, router, draft);
                            return;
                        }
                        draft.getItems().add(currentHand.clone());
                    }

                    if (draft.getRecipient() == null || draft.getRecipient().isBlank()
                            || draft.getSubject() == null || draft.getSubject().isBlank()
                            || draft.getBody() == null || draft.getBody().isBlank()) {
                        messages.send(p, "invalid-input", Map.of("reason", "Penerima, subjek, dan isi surat wajib diisi."));
                        show(p, router, draft);
                        return;
                    }

                    router.confirmAndSendPlayerDraft(p, draft);
                }
        ));

        if (canAttach && maxSlots > 1) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>Pilih Multi-Item (Inventory)</b></gold>",
                    "<gray>Buka inventory picker untuk melampirkan hingga " + maxSlots + " item</gray>",
                    wide, plugin, player, (p, view) -> {
                        draft.setRecipient(view.getText("recipient"));
                        draft.setSubject(view.getText("subject"));
                        draft.setBody(view.getText("body"));
                        router.openMultiItemPicker(p, draft, maxSlots,
                                saved -> show(p, router, saved),
                                cancelled -> show(p, router, cancelled));
                    }
            ));
        }

        ActionButton cancel = JavaDialogFactory.button(
                "<red><b>✕ Batal</b></red>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Tulis Surat"),
                "Tulis Surat MMail",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(intro.toString(), config)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, cancel, 1));
    }
}
