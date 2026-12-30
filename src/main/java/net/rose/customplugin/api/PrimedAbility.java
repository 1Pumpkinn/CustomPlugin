package net.rose.customplugin.api;

import net.rose.customplugin.api.cooldown.CooldownBars;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * An ability armed (usually with F) then spent on the next hit, shot or throw. Drives the "ready" and cooldown
 * bars. Create with {@link AbilityListener#primedAbility}, which handles cleanup.
 */
public final class PrimedAbility {

    private final CooldownBars cooldowns;
    private final String id;
    private final String label;
    private final long cooldownMs;
    private final Set<UUID> armed = new HashSet<>();

    PrimedAbility(CooldownBars cooldowns, String id, String label, long cooldownMs) {
        this.cooldowns = cooldowns;
        this.id = id;
        this.label = label;
        this.cooldownMs = cooldownMs;
    }

    /** Arms it. False if on cooldown or already armed. */
    public boolean prime(Player player) {
        if (cooldowns.isOnCooldown(player, id)) return false;
        if (!armed.add(player.getUniqueId())) return false;
        cooldowns.prime(player, id, label);
        return true;
    }

    public boolean isPrimed(Player player) {
        return armed.contains(player.getUniqueId());
    }

    /** Spends it and starts the cooldown. False if not armed. */
    public boolean spend(Player player) {
        if (!disarm(player)) return false;
        startCooldown(player);
        return true;
    }

    /** Disarms without cooldown; follow with {@link #startCooldown} or {@link #rearm}. False if not armed. */
    public boolean disarm(Player player) {
        if (!armed.remove(player.getUniqueId())) return false;
        cooldowns.unprime(player, id);
        return true;
    }

    public void startCooldown(Player player) {
        cooldowns.start(player, id, label, cooldownMs);
    }

    /** Re-arms after a failed action. */
    public void rearm(Player player) {
        if (!armed.add(player.getUniqueId())) return;
        cooldowns.prime(player, id, label);
    }

    /** Disarms without cooldown. */
    public void cancel(Player player) {
        if (armed.remove(player.getUniqueId())) cooldowns.unprime(player, id);
    }

    /** Forgets a player who left. */
    void forget(Player player) {
        armed.remove(player.getUniqueId());
    }
}
