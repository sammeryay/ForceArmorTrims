package me.forcearmortrims;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ForceArmorTrims extends JavaPlugin {

    static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private NamespacedKey originalKey;
    private File file;
    private YamlConfiguration data;
    private Menus menus;

    @Override
    public void onEnable() {
        originalKey = new NamespacedKey(this, "original_trim");
        file = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
        menus = new Menus(this);
        getServer().getPluginManager().registerEvents(menus, this);
        getServer().getPluginManager().registerEvents(new TrimListener(this), this);
        // Applies trims to worn armor and reverts anything no longer worn
        getServer().getScheduler().runTaskTimer(this,
                () -> Bukkit.getOnlinePlayers().forEach(this::sync), 1L, 2L);
    }

    @Override
    public void onDisable() {
        Bukkit.getOnlinePlayers().forEach(p -> {
            p.closeInventory();
            restoreAll(p);
        });
    }

    // ---------- data ----------

    Registry<TrimPattern> patterns() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_PATTERN);
    }

    Registry<TrimMaterial> materials() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_MATERIAL);
    }

    boolean isSet(UUID id) {
        return data.contains("players." + id);
    }

    List<UUID> setPlayers() {
        var section = data.getConfigurationSection("players");
        if (section == null) return List.of();
        return section.getKeys(false).stream().map(UUID::fromString)
                .sorted(Comparator.comparing(this::nameOf, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    String nameOf(UUID id) {
        return data.getString("players." + id + ".name", "Unknown");
    }

    /** kind is "pattern" or "material". Returns the key, or null if not chosen. */
    String choice(UUID id, EquipmentSlot slot, String kind) {
        return data.getString("players." + id + "." + slot.name() + "." + kind);
    }

    void choose(UUID id, EquipmentSlot slot, String kind, String value) {
        data.set("players." + id + "." + slot.name() + "." + kind, value);
        save();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    ArmorTrim configuredTrim(UUID id, EquipmentSlot slot) {
        return trim(choice(id, slot, "material"), choice(id, slot, "pattern"));
    }

    private ArmorTrim trim(String materialKey, String patternKey) {
        if (materialKey == null || patternKey == null) return null;
        NamespacedKey m = NamespacedKey.fromString(materialKey);
        NamespacedKey p = NamespacedKey.fromString(patternKey);
        if (m == null || p == null) return null;
        TrimMaterial material = materials().get(m);
        TrimPattern pattern = patterns().get(p);
        return material == null || pattern == null ? null : new ArmorTrim(material, pattern);
    }

    // ---------- apply / restore ----------

    /** Puts the forced trim on, remembering what the item looked like before. */
    private boolean apply(ItemStack item, ArmorTrim forced) {
        if (item == null || item.isEmpty() || !(item.getItemMeta() instanceof ArmorMeta meta)) return false;
        if (forced.equals(meta.getTrim())) return false;
        var pdc = meta.getPersistentDataContainer();
        if (!pdc.has(originalKey)) {
            ArmorTrim old = meta.getTrim();
            String saved = old == null ? "none"
                    : materials().getKey(old.getMaterial()) + "|" + patterns().getKey(old.getPattern());
            pdc.set(originalKey, PersistentDataType.STRING, saved);
        }
        meta.setTrim(forced);
        item.setItemMeta(meta);
        return true;
    }

    /** Returns the item to its previous trim. Does nothing to untouched items. */
    boolean restore(ItemStack item) {
        if (item == null || item.isEmpty() || !(item.getItemMeta() instanceof ArmorMeta meta)) return false;
        var pdc = meta.getPersistentDataContainer();
        String saved = pdc.get(originalKey, PersistentDataType.STRING);
        if (saved == null) return false;
        String[] parts = saved.split("\\|");
        meta.setTrim(parts.length == 2 ? trim(parts[0], parts[1]) : null);
        pdc.remove(originalKey);
        item.setItemMeta(meta);
        return true;
    }

    void sync(Player player) {
        if (player.isDead()) return;
        PlayerInventory inv = player.getInventory();
        boolean set = isSet(player.getUniqueId());
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = inv.getItem(slot);
            ArmorTrim forced = set ? configuredTrim(player.getUniqueId(), slot) : null;
            if (forced != null ? apply(item, forced) : restore(item)) inv.setItem(slot, item);
        }
        restoreCarried(player);
    }

    /** Reverts everything that is not being worn. */
    private void restoreCarried(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (i >= 36 && i <= 39) continue; // armor slots
            ItemStack item = inv.getItem(i);
            if (restore(item)) inv.setItem(i, item);
        }
        ItemStack cursor = player.getItemOnCursor();
        if (restore(cursor)) player.setItemOnCursor(cursor);
    }

    void restoreAll(Player player) {
        PlayerInventory inv = player.getInventory();
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (restore(item)) inv.setItem(slot, item);
        }
        restoreCarried(player);
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("config")) {
            if (sender instanceof Player p) menus.openPlayers(p, 0);
            else sender.sendMessage("Only players can open the menu.");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            Player online = Bukkit.getPlayerExact(args[1]);
            OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayerIfCached(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "That player has never joined this server.");
                return true;
            }
            String name = target.getName() != null ? target.getName() : args[1];
            data.set("players." + target.getUniqueId() + ".name", name);
            save();
            sender.sendMessage(ChatColor.GREEN + name + " added. Pick their trims with /forcearmortrims config");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("clear")) {
            for (UUID id : setPlayers()) {
                if (!nameOf(id).equalsIgnoreCase(args[1])) continue;
                data.set("players." + id, null);
                save();
                Player online = Bukkit.getPlayer(id);
                if (online != null) restoreAll(online);
                sender.sendMessage(ChatColor.GREEN + args[1] + " removed.");
                return true;
            }
            sender.sendMessage(ChatColor.RED + "That player is not on the list.");
            return true;
        }
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(List.of("set", "clear", "config"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("set"))
            Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        else if (args.length == 2 && args[0].equalsIgnoreCase("clear"))
            setPlayers().forEach(id -> options.add(nameOf(id)));
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
