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
 * pick which of theirs to use with /killeffect (saved on the player, so it survives restarts). Until they pick, the
 * first one they have permission for is used. Turn the whole thing off with {@code kill-effects.enabled} in config.yml.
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

    public void register(KillEffect effect) {
        effects.put(effect.id().toLowerCase(Locale.ROOT), effect);
    }

    public List<KillEffect> all() {
        return List.copyOf(effects.values());
    }

    public KillEffect byId(String id) {
        return id == null ? null : effects.get(id.toLowerCase(Locale.ROOT));
    }

    /** Whether the player may use the effect: they have its permission, or they are an operator. */
    public boolean canUse(Player player, KillEffect effect) {
        return player.isOp() || player.hasPermission(effect.permission());
    }

    /** The effects this player may use, in registration order. */
    public List<KillEffect> available(Player player) {
        List<KillEffect> list = new ArrayList<>();
        for (KillEffect effect : effects.values()) {
            if (canUse(player, effect)) list.add(effect);
        }
        return list;
    }

    /** The effect that plays for this player's kills, or null for none. */
    public KillEffect active(Player player) {
        String chosen = player.getPersistentDataContainer().get(chosenKey, PersistentDataType.STRING);
        if (NONE.equals(chosen)) return null;

        KillEffect picked = byId(chosen);
        if (picked != null && canUse(player, picked)) return picked;

        // Nothing picked (or they lost the permission for it): the first one they are allowed.
        List<KillEffect> available = available(player);
        return available.isEmpty() ? null : available.get(0);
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
