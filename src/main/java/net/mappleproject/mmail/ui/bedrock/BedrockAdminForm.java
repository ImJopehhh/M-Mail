package net.mappleproject.mmail.ui.bedrock;

import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.model.AuditEntry;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;

import java.util.List;
import java.util.Map;

public class BedrockAdminForm {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final FloodgateHook floodgate;

    public BedrockAdminForm(Plugin plugin, ConfigManager config, MessageManager messages, FloodgateHook floodgate) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.floodgate = floodgate;
    }

    public void showPortal(Player player, MailUIRouter router, MailRepository.ServerStats stats, String toastBackend) {
        String content = "§6§l[ MMAIL ADMINISTRATION PORTAL ]§r\n"
                + "§e» §7Registered Players: §f§l" + stats.registeredUsers() + "§r\n"
                + "§e» §7Total Direct Mails: §f" + stats.totalDirectMails() + " §8| §7Active Broadcasts: §6" + stats.activeBroadcasts() + "§r\n"
                + "§e» §7Toast Engine: §b" + toastBackend + "§r";

        SimpleForm form = SimpleForm.builder()
                .title(messages.formatBedrock("bedrock.admin-title", "§8» §6§lMMAIL ADMIN §8• §7Control Panel§r", Map.of()))
                .content(content)
                .button("§6§lCreate Broadcast / Compensation§r\n§7Send global announcements or rewards§r")
                .button("§b§lInspect Player Mailbox§r\n§7View mail records for a player§r")
                .button("§e§lRecent Audit Log§r\n§7View item and staff transaction history§r")
                .button("§a§lReload Configuration§r")
                .button("§c§l[ Close ]§r")
                .validResultHandler(response -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    switch (response.clickedButtonId()) {
                        case 0 -> showBroadcastForm(player, router, new DraftSession(DraftSession.Mode.ADMIN_BROADCAST));
                        case 1 -> showInspectInput(player, router);
                        case 2 -> router.openAuditLog(player);
                        case 3 -> router.reloadAndReopenAdmin(player);
                        default -> {}
                    }
                }))
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }

    public void showBroadcastForm(Player player, MailUIRouter router, DraftSession draft) {
        int maxSlots = config.resolveMaxSlots(player);
        List<String> scopes = List.of("All Registered Players", "Online Players Only", "Active Within N Days");

        CustomForm form = CustomForm.builder()
                .title("§8» §6§lMMAIL ADMIN §8• §7Mass Broadcast§r")
                .label("§e» §7Send a mass announcement or compensation package.§r")
                .dropdown("§7Target Scope", scopes, draft.getBroadcastScope().ordinal())
                .slider("§7Active Days Window (Active Days Mode)", 1f, 365f, 1f, (float) draft.getActiveDays())
                .toggle("§eAllow new accounts joined after broadcast to claim?§r", draft.isIncludeFuture())
                .input("§7Broadcast Subject", "Announcement or reward title...", draft.getSubject() != null ? draft.getSubject() : "")
                .input("§7Broadcast Message", "Announcement or compensation details...", draft.getBody() != null ? draft.getBody() : "")
                .toggle("§bAttach main hand item?§r", false)
                .toggle("§6Open multi-item Inventory Picker?§r", false)
                .validResultHandler(response -> {
                    response.includeLabels(false);
                    int scopeIdx = response.asDropdown();
                    int activeDays = Math.round(response.asSlider());
                    boolean includeFuture = response.asToggle();
                    String subj = response.asInput();
                    String body = response.asInput();
                    boolean attachHand = response.asToggle();
                    boolean openPicker = response.asToggle();

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        BroadcastScope scope = scopeIdx >= 0 && scopeIdx < BroadcastScope.values().length
                                ? BroadcastScope.values()[scopeIdx]
                                : BroadcastScope.ALL_REGISTERED;
                        draft.setBroadcastScope(scope);
                        draft.setActiveDays(activeDays);
                        draft.setIncludeFuture(includeFuture);
                        draft.setSubject(subj);
                        draft.setBody(body);

                        if (openPicker) {
                            router.openMultiItemPicker(player, draft, maxSlots,
                                    saved -> showBroadcastForm(player, router, saved),
                                    cancelled -> showBroadcastForm(player, router, cancelled));
                            return;
                        }
                        if (attachHand && draft.getItems().isEmpty()) {
                            ItemStack hand = player.getInventory().getItemInMainHand();
                            if (!hand.getType().isAir()) {
                                draft.getItems().add(hand.clone());
                            }
                        }
                        draft.setCategory(draft.getItems().isEmpty() ? MailCategory.ADMIN_BROADCAST : MailCategory.ADMIN_COMPENSATION);
                        if (subj == null || subj.isBlank() || body == null || body.isBlank()) {
                            messages.send(player, "invalid-input", Map.of("reason", "Broadcast subject and message are required."));
                            return;
                        }
                        router.confirmAndSendBroadcastDraft(player, draft);
                    });
                })
                .build();

        floodgate.sendForm(player.getUniqueId(), form);
    }

    private void showInspectInput(Player player, MailUIRouter router) {
        CustomForm form = CustomForm.builder()
                .title("§8» §6§lMMAIL ADMIN §8• §7Inspect§r")
                .input("§7Target Player Name", "Example: Steve")
                .validResultHandler(response -> {
                    String target = response.asInput(0);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline() && target != null && !target.isBlank()) {
                            router.openInspectMailbox(player, target.trim());
                        }
                    });
                })
                .build();
        floodgate.sendForm(player.getUniqueId(), form);
    }

    public void showInspectResults(Player player, MailUIRouter router, String targetName, List<MailMessage> mails) {
        StringBuilder sb = new StringBuilder();
        sb.append("§6§l[ INSPECTION RESULTS: ").append(targetName).append(" ]§r\n");
        if (mails.isEmpty()) {
            sb.append("§7No direct mail records found for this player.§r");
        } else {
            for (MailMessage m : mails) {
                sb.append("§e» §f#").append(m.id()).append(" §7[").append(m.category().name()).append("] §f")
                        .append(BedrockTextConverter.toLegacy(MailUiHelper.previewSnippet(m.subject(), 24))).append("§r\n");
            }
        }
        SimpleForm form = SimpleForm.builder()
                .title("§8» §6§lMMAIL ADMIN §8• §7Inspect§r")
                .content(sb.toString())
                .button("§7« Back to Admin Portal§r")
                .validResultHandler(r -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        router.openAdminPortal(player);
                    }
                }))
                .build();
        floodgate.sendForm(player.getUniqueId(), form);
    }

    public void showAuditLog(Player player, MailUIRouter router, List<AuditEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("§6§l[ RECENT AUDIT LOG ]§r\n");
        if (entries.isEmpty()) {
            sb.append("§7No recorded activity yet.§r");
        } else {
            for (AuditEntry e : entries) {
                sb.append("§e» §f").append(e.action()).append(" §8• §7")
                        .append(MailUiHelper.formatTime(e.createdAt())).append(" §f")
                        .append(BedrockTextConverter.toLegacy(MailUiHelper.previewSnippet(e.detail(), 36))).append("§r\n");
            }
        }
        SimpleForm form = SimpleForm.builder()
                .title("§8» §6§lMMAIL ADMIN §8• §7Audit Log§r")
                .content(sb.toString())
                .button("§7« Back to Admin Portal§r")
                .validResultHandler(r -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        router.openAdminPortal(player);
                    }
                }))
                .build();
        floodgate.sendForm(player.getUniqueId(), form);
    }
}
