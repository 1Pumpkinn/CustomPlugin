package net.rose.customplugin.feature.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.feature.crate.animation.CrateAnimation;
import net.rose.customplugin.feature.crate.animation.CrateAnimations;
import net.rose.customplugin.feature.crate.animation.DisplayAnimation;
import net.rose.customplugin.feature.crate.animation.DisplayStage;
import net.rose.customplugin.feature.crate.animation.GuiAnimation;
import net.rose.customplugin.util.ColorText;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * The reward preview screen (every reward with its chance, paged) and the opening animation, either a screen or items
 * above the crate (which one is up to the crate, see {@link CrateAnimation}). The prize is picked before the spin
 * starts, so closing the screen or walking off early, quitting or a restart never loses it: it is handed over at once.
 */
public final class CrateOpener implements Listener {

    private static final int PAGE_SIZE = 45;

    /** The preview: what its buttons do. */
    private static final class PreviewScreen implements InventoryHolder {
        private final Map<Integer, Runnable> buttons = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** The spinning screen of one opening. */
    private static final class SpinScreen implements InventoryHolder {
        private Spin spin;
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Spin {
        private final Player player;
        private final Crate crate;
        private final CrateReward winner;
        private final IntConsumer render;  // draws one step, on the screen or above the crate
        private final int steps;
        private final int opens;           // how many times this player has now opened this crate
        private final boolean guaranteed;  // the prize is a guaranteed reward, not a roll
        private final Location crateLocation; // may be null
        private Inventory inventory;       // null for an opening above the crate
        private boolean toClaims;          // the player died: the prize must not go into the dying inventory
        private int step;
        private BukkitTask task;
        private boolean done;

        private Spin(Player player, Crate crate, CrateReward winner, IntConsumer render, int steps, int opens,
                     boolean guaranteed, Location crateLocation) {
            this.player = player;
            this.crate = crate;
            this.winner = winner;
            this.render = render;
            this.steps = steps;
            this.opens = opens;
            this.guaranteed = guaranteed;
            this.crateLocation = crateLocation;
        }
    }

    private final JavaPlugin plugin;
    private final CrateManager crates;
    private final Map<UUID, Spin> spins = new HashMap<>();
    /** Display openings still in the world, spinning or showing their prize. */
    private final Map<UUID, Stage> stages = new HashMap<>();

    /** Walking further than this from the crate ends a display opening at once. */
    private static final double MAX_DISTANCE = 16;

    private record Stage(Player player, DisplayStage display, BlockPos crate) {
    }

    public CrateOpener(JavaPlugin plugin, CrateManager crates) {
        this.plugin = plugin;
        this.crates = crates;
    }

    public void preview(Player player, Crate crate) {
        preview(player, crate, 0);
    }

    private void preview(Player player, Crate crate, int requested) {
        List<CrateReward> rewards = crate.view();
        int pages = Math.max(1, (rewards.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requested, pages - 1));

        PreviewScreen screen = new PreviewScreen();
        screen.inventory = Bukkit.createInventory(screen, 54,
                ColorText.parse(crate.name()).append(Component.text(" Rewards", NamedTextColor.DARK_GRAY)));

        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = page * PAGE_SIZE + slot;
            if (index >= rewards.size()) break;
            CrateReward reward = rewards.get(index);
            screen.inventory.setItem(slot, withChance(reward.item(), crate.rarityOf(reward), crate.chancePercent(reward)));
        }

