package com.nk.playerkit;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class KitManager {
    private final NKPlayerkit plugin;
    private final File kitsFile, dataFile;
    private YamlConfiguration kitsCfg, dataCfg;
    public final Map<String, Kit> kits = new LinkedHashMap<>();

    public KitManager(NKPlayerkit plugin) {
        this.plugin = plugin;
        kitsFile = new File(plugin.getDataFolder(), "kits.yml");
        dataFile = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        plugin.getDataFolder().mkdirs();
        kits.clear();
        boolean fresh = !kitsFile.exists();
        kitsCfg = YamlConfiguration.loadConfiguration(kitsFile);
        dataCfg = YamlConfiguration.loadConfiguration(dataFile);
        if (fresh) {
            createDefaults();
            save();
            return;
        }
        ConfigurationSection sec = kitsCfg.getConfigurationSection("kits");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            Kit k = new Kit(id);
            k.displayName = s.getString("name", k.displayName);
            Material m = Material.matchMaterial(s.getString("icon", "WHITE_SHULKER_BOX"));
            k.icon = m == null ? Material.WHITE_SHULKER_BOX : m;
            k.cooldown = s.getLong("cooldown", 0);
            k.oneTime = s.getBoolean("one-time", false);
            k.permission = s.getString("permission", k.permission);
            k.slot = s.getInt("slot", 10);
            for (Object o : s.getList("items", new ArrayList<>())) {
                if (o instanceof ItemStack) k.items.add((ItemStack) o);
            }
            kits.put(k.id, k);
        }
    }

    public void save() {
        kitsCfg = new YamlConfiguration();
        for (Kit k : kits.values()) {
            String p = "kits." + k.id + ".";
            kitsCfg.set(p + "name", k.displayName);
            kitsCfg.set(p + "icon", k.icon.name());
            kitsCfg.set(p + "cooldown", k.cooldown);
            kitsCfg.set(p + "one-time", k.oneTime);
            kitsCfg.set(p + "permission", k.permission);
            kitsCfg.set(p + "slot", k.slot);
            kitsCfg.set(p + "items", k.items);
        }
        try {
            kitsCfg.save(kitsFile);
            dataCfg.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save: " + e.getMessage());
        }
    }

    // ---------- cooldown ----------
    /** -1 = one-time kit already claimed, 0 = ready, >0 = ms remaining */
    public long remaining(UUID uuid, Kit k) {
        long last = dataCfg.getLong("claims." + uuid + "." + k.id, 0);
        if (last == 0) return 0;
        if (k.oneTime) return -1;
        return Math.max(0, last + k.cooldown * 1000 - System.currentTimeMillis());
    }

    public void markClaimed(UUID uuid, Kit k) {
        dataCfg.set("claims." + uuid + "." + k.id, System.currentTimeMillis());
        save();
    }

    public void reset(UUID uuid, String kitId) {
        dataCfg.set("claims." + uuid + "." + kitId, null);
        save();
    }

    // ---------- utils ----------
    private static final net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer LEGACY =
            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.builder().character('\u00a7').hexColors().build();

    /** Converts &-codes and &#RRGGBB into legacy section codes */
    public static String color(String s) {
        if (s == null) return "";
        Matcher m = Pattern.compile("&#([A-Fa-f0-9]{6})").matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            StringBuilder r = new StringBuilder("\u00a7x");
            for (char ch : m.group(1).toCharArray()) r.append('\u00a7').append(ch);
            m.appendReplacement(sb, Matcher.quoteReplacement(r.toString()));
        }
        m.appendTail(sb);
        return sb.toString().replaceAll("&([0-9a-fA-Fk-oK-OrR])", "\u00a7$1");
    }

    /** Component for item names, lore and GUI titles (no italic) */
    public static net.kyori.adventure.text.Component comp(String s) {
        return LEGACY.deserialize(color(s)).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false);
    }

    public static String formatTime(long ms) {
        long s = ms / 1000;
        long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60, sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (sec > 0 || sb.length() == 0) sb.append(sec).append("s");
        return sb.toString().trim();
    }

    /** "1d2h30m", "6h", "90" (seconds) */
    public static long parseTime(String in) {
        if (in.matches("\\d+")) return Long.parseLong(in);
        Matcher m = Pattern.compile("(\\d+)([dhms])").matcher(in.toLowerCase());
        long t = 0;
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            switch (m.group(2)) {
                case "d": t += n * 86400; break;
                case "h": t += n * 3600; break;
                case "m": t += n * 60; break;
                default: t += n;
            }
        }
        return t;
    }

    // ---------- default kits ----------
    private ItemStack item(Material m, int amt, Object... ench) {
        ItemStack it = new ItemStack(m, amt);
        ItemMeta meta = it.getItemMeta();
        for (int i = 0; i + 1 < ench.length; i += 2) {
            Enchantment e = org.bukkit.Registry.ENCHANTMENT.get(NamespacedKey.minecraft((String) ench[i]));
            if (e != null) meta.addEnchant(e, (Integer) ench[i + 1], true);
        }
        it.setItemMeta(meta);
        return it;
    }

    private List<ItemStack> netherite(int tier) {
        int prot = tier >= 2 ? 4 : 3, sharp = tier >= 2 ? 5 : 4, eff = tier >= 2 ? 5 : 4, fort = tier >= 2 ? 3 : 2;
        List<ItemStack> l = new ArrayList<>();
        l.add(item(Material.NETHERITE_HELMET, 1, "protection", prot, "unbreaking", 3, "mending", 1, "respiration", 3, "aqua_affinity", 1));
        l.add(item(Material.NETHERITE_CHESTPLATE, 1, "protection", prot, "unbreaking", 3, "mending", 1));
        l.add(item(Material.NETHERITE_LEGGINGS, 1, "protection", prot, "unbreaking", 3, "mending", 1));
        l.add(item(Material.NETHERITE_BOOTS, 1, "protection", prot, "unbreaking", 3, "mending", 1, "feather_falling", 4, "depth_strider", 3));
        l.add(item(Material.NETHERITE_SWORD, 1, "sharpness", sharp, "unbreaking", 3, "mending", 1, "fire_aspect", 2, "looting", 3));
        l.add(item(Material.NETHERITE_PICKAXE, 1, "efficiency", eff, "unbreaking", 3, "mending", 1, "fortune", fort));
        l.add(item(Material.NETHERITE_AXE, 1, "efficiency", eff, "sharpness", sharp, "unbreaking", 3, "mending", 1));
        l.add(item(Material.NETHERITE_SHOVEL, 1, "efficiency", eff, "unbreaking", 3, "mending", 1));
        return l;
    }

    private Kit def(String id, String name, Material icon, long cd, boolean once, int slot, List<ItemStack> items) {
        Kit k = new Kit(id);
        k.displayName = name;
        k.icon = icon;
        k.cooldown = cd;
        k.oneTime = once;
        k.slot = slot;
        k.items = items;
        kits.put(id, k);
        return k;
    }

    private void createDefaults() {
        // FREE - for new players (one-time)
        List<ItemStack> free = new ArrayList<>(Arrays.asList(
                item(Material.DIAMOND_HELMET, 1), item(Material.DIAMOND_CHESTPLATE, 1),
                item(Material.DIAMOND_LEGGINGS, 1), item(Material.DIAMOND_BOOTS, 1),
                item(Material.DIAMOND_PICKAXE, 1),
                item(Material.COOKED_BEEF, 32), item(Material.GOLDEN_CARROT, 32)));
        Kit f = def("free", "&a&lFree", Material.LIME_SHULKER_BOX, 0, true, 10, free);
        f.permission = "nkplayerkit.kit.free";

        // CPVP
        List<ItemStack> cpvp = new ArrayList<>(netherite(2).subList(0, 5));
        cpvp.add(item(Material.NETHERITE_PICKAXE, 1, "efficiency", 5, "unbreaking", 3, "mending", 1));
        cpvp.add(item(Material.END_CRYSTAL, 64));
        cpvp.add(item(Material.OBSIDIAN, 64));
        cpvp.add(item(Material.TOTEM_OF_UNDYING, 3));
        cpvp.add(item(Material.GOLDEN_APPLE, 32));
        cpvp.add(item(Material.ENDER_PEARL, 16));
        cpvp.add(item(Material.EXPERIENCE_BOTTLE, 64));
        def("cpvp", "&c&lCPVP", Material.RED_SHULKER_BOX, 6 * 3600, false, 12, cpvp);

        // DAWN
        List<ItemStack> dawn = netherite(1);
        dawn.add(item(Material.COOKED_BEEF, 64));
        dawn.add(item(Material.GOLDEN_APPLE, 8));
        def("dawn", "&#FFB347&lDawn", Material.ORANGE_SHULKER_BOX, 24 * 3600, false, 14, dawn);

        // DAWN+
        List<ItemStack> plus = netherite(2);
        plus.add(item(Material.COOKED_BEEF, 64));
        plus.add(item(Material.GOLDEN_CARROT, 64));
        plus.add(item(Material.GOLDEN_APPLE, 16));
        plus.add(item(Material.EXPERIENCE_BOTTLE, 64));
        def("dawnplus", "&#FF6EC7&lDawn+", Material.PURPLE_SHULKER_BOX, 24 * 3600, false, 16, plus);

        // STAFF (helper and above)
        List<ItemStack> staff = netherite(2);
        staff.add(item(Material.ELYTRA, 1, "unbreaking", 3, "mending", 1));
        staff.add(item(Material.FIREWORK_ROCKET, 64));
        staff.add(item(Material.COOKED_BEEF, 64));
        staff.add(item(Material.ENCHANTED_GOLDEN_APPLE, 16));
        def("staff", "&b&lStaff", Material.CYAN_SHULKER_BOX, 12 * 3600, false, 22, staff);
    }
    }
