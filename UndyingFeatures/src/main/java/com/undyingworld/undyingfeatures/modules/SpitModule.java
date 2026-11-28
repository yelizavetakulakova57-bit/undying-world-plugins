package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SpitModule implements FeatureModule, CommandExecutor {

    private final UndyingFeatures plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private int cachedCooldownSeconds;

    public SpitModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onEnable() {
        PluginCommand command = plugin.getCommand("spit");
        if (command != null) {
            command.setExecutor(this);
        } else {
            plugin.getLogger().warning("Команда 'spit' не зарегистрирована в plugin.yml!");
        }

        Bukkit.getPluginManager().registerEvents(new QuitListener(), plugin);
        loadConfigCache();
    }

    public void loadConfigCache() {
        this.cachedCooldownSeconds = plugin.getConfigManager().getConfig("config.yml").getInt("modules.spit.cooldown-seconds", 3);
    }

    @Override
    public void onDisable() {
        cooldowns.clear();
    }

    @Override
    public String getModuleName() {
        return "SpitModule";
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда доступна только игрокам.");
            return true;
        }

        if (!player.hasPermission("undyingfeatures.spit")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        long currentTime = System.currentTimeMillis();
        Long lastUsed = cooldowns.get(player.getUniqueId());

        if (lastUsed != null) {
            long timeLeft = (lastUsed + (cachedCooldownSeconds * 1000L)) - currentTime;
            if (timeLeft > 0) {
                String rawMsg = MessageUtil.getRawString("spit.cooldown");
                String formatted = rawMsg.replace("<time>", String.valueOf((timeLeft / 1000) + 1));
                player.sendMessage(MessageUtil.parseRaw(formatted));
                return true;
            }
        }

        cooldowns.put(player.getUniqueId(), currentTime);

        Location eyeLoc = player.getEyeLocation();
        Vector direction = eyeLoc.getDirection();
        double maxDistance = 4.0;

        player.getWorld().playSound(eyeLoc, Sound.ENTITY_LLAMA_SPIT, 1.0f, 1.0f);

        RayTraceResult hitResult = player.getWorld().rayTrace(
                eyeLoc,
                direction,
                maxDistance,
                FluidCollisionMode.NEVER,
                true,
                0.2,
                entity -> entity instanceof LivingEntity && !entity.equals(player)
        );

        double actualDistance = maxDistance;
        if (hitResult != null && hitResult.getHitPosition() != null) {
            actualDistance = eyeLoc.toVector().distance(hitResult.getHitPosition());

            if (hitResult.getHitEntity() instanceof LivingEntity target) {
                // Изоляция урона в поток цели для совместимости с Folia
                target.getScheduler().run(plugin, task -> target.damage(1.0, player), null);
            }
        }

        Vector step = direction.clone().normalize().multiply(0.25);
        Location currentParticleLoc = eyeLoc.clone();

        for (double d = 0; d < actualDistance; d += 0.25) {
            currentParticleLoc.add(step);
            player.getWorld().spawnParticle(Particle.SPIT, currentParticleLoc, 1, 0.0, 0.0, 0.0, 0.0);
        }

        player.sendMessage(MessageUtil.parse("spit.success"));
        return true;
    }

    private class QuitListener implements Listener {
        @EventHandler
        public void onPlayerQuit(PlayerQuitEvent event) {
            cooldowns.remove(event.getPlayer().getUniqueId());
        }
    }
}