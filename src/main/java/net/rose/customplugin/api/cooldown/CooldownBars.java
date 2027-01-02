package net.rose.customplugin.api.cooldown;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.ToLongFunction;

/** Ability cooldowns shown as draining boss bars. They survive relogs. */
public final class CooldownBars {

    private static final long UPDATE_TICKS = 2L;
    /** A reduction never takes a cooldown below this. */
    private static final long MIN_REDUCED_MS = 1_000L;

    /** Colour of all ability bars. */
    private static final BossBar.Color BAR_COLOR = BossBar.Color.RED;

    private final JavaPlugin plugin;
    private final Map<UUID, Map<String, Cooldown>> cooldowns;
    private final Map<UUID, Map<String, BossBar>> primed;
    /** Ability uses per player, to tell if one fired. */
    private final Map<UUID, Integer> useCounts;
    /** Reset count, so older stashes aren't restored after a reset. */
    private final Map<UUID, Integer> resetCounts;
    /** Players with bars hidden. */
    private final Set<UUID> hiddenCooldowns;
    /** Called on use; null on the shared instance. */
    private final BiConsumer<Player, String> onUse;
    /** Weapon whose cooldowns this view starts; null if none. */
    private final CustomWeapon owner;
    /** Shared by all views. */
    private final Reductions reductions;

    /** What item enchants take off cooldowns. */
    private static final class Reductions {
        private ToLongFunction<ItemStack> millisOff = item -> 0L;
        /** Per player and weapon, for cooldowns that start while the item is out of hand. */
        private final Map<UUID, Map<CustomWeapon, Long>> captured = new HashMap<>();
    }

    public CooldownBars(JavaPlugin plugin) {
        this.plugin = plugin;
        this.cooldowns = new HashMap<>();
        this.primed = new HashMap<>();
        this.useCounts = new HashMap<>();
        this.hiddenCooldowns = new HashSet<>();
        this.resetCounts = new HashMap<>();
        this.onUse = null;
        this.owner = null;
        this.reductions = new Reductions();
    }

    /** View sharing state with {@code shared}. */
    private CooldownBars(CooldownBars shared, CustomWeapon owner, BiConsumer<Player, String> onUse) {
        this.plugin = shared.plugin;
        this.cooldowns = shared.cooldowns;
        this.primed = shared.primed;
        this.useCounts = shared.useCounts;
        this.hiddenCooldowns = shared.hiddenCooldowns;
        this.resetCounts = shared.resetCounts;
        this.onUse = onUse;
        this.owner = owner;
        this.reductions = shared.reductions;
    }

    /** Returns a view that calls {@code onUse} on each use (tracks last used weapon). */
    public CooldownBars tracking(BiConsumer<Player, String> onUse) {
        return new CooldownBars(this, owner, onUse);
    }

    /** Returns a view whose cooldowns belong to {@code weapon}, so enchants on it can shorten them. */
    public CooldownBars forWeapon(CustomWeapon weapon) {
        return new CooldownBars(this, weapon, onUse);
    }

    /** Sets how many milliseconds an item takes off its cooldowns. Applies to every view. */
    public void setReduction(ToLongFunction<ItemStack> millisOff) {
        reductions.millisOff = millisOff;
    }

