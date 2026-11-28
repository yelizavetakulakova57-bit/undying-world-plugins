package com.undyingworld.undyingfeatures.modules;

import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public class ChunkloadSession {

    private final UUID ownerUuid;
    private final NPC npc;
    private final String worldName;
    private final int centerChunkX;
    private final int centerChunkZ;
    private final double x, y, z;
    private int timeLeftSeconds;
    private boolean ticketsActive;

    public ChunkloadSession(@NotNull UUID ownerUuid, @Nullable NPC npc, @NotNull String worldName, int centerChunkX, int centerChunkZ, double x, double y, double z, int timeLeftSeconds) {
        this.ownerUuid = ownerUuid;
        this.npc = npc;
        this.worldName = worldName;
        this.centerChunkX = centerChunkX;
        this.centerChunkZ = centerChunkZ;
        this.x = x;
        this.y = y;
        this.z = z;
        this.timeLeftSeconds = timeLeftSeconds;
        this.ticketsActive = false;
    }

    public @NotNull UUID getOwnerUuid() { return ownerUuid; }
    public @Nullable NPC getNpc() { return npc; }
    public @Nullable World getWorld() { return Bukkit.getWorld(worldName); }
    public int getCenterChunkX() { return centerChunkX; }
    public int getCenterChunkZ() { return centerChunkZ; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getZ() { return z; }
    public int getTimeLeftSeconds() { return timeLeftSeconds; }
    public void decrementTime() { this.timeLeftSeconds--; }
    public boolean isTicketsActive() { return ticketsActive; }
    public void setTicketsActive(boolean ticketsActive) { this.ticketsActive = ticketsActive; }
}