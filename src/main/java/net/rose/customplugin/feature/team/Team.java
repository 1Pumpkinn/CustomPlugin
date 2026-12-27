package net.rose.customplugin.feature.team;

import org.bukkit.Location;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** One team. Changed only through {@link TeamManager} and {@link TeamCommand}, which save it afterwards. */
public final class Team {

    public enum Role { OWNER, MOD, MEMBER }

    /** A saved position. The world is kept by name so a world that isn't loaded doesn't lose it. */
    public record Spot(String world, double x, double y, double z, float yaw, float pitch) {
        static Spot of(Location l) {
            return new Spot(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        }
    }

    final UUID id;
    /** Volatile because the async chat thread reads it. */
    volatile String name;
    final Map<UUID, Role> members = new LinkedHashMap<>();
    int slotLevel;
    int vaultLevel;
    boolean friendlyFire;
    Spot home;
    Spot warp;
    /** Vault number (from 1) -> its live inventory. Every viewer shares it, and it is what gets saved. */
    final Map<Integer, Inventory> vaults = new TreeMap<>();

    Team(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public Role role(UUID player) {
        return members.get(player);
    }

    /** Owners and mods can invite, kick and set the home and warp. */
    public boolean canManage(UUID player) {
        Role role = members.get(player);
        return role == Role.OWNER || role == Role.MOD;
    }
}
