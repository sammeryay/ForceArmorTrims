package me.forcearmortrims;

import org.bukkit.Bukkit;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.*;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

final class TrimListener implements Listener {

    private final ForceArmorTrims plugin;

    TrimListener(ForceArmorTrims plugin) {
        this.plugin = plugin;
    }

    // LOWEST so grave plugins receive the original items
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().forEach(plugin::restore);
        if (e.getKeepInventory()) plugin.restoreAll(e.getEntity()); // re-applied on respawn
    }

    // Catches every way an item can end up on the ground
    @EventHandler
    public void onItemSpawn(ItemSpawnEvent e) {
        ItemStack item = e.getEntity().getItemStack();
        if (plugin.restore(item)) e.getEntity().setItemStack(item);
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        ArmorStand stand = e.getRightClicked();
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (EquipmentSlot slot : ForceArmorTrims.SLOTS) {
                ItemStack item = stand.getEquipment().getItem(slot);
                if (plugin.restore(item)) stand.getEquipment().setItem(slot, item);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.restoreAll(e.getPlayer());
    }
}
