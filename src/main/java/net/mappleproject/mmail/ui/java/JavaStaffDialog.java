package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class JavaStaffDialog {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    public JavaStaffDialog(Plugin plugin, ConfigManager config, MessageManager messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    public void show(Player player, MailUIRouter router, DraftSession draft) {
        int wide = config.getButtonWide();
        int maxSlots = config.resolveMaxSlots(player);

        StringBuilder intro = new StringBuilder();
        intro.append("<color:#ffa502><b>» STAFF OFFICIAL NOTICE PANEL «</b></color><newline>");
        intro.append("<gray>Send official notices or sanction letters to players. Letters requiring acknowledgement cannot be deleted until confirmed by the recipient.</gray>");
        if (!draft.getItems().isEmpty()) {
            intro.append("<newline><color:#ffa502>»</color> <gray>Selected Attachments:</gray> <green>").append(draft.getItems().size()).append(" item(s)</green>");
        }

        List<SingleOptionDialogInput.OptionEntry> categoryEntries = List.of(
                SingleOptionDialogInput.OptionEntry.create(MailCategory.PUNISHMENT.name(),
                        JavaDialogFactory.MM.deserialize("<red>Sanction / Warning Notice</red>"),
                        draft.getCategory() == null || draft.getCategory() == MailCategory.PUNISHMENT),
                SingleOptionDialogInput.OptionEntry.create(MailCategory.STAFF_NOTICE.name(),
                        JavaDialogFactory.MM.deserialize("<gold>Official Staff Notice</gold>"),
                        draft.getCategory() == MailCategory.STAFF_NOTICE)
        );

        List<SingleOptionDialogInput.OptionEntry> templateEntries = new ArrayList<>();
        templateEntries.add(SingleOptionDialogInput.OptionEntry.create("MANUAL",
                JavaDialogFactory.MM.deserialize("<white>Manual / Custom Input</white>"), true));
        for (ConfigManager.StaffTemplate tpl : config.getStaffTemplates().values()) {
            templateEntries.add(SingleOptionDialogInput.OptionEntry.create(tpl.id(),
                    JavaDialogFactory.MM.deserialize("<yellow>" + TextSanitizer.escapeMiniMessage(tpl.subject()) + "</yellow>"), false));
        }

        List<DialogInput> inputs = List.of(
                DialogInput.text("target", wide, JavaDialogFactory.MM.deserialize("<gray>Target Player</gray>"),
                        true, draft.getRecipient() != null ? draft.getRecipient() : "", 16, null),
                DialogInput.singleOption("category", wide, categoryEntries,
                        JavaDialogFactory.MM.deserialize("<gray>Notice Category</gray>"), true),
                DialogInput.singleOption("template", wide, templateEntries,
                        JavaDialogFactory.MM.deserialize("<gray>Preset Template (Optional)</gray>"), true),
                DialogInput.text("subject", wide, JavaDialogFactory.MM.deserialize("<gray>Subject</gray>"),
                        true, draft.getSubject() != null ? draft.getSubject() : "", config.getMaxSubjectLength(), null),
                DialogInput.text("body", wide, JavaDialogFactory.MM.deserialize("<gray>Message Body</gray>"),
                        true, draft.getBody() != null ? draft.getBody() : "", config.getMaxBodyLength(),
                        TextDialogInput.MultilineOptions.create(5, 85)),
                DialogInput.bool("require_ack", JavaDialogFactory.MM.deserialize("<gold>Require recipient acknowledgement</gold>"))
                        .initial(true).build(),
                DialogInput.numberRange("expire_days", JavaDialogFactory.MM.deserialize("<gray>Expiration (0 = Permanent)</gray>"), 0f, 90f)
                        .width(wide).step(1f).initial((float) draft.getExpireDays())
                        .labelFormat("%s: %s day(s)").build(),
                DialogInput.bool("attach_hand", JavaDialogFactory.MM.deserialize("<aqua>Attach main hand item</aqua>"))
                        .initial(false).build()
        );

        List<ActionButton> actions = new ArrayList<>();
        actions.add(JavaDialogFactory.button(
                "<gradient:#f5af19:#e17055><b>✔ Send Official Notice</b></gradient>",
                "<gray>Send staff notice to target and record in audit log</gray>",
                wide, plugin, player, (p, view) -> {
                    String target = view.getText("target");
                    String tplId = view.getText("template");
                    ConfigManager.StaffTemplate tpl = tplId != null ? config.getStaffTemplates().get(tplId) : null;

                    MailCategory cat = MailCategory.valueOf(view.getText("category") != null ? view.getText("category") : MailCategory.PUNISHMENT.name());
                    String subj = view.getText("subject");
                    String body = view.getText("body");
                    boolean reqAck = Boolean.TRUE.equals(view.getBoolean("require_ack"));
                    Float expFloat = view.getFloat("expire_days");
                    int expireDays = expFloat != null ? Math.round(expFloat) : 0;

                    if (tpl != null && (subj == null || subj.isBlank())) {
                        cat = tpl.category();
                        subj = tpl.subject();
                        body = tpl.body();
                        reqAck = tpl.requireAck();
                        expireDays = tpl.expireDays();
                    }

                    draft.setRecipient(target);
                    draft.setCategory(cat);
                    draft.setSubject(subj);
                    draft.setBody(body);
                    draft.setRequireAck(reqAck);
                    draft.setExpireDays(expireDays);

                    if (Boolean.TRUE.equals(view.getBoolean("attach_hand")) && draft.getItems().isEmpty()) {
                        ItemStack hand = p.getInventory().getItemInMainHand();
                        if (!hand.getType().isAir()) {
                            draft.getItems().add(hand.clone());
                        }
                    }

                    if (draft.getRecipient() == null || draft.getRecipient().isBlank()
                            || draft.getSubject() == null || draft.getSubject().isBlank()
                            || draft.getBody() == null || draft.getBody().isBlank()) {
                        messages.send(p, "invalid-input", Map.of("reason", "Target, subject, and message body are required."));
                        show(p, router, draft);
                        return;
                    }

                    router.confirmAndSendStaffDraft(p, draft);
                }
        ));

        actions.add(JavaDialogFactory.button(
                "<gold><b>Select Multi-Items (Inventory)</b></gold>",
                "<gray>Attach up to " + maxSlots + " item(s)</gray>",
                wide, plugin, player, (p, view) -> {
                    draft.setRecipient(view.getText("target"));
                    draft.setSubject(view.getText("subject"));
                    draft.setBody(view.getText("body"));
                    router.openMultiItemPicker(p, draft, maxSlots,
                            saved -> show(p, router, saved),
                            cancelled -> show(p, router, cancelled));
                }
        ));

        ActionButton close = JavaDialogFactory.closeButton("<red><b>✕ Close Staff Panel</b></red>", wide, plugin, player, null);
        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL STAFF", "Official Notice & Sanctions"),
                "MMail Staff Panel",
                true,
                DialogBase.DialogAfterAction.NONE,
                List.of(JavaDialogFactory.body(intro.toString(), config)),
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, close, 1));
    }
}
