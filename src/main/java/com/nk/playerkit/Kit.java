package com.nk.playerkit;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class Kit {
    public String id;
    public String displayName;
    public Material icon = Material.WHITE_SHULKER_BOX;
    public long cooldown;
    public boolean oneTime;
    public String permission;
    public int slot;
    public List<ItemStack> items = new ArrayList<>();

    public Kit(String id) {
        this.id = id.toLowerCase();
        this.displayName = "&f&l" + id.substring(0, 1).toUpperCase() + id.substring(1);
        this.permission = "nkplayerkit.kit." + this.id;
    }
}
