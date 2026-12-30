package net.rose.customplugin.api.target;

import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.feature.team.TeamManager;
import org.bukkit.GameMode;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;

public final class Targets {

    /** Tag for weapon helper entities; never targeted. */
    public static final String HELPER_TAG = "customplugin_helper";

    private Targets() {
    }

    /** Another living player in survival or adventure. */
    public static boolean canTargetPlayer(Player caster, Entity entity) {
        if (!(entity instanceof Player player)) return false;
        if (player.equals(caster) || player.isDead()) return false;
        if (AbilityZone.blocks(caster, player)) return false; // no abilities in spawn
        if (TeamManager.protects(caster, player)) return false; // allies and no-PvP teammates
        GameMode mode = player.getGameMode();
        return mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
    }

    /** Offline, dead or removed. */
    public static boolean isGone(LivingEntity entity) {
        if (entity instanceof Player player) return !player.isOnline() || player.isDead();
        return !entity.isValid() || entity.isDead();
    }

    /** Like {@link #canTargetPlayer}, plus mobs (not armor stands or own pets). */
    public static boolean canTarget(Player caster, Entity entity) {
        if (entity instanceof Player player) return canTargetPlayer(caster, player);
        if (!(entity instanceof LivingEntity living) || living.isDead() || entity instanceof ArmorStand) return false;
        if (living.getScoreboardTags().contains(HELPER_TAG)) return false; // weapon helper
        if (AbilityZone.blocks(caster, entity)) return false; // no abilities in spawn
        return !(entity instanceof Tameable pet && caster.getUniqueId().equals(pet.getOwnerUniqueId()));
    }
}
