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

        String body = "<color:#ffa502><b>» MMAIL GUIDE & RULES «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>/mail:</gray> <white>Open your inbox and compose mail</white><newline>"
                + "<color:#ffa502>»</color> <gray>/mail send <player> <subject> | <message>:</gray> <white>Quick send via chat</white><newline>"
                + "<color:#ffa502>»</color> <gray>/mail sent:</gray> <white>Track read and claim status of sent mail</white><newline><newline>"
                + "<color:#ffa502><b>» SAFETY & ITEM LIMITS «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Your Slot Limit:</gray> <white>" + slots + " slot(s) per mail</white><newline>"
                + "<color:#ffa502>»</color> <gray>Hover Preview:</gray> <white>Hover over attached item icons when reading mail to inspect their exact name, lore, attributes, and custom textures</white><newline>"
                + "<color:#ffa502>»</color> <gray>Safe Claim:</gray> <white>If your inventory is full, claiming is aborted automatically so items never drop or vanish</white><newline>"
                + "<color:#ffa502>»</color> <gray>Staff Notices:</gray> <white>Official or sanction notices must be acknowledged before deletion</white>";

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Inbox</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Help & Rules"),
                "MMail Help",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(body, config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.notice(back));
    }
}
