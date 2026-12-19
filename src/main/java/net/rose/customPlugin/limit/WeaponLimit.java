package net.rose.customPlugin.limit;

import net.rose.customPlugin.api.registry.DisabledWeapons;
import net.rose.customPlugin.api.registry.Legendaries;
import net.rose.customPlugin.api.registry.WeaponSettings;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The weapon limit's rules. Every custom weapon in the inventory costs weapon points by tier ({@code weapon-limit}
 * in config.yml, shown to players by /weaponpoints). Weapons are counted in the order they were picked up, oldest
 * first (see {@link PickupOrder}), and a weapon that would take the total over {@code weapon-limit.max-points} is
 * disabled. So when a player carries too much, it is the latest weapon that goes over the points that stops working,
 * and everything picked up before it keeps working.
 *
 * <p>A set of weapons (see {@code weapon-limit.sets} in config.yml, e.g. the Turtle Shell armor) costs less than its
 * pieces added up: the piece that completes the set is discounted so the whole set costs the set's points. Pieces of
 * a set count wherever they are, worn armor slots included. Every weapon in an armor slot costs points like any other,
 * and a worn weapon that the limit disables is taken off (see {@link #removeDisabledArmor}).
 *
 * <p>A player also can't use two of the same weapon: the first copy they picked up works, every later copy is
 * disabled (and costs no points). {@code weapon-limit.allow-duplicates: true} switches that off.
 *
 * <p>A weapon an admin switched off with {@code /customweapon disable} (see {@link DisabledWeapons}) is disabled for
 * everyone, whatever they carry: it costs no points, and it can't be used, worn or attack, exactly like a weapon over
 * the limit. That applies even when the limit itself is off or the player has the bypass permission.
 *
 * <p>This class only answers questions. Blocking disabled weapons is {@code WeaponLimitListener}, and telling
 * players about it is {@code WeaponLimitNotifier}.
 */
public final class WeaponLimit {

    public static final String BYPASS_PERMISSION = "customplugin.weaponlimit.bypass";

    private static final int OFFHAND_SLOT = 40;
    private static final int STORAGE_SLOTS = 36;
    /** The slots in the order their weapons are counted in: worn armor (36-39), the inventory (0-35), the offhand (40). */
    private static final int[] COUNT_ORDER = countOrder();

    private static int[] countOrder() {
        int[] order = new int[OFFHAND_SLOT + 1];
        int next = 0;
        for (int slot = STORAGE_SLOTS; slot < OFFHAND_SLOT; slot++) order[next++] = slot;
        for (int slot = 0; slot < STORAGE_SLOTS; slot++) order[next++] = slot;
        order[next] = OFFHAND_SLOT;
        return order;
    }

    /** A weapon set ({@code weapon-limit.sets.<name>}): the weapons in it and how many points the whole set costs. */
    private record WeaponSet(String name, Set<String> weapons, int points) {
    }

    private final JavaPlugin plugin;
    private final Legendaries legendaries;
    private final WeaponSettings settings;
    private final PickupOrder pickupOrder;
    private final DisabledWeapons adminDisabled;
    /** Players with a worn-armor check already queued for the next tick. */
    private final Set<UUID> queuedArmorChecks = new HashSet<>();

    public WeaponLimit(JavaPlugin plugin, Legendaries legendaries, DisabledWeapons adminDisabled) {
        this.plugin = plugin;
        this.legendaries = legendaries;
        this.adminDisabled = adminDisabled;
        this.settings = new WeaponSettings(plugin);
        this.pickupOrder = new PickupOrder(plugin);
    }

    /**
     * One weapon a player carries: what it costs, whether the limit has disabled it, and whether that is because
     * they already carry another copy ({@code duplicate}) rather than because it goes over the points, or because an
     * admin switched the weapon off ({@code adminDisabled}, see {@link #isAdminDisabled}).
     */
    public record Carried(Legendaries.WeaponInfo weapon, int slot, int cost, boolean disabled, boolean duplicate,
                          boolean adminDisabled) {
    }

    /**
     * What a player carries: points used by the active weapons, the limit, the points of everything carried (disabled
     * weapons included, so it can be over the limit), and every weapon in the order it was picked up (oldest first).
     */
    public record Summary(int used, int max, int total, List<Carried> weapons, List<SetBonus> sets) {
    }

    /**
     * A weapon set the player carries completely (and active): its pieces, what the whole set costs and what the
     * pieces would cost one by one. Listed as one entry in /weaponpoints, where the pieces are not shown separately.
     */
    public record SetBonus(String name, List<Carried> pieces, int points, int separately) {
    }

    /** Tier, points and price of every weapon, straight from config.yml ({@code weapons.<id>}). */
    public WeaponSettings settings() {
        return settings;
    }

    /** The tier a weapon is in ({@code weapons.<id>.tier}); weapons not listed use {@code weapon-limit.default-tier}. */
    public int tierOf(Legendaries.WeaponInfo weapon) {
        return settings.tier(weapon.id());
    }

    /** What a tier costs ({@code weapon-limit.tier-points.<tier>}). */
    public int pointsForTier(int tier) {
        return settings.pointsForTier(tier);
    }

    /** What one copy of the weapon costs in weapon points. */
    public int pointsOf(Legendaries.WeaponInfo weapon) {
        return settings.points(weapon.id());
    }

    /** Every tier from config.yml with its point cost, lowest tier first. */
    public Map<Integer, Integer> tiers() {
        Map<Integer, Integer> tiers = new TreeMap<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("weapon-limit.tier-points");
        if (section == null) return tiers;
        for (String key : section.getKeys(false)) {
            try {
                tiers.put(Integer.parseInt(key), Math.max(0, section.getInt(key)));
            } catch (NumberFormatException ignored) {
                plugin.getLogger().warning("Ignoring invalid tier in weapon-limit.tier-points: " + key);
            }
        }
        return tiers;
    }

    public int maxPoints() {
        return Math.max(0, plugin.getConfig().getInt("weapon-limit.max-points", 6));
    }

    /** Whether the limit is switched on at all ({@code weapon-limit.enabled}), read each time so a reload applies it. */
    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("weapon-limit.enabled", true);
    }

    /** Whether the weapon limit applies to this player at all. */
    public boolean isLimited(Player player) {
        return isEnabled() && !player.hasPermission(BYPASS_PERMISSION);
    }

    /** Whether a second copy of a weapon is disabled for this player ({@code weapon-limit.allow-duplicates}). */
    public boolean blocksDuplicates(Player player) {
        return isLimited(player) && !plugin.getConfig().getBoolean("weapon-limit.allow-duplicates", false);
    }

    /** Whether an admin switched this weapon off with {@code /customweapon disable}. */
    public boolean isAdminDisabled(Legendaries.WeaponInfo weapon) {
        return weapon != null && adminDisabled.isDisabled(weapon.id());
    }

    /** As {@link #isAdminDisabled(Legendaries.WeaponInfo)}, but also for a Mimic Wand that is currently a copy of one. */
    private boolean isAdminDisabled(ItemStack stack, Legendaries.WeaponInfo counted) {
        if (adminDisabled.all().isEmpty()) return false;
        if (isAdminDisabled(counted)) return true;
        return isAdminDisabled(legendaries.identify(stack));
    }

    /** Which custom weapon a stack is, or null. */
    public Legendaries.WeaponInfo identify(ItemStack stack) {
        return legendaries.identify(stack);
    }

    public Summary summarize(Player player) {
        boolean limited = isLimited(player);
        boolean noDuplicates = blocksDuplicates(player);
        int maxPoints = maxPoints();

        // Every weapon in COUNT_ORDER: the armor slots, then the hotbar and the rest of the inventory, then the offhand.
        // Armor slots count like any other slot: whatever custom weapon is worn costs its points and can be disabled.
        // The armor comes first so that, of two copies of a weapon, the worn one is the one that was there first: the
        // copies are handed the pickup order in this order, and a second piece picked up while wearing the first must
        // be the one that goes over the limit (or counts as the duplicate), not the one the player has on.
        List<WeaponSet> sets = sets();
        PlayerInventory inventory = player.getInventory();
        List<Carried> slotOrder = new ArrayList<>();
        List<Carried> switchedOff = new ArrayList<>(); // switched off by an admin: cost nothing, never active
        for (int slot : COUNT_ORDER) {
            ItemStack stack = inventory.getItem(slot);
            Legendaries.WeaponInfo weapon = legendaries.identifyCounted(stack); // a Mimic's copy counts as the Mimic Wand
            if (weapon == null) continue;
            if (isAdminDisabled(stack, weapon)) {
                switchedOff.add(new Carried(weapon, slot, 0, true, false, true));
                continue;
            }
            slotOrder.add(new Carried(weapon, slot, pointsOf(weapon) * Math.max(1, stack.getAmount()), false, false, false));
        }

        // Weapons count in the order they were picked up, oldest first, so whatever goes over the limit (or is a
        // second copy of a weapon already counted) is the most recent pickup.
        int[] age = pickupOrder.ages(player.getUniqueId(), slotOrder.stream().map(c -> c.weapon().id()).toList());
        List<Integer> counted = new ArrayList<>();
        for (int i = 0; i < slotOrder.size(); i++) counted.add(i);
        counted.sort(Comparator.comparingInt((Integer i) -> age[i]).thenComparingInt(i -> slotOrder.get(i).slot()));

        Set<Integer> disabledSlots = new HashSet<>();
        Set<Integer> duplicateSlots = new HashSet<>();
        Map<String, Integer> active = new HashMap<>(); // weapon id -> what it really costs (set discount applied)
        Map<String, Integer> activeSlots = new HashMap<>(); // weapon id -> the slot it is counted in
        Map<Integer, Integer> costs = new LinkedHashMap<>(); // slot -> what the weapon really costs (set discount applied)
        int used = 0;
        for (int i : counted) {
            Carried carried = slotOrder.get(i);
            String id = carried.weapon().id();
            int discount = setDiscount(sets, id, carried.cost(), active);
            int cost = Math.max(0, carried.cost() - discount);
            // The completing piece can only absorb its own cost. Whatever is left of the discount comes off the
            // set's other pieces, or the whole set would cost more than its points (4 pieces at 1 point = 3, not 2).
            int leftover = discount - carried.cost();
            if (noDuplicates && active.containsKey(id)) {
                disabledSlots.add(carried.slot());
                duplicateSlots.add(carried.slot());
            } else if (limited && used + cost > maxPoints) {
                disabledSlots.add(carried.slot());
            } else {
                used += cost;
                costs.put(carried.slot(), cost);
                active.put(id, cost);
                activeSlots.put(id, carried.slot());
                if (leftover > 0) used -= spreadDiscount(sets, id, leftover, active, activeSlots, costs);
            }
        }

        List<Carried> result = new ArrayList<>();
        for (int i : counted) {
            Carried carried = slotOrder.get(i);
            result.add(new Carried(carried.weapon(), carried.slot(), costs.getOrDefault(carried.slot(), carried.cost()),
                    disabledSlots.contains(carried.slot()), duplicateSlots.contains(carried.slot()), false));
        }
        result.addAll(switchedOff);
        int total = 0;
        for (Carried carried : slotOrder) total += costs.getOrDefault(carried.slot(), carried.cost());
        return new Summary(used, maxPoints, total, result, completeSets(sets, result));
    }

    /** The sets the player has every piece of, all of them active: one entry each, with the pieces that make it up. */
    private List<SetBonus> completeSets(List<WeaponSet> sets, List<Carried> carried) {
        List<SetBonus> complete = new ArrayList<>();
        for (WeaponSet set : sets) {
            List<Carried> pieces = new ArrayList<>();
            int separately = 0;
            for (String id : set.weapons()) {
                Carried piece = null;
                for (Carried candidate : carried) {
                    if (!candidate.disabled() && candidate.weapon().id().equals(id)) {
                        piece = candidate;
                        break;
                    }
                }
                if (piece == null) break;
                pieces.add(piece);
                separately += settings.points(id);
            }
            if (pieces.size() == set.weapons().size()) {
                complete.add(new SetBonus(set.name(), pieces, set.points(), separately));
            }
        }
        return complete;
    }

    /** Every set in {@code weapon-limit.sets}: its weapons and what the whole set costs. */
    private List<WeaponSet> sets() {
        List<WeaponSet> sets = new ArrayList<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("weapon-limit.sets");
        if (section == null) return sets;
        for (String name : section.getKeys(false)) {
            ConfigurationSection set = section.getConfigurationSection(name);
            if (set == null) continue;
            Set<String> weapons = new HashSet<>(set.getStringList("weapons"));
            if (weapons.size() < 2) continue;
            sets.add(new WeaponSet(set.getString("name", name), weapons, Math.max(0, set.getInt("points"))));
        }
        return sets;
    }

    /**
     * How many points the weapon saves because it completes a set: when every other weapon of the set is already
     * counted, the whole set costs exactly the set's points, so whatever the pieces have cost so far plus this one
     * is brought down to that (the difference comes off this piece, never below 0).
     */
    private int setDiscount(List<WeaponSet> sets, String id, int ownCost, Map<String, Integer> active) {
        for (WeaponSet set : sets) {
            if (!set.weapons().contains(id) || active.containsKey(id)) continue;
            boolean completes = true;
            int counted = ownCost;
            for (String other : set.weapons()) {
                if (other.equals(id)) continue;
                Integer cost = active.get(other);
                if (cost == null) {
                    completes = false;
                    break;
                }
                counted += cost;
            }
            if (completes) return Math.max(0, counted - set.points());
        }
        return 0;
    }

    /**
     * Takes {@code leftover} points off the other counted pieces of the set the weapon completes (their costs in
     * {@code active} and {@code costs}). Returns how many points were actually taken off.
     */
    private int spreadDiscount(List<WeaponSet> sets, String id, int leftover, Map<String, Integer> active,
                               Map<String, Integer> activeSlots, Map<Integer, Integer> costs) {
        int removed = 0;
        for (WeaponSet set : sets) {
            if (!set.weapons().contains(id)) continue;
            for (String other : set.weapons()) {
                if (leftover <= 0) break;
                if (other.equals(id)) continue;
                Integer cost = active.get(other);
                Integer slot = activeSlots.get(other);
                if (cost == null || slot == null || cost <= 0) continue;
                int take = Math.min(cost, leftover);
                active.put(other, cost - take);
                costs.put(slot, cost - take);
                leftover -= take;
                removed += take;
            }
            break;
        }
        return removed;
    }

    /** Inventory slot -> weapon, for every weapon the player carries that is disabled. */
    public Map<Integer, Carried> disabledCarried(Player player) {
        Map<Integer, Carried> disabled = new LinkedHashMap<>();
        // With the limit off only weapons an admin switched off can be disabled, so skip the work when there are none.
        if (!isEnabled() && adminDisabled.all().isEmpty()) return disabled;
        for (Carried carried : summarize(player).weapons()) {
            if (carried.disabled()) disabled.put(carried.slot(), carried);
        }
        return disabled;
    }

    /** Inventory slot -> weapon, for every weapon the player carries that is disabled. */
    public Map<Integer, Legendaries.WeaponInfo> disabledSlots(Player player) {
        Map<Integer, Legendaries.WeaponInfo> disabled = new LinkedHashMap<>();
        for (Map.Entry<Integer, Carried> entry : disabledCarried(player).entrySet()) {
            disabled.put(entry.getKey(), entry.getValue().weapon());
        }
        return disabled;
    }

    /** The weapon in that hand if it is disabled, otherwise null. */
    public Legendaries.WeaponInfo disabledIn(Player player, EquipmentSlot hand) {
        Carried carried = disabledCarriedIn(player, hand);
        return carried == null ? null : carried.weapon();
    }

    /** The weapon in that hand with the reason it is disabled (see {@link Carried#duplicate()}), otherwise null. */
    public Carried disabledCarriedIn(Player player, EquipmentSlot hand) {
        if (!isEnabled() && adminDisabled.all().isEmpty()) return null;
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) return null;
        PlayerInventory inventory = player.getInventory();
        int slot = hand == EquipmentSlot.OFF_HAND ? OFFHAND_SLOT : inventory.getHeldItemSlot();
        // Cheap exit for the common case of a hand holding something that is not a weapon.
        if (legendaries.identify(inventory.getItem(slot)) == null) return null;
        return disabledCarried(player).get(slot);
    }

    /**
     * A worn weapon that the limit has disabled would still give its vanilla armor and toughness, so it is taken off:
     * it goes into the inventory (or drops at the player's feet when that is full) and stays disabled there until
     * the player is back under the limit. Returns the weapons that were taken off.
     */
    public List<Legendaries.WeaponInfo> removeDisabledArmor(Player player) {
        List<Legendaries.WeaponInfo> removed = new ArrayList<>();
        Map<Integer, Carried> disabled = disabledCarried(player);
        if (disabled.isEmpty()) return removed;

        PlayerInventory inventory = player.getInventory();
        for (int slot = STORAGE_SLOTS; slot < OFFHAND_SLOT; slot++) {
            Carried carried = disabled.get(slot);
            if (carried == null) continue;
            ItemStack worn = inventory.getItem(slot);
            if (worn == null || worn.isEmpty()) continue;

            inventory.setItem(slot, null);
            int free = inventory.firstEmpty();
            if (free >= 0 && free < STORAGE_SLOTS) {
                inventory.setItem(free, worn);
            } else {
                var dropped = player.getWorld().dropItem(player.getLocation(), worn);
                dropped.setPickupDelay(60);
            }
            removed.add(carried.weapon());
        }
        if (!removed.isEmpty()) player.updateInventory();
        return removed;
    }

    /**
     * Checks the player's worn armor on the next tick (the equip has gone through by then) and takes off anything
     * the limit has disabled. A burst of equip events queues just one check.
     */
    public void checkArmorSoon(Player player) {
        if (!queuedArmorChecks.add(player.getUniqueId())) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            queuedArmorChecks.remove(player.getUniqueId());
            if (!player.isOnline()) return;
            for (Legendaries.WeaponInfo weapon : removeDisabledArmor(player)) {
                player.sendActionBar(net.kyori.adventure.text.Component.text(weapon.name()
                        + (isAdminDisabled(weapon) ? " can't be worn: it is disabled" : " can't be worn: weapon limit reached"),
                        net.kyori.adventure.text.format.NamedTextColor.RED));
            }
        });
    }

    /** The player left: their pickup order is remembered for a while, then dropped. */
    public void onQuit(UUID player) {
        pickupOrder.forgetLater(player);
    }

    public void shutdown() {
        pickupOrder.clear();
        queuedArmorChecks.clear();
    }
}