    /**
     * Remembers the held or worn weapon's reduction. Call before the item leaves the hand (e.g. a throw) if its
     * cooldown starts afterwards.
     */
    public void capture(Player player) {
        Long equipped = equippedReduction(player);
        if (equipped == null) return;
        reductions.captured.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>()).put(owner, equipped);
    }

    /** Best reduction among held and worn copies of the weapon, or null if there are none. */
    @Nullable
    private Long equippedReduction(Player player) {
        if (owner == null) return null;
        PlayerInventory inventory = player.getInventory();
        Long best = null;
        List<ItemStack> equipped = new ArrayList<>(Arrays.asList(inventory.getArmorContents()));
        equipped.add(inventory.getItemInMainHand());
        equipped.add(inventory.getItemInOffHand());
        for (ItemStack item : equipped) {
            if (!owner.isWeapon(item)) continue;
            long off = reductions.millisOff.applyAsLong(item);
            if (best == null || off > best) best = off;
        }
        return best;
    }

    private long shortened(Player player, long durationMs) {
        if (owner == null) return durationMs;
        Long off = equippedReduction(player);
        if (off == null) {
            off = reductions.captured.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(owner, 0L);
        }
        if (off <= 0) return durationMs;
        return Math.max(Math.min(durationMs, MIN_REDUCED_MS), durationMs - off);
    }

    /** Creative players skip cooldowns. */
    private static boolean bypasses(Player player) {
        return player.getGameMode() == GameMode.CREATIVE;
    }

    /** Starts a cooldown with a bar. */
    public void start(Player player, String id, String label, long durationMs) {
        recordUse(player);
        if (onUse != null) onUse.accept(player, id);
        if (bypasses(player) || durationMs <= 0) return; // 0 would give NaN progress
        Map<String, Cooldown> perPlayer = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());

        Cooldown previous = perPlayer.remove(id);
        if (previous != null) hide(player, previous);

        long length = shortened(player, durationMs);
        Cooldown cooldown = new Cooldown(id, label, length, System.currentTimeMillis() + length);
        perPlayer.put(id, cooldown);
        show(player, cooldown);
    }

    /** Uses so far; unchanged means an ability did nothing. */
    public int useCount(Player player) {
        return useCounts.getOrDefault(player.getUniqueId(), 0);
    }

    /** Counts a use without a cooldown. */
    public void recordUse(Player player) {
        useCounts.merge(player.getUniqueId(), 1, Integer::sum);
    }

    /** Ends a cooldown early. */
    public void cancel(Player player, String id) {
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return;
        Cooldown cooldown = perPlayer.remove(id);
        if (cooldown != null) hide(player, cooldown);
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
    }

    /** Clears all cooldowns, including stashed. Primed bars stay. */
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

    /** Milliseconds left, or 0. */
    public long remainingMillis(Player player, String id) {
        if (bypasses(player)) return 0;
        Map<String, Cooldown> perPlayer = cooldowns.get(player.getUniqueId());
        if (perPlayer == null) return 0;
        Cooldown cooldown = perPlayer.get(id);
        return cooldown == null ? 0 : Math.max(0, cooldown.endsAt - System.currentTimeMillis());
    }

    /** Cooldowns set aside by {@link #stash}. */
    public static final class Stash {
        private final List<Cooldown> held = new ArrayList<>();
        private int resetCount;
    }

    /** Removes and returns these cooldowns (used by the Mimic Wand). */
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

    /** Restores unexpired stashed cooldowns, keeping the later end if both exist. */
    public void restore(Player player, Stash stash) {
        if (stash == null || stash.resetCount != resetCounts.getOrDefault(player.getUniqueId(), 0)) return;
        long now = System.currentTimeMillis();
        Map<String, Cooldown> perPlayer = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        for (Cooldown cooldown : stash.held) {
            if (cooldown.endsAt <= now) continue;
            Cooldown running = perPlayer.get(cooldown.id);
            if (running != null && running.endsAt >= cooldown.endsAt) continue; // keep the longer one
            if (running != null) hide(player, running);
            perPlayer.put(cooldown.id, cooldown);
            show(player, cooldown);
        }
        if (perPlayer.isEmpty()) cooldowns.remove(player.getUniqueId());
    }

    /** Shows a full "ready" bar. */
    public void prime(Player player, String id, String label) {
        recordUse(player);
        if (onUse != null) onUse.accept(player, id);
        unprime(player, id);
        BossBar bar = BossBar.bossBar(Component.text(label + " - ready", NamedTextColor.WHITE), 1f,
                BAR_COLOR, BossBar.Overlay.PROGRESS);
        primed.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>()).put(id, bar);
        player.showBossBar(bar);
    }

    /** Updates a primed bar. */
    public void updatePrimed(Player player, String id, Component title, float progress) {
        Map<String, BossBar> perPlayer = primed.get(player.getUniqueId());
        if (perPlayer == null) return;
        BossBar bar = perPlayer.get(id);
        if (bar == null) return;
        bar.name(title);
        bar.progress(Math.max(0f, Math.min(1f, progress)));
    }

    /** Hides a primed bar. */
    public void unprime(Player player, String id) {
        Map<String, BossBar> perPlayer = primed.get(player.getUniqueId());
        if (perPlayer == null) return;
        BossBar bar = perPlayer.remove(id);
        if (bar != null) player.hideBossBar(bar);
        if (perPlayer.isEmpty()) primed.remove(player.getUniqueId());
    }

    /** Shows or hides bars; cooldowns keep running. */
    public void setCooldownsShown(Player player, boolean shown) {
        if (shown) hiddenCooldowns.remove(player.getUniqueId());
        else hiddenCooldowns.add(player.getUniqueId());
        for (Cooldown cooldown : cooldowns.getOrDefault(player.getUniqueId(), Map.of()).values()) {
            if (cooldown.bar == null) continue;
            if (shown) player.showBossBar(cooldown.bar);
            else player.hideBossBar(cooldown.bar);
        }
    }

    /** Hides bars (on quit). Primed bars are dropped. */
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
            // don't keep offline cooldowns forever
            long delayTicks = (latestEnd - now) / 50L + 2L;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> forgetExpired(id), delayTicks);
        }
    }

    /** Drops expired cooldowns of offline players. */
    private void forgetExpired(UUID id) {
        if (Bukkit.getPlayer(id) != null) return;
        Map<String, Cooldown> perPlayer = cooldowns.get(id);
        if (perPlayer == null) return;
        long now = System.currentTimeMillis();
        perPlayer.values().removeIf(cooldown -> cooldown.endsAt <= now);
        if (perPlayer.isEmpty()) cooldowns.remove(id);
    }

    /** Re-shows running cooldowns. */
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

    /** Hides all bars on disable. */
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
