package net.rose.customplugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /testdummy [armor set] [items...]: spawns a test mannequin.
 * /testdummy remove [all]: removes the nearest or all loaded.
 *
 * <p>Items go where they're worn, else main hand then offhand. Dummies aren't saved and drop nothing.
 */
public final class TestDummyCommand implements CommandExecutor, TabCompleter, Listener {

    /** Set name -> item prefix. */
    private static final Map<String, String> ARMOR_SETS = Map.of(
            "leather", "LEATHER", "chainmail", "CHAINMAIL", "copper", "COPPER", "iron", "IRON",
            "gold", "GOLDEN", "diamond", "DIAMOND", "netherite", "NETHERITE");

    /** Marks test dummies. */
    public static final String DUMMY_KEY = "test_dummy";

    private static final double SPAWN_DISTANCE = 3.0;
    private static final double REMOVE_RADIUS = 10.0;

    private final WeaponRegistry weapons;
    private final NamespacedKey dummyKey;

    public TestDummyCommand(JavaPlugin plugin, WeaponRegistry weapons) {
        this.weapons = weapons;
        this.dummyKey = new NamespacedKey(plugin, DUMMY_KEY);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can use this.", NamedTextColor.RED));
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("remove")) {
            remove(player, args.length > 1 && args[1].equalsIgnoreCase("all"));
            return true;
        }
        spawn(player, args);
        return true;
    }

    private void spawn(Player player, String[] args) {
        Map<EquipmentSlot, ItemStack> gear = new EnumMap<>(EquipmentSlot.class);

        // sets first, so named pieces override
        for (String arg : args) {
            String prefix = ARMOR_SETS.get(arg.toLowerCase(Locale.ROOT));
            if (prefix == null) continue;
            gear.put(EquipmentSlot.HEAD, new ItemStack(Material.valueOf(prefix + "_HELMET")));
            gear.put(EquipmentSlot.CHEST, new ItemStack(Material.valueOf(prefix + "_CHESTPLATE")));
            gear.put(EquipmentSlot.LEGS, new ItemStack(Material.valueOf(prefix + "_LEGGINGS")));
            gear.put(EquipmentSlot.FEET, new ItemStack(Material.valueOf(prefix + "_BOOTS")));
        }
        gear.values().forEach(TestDummyCommand::enchantArmor);

        for (String arg : args) {
            if (ARMOR_SETS.containsKey(arg.toLowerCase(Locale.ROOT))) continue;
            ItemStack item = itemFor(arg);
            if (item == null) {
                player.sendMessage(Component.text("Unknown weapon or item: " + arg, NamedTextColor.RED));
                return; // don't spawn on a typo
            }
            if (!weapons.has(arg)) enchantArmor(item);
            EquipmentSlot slot = slotOf(item);
            if (slot == EquipmentSlot.HAND && gear.containsKey(EquipmentSlot.HAND)) slot = EquipmentSlot.OFF_HAND;
            gear.put(slot, item);
        }

        Location at = spotInFrontOf(player);
        Mannequin dummy = player.getWorld().spawn(at, Mannequin.class, mannequin -> {
            mannequin.setPersistent(false);
            mannequin.customName(Component.text("Test Dummy", NamedTextColor.YELLOW));
            mannequin.setCustomNameVisible(true);
            mannequin.getPersistentDataContainer().set(dummyKey, PersistentDataType.BYTE, (byte) 1);
            EntityEquipment equipment = mannequin.getEquipment();
            gear.forEach(equipment::setItem);
        });

        player.sendMessage(Component.text("Spawned a test dummy.", NamedTextColor.GREEN));
        if (AbilityZone.contains(dummy)) {
            player.sendMessage(Component.text("It is in the spawn zone, where abilities are off.", NamedTextColor.YELLOW));
        }
    }

    /** Enchants vanilla diamond and netherite armor. */
    private static void enchantArmor(ItemStack item) {
        String type = item.getType().name();
        if (!type.startsWith("DIAMOND_") && !type.startsWith("NETHERITE_")) return;
        if (!type.endsWith("_HELMET") && !type.endsWith("_CHESTPLATE")
                && !type.endsWith("_LEGGINGS") && !type.endsWith("_BOOTS")) return;
        item.addEnchantment(Enchantment.PROTECTION, 4);
        item.addEnchantment(Enchantment.UNBREAKING, 3);
        item.addEnchantment(Enchantment.MENDING, 1);
    }

    /** Custom item, vanilla item or null. */
    private ItemStack itemFor(String name) {
        if (weapons.has(name)) return weapons.create(name);
        Material material = Material.matchMaterial(name);
        return material == null || !material.isItem() || material.isAir() ? null : new ItemStack(material);
    }

    /** Slot the item is worn in. */
    private static EquipmentSlot slotOf(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasEquippable()) return meta.getEquippable().getSlot();
        return item.getType().getEquipmentSlot();
    }

    /** In front of the player, or on them if blocked. */
    private static Location spotInFrontOf(Player player) {
        Location here = player.getLocation();
        Vector ahead = here.getDirection().setY(0);
        if (ahead.lengthSquared() < 1.0E-4) ahead = new Vector(0, 0, 1);
        Location spot = here.clone().add(ahead.normalize().multiply(SPAWN_DISTANCE));
        if (!spot.getBlock().isPassable() || !spot.clone().add(0, 1, 0).getBlock().isPassable()) spot = here.clone();
        spot.setYaw(here.getYaw() + 180f);
        spot.setPitch(0f);
        return spot;
    }

    private void remove(Player player, boolean all) {
        List<Mannequin> dummies = new ArrayList<>();
        if (all) {
            for (World world : player.getServer().getWorlds()) {
                for (Mannequin mannequin : world.getEntitiesByClass(Mannequin.class)) {
                    if (isDummy(mannequin)) dummies.add(mannequin);
                }
            }
        } else {
            Mannequin nearest = null;
            double best = REMOVE_RADIUS * REMOVE_RADIUS;
            for (Mannequin mannequin : player.getWorld().getEntitiesByClass(Mannequin.class)) {
                if (!isDummy(mannequin)) continue;
                double distance = mannequin.getLocation().distanceSquared(player.getLocation());
                if (distance <= best) {
                    best = distance;
                    nearest = mannequin;
                }
            }
            if (nearest != null) dummies.add(nearest);
        }
        dummies.forEach(Mannequin::remove);
        player.sendMessage(Component.text("Removed " + dummies.size() + " test dummies.", NamedTextColor.GREEN));
    }

    /** Only our dummies. */
    private boolean isDummy(Mannequin mannequin) {
        return mannequin.getPersistentDataContainer().has(dummyKey, PersistentDataType.BYTE);
    }

    /** No drops, so gear can't be duplicated. */
    @EventHandler
    public void onDummyDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Mannequin mannequin && isDummy(mannequin)) event.getDrops().clear();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 0) return out;
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            if ("all".startsWith(prefix)) out.add("all");
            return out;
        }
        if (args.length == 1 && "remove".startsWith(prefix)) out.add("remove");
        for (String set : ARMOR_SETS.keySet()) {
            if (set.startsWith(prefix)) out.add(set);
        }
        for (String id : weapons.ids()) {
            if (id.startsWith(prefix)) out.add(id);
        }
        // vanilla items only after a few letters
        if (prefix.length() >= 3) {
            for (Material material : Material.values()) {
                String name = material.name().toLowerCase(Locale.ROOT);
                if (material.isItem() && name.startsWith(prefix)) out.add(name);
            }
        }
        return out;
    }
}
