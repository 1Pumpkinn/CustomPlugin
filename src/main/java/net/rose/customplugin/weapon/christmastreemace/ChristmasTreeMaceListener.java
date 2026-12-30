package net.rose.customplugin.weapon.christmastreemace;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerVelocityEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * F with the Christmas Tree Mace is a two step ability. The first press only picks a random gift (an ornament chain
 * for movement, a massive star for damage or a present wrapped around you for defence) and holds it. Nothing
 * happens yet: the second press of F uses the gift you got, and only then does the 120s cooldown start. The movement
 * gift needs a block to chain to, so if there isn't one in sight when you use it the gift is kept (no cooldown is
 * wasted) and you can look at a block and press F again.
 */
public final class ChristmasTreeMaceListener extends AbilityListener<ChristmasTreeMace> {

    public static final long COOLDOWN_MS = 120_000;

    private static final String GIFT_ID = "christmas_gift";

    private enum Gift {
        MOVEMENT("Ornament Chain", TextColor.color(0x55FF55)),
        DAMAGE("North Star", TextColor.color(0xFFD700)),
        DEFENSIVE("Wrapped up", TextColor.color(0xFF5555));

        private final String label;
        private final TextColor color;

        Gift(String label, TextColor color) {
            this.label = label;
            this.color = color;
        }
    }

    private final OrnamentChain ornament;
    private final StarBlast star;
    private final GiftWrap gift;
    private final PrimedAbility unwrapped;
    /** The gift each armed player rolled and has not used yet. */
    private final Map<UUID, Gift> rolled = new HashMap<>();

    public ChristmasTreeMaceListener(WeaponContext context, ChristmasTreeMace mace,
                                     OrnamentChain ornament, StarBlast star, GiftWrap gift) {
        super(context, mace);
        this.ornament = ornament;
        this.star = star;
        this.gift = gift;
        this.unwrapped = primedAbility(GIFT_ID, "Christmas Gift", COOLDOWN_MS);
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (gift.isWrapped(player)) return;

        if (unwrapped.isPrimed(player)) {
            useGift(player);
            return;
        }

        // First press: only roll the gift, it is used with the next press
        if (!unwrapped.prime(player)) return; // on cooldown: the boss bar already shows the time left
        Gift picked = Gift.values()[ThreadLocalRandom.current().nextInt(Gift.values().length)];
        rolled.put(player.getUniqueId(), picked);
        markOffhandUsed(player); // the press is spent here, so a weapon in the other hand stays out of it

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
        showOnBar(player, Component.text("You got: ", NamedTextColor.WHITE)
                .append(Component.text(picked.label, picked.color))
                .append(Component.text(" - press Offhand again to use it", NamedTextColor.WHITE)));
    }

    /** Second press: the rolled gift is opened and the cooldown starts. */
    private void useGift(Player player) {
        Gift picked = rolled.get(player.getUniqueId());
        if (picked == null) { // armed without a gift (should not happen): start over
            unwrapped.cancel(player);
            return;
        }

        Location anchor = null;
        if (picked == Gift.MOVEMENT) {
            anchor = ornament.findAnchor(player);
            if (anchor == null) { // nothing to chain to: keep the gift, no cooldown
                markOffhandUsed(player);
                showOnBar(player, Component.text("Look at a block to use ", NamedTextColor.WHITE)
                        .append(Component.text(picked.label, picked.color)));
                return;
            }
        }

        rolled.remove(player.getUniqueId());
        unwrapped.disarm(player);
        // starts the 120s cooldown, with the gift that was used named on its boss bar
        startCooldown(player, GIFT_ID, "Unwrapped " + picked.label, COOLDOWN_MS);

        switch (picked) {
            case MOVEMENT -> ornament.start(player, anchor);
            case DAMAGE -> star.fire(player);
            case DEFENSIVE -> gift.wrap(player);
        }

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.6f);
    }

    /** Writes on the gift's "ready" boss bar (the action bar is taken by the combat tag). */
    private void showOnBar(Player player, Component title) {
        cooldowns.updatePrimed(player, GIFT_ID, title, 1f);
    }

    /** A wrapped player can't be hurt by anything (and can't hurt anyone either, so the present is no weapon). */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player victim && gift.isWrapped(victim)) {
            event.setCancelled(true);
            return;
        }
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player attacker && gift.isWrapped(attacker)) {
            event.setCancelled(true);
        }
    }

    /**
     * The speed and jump locks do nothing to swimming or climbing, so a wrapped player is also put back here. On dry
     * land they can still fall; in water, lava or on a ladder they are held exactly where they are.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!gift.isWrapped(player)) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        boolean holdHeight = player.isInWater() || player.isInLava() || player.isClimbing()
                ? to.getY() != from.getY()
                : to.getY() > from.getY();
        if (to.getX() == from.getX() && to.getZ() == from.getZ() && !holdHeight) return;

        Location locked = to.clone();
        locked.setX(from.getX());
        locked.setZ(from.getZ());
        if (holdHeight) locked.setY(from.getY());
        event.setTo(locked);
    }

    /** Stops water currents, explosions and riptide from launching a wrapped player. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        if (gift.isWrapped(event.getPlayer())) event.setCancelled(true);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        rolled.remove(player.getUniqueId()); // the primed bar is already cancelled by the base class
    }

    @Override
    protected void onPlayerDeath(Player player) {
        rolled.remove(player.getUniqueId());
        gift.unwrap(player, false);
        ornament.cancel(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        rolled.remove(player.getUniqueId());
        gift.unwrap(player, false);
        ornament.cancel(player);
    }
}
