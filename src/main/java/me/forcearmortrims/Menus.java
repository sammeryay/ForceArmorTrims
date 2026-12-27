package me.forcearmortrims;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;

import java.util.*;
import java.util.function.Consumer;

final class Menus implements Listener {

    private static final String[] NAMES = {"Helmet", "Chestplate", "Leggings", "Boots"};
    private static final String[] DEFAULTS = {"HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS"};

    private final ForceArmorTrims plugin;

    Menus(ForceArmorTrims plugin) {
        this.plugin = plugin;
    }

    private static final class Menu implements InventoryHolder {
        final Map<Integer, Consumer<Player>> actions = new HashMap<>();
        Inventory inventory;

        Menu(int size, String title) {
            inventory = Bukkit.createInventory(this, size, Component.text(title));
        }

        void button(int slot, ItemStack item, Consumer<Player> action) {
            inventory.setItem(slot, item);
            if (action != null) actions.put(slot, action);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    void openPlayers(Player viewer, int page) {
        Menu menu = new Menu(54, "Forced Armor Trims");
        List<UUID> ids = plugin.setPlayers();
        for (int i = 0; i < 45 && page * 45 + i < ids.size(); i++) {
            UUID id = ids.get(page * 45 + i);
            ItemStack head = named(Material.PLAYER_HEAD, plugin.nameOf(id), NamedTextColor.YELLOW);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(id));
            head.setItemMeta(meta);
            menu.button(i, head, p -> openArmor(p, id));
        }
        if (page > 0)
            menu.button(45, named(Material.ARROW, "Previous page", NamedTextColor.WHITE), p -> openPlayers(p, page - 1));
        if ((page + 1) * 45 < ids.size())
            menu.button(53, named(Material.ARROW, "Next page", NamedTextColor.WHITE), p -> openPlayers(p, page + 1));
        viewer.openInventory(menu.getInventory());
    }

    private void openArmor(Player viewer, UUID id) {
        if (!plugin.isSet(id)) { openPlayers(viewer, 0); return; }
        Menu menu = new Menu(27, plugin.nameOf(id) + "'s armor");
        for (int i = 0; i < 4; i++) {
            int index = i;
            menu.button(10 + i * 2, preview(id, index), p -> openPiece(p, id, index));
        }
        menu.button(22, named(Material.ARROW, "Back", NamedTextColor.WHITE), p -> openPlayers(p, 0));
        viewer.openInventory(menu.getInventory());
    }

    private void openPiece(Player viewer, UUID id, int index) {
        if (!plugin.isSet(id)) { openPlayers(viewer, 0); return; }
        EquipmentSlot slot = ForceArmorTrims.SLOTS[index];
        Menu menu = new Menu(54, plugin.nameOf(id) + " - " + NAMES[index]);

        int i = 0; // trim patterns: top three rows
        for (var pattern : plugin.patterns()) {
            if (i >= 27) break;
            NamespacedKey key = plugin.patterns().getKey(pattern);
            Material icon = Material.matchMaterial(key.getKey().toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE");
            option(menu, i++, icon, id, index, "pattern", key);
        }
        i = 27; // trim materials: next two rows
        for (var material : plugin.materials()) {
            if (i >= 45) break;
            NamespacedKey key = plugin.materials().getKey(material);
            option(menu, i++, materialIcon(key.getKey()), id, index, "material", key);
        }

        menu.button(45, named(Material.ARROW, "Back", NamedTextColor.WHITE), p -> openArmor(p, id));
        menu.button(49, preview(id, index), null);
        menu.button(53, named(Material.BARRIER, "Remove forced trim", NamedTextColor.RED), p -> {
            plugin.choose(id, slot, "pattern", null);
            plugin.choose(id, slot, "material", null);
            openPiece(p, id, index);
        });
        viewer.openInventory(menu.getInventory());
    }

    private void option(Menu menu, int at, Material icon, UUID id, int index, String kind, NamespacedKey key) {
        EquipmentSlot slot = ForceArmorTrims.SLOTS[index];
        boolean selected = key.toString().equals(plugin.choice(id, slot, kind));
        ItemStack item = named(icon != null ? icon : Material.PAPER,
                pretty(key.getKey()) + " " + kind + (selected ? " (selected)" : ""),
                selected ? NamedTextColor.GREEN : NamedTextColor.WHITE);
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(selected);
        item.setItemMeta(meta);
        menu.button(at, item, p -> {
            plugin.choose(id, slot, kind, key.toString());
            openPiece(p, id, index);
        });
    }

    /** The player's worn piece if possible, otherwise netherite, showing the chosen trim. */
    private ItemStack preview(UUID id, int index) {
        EquipmentSlot slot = ForceArmorTrims.SLOTS[index];
        Player online = Bukkit.getPlayer(id);
        ItemStack worn = online == null ? null : online.getInventory().getItem(slot);
        ItemStack item = worn != null && worn.getItemMeta() instanceof ArmorMeta
                ? worn.clone()
                : new ItemStack(Material.valueOf("NETHERITE_" + DEFAULTS[index]));
        plugin.restore(item);

        String pattern = plugin.choice(id, slot, "pattern");
        String material = plugin.choice(id, slot, "material");
        ItemMeta meta = item.getItemMeta();
        ArmorTrim trim = plugin.configuredTrim(id, slot);
        if (trim != null) ((ArmorMeta) meta).setTrim(trim);
        meta.displayName(text(NAMES[index], NamedTextColor.AQUA));
        meta.lore(List.of(
                text("Trim: " + label(pattern), NamedTextColor.GRAY),
                text("Material: " + label(material), NamedTextColor.GRAY),
                text(trim == null ? "Pick both to apply" : "Active", NamedTextColor.YELLOW)));
        item.setItemMeta(meta);
        return item;
    }

    private static Material materialIcon(String key) {
        return switch (key) {
            case "amethyst" -> Material.AMETHYST_SHARD;
            case "lapis" -> Material.LAPIS_LAZULI;
            case "quartz" -> Material.QUARTZ;
            case "resin" -> Material.matchMaterial("RESIN_BRICK");
            case "diamond", "emerald", "redstone" -> Material.matchMaterial(key.toUpperCase(Locale.ROOT));
            default -> Material.matchMaterial(key.toUpperCase(Locale.ROOT) + "_INGOT");
        };
    }

    private static String label(String key) {
        return key == null ? "none" : pretty(key.substring(key.indexOf(':') + 1));
    }

    private static String pretty(String key) {
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }

    private static Component text(String s, NamedTextColor color) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack named(Material type, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(name, color));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission("forcearmortrims.admin")) return;
        Consumer<Player> action = menu.actions.get(e.getRawSlot());
        // Run next tick: inventories must not be swapped during the click event
        if (action != null) Bukkit.getScheduler().runTask(plugin, () -> action.accept(player));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
