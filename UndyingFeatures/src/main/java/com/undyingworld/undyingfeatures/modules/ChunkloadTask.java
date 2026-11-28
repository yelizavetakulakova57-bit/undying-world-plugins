package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class ChunkloadTask implements Consumer<ScheduledTask> {

    private final UndyingFeatures plugin;
    private final ChunkloadModule module;
    private double minTpsCache = -1.0;

    public ChunkloadTask(UndyingFeatures plugin, ChunkloadModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    @Override
    public void accept(ScheduledTask task) {
        if (module.getActiveSessions().isEmpty()) return;

        if (minTpsCache < 0) {
            minTpsCache = plugin.getConfigManager().getConfig("config.yml").getDouble("modules.chunkload.min-tps", 17.0);
        }

        double currentTps = Bukkit.getServer().getTPS()[0];
        boolean tpsOk = currentTps >= minTpsCache;

        List<ChunkloadSession> sessions = new ArrayList<>(module.getActiveSessions().values());

        for (ChunkloadSession session : sessions) {
            if (session.getWorld() == null) continue;

            if (!tpsOk) {
                if (session.isTicketsActive()) {
                    plugin.getServer().getRegionScheduler().execute(plugin, session.getWorld(), session.getCenterChunkX(), session.getCenterChunkZ(), () -> {
                        module.removeChunkTickets(session);
                    });
                }
                continue;
            }

            if (!session.isTicketsActive()) {
                plugin.getServer().getRegionScheduler().execute(plugin, session.getWorld(), session.getCenterChunkX(), session.getCenterChunkZ(), () -> {
                    module.addChunkTickets(session);
                });
            }

            session.decrementTime();

            Player owner = Bukkit.getPlayer(session.getOwnerUuid());

            if (owner != null && owner.isOnline()) {
                if (session.getTimeLeftSeconds() == 300) {
                    owner.sendMessage(MessageUtil.parse("chunkload.warning_5m"));
                } else if (session.getTimeLeftSeconds() == 60) {
                    owner.sendMessage(MessageUtil.parse("chunkload.warning_1m"));
                }
            }

            if (session.getTimeLeftSeconds() <= 0) {
                module.despawnBot(session.getOwnerUuid(), true);
                if (owner != null && owner.isOnline()) {
                    owner.sendMessage(MessageUtil.parse("chunkload.time_expired"));
                }
            }
        }
    }
}