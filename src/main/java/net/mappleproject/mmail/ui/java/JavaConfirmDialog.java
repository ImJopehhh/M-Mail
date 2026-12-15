package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.TextSanitizer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

public class JavaConfirmDialog {

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaConfirmDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, String subtitle, String summaryMiniMessage,
                     List<ItemStack> previewItems, Runnable onConfirm, Runnable onCancel) {
        int half = config.getButtonWidth();
        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(summaryMiniMessage), 420));

        if (previewItems != null) {
            for (ItemStack item : previewItems) {
                if (item == null || item.getType().isAir()) {
                    continue;
                }
                PlainMessageDialogBody desc = DialogBody.plainMessage(
                        JavaDialogFactory.MM.deserialize("<white><b>"
                                + TextSanitizer.escapeMiniMessage(ItemSerializer.extractPlainDisplayName(item))
                                + "</b></white> <gray>x" + item.getAmount() + "</gray>"),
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
        }

        ActionButton yesBtn = JavaDialogFactory.button(
                "<green><b>✔ Yes, Proceed</b></green>",
                "<gray>Confirm and execute this action</gray>",
                half, plugin, player, (p, view) -> {
                    p.closeDialog();
                    onConfirm.run();
                }
        );
        ActionButton noBtn = JavaDialogFactory.button(
                "<red><b>✕ Cancel</b></red>",
                "<gray>Cancel and go back</gray>",
                half, plugin, player, (p, view) -> onCancel.run()
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", subtitle),
                "MMail Confirmation",
                false,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.confirmation(yesBtn, noBtn));
    }
}
