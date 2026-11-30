package net.rose.customPlugin;

import net.rose.customPlugin.command.CombatTagCommand;
import net.rose.customPlugin.command.ToggleCommand;
import net.rose.customPlugin.command.VerdantCommand;
import net.rose.customPlugin.item.armor.VerdantArmor;
import net.rose.customPlugin.listener.armor.VerdantArmorListener;
import net.rose.customPlugin.item.disc.MagneticDisc;
import net.rose.customPlugin.item.pickaxe.MoleMiner;
import net.rose.customPlugin.util.AbilityZone;
import net.rose.customPlugin.util.WeaponReturns;
import net.rose.customPlugin.command.ShopCommand;
import net.rose.customPlugin.command.SpawnZoneCommand;
import net.rose.customPlugin.command.WeaponPointsCommand;
import net.rose.customPlugin.gui.ShopMenu;
import net.rose.customPlugin.gui.WeaponPointsMenu;
import net.rose.customPlugin.command.WeaponCommand;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.effect.FrostEffects;
import net.rose.customPlugin.item.Legendaries;
import net.rose.customPlugin.item.WeaponLimit;
import net.rose.customPlugin.item.shield.SkullBash;
import net.rose.customPlugin.item.totem.SoulTotem;
import net.rose.customPlugin.listener.player.FishingWeaponListener;
import net.rose.customPlugin.item.WeaponRegistry;
import net.rose.customPlugin.item.axe.AxeBlade;
import net.rose.customPlugin.item.axe.VolcanicAxe;
import net.rose.customPlugin.item.bow.HuntersBow;
import net.rose.customPlugin.item.bow.TricksterBow;
import net.rose.customPlugin.item.disc.ZeusDisc;
import net.rose.customPlugin.item.mace.MetalicMace;
import net.rose.customPlugin.item.misc.Hat;
import net.rose.customPlugin.item.misc.KillToken;
import net.rose.customPlugin.item.scythe.BloodthirstScythe;
import net.rose.customPlugin.item.spear.FrostSpear;
import net.rose.customPlugin.item.sword.PetalBlade;
import net.rose.customPlugin.item.sword.TideBlade;
import net.rose.customPlugin.item.trident.TempestTrident;
import net.rose.customPlugin.listener.misc.StunListener;
import net.rose.customPlugin.listener.player.*;
import net.rose.customPlugin.pack.ResourcePackManager;
import net.rose.customPlugin.command.ReloadCommand;
import net.rose.customPlugin.command.WeaponPackCommand;
import net.rose.customPlugin.util.ConfigMigrator;
import net.rose.customPlugin.util.CooldownBars;
import net.rose.customPlugin.util.DeathMessages;
import net.rose.customPlugin.util.SpawnZone;
import net.rose.customPlugin.util.TrueDamage;
import org.bukkit.command.PluginCommand;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

public final class CustomPlugin extends JavaPlugin {

    private KillToken killToken;
    private WeaponManager weaponManager;
    private ResourcePackManager packManager;
    private CooldownBars cooldownBars;
    private FrostEffects frostEffects;
    private WeaponLimit weaponLimit;
    private WeaponLimitNotifier limitNotifier;
    private CombatListener combat;
    private SpawnZoneListener spawnZoneListener;
    private WeaponReturns weaponReturns;
    private VerdantArmorListener verdantListener;

