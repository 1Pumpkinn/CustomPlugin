package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** A fountain of gold that can't be picked up (the coins are item displays, not items). */
public final class JackpotEffect extends AnimatedEffect {

    private static final int COINS = 24;
    private static final int DURATION_TICKS = 30;
    private static final double GRAVITY = 0.025;

    public JackpotEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "jackpot";
    }

    @Override
    public String displayName() {
        return "MONNAAYYY";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone().add(0, 0.8, 0);
        base.setYaw(0f);
        base.setPitch(0f);
        world.playSound(base, Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.8f);
        if (full()) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        ItemStack gold = new ItemStack(Material.GOLD_NUGGET);
        List<Entity> coins = new ArrayList<>();
        List<Vector> velocities = new ArrayList<>();
        for (int i = 0; i < COINS; i++) {
            coins.add(world.spawn(base, ItemDisplay.class, d -> {
                prepare(d);
                d.setItemStack(gold);
                d.setBillboard(ItemDisplay.Billboard.CENTER);
                d.setTeleportDuration(1);
            }));
            velocities.add(new Vector(random.nextDouble(-0.12, 0.12), random.nextDouble(0.2, 0.4),
                    random.nextDouble(-0.12, 0.12)));
        }

        animate(base, DURATION_TICKS, coins, ticks -> {
            for (int i = 0; i < coins.size(); i++) {
                Vector velocity = velocities.get(i);
                coins.get(i).teleport(coins.get(i).getLocation().add(velocity));
                velocity.setY(velocity.getY() - GRAVITY);
            }
            if (ticks % 4 == 0) world.playSound(base, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.4f, 1.6f);
        });
    }
}
