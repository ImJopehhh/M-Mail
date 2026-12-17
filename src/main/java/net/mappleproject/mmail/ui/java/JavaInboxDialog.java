package net.mappleproject.mmail.ui.java;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.security.TextSanitizer;
import net.mappleproject.mmail.ui.MailUIRouter;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public class JavaInboxDialog {

    private static final int DIALOG_BODY_WIDTH = 420;
    private static final int ITEM_DESC_WIDTH = 240;
    private static final int COL_BUTTON_WIDTH = 118;
    private static final int FULL_ROW_WIDTH = 360;
    private static final ClickCallback.Options CLICK_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private final Plugin plugin;
    private final ConfigManager config;

    public JavaInboxDialog(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, MailUIRouter router,
                     MailRepository.MailboxCounts counts,
                     List<MailMessage> pageItems,
                     MailFilter activeFilter,
                     String searchQuery,
                     int page,
                     boolean hasNextPage) {
        String safeSearch = searchQuery != null ? searchQuery : "";

        StringBuilder bodyText = new StringBuilder();
        bodyText.append("<color:#ffa502><b>» PLAYER INBOX «</b></color><newline>");
        bodyText.append("<color:#ffa502>»</color> <gray>Unread:</gray> <white><b>").append(counts.unreadCount()).append("</b></white>");
        bodyText.append(" <dark_gray>|</dark_gray> <gray>Pending Items:</gray> <gold><b>").append(counts.unclaimedCount()).append("</b></gold><newline>");
        bodyText.append("<color:#ffa502>»</color> <gray>Page:</gray> <white>").append(page + 1).append("</white>");
        bodyText.append(" <dark_gray>|</dark_gray> <gray>Filter:</gray> <yellow>").append(filterLabel(activeFilter)).append("</yellow>");
        if (!safeSearch.isBlank()) {
            bodyText.append(" <dark_gray>|</dark_gray> <gray>Search:</gray> <white>").append(TextSanitizer.escapeMiniMessage(safeSearch)).append("</white>");
        }
        if (counts.pendingAckCount() > 0) {
            bodyText.append("<newline><red><b>! You have ").append(counts.pendingAckCount()).append(" official staff notice(s) awaiting acknowledgement.</b></red>");
        }

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(JavaDialogFactory.MM.deserialize(bodyText.toString()), DIALOG_BODY_WIDTH));
        bodies.add(buildFilterBarBody(player, router, activeFilter, safeSearch));

        if (pageItems.isEmpty()) {
            bodies.add(DialogBody.plainMessage(
                    JavaDialogFactory.MM.deserialize("<dark_gray>No mail matches this page.</dark_gray>"),
                    DIALOG_BODY_WIDTH
            ));
        } else {
            for (MailMessage msg : pageItems) {
                bodies.add(buildMailRowBody(player, router, msg, activeFilter, safeSearch, page));
            }
        }

        List<DialogInput> inputs = List.of(
                DialogInput.text("search", FULL_ROW_WIDTH, JavaDialogFactory.MM.deserialize("<gray>Search Sender / Subject</gray>"),
                        true, safeSearch, 32, null)
        );

        List<ActionButton> actions = new ArrayList<>();

        // Row 1: « Previous | Apply Search | Next »
        if (page > 0) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>« Previous</b></gold>",
                    "<gray>Go back to page " + page + "</gray>",
                    COL_BUTTON_WIDTH, plugin, player,
                    (p, view) -> router.openInbox(p, activeFilter, safeSearch, page - 1)
            ));
        } else {
            actions.add(JavaDialogFactory.button(
                    "<dark_gray>« Previous</dark_gray>",
                    "<gray>You are on the first page.</gray>",
                    COL_BUTTON_WIDTH, plugin, player,
                    (p, view) -> {}
            ));
        }

        actions.add(JavaDialogFactory.button(
                "<yellow><b>Apply Search</b></yellow>",
                "<gray>Filter mail list using your search query</gray>",
                COL_BUTTON_WIDTH, plugin, player, (p, view) -> {
                    String q = view.getText("search");
                    router.openInbox(p, activeFilter, q != null ? q : "", 0);
                }
        ));

        if (hasNextPage) {
            actions.add(JavaDialogFactory.button(
                    "<gold><b>Next »</b></gold>",
                    "<gray>Continue to page " + (page + 2) + "</gray>",
                    COL_BUTTON_WIDTH, plugin, player,
                    (p, view) -> router.openInbox(p, activeFilter, safeSearch, page + 1)
            ));
        } else {
            actions.add(JavaDialogFactory.button(
                    "<dark_gray>Next »</dark_gray>",
                    "<gray>No more pages available.</gray>",
                    COL_BUTTON_WIDTH, plugin, player,
                    (p, view) -> {}
            ));
        }

        // Row 2: Compose New Mail | Sent Box | Mark All as Read
        if (player.hasPermission("mmail.send")) {
            actions.add(JavaDialogFactory.button(
                    "<gradient:#2ed573:#1e90ff><b>Compose New Mail</b></gradient>",
                    "<gray>Send a message or item to another player</gray>",
                    COL_BUTTON_WIDTH, plugin, player, (p, view) -> router.openCompose(p, null)
            ));
        }

        actions.add(JavaDialogFactory.button(
                "<aqua><b>Sent Box</b></aqua>",
                "<gray>Track read and claim status of mail you have sent</gray>",
                COL_BUTTON_WIDTH, plugin, player, (p, view) -> router.openSentBox(p, 0)
        ));

        if (counts.unreadCount() > 0) {
            actions.add(JavaDialogFactory.button(
                    "<green><b>Mark All as Read</b></green>",
                    "<gray>Marks regular mail as read (staff notices requiring confirmation stay pending)</gray>",
                    COL_BUTTON_WIDTH, plugin, player,
                    (p, view) -> router.markAllReadAndRefresh(p, activeFilter, safeSearch, page)
            ));
        } else {
            actions.add(JavaDialogFactory.button(
                    "<dark_gray>Mark All as Read</dark_gray>",
                    "<gray>All mail has already been read.</gray>",
                    COL_BUTTON_WIDTH, plugin, player,
                    (p, view) -> {}
            ));
        }

        // Row 3: ? Help & Rules
        actions.add(JavaDialogFactory.button(
                "<gray><b>? Help & Rules</b></gray>",
                "<gray>View instructions, item limits, and MMail policies</gray>",
                COL_BUTTON_WIDTH, plugin, player, (p, view) -> router.openHelp(p)
        ));

        ActionButton exit = JavaDialogFactory.closeButton("<red><b>✕ Close Inbox</b></red>", FULL_ROW_WIDTH, plugin, player, null);

        DialogBase base = JavaDialogFactory.base(
                JavaDialogFactory.title("MMAIL", "Inbox"),
                "MMail Inbox",
                true,
                DialogBase.DialogAfterAction.NONE,
                bodies,
                inputs
        );
        JavaDialogFactory.show(player, base, DialogType.multiAction(actions, exit, 3));
    }

    private DialogBody buildFilterBarBody(Player player, MailUIRouter router, MailFilter activeFilter, String searchQuery) {
        Component bar = Component.empty();
        MailFilter[] filters = MailFilter.values();
        for (int i = 0; i < filters.length; i++) {
            MailFilter filter = filters[i];
            if (i > 0) {
                bar = bar.append(JavaDialogFactory.MM.deserialize("<white> | </white>"));
            }
            String label = filterLabel(filter);
            boolean active = filter == activeFilter;
            String formatted = active
                    ? "<color:#ffa502><u>" + label + "</u></color>"
                    : "<yellow>" + label + "</yellow>";

            Component entry = JavaDialogFactory.MM.deserialize(formatted)
                    .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize(
                            active
                                    ? "<color:#ffa502>Currently viewing: " + label + "</color>"
                                    : "<gray>Click to filter by <yellow>" + label + "</yellow></gray>"
                    )))
                    .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                        if (player.isOnline()) {
                            router.openInbox(player, filter, searchQuery, 0);
                        }
                    }), CLICK_OPTIONS));
            bar = bar.append(entry);
        }
        return DialogBody.plainMessage(bar, DIALOG_BODY_WIDTH);
    }

    private DialogBody buildMailRowBody(Player player, MailUIRouter router, MailMessage msg,
                                        MailFilter activeFilter, String searchQuery, int page) {
        String badge = MailUiHelper.statusBadgeJava(msg);
        String subjectSafe = TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.subject(), 20));
        String senderSafe = TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.senderName(), 14));
        String bodySafe = TextSanitizer.escapeMiniMessage(MailUiHelper.previewSnippet(msg.body(), 36));
        String threadTag = msg.threadCount() > 1 ? " <aqua>(" + msg.threadCount() + ")</aqua>" : "";

        StringBuilder tip = new StringBuilder();
        tip.append("<color:#ffa502>»</color> <gray>Category:</gray> <white>").append(msg.category().label()).append("</white><newline>");
        tip.append("<color:#ffa502>»</color> <gray>From:</gray> <yellow>").append(senderSafe).append("</yellow><newline>");
        if (msg.threadCount() > 1) {
            tip.append("<color:#ffa502>»</color> <gray>Conversation:</gray> <aqua>").append(msg.threadCount()).append(" message(s)</aqua><newline>");
        }
        tip.append("<color:#ffa502>»</color> <gray>Sent:</gray> <white>").append(MailUiHelper.formatTime(msg.createdAt())).append("</white><newline>");
        if (!msg.attachments().isEmpty()) {
            tip.append("<color:#ffa502>»</color> <gray>Attachments:</gray> <gold>").append(msg.unclaimedCount()).append(" unclaimed item(s)</gold><newline>");
        }
        tip.append("<gray>").append(bodySafe).append("</gray><newline><green>Click to open mail</green>");

        Component textComp = JavaDialogFactory.MM.deserialize(
                        badge + " <white>" + subjectSafe + "</white>" + threadTag + " <dark_gray>• " + senderSafe + "</dark_gray>"
                )
                .hoverEvent(HoverEvent.showText(JavaDialogFactory.MM.deserialize(tip.toString())))
                .clickEvent(ClickEvent.callback(audience -> runMain(() -> {
                    if (player.isOnline()) {
                        router.openRead(player, msg.id(), msg.broadcast(), activeFilter, searchQuery, page);
                    }
                }), CLICK_OPTIONS));

        PlainMessageDialogBody desc = DialogBody.plainMessage(textComp, ITEM_DESC_WIDTH);

        return DialogBody.item(createMailIcon(msg, subjectSafe, senderSafe))
                .description(desc)
                .showDecorations(false)
                .showTooltip(true)
                .width(16)
                .height(16)
                .build();
    }

    private void runMain(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    private static String filterLabel(MailFilter filter) {
        return switch (filter) {
            case ALL -> "All";
            case UNREAD -> "Unread";
            case HAS_ITEM -> "With items";
            case STAFF -> "Staff Mail";
            case BROADCAST -> "Announcement";
        };
    }

    private static ItemStack createMailIcon(MailMessage msg, String subjectSafe, String senderSafe) {
        Material mat = switch (msg.category()) {
            case STAFF_NOTICE, PUNISHMENT -> Material.SHIELD;
            case ADMIN_BROADCAST, ADMIN_COMPENSATION -> Material.CHEST;
            case PLAYER -> msg.read() ? Material.PAPER : Material.WRITABLE_BOOK;
        };
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(JavaDialogFactory.MM.deserialize("<gold>" + subjectSafe + "</gold>"));
            meta.lore(List.of(
                    JavaDialogFactory.MM.deserialize("<gray>From: <yellow>" + senderSafe + "</yellow></gray>"),
                    JavaDialogFactory.MM.deserialize("<gray>Status: " + MailUiHelper.statusBadgeJava(msg) + "</gray>")
            ));
            icon.setItemMeta(meta);
        }
        return icon;
    }
}
