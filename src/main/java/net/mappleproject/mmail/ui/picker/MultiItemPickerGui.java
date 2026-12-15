package net.mappleproject.mmail.ui.picker;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.DraftSession;
import net.mappleproject.mmail.security.ItemValidator;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.ui.MailUiHelper;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class MultiItemPickerGui implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private static final class PickerHolder implements InventoryHolder {
        private final DraftSession session;
        private final int maxSlots;
        private final int invSize;
        private final int saveSlot;
        private final int cancelSlot;
        private final boolean bypassLimits;
        private final boolean bypassBlacklist;
        private final Consumer<DraftSession> onComplete;
        private final Consumer<DraftSession> onCancel;
        private Inventory inventory;
        private boolean resolved;

        private PickerHolder(DraftSession session, int maxSlots, int invSize,
                             int saveSlot, int cancelSlot,
                             boolean bypassLimits, boolean bypassBlacklist,
                             Consumer<DraftSession> onComplete, Consumer<DraftSession> onCancel) {
            this.session = session;
            this.maxSlots = maxSlots;
            this.invSize = invSize;
            this.saveSlot = saveSlot;
            this.cancelSlot = cancelSlot;
            this.bypassLimits = bypassLimits;
            this.bypassBlacklist = bypassBlacklist;
            this.onComplete = onComplete;
            this.onCancel = onCancel;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageManager messages;
    private final MailService mailService;
    private final Map<UUID, DraftSession> activeSessions = new ConcurrentHashMap<>();

    public MultiItemPickerGui(Plugin plugin, ConfigManager config, MessageManager messages, MailService mailService) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.mailService = mailService;
    }

    public void open(Player player, DraftSession session, int maxSlots,
                     boolean bypassLimits, boolean bypassBlacklist,
                     Consumer<DraftSession> onComplete, Consumer<DraftSession> onCancel) {
        int clampedSlots = Math.max(1, Math.min(27, maxSlots));
        int invSize = clampedSlots <= 9 ? 27 : ((clampedSlots + 8) / 9 + 1) * 9;
        int saveSlot = invSize - 7;
        int infoSlot = invSize - 5;
        int cancelSlot = invSize - 3;

        PickerHolder holder = new PickerHolder(session, clampedSlots, invSize, saveSlot, cancelSlot,
                bypassLimits, bypassBlacklist, onComplete, onCancel);

        Component title = MM.deserialize("<gradient:#f5af19:#e17055><b>MMAIL</b></gradient> <dark_gray>•</dark_gray> <gray>Select Attachments (" + clampedSlots + " Slot(s))</gray>");
        Inventory inv = Bukkit.createInventory(holder, invSize, title);
        holder.inventory = inv;

        ItemStack blocker = createButton(Material.GRAY_STAINED_GLASS_PANE, "<dark_gray>Locked Slot</dark_gray>", List.of());
        for (int i = clampedSlots; i < invSize; i++) {
            inv.setItem(i, blocker);
        }

        inv.setItem(saveSlot, createButton(
                Material.LIME_CONCRETE,
                "<green><b>✔ Save Attachments & Continue</b></green>",
                List.of("<gray>Items remain safely in your inventory until final confirmation.</gray>")
        ));
        inv.setItem(infoSlot, createButton(
                Material.PAPER,
                "<gold><b>» Attachment Limits</b></gold>",
                List.of(
                        "<color:#ffa502>»</color> <gray>Max Slots:</gray> <white>" + clampedSlots + "</white>",
                        "<color:#ffa502>»</color> <gray>Max Item Size:</gray> <white>" + config.getItemRules().maxItemBytes() + " B</white>"
                )
        ));
        inv.setItem(cancelSlot, createButton(
                Material.RED_CONCRETE,
                "<red><b>✕ Cancel & Return</b></red>",
                List.of("<gray>Cancel item attachment selection.</gray>")
        ));

        preloadExistingSelection(player, session, inv, clampedSlots);

        session.setPickerOpen(true);
        session.setTransitionInProgress(false);
        activeSessions.put(player.getUniqueId(), session);
        player.openInventory(inv);
    }

    private void preloadExistingSelection(Player player, DraftSession session, Inventory pickerInv, int maxSlots) {
        if (session.getItems().isEmpty()) {
            return;
        }
        ItemStack[] storage = player.getInventory().getStorageContents();
        int slotIdx = 0;
        for (ItemStack target : session.getItems()) {
            if (slotIdx >= maxSlots) {
                break;
            }
            if (target == null || target.getType().isAir()) {
                continue;
            }
            int remaining = target.getAmount();
            for (int i = 0; i < storage.length && remaining > 0; i++) {
                ItemStack invItem = storage[i];
                if (invItem != null && !invItem.getType().isAir() && invItem.isSimilar(target)) {
                    int take = Math.min(remaining, invItem.getAmount());
                    remaining -= take;
                    if (invItem.getAmount() == take) {
                        storage[i] = null;
                    } else {
                        invItem.setAmount(invItem.getAmount() - take);
                    }
                }
            }
            int collected = target.getAmount() - remaining;
            if (collected > 0) {
                ItemStack moved = target.clone();
                moved.setAmount(collected);
                pickerInv.setItem(slotIdx++, moved);
            }
        }
        player.getInventory().setStorageContents(storage);
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PickerHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        int rawSlot = event.getRawSlot();
        if (rawSlot >= 0 && rawSlot < holder.invSize) {
            if (rawSlot >= holder.maxSlots) {
                event.setCancelled(true);
                if (rawSlot == holder.saveSlot) {
                    handleSave(player, holder);
                } else if (rawSlot == holder.cancelSlot) {
                    handleCancel(player, holder);
                }
            }
            return;
        }

        // Prevent Shift-Click from stacking items onto UI glass panes in slots >= maxSlots
        if (event.isShiftClick()) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) {
                return;
            }
            for (int i = 0; i < holder.maxSlots; i++) {
                ItemStack slotItem = holder.inventory.getItem(i);
                if (slotItem == null || slotItem.getType().isAir()) {
                    holder.inventory.setItem(i, clicked.clone());
                    event.setCurrentItem(null);
                    player.updateInventory();
                    break;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof PickerHolder holder)) {
            return;
        }
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= holder.maxSlots && rawSlot < holder.invSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof PickerHolder holder)) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        activeSessions.remove(player.getUniqueId());
        holder.session.setPickerOpen(false);
        returnAllPickerItems(player, holder);
        if (!holder.resolved && !holder.session.isTransitionInProgress()) {
            Bukkit.getScheduler().runTask(plugin, () -> holder.onCancel.accept(holder.session));
        }
    }

    public void cleanupOnQuit(Player player) {
        if (player == null) {
            return;
        }
        activeSessions.remove(player.getUniqueId());
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof PickerHolder holder) {
            holder.resolved = true;
            returnAllPickerItems(player, holder);
        }
    }

    private void handleSave(Player player, PickerHolder holder) {
        List<ItemStack> selected = new ArrayList<>();
        for (int i = 0; i < holder.maxSlots; i++) {
            ItemStack item = holder.inventory.getItem(i);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            ItemValidator.Result check = ItemValidator.validateItem(item, holder.bypassLimits, holder.bypassBlacklist, config.getItemRules());
            if (!check.valid()) {
                messages.send(player, "item-rejected", Map.of("reason", check.reason()));
                return;
            }
            selected.add(item.clone());
        }

        holder.resolved = true;
        holder.session.setTransitionInProgress(true);
        holder.session.getItems().clear();
        holder.session.getItems().addAll(selected);

        // Return physical items safely to player's inventory; final confirm withdraws exact matching items
        returnAllPickerItems(player, holder);
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> holder.onComplete.accept(holder.session));
    }

    private void handleCancel(Player player, PickerHolder holder) {
        holder.resolved = true;
        holder.session.setTransitionInProgress(true);
        returnAllPickerItems(player, holder);
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> holder.onCancel.accept(holder.session));
    }

    private void returnAllPickerItems(Player player, PickerHolder holder) {
        List<ItemStack> toReturn = new ArrayList<>();
        for (int i = 0; i < holder.maxSlots; i++) {
            ItemStack item = holder.inventory.getItem(i);
            if (item != null && !item.getType().isAir()) {
                toReturn.add(item.clone());
                holder.inventory.setItem(i, null);
            }
        }
        if (!toReturn.isEmpty()) {
            MailUiHelper.refundItemsToPlayer(player, toReturn, mailService);
        }
    }

    private static ItemStack createButton(Material material, String nameMini, List<String> loreMini) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(MM.deserialize(nameMini));
            if (!loreMini.isEmpty()) {
                meta.lore(loreMini.stream().map(MM::deserialize).toList());
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
