package ru.undying.inspection.gui;

import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.InventoryHolder;

public interface CustomGUI extends InventoryHolder {
    void onClick(InventoryClickEvent event);
    void onClose(InventoryCloseEvent event);
}