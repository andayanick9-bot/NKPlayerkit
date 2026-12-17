package com.nk.playerkit;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class KitEditor implements Listener {
    private static final int COPY_SLOT = 48;
    private static final int SAVE_SLOT = 49;
    private static final int CLEAR_SLOT = 50;
    private static final int ITEM_SLOTS = 45;
    private final KitManager km;
    private final Set<UUID> saved = new HashSet<>();

    public KitEditor(KitManager km) {
        this.km = km;
    }

    public static class Holder implements InventoryHolder {
        public final String kitId;
        public Inventory inv;

        public Holder(String kitId) {
            this.kitId = kitId;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private ItemStack button(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.displayName(KitManager.comp(name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(KitManager.comp(s));
        m.lore(l);
        it.setItemMeta(m);
        return it;
    }

    public void open(Player p, Kit k) {
        Holder h = new Holder(k.id);
        Inventory inv = Bukkit.createInventory(h, 54, KitManager.comp("&8Editing: " + k.displayName));
        h.inv = inv;
        for (int i = 0; i < k.items.size() && i < ITEM_SLOTS; i++) inv.setItem(i, k.items.get(i).clone());
        ItemStack pane = button(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = ITEM_SLOTS; i < 54; i++) inv.setItem(i, pane);
        inv.setItem(COPY_SLOT, button(Material.CHEST, "&e&lCopy My Inventory",
                "&7Copies everything you are carrying", "&7into this kit (replaces current items).",
                "&7Row 1: armor + offhand, then your", "&7inventory and hotbar layout."));
        inv.setItem(CLEAR_SLOT, button(Material.BARRIER, "&c&lClear All", "&7Removes all items from the editor."));
        inv.setItem(SAVE_SLOT, button(Material.LIME_DYE, "&a&lSave Kit",
                "&7Click to save the items above.", "&7Closing the menu discards changes."));
        p.openInventory(inv);
        p.sendMessage(KitManager.color("&8[&bKits&8] &7Edit the items in the top part, or use &eCopy My Inventory&7, then click &aSave Kit&7."));
        if (k.items.size() > ITEM_SLOTS) p.sendMessage(KitManager.color("&cThis kit has more than 45 items, extra items are not shown."));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        Holder h = (Holder) e.getInventory().getHolder();
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR || e.getClick() == ClickType.DOUBLE_CLICK) {
            e.setCancelled(true);
            return;
        }
        int raw = e.getRawSlot();
        if (raw >= ITEM_SLOTS && raw < 54) {
            e.setCancelled(true);
            if (raw == SAVE_SLOT) save(p, h, e.getInventory());
            else if (raw == COPY_SLOT) copyInventory(p, e.getInventory());
            else if (raw == CLEAR_SLOT) {
                for (int i = 0; i < ITEM_SLOTS; i++) e.getInventory().setItem(i, null);
            }
        }
    }

    private ItemStack copyOf(ItemStack it) {
        return (it == null || it.getType() == Material.AIR) ? null : it.clone();
    }

    private void copyInventory(Player p, Inventory inv) {
        PlayerInventory pi = p.getInventory();
        for (int i = 0; i < ITEM_SLOTS; i++) inv.setItem(i, null);
        ItemStack[] armor = pi.getArmorContents(); // boots, leggings, chestplate, helmet
        inv.setItem(0, copyOf(armor[3]));
        inv.setItem(1, copyOf(armor[2]));
        inv.setItem(2, copyOf(armor[1]));
        inv.setItem(3, copyOf(armor[0]));
        inv.setItem(4, copyOf(pi.getItemInOffHand()));
        for (int i = 9; i <= 35; i++) inv.setItem(i, copyOf(pi.getItem(i)));
        for (int i = 0; i <= 8; i++) inv.setItem(36 + i, copyOf(pi.getItem(i)));
        p.sendMessage(KitManager.color("&8[&bKits&8] &7Copied your inventory. Remove what you don't want, then click &aSave Kit&7."));
    }

    private void save(Player p, Holder h, Inventory inv) {
        Kit k = km.kits.get(h.kitId);
        if (k == null) {
            p.closeInventory();
            return;
        }
        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < ITEM_SLOTS; i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && it.getType() != Material.AIR) list.add(it.clone());
        }
        k.items = list;
        km.save();
        saved.add(p.getUniqueId());
        p.closeInventory();
        p.sendMessage(KitManager.color("&8[&bKits&8] &aSaved kit &f" + k.id + " &a(" + list.size() + " items)."));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        for (int raw : e.getRawSlots()) {
            if (raw >= ITEM_SLOTS && raw < 54) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        if (saved.remove(e.getPlayer().getUniqueId())) return;
        e.getPlayer().sendMessage(KitManager.color("&8[&bKits&8] &eClosed without saving, no changes were made."));
    }
}
