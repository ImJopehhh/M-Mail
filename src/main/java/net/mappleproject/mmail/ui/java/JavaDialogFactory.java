package net.mappleproject.mmail.ui.java;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.mappleproject.mmail.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.List;
import java.util.function.BiConsumer;

public final class JavaDialogFactory {

    public static final MiniMessage MM = MiniMessage.miniMessage();
    private static final ClickCallback.Options DEFAULT_CALLBACK_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private JavaDialogFactory() {
    }

    public static Component title(String brand, String subtitle) {
        return MM.deserialize("<gradient:#f5af19:#e17055><b>" + brand + "</b></gradient> <dark_gray>•</dark_gray> <gray>" + subtitle + "</gray>");
    }

    public static DialogBody body(String miniMessage, ConfigManager config) {
        return DialogBody.plainMessage(MM.deserialize(miniMessage), config.getDialogWidth());
    }

    public static ActionButton button(String labelMini, String tooltipMini, int width,
                                      Plugin plugin, Player player, BiConsumer<Player, DialogResponseView> onClick) {
        ActionButton.Builder builder = ActionButton.builder(MM.deserialize(labelMini))
                .width(width)
                .action(DialogAction.customClick((view, audience) -> {
                    Runnable run = () -> {
                        if (player.isOnline()) {
                            onClick.accept(player, view);
                        }
                    };
                    if (Bukkit.isPrimaryThread()) {
                        run.run();
                    } else {
                        Bukkit.getScheduler().runTask(plugin, run);
                    }
                }, DEFAULT_CALLBACK_OPTIONS));

        if (tooltipMini != null && !tooltipMini.isBlank()) {
            builder.tooltip(MM.deserialize(tooltipMini));
        }
        return builder.build();
    }

    public static ActionButton closeButton(String labelMini, int width, Plugin plugin, Player player, Runnable onClose) {
        return button(labelMini, null, width, plugin, player, (p, view) -> {
            p.closeDialog();
            if (onClose != null) {
                onClose.run();
            }
        });
    }

    public static DialogBase base(Component title, String externalTitle, boolean canCloseWithEscape,
                                  DialogBase.DialogAfterAction afterAction,
                                  List<? extends DialogBody> bodies,
                                  List<? extends DialogInput> inputs) {
        return DialogBase.builder(title)
                .externalTitle(MM.deserialize(externalTitle))
                .canCloseWithEscape(canCloseWithEscape)
                .pause(false)
                .afterAction(afterAction)
                .body(bodies)
                .inputs(inputs)
                .build();
    }

    public static void show(Player player, DialogBase base, DialogType type) {
        Dialog dialog = Dialog.create(factory -> factory.empty().base(base).type(type));
        player.showDialog(dialog);
    }
}
