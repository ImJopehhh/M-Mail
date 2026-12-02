package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.security.ItemSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.ModalForm;

import java.util.List;
import java.util.Map;

public class BedrockConfirmForm {

    private final Plugin plugin;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockConfirmForm(Plugin plugin, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void show(Player player, String summaryMiniOrText, List<ItemStack> previewItems,
                     Runnable onConfirm, Runnable onCancel) {
        StringBuilder content = new StringBuilder(BedrockTextConverter.toLegacy(summaryMiniOrText));
        if (previewItems != null && !previewItems.isEmpty()) {
            content.append("\n\n§6§l[ ITEM DILAMPIRKAN ]§r");
            for (ItemStack item : previewItems) {
                if (item != null && !item.getType().isAir()) {
                    content.append("\n§e» §f").append(BedrockTextConverter.toLegacy(ItemSerializer.extractPlainDisplayName(item)))
                            .append(" §7x").append(item.getAmount()).append("§r");
                }
            }
        }

        ModalForm form = ModalForm.builder()
                .title(messages.formatBedrock("bedrock.confirm-title", "§8» §6§lKONFIRMASI§r", Map.of()))
                .content(content.toString())
                .button1("§a§lYa, Lanjutkan§r")
                .button2("§c§lBatal§r")
                .validResultHandler(response -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (response.clickedFirst()) {
                        onConfirm.run();
                    } else {
                        onCancel.run();
                    }
                }))
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }
}
