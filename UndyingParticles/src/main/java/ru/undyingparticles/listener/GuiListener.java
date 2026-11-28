package ru.undyingparticles.listener;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import ru.undyingparticles.UndyingParticles;
import ru.undyingparticles.gui.ParticleGUI;
import ru.undyingparticles.model.ParticleShape;
import ru.undyingparticles.model.PlayerParticleData;

public class GuiListener implements Listener {

    private final UndyingParticles plugin;
    private final MiniMessage mm = MiniMessage.miniMessage();

    public GuiListener(UndyingParticles plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ParticleGUI)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;

        Player player = (Player) event.getWhoClicked();
        ParticleGUI gui = (ParticleGUI) event.getInventory().getHolder();
        int slot = event.getRawSlot();

        PlayerParticleData data = plugin.getDataManager().getPlayerData(player.getUniqueId());
        if (data == null) return;

        String prefix = plugin.getConfigManager().getMessages().getString("prefix", "");

        // Клик: Закрыть
        if (slot == gui.getCloseSlot()) {
            player.closeInventory();
            return;
        }

        // Клик: Очистить
        if (slot == gui.getClearSlot()) {
            data.setActiveParticleId(null);
            player.sendMessage(mm.deserialize(prefix + plugin.getConfigManager().getMessages().getString("particles-cleared", "<yellow>Ваши частицы отключены.")));
            player.closeInventory();
            return;
        }

        // Клик: Сменить форму
        if (slot == gui.getShapeSlot()) {
            cycleShape(player, data);
            new ParticleGUI(plugin, player).open();
            return;
        }

        // Клик: Выбор частицы
        if (gui.getSlotToParticleId().containsKey(slot)) {
            String particleId = gui.getSlotToParticleId().get(slot);
            ConfigurationSection sec = plugin.getConfigManager().getConfig().getConfigurationSection("particles." + particleId);
            if (sec == null) return;

            String permission = sec.getString("permission");
            if (permission != null && !player.hasPermission(permission) && !player.hasPermission("undyingparticles.effect.*")) {
                player.sendMessage(mm.deserialize(prefix + plugin.getConfigManager().getMessages().getString("no-permission", "<red>У вас нет прав на это действие.")));
                return;
            }

            data.setActiveParticleId(particleId);
            String msg = plugin.getConfigManager().getMessages().getString("particle-selected", "<green>Вы успешно выбрали частицу: <name>");
            String pName = sec.getString("name", particleId);
            player.sendMessage(mm.deserialize(prefix + msg.replace("<name>", pName)));
            player.closeInventory();
        }
    }

    private void cycleShape(Player player, PlayerParticleData data) {
        ParticleShape[] shapes = ParticleShape.values();
        int currentIdx = data.getActiveShapeOrDefault().ordinal();
        int startIdx = currentIdx;

        while (true) {
            currentIdx++;
            if (currentIdx >= shapes.length) {
                currentIdx = 0;
            }

            if (currentIdx == startIdx) {
                break;
            }

            ParticleShape nextShape = shapes[currentIdx];
            if (player.hasPermission(nextShape.getPermission()) || player.hasPermission("undyingparticles.shape.*")) {
                data.setActiveShape(nextShape);
                String prefix = plugin.getConfigManager().getMessages().getString("prefix", "");
                String msg = plugin.getConfigManager().getMessages().getString("shape-selected", "<green>Вы сменили форму частиц на: <name>");
                player.sendMessage(mm.deserialize(prefix + msg.replace("<name>", nextShape.getDisplayName())));
                break;
            }
        }
    }
}