package net.mappleproject.mmail;

import net.mappleproject.mmail.api.BroadcastRequest;
import net.mappleproject.mmail.api.MMailAPI;
import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.command.MailAdminCommand;
import net.mappleproject.mmail.command.MailCommand;
import net.mappleproject.mmail.command.MailStaffCommand;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.database.DatabaseManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.integration.FloodgateHook;
import net.mappleproject.mmail.integration.PlaceholderApiHook;
import net.mappleproject.mmail.integration.VaultHook;
import net.mappleproject.mmail.integration.skript.SkriptHook;
import net.mappleproject.mmail.listener.PlayerLifecycleListener;
import net.mappleproject.mmail.model.MailSendResult;
import net.mappleproject.mmail.security.RateLimiter;
import net.mappleproject.mmail.service.BroadcastService;
import net.mappleproject.mmail.service.CrossServerSyncService;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.service.NotificationService;
import net.mappleproject.mmail.toast.FallbackToastBackend;
import net.mappleproject.mmail.toast.PacketEventsToastBackend;
import net.mappleproject.mmail.toast.StaticAdvancementToastBackend;
import net.mappleproject.mmail.toast.ToastBackend;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.picker.MultiItemPickerGui;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class MMailPlugin extends JavaPlugin implements MMailAPI {

    private ConfigManager configManager;
    private MessageManager messageManager;
    private DatabaseManager databaseManager;
    private MailRepository repository;
    private RateLimiter rateLimiter;
    private VaultHook vaultHook;
    private FloodgateHook floodgateHook;
    private NotificationService notificationService;
    private MailService mailService;
    private BroadcastService broadcastService;
    private CrossServerSyncService syncService;
    private MultiItemPickerGui pickerGui;
    private MailUIRouter uiRouter;
    private PlaceholderApiHook placeholderHook;
    private BukkitTask periodicReminderTask;
    private BukkitTask expiryPurgeTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResourceIfMissing("messages.yml");

        this.configManager = new ConfigManager(getConfig());
        this.messageManager = new MessageManager(loadMessagesYaml());

        if (!initializeDatabase()) {
            getLogger().severe("Database initialization failed! Disabling MMail to prevent data loss.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.repository = new MailRepository(databaseManager);
        this.rateLimiter = new RateLimiter();
        this.vaultHook = new VaultHook();
        this.vaultHook.hook();
        this.floodgateHook = new FloodgateHook();

        ToastBackend toastBackend = selectToastBackend();
        this.notificationService = new NotificationService(this, configManager, messageManager, toastBackend);
        this.mailService = new MailService(this, repository, configManager, rateLimiter, notificationService, vaultHook);
        this.broadcastService = new BroadcastService(this, repository, configManager, notificationService);
        this.syncService = new CrossServerSyncService(this, configManager, repository, mailService, notificationService);
        this.pickerGui = new MultiItemPickerGui(this, configManager, messageManager, mailService);
        this.uiRouter = new MailUIRouter(
                this, configManager, messageManager, repository,
                mailService, broadcastService, notificationService,
                floodgateHook, pickerGui, this::reloadAll
        );

        registerCommands();
        registerListeners();
        registerIntegrations();
        startBackgroundTasks();
        initializeMetrics(toastBackend);

        getLogger().info("MMail enabled! DB=" + databaseManager.getDialect()
                + ", Toast=" + toastBackend.name()
                + ", Floodgate=" + floodgateHook.isAvailable());
    }

    private void initializeMetrics(ToastBackend toastBackend) {
        Metrics metrics = new Metrics(this, 36060);
        metrics.addCustomChart(new SimplePie("database_dialect", () -> databaseManager.getDialect().name()));
        metrics.addCustomChart(new SimplePie("toast_backend", toastBackend::name));
    }

    @Override
    public void onDisable() {
        if (periodicReminderTask != null) {
            periodicReminderTask.cancel();
        }
        if (expiryPurgeTask != null) {
            expiryPurgeTask.cancel();
        }
        if (syncService != null) {
            syncService.stop();
        }
        if (pickerGui != null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                pickerGui.cleanupOnQuit(online);
            }
        }
        if (placeholderHook != null) {
            placeholderHook.unregister();
        }
        Bukkit.getServicesManager().unregisterAll(this);
        if (databaseManager != null) {
            databaseManager.shutdown();
        }
    }

    private boolean initializeDatabase() {
        try {
            if (configManager.getDatabaseType().equals("mysql")) {
                databaseManager = DatabaseManager.forMysql(
                        configManager.getMysqlHost(),
                        configManager.getMysqlPort(),
                        configManager.getMysqlDatabase(),
                        configManager.getMysqlUsername(),
                        configManager.getMysqlPassword(),
                        configManager.isMysqlUseSsl(),
                        configManager.getMysqlPoolSize(),
                        getLogger()
                );
            } else {
                File sqliteFile = new File(getDataFolder(), configManager.getSqliteFileName());
                databaseManager = DatabaseManager.forSqlite(sqliteFile, getLogger());
            }
            databaseManager.initialize();
            return true;
        } catch (SQLException ex) {
            getLogger().severe("SQL error during startup: " + ex.getMessage());
            return false;
        }
    }

    private ToastBackend selectToastBackend() {
        String mode = configManager.getToastMode();
        if ((mode.equals("auto") || mode.equals("packetevents"))
                && Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            return new PacketEventsToastBackend(this);
        }
        if (mode.equals("actionbar")) {
            return new FallbackToastBackend();
        }
        StaticAdvancementToastBackend staticBackend = new StaticAdvancementToastBackend(this);
        staticBackend.registerStaticPool(
                messageManager.raw("toast.player-title", "New Mail (/mail)"),
                messageManager.raw("toast.player-desc", "Open your inbox to read"),
                messageManager.raw("toast.staff-title", "Official Staff Notice (/mail)"),
                messageManager.raw("toast.staff-desc", "Read and acknowledge notice"),
                messageManager.raw("toast.broadcast-title", "Server Compensation (/mail)"),
                messageManager.raw("toast.broadcast-desc", "Check inbox for items or news"),
                messageManager.raw("toast.reminder-title", "Unread Mail Waiting"),
                messageManager.raw("toast.reminder-desc", "Run /mail to open inbox")
        );
        return staticBackend;
    }

    private void registerCommands() {
        var mailExec = new MailCommand(this, configManager, messageManager, mailService, uiRouter);
        registerCommand("mail",
                "Open your mailbox or send mail to other players",
                "/mail [send|sent|read|help]",
                "mmail.use",
                List.of("mmail"),
                mailExec, mailExec);

        var staffExec = new MailStaffCommand(this, messageManager, mailService, uiRouter);
        registerCommand("mailstaff",
                "Staff panel and commands for official notices or sanctions",
                "/mailstaff [gui|send|history]",
                "mmail.staff",
                List.of("ms", "staffmail"),
                staffExec, staffExec);

        var adminExec = new MailAdminCommand(this, messageManager, repository, mailService, broadcastService, uiRouter, this::reloadAll);
        registerCommand("mailadmin",
                "Administrative panel and global compensation broadcasts",
                "/mailadmin [gui|broadcast|send|inspect|audit|importusers|reload]",
                "mmail.admin",
                List.of("ma", "adminmail"),
                adminExec, adminExec);
    }

    private void registerCommand(String name, String description, String usage,
                                 String permission, List<String> aliases,
                                 CommandExecutor executor, TabCompleter completer) {
        Command cmd = new Command(name, description, usage, aliases) {
            @Override
            public boolean execute(CommandSender sender, String commandLabel, String[] args) {
                if (!testPermission(sender)) {
                    return true;
                }
                return executor.onCommand(sender, this, commandLabel, args);
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
                if (!testPermissionSilent(sender)) {
                    return List.of();
                }
                List<String> completions = completer.onTabComplete(sender, this, alias, args);
                return completions != null ? completions : List.of();
            }
        };
        cmd.setPermission(permission);
        Bukkit.getCommandMap().register("mmail", cmd);
    }

    private void registerListeners() {
        var pm = Bukkit.getPluginManager();
        pm.registerEvents(pickerGui, this);
        pm.registerEvents(new PlayerLifecycleListener(
                this, configManager, repository, mailService, notificationService, floodgateHook, pickerGui
        ), this);
    }

    private void registerIntegrations() {
        Bukkit.getServicesManager().register(MMailAPI.class, this, this, ServicePriority.Normal);

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            this.placeholderHook = new PlaceholderApiHook(this, mailService);
            this.placeholderHook.register();
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Skript")) {
            try {
                if (SkriptHook.register(this, this)) {
                    getLogger().info("Skript integration registered.");
                }
            } catch (Throwable ex) {
                getLogger().warning("Failed to hook Skript: " + ex.getMessage());
            }
        }
    }

    private void startBackgroundTasks() {
        syncService.startIfConfigured(databaseManager.getDialect());

        if (configManager.isPeriodicReminderEnabled()) {
            long ticks = configManager.getPeriodicReminderIntervalSeconds() * 20L;
            this.periodicReminderTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    var counts = mailService.getCachedCounts(online.getUniqueId());
                    if (counts.unreadCount() > 0 || counts.unclaimedCount() > 0 || counts.pendingAckCount() > 0) {
                        notificationService.notifyReminder(online, counts.unreadCount(), counts.unclaimedCount(), counts.pendingAckCount());
                    }
                }
            }, ticks, ticks);
        }

        // Purge expired records once every 30 minutes asynchronously
        long purgeTicks = 36_000L;
        this.expiryPurgeTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () ->
                repository.purgeExpiredRecords(System.currentTimeMillis(), configManager.getAuditRetentionDays()), purgeTicks, purgeTicks);
    }

    public void reloadAll() {
        reloadConfig();
        configManager.reload(getConfig());
        messageManager.reload(loadMessagesYaml());
        notificationService.setToastBackend(selectToastBackend());
        syncService.startIfConfigured(databaseManager.getDialect());
    }

    private YamlConfiguration loadMessagesYaml() {
        File file = new File(getDataFolder(), "messages.yml");
        return YamlConfiguration.loadConfiguration(file);
    }

    private void saveResourceIfMissing(String resourcePath) {
        File file = new File(getDataFolder(), resourcePath);
        if (!file.exists()) {
            saveResource(resourcePath, false);
        }
    }

    @Override
    public CompletableFuture<MailSendResult> sendMail(MailSendRequest request) {
        return mailService.sendMail(request, () -> true, ignored -> {});
    }

    @Override
    public CompletableFuture<Long> sendBroadcast(BroadcastRequest request) {
        return broadcastService.sendBroadcast(request);
    }

    @Override
    public CompletableFuture<MailRepository.MailboxCounts> getMailboxCounts(UUID playerUuid) {
        return repository.fetchMailboxCounts(playerUuid);
    }

    @Override
    public MailRepository.MailboxCounts getCachedMailboxCounts(UUID playerUuid) {
        return mailService.getCachedCounts(playerUuid);
    }

    @Override
    public void openInbox(Player player) {
        if (player != null && player.isOnline()) {
            uiRouter.openInbox(player);
        }
    }

    @Override
    public void openCompose(Player player, String prefilledRecipient) {
        if (player != null && player.isOnline()) {
            uiRouter.openCompose(player, prefilledRecipient);
        }
    }
}
