package net.rose.customplugin.api.damage;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.Bukkit;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Weapon death messages for ability kills (vanilla would show a raw translation key). Call {@link #mark} before
 * damaging; each weapon declares its messages.
 */
public final class DeathMessages implements Listener {

    private static final long MARK_WINDOW_MS = 1_000;
    /** Prune stale marks above this size. */
    private static final int MARK_PRUNE_SIZE = 64;

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private static final String GENERIC = "<victim> was killed by <killer> using <weapon>";

    /** Raw vanilla keys to replace. */
    private static final Set<String> RAW_KEYS = Set.of(
            "death.attack.magic.item",
            "death.attack.drown.item",
            "death.attack.freeze.item",
            "death.attack.lightningBolt.item",
            "death.attack.lightning_bolt.item");

    private record Mark(UUID killer, String weapon, long at) {
    }

    private record Style(String name, TextColor color, List<String> templates) {
    }

    /** Name, color and messages per weapon. */
    private final Map<String, Style> styles = new HashMap<>();

    private final Map<UUID, Mark> marks = new HashMap<>();
    /** Wither marks; {@code at} is when it ends. */
    private final Map<UUID, Mark> witherMarks = new HashMap<>();

    /**
     * Adds a weapon's messages. Templates use {@code <victim>}, {@code <killer>}, {@code <weapon>}; none means the
     * generic message.
     */
    public void register(String weaponKey, String name, TextColor color, List<String> templates) {
        styles.put(weaponKey, new Style(name, color, List.copyOf(templates)));
    }

    /** Call before dealing ability damage. */
    public void mark(LivingEntity victim, Player killer, CustomWeapon weapon) {
        mark(victim, killer, weapon.key().getKey());
    }

    /** Call before dealing ability damage (players only). */
    public void mark(LivingEntity victim, Player killer, String weapon) {
        if (!(victim instanceof Player)) return;
        long now = System.currentTimeMillis();
        if (marks.size() > MARK_PRUNE_SIZE) {
            marks.values().removeIf(mark -> now - mark.at() > MARK_WINDOW_MS);
        }
        marks.put(victim.getUniqueId(), new Mark(killer.getUniqueId(), weapon, now));
    }

    /** Call when applying Wither. */
    public void markWither(LivingEntity victim, Player killer, String weapon, int ticks) {
        if (!(victim instanceof Player)) return;
        witherMarks.put(victim.getUniqueId(),
                new Mark(killer.getUniqueId(), weapon, System.currentTimeMillis() + ticks * 50L));
    }

    /** Weapon key behind this kill, or null. Call during death. */
    public String markedWeapon(Player victim, Player killer) {
        long now = System.currentTimeMillis();
        Mark mark = marks.get(victim.getUniqueId());
        if (mark != null && mark.killer().equals(killer.getUniqueId()) && now - mark.at() <= MARK_WINDOW_MS) {
            return mark.weapon();
        }
        Mark wither = witherMarks.get(victim.getUniqueId());
        EntityDamageEvent last = victim.getLastDamageCause();
        if (wither != null && wither.killer().equals(killer.getUniqueId()) && now <= wither.at()
                && last != null && last.getDamageSource().getDamageType() == DamageType.WITHER) {
            return wither.weapon();
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Mark mark = marks.remove(victim.getUniqueId());
        Entity cause = event.getDamageSource().getCausingEntity();

        Mark wither = witherMarks.remove(victim.getUniqueId());
        Player credited = victim.getKiller();
        if (wither != null && credited != null && credited.getUniqueId().equals(wither.killer())
                && event.getDamageSource().getDamageType() == DamageType.WITHER
                && System.currentTimeMillis() <= wither.at()) {
            event.deathMessage(forWeapon(victim, credited, wither.weapon()));
            return;
        }

        if (mark != null
                && System.currentTimeMillis() - mark.at() <= MARK_WINDOW_MS
                && cause != null
                && cause.getUniqueId().equals(mark.killer())
                && Bukkit.getPlayer(mark.killer()) != null) {
            event.deathMessage(forWeapon(victim, Bukkit.getPlayer(mark.killer()), mark.weapon()));
            return;
        }

        if (event.deathMessage() instanceof TranslatableComponent translatable
                && RAW_KEYS.contains(translatable.key())
                && cause instanceof Player killer) {
            event.deathMessage(MINI.deserialize(GENERIC,
                    Placeholder.component("victim", victim.name()),
                    Placeholder.component("killer", killer.name()),
                    Placeholder.component("weapon", killer.getInventory().getItemInMainHand().effectiveName())));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        marks.remove(event.getPlayer().getUniqueId());
        witherMarks.remove(event.getPlayer().getUniqueId());
    }

    private Component forWeapon(Player victim, Player killer, String weapon) {
        Style style = styles.get(weapon);
        String template = GENERIC;
        Component weaponName = Component.text(weapon);
        if (style != null) {
            if (!style.templates().isEmpty()) {
                template = style.templates().get(ThreadLocalRandom.current().nextInt(style.templates().size()));
            }
            weaponName = Component.text(style.name(), style.color());
        }
        return MINI.deserialize(template,
                Placeholder.component("victim", victim.name()),
                Placeholder.component("killer", killer.name()),
                Placeholder.component("weapon", weaponName));
    }
}
