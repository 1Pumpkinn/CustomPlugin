package net.rose.customPlugin.crate.editor;

import net.rose.customPlugin.crate.CrateManager;
import net.rose.customPlugin.crate.CrateOpener;
import net.rose.customPlugin.crate.Crate;
import net.rose.customPlugin.fishing.FishingLoot;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * The in-game crate editor (/crate editor): menus for every crate setting, the rewards (drag items in from your
 * inventory) and the guaranteed rewards. Text is typed in chat through {@link ChatPrompt}. Everything it changes is
 * saved straight away.
 */
public final class CrateEditor implements Listener {

    static final String ADMIN = "customplugin.crate.admin";

    private final CrateManager crates;
    private final CrateOpener opener;
    private final ChatPrompt prompts;
    private final AnvilPrompt anvil;
    private final FishingLoot fishing;

    public CrateEditor(CrateManager crates, CrateOpener opener, ChatPrompt prompts, AnvilPrompt anvil, FishingLoot fishing) {
        this.crates = crates;
        this.opener = opener;
        this.prompts = prompts;
        this.anvil = anvil;
        this.fishing = fishing;
    }

    CrateManager crates() {
        return crates;
    }

    CrateOpener opener() {
        return opener;
    }

    ChatPrompt prompts() {
        return prompts;
    }

    AnvilPrompt anvil() {
        return anvil;
    }

    FishingLoot fishing() {
        return fishing;
    }

    /** Opens the list of crates. */
    public void openList(Player player) {
        new CrateListMenu(this, player, 0).open();
    }

    /** Opens the fishing loot table. */
    public void openFishing(Player player) {
        new FishingLootMenu(this, player, 0).open();
    }

    /** Opens the settings of one crate. */
    public void openCrate(Player player, Crate crate) {
        new CrateMenu(this, player, crate).open();
    }

    /** Closes every editor screen that is open (the crates were just reloaded, so they show stale data). */
    public void closeAll() {
        for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) player.closeInventory();
        }
    }

    // ---- clicks ------------------------------------------------------------------------------------------------------

    /** Nothing can be taken out of, or put into, an editor screen. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder(false); // false: no snapshot of chests etc.
        if (!(holder instanceof Menu menu)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission(ADMIN)) {
            player.closeInventory();
            return;
        }
        Inventory clicked = event.getClickedInventory();
        if (clicked == null) return;
        if (clicked == top) menu.handleTop(event);
        else menu.onBottom(event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
    }
}
