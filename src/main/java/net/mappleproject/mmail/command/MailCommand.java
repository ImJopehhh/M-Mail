package net.mappleproject.mmail.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.ui.ChatUI;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MailCommand implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final MailService mailService;
    private final MailUIRouter router;

    public MailCommand(Plugin plugin, ConfigManager config, MessageManager messages,
                       MailService mailService, MailUIRouter router) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.mailService = mailService;
        this.router = router;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("mmail.use")) {
            messages.send(player, "no-permission", Map.of("permission", "mmail.use"));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("inbox")) {
            router.openInbox(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "sent" -> router.openSentBox(player, 0);
            case "help" -> sendHelp(player);
            case "read" -> handleRead(player, args);
            case "send" -> handleSend(player, args);
            default -> sendHelp(player);
        }
        return true;
    }

    private void handleRead(Player player, String[] args) {
        if (args.length < 2) {
            router.openInbox(player);
            return;
        }
        try {
            long id = Long.parseLong(args[1]);
            boolean bc = args.length >= 3 && args[2].equalsIgnoreCase("broadcast");
            router.openRead(player, id, bc, net.mappleproject.mmail.model.MailFilter.ALL, "", 0);
        } catch (NumberFormatException ex) {
            messages.send(player, "invalid-input", Map.of("reason", "Mail ID must be a valid number."));
        }
    }

    private void handleSend(Player player, String[] args) {
        if (!player.hasPermission("mmail.send")) {
            messages.send(player, "no-permission", Map.of("permission", "mmail.send"));
            return;
        }
        if (args.length == 1) {
            router.openCompose(player, null);
            return;
        }
        if (args.length == 2) {
            router.openCompose(player, args[1]);
            return;
        }

        String targetName = args[1];
        boolean includeHand = false;
        StringBuilder rawContent = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("--hand")) {
                includeHand = true;
            } else {
                if (!rawContent.isEmpty()) {
                    rawContent.append(' ');
                }
                rawContent.append(args[i]);
            }
        }

        String combined = rawContent.toString().trim();
        String subject;
        String body;
        int pipeIdx = combined.indexOf('|');
        if (pipeIdx > 0) {
            subject = combined.substring(0, pipeIdx).trim();
            body = combined.substring(pipeIdx + 1).trim();
        } else {
            subject = MailUiHelper.previewSnippet(combined, 32);
            body = combined;
        }

        List<ItemStack> items = new ArrayList<>();
        if (includeHand) {
            if (!player.hasPermission("mmail.send.item")) {
                messages.send(player, "no-permission", Map.of("permission", "mmail.send.item"));
                return;
            }
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                messages.send(player, "item-rejected", Map.of("reason", "Your main hand is currently empty."));
                return;
            }
            items.add(hand.clone());
        }

        MailSendRequest req = MailSendRequest.builder()
                .sender(player.getUniqueId(), player.getName())
                .recipientName(targetName)
                .category(MailCategory.PLAYER)
                .subject(subject)
                .body(body)
                .items(items)
                .bypassLimits(player.hasPermission("mmail.send.item.bypass.limit"))
                .bypassBlacklist(player.hasPermission("mmail.send.item.bypass.blacklist"))
                .bypassCooldown(player.hasPermission("mmail.send.item.bypass.cooldown"))
                .bypassCost(player.hasPermission("mmail.send.item.bypass.cost"))
                .allowFormatting(player.hasPermission("mmail.send.formatting"))
                .build();

        mailService.sendMail(
                req,
                MailUiHelper.buildInventoryWithdrawAction(player, items),
                refund -> MailUiHelper.refundItemsToPlayer(player, refund, mailService)
        ).thenAccept(res -> Bukkit.getScheduler().runTask(plugin, () ->
                MailUiHelper.sendResultFeedback(player, res, targetName, messages)));
    }

    private void sendHelp(Player player) {
        int slots = config.resolveMaxSlots(player);
        ChatUI.sendHeader(player, "MMAIL", "Command Guide");
        sendClickableCommand(player, "/mail", "Open your inbox and main menu");
        sendClickableCommand(player, "/mail send [player]", "Open the compose mail form");
        ChatUI.sendBullet(player, "<white>/mail send <player> <subject> | <message> [--hand]</white> <dark_gray>-</dark_gray> <gray>Quick send via chat</gray>");
        sendClickableCommand(player, "/mail sent", "Track read and claim status of sent mail");
        ChatUI.sendItem(player, "Item Slot Limit", "<white>" + slots + " slot(s) per mail</white>");
        ChatUI.sendFooter(player);
    }

    private static void sendClickableCommand(Player player, String cmd, String desc) {
        Component line = ChatUI.parse("  <color:#ffa502>»</color> <yellow>" + cmd + "</yellow> <dark_gray>-</dark_gray> <gray>" + desc + "</gray>")
                .clickEvent(ClickEvent.suggestCommand(cmd))
                .hoverEvent(HoverEvent.showText(ChatUI.parse("<gray>Click to autofill command</gray>")));
        player.sendMessage(line);
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return filterPrefix(List.of("inbox", "send", "sent", "read", "help"), args[0]);
        }
        // Only online visible players are suggested to preserve offline player privacy
        if (args.length == 2 && args[0].equalsIgnoreCase("send") && sender instanceof Player viewer) {
            List<String> onlineNames = new ArrayList<>();
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (!target.getUniqueId().equals(viewer.getUniqueId()) && viewer.canSee(target)) {
                    onlineNames.add(target.getName());
                }
            }
            return filterPrefix(onlineNames, args[1]);
        }
        return List.of();
    }

    static List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(lower)) {
                matched.add(opt);
            }
        }
        return matched;
    }
}
