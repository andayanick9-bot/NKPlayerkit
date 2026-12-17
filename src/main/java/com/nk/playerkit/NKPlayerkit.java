package com.nk.playerkit;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.stream.Collectors;

public class NKPlayerkit extends JavaPlugin implements Listener, TabExecutor {
    private KitManager km;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        km = new KitManager(this);
        km.load();
        getCommand("kit").setExecutor(this);
        getCommand("kit").setTabCompleter(this);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() { if (km != null) km.save(); }

    private String msg(String key) {
        return KitManager.color(getConfig().getString("messages.prefix", "") + getConfig().getString("messages." + key, key));
    }

    // ================= GUI =================
    private void openMain(Player p) {
        int rows = Math.max(3, Math.min(6, getConfig().getInt("gui.rows", 4)));
        KitHolder h = new KitHolder(false);
        Inventory inv = h.create(rows * 9, KitManager.comp(getConfig().getString("gui.title", "&8&lKits")));
        if (getConfig().getBoolean("gui.filler", true)) {
            ItemStack f = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
            ItemMeta fm = f.getItemMeta();
            fm.displayName(net.kyori.adventure.text.Component.text(" "));
            f.setItemMeta(fm);
            for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, f);
        }
        for (Kit k : km.kits.values()) {
            if (k.slot < 0 || k.slot >= inv.getSize()) continue;
            ItemStack it = new ItemStack(k.icon);
            ItemMeta m = it.getItemMeta();
            m.displayName(KitManager.comp(k.displayName));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            boolean has = p.hasPermission(k.permission);
            long rem = km.remaining(p.getUniqueId(), k);
            lore.add(KitManager.comp("&7Items: &f" + k.items.size()));
            lore.add(KitManager.comp("&7Cooldown: &f" + (k.oneTime ? "One-time only" : k.cooldown == 0 ? "None" : KitManager.formatTime(k.cooldown * 1000))));
            lore.add(net.kyori.adventure.text.Component.empty());
            if (!has) lore.add(KitManager.comp("&c✖ Locked (rank required)"));
            else if (rem == -1) lore.add(KitManager.comp("&c✖ Already claimed"));
            else if (rem > 0) lore.add(KitManager.comp("&e⌛ Cooldown: &f" + KitManager.formatTime(rem)));
            else lore.add(KitManager.comp("&a✔ Ready to claim"));
            lore.add(net.kyori.adventure.text.Component.empty());
            lore.add(KitManager.comp("&eLeft-click &7- Claim"));
            lore.add(KitManager.comp("&eRight-click &7- Preview"));
            m.lore(lore);
            it.setItemMeta(m);
            inv.setItem(k.slot, it);
            h.slots.put(k.slot, k);
        }
        p.openInventory(inv);
    }

    private void openPreview(Player p, Kit k) {
        KitHolder h = new KitHolder(true);
        int size = Math.min(54, ((k.items.size() + 8) / 9 + 1) * 9);
        Inventory inv = h.create(Math.max(18, size), KitManager.comp(k.displayName + " &8Preview"));
        for (int i = 0; i < k.items.size() && i < inv.getSize() - 9; i++) inv.setItem(i, k.items.get(i).clone());
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        bm.displayName(KitManager.comp("&cBack"));
        back.setItemMeta(bm);
        inv.setItem(inv.getSize() - 5, back);
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof KitHolder)) return;
        e.setCancelled(true);
        KitHolder h = (KitHolder) e.getInventory().getHolder();
        if (!(e.getWhoClicked() instanceof Player) || e.getClickedInventory() != e.getInventory()) return;
        Player p = (Player) e.getWhoClicked();
        if (h.preview) {
            if (e.getSlot() == e.getInventory().getSize() - 5) openMain(p);
            return;
        }
        Kit k = h.slots.get(e.getSlot());
        if (k == null) return;
        if (e.getClick().isRightClick()) openPreview(p, k);
        else if (claim(p, k)) Bukkit.getScheduler().runTask(this, () -> openMain(p));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof KitHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!getConfig().getBoolean("auto-give-free-kit-on-first-join", false)) return;
        if (e.getPlayer().hasPlayedBefore()) return;
        Kit k = km.kits.get("free");
        if (k != null) Bukkit.getScheduler().runTaskLater(this, () -> claim(e.getPlayer(), k), 20L);
    }

    // ================= CLAIM =================
    private boolean claim(Player p, Kit k) {
        if (!p.hasPermission(k.permission)) { p.sendMessage(msg("no-permission")); return false; }
        long rem = km.remaining(p.getUniqueId(), k);
        if (rem == -1) { p.sendMessage(msg("already-claimed")); return false; }
        if (rem > 0) { p.sendMessage(msg("on-cooldown").replace("%time%", KitManager.formatTime(rem))); return false; }
        giveKit(p, k);
        if (!p.hasPermission("nkplayerkit.bypass")) km.markClaimed(p.getUniqueId(), k);
        p.sendMessage(msg("claimed").replace("%kit%", KitManager.color(k.displayName)));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        return true;
    }

    private void giveKit(Player p, Kit k) {
        PlayerInventory pi = p.getInventory();
        boolean dropped = false;
        for (ItemStack orig : k.items) {
            ItemStack it = orig.clone();
            String n = it.getType().name();
            if (n.endsWith("_HELMET") && pi.getHelmet() == null) { pi.setHelmet(it); continue; }
            if (n.endsWith("_CHESTPLATE") && pi.getChestplate() == null) { pi.setChestplate(it); continue; }
            if (n.endsWith("_LEGGINGS") && pi.getLeggings() == null) { pi.setLeggings(it); continue; }
            if (n.endsWith("_BOOTS") && pi.getBoots() == null) { pi.setBoots(it); continue; }
            for (ItemStack left : pi.addItem(it).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
                dropped = true;
            }
        }
        if (dropped) p.sendMessage(msg("inventory-full"));
    }

    // ================= COMMANDS =================
    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length == 0) {
            if (!(s instanceof Player)) { s.sendMessage("Players only."); return true; }
            if (!s.hasPermission("nkplayerkit.use")) { s.sendMessage(msg("no-permission")); return true; }
            openMain((Player) s);
            return true;
        }
        String sub = a[0].toLowerCase();
        boolean admin = s.hasPermission("nkplayerkit.admin");

        // /kit <id> = direct claim
        if (km.kits.containsKey(sub) && !(admin && a.length > 1)) {
            if (!(s instanceof Player)) return true;
            claim((Player) s, km.kits.get(sub));
            return true;
        }
        if (!admin) { s.sendMessage(msg("no-kit")); return true; }

        switch (sub) {
            case "help": help(s); break;
            case "list":
                s.sendMessage(KitManager.color("&bKits: &f" + String.join(", ", km.kits.keySet())));
                break;
            case "reload":
                reloadConfig(); km.load();
                s.sendMessage(KitManager.color("&aReloaded."));
                break;
            case "create":
            case "update": {
                if (!(s instanceof Player) || a.length < 2) { s.sendMessage("/kit " + sub + " <id>  (uses your current inventory)"); break; }
                Player p = (Player) s;
                String id = a[1].toLowerCase();
                Kit k = km.kits.get(id);
                if (sub.equals("create") && k != null) { s.sendMessage(KitManager.color("&cThat kit already exists. Use /kit update " + id)); break; }
                if (sub.equals("update") && k == null) { s.sendMessage(msg("no-kit")); break; }
                if (k == null) { k = new Kit(id); k.slot = nextSlot(); km.kits.put(id, k); }
                k.items = captureInventory(p);
                km.save();
                s.sendMessage(KitManager.color("&aSaved kit &f" + id + " &a(" + k.items.size() + " items). More settings: /kit help"));
                break;
            }
            case "delete":
                if (a.length < 2 || km.kits.remove(a[1].toLowerCase()) == null) { s.sendMessage(msg("no-kit")); break; }
                km.save();
                s.sendMessage(KitManager.color("&aDeleted."));
                break;
            case "setna
