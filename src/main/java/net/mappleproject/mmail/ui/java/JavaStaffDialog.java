package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class JavaStaffDialog {

    private static final int DIALOG_BODY_WIDTH = 420;
    private static final int ITEM_DESC_WIDTH = 240;

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    public JavaStaffDialog(Plugin plugin, ConfigManager config, MessageManager messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    // ---- Hub Menu ----
    public void show(Player player, MailUIRouter router) {
        int wide = config.getButtonWide();
        String intro = "<color:#ffa502><b>» STAFF OFFICIAL NOTICE PANEL «</b></color><newline>"
                + "<gray>Send official notices, sanctions, or item refunds to players, or inspect sent staff mail history.</gray>";

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#f5af19:#e17055><b>✉ Create New Staff Mail</b></gradient>",
                        "<gray>Start the step-by-step staff mail wizard</gray>",
                        wide, plugin, player, (p, view) -> {
                            DraftSession draft = new DraftSession(DraftSession.Mode.STAFF_SEND);
                            draft.setCategory(MailCategory.PUNISHMENT);
                            draft.setRequireAck(true);
                            draft.setSelectedPresetId("MANUAL");
                            showPlayerSearch(p, router, draft);
                        }
                ),
                JavaDialogFactory.button(
                        "<aqua><b>📜 Staff Mail History</b></aqua>",
                        "<gray>View recent official notices and sanction letters</gray>",
                        wide, plugin, player, (p, view) -> router.openStaffHistory(p)
                )
        );

        ActionButton close = JavaDialogFactory.closeButton("<red><b>✕ Close Staff Panel</b></red>", wide, plugin, player, null);
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Official Notice Panel"),
                "MMail Staff Panel",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro), DIALOG_BODY_WIDTH)),
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, close, 1));
    }

    // ---- Step 1A: Player Search Input ----
    public void showPlayerSearch(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        String intro = "<color:#ffa502><b>» STAFF MAIL • STEP 1: SELECT PLAYER «</b></color><newline>"
                + "<gray>Enter part of the player's username to search (case-insensitive, online players appear first, max 15 results).</gray>";

        List<DialogInput> inputs = List.of(
                DialogInput.text("query", wide, JavaDialogFactory.MM.deserialize("<gray>Player Username</gray>"),
                        true, draft.getPlayerSearchQuery(), 16, null)
        );

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<yellow><b>🔍 Search Player</b></yellow>",
                        "<gray>Find matching online and registered offline players</gray>",
                        wide, plugin, player, (p, view) -> {
                            String q = view.getText("query");
                            draft.setPlayerSearchQuery(q != null ? q.trim() : "");
                            router.searchStaffRecipients(p, draft.getPlayerSearchQuery(),
                                    results -> showPlayerResults(p, router, draft, results));
                        }
                )
        );

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Menu</b></gray>", null, wide, plugin, player,
                (p, view) -> show(p, router)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Step 1 • Player Search"),
                "Staff Mail Step 1",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro), DIALOG_BODY_WIDTH)),
                inputs
        );
        DialogType dialogType = actions.isEmpty()
                ? DialogType.notice(back)
                : DialogType.multiAction(actions, back, 1);
        JavaDialogFactory.show(player, base, dialogType);
    }

    // ---- Step 1B: Player Results (Max 15 Buttons, Online First) ----
    public void showPlayerResults(Player player, MailUIRouter router, DraftSession draft,
                                  List<MailUIRouter.StaffRecipientCandidate> candidates) {
        int wide = config.getButtonWide();
        String queryText = draft.getPlayerSearchQuery().isBlank() ? "all players" : "\"" + TextSanitizer.escapeMiniMessage(draft.getPlayerSearchQuery()) + "\"";

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» STAFF MAIL • STEP 1: PICK RECIPIENT «</b></color><newline>");
        if (candidates.isEmpty()) {
            intro.append("<red>No matching players found for ").append(queryText).append(".</red>");
        } else {
            intro.append("<gray>Showing ").append(candidates.size()).append(" matching player(s) for </gray><white>")
                    .append(queryText).append("</white><gray>. Hover to view full username & status.</gray>");
        }

        List<ActionButton> actions = new ArrayList<>();
        for (MailUIRouter.StaffRecipientCandidate candidate : candidates) {
            String safeName = TextSanitizer.escapeMiniMessage(candidate.username());
            String statusBadge = candidate.online() ? "<green>●</green>" : "<gray>○</gray>";
            String statusWord = candidate.online() ? "<green>Online</green>" : "<gray>Offline</gray>";
            String label = statusBadge + " <white>" + safeName + "</white> <dark_gray>(" + (candidate.online() ? "<green>Online</green>" : "<gray>Offline</gray>") + "<dark_gray>)</dark_gray>";

            StringBuilder tip = new StringBuilder();
            tip.append("<color:#ffa502>»</color> <gray>Username:</gray> <white><b>").append(safeName).append("</b></white><newline>");
            tip.append("<color:#ffa502>»</color> <gray>Status:</gray> ").append(statusWord);
            if (!candidate.online() && candidate.lastSeenAt() > 0L) {
                tip.append("<newline><color:#ffa502>»</color> <gray>Last Seen:</gray> <white>")
                        .append(MailUiHelper.formatTime(candidate.lastSeenAt())).append("</white>");
            }

            actions.add(JavaDialogFactory.button(
                    label, tip.toString(), wide, plugin, player, (p, view) -> {
                        boolean isSelf = candidate.uuid().equals(p.getUniqueId())
                                || candidate.username().equalsIgnoreCase(p.getName());
                        if (isSelf && !p.hasPermission("mmail.staff.bypass.self")) {
                            messages.send(p, "no-permission", Map.of("permission", "mmail.staff.bypass.self"));
                            showPlayerResults(p, router, draft, candidates);
                            return;
                        }
                        draft.setRecipient(candidate.username());
                        draft.setTargetOnline(candidate.online());
                        showCategoryAndPreset(p, router, draft);
                    }
            ));
        }

        actions.add(JavaDialogFactory.button(
                "<yellow><b>🔍 Search Again</b></yellow>", null, wide, plugin, player,
                (p, view) -> showPlayerSearch(p, router, draft)
        ));

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Menu</b></gray>", null, wide, plugin, player,
                (p, view) -> show(p, router)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Step 1 • Select Player"),
                "Staff Mail Recipients",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro.toString()), DIALOG_BODY_WIDTH)),
                List.of()
        );
        DialogType dialogType = actions.isEmpty()
                ? DialogType.notice(back)
                : DialogType.multiAction(actions, back, 1);
        JavaDialogFactory.show(player, base, dialogType);
    }

    // ---- Step 2: Category & Presets ----
    public void showCategoryAndPreset(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        String safeTarget = TextSanitizer.escapeMiniMessage(draft.getRecipient() != null ? draft.getRecipient() : "-");
        String statusTag = draft.isTargetOnline() ? "<green>Online</green>" : "<gray>Offline</gray>";

        String intro = "<color:#ffa502><b>» STAFF MAIL • STEP 2: CATEGORY & PRESET «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>" + safeTarget + "</b></white> <dark_gray>(</dark_gray>" + statusTag + "<dark_gray>)</dark_gray><newline>"
                + "<gray>Choose the notice category and optional preset template. Switching presets will replace the message text in the next step.</gray>";

        MailCategory currentCat = draft.getCategory() != null ? draft.getCategory() : MailCategory.PUNISHMENT;
        List<SingleOptionDialogInput.OptionEntry> categoryEntries = List.of(
                SingleOptionDialogInput.OptionEntry.create(MailCategory.PUNISHMENT.name(),
                        JavaDialogFactory.MM.deserialize("<red>Sanction / Warning Notice</red>"),
                        currentCat == MailCategory.PUNISHMENT),
                SingleOptionDialogInput.OptionEntry.create(MailCategory.STAFF_NOTICE.name(),
                        JavaDialogFactory.MM.deserialize("<gold>Official Staff Notice</gold>"),
                        currentCat == MailCategory.STAFF_NOTICE)
        );

        String currentPreset = draft.getSelectedPresetId() != null ? draft.getSelectedPresetId() : "MANUAL";
        List<SingleOptionDialogInput.OptionEntry> templateEntries = new ArrayList<>();
        templateEntries.add(SingleOptionDialogInput.OptionEntry.create("MANUAL",
                JavaDialogFactory.MM.deserialize("<white>Manual / Custom Input</white>"),
                "MANUAL".equalsIgnoreCase(currentPreset)));
        for (ConfigManager.StaffTemplate tpl : config.getStaffTemplates().values()) {
            templateEntries.add(SingleOptionDialogInput.OptionEntry.create(tpl.id(),
                    JavaDialogFactory.MM.deserialize("<yellow>" + TextSanitizer.escapeMiniMessage(tpl.subject()) + "</yellow>"),
                    tpl.id().equalsIgnoreCase(currentPreset)));
        }

        List<DialogInput> inputs = List.of(
                DialogInput.singleOption("category", wide, categoryEntries,
                        JavaDialogFactory.MM.deserialize("<gray>Notice Category</gray>"), true),
                DialogInput.singleOption("template", wide, templateEntries,
                        JavaDialogFactory.MM.deserialize("<gray>Preset Template</gray>"), true)
        );

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#2ed573:#1e90ff><b>Next »</b></gradient>",
                        "<gray>Proceed to edit Subject and Message Body</gray>",
                        wide, plugin, player, (p, view) -> {
                            String catRaw = view.getText("category");
                            MailCategory chosenCat = catRaw != null ? MailCategory.valueOf(catRaw) : MailCategory.PUNISHMENT;
                            String chosenPreset = view.getText("template");
                            if (chosenPreset == null || chosenPreset.isBlank()) {
                                chosenPreset = "MANUAL";
                            }

                            if (!chosenPreset.equalsIgnoreCase(draft.getSelectedPresetId())) {
                                draft.setSelectedPresetId(chosenPreset);
                                ConfigManager.StaffTemplate tpl = config.getStaffTemplates().get(chosenPreset);
                                if (tpl != null) {
                                    draft.setCategory(tpl.category());
                                    draft.setSubject(tpl.subject());
                                    draft.setBody(tpl.body());
                                    draft.setRequireAck(tpl.requireAck());
                                    draft.setExpireDays(tpl.expireDays());
                                } else {
                                    draft.setCategory(chosenCat);
                                    draft.setSubject("");
                                    draft.setBody("");
                                    draft.setRequireAck(true);
                                    draft.setExpireDays(0);
                                }
                            } else {
                                draft.setCategory(chosenCat);
                            }

                            showMessageEditor(p, router, draft);
                        }
                )
        );

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Player Search</b></gray>", null, wide, plugin, player,
                (p, view) -> showPlayerSearch(p, router, draft)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Step 2 • Category & Preset"),
                "Staff Mail Step 2",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro), DIALOG_BODY_WIDTH)),
                inputs
        );
        DialogType dialogType = actions.isEmpty()
                ? DialogType.notice(back)
                : DialogType.multiAction(actions, back, 1);
        JavaDialogFactory.show(player, base, dialogType);
    }

    // ---- Step 3: Subject & Message Body ----
    public void showMessageEditor(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        String safeTarget = TextSanitizer.escapeMiniMessage(draft.getRecipient() != null ? draft.getRecipient() : "-");
        String presetLabel = presetDisplayName(draft.getSelectedPresetId());

        String intro = "<color:#ffa502><b>» STAFF MAIL • STEP 3: WRITE MESSAGE «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>" + safeTarget + "</b></white>"
                + " <dark_gray>|</dark_gray> <gray>Preset:</gray> <yellow>" + TextSanitizer.escapeMiniMessage(presetLabel) + "</yellow>";

        List<DialogInput> inputs = List.of(
                DialogInput.text("subject", wide, JavaDialogFactory.MM.deserialize("<gray>Subject</gray>"),
                        true, draft.getSubject() != null ? draft.getSubject() : "", config.getMaxSubjectLength(), null),
                DialogInput.text("body", wide, JavaDialogFactory.MM.deserialize("<gray>Message Body</gray>"),
                        true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                        TextDialogInput.MultilineOptions.create(null, 95))
        );

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gradient:#2ed573:#1e90ff><b>Next »</b></gradient>",
                        "<gray>Proceed to Acknowledgement, Expiration, and Item Attachments</gray>",
                        wide, plugin, player, (p, view) -> {
                            String subj = view.getText("subject");
                            String body = view.getText("body");
                            draft.setSubject(subj);
                            draft.setBody(body);

                            if (subj == null || subj.isBlank() || body == null || body.isBlank()) {
                                messages.send(p, "invalid-input", Map.of("reason", "Subject and message body are required."));
                                showMessageEditor(p, router, draft);
                                return;
                            }
                            showOptionsAndItems(p, router, draft);
                        }
                )
        );

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Category & Preset</b></gray>", null, wide, plugin, player,
                (p, view) -> {
                    draft.setSubject(view.getText("subject"));
                    draft.setBody(view.getText("body"));
                    showCategoryAndPreset(p, router, draft);
                }
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Step 3 • Write Message"),
                "Staff Mail Step 3",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro), DIALOG_BODY_WIDTH)),
                inputs
        );
        DialogType dialogType = actions.isEmpty()
                ? DialogType.notice(back)
                : DialogType.multiAction(actions, back, 1);
        JavaDialogFactory.show(player, base, dialogType);
    }

    // ---- Step 4: Require Ack, Expiry (0-90d), & 27-Slot Item Picker ----
    public void showOptionsAndItems(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        String safeTarget = TextSanitizer.escapeMiniMessage(draft.getRecipient() != null ? draft.getRecipient() : "-");
        String safeSubject = TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(draft.getSubject(), 28));

        String intro = "<color:#ffa502><b>» STAFF MAIL • STEP 4: OPTIONS & ITEMS «</b></color><newline>"
                + "<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>" + safeTarget + "</b></white>"
                + " <dark_gray>|</dark_gray> <gray>Subject:</gray> <white>" + safeSubject + "</white><newline>"
                + "<color:#ffa502>»</color> <gray>Attached Items:</gray> <gold><b>" + draft.getItems().size() + " / 27 slot(s)</b></gold>"
                + " <dark_gray>(Max " + config.getItemRules().maxItemBytes() + " B per item)</dark_gray>";

        List<DialogInput> inputs = List.of(
                DialogInput.bool("require_ack", JavaDialogFactory.MM.deserialize("<gold>Require recipient acknowledgement</gold>"))
                        .initial(draft.isRequireAck()).build(),
                DialogInput.numberRange("expire_days", JavaDialogFactory.MM.deserialize("<gray>Expiration (0 = Permanent)</gray>"), 0f, 90f)
                        .width(wide).step(1f).initial((float) Math.max(0, Math.min(90, draft.getExpireDays())))
                        .labelFormat("%s: %s day(s)").build()
        );

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<gold><b>📦 Add / Edit Items (Up to 27 Slots)</b></gold>",
                        "<gray>Open 27-slot chest picker (same item byte limit as regular mail)</gray>",
                        wide, plugin, player, (p, view) -> {
                            saveStep4Inputs(view, draft);
                            router.openStaffPicker(p, draft,
                                    saved -> showOptionsAndItems(p, router, saved),
                                    cancelled -> showOptionsAndItems(p, router, cancelled));
                        }
                ),
                JavaDialogFactory.button(
                        "<gradient:#2ed573:#1e90ff><b>Next: Review »</b></gradient>",
                        "<gray>Review full staff mail details before sending</gray>",
                        wide, plugin, player, (p, view) -> {
                            saveStep4Inputs(view, draft);
                            showConfirmation(p, router, draft);
                        }
                )
        );

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Write Message</b></gray>", null, wide, plugin, player,
                (p, view) -> {
                    saveStep4Inputs(view, draft);
                    showMessageEditor(p, router, draft);
                }
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Step 4 • Options & Items"),
                "Staff Mail Step 4",
                false,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro), DIALOG_BODY_WIDTH)),
                inputs
        );
        DialogType dialogType = actions.isEmpty()
                ? DialogType.notice(back)
                : DialogType.multiAction(actions, back, 1);
        JavaDialogFactory.show(player, base, dialogType);
    }

    // ---- Step 5: Text-Only Details + Item Icon List Confirmation ----
    public void showConfirmation(Player player, MailUIRouter router, DraftSession draft) {
        int half = config.getButtonWidth();
        int wide = config.getButtonWide();

        String safeTarget = TextSanitizer.escapeMiniMessage(draft.getRecipient() != null ? draft.getRecipient() : "-");
        String statusWord = draft.isTargetOnline() ? "<green>Online</green>" : "<gray>Offline</gray>";
        MailCategory cat = draft.getCategory() != null ? draft.getCategory() : MailCategory.PUNISHMENT;
        String presetLabel = TextSanitizer.escapeMiniMessage(presetDisplayName(draft.getSelectedPresetId()));
        String expiryText = draft.getExpireDays() <= 0 ? "<green>Permanent</green>" : "<white>" + draft.getExpireDays() + " day(s)</white>";

        StringBuilder summary = new StringBuilder();
        summary.append("<color:#ffa502><b>» STAFF MAIL • STEP 5: CONFIRMATION «</b></color><newline>");
        summary.append("<gray>Review all details below before confirming:</gray><newline><newline>");
        summary.append("<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>").append(safeTarget).append("</b></white> <dark_gray>(</dark_gray>").append(statusWord).append("<dark_gray>)</dark_gray><newline>");
        summary.append("<color:#ffa502>»</color> <gray>Category:</gray> <red>").append(cat.label()).append("</red> <dark_gray>(</dark_gray><yellow>").append(presetLabel).append("</yellow><dark_gray>)</dark_gray><newline>");
        summary.append("<color:#ffa502>»</color> <gray>Subject:</gray> <white><b>").append(draft.getSubject()).append("</b></white><newline>");
        summary.append("<color:#ffa502>»</color> <gray>Require Acknowledgement:</gray> ").append(draft.isRequireAck() ? "<gold>Yes</gold>" : "<gray>No</gray>").append("<newline>");
        summary.append("<color:#ffa502>»</color> <gray>Expiration:</gray> ").append(expiryText).append("<newline>");
        summary.append("<dark_gray><st>--------------------------------</st></dark_gray><newline>");
        summary.append("<color:#ffa502>»</color> <gray>Message Body:</gray><newline><white>").append(draft.getBody()).append("</white><newline>");
        summary.append("<dark_gray><st>--------------------------------</st></dark_gray><newline>");
        summary.append("<color:#ffa502>»</color> <gray>Attached Items:</gray> ");
        if (draft.getItems().isEmpty()) {
            summary.append("<dark_gray>None</dark_gray>");
        } else {
            summary.append("<gold><b>").append(draft.getItems().size()).append(" item(s)</b></gold>");
        }

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(summary.toString()), DIALOG_BODY_WIDTH));

        for (ItemStack item : draft.getItems()) {
            if (item == null || item.getType().isAir()) {
                continue;
            }
            PlainMessageDialogBody desc = DialogBody.plainMessage(
                    JavaDialogFactory.MM.deserialize("<white><b>"
                            + TextSanitizer.escapeMiniMessage(ItemSerializer.extractPlainDisplayName(item))
                            + "</b></white> <gray>x" + item.getAmount() + "</gray>"),
                    ITEM_DESC_WIDTH
            );
            bodies.add(DialogBody.item(item)
                    .description(desc)
                    .showDecorations(true)
                    .showTooltip(true)
                    .width(16)
                    .height(16)
                    .build());
        }

        List<ActionButton> actions = List.of(
                JavaDialogFactory.button(
                        "<green><b>✔ Confirm & Send</b></green>",
                        "<gray>Deliver this official staff mail now</gray>",
                        half, plugin, player, (p, view) -> router.sendStaffDraft(p, draft)
                ),
                JavaDialogFactory.button(
                        "<gray><b>« Back</b></gray>",
                        "<gray>Return to options and item attachments</gray>",
                        half, plugin, player, (p, view) -> showOptionsAndItems(p, router, draft)
                )
        );

        ActionButton cancel = JavaDialogFactory.button(
                "<red><b>✕ Cancel</b></red>",
                "<gray>Discard draft and return to Staff Panel menu</gray>",
                wide, plugin, player, (p, view) -> show(p, router)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Step 5 • Confirmation"),
                "Staff Mail Confirmation",
                false,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, cancel, 2));
    }

    // ---- Staff Mail History ----
    public void showHistory(Player player, MailUIRouter router, List<MailMessage> history) {
        int wide = config.getButtonWide();
        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» STAFF MAIL HISTORY «</b></color><newline>");
        intro.append("<gray>Latest ").append(history.size()).append(" official notices and sanction letters sent by staff.</gray>");
        if (history.isEmpty()) {
            intro.append("<newline><newline><dark_gray>No staff mail records yet.</dark_gray>");
        }

        List<ActionButton> actions = new ArrayList<>();
        for (MailMessage msg : history) {
            OfflinePlayer recip = Bukkit.getOfflinePlayer(msg.recipientUuid());
            String recipName = recip.getName() != null ? recip.getName() : msg.recipientUuid().toString().substring(0, 8);
            String ackTag = msg.requiresAck()
                    ? (msg.isAcknowledged() ? "<green>[Ack]</green>" : "<red>[Pending Ack]</red>")
                    : (msg.read() ? "<green>[Read]</green>" : "<yellow>[Unread]</yellow>");
            String subjSafe = TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.subject(), 20));
            String label = ackTag + " <white>" + subjSafe + "</white> <dark_gray>→ " + TextSanitizer.escapeMiniMessage(recipName) + "</dark_gray>";

            String tip = "<color:#ffa502>»</color> <gray>Target:</gray> <white>" + TextSanitizer.escapeMiniMessage(recipName) + "</white><newline>"
                    + "<color:#ffa502>»</color> <gray>Sender:</gray> <yellow>" + TextSanitizer.escapeMiniMessage(msg.senderName()) + "</yellow><newline>"
                    + "<color:#ffa502>»</color> <gray>Sent:</gray> <white>" + MailUiHelper.formatFullDate(msg.createdAt()) + "</white><newline>"
                    + "<color:#ffa502>»</color> <gray>Items:</gray> <gold>" + msg.attachments().size() + "</gold>";

            actions.add(JavaDialogFactory.button(label, tip, wide, plugin, player,
                    (p, view) -> showHistoryDetail(p, router, msg, recipName, history)));
        }

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to Menu</b></gray>", null, wide, plugin, player,
                (p, view) -> show(p, router)
        );

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Staff History"),
                "MMail Staff History",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(intro.toString()), DIALOG_BODY_WIDTH)),
                List.of()
        );
        DialogType dialogType = actions.isEmpty()
                ? DialogType.notice(back)
                : DialogType.multiAction(actions, back, 1);
        JavaDialogFactory.show(player, base, dialogType);
    }

    private void showHistoryDetail(Player player, MailUIRouter router, MailMessage msg, String recipName, List<MailMessage> history) {
        int wide = config.getButtonWide();
        StringBuilder sb = new StringBuilder();
        sb.append("<color:#ffa502><b>» STAFF MAIL DETAILS «</b></color><newline>");
        sb.append("<color:#ffa502>»</color> <gray>Recipient:</gray> <white><b>").append(TextSanitizer.escapeMiniMessage(recipName)).append("</b></white><newline>");
        sb.append("<color:#ffa502>»</color> <gray>Sender:</gray> <yellow>").append(TextSanitizer.escapeMiniMessage(msg.senderName())).append("</yellow><newline>");
        sb.append("<color:#ffa502>»</color> <gray>Category:</gray> <red>").append(msg.category().label()).append("</red><newline>");
        sb.append("<color:#ffa502>»</color> <gray>Sent:</gray> <white>").append(MailUiHelper.formatFullDate(msg.createdAt())).append("</white><newline>");
        sb.append("<color:#ffa502>»</color> <gray>Read:</gray> ").append(msg.read() ? "<green>Yes</green>" : "<yellow>No</yellow>").append("<newline>");
        if (msg.requiresAck()) {
            sb.append("<color:#ffa502>»</color> <gray>Acknowledged:</gray> ")
                    .append(msg.isAcknowledged() ? "<green>Yes</green>" : "<red>Pending</red>").append("<newline>");
        }
        sb.append("<color:#ffa502>»</color> <gray>Subject:</gray> <white><b>").append(msg.subject()).append("</b></white><newline>");
        sb.append("<dark_gray><st>--------------------------------</st></dark_gray><newline>");
        sb.append("<white>").append(msg.body()).append("</white>");

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(sb.toString()), DIALOG_BODY_WIDTH));

        for (MailAttachment att : msg.attachments()) {
            ItemStack item = ItemSerializer.deserializeAttachment(att);
            String stateText = att.isClaimed() ? "<green>[Claimed]</green>" : "<gold>[Pending Claim]</gold>";
            PlainMessageDialogBody desc = DialogBody.plainMessage(
                    JavaDialogFactory.MM.deserialize("<white><b>" + TextSanitizer.escapeMiniMessage(att.displayNamePlain())
                            + "</b></white> <gray>x" + att.amount() + "</gray> " + stateText),
                    ITEM_DESC_WIDTH
            );
            bodies.add(DialogBody.item(item)
                    .description(desc)
                    .showDecorations(true)
                    .showTooltip(true)
                    .width(16)
                    .height(16)
                    .build());
        }

        ActionButton back = JavaDialogFactory.button(
                "<gray><b>« Back to History</b></gray>", null, wide, plugin, player,
                (p, view) -> showHistory(p, router, history)
        );
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Mail #" + msg.id()),
                "Staff Mail Details",
                true,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                List.of()
        );
        JavaDialogFactory.show(player, base, DialogType.notice(back));
    }

    private static void saveStep4Inputs(io.papermc.paper.dialog.DialogResponseView view, DraftSession draft) {
        draft.setRequireAck(Boolean.TRUE.equals(view.getBoolean("require_ack")));
        Float expFloat = view.getFloat("expire_days");
        draft.setExpireDays(expFloat != null ? Math.max(0, Math.min(90, Math.round(expFloat))) : 0);
    }

    private String presetDisplayName(String presetId) {
        if (presetId == null || presetId.equalsIgnoreCase("MANUAL")) {
            return "Manual / Custom";
        }
        ConfigManager.StaffTemplate tpl = config.getStaffTemplates().get(presetId);
        return tpl != null ? tpl.subject() : presetId;
    }
}
