package net.mappleproject.mmail.command;

import net.mappleproject.mmail.api.MailSendRequest;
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
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MailStaffCommand implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final MessageManager messages;
    private final MailService mailService;
    private final MailUIRouter router;

    public MailStaffCommand(Plugin plugin, MessageManager messages, MailService mailService, MailUIRouter router) {
        this.plugin = plugin;
        this.messages = messages;
        this.mailService = mailService;
        this.router = router;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("mmail.staff")) {
            messages.send(sender, "no-permission", Map.of("permission", "mmail.staff"));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            if (!(sender instanceof Player player)) {
                sendUsage(sender);
                return true;
            }
            router.openStaffPanel(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("send") && args.length >= 4) {
            String target = args[1];
            MailCategory cat = args[2].equalsIgnoreCase("NOTICE") ? MailCategory.STAFF_NOTICE : MailCategory.PUNISHMENT;
            StringBuilder raw = new StringBuilder();
            boolean ack = true;
            for (int i = 3; i < args.length; i++) {
                if (args[i].equalsIgnoreCase("--no-ack")) {
                    ack = false;
                } else {
                    if (!raw.isEmpty()) {
                        raw.append(' ');
                    }
                    raw.append(args[i]);
                }
            }
            String combined = raw.toString().trim();
            int pipe = combined.indexOf('|');
            String subject = pipe > 0 ? combined.substring(0, pipe).trim() : "Official Staff Notice";
            String body = pipe > 0 ? combined.substring(pipe + 1).trim() : combined;

            MailSendRequest req = MailSendRequest.builder()
                    .sender(sender instanceof Player p ? p.getUniqueId() : null, sender.getName())
                    .recipientName(target)
                    .category(cat)
                    .subject(subject)
                    .body(body)
                    .requiresAck(ack)
                    .bypassAll()
                    .build();

            mailService.sendMail(req, () -> true, ignored -> {}).thenAccept(res ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (sender instanceof Player p) {
                            MailUiHelper.sendResultFeedback(p, res, target, messages);
                        } else {
                            sender.sendMessage("[MMailStaff] Status: " + res.status() + " (" + res.detail() + ")");
                        }
                    }));
            return true;
        }

        if (args[0].equalsIgnoreCase("history") && sender instanceof Player player) {
            if (args.length >= 2) {
                router.openInspectMailbox(player, args[1]);
            } else {
                router.openStaffHistory(player);
            }
            return true;
        }

        sendUsage(sender);
        return true;
    }

    private void sendUsage(CommandSender sender) {
        ChatUI.sendHeader(sender, "MMAIL STAFF", "Official Notice Panel");
        ChatUI.sendBullet(sender, "<white>/mailstaff</white> <dark_gray>-</dark_gray> <gray>Open staff official mail GUI</gray>");
        ChatUI.sendBullet(sender, "<white>/mailstaff send <target> <PUNISHMENT|NOTICE> <subject> | <body> [--no-ack]</white>");
        ChatUI.sendBullet(sender, "<white>/mailstaff history <target></white> <dark_gray>-</dark_gray> <gray>Inspect target player's mail history</gray>");
        ChatUI.sendFooter(sender);
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("mmail.staff")) {
            return List.of();
        }
        if (args.length == 1) {
            return MailCommand.filterPrefix(List.of("gui", "send", "history"), args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("send") || args[0].equalsIgnoreCase("history"))) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return MailCommand.filterPrefix(names, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("send")) {
            return MailCommand.filterPrefix(List.of("PUNISHMENT", "NOTICE"), args[2]);
        }
        return List.of();
    }
}
