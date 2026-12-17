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
    private KitEditor editor;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        km = new KitManager(this);
        km.load();
        editor = new KitEditor(km);
        Bukkit.getPluginManager().registerEvents(editor, this);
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
            if (n.endsWith("_HELMET")) { ItemStack old = pi.getHelmet(); pi.setHelmet(it); if (old != null) dropped |= give(p, old); continue; }
            if (n.endsWith("_CHESTPLATE")) { ItemStack old = pi.getChestplate(); pi.setChestplate(it); if (old != null) dropped |= give(p, old); continue; }
            if (n.endsWith("_LEGGINGS")) { ItemStack old = pi.getLeggings(); pi.setLeggings(it); if (old != null) dropped |= give(p, old); continue; }
            if (n.endsWith("_BOOTS")) { ItemStack old = pi.getBoots(); pi.setBoots(it); if (old != null) dropped |= give(p, old); continue; }
            dropped |= give(p, it);
        }
        if (dropped) p.sendMessage(msg("inventory-full"));
    }

    private boolean give(Player p, ItemStack it) {
        boolean dropped = false;
        for (ItemStack left : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
            dropped = true;
        }
        return dropped;
            }    // ================= COMMANDS =================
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
            case "edit": {
                if (!(s instanceof Player) || a.length < 2) { s.sendMessage("/kit edit <id>"); break; }
                Kit k = km.kits.get(a[1].toLowerCase());
                if (k == null) { s.sendMessage(msg("no-kit")); break; }
                editor.open((Player) s, k);
                break;
            }
            case "delete":
                if (a.length < 2 || km.kits.remove(a[1].toLowerCase()) == null) { s.sendMessage(msg("no-kit")); break; }
                km.save();
                s.sendMessage(KitManager.color("&aDeleted."));
                break;
            case "setname": case "seticon": case "setcooldown": case "setonetime":
            case "setperm": case "setslot": {
                if (a.length < 3) { help(s); break; }
                Kit k = km.kits.get(a[1].toLowerCase());
                if (k == null) { s.sendMessage(msg("no-kit")); break; }
                try {
                    switch (sub) {
                        case "setname": k.displayName = String.join(" ", Arrays.copyOfRange(a, 2, a.length)); break;
                        case "seticon": {
                            String col = a[2].toUpperCase();
                            Material m = Material.matchMaterial(col.endsWith("SHULKER_BOX") ? col : col + "_SHULKER_BOX");
                            if (m == null) { s.sendMessage(KitManager.color("&cInvalid color (e.g. RED, BLUE, LIME, ORANGE, PURPLE, CYAN...)")); return true; }
                            k.icon = m; break;
                        }
                        case "setcooldown": k.cooldown = KitManager.parseTime(a[2]); break;
                        case "setonetime": k.oneTime = Boolean.parseBoolean(a[2]); break;
                        case "setperm": k.permission = a[2]; break;
                        case "setslot": k.slot = Integer.parseInt(a[2]); break;
                    }
                } catch (Exception ex) { s.sendMessage(KitManager.color("&cInvalid value.")); break; }
                km.save();
                s.sendMessage(KitManager.color("&aUpdated " + k.id));
                break;
            }
            case "give": {
                if (a.length < 3) { help(s); break; }
                Player t = Bukkit.getPlayerExact(a[1]);
                Kit k = km.kits.get(a[2].toLowerCase());
                if (t == null || k == null) { s.sendMessage(KitManager.color("&cPlayer or kit not found.")); break; }
                giveKit(t, k);
                s.sendMessage(KitManager.color("&aGave kit to " + t.getName()));
                break;
            }
            case "reset": {
                if (a.length < 3) { help(s); break; }
                @SuppressWarnings("deprecation")
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayer(a[1]);
                km.reset(op.getUniqueId(), a[2].toLowerCase());
                s.sendMessage(KitManager.color("&aCooldown reset."));
                break;
            }
            default: s.sendMessage(msg("no-kit"));
        }
        return true;
    }

    private int nextSlot() {
        int rows = Math.max(3, Math.min(6, getConfig().getInt("gui.rows", 4)));
        Set<Integer> used = km.kits.values().stream().map(k -> k.slot).collect(Collectors.toSet());
        for (int i = 10; i < rows * 9 - 9; i++) {
            if (i % 9 == 0 || i % 9 == 8) continue;
            if (!used.contains(i)) return i;
        }
        return 0;
    }

    private List<ItemStack> captureInventory(Player p) {
        List<ItemStack> list = new ArrayList<>();
        PlayerInventory pi = p.getInventory();
        for (ItemStack i : pi.getArmorContents()) if (i != null && i.getType() != Material.AIR) list.add(i.clone());
        for (ItemStack i : pi.getStorageContents()) if (i != null && i.getType() != Material.AIR) list.add(i.clone());
        ItemStack off = pi.getItemInOffHand();
        if (off.getType() != Material.AIR) list.add(off.clone());
        return list;
    }

    private void help(CommandSender s) {
        for (String line : new String[]{
                "&b&lNKPlayerkit &7- Admin commands",
                "&f/kit create <id> &7- create a kit from your inventory",
                "&f/kit update <id> &7- replace the kit contents with your inventory",
                "&f/kit edit <id> &7- open an editor to add or remove items",
                "&f/kit setname <id> <name> &7- e.g. &#FFB347&lDawn (supports &l bold and &#hex)",
                "&f/kit seticon <id> <color> &7- shulker color (RED, LIME...)",
                "&f/kit setcooldown <id> <1d2h30m | 0>",
                "&f/kit setonetime <id> <true|false>",
                "&f/kit setperm <id> <permission>",
                "&f/kit setslot <id> <slot>",
                "&f/kit delete <id>  &7| &f/kit list &7| &f/kit reload",
                "&f/kit give <player> <id>  &7| &f/kit reset <player> <id>"}) s.sendMessage(KitManager.color(line));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        boolean admin = s.hasPermission("nkplayerkit.admin");
        if (a.length == 1) {
            out.addAll(km.kits.keySet());
            if (admin) out.addAll(Arrays.asList("create", "update", "edit", "delete", "list", "reload", "setname", "seticon", "setcooldown", "setonetime", "setperm", "setslot", "give", "reset", "help"));
        } else if (a.length == 2 && admin) {
            if (a[0].equalsIgnoreCase("give") || a[0].equalsIgnoreCase("reset")) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
            else out.addAll(km.kits.keySet());
        } else if (a.length == 3 && admin) {
            if (a[0].equalsIgnoreCase("give") || a[0].equalsIgnoreCase("reset")) out.addAll(km.kits.keySet());
            if (a[0].equalsIgnoreCase("seticon")) out.addAll(Arrays.asList("RED", "BLUE", "LIME", "ORANGE", "PURPLE", "CYAN", "PINK", "YELLOW", "WHITE", "BLACK", "LIGHT_BLUE", "GREEN", "MAGENTA", "GRAY", "LIGHT_GRAY", "BROWN"));
            if (a[0].equalsIgnoreCase("setonetime")) out.addAll(Arrays.asList("true", "false"));
        }
        String last = a[a.length - 1].toLowerCase();
        return out.stream().filter(x -> x.toLowerCase().startsWith(last)).collect(Collectors.toList());
    }
}
