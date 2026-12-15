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
        String intro = "<color:#ffa502><b>» MMAIL ADMINISTRATION PORTAL «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Registered Players:</gray> <white><b>" + stats.registeredUsers() + "</b></white><newline>"
                + "<color:#ffa502>»</color> <gray>Total Direct Mails:</gray> <white>" + stats.totalDirectMails() + "</white> <dark_gray>|</dark_gray> <gray>Active Broadcasts:</gray> <gold>" + stats.activeBroadcasts() + "</gold><newline>"
                + "<color:#ffa502>»</color> <gray>Toast Engine:</gray> <aqua>" + toastBackendName + "</aqua>";

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#f5af19:#e17055><b>Create Broadcast / Compensation</b></gradient>",
                        "<gray>Send announcements or compensation items to all registered players</gray>",
                        wide, plugin, player,
                        (p, view) -> showBroadcastForm(p, router, new DraftSession(DraftSession.Mode.ADMIN_BROADCAST))
                ),
                JavaDialogFactory.button(
                        "<aqua><b>Inspect Player Mailbox</b></aqua>",
                        "<gray>Inspect mail history for a specific player</gray>",
                        wide, plugin, player,
                        (p, view) -> showInspectLookup(p, router)
                ),
                JavaDialogFactory.button(
                        "<yellow><b>Recent Audit Log</b></yellow>",
                        "<gray>View the latest 15 item and staff transactions</gray>",
                        wide, plugin, player,
                        (p, view) -> router.openAuditLog(p)
                ),
                JavaDialogFactory.button(
                        "<green><b>Reload Configuration</b></green>",
                        "<gray>Reload config.yml and messages.yml</gray>",
                        wide, plugin, player,
                        (p, view) -> router.reloadAndReopenAdmin(p)
                )
        );

        ActionButton close = JavaDialogFactory.closeButton("<red><b>✕ Close Admin Portal</b></red>", wide, plugin, player, null);
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Administration Portal"),
                "MMail Admin Portal",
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
        intro.append("<color:#ffa502><b>» MASS COMPENSATION BROADCAST «</b></color><newline>");
        intro.append("<gray>Uses Template + Claim Ledger storage so mass delivery across thousands of players stays instant.</gray>");
        if (!draft.getItems().isEmpty()) {
            intro.append("<newline><color:#ffa502>»</color> <gray>Compensation Items:</gray> <green>").append(draft.getItems().size()).append(" item(s) selected</green>");
        }

        List<SingleOptionDialogInput.OptionEntry> scopeEntries = List.of(
                SingleOptionDialogInput.OptionEntry.create(BroadcastScope.ALL_REGISTERED.name(),
                        JavaDialogFactory.MM.deserialize("<gold>All Registered Players</gold>"),
                        draft.getBroadcastScope() == BroadcastScope.ALL_REGISTERED),
                SingleOptionDialogInput.OptionEntry.create(BroadcastScope.ONLINE_NOW.name(),
                        JavaDialogFactory.MM.deserialize("<green>Online Players Only</green>"),
                        draft.getBroadcastScope() == BroadcastScope.ONLINE_NOW),
                SingleOptionDialogInput.OptionEntry.create(BroadcastScope.ACTIVE_DAYS.name(),
                        JavaDialogFactory.MM.deserialize("<aqua>Active Within N Days</aqua>"),
                        draft.getBroadcastScope() == BroadcastScope.ACTIVE_DAYS)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.singleOption("scope", wide, scopeEntries,
                        JavaDialogFactory.MM.deserialize("<gray>Target Scope</gray>"), true),
                DialogInput.numberRange("active_days", JavaDialogFactory.MM.deserialize("<gray>Active Days Window (Active Days Mode)</gray>"), 1f, 365f)
                        .width(wide).step(1f).initial((float) draft.getActiveDays())
                        .labelFormat("%s: %s day(s)").build(),
                DialogInput.bool("include_future", JavaDialogFactory.MM.deserialize("<yellow>Allow new accounts joined after broadcast to claim</yellow>"))
                        .initial(draft.isIncludeFuture()).build(),
                DialogInput.text("subject", wide, JavaDialogFactory.MM.deserialize("<gray>Broadcast Subject</gray>"),
                        true, draft.getSubject() != null ? draft.getSubject() : "", config.getMaxSubjectLength(), null),
                DialogInput.text("body", wide, JavaDialogFactory.MM.deserialize("<gray>Broadcast Message</gray>"),
                        true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                        TextDialogInput.MultilineOptions.create(null, 85)),
                DialogInput.bool("attach_hand", JavaDialogFactory.MM.deserialize("<aqua>Attach main hand item</aqua>"))
                        .initial(false).build()
        );

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#2ed573:#1e90ff><b>✔ Review & Send Broadcast</b></gradient>",
                        "<gray>Proceed to confirmation screen before dispatching</gray>",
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
                                messages.send(p, "invalid-input", Map.of("reason", "Broadcast subject and message are required."));
                                showBroadcastForm(p, router, draft);
                                return;
                            }

                            router.confirmAndSendBroadcastDraft(p, draft);
                        }
                ),
                JavaDialogFactory.button(
                        "<gold><b>Select Multi-Item Rewards</b></gold>",
                        "<gray>Select up to " + maxSlots + " item(s) to distribute</gray>",
                        wide, plugin, player, (p, view) -> {
                            draft.setSubject(view.getText("subject"));
                            draft.setBody(view.getText("body"));
                            router.openMultiItemPicker(p, draft, maxSlots,
                                    saved -> showBroadcastForm(p, router, saved),
                                    cancelled -> showBroadcastForm(p, router, cancelled));
                        }
                )
        );

        ActionButton back = JavaDialogFactory.button("<gray><b>« Back to Admin Portal</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Mass Broadcast"),
                "MMail Admin Broadcast",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(intro.toString(), config)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, back, 1));
    }

    private void showInspectLookup(Player player, MailUIRouter router) {
        int wide = config.getButtonWide();
        ActionButton go = JavaDialogFactory.button("<aqua><b>Search Mailbox</b></aqua>", null, wide, plugin, player,
                (p, view) -> {
                    String target = view.getText("target");
                    if (target != null && !target.isBlank()) {
                        router.openInspectMailbox(p, target.trim());
                    }
                });
        ActionButton back = JavaDialogFactory.button("<gray><b>« Back</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Inspect Mailbox"),
                "Inspect Mailbox",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body("<color:#ffa502><b>» INSPECT PLAYER MAILBOX «</b></color><newline><gray>Enter a player name to view their mail records.</gray>", config)),
                List.of(DialogInput.text("target", wide, JavaDialogFactory.MM.deserialize("<gray>Player Name</gray>"), true, "", 16, null))
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(List.of(go), back, 1));
    }

    public void showInspectResults(Player player, MailUIRouter router, String targetName, List<MailMessage> mails) {
        int wide = config.getButtonWide();
        StringBuilder sb = new StringBuilder();
        sb.append("<color:#ffa502><b>» INSPECTION RESULTS: ").append(TextSanitizer.escapeMiniMessage(targetName)).append(" «</b></color><newline>");
        if (mails.isEmpty()) {
            sb.append("<gray>No direct mail records found for this player.</gray>");
        } else {
            for (MailMessage m : mails) {
                sb.append("<color:#ffa502>»</color> <white>#").append(m.id()).append("</white> ")
                        .append("<yellow>[").append(m.category().name()).append("]</yellow> ")
                        .append("<white>").append(TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(m.subject(), 28))).append("</white>")
                        .append(" <dark_gray>(").append(m.read() ? "Read" : "Unread")
                        .append(m.deletedByRecipient() ? ", Deleted" : "").append(")</dark_gray><newline>");
            }
        }
        ActionButton back = JavaDialogFactory.button("<gray><b>« Back to Admin Portal</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Inspect: " + targetName),
                "MMail Inspection Results",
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
        sb.append("<color:#ffa502><b>» RECENT AUDIT LOG «</b></color><newline>");
        if (entries.isEmpty()) {
            sb.append("<gray>No recorded activity yet.</gray>");
        } else {
            for (AuditEntry e : entries) {
                sb.append("<color:#ffa502>»</color> <white>").append(e.action()).append("</white> <dark_gray>• ")
                        .append(MailUiHelper.formatTime(e.createdAt())).append("</dark_gray> <gray>")
                        .append(TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(e.detail(), 45))).append("</gray><newline>");
            }
        }
        ActionButton back = JavaDialogFactory.button("<gray><b>« Back to Admin Portal</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openAdminPortal(p));
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL ADMIN", "Audit Log"),
                "MMail Audit Log",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(sb.toString(), config)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.notice(back));
    }
}
