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

    /**
     * Scoreboard tag of a helper entity a weapon spawns for its own use (the Collar's invisible leash anchor). It is
     * never a valid target, so abilities, aim and area hits pass straight through it.
     */
    public static final String HELPER_TAG = "customplugin_helper";

    private Targets() {
    }

    /** A living, non-creative/spectator player who is not the caster. */
    public static boolean canTargetPlayer(Player caster, Entity entity) {
        if (!(entity instanceof Player player)) return false;
        if (player.equals(caster) || player.isDead()) return false;
        if (AbilityZone.blocks(caster, player)) return false; // abilities are off in the spawn zone
        if (TeamManager.protects(caster, player)) return false; // allies, and teammates with team PvP off
        GameMode mode = player.getGameMode();
        return mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
    }

    /** True once the entity can no longer be affected: an offline or dead player, or a removed or dead mob. */
    public static boolean isGone(LivingEntity entity) {
        if (entity instanceof Player player) return !player.isOnline() || player.isDead();
        return !entity.isValid() || entity.isDead();
    }

    /** Like {@link #canTargetPlayer}, but mobs count too (not armor stands, and not the caster's own tamed pets). */
    public static boolean canTarget(Player caster, Entity entity) {
        if (entity instanceof Player player) return canTargetPlayer(caster, player);
        if (!(entity instanceof LivingEntity living) || living.isDead() || entity instanceof ArmorStand) return false;
        if (living.getScoreboardTags().contains(HELPER_TAG)) return false; // a weapon's own helper entity
        if (AbilityZone.blocks(caster, entity)) return false; // abilities are off in the spawn zone
        return !(entity instanceof Tameable pet && caster.getUniqueId().equals(pet.getOwnerUniqueId()));
    }
}