        ItemStack filler = named(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "));
        for (int slot = PAGE_SIZE; slot < 54; slot++) screen.inventory.setItem(slot, filler);

        if (page > 0) {
            screen.inventory.setItem(45, named(Material.ARROW, Component.text("Previous page", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false)));
            screen.buttons.put(45, () -> preview(player, crate, page - 1));
        }
        if (page < pages - 1) {
            screen.inventory.setItem(53, named(Material.ARROW, Component.text("Next page", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false)));
            screen.buttons.put(53, () -> preview(player, crate, page + 1));
        }
        screen.inventory.setItem(49, named(Material.BARRIER, Component.text("Close", NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false)));
        screen.buttons.put(49, player::closeInventory);

        if (rewards.isEmpty()) {
            screen.inventory.setItem(22, named(Material.STRUCTURE_VOID, Component.text("No rewards yet", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
        }
        if (!crate.guarantees().isEmpty()) screen.inventory.setItem(47, guaranteeBook(player, crate));
        player.openInventory(screen.inventory);
    }

    /** The book in the preview that lists the guaranteed rewards and how far the player is. */
    private ItemStack guaranteeBook(Player player, Crate crate) {
        ItemStack book = named(Material.BOOK, Component.text("Guaranteed rewards", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        int opens = crates.stats().get(player.getUniqueId(), crate.id());
        List<Component> lore = new ArrayList<>();
        for (CrateGuarantee guarantee : crate.guarantees()) {
            String when = guarantee.repeat() ? "Every " + guarantee.opens() + " opens: " : "Open #" + guarantee.opens() + ": ";
            lore.add(Component.text(when, NamedTextColor.GRAY).append(itemName(guarantee.item()))
                    .decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.empty());
        lore.add(Component.text("Your opens: ", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(opens), NamedTextColor.YELLOW))
                .decoration(TextDecoration.ITALIC, false));
        ItemMeta meta = book.getItemMeta();
        meta.lore(lore);
        book.setItemMeta(meta);
        return book;
    }

    private static ItemStack withChance(ItemStack item, Rarity rarity, double percent) {
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(rarity.line());
        lore.add(Component.text("Chance: ", NamedTextColor.GRAY)
                .append(Component.text(String.format(Locale.ROOT, "%.2f%%", percent), NamedTextColor.YELLOW))
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack named(Material material, Component name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isOpening(Player player) {
        return spins.containsKey(player.getUniqueId());
    }

    /**
     * Starts the spin. The caller has already taken the key. Returns false, doing nothing, if the crate has no rewards
     * or the player is already opening one (so the caller can keep the key).
     */
    public boolean open(Player player, Crate crate, Location crateLocation) {
        if (crate.rewards().isEmpty() || isOpening(player)) return false;

        int steps = Math.max(10, Math.min(80, plugin.getConfig().getInt("crates.spin-steps", 30)));

        // From here the opening counts: the prize is decided now (a guaranteed reward if this opening earned one).
        int opens = crates.stats().increment(player.getUniqueId(), crate.id());
        CrateGuarantee guarantee = crate.guaranteeFor(opens);
        // a guaranteed prize is not part of the odds, so it always counts as legendary
        CrateReward winner = guarantee != null ? new CrateReward(guarantee.item(), 1.0, Rarity.LEGENDARY) : crate.pick();

        CrateAnimation animation = CrateAnimations.get(crate.animation());
        clearStage(player.getUniqueId()); // the last prize may still be floating
        // a display opening needs a block to float above
        if (animation instanceof DisplayAnimation && crateLocation == null) {
            animation = CrateAnimations.get("roulette");
        }

        Spin spin = switch (animation) {
            case GuiAnimation gui -> {
                SpinScreen screen = new SpinScreen();
                screen.inventory = Bukkit.createInventory(screen, gui.size(),
                        ColorText.parse(crate.name()).append(Component.text(" Opening", NamedTextColor.DARK_GRAY)));
                gui.layout(screen.inventory);
                GuiAnimation.Frames frames = gui.plan(crate, winner, steps);
                Spin made = new Spin(player, crate, winner, step -> frames.render(screen.inventory, step), steps, opens,
                        guarantee != null, crateLocation);
                made.inventory = screen.inventory;
                screen.spin = made;
                yield made;
            }
            case DisplayAnimation display -> {
                DisplayStage stage = new DisplayStage(plugin, player, crateLocation);
                BlockPos pos = BlockPos.of(crateLocation.getBlock());
                stages.put(player.getUniqueId(), new Stage(player, stage, pos));
                crates.setHologramHidden(player, pos, true); // it would be in the way
                DisplayAnimation.Scene scene = display.plan(stage, crate, winner, steps);
                yield new Spin(player, crate, winner, step -> scene.render(step, (int) delay(step, steps)), steps, opens,
                        guarantee != null, crateLocation);
            }
        };

        spins.put(player.getUniqueId(), spin);
        if (spin.inventory != null) player.openInventory(spin.inventory);
        tick(spin);
        return true;
    }

    private void tick(Spin spin) {
        if (spin.done) return;
        if (spin.inventory == null && hasLeft(spin)) {
            award(spin, true);
            clearStage(spin.player.getUniqueId());
            return;
        }
        spin.render.accept(spin.step);

        if (spin.step >= spin.steps) {
            award(spin, false);
            // leave the prize on show for a moment, then close
            Stage stage = stages.get(spin.player.getUniqueId());
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (spin.inventory == null) {
                    // a newer opening may have replaced this one already
                    if (stage != null && stages.get(spin.player.getUniqueId()) == stage) {
                        clearStage(spin.player.getUniqueId());
                    }
                } else if (spin.player.isOnline() && spin.player.getOpenInventory().getTopInventory() == spin.inventory) {
                    spin.player.closeInventory();
                }
            }, 40L);
            return;
        }

        float pitch = 0.8f + 0.9f * spin.step / spin.steps;
        spin.player.playSound(spin.player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, pitch);
        long wait = delay(spin.step, spin.steps);
        spin.step++;
        spin.task = Bukkit.getScheduler().runTaskLater(plugin, () -> tick(spin), wait);
    }

    /** True when the player is no longer near the crate they are opening. */
    private static boolean hasLeft(Spin spin) {
        Location at = spin.player.getLocation();
        return at.getWorld() != spin.crateLocation.getWorld()
                || at.distanceSquared(spin.crateLocation) > MAX_DISTANCE * MAX_DISTANCE;
    }

    private void clearStage(UUID player) {
        Stage stage = stages.remove(player);
        if (stage == null) return;
        stage.display().remove();
        crates.setHologramHidden(stage.player(), stage.crate(), false);
    }

    /** Ticks from this step to the next: fast at first, slower as the prize gets close. */
    private static long delay(int step, int steps) {
        double progress = (double) step / steps;
        if (progress < 0.5) return 2;
        if (progress < 0.75) return 3;
        if (progress < 0.9) return 4;
        if (progress < 0.97) return 6;
        return 9;
    }

    /** Hands over the prize (once). {@code early} is true when the player closed the screen before it finished. */
    private void award(Spin spin, boolean early) {
        if (spin.done) return;
        spin.done = true;
        spins.remove(spin.player.getUniqueId());
        if (spin.task != null) spin.task.cancel();

        Player player = spin.player;
        ItemStack prize = spin.winner.item();
        Rarity rarity = spin.crate.rarityOf(spin.winner);

        Component prizeName = itemName(prize);
        player.sendMessage(Component.text("You won ", NamedTextColor.GRAY).append(prizeName)
                .append(Component.text(" (", NamedTextColor.GRAY)).append(rarity.tag()).append(Component.text(")", NamedTextColor.GRAY))
                .append(Component.text(" from the ", NamedTextColor.GRAY)).append(ColorText.parse(spin.crate.name()))
                .append(Component.text(" crate!", NamedTextColor.GRAY)));
        if (!early) player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);

        // what does not fit in the inventory waits in /claim instead of landing on the floor
        if (spin.toClaims) {
            crates.claims().add(player.getUniqueId(), prize, spin.crate.id() + " crate");
            player.sendMessage(Component.text("Your reward is waiting for you, use /claim to collect it.", NamedTextColor.YELLOW));
        } else {
            crates.claims().deliver(player, prize, spin.crate.id() + " crate");
        }

        if (spin.crateLocation != null && spin.crateLocation.getWorld() != null) {
            spin.crateLocation.getWorld().spawnParticle(Particle.FIREWORK, spin.crateLocation.clone().add(0, 0.8, 0),
                    30, 0.4, 0.4, 0.4, 0.08);
        }

        if (spin.guaranteed) {
            player.sendMessage(Component.text("That was a guaranteed reward!", NamedTextColor.GOLD));
        }
        int next = spin.crate.opensUntilGuarantee(spin.opens);
        if (next == 1) {
            player.sendMessage(Component.text("Your next opening is a guaranteed reward!", NamedTextColor.GOLD));
        } else if (next > 1) {
            player.sendMessage(Component.text("A guaranteed reward comes in " + next + " more openings.", NamedTextColor.GRAY));
        }

        // a guaranteed reward is not part of the odds, so it is never announced as a lucky pull
        double chance = spin.crate.chancePercent(spin.winner);
        Rarity broadcastFrom = Rarity.parse(plugin.getConfig().getString("crates.broadcast-from-rarity", "legendary"));
        boolean lucky = chance < plugin.getConfig().getDouble("crates.broadcast-below-percent", 10.0)
                || (broadcastFrom != null && rarity.ordinal() >= broadcastFrom.ordinal());
        if (!spin.guaranteed && lucky) {
            Bukkit.broadcast(Component.text(player.getName(), NamedTextColor.YELLOW)
                    .append(Component.text(" won ", NamedTextColor.GRAY)).append(prizeName)
                    .append(Component.text(" (", NamedTextColor.GRAY)).append(rarity.tag()).append(Component.text(")", NamedTextColor.GRAY))
                    .append(Component.text(" from the ", NamedTextColor.GRAY)).append(ColorText.parse(spin.crate.name()))
                    .append(Component.text(" crate!", NamedTextColor.GRAY)));
        }
    }

    /** The item's name, with its tooltip on hover. */
    private static Component itemName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        Component name = meta != null && meta.hasDisplayName() && meta.displayName() != null
                ? meta.displayName()
                : Component.translatable(item.getType().translationKey());
        if (item.getAmount() > 1) name = name.append(Component.text(" x" + item.getAmount(), NamedTextColor.GRAY));
        return name.hoverEvent(item.asHoverEvent());
    }

    /** Nothing can be taken from, put in or moved around in either screen. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder(false); // false: no snapshot of chests etc.
        if (!(holder instanceof PreviewScreen) && !(holder instanceof SpinScreen)) return;
        event.setCancelled(true);

        if (holder instanceof PreviewScreen preview && event.getClickedInventory() == event.getView().getTopInventory()) {
            Runnable button = preview.buttons.get(event.getSlot());
            if (button != null) button.run();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder(false); // false: no snapshot of chests etc.
        if (holder instanceof PreviewScreen || holder instanceof SpinScreen) event.setCancelled(true);
    }

    /** Closing the spin early hands over the prize at once. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof SpinScreen screen && !screen.spin.done) {
            award(screen.spin, true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Spin spin = spins.get(event.getPlayer().getUniqueId());
        if (spin != null) award(spin, true);
        clearStage(event.getPlayer().getUniqueId());
    }

    /** Dying mid-spin: the prize waits in /claim. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Spin spin = spins.get(event.getPlayer().getUniqueId());
        if (spin != null) {
            spin.toClaims = true;
            award(spin, true);
        }
        clearStage(event.getPlayer().getUniqueId());
    }

    /** Server stopping or plugin reloading: everyone mid-spin gets their prize now. */
    public void shutdown() {
        for (Spin spin : new ArrayList<>(spins.values())) award(spin, true);
        spins.clear();
        for (UUID player : new ArrayList<>(stages.keySet())) clearStage(player);
    }
}
