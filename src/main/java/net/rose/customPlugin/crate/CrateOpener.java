package net.rose.customPlugin.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.crate.animation.CrateAnimation;
import net.rose.customPlugin.crate.animation.CrateAnimations;
import net.rose.customPlugin.util.ColorText;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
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

/**
 * The two crate screens: the reward preview (every reward with its chance, paged) and the opening animation (which one
 * is up to the crate, see {@link CrateAnimation}). The prize is picked before the spin starts, so closing the screen
 * early, quitting or a restart never loses it: it is handed over at once.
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
        private final Spin spin;
        private Inventory inventory;

        private SpinScreen(Spin spin) {
            this.spin = spin;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Spin {
        private final Player player;
        private final Crate crate;
        private final CrateReward winner;
        private final CrateAnimation.Frames frames;
        private final int steps;
        private final int opens;           // how many times this player has now opened this crate
        private final boolean guaranteed;  // the prize is a guaranteed reward, not a roll
        private final Location crateLocation; // may be null
        private Inventory inventory;
        private int step;
        private BukkitTask task;
        private boolean done;

        private Spin(Player player, Crate crate, CrateReward winner, CrateAnimation.Frames frames, int steps, int opens,
                     boolean guaranteed, Location crateLocation) {
            this.player = player;
            this.crate = crate;
            this.winner = winner;
            this.frames = frames;
            this.steps = steps;
            this.opens = opens;
            this.guaranteed = guaranteed;
            this.crateLocation = crateLocation;
        }
    }

    private final JavaPlugin plugin;
    private final CrateManager crates;
    private final Map<UUID, Spin> spins = new HashMap<>();

    public CrateOpener(JavaPlugin plugin, CrateManager crates) {
        this.plugin = plugin;
        this.crates = crates;
    }

    // ---- preview ----------------------------------------------------------------------------------------------------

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

    // ---- opening ----------------------------------------------------------------------------------------------------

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
        Spin spin = new Spin(player, crate, winner, animation.plan(crate, winner, steps), steps, opens, guarantee != null,
                crateLocation);
        SpinScreen screen = new SpinScreen(spin);
        screen.inventory = Bukkit.createInventory(screen, animation.size(),
                ColorText.parse(crate.name()).append(Component.text(" Opening", NamedTextColor.DARK_GRAY)));
        spin.inventory = screen.inventory;
        animation.layout(screen.inventory);

        spins.put(player.getUniqueId(), spin);
        player.openInventory(screen.inventory);
        tick(spin);
        return true;
    }

    private void tick(Spin spin) {
        if (spin.done) return;
        spin.frames.render(spin.inventory, spin.step);

        if (spin.step >= spin.steps) {
            award(spin, false);
            // leave the prize on screen for a moment, then close
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (spin.player.isOnline() && spin.player.getOpenInventory().getTopInventory() == spin.inventory) {
                    spin.player.closeInventory();
                }
            }, 40L);
            return;
        }

        float pitch = 0.8f + 0.9f * spin.step / spin.steps;
        spin.player.playSound(spin.player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, pitch);
        spin.step++;
        spin.task = Bukkit.getScheduler().runTaskLater(plugin, () -> tick(spin), delay(spin));
    }

    /** Ticks until the next step: fast at first, slower as the prize gets close. */
    private static long delay(Spin spin) {
        double progress = (double) spin.step / spin.steps;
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
        crates.claims().deliver(player, prize, spin.crate.id() + " crate");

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

    // ---- events -----------------------------------------------------------------------------------------------------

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
    }

    /** Server stopping or plugin reloading: everyone mid-spin gets their prize now. */
    public void shutdown() {
        for (Spin spin : new ArrayList<>(spins.values())) award(spin, true);
        spins.clear();
    }
}
