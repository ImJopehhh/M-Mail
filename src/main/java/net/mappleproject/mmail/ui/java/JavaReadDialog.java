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
        header.append("<color:#ffa502>»</color> <gray>From:</gray> <yellow>").append(TextSanitizer.escapeMiniMessage(msg.senderName())).append("</yellow><newline>");
        header.append("<color:#ffa502>»</color> <gray>Sent:</gray> <white>").append(MailUiHelper.formatFullDate(msg.createdAt())).append("</white><newline>");
        header.append("<color:#ffa502>»</color> <gray>Subject:</gray> <white><b>")
                .append(trustedFormatting ? msg.subject() : TextSanitizer.escapeMiniMessage(msg.subject())).append("</b></white><newline>");
        if (msg.requiresAck()) {
            header.append("<color:#ffa502>»</color> <gray>Confirmation:</gray> ")
                    .append(msg.isAcknowledged() ? "<green>Acknowledged</green>" : "<red><b>Awaiting Your Acknowledgement</b></red>")
                    .append("<newline>");
        }
        header.append("<dark_gray><st>--------------------------------</st></dark_gray><newline>");
        header.append("<white>").append(trustedFormatting ? msg.body() : TextSanitizer.escapeMiniMessage(msg.body())).append("</white>");

        if (!msg.attachments().isEmpty()) {
            header.append("<newline><newline><gold><b>» ATTACHED ITEMS (Hover over icons for full details):</b></gold>");
        }

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(header.toString()), 420));

        for (MailAttachment att : msg.attachments()) {
            ItemStack item = ItemSerializer.deserializeAttachment(att);
            String stateText = att.isClaimed() ? "<green>[Claimed]</green>" : "<gold>[Ready to Claim]</gold>";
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
                    "<gradient:#2ed573:#1e90ff><b>✔ Claim All Items (" + msg.unclaimedCount() + ")</b></gradient>",
                    "<gray>Ensure you have enough free inventory slots; otherwise claiming aborts safely</gray>",
                    wide, plugin, player,
                    (p, view) -> router.claimAndRefresh(p, msg.id(), msg.broadcast(), returnFilter, returnSearch, returnPage)
            ));
        }

        if (msg.requiresAck() && !msg.isAcknowledged()) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>✔ I Understand & Acknowledge</b></gold>",
                    "<gray>Required to confirm that you have read this official staff notice</gray>",
                    wide, plugin, player,
                    (p, view) -> router.acknowledgeAndRefresh(p, msg.id(), returnFilter, returnSearch, returnPage)
            ));
        }

        if (msg.category() == MailCategory.PLAYER) {
            actions.add(JavaDialogFactory.button(
                    "<aqua><b>↩ Reply</b></aqua>",
                    "<gray>Send a reply to " + TextSanitizer.escapeMiniMessage(msg.senderName()) + "</gray>",
                    half, plugin, player,
                    (p, view) -> router.openCompose(p, msg.senderName())
            ));
        }

        if (msg.canDeleteByRecipient()) {
            actions.add(JavaDialogFactory.button(
                    "<red><b>Delete Mail</b></red>",
                    "<gray>Removes this mail from your inbox</gray>",
                    msg.category() == MailCategory.PLAYER ? half : wide,
                    plugin, player,
                    (p, view) -> router.confirmDelete(p, msg, returnFilter, returnSearch, returnPage)
            ));
        } else {
            String lockReason = msg.hasUnclaimedItems()
                    ? "Claim all attached items first"
                    : "Acknowledge this staff notice first";
            actions.add(JavaDialogFactory.button(
                    "<dark_gray><b>[Locked] Delete</b></dark_gray>",
                    "<red>" + lockReason + "</red>",
                    msg.category() == MailCategory.PLAYER ? half : wide,
                    plugin, player,
                    (p, view) -> router.openRead(p, msg.id(), msg.broadcast(), returnFilter, returnSearch, returnPage)
            ));
        }

        ActionButton backBtn = JavaDialogFactory.button(
                "<gray><b>« Back to Inbox</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p, returnFilter, returnSearch, returnPage)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Read Mail #" + msg.id()),
                "Read Mail",
                true,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, backBtn, 1));
    }
}
