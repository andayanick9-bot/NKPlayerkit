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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class KitEditor implements Listener {
    private static final int SAVE_SLOT = 49;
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
        inv.setItem(SAVE_SLOT, button(Material.LIME_DYE, "&a&lSave Kit",
                "&7Click to save the items above.", "&7Closing the menu discards changes."));
        p.openInventory(inv);
        p.sendMessage(KitManager.color("&8[&bKits&8] &7Put or take items in the top part, then click &aSave Kit&7. Armor is auto-equipped when claimed."));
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
        }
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
