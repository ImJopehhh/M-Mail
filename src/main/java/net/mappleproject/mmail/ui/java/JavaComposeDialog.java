package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.ItemValidator;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class JavaComposeDialog {

    private static final int DIALOG_BODY_WIDTH = 420;
    private static final int MAX_PLAYER_RESULTS = 10;
    private static final ClickCallback.Options REPLY_PICKER_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    public JavaComposeDialog(Plugin plugin, ConfigManager config, MessageManager messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    // ---- Step 1A: Search Player & Online Quick-Pick (Max 10) ----
    public void showPlayerSearch(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        List<MailUIRouter.StaffRecipientCandidate> onlinePlayers = router.getOnlineVisibleRecipients(player, MAX_PLAYER_RESULTS);

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» COMPOSE MAIL • STEP 1: SELECT RECIPIENT «</b></color><newline>");
        if (onlinePlayers.isEmpty()) {
            intro.append("<gray>Enter part of a player's username to search (case-insensitive, max 10 results).</gray>");
        } else {
            intro.append("<gray>Pick an online player below or search by username (case-insensitive, max 10 results).</gray>");
        }

        List<ActionButton> actions = new ArrayList<>();
        for (MailUIRouter.StaffRecipientCandidate candidate : onlinePlayers) {
            actions.add(buildCandidateButton(player, router, draft, candidate));
        }

        actions.add(JavaDialogFactory.button(
                "<yellow><b>🔍 Search Player</b></yellow>",
                "<gray>Search both online and registered offline players</gray>",
                wide, plugin, player, (p, view) -> {
                    String q = view.getText("query");
                    draft.setPlayerSearchQuery(q != null ? q.trim() : "");
                    router.searchPlayerRecipients(p, draft.getPlayerSearchQuery(),
                            results -> showPlayerResults(p, router, draft, results));
                }
        ));

        List<DialogInput> inputs = List.of(
                DialogInput.text("query", wide, JavaDialogFactory.MM.deserialize("<gray>Player Username</gray>"),
                        true, draft.getPlayerSearchQuery(), 16, null)
        );

        ActionButton cancel = JavaDialogFactory.button(
                "<red><b>✕ Cancel</b></red>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Step 1 • Select Recipient"),
                "Compose Step 1",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro.toString()), DIALOG_BODY_WIDTH)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, cancel, 1));
    }

    // ---- Step 1B: Search Results (Max 10, Online First) ----
    public void showPlayerResults(Player player, MailUIRouter router, DraftSession draft,
                                  List<MailUIRouter.StaffRecipientCandidate> candidates) {
        int wide = config.getButtonWide();
        String queryText = draft.getPlayerSearchQuery().isBlank()
                ? "all players"
                : "\"" + TextSanitizer.escapeMiniMessage(draft.getPlayerSearchQuery()) + "\"";

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» COMPOSE MAIL • STEP 1: PICK RECIPIENT «</b></color><newline>");
        if (candidates.isEmpty()) {
            intro.append("<red>No matching players found for ").append(queryText).append(".</red>");
        } else {
            intro.append("<gray>Showing ").append(candidates.size()).append(" matching player(s) for </gray><white>")
                    .append(queryText).append("</white><gray>. Hover to view full username & status.</gray>");
        }

        List<ActionButton> actions = new ArrayList<>();
        for (MailUIRouter.StaffRecipientCandidate candidate : candidates) {
            actions.add(buildCandidateButton(player, router, draft, candidate));
        }

        actions.add(JavaDialogFactory.button(
                "<yellow><b>🔍 Search Again</b></yellow>", null, wide, plugin, player,
                (p, view) -> showPlayerSearch(p, router, draft)
        ));

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Inbox</b></gray>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Step 1 • Pick Recipient"),
                "Compose Pick Recipient",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro.toString()), DIALOG_BODY_WIDTH)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, back, 1));
    }

    private ActionButton buildCandidateButton(Player player, MailUIRouter router, DraftSession draft,
                                              MailUIRouter.StaffRecipientCandidate candidate) {
        int wide = config.getButtonWide();
        String safeName = TextSanitizer.escapeMiniMessage(candidate.username());
        String statusBadge = candidate.online() ? "<green>●</green>" : "<gray>○</gray>";
        String statusWord = candidate.online() ? "<green>Online</green>" : "<gray>Offline</gray>";
        String label = statusBadge + " <white>" + safeName + "</white> <dark_gray>("
                + (candidate.online() ? "<green>Online</green>" : "<gray>Offline</gray>") + "<dark_gray>)</dark_gray>";

        StringBuilder tip = new StringBuilder();
        tip.append("<color:#ffa502>»</color> <gray>Username:</gray> <white><b>").append(safeName).append("</b></white><newline>");
        tip.append("<color:#ffa502>»</color> <gray>Status:</gray> ").append(statusWord);
        if (!candidate.online() && candidate.lastSeenAt() > 0L) {
            tip.append("<newline><color:#ffa502>»</color> <gray>Last Seen:</gray> <white>")
                    .append(MailUiHelper.formatTime(candidate.lastSeenAt())).append("</white>");
        }

        return JavaDialogFactory.button(
                label, tip.toString(), wide, plugin, player, (p, view) -> {
                    draft.setRecipient(candidate.username());
                    draft.setTargetOnline(candidate.online());
                    showComposeForm(p, router, draft);
                }
        );
    }

    // ---- Step 2: Subject, Message Body, & Attachments ----
    public void showComposeForm(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        int maxSlots = config.resolveMaxSlots(player);
        boolean canAttach = player.hasPermission("mmail.send.item") && config.getItemRules().enabled();

        ItemStack handItem = player.getInventory().getItemInMainHand();
        boolean hasValidHand = !handItem.getType().isAir();
        String handStatus = hasValidHand
                ? "<white>" + TextSanitizer.escapeMiniMessage(ItemSerializer.extractPlainDisplayName(handItem)) + " x" + handItem.getAmount() + "</white>"
                : "<dark_gray>Empty</dark_gray>";

        String safeTarget = TextSanitizer.escapeMiniMessage(draft.getRecipient() != null ? draft.getRecipient() : "-");
        String statusTag = draft.isTargetOnline() ? "<green>Online</green>" : "<gray>Offline</gray>";

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» COMPOSE NEW MAIL «</b></color><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>").append(safeTarget)
                .append("</b></white> <dark_gray>(</dark_gray>").append(statusTag).append("<dark_gray>)</dark_gray><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Attachment Limit:</gray> <white>").append(canAttach ? maxSlots + " Slot(s)" : "Disabled").append("</white><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Main Hand Item:</gray> ").append(handStatus);
        if (!draft.getItems().isEmpty()) {
            intro.append("<newline><color:#ffa502>»</color> <gray>Selected Items:</gray> <green>").append(draft.getItems().size()).append(" item(s)</green>");
        }

        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.text("subject", wide,
                JavaDialogFactory.MM.deserialize("<gray>Mail Subject</gray>"),
                true, draft.getSubject() != null ? draft.getSubject() : "", config.getMaxSubjectLength(), null));
        inputs.add(DialogInput.text("body", wide,
                JavaDialogFactory.MM.deserialize("<gray>Message Body</gray>"),
                true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                TextDialogInput.MultilineOptions.create(null, 95)));

        if (canAttach && draft.getItems().isEmpty()) {
            inputs.add(DialogInput.bool("attach_hand",
                    JavaDialogFactory.MM.deserialize("<gold>Attach item in main hand</gold>")).initial(false).build());
        }

        List<ActionButton> actions = new ArrayList<>();
        actions.add(JavaDialogFactory.button(
                "<gradient:#2ed573:#1e90ff><b>✔ Review & Send Mail</b></gradient>",
                "<gray>Validate message and attachments before sending</gray>",
                wide, plugin, player, (p, view) -> {
                    draft.setSubject(view.getText("subject"));
                    draft.setBody(view.getText("body"));

                    boolean attachHand = Boolean.TRUE.equals(view.getBoolean("attach_hand"));
                    if (attachHand && draft.getItems().isEmpty()) {
                        ItemStack currentHand = p.getInventory().getItemInMainHand();
                        if (currentHand.getType().isAir()) {
                            messages.send(p, "item-rejected", Map.of("reason", "Your main hand is currently empty."));
                            showComposeForm(p, router, draft);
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
                            showComposeForm(p, router, draft);
                            return;
                        }
                        draft.getItems().add(currentHand.clone());
                    }

                    if (draft.getRecipient() == null || draft.getRecipient().isBlank()
                            || draft.getSubject() == null || draft.getSubject().isBlank()
                            || draft.getBody() == null || draft.getBody().isBlank()) {
                        messages.send(p, "invalid-input", Map.of("reason", "Recipient, subject, and message body are required."));
                        showComposeForm(p, router, draft);
                        return;
                    }

                    router.confirmAndSendPlayerDraft(p, draft);
                }
        ));

        if (canAttach && maxSlots > 1) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>Select Multi-Items (Inventory)</b></gold>",
                    "<gray>Open inventory picker to attach up to " + maxSlots + " item(s)</gray>",
                    wide, plugin, player, (p, view) -> {
                        draft.setSubject(view.getText("subject"));
                        draft.setBody(view.getText("body"));
                        router.openMultiItemPicker(p, draft, maxSlots,
                                saved -> showComposeForm(p, router, saved),
                                cancelled -> showComposeForm(p, router, cancelled));
                    }
            ));
        }

        actions.add(JavaDialogFactory.button(
                "<yellow><b>🔍 Change Recipient</b></yellow>",
                "<gray>Pick or search for a different recipient player</gray>",
                wide, plugin, player, (p, view) -> {
                    draft.setSubject(view.getText("subject"));
                    draft.setBody(view.getText("body"));
                    showPlayerSearch(p, router, draft);
                }
        ));

        ActionButton cancel = JavaDialogFactory.button(
                "<red><b>✕ Cancel</b></red>", null, wide, plugin, player,
                (p, view) -> router.openInbox(p)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Compose Mail"),
                "Compose MMail",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro.toString()), DIALOG_BODY_WIDTH)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, cancel, 1));
    }

    // ---- Reply Form (DialogType.confirmation 2-Button Footer + Quoted Latest Message) ----
    public void showReplyForm(Player player, MailUIRouter router, DraftSession draft, Runnable onCancelReturn) {
        int wide = config.getButtonWide();
        int half = config.getButtonWidth();
        int maxSlots = config.resolveMaxSlots(player);
        boolean canAttach = player.hasPermission("mmail.send.item") && config.getItemRules().enabled();

        String safeTarget = TextSanitizer.escapeMiniMessage(draft.getRecipient() != null ? draft.getRecipient() : "-");
        String statusTag = draft.isTargetOnline() ? "<green>Online</green>" : "<gray>Offline</gray>";
        String safeSubject = TextSanitizer.escapeMiniMessage(draft.getSubject() != null ? draft.getSubject() : "");

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» REPLY TO CONVERSATION «</b></color><newline>");
        intro.append("<color:#ffa502>»</color> <gray>To:</gray> <white><b>").append(safeTarget)
                .append("</b></white> <dark_gray>(</dark_gray>").append(statusTag).append("<dark_gray>)</dark_gray><newline>");
        intro.append("<color:#ffa502>»</color> <gray>Subject:</gray> <white>").append(safeSubject).append("</white>");
        if (!draft.getReplyQuoteHeader().isBlank()) {
            intro.append("<newline><dark_gray><st>----------------------------------------</st></dark_gray><newline>");
            intro.append(draft.getReplyQuoteHeader()).append("<newline>");
            intro.append("<gray>").append(TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(draft.getReplyQuoteBody(), 220))).append("</gray>");
        }
        if (!draft.getItems().isEmpty()) {
            intro.append("<newline><newline><color:#ffa502>»</color> <gray>Selected Items:</gray> <green>")
                    .append(draft.getItems().size()).append(" / ").append(maxSlots).append(" slot(s)</green>");
        }

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro.toString()), DIALOG_BODY_WIDTH));

        if (canAttach && maxSlots > 1) {
            Component pickerLink = JavaDialogFactory.MM.deserialize(
                            "<gold><u>[📦 Select Multi-Items (" + draft.getItems().size() + "/" + maxSlots + ")]</u></gold>")
                    .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize("<gray>Open inventory picker to attach up to " + maxSlots + " item(s)</gray>")))
                    .clickEvent(ClickEvent.callback(audience -> {
                        if (player.isOnline()) {
                            router.openMultiItemPicker(player, draft, maxSlots,
                                    saved -> showReplyForm(player, router, saved, onCancelReturn),
                                    cancelled -> showReplyForm(player, router, cancelled, onCancelReturn));
                        }
                    }, REPLY_PICKER_OPTIONS));
            bodies.add(DialogBody.plainMessage(pickerLink, DIALOG_BODY_WIDTH));
        }

        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.text("body", wide,
                JavaDialogFactory.MM.deserialize("<gray>Reply Message</gray>"),
                true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                TextDialogInput.MultilineOptions.create(null, 95)));

        if (canAttach && draft.getItems().isEmpty()) {
            inputs.add(DialogInput.bool("attach_hand",
                    JavaDialogFactory.MM.deserialize("<gold>Attach item in main hand</gold>")).initial(false).build());
        }

        ActionButton sendBtn = JavaDialogFactory.button(
                "<green><b>✔ Send Reply</b></green>",
                "<gray>Send this reply into the conversation thread</gray>",
                half, plugin, player, (p, view) -> {
                    draft.setBody(view.getText("body"));

                    boolean attachHand = Boolean.TRUE.equals(view.getBoolean("attach_hand"));
                    if (attachHand && draft.getItems().isEmpty()) {
                        ItemStack currentHand = p.getInventory().getItemInMainHand();
                        if (currentHand.getType().isAir()) {
                            messages.send(p, "item-rejected", Map.of("reason", "Your main hand is currently empty."));
                            showReplyForm(p, router, draft, onCancelReturn);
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
                            showReplyForm(p, router, draft, onCancelReturn);
                            return;
                        }
                        draft.getItems().add(currentHand.clone());
                    }

                    if (draft.getBody() == null || draft.getBody().isBlank()) {
                        messages.send(p, "invalid-input", Map.of("reason", "Reply message is required."));
                        showReplyForm(p, router, draft, onCancelReturn);
                        return;
                    }

                    router.confirmAndSendPlayerDraft(p, draft, () -> showReplyForm(p, router, draft, onCancelReturn));
                }
        );

        ActionButton cancelBtn = JavaDialogFactory.button(
                "<red><b>✕ Cancel</b></red>",
                "<gray>Cancel reply and return to conversation</gray>",
                half, plugin, player, (p, view) -> onCancelReturn.run()
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Reply Mail"),
                "Reply MMail",
                false,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.confirmation(sendBtn, cancelBtn));
    }
}
