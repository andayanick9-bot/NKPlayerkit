package com.nk.playerkit;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;

public class KitHolder implements InventoryHolder {
    public final boolean preview;
    public final Map<Integer, Kit> slots = new HashMap<>();
    private Inventory inv;

    public KitHolder(boolean preview) {
        this.preview = preview;
    }

    public Inventory create(int size, Component title) {
        inv = Bukkit.createInventory(this, size, title);
        return inv;
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }
}