    @Override
    public void onEnable() {
        // Creates config.yml, and upgrades an older one to the current layout (the old file is backed up).
        ConfigMigrator.run(this);
        // A config.yml that is missing a setting gets it added; values it already has are kept.
        getConfig().options().copyDefaults(true);
        saveConfig();
        this.weaponReturns = new WeaponReturns(this); // a thrown disc that comes home to a full inventory waits for room
        new TrueDamage(this); // registers its listener; ability damage ignores armor, enchants and resistance
        this.killToken = new KillToken(this);
        DeathMessages deathMessages = new DeathMessages();
        this.frostEffects = new FrostEffects(this, deathMessages); // shared by the Frost Spear and the stun listener
        this.cooldownBars = new CooldownBars(this);

        getServer().getPluginManager().registerEvents(new KillTokenListener(killToken), this);
        getServer().getPluginManager().registerEvents(deathMessages, this);
        Legendaries legendaries = new Legendaries();
        WeaponRegistry weaponRegistry = new WeaponRegistry();

        // Every weapon is built on the API (see docs/ADDING_A_WEAPON.md) and registered here, in one line each: the
        // /weapon command, shop, weapon limit, beacon, lore, config entry and listener are all wired by register().
        // This has to come before the weapon limit, dropped-item beacon and shop, which look weapons up when they start.
        // The order is the order of /weapon, the shop and the weapon lists.
        this.weaponManager = new WeaponManager(this, legendaries, weaponRegistry, cooldownBars, deathMessages);
        weaponManager.register(new TideBlade(this));
        weaponManager.register(new VolcanicAxe(this));
        weaponManager.register(new FrostSpear(this, frostEffects));
        weaponManager.register(new MetalicMace(this));
        weaponManager.register(new TricksterBow(this));
        weaponManager.register(new ZeusDisc(this));
        weaponManager.register(new PetalBlade(this));
        weaponManager.register(new BloodthirstScythe(this));
        weaponManager.register(new TempestTrident(this));
        weaponManager.register(new Hat(this));
        weaponManager.register(new HuntersBow(this));
        weaponManager.register(new SkullBash(this));
        weaponManager.register(new SoulTotem(this));
        MoleMiner moleMiner = weaponManager.register(new MoleMiner(this));
        weaponManager.register(new MagneticDisc(this));
        weaponManager.register(new AxeBlade(this));
        getServer().getPluginManager().registerEvents(new FishingWeaponListener(this, weaponRegistry, killToken), this);

        VerdantArmor verdantArmor = new VerdantArmor(this);
        this.verdantListener = new VerdantArmorListener(this, verdantArmor, cooldownBars);
        getServer().getPluginManager().registerEvents(verdantListener, this);
        PluginCommand verdantCommand = getCommand("verdant");
        if (verdantCommand != null) {
            VerdantCommand verdant = new VerdantCommand(verdantArmor);
            verdantCommand.setExecutor(verdant);
            verdantCommand.setTabCompleter(verdant);
        }

        getServer().getPluginManager().registerEvents(new LegendaryDeathListener(this, legendaries), this);
        this.weaponLimit = new WeaponLimit(this, legendaries);
        this.limitNotifier = new WeaponLimitNotifier(this, weaponLimit);
        weaponManager.offhandRouter().blockOffhandWhen(
                player -> weaponLimit.disabledIn(player, EquipmentSlot.OFF_HAND) != null);
        getServer().getPluginManager().registerEvents(new WeaponLimitListener(weaponLimit, limitNotifier), this);
        this.combat = new CombatListener(this);
        getServer().getPluginManager().registerEvents(combat, this);
        getServer().getPluginManager().registerEvents(new EnderChestCombatListener(combat, legendaries), this);
        SpawnZone spawnZone = new SpawnZone(this);
        AbilityZone.init(this, spawnZone); // abilities and passives are off in the spawn zone
        this.spawnZoneListener = new SpawnZoneListener(this, spawnZone, combat);
        getServer().getPluginManager().registerEvents(spawnZoneListener, this);
        PluginCommand spawnZoneCommand = getCommand("spawnzone");
        if (spawnZoneCommand != null) {
            SpawnZoneCommand spawnZoneExecutor = new SpawnZoneCommand(spawnZone);
            spawnZoneCommand.setExecutor(spawnZoneExecutor);
            spawnZoneCommand.setTabCompleter(spawnZoneExecutor);
        }
        getServer().getPluginManager().registerEvents(new EgapListener(), this);
        getServer().getPluginManager().registerEvents(new StunListener(frostEffects), this);
        getServer().getPluginManager().registerEvents(new MaceDamageCap(), this);
        getServer().getPluginManager().registerEvents(new DroppedItemGlow(this, killToken, legendaries), this);

        // The pack is bundled in this jar and served by a built-in HTTP server (see resource-pack in config.yml).
        this.packManager = new ResourcePackManager(this, getFile());
        packManager.start();
        PluginCommand packCommand = getCommand("weaponpack");
        if (packCommand != null) {
            WeaponPackCommand weaponPackCommand = new WeaponPackCommand(packManager);
            packCommand.setExecutor(weaponPackCommand);
            packCommand.setTabCompleter(weaponPackCommand);
        }

        PluginCommand reloadCommand = getCommand("customplugin");
        if (reloadCommand != null) {
            ReloadCommand reload = new ReloadCommand(this);
            reloadCommand.setExecutor(reload);
            reloadCommand.setTabCompleter(reload);
        }

        WeaponCommand weaponCommand = new WeaponCommand(weaponRegistry);
        PluginCommand command = getCommand("weapon");
        if (command != null) {
            command.setExecutor(weaponCommand);
            command.setTabCompleter(weaponCommand);
        }

        // Weapons keep the lore they were created with, so give existing ones the current description.
        getServer().getPluginManager().registerEvents(new WeaponLoreRefresher(weaponRegistry, legendaries, weaponManager), this);

        ShopMenu shopMenu = new ShopMenu(this, weaponRegistry, weaponLimit, killToken);
        getServer().getPluginManager().registerEvents(shopMenu, this);
        PluginCommand shopCommand = getCommand("shop");
        if (shopCommand != null) {
            shopCommand.setExecutor(new ShopCommand(shopMenu));
        }
        getServer().getPluginManager().registerEvents(new ShopkeeperShopListener(this, shopMenu), this);
        getServer().getPluginManager().registerEvents(new ShopCommandGuard(this), this);

        PluginCommand toggleCommand = getCommand("toggle");
        if (toggleCommand != null) {
            ToggleCommand toggle = new ToggleCommand(moleMiner);
            toggleCommand.setExecutor(toggle);
            toggleCommand.setTabCompleter(toggle);
        }

        PluginCommand combatTagCommand = getCommand("combattag");
        if (combatTagCommand != null) {
            CombatTagCommand combatTag = new CombatTagCommand(combat);
            combatTagCommand.setExecutor(combatTag);
            combatTagCommand.setTabCompleter(combatTag);
        }

        WeaponPointsMenu weaponPointsMenu = new WeaponPointsMenu(this, weaponLimit, shopMenu);
        getServer().getPluginManager().registerEvents(weaponPointsMenu, this);
        PluginCommand weaponPointsCommand = getCommand("weaponpoints");
        if (weaponPointsCommand != null) {
            weaponPointsCommand.setExecutor(new WeaponPointsCommand(weaponPointsMenu));
        }
    }

    @Override
    public void onDisable() {
        if (packManager != null) packManager.stop();
        if (limitNotifier != null) limitNotifier.shutdown();
        if (combat != null) combat.shutdown();
        if (spawnZoneListener != null) spawnZoneListener.shutdown();
        if (weaponLimit != null) weaponLimit.shutdown();
        if (verdantListener != null) verdantListener.shutdown();
        if (cooldownBars != null) cooldownBars.shutdown();
        if (frostEffects != null) frostEffects.shutdown();
        // Each weapon ends what it has running: flights, displays, tasks and its effects.
        if (weaponManager != null) weaponManager.shutdown();
        // After the weapons: discs that just came home to a full inventory are saved on their owners.
        if (weaponReturns != null) weaponReturns.shutdown();
        AbilityZone.shutdown();
    }

    public KillToken getKillToken() {
        return killToken;
    }
}
