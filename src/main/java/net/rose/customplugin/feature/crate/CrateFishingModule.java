package net.rose.customplugin.feature.crate;

import net.rose.customplugin.api.registry.DisabledWeapons;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.crate.editor.AnvilPrompt;
import net.rose.customplugin.feature.crate.editor.ChatPrompt;
import net.rose.customplugin.feature.crate.editor.CrateEditor;
import net.rose.customplugin.feature.fishing.FishLootableCommand;
import net.rose.customplugin.feature.fishing.FishingArea;
import net.rose.customplugin.feature.fishing.FishingAreaCommand;
import net.rose.customplugin.feature.fishing.FishingAreaListener;
import net.rose.customplugin.feature.fishing.FishingAreaVisualizer;
import net.rose.customplugin.feature.fishing.FishingLoot;
import net.rose.customplugin.listener.FishingWeaponListener;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.plugin.java.JavaPlugin;

/** Crates (/crate, /claim, rank keys) and fishing (loot and area). They are one module because each needs the other:
 * a catch can hand out crate keys, and the crate editor also edits the fishing loot.
  */
public final class CrateFishingModule implements PluginModule {

    private final WeaponManager weaponManager;
    private final WeaponRegistry weaponRegistry;
    private final DisabledWeapons disabledWeapons;
    private final KillToken killToken;
    private CrateManager crates;
    private CrateOpener opener;
    private CrateDisplay display;
    private AnvilPrompt anvilPrompt;

    public CrateFishingModule(WeaponManager weaponManager, WeaponRegistry weaponRegistry,
                              DisabledWeapons disabledWeapons, KillToken killToken) {
        this.weaponManager = weaponManager;
        this.weaponRegistry = weaponRegistry;
        this.disabledWeapons = disabledWeapons;
        this.killToken = killToken;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        crates = new CrateManager(plugin);
        opener = new CrateOpener(plugin, crates);
        display = new CrateDisplay(plugin, crates);
        display.start();
        ChatPrompt chatPrompt = new ChatPrompt(plugin);
        anvilPrompt = new AnvilPrompt(plugin);
        // What a catch turns into (fishing-loot.yml, editable with /fishLootable). It hands out crate keys and kill tokens.
        FishingLoot fishingLoot = new FishingLoot(plugin, crates, killToken, weaponRegistry, disabledWeapons);
        registrar.listen(new FishingWeaponListener(plugin, weaponRegistry, fishingLoot, id -> {
            CustomWeapon weapon = weaponManager.byId(id);
            return !disabledWeapons.isDisabled(id) && (weapon == null || !weapon.isLimited());
        }));
        CrateEditor editor = new CrateEditor(crates, opener, chatPrompt, anvilPrompt, fishingLoot);
        registrar.listen(chatPrompt);
        registrar.listen(anvilPrompt);
        registrar.listen(editor);
        registrar.listen(opener);
        registrar.listen(new CrateListener(crates, opener));
        // Claim menu: prizes and keys that did not fit in a full inventory wait here (/claim) instead of hitting the floor.
        CrateClaimMenu claimMenu = new CrateClaimMenu(plugin, crates.claims());
        registrar.listen(claimMenu);
        registrar.bind("claim", claimMenu);
        registrar.bindWithTab("crate", new CrateCommand(crates, opener, editor));

        RankKeyCommand rankKeys = new RankKeyCommand(plugin, crates);
        for (String rank : new String[]{"vip", "legend", "mythic"}) registrar.bindWithTab(rank, rankKeys);

        // Fishing area: fishing only works inside the area set with /fishingarea (fishing-area.yml).
        FishingArea area = new FishingArea(plugin);
        registrar.listen(new FishingAreaListener(plugin, area));
        registrar.bindWithTab("fishingarea", new FishingAreaCommand(area, new FishingAreaVisualizer(plugin, area)));
        registrar.bindWithTab("fishlootable", new FishLootableCommand(fishingLoot, editor));
    }

    @Override
    public void disable() {
        if (anvilPrompt != null) anvilPrompt.shutdown();
        if (opener != null) opener.shutdown(); // anyone mid-spin gets their prize now
        if (display != null) display.shutdown();
        if (crates != null) crates.shutdown();
    }
}
