package net.rose.customPlugin.weapon.christmastreemace;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * F with the Christmas Tree Mace unwraps a random gift: an ornament chain (movement), a massive star (damage) or a
 * present wrapped around you (defensive). One shared 120s cooldown. The movement gift needs a block to chain to, so
 * it is left out of the draw when there isn't one in sight (no cooldown is wasted on a gift that can't open).
 */
public final class ChristmasTreeMaceListener extends AbilityListener<ChristmasTreeMace> {

    public static final long COOLDOWN_MS = 120_000;

    private static final String GIFT_ID = "christmas_gift";

    private enum Gift {
        MOVEMENT("Ornament Chain", TextColor.color(0x55FF55)),
        DAMAGE("Star Blast", TextColor.color(0xFFD700)),
        DEFENSIVE("Gift Wrap", TextColor.color(0xFF5555));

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

    public ChristmasTreeMaceListener(WeaponContext context, ChristmasTreeMace mace,
                                     OrnamentChain ornament, StarBlast star, GiftWrap gift) {
        super(context, mace);
        this.ornament = ornament;
        this.star = star;
        this.gift = gift;
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, GIFT_ID)) return; // the boss bar already shows the time left
        if (gift.isWrapped(player)) return;

        Location anchor = ornament.findAnchor(player);
        List<Gift> options = new ArrayList<>(List.of(Gift.DAMAGE, Gift.DEFENSIVE));
        if (anchor != null) options.add(Gift.MOVEMENT);
        Gift picked = options.get(ThreadLocalRandom.current().nextInt(options.size()));

        switch (picked) {
            case MOVEMENT -> ornament.start(player, anchor);
            case DAMAGE -> star.fire(player);
            case DEFENSIVE -> gift.wrap(player);
        }

        startCooldown(player, GIFT_ID, "Christmas Gift", COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
        player.sendActionBar(Component.text("You unwrapped: ", NamedTextColor.GRAY)
                .append(Component.text(picked.label, picked.color)));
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

    @Override
    protected void onPlayerDeath(Player player) {
        gift.unwrap(player, false);
        ornament.cancel(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        gift.unwrap(player, false);
        ornament.cancel(player);
    }
}
