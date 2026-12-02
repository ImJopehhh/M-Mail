package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.security.ItemValidator;
import net.mappleproject.mmail.ui.MailUIRouter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.CustomForm;

import java.util.Map;

public class BedrockComposeForm {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockComposeForm(Plugin plugin, ConfigManager config, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, MailUIRouter router, DraftSession draft) {
        int maxSlots = config.resolveMaxSlots(player);
        boolean canAttach = player.hasPermission("mmail.send.item") && config.getItemRules().enabled();

        ItemStack hand = player.getInventory().getItemInMainHand();
        String handText = !hand.getType().isAir()
                ? BedrockTextConverter.toLegacy(ItemSerializer.extractPlainDisplayName(hand)) + " x" + hand.getAmount()
                : "Kosong";

        String pickerInfo = draft.getItems().isEmpty() ? "" : " §8| §aPicker: §f" + draft.getItems().size() + " item";
        CustomForm.Builder form = CustomForm.builder()
                .title(messages.formatBedrock("bedrock.compose-title", "§8» §6§lMMAIL §8• §7Tulis Surat§r", Map.of()))
                .label("§e» §7Tangan Utama: §f" + handText + " §8| §7Maks Slot: §f" + (canAttach ? maxSlots : 0) + pickerInfo + "§r")
                .input("§7Nama Penerima", "Nama pemain Java atau Bedrock...", draft.getRecipient() != null ? draft.getRecipient() : "")
                .input("§7Subjek Surat", "Judul singkat surat...", draft.getSubject() != null ? draft.getSubject() : "")
                .input("§7Isi Pesan", "Tulis isi pesanmu di sini...", draft.getBody() != null ? draft.getBody() : "");

        boolean showHandToggle = canAttach && draft.getItems().isEmpty();
        boolean showPickerToggle = canAttach && maxSlots > 1;

        if (showHandToggle) {
            form.toggle("§eLampirkan item di tangan utama?§r", false);
        }
        if (showPickerToggle) {
            form.toggle("§bPilih multi-item lewat Inventory Picker?§r", false);
        }

        form.validResultHandler(response -> {
            response.includeLabels(false);
            String recipient = response.asInput();
            String subject = response.asInput();
            String body = response.asInput();
            boolean attachHand = showHandToggle && response.asToggle();
            boolean openPicker = showPickerToggle && response.asToggle();

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                draft.setRecipient(recipient);
                draft.setSubject(subject);
                draft.setBody(body);

                if (openPicker) {
                    router.openMultiItemPicker(player, draft, maxSlots,
                            saved -> show(player, router, saved),
                            cancelled -> show(player, router, cancelled));
                    return;
                }

                if (attachHand && draft.getItems().isEmpty()) {
                    ItemStack currentHand = player.getInventory().getItemInMainHand();
                    if (currentHand.getType().isAir()) {
                        messages.send(player, "item-rejected", Map.of("reason", "Tangan utama kamu sedang kosong."));
                        return;
                    }
                    ItemValidator.Result check = ItemValidator.validateItem(
                            currentHand,
                            player.hasPermission("mmail.send.item.bypass.limit"),
                            player.hasPermission("mmail.send.item.bypass.blacklist"),
                            config.getItemRules()
                    );
                    if (!check.valid()) {
                        messages.send(player, "item-rejected", Map.of("reason", check.reason()));
                        return;
                    }
                    draft.getItems().add(currentHand.clone());
                }

                if (recipient == null || recipient.isBlank() || subject == null || subject.isBlank() || body == null || body.isBlank()) {
                    messages.send(player, "invalid-input", Map.of("reason", "Penerima, subjek, dan isi surat wajib diisi."));
                    return;
                }

                router.confirmAndSendPlayerDraft(player, draft);
            });
        });

        floodgate.sendForm(player.getUniqueId(), form.build());
    }
}
