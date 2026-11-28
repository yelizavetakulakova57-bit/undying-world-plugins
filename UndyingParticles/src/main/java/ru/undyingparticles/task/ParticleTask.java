package ru.undyingparticles.task;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import ru.undyingparticles.UndyingParticles;
import ru.undyingparticles.model.ParticleShape;
import ru.undyingparticles.model.PlayerParticleData;

import java.util.concurrent.ThreadLocalRandom;

public class ParticleTask extends BukkitRunnable {

    private final UndyingParticles plugin;
    private int tick = 0;

    private static final int[][] WING_PATTERN = {
            {0, 0, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0},
            {0, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0},
            {1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0},
            {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0},
            {0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1},
            {0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0},
            {0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0, 0},
            {0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 0, 0},
            {0, 0, 0, 0, 1, 1, 1, 1, 1, 0, 0, 0},
            {0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}
    };

    public ParticleTask(UndyingParticles plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        tick++;
        if (tick > 10000) {
            tick = 0;
        }

        double viewDistance = plugin.getConfigManager().getConfig().getDouble("settings.view-distance", 24.0);

        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerParticleData data = plugin.getDataManager().getPlayerData(player.getUniqueId());

            if (data == null || data.getActiveParticleId() == null) continue;
            if (isHidden(player)) continue;

            String particleName = plugin.getConfigManager().getConfig().getString("particles." + data.getActiveParticleId() + ".particle");
            if (particleName == null) continue;

            Particle particle;
            try {
                particle = Particle.valueOf(particleName.toUpperCase());
            } catch (IllegalArgumentException e) {
                continue;
            }

            int amount = plugin.getConfigManager().getShapeAmount(data.getActiveParticleId(), data.getActiveShapeOrDefault());

            spawnParticles(player, particle, data.getActiveShapeOrDefault(), viewDistance, amount);
        }
    }

    private boolean isHidden(Player player) {
        if (player.isInvisible() || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) return true;
        if (player.hasMetadata("vanished") && !player.getMetadata("vanished").isEmpty()) {
            return player.getMetadata("vanished").get(0).asBoolean();
        }
        return false;
    }

    private void spawnParticles(Player player, Particle particle, ParticleShape shape, double viewDist, int amount) {
        Location loc = player.getLocation();

        // Определяем, является ли текстура слишком массивной (для пропуска точек в геометрических формах)
        boolean isLarge = (particle == Particle.HEART || particle == Particle.NOTE);

        switch (shape) {
            case TRAIL:
                // TRAIL исключен из логики пропуска точек.
                // Спавним строго по amount из конфига, чтобы след не разрывался.
                for (int i = 0; i < amount; i++) {
                    double offsetX = (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.7;
                    double offsetZ = (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.7;
                    sendParticleToNearby(loc.clone().add(offsetX, 0.05, offsetZ), particle, viewDist, 1);
                }
                break;

            case HALO:
                double radiusHalo = 0.35;
                double yHalo = 2.25;
                int stepHalo = 0;

                for (double a = 0; a < Math.PI * 2; a += Math.PI / 10) {
                    // Пропускаем 2 из 3 точек для громоздких частиц
                    if (isLarge && stepHalo++ % 3 != 0) continue;

                    double x = radiusHalo * Math.cos(a);
                    double z = radiusHalo * Math.sin(a);
                    sendParticleToNearby(loc.clone().add(x, yHalo, z), particle, viewDist, amount);
                }
                break;

            case WINGS:
                Location backLoc = loc.clone().add(loc.getDirection().multiply(-0.25)).add(0, 0.9, 0);
                double yaw = Math.toRadians(loc.getYaw());
                double cos = Math.cos(yaw);
                double sin = Math.sin(yaw);
                double step = 0.09;
                int stepWings = 0;

                for (int row = 0; row < WING_PATTERN.length; row++) {
                    for (int col = 0; col < WING_PATTERN[row].length; col++) {
                        if (WING_PATTERN[row][col] == 1) {
                            // Оставляем только каждую 4-ю точку крыла
                            if (isLarge && stepWings++ % 4 != 0) continue;

                            double xLocal = (col + 1) * step;
                            double yLocal = (WING_PATTERN.length / 2.0 - row) * step;
                            double zLocal = 0.0;

                            double rotXR = xLocal * cos - zLocal * sin;
                            double rotZR = xLocal * sin + zLocal * cos;
                            sendParticleToNearby(backLoc.clone().add(rotXR, yLocal, rotZR), particle, viewDist, amount);

                            double xLocalLeft = -xLocal;
                            double rotXL = xLocalLeft * cos - zLocal * sin;
                            double rotZL = xLocalLeft * sin + zLocal * cos;
                            sendParticleToNearby(backLoc.clone().add(rotXL, yLocal, rotZL), particle, viewDist, amount);
                        }
                    }
                }
                break;

            case SPIRAL:
                double radiusSpiral = 0.6;
                double rotation = tick * 0.15;
                int stepSpiral = 0;

                for (double y = 0.1; y <= 2.0; y += 0.2) {
                    // Пропускаем 2 из 3 точек для спирали
                    if (isLarge && stepSpiral++ % 3 != 0) continue;

                    double angle1 = y * 3.0 + rotation;
                    double angle2 = angle1 + Math.PI;

                    double x1 = radiusSpiral * Math.cos(angle1);
                    double z1 = radiusSpiral * Math.sin(angle1);
                    sendParticleToNearby(loc.clone().add(x1, y, z1), particle, viewDist, amount);

                    double x2 = radiusSpiral * Math.cos(angle2);
                    double z2 = radiusSpiral * Math.sin(angle2);
                    sendParticleToNearby(loc.clone().add(x2, y, z2), particle, viewDist, amount);
                }
                break;
        }
    }

    private void sendParticleToNearby(Location loc, Particle particle, double viewDist, int amount) {
        if (particle == Particle.NOTE) {
            for (Player target : loc.getNearbyPlayers(viewDist)) {
                for (int i = 0; i < amount; i++) {
                    double noteColor = ThreadLocalRandom.current().nextDouble();
                    try {
                        target.spawnParticle(particle, loc, 0, noteColor, 0.0, 0.0, 1.0);
                    } catch (Exception e) {
                        // Игнорируем ошибки
                    }
                }
            }
            return;
        }

        Class<?> dataType = particle.getDataType();
        Object data = getFallbackData(dataType);

        if (dataType != Void.class && data == null) {
            return;
        }

        for (Player target : loc.getNearbyPlayers(viewDist)) {
            try {
                if (dataType == Void.class) {
                    target.spawnParticle(particle, loc, amount, 0, 0, 0, 0);
                } else {
                    target.spawnParticle(particle, loc, amount, 0, 0, 0, 0, data);
                }
            } catch (Exception e) {
                // Изолируем возможные ошибки
            }
        }
    }

    private Object getFallbackData(Class<?> type) {
        if (type == Void.class) return null;
        if (type == Float.class) return 0f;
        if (type == Integer.class) return 0;
        if (type == Double.class) return 0d;
        if (type == Particle.DustOptions.class) return new Particle.DustOptions(Color.RED, 1.0f);
        if (type.getName().equals("org.bukkit.Particle$DustTransition")) return new Particle.DustTransition(Color.RED, Color.ORANGE, 1.0f);
        if (type == org.bukkit.block.data.BlockData.class) return Bukkit.createBlockData(Material.REDSTONE_BLOCK);
        if (type == ItemStack.class) return new ItemStack(Material.REDSTONE_BLOCK);

        return null;
    }
}