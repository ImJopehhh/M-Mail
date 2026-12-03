package net.mappleproject.mmail.command;

import net.mappleproject.mmail.api.BroadcastRequest;
import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.service.BroadcastService;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.ui.ChatUI;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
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
import java.util.concurrent.CompletableFuture;

public class MailAdminCommand implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final MessageManager messages;
    private final MailRepository repo;
    private final MailService mailService;
    private final BroadcastService broadcastService;
    private final MailUIRouter router;
    private final Runnable reloadCallback;

    public MailAdminCommand(Plugin plugin, MessageManager messages, MailRepository repo,
                            MailService mailService, BroadcastService broadcastService,
                            MailUIRouter router, Runnable reloadCallback) {
        this.plugin = plugin;
        this.messages = messages;
        this.repo = repo;
        this.mailService = mailService;
        this.broadcastService = broadcastService;
        this.router = router;
        this.reloadCallback = reloadCallback;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("mmail.admin")) {
            messages.send(sender, "no-permission", Map.of("permission", "mmail.admin"));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            if (!(sender instanceof Player player)) {
                sendUsage(sender);
                return true;
            }
            router.openAdminPortal(player);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                reloadCallback.run();
                messages.send(sender, "reload-success");
            }
            case "inspect" -> {
                if (args.length < 2) {
                    sendUsage(sender);
                    return true;
                }
                if (sender instanceof Player player) {
                    router.openInspectMailbox(player, args[1]);
                } else {
                    repo.findUserByName(args[1]).thenAccept(opt -> {
                        if (opt.isEmpty()) {
                            sender.sendMessage("[MMailAdmin] User not found: " + args[1]);
                            return;
                        }
                        repo.inspectTargetMailbox(opt.get().uuid(), 10).thenAccept(list -> {
                            sender.sendMessage("[MMailAdmin] Inspect " + args[1] + ": " + list.size() + " rows.");
                        });
                    });
                }
            }
            case "audit" -> {
                if (!sender.hasPermission("mmail.admin.audit")) {
                    messages.send(sender, "no-permission", Map.of("permission", "mmail.admin.audit"));
                    return true;
                }
                if (sender instanceof Player player) {
                    router.openAuditLog(player);
                } else {
                    repo.fetchRecentAudit(10).thenAccept(entries ->
                            entries.forEach(e -> sender.sendMessage("[Audit] " + e.action() + " | " + e.detail())));
                }
            }
            case "broadcast" -> handleCliBroadcast(sender, args);
            case "send" -> handleCliSend(sender, args);
            case "importusers" -> handleImportUsers(sender);
            default -> sendUsage(sender);
        }
        return true;
    }

    private void handleCliBroadcast(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sendUsage(sender);
            return;
        }
        BroadcastScope scope;
        try {
            scope = BroadcastScope.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            scope = BroadcastScope.ALL_REGISTERED;
        }

        boolean includeFuture = false;
        boolean attachHand = false;
        StringBuilder raw = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("--include-future")) {
                includeFuture = true;
            } else if (args[i].equalsIgnoreCase("--hand")) {
                attachHand = true;
            } else {
                if (!raw.isEmpty()) {
                    raw.append(' ');
                }
                raw.append(args[i]);
            }
        }
        String combined = raw.toString().trim();
        int pipe = combined.indexOf('|');
        String subject = pipe > 0 ? combined.substring(0, pipe).trim() : "Server Announcement";
        String body = pipe > 0 ? combined.substring(pipe + 1).trim() : combined;

        List<ItemStack> items = new ArrayList<>();
        if (attachHand && sender instanceof Player p) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (!hand.getType().isAir()) {
                items.add(hand.clone());
            }
        }

        BroadcastRequest req = BroadcastRequest.builder()
                .sender(sender instanceof Player p ? p.getUniqueId() : null, sender.getName())
                .category(items.isEmpty() ? MailCategory.ADMIN_BROADCAST : MailCategory.ADMIN_COMPENSATION)
                .scope(scope)
                .includeFuture(includeFuture)
                .subject(subject)
                .body(body)
                .items(items)
                .build();

        broadcastService.sendBroadcast(req).thenAccept(id -> Bukkit.getScheduler().runTask(plugin, () ->
                messages.send(sender, "broadcast-sent", Map.of("subject", subject, "scope", req.scope().name()))));
    }

    private void handleCliSend(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sendUsage(sender);
            return;
        }
        String target = args[1];
        boolean attachHand = false;
        boolean ack = false;
        StringBuilder raw = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("--hand")) {
                attachHand = true;
            } else if (args[i].equalsIgnoreCase("--ack")) {
                ack = true;
            } else {
                if (!raw.isEmpty()) {
                    raw.append(' ');
                }
                raw.append(args[i]);
            }
        }
        String combined = raw.toString().trim();
        int pipe = combined.indexOf('|');
        String subject = pipe > 0 ? combined.substring(0, pipe).trim() : "Admin Mail";
        String body = pipe > 0 ? combined.substring(pipe + 1).trim() : combined;

        List<ItemStack> items = new ArrayList<>();
        if (attachHand && sender instanceof Player p) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (!hand.getType().isAir()) {
                items.add(hand.clone());
            }
        }

        MailSendRequest req = MailSendRequest.builder()
                .sender(sender instanceof Player p ? p.getUniqueId() : null, sender.getName())
                .recipientName(target)
                .category(MailCategory.ADMIN_COMPENSATION)
                .subject(subject)
                .body(body)
                .requiresAck(ack)
                .items(items)
                .bypassAll()
                .build();

        mailService.sendMail(req, () -> true, ignored -> {}).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (sender instanceof Player p) {
                        MailUiHelper.sendResultFeedback(p, res, target, messages);
                    } else {
                        sender.sendMessage("[MMailAdmin] Send status: " + res.status() + " (" + res.detail() + ")");
                    }
                }));
    }

    private void handleImportUsers(CommandSender sender) {
        ChatUI.send(sender, "<color:#ffa502>»</color> <gray>Starting async import of registered offline players...</gray>");
        CompletableFuture.runAsync(() -> {
            OfflinePlayer[] all = Bukkit.getOfflinePlayers();
            int imported = 0;
            for (OfflinePlayer off : all) {
                if (off.getName() == null || !off.hasPlayedBefore()) {
                    continue;
                }
                long firstPlayed = off.getFirstPlayed() > 0 ? off.getFirstPlayed() : System.currentTimeMillis();
                long lastPlayed = off.getLastSeen() > 0 ? off.getLastSeen() : firstPlayed;
                repo.upsertUser(off.getUniqueId(), off.getName(), false, Math.min(firstPlayed, lastPlayed)).join();
                imported++;
            }
            int finalCount = imported;
            Bukkit.getScheduler().runTask(plugin, () ->
                    ChatUI.send(sender, "<color:#ffa502>»</color> <green>SUCCESS:</green> <gray>Synced <white>" + finalCount + "</white> registered account(s).</gray>"));
        });
    }

    private void sendUsage(CommandSender sender) {
        ChatUI.sendHeader(sender, "MMAIL ADMIN", "Administrative Commands");
        ChatUI.sendBullet(sender, "<white>/mailadmin</white> <dark_gray>-</dark_gray> <gray>Open Admin Portal GUI</gray>");
        ChatUI.sendBullet(sender, "<white>/mailadmin broadcast <ALL_REGISTERED|ONLINE_NOW|ACTIVE_DAYS> <subject> | <body> [--hand] [--include-future]</white>");
        ChatUI.sendBullet(sender, "<white>/mailadmin send <target> <subject> | <body> [--hand] [--ack]</white>");
        ChatUI.sendBullet(sender, "<white>/mailadmin inspect <target></white> | <white>/mailadmin audit</white> | <white>/mailadmin importusers</white> | <white>/mailadmin reload</white>");
        ChatUI.sendFooter(sender);
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("mmail.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return MailCommand.filterPrefix(List.of("gui", "broadcast", "send", "inspect", "audit", "importusers", "reload"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("broadcast")) {
            return MailCommand.filterPrefix(List.of("ALL_REGISTERED", "ONLINE_NOW", "ACTIVE_DAYS"), args[1]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("send") || args[0].equalsIgnoreCase("inspect"))) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return MailCommand.filterPrefix(names, args[1]);
        }
        return List.of();
    }
}
