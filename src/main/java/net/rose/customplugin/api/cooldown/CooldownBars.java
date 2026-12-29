package net.rose.customplugin.api.cooldown;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Tracks per-player ability cooldowns and shows each active one as a boss bar
 * that drains while the cooldown runs. Cooldowns survive relog; the bar is
 * hidden on quit and restored on join.
 */
public final class CooldownBars {

    private static final long UPDATE_TICKS = 2L;

    /** Every ability boss bar (cooldown and "ready") is this colour. */
    private static final BossBar.Color BAR_COLOR = BossBar.Color.RED;

    private final JavaPlugin plugin;
    private final Map<UUID, Map<String, Cooldown>> cooldowns;
    private final Map<UUID, Map<String, BossBar>> primed;
    /** Counts every cooldown started or ability primed per player, so callers can tell whether an ability fired. */
    private final Map<UUID, Integer> useCounts;
    /** How many times each player's cooldowns have been reset, so an older stash is not put back after a reset. */
    private final Map<UUID, Integer> resetCounts;
    /** Players who turned cooldown bars off in /settings. */
    private final Set<UUID> hiddenCooldowns;
    /** Told whenever a cooldown starts or an ability is primed through this instance; null on the shared one. */
    private final BiConsumer<Player, String> onUse;

    public CooldownBars(JavaPlugin plugin) {
        this.plugin = plugin;
        this.cooldowns = new HashMap<>();
        this.primed = new HashMap<>();
        this.useCounts = new HashMap<>();
        this.hiddenCooldowns = new HashSet<>();
        this.resetCounts = new HashMap<>();
        this.onUse = null;
    }

    /** A view that shares every cooldown with {@code shared} and also tells {@code onUse} when one is started. */
    private CooldownBars(CooldownBars shared, BiConsumer<Player, String> onUse) {
        this.plugin = shared.plugin;
        this.cooldowns = shared.cooldowns;
        this.primed = shared.primed;
        this.useCounts = shared.useCounts;
        this.hiddenCooldowns = shared.hiddenCooldowns;
        this.resetCounts = shared.resetCounts;
        this.onUse = onUse;
    }

    /**
     * The same cooldowns, but {@code onUse} is called with the player and the cooldown id each time an ability starts
     * a cooldown or is primed through the returned instance. Each weapon's listener gets one, which is how the plugin knows which
     * weapon a player used last (see LastUsedWeapons).
     */
    public CooldownBars tracking(BiConsumer<Player, String> onUse) {
        return new CooldownBars(this, onUse);
    }

    /** Creative players bypass every ability cooldown: nothing is ever put on cooldown for them. */
    private static boolean bypasses(Player player) {
        return player.getGameMode() == GameMode.CREATIVE;
    }

    /** Starts (or restarts) a cooldown and shows its boss bar. Creative players never get one. */
    public void start(Player player, String id, String label, long durationMs) {
        recordUse(player);
        if (onUse != null) onUse.accept(player, id);
        if (bypasses(player) || durationMs <= 0) return; // nothing to wait for (and 0 would make the bar's progress NaN)
        Map<String, Cooldown> perPlayer = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());

        Cooldown previous = perPlayer.remove(id);
        if (previous != null) hide(player, previous);

