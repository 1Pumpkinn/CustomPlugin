package net.rose.customplugin.feature.killeffect;

import net.rose.customplugin.command.TestDummyCommand;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kill effects: when a player kills another player or a test dummy, the killer's effect plays where the victim died.
 *
 * <p>A player (or any operator) may use an effect when they have its permission ({@code customplugin.killeffect.<id>}, or
 * {@code customplugin.killeffect.*} for all of them), so ranks can be given effects with a permissions plugin. They
 * can also buy effects with Kill Points (ranks and prestige), and equip one with /killeffect (saved on the player, so
 * it survives restarts). Turn the whole thing off with {@code kill-effects.enabled} in config.yml.
 */
public final class KillEffects implements Listener {

    /** The stored choice meaning "no effect, even though I have some". */
    public static final String NONE = "none";

    private final JavaPlugin plugin;
    private final NamespacedKey chosenKey;
    private final NamespacedKey dummyKey;
    private final Map<String, KillEffect> effects = new LinkedHashMap<>();

    public KillEffects(JavaPlugin plugin) {
        this.plugin = plugin;
        this.chosenKey = new NamespacedKey(plugin, "kill_effect");
        this.dummyKey = new NamespacedKey(plugin, TestDummyCommand.DUMMY_KEY);
    }

    /** Where Kill Points and bought effects come from besides rank permissions (prestige, which also saves them). */
    public interface Purchases {
        int points(Player player);

        /** Bought effect ids, oldest first. */
        List<String> bought(Player player);

        void buy(Player player, String id);
    }

    private Purchases purchases;

    public void purchases(Purchases purchases) {
        this.purchases = purchases;
    }

    /** From the highest customplugin.killeffect.extra.&lt;n&gt; permission; they don't add up with each other. */
    private static int rankPoints(Player player) {
        for (int points = 3; points > 0; points--) {
            if (player.hasPermission("customplugin.killeffect.extra." + points)) return points;
        }
        return 0;
    }

    private int totalPoints(Player player) {
        return rankPoints(player) + (purchases == null ? 0 : purchases.points(player));
    }

    public int pointsLeft(Player player) {
        int spent = purchases == null ? 0 : purchases.bought(player).size();
        return Math.max(0, totalPoints(player) - spent);
    }

    /** Spends a Kill Point on the effect. False if there is none left or they already have it. */
    public boolean buy(Player player, KillEffect effect) {
        if (purchases == null || canUse(player, effect) || pointsLeft(player) == 0) return false;
        purchases.buy(player, effect.id());
        return true;
    }

    public void register(KillEffect effect) {
        effects.put(effect.id().toLowerCase(Locale.ROOT), effect);
    }

    public List<KillEffect> all() {
        return List.copyOf(effects.values());
    }

    public KillEffect byId(String id) {
        return id == null ? null : effects.get(id.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether the player may use the effect: they are an operator, have its permission, or bought it. Bought effects
     * only count up to the points they still have, so losing a rank locks the newest purchases until it is back.
     */
    public boolean canUse(Player player, KillEffect effect) {
        if (player.isOp() || player.hasPermission(effect.permission())) return true;
        if (purchases == null) return false;
        int index = purchases.bought(player).indexOf(effect.id());
        return index >= 0 && index < totalPoints(player);
    }

    /** The effects this player may use, in registration order. */
    public List<KillEffect> available(Player player) {
        List<KillEffect> list = new ArrayList<>();
        for (KillEffect effect : effects.values()) {
            if (canUse(player, effect)) list.add(effect);
        }
        return list;
    }

    /** The equipped effect that plays for this player's kills, or null for none. */
    public KillEffect active(Player player) {
        KillEffect picked = byId(player.getPersistentDataContainer().get(chosenKey, PersistentDataType.STRING));
        return picked != null && canUse(player, picked) ? picked : null;
    }

    /** Saves the player's pick: an effect id or {@link #NONE}. */
    public void choose(Player player, String id) {
        player.getPersistentDataContainer().set(chosenKey, PersistentDataType.STRING, id.toLowerCase(Locale.ROOT));
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("kill-effects.enabled", true);
    }

    /** PlayerDeathEvent is an EntityDeathEvent, so this covers players and test dummies. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        if (!enabled()) return;
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof Player) && !isDummy(victim)) return;
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || !killer.isOnline()) return;

        KillEffect effect = active(killer);
        if (effect != null) effect.play(victim.getLocation(), killer, victim);
    }

    private boolean isDummy(LivingEntity entity) {
        return entity instanceof Mannequin && entity.getPersistentDataContainer().has(dummyKey, PersistentDataType.BYTE);
    }

    public void shutdown() {
        for (KillEffect effect : effects.values()) effect.shutdown();
    }
}
