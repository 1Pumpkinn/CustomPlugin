package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.inventory.Inventory;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** One team. Changed only through the classes of this package, which save it afterwards. */
public final class Team {

    /** Lowest first, so ranks can be compared. */
    public enum Role {
        MEMBER("Member"), KNIGHT("Knight"), NOBLE("Noble"), CO_LEADER("Co-leader"), LEADER("Leader");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Reads a saved role, including the OWNER and MOD of older team files. */
        static Role load(String saved) {
            return switch (saved.toUpperCase(java.util.Locale.ROOT)) {
                case "OWNER" -> LEADER;
                case "MOD" -> CO_LEADER;
                default -> valueOf(saved.toUpperCase(java.util.Locale.ROOT));
            };
        }
    }

    public enum TagStyle { ICON, TEXT, BOTH }

    /** A saved position. The world is kept by name so a world that isn't loaded doesn't lose it. */
    public record Spot(String world, double x, double y, double z, float yaw, float pitch) {
        static Spot of(Location l) {
            return new Spot(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        }
    }

    final UUID id;
    // Volatile because the async chat thread reads these.
    volatile String name;
    volatile TextColor color = NamedTextColor.AQUA;
    /** The icon symbol, or null for none. */
    volatile String icon;
    volatile TagStyle tagStyle = TagStyle.TEXT;

    final Map<UUID, Role> members = new LinkedHashMap<>();
    /** What each rank below leader may do. The leader may do everything. */
    final Map<Role, Set<TeamPermission>> permissions = new EnumMap<>(Role.class);
    final Set<UUID> allies = new LinkedHashSet<>();
    int level = 1;
    boolean friendlyFire;
    Spot home;
    /** Lower-case name -> spot. */
    final Map<String, Spot> warps = new LinkedHashMap<>();
    /** Storage page (from 1) -> its live inventory. Every viewer shares it, and it is what gets saved. */
    final Map<Integer, Inventory> vaults = new TreeMap<>();

    Team(UUID id, String name) {
        this.id = id;
        this.name = name;
        for (Role role : Role.values()) {
            if (role != Role.LEADER) permissions.put(role, TeamPermission.defaults(role));
        }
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

    /** False for anyone who is not a member. */
    public boolean has(UUID player, TeamPermission permission) {
        Role role = members.get(player);
        if (role == null) return false;
        return role == Role.LEADER || permissions.getOrDefault(role, EnumSet.noneOf(TeamPermission.class)).contains(permission);
    }

    /** The tag shown in chat and death messages, ending in a space. */
    public Component tag() {
        String symbol = icon;
        TagStyle style = symbol == null ? TagStyle.TEXT : tagStyle;
        if (style == TagStyle.ICON) return Component.text(symbol + " ", color);
        String text = style == TagStyle.BOTH ? symbol + " " + name : name;
        return Component.text()
                .append(Component.text("[", NamedTextColor.DARK_GRAY))
                .append(Component.text(text, color))
                .append(Component.text("] ", NamedTextColor.DARK_GRAY))
                .build();
    }
}
