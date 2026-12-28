package net.rose.customplugin.feature.team;

import org.bukkit.Material;

import java.util.EnumSet;
import java.util.Set;

/** What a rank can be allowed to do, set in /team permissions. */
public enum TeamPermission {
    INVITE("Invite players", Material.PAPER),
    KICK("Kick lower ranks", Material.IRON_BOOTS),
    PROMOTE("Promote and demote lower ranks", Material.GOLDEN_HELMET),
    RENAME("Rename the team", Material.NAME_TAG),
    APPEARANCE("Change color, icon and tag", Material.PAINTING),
    ALLY("Manage allies", Material.SHIELD),
    HOME("Use the team home", Material.RED_BED),
    SET_HOME("Set or delete the home", Material.OAK_DOOR),
    WARP("Use team warps", Material.ENDER_PEARL),
    SET_WARP("Set or delete warps", Material.COMPASS),
    STORAGE("Use team storage", Material.CHEST),
    UPGRADE("Buy team upgrades", Material.EXPERIENCE_BOTTLE),
    PVP("Toggle team PvP", Material.IRON_SWORD);

    private final String label;
    private final Material icon;

    TeamPermission(String label, Material icon) {
        this.label = label;
        this.icon = icon;
    }

    String label() {
        return label;
    }

    Material icon() {
        return icon;
    }

    static Set<TeamPermission> defaults(Team.Role role) {
        EnumSet<TeamPermission> set = EnumSet.of(HOME, WARP, STORAGE);
        if (role.compareTo(Team.Role.KNIGHT) >= 0) set.add(INVITE);
        if (role.compareTo(Team.Role.NOBLE) >= 0) set.addAll(EnumSet.of(KICK, SET_WARP, UPGRADE));
        if (role == Team.Role.CO_LEADER) set = EnumSet.complementOf(EnumSet.of(RENAME));
        return set;
    }
}