        Cooldown cooldown = new Cooldown(id, label, durationMs, System.currentTimeMillis() + durationMs);
        perPlayer.put(id, cooldown);
        show(player, cooldown);
    }

    /**
     * How many cooldowns were started or abilities primed for this player so far (creative players included, even
     * though they get no bar). If it is the same before and after an ability ran, the ability did nothing.
     */
    public int useCount(Player player) {
        return useCounts.getOrDefault(player.getUniqueId(), 0);
    }

    /** Counts as "an ability was used" without starting a cooldown (e.g. a key press spent on something else). */
    public void recordUse(Player player) {
        useCounts.merge(player.getUniqueId(), 1, Integer::sum);
    }

    /** Ends a running cooldown early and hides its bar, without counting as an ability use. Does nothing if it isn't running. */
    public void cancel(Player player, String id) {
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return;
        Cooldown cooldown = perPlayer.remove(id);
        if (cooldown != null) hide(player, cooldown);
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
    }

    /**
     * Ends every cooldown the player has, including ones stashed by the Mimic Wand. Primed bars stay, since those
     * abilities are waiting to be used rather than cooling down.
     */
    public void reset(Player player) {
        resetCounts.merge(player.getUniqueId(), 1, Integer::sum);
        Map<String, Cooldown> perPlayer = cooldowns.remove(player.getUniqueId());
        if (perPlayer == null) return;
        for (Cooldown cooldown : perPlayer.values()) {
            hide(player, cooldown);
        }
    }

    public boolean isOnCooldown(Player player, String id) {
        if (bypasses(player)) return false;
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return false;
        Cooldown cooldown = perPlayer.get(id);
        return cooldown != null && cooldown.endsAt > System.currentTimeMillis();
    }

    /** Milliseconds left on the cooldown, or 0 if it isn't running. */
    public long remainingMillis(Player player, String id) {
        if (bypasses(player)) return 0;
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return 0;
        Cooldown cooldown = perPlayer.get(id);
        return cooldown == null ? 0 : Math.max(0, cooldown.endsAt - System.currentTimeMillis());
    }

    /** Cooldowns taken off a player for a while by {@link #stash}, to be put back by {@link #restore}. */
    public static final class Stash {
        private final List<Cooldown> held = new ArrayList<>();
        private int resetCount;
    }

    /**
     * Takes the running cooldowns with these ids off the player (their bars are hidden) so the ids start clean, and
     * returns them for {@link #restore}. Used by the Mimic Wand so a copied weapon neither inherits nor spends the
     * cooldowns of the real one.
     */
    public Stash stash(Player player, Collection<String> ids) {
        Stash stash = new Stash();
        stash.resetCount = resetCounts.getOrDefault(player.getUniqueId(), 0);
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return stash;
        for (String id : ids) {
            Cooldown cooldown = perPlayer.remove(id);
            if (cooldown == null) continue;
            hide(player, cooldown);
            stash.held.add(cooldown);
        }
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
        return stash;
    }

    /**
     * Puts back the stashed cooldowns that have not run out yet, with their bars. Cooldowns the copy started in the
     * meantime are left running (the copy's ability keeps its own cooldown after the copy turns back); where the
     * same id is running in both places, the one that ends later wins.
     */
    public void restore(Player player, Stash stash) {
        if (stash == null || stash.resetCount != resetCounts.getOrDefault(player.getUniqueId(), 0)) return;
        long now = System.currentTimeMillis();
        Map<String, Cooldown> perPlayer = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        for (Cooldown cooldown : stash.held) {
            if (cooldown.endsAt <= now) continue;
            Cooldown running = perPlayer.get(cooldown.id);
            if (running != null && running.endsAt >= cooldown.endsAt) continue; // the copy's is longer: keep it
            if (running != null) hide(player, running);
            perPlayer.put(cooldown.id, cooldown);
            show(player, cooldown);
        }
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
    }

    /** Shows a full "ready" boss bar for an ability that is primed and waiting to be used. */
    public void prime(Player player, String id, String label) {
        recordUse(player);
        if (onUse != null) onUse.accept(player, id);
        unprime(player, id);
        BossBar bar = BossBar.bossBar(Component.text(label + " - ready", NamedTextColor.WHITE), 1f,
                BAR_COLOR, BossBar.Overlay.PROGRESS);
        primed.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>()).put(id, bar);
        player.showBossBar(bar);
    }

    /** Changes the text and fill of a primed bar, e.g. to count down uses left. Does nothing if it isn't showing. */
    public void updatePrimed(Player player, String id, Component title, float progress) {
        Map<String, BossBar> perPlayer = primed.get(player.getUniqueId());
        if (perPlayer == null) return;
        BossBar bar = perPlayer.get(id);
        if (bar == null) return;
        bar.name(title);
        bar.progress(Math.max(0f, Math.min(1f, progress)));
    }

    /** Hides the primed bar once the ability has been used (or lost). */
    public void unprime(Player player, String id) {
        Map<String, BossBar> perPlayer = primed.get(player.getUniqueId());
        if (perPlayer == null) return;
        BossBar bar = perPlayer.remove(id);
        if (bar != null) player.hideBossBar(bar);
        if (perPlayer.isEmpty()) primed.remove(player.getUniqueId());
    }

    /** Shows or hides the player's cooldown bars. The cooldowns themselves keep running either way. */
    public void setCooldownsShown(Player player, boolean shown) {
        if (shown) hiddenCooldowns.remove(player.getUniqueId());
        else hiddenCooldowns.add(player.getUniqueId());
        for (Cooldown cooldown : cooldowns.getOrDefault(player.getUniqueId(), Map.of()).values()) {
            if (cooldown.bar == null) continue;
            if (shown) player.showBossBar(cooldown.bar);
            else player.hideBossBar(cooldown.bar);
        }
    }

    /** Hides all of the player's bars (e.g. on quit) but keeps the cooldowns running. Primed bars are dropped. */
    public void hideAll(Player player) {
        useCounts.remove(player.getUniqueId());
        UUID id = player.getUniqueId();
        Map<String, BossBar> primedBars = primed.remove(id);
        if (primedBars != null) {
            for (BossBar bar : primedBars.values()) {
                player.hideBossBar(bar);
            }
        }
        Map<String, Cooldown> perPlayer = cooldowns.get(id);
        if (perPlayer == null) return;

        long now = System.currentTimeMillis();
        long latestEnd = now;
        Iterator<Cooldown> it = perPlayer.values().iterator();
        while (it.hasNext()) {
            Cooldown cooldown = it.next();
            hide(player, cooldown);
            if (cooldown.endsAt <= now) {
                it.remove();
            } else {
                latestEnd = Math.max(latestEnd, cooldown.endsAt);
            }
        }

        if (perPlayer.isEmpty()) {
            cooldowns.remove(id);
        } else if (plugin.isEnabled()) {
            // Running cooldowns survive a relog, but a player who never comes back must not keep them forever.
            long delayTicks = (latestEnd - now) / 50L + 2L;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> forgetExpired(id), delayTicks);
        }
    }

    /** Drops the finished cooldowns of a player who is still offline. */
    private void forgetExpired(UUID id) {
        if (Bukkit.getPlayer(id) != null) return;
        Map<String, Cooldown> perPlayer = cooldowns.get(id);
        if (perPlayer == null) return;
        long now = System.currentTimeMillis();
        perPlayer.values().removeIf(cooldown -> cooldown.endsAt <= now);
        if (perPlayer.isEmpty()) cooldowns.remove(id);
    }

    /** Re-shows bars for any cooldowns that are still running (e.g. on join). */
    public void resume(Player player) {
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return;

        long now = System.currentTimeMillis();
        Iterator<Cooldown> it = perPlayer.values().iterator();
        while (it.hasNext()) {
            Cooldown cooldown = it.next();
            if (cooldown.endsAt <= now) {
                it.remove();
            } else {
                show(player, cooldown);
            }
        }
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
    }

    /** Hides every bar for online players; call from onDisable. */
    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            hideAll(player);
        }
    }

    private void show(Player player, Cooldown cooldown) {
        hide(player, cooldown);

        long remaining = Math.max(0, cooldown.endsAt - System.currentTimeMillis());
        cooldown.bar = BossBar.bossBar(title(cooldown, remaining), progress(cooldown, remaining),
                BAR_COLOR, BossBar.Overlay.PROGRESS);
        if (!hiddenCooldowns.contains(player.getUniqueId())) player.showBossBar(cooldown.bar);

        cooldown.task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    hide(player, cooldown);
                    return;
                }

                long left = cooldown.endsAt - System.currentTimeMillis();
                if (left <= 0) {
                    finish(player, cooldown);
                    return;
                }
                cooldown.bar.name(title(cooldown, left));
                cooldown.bar.progress(progress(cooldown, left));
            }
        }.runTaskTimer(plugin, UPDATE_TICKS, UPDATE_TICKS);
    }

    private void hide(Player player, Cooldown cooldown) {
        if (cooldown.task != null) {
            cooldown.task.cancel();
            cooldown.task = null;
        }
        if (cooldown.bar != null) {
            player.hideBossBar(cooldown.bar);
            cooldown.bar = null;
        }
    }

    private void finish(Player player, Cooldown cooldown) {
        hide(player, cooldown);
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return;
        perPlayer.remove(cooldown.id);
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
    }

    private static Component title(Cooldown cooldown, long remainingMs) {
        long seconds = (remainingMs + 999) / 1000;
        return Component.text(cooldown.label + " - " + seconds + "s", NamedTextColor.WHITE);
    }

    private static float progress(Cooldown cooldown, long remainingMs) {
        return Math.max(0f, Math.min(1f, (float) remainingMs / cooldown.totalMs));
    }

    private static final class Cooldown {
        private final String id;
        private final String label;
        private final long totalMs;
        private final long endsAt;
        private BossBar bar;
        private BukkitTask task;

        private Cooldown(String id, String label, long totalMs, long endsAt) {
            this.id = id;
            this.label = label;
            this.totalMs = totalMs;
            this.endsAt = endsAt;
        }
    }
}
