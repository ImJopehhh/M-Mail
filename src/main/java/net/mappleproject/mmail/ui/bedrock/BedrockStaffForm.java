package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.ui.MailUIRouter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.CustomForm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class BedrockStaffForm {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockStaffForm(Plugin plugin, ConfigManager config, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, MailUIRouter router, DraftSession draft) {
        int maxSlots = config.resolveMaxSlots(player);

        List<String> categories = List.of("Sanction / Warning Notice", "Official Staff Notice");
        List<ConfigManager.StaffTemplate> templateList = new ArrayList<>(config.getStaffTemplates().values());
        List<String> templateLabels = new ArrayList<>();
        templateLabels.add("Manual / Custom Input");
        for (ConfigManager.StaffTemplate tpl : templateList) {
            templateLabels.add(BedrockTextConverter.toLegacy(tpl.subject()));
        }

        CustomForm form = CustomForm.builder()
                .title(messages.formatBedrock("bedrock.staff-title", "§8» §c§lMMAIL STAFF §8• §7Official Notice§r", Map.of()))
                .label("§e» §7Send official staff notices or sanction letters to players.§r")
                .input("§7Target Player Name", "Example: Steve", draft.getRecipient() != null ? draft.getRecipient() : "")
                .dropdown("§7Notice Category", categories, draft.getCategory() == MailCategory.STAFF_NOTICE ? 1 : 0)
                .dropdown("§7Preset Template (Optional)", templateLabels, 0)
                .input("§7Subject", "Leave blank if using preset", draft.getSubject() != null ? draft.getSubject() : "")
                .input("§7Message Body", "Leave blank if using preset", draft.getBody() != null ? draft.getBody() : "")
                .toggle("§eRequire recipient acknowledgement?§r", true)
                .slider("§7Expiration (Days, 0 = Permanent)", 0f, 90f, 1f, (float) draft.getExpireDays())
                .toggle("§bAttach main hand item?§r", false)
                .toggle("§6Open multi-item Inventory Picker?§r", false)
                .validResultHandler(response -> {
                    response.includeLabels(false);
                    String target = response.asInput();
                    int catIdx = response.asDropdown();
                    int tplIdx = response.asDropdown();
                    String subj = response.asInput();
                    String body = response.asInput();
                    boolean reqAck = response.asToggle();
                    int expDays = Math.round(response.asSlider());
                    boolean attachHand = response.asToggle();
                    boolean openPicker = response.asToggle();

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        MailCategory cat = catIdx == 1 ? MailCategory.STAFF_NOTICE : MailCategory.PUNISHMENT;
                        String finalSubj = subj;
                        String finalBody = body;
                        boolean finalAck = reqAck;
                        int finalExp = expDays;

                        if (tplIdx > 0 && tplIdx - 1 < templateList.size() && (finalSubj == null || finalSubj.isBlank())) {
                            ConfigManager.StaffTemplate tpl = templateList.get(tplIdx - 1);
                            cat = tpl.category();
                            finalSubj = tpl.subject();
                            finalBody = tpl.body();
                            finalAck = tpl.requireAck();
                            finalExp = tpl.expireDays();
                        }

                        draft.setRecipient(target);
                        draft.setCategory(cat);
                        draft.setSubject(finalSubj);
                        draft.setBody(finalBody);
                        draft.setRequireAck(finalAck);
                        draft.setExpireDays(finalExp);

                        if (openPicker) {
                            router.openMultiItemPicker(player, draft, maxSlots,
                                    saved -> show(player, router, saved),
                                    cancelled -> show(player, router, cancelled));
                            return;
                        }
                        if (attachHand && draft.getItems().isEmpty()) {
                            ItemStack hand = player.getInventory().getItemInMainHand();
                            if (!hand.getType().isAir()) {
                                draft.getItems().add(hand.clone());
                            }
                        }
                        if (target == null || target.isBlank() || finalSubj == null || finalSubj.isBlank() || finalBody == null || finalBody.isBlank()) {
                            messages.send(player, "invalid-input", Map.of("reason", "Target, subject, and message body are required."));
                            return;
                        }
                        router.confirmAndSendStaffDraft(player, draft);
                    });
                })
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }
}
