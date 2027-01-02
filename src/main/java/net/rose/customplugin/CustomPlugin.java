package net.rose.customplugin;

import net.rose.customplugin.util.TierOrderMigration;
import net.rose.customplugin.util.AsyncFiles;
import net.rose.customplugin.module.ModuleManager;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.feature.bank.BankModule;
import net.rose.customplugin.feature.bounty.BountyModule;
import net.rose.customplugin.feature.killeffect.KillEffectModule;
import net.rose.customplugin.feature.leaderboard.LeaderboardModule;
import net.rose.customplugin.pack.ResourcePackModule;
import net.rose.customplugin.feature.chat.ChatFilterModule;
import net.rose.customplugin.feature.warp.WarpModule;
import net.rose.customplugin.feature.settings.SettingsModule;
import net.rose.customplugin.feature.rank.NametagModule;
import net.rose.customplugin.feature.rules.RulesModule;
import net.rose.customplugin.feature.nocollision.NoCollisionModule;
import net.rose.customplugin.feature.shop.ShopModule;
import net.rose.customplugin.feature.events.advent.AdventModule;
import net.rose.customplugin.feature.season.SeasonModule;
import net.rose.customplugin.feature.contracts.ContractModule;
import net.rose.customplugin.feature.events.EventModule;
import net.rose.customplugin.feature.prestige.PrestigeModule;
import net.rose.customplugin.feature.crate.CrateFishingModule;
import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.enchant.EnchantRegistry;
import net.rose.customplugin.api.enchant.EnchantRoller;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.glow.GlowTeams;
import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.DisabledWeapons;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.combat.CombatTagCommand;
import net.rose.customplugin.feature.combat.CombatTeleportGuard;
import net.rose.customplugin.feature.combat.ContainerCombatListener;
import net.rose.customplugin.command.CooldownCommand;
import net.rose.customplugin.command.CustomWeaponCommand;
import net.rose.customplugin.command.ReloadCommand;
import net.rose.customplugin.command.TestDummyCommand;
import net.rose.customplugin.command.RemoveWeaponCommand;
import net.rose.customplugin.command.WeaponCommand;
import net.rose.customplugin.command.WeaponEnchantCommand;
import net.rose.customplugin.feature.events.advent.AdventCalendar;
import net.rose.customplugin.feature.events.advent.PeppermintCandy;
import net.rose.customplugin.feature.events.advent.PeppermintCandyListener;
import net.rose.customplugin.feature.forge.ForgeCommand;
import net.rose.customplugin.feature.forge.ForgeMenu;
import net.rose.customplugin.feature.forge.enchant.Backstab;
import net.rose.customplugin.feature.forge.enchant.Gravity;
import net.rose.customplugin.feature.forge.enchant.MinersTouch;
import net.rose.customplugin.feature.forge.enchant.Horizon;
import net.rose.customplugin.feature.forge.enchant.Slaughter;
import net.rose.customplugin.feature.forge.enchant.Windburstful;
import net.rose.customplugin.feature.killeffect.KillEffects;
import net.rose.customplugin.feature.limit.WeaponLimit;
import net.rose.customplugin.feature.limit.WeaponLimitListener;
import net.rose.customplugin.feature.limit.WeaponLimitNotifier;
import net.rose.customplugin.feature.limit.WeaponPointsCommand;
import net.rose.customplugin.feature.limit.WeaponPointsMenu;
import net.rose.customplugin.listener.CustomDeathListener;
import net.rose.customplugin.listener.SpearDamageCap;
import net.rose.customplugin.listener.DroppedItemGlowListener;
import net.rose.customplugin.listener.BowBoostListener;
import net.rose.customplugin.listener.EgapListener;
import net.rose.customplugin.listener.WeaponLoreRefresher;
import net.rose.customplugin.feature.settings.AnonMode;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.feature.spawn.SpawnZone;
import net.rose.customplugin.feature.spawn.SpawnZoneCommand;
import net.rose.customplugin.feature.spawn.SpawnZoneListener;
import net.rose.customplugin.feature.team.TeamCommand;
import net.rose.customplugin.feature.team.TeamListener;
import net.rose.customplugin.feature.team.TeamManager;
import net.rose.customplugin.feature.team.TeamPermissionsMenu;
import net.rose.customplugin.feature.team.TeamUpgrades;
import net.rose.customplugin.util.ConfigFiles;
import net.rose.customplugin.util.ConfigMigrator;
import net.rose.customplugin.util.WeaponDefaultsSync;
import net.rose.customplugin.util.WeaponRewards;
import net.rose.customplugin.feature.warp.WarpManager;
import net.rose.customplugin.weapon.WeaponCatalog;
import net.rose.customplugin.weapon.collar.MuteCollarCommand;
import net.rose.customplugin.weapon.disc.WeaponReturns;
import net.rose.customplugin.weapon.frostspear.FrostEffects;
import net.rose.customplugin.weapon.frostspear.StunListener;
import net.rose.customplugin.weapon.killtoken.KillToken;
import net.rose.customplugin.weapon.killtoken.KillTokenListener;
import net.rose.customplugin.weapon.metalicmace.MaceDamageCap;
import net.rose.customplugin.weapon.metalicmace.MaceHitCooldown;
import net.rose.customplugin.weapon.moleminer.ToggleCommand;
import net.rose.customplugin.weapon.santaboots.SantaBootsListener;
import net.rose.customplugin.weapon.santahat.SantaHatListener;
import net.rose.customplugin.weapon.santaleggings.SantaLeggingsListener;
import net.rose.customplugin.weapon.turtlearmor.TurtleArmorListener;
import net.rose.customplugin.feature.rank.NameColors;
import net.rose.customplugin.weapon.santachestplate.SantaChestplateListener;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.Random;

public final class CustomPlugin extends JavaPlugin {

    private final ModuleRegistrar registrar = new ModuleRegistrar(this);
    private final ModuleManager modules = new ModuleManager(registrar);
    private KillToken killToken;
    private EventModule events; // the kill token listener asks it for the tokens per kill
    private TeamManager teamManager;
    private WeaponManager weaponManager;
    private WeaponRegistry weaponRegistry;
    private EnchantRegistry enchantRegistry;
    private EnchantStorage enchantStorage;
    private Slaughter slaughter;
    private Customs customs;
    private WeaponCatalog catalog;
    private GlowTeams glowTeams;
    private CooldownBars cooldownBars;
    private FrostEffects frostEffects;
    private WeaponLimit weaponLimit;
    private WeaponLimitNotifier limitNotifier;
    private CombatListener combat;
    private SpawnZone spawnZone;
    private SpawnZoneListener spawnZoneListener;
    private WeaponReturns weaponReturns;
    private TurtleArmorListener turtleListener;
    private SantaHatListener santaListener;
    private SantaBootsListener santaBootsListener;
    private SantaLeggingsListener santaLeggingsListener;
    private SantaChestplateListener santaChestplateListener;
    private DeathMessages deathMessages;
    private PeppermintCandy peppermintCandy;
    private RemoveWeaponCommand removeWeaponCommand;
    private WarpManager warpManager;
    private DisabledWeapons disabledWeapons;

    // The settings are split over several files (see ConfigFiles) but are still one config in memory.
    @Override
    public void saveDefaultConfig() {
        super.saveDefaultConfig();
        ConfigFiles.installMissing(this);
    }

    @Override
    public void reloadConfig() {
        super.reloadConfig();
        ConfigFiles.load(this, getConfig());
    }

    @Override
    public void saveConfig() {
        ConfigFiles.save(this, getConfig());
    }

    /**
     * Each step below sets up one part of the plugin, in the order it has to run: the weapon framework first, then the
     * weapons, then everything that looks weapons up (weapon limit, shops, contracts, events, ...). Anything a later
     * step needs from an earlier one is a field.
     */
    @Override
    public void onEnable() {
        loadConfig();
        setupWeaponFramework();
        registerWeapons();
        setupForgeEnchants();
        setupWeaponLimit();
        setupCombat();
        setupTeamsAndSpawn();
        setupWeaponListeners();
        modules.enable(new ResourcePackModule(getFile()));
        setupWeaponCommands();
        ShopModule shop = modules.enable(new ShopModule(weaponManager, weaponRegistry, weaponLimit, disabledWeapons, killToken));
        modules.enable(new BankModule(killToken, combat));
        setupUtilityCommands();
        setupWeaponPoints();
        setupRemoveWeapon();
        AdventCalendar advent = modules.enable(new AdventModule(killToken, peppermintCandy, weaponRegistry)).calendar();
        modules.enable(new SeasonModule(weaponManager, weaponRegistry, teamManager, advent));
        new NameColors(this, glowTeams).start();
        // Shared by the contracts and the events: "a random tier 2 weapon" and so on.
        WeaponRewards weaponRewards = new WeaponRewards(weaponManager, weaponRegistry, weaponLimit, disabledWeapons);
        modules.enable(new ContractModule(weaponRewards, killToken, catalog.turtleArmor(), weaponManager));
        this.events = modules.enable(new EventModule(weaponRewards, killToken, peppermintCandy, spawnZone));
        modules.enable(new BountyModule(killToken, combat));
        KillEffects killEffects = modules.enable(new KillEffectModule()).effects();
        modules.enable(new LeaderboardModule());
        // after the shops and kill effects, which it adds to
        modules.enable(new PrestigeModule(weaponManager, weaponRegistry, deathMessages, killToken, combat,
                killEffects, shop, removeWeaponCommand));
        modules.enable(new CrateFishingModule(weaponManager, weaponRegistry, disabledWeapons, killToken));
        modules.enable(new ChatFilterModule());
        this.warpManager = modules.enable(new WarpModule(combat)).manager();
        setupTeamCommands(); // needs the warp countdown
        // after the team chat tag, so Anon Mode's chat format replaces it
        AnonMode anonMode = modules.enable(new SettingsModule(spawnZone, cooldownBars, combat)).anonMode();
        modules.enable(new RulesModule());
        modules.enable(new NametagModule(anonMode));
        modules.enable(new NoCollisionModule());
    }

    private void loadConfig() {
        // Creates the config files, and upgrades an older layout to the current one (the old file is backed up).
        ConfigMigrator.run(this);
        updateTierPoints();
        TierOrderMigration.run(getConfig());
        // A config.yml that is missing a setting gets it added; values it already has are kept.
        getConfig().options().copyDefaults(true);
        saveConfig();
    }

    /**
     * Once per server: moves a weapons.yml still holding the old tier costs (tier 1 = 3, tier 3 = 1) to tier 1 = 1 and
     * tier 3 = 3. Costs the owner set to anything else are kept.
     */
    private void updateTierPoints() {
        String done = "weapon-limit.tier-points-version";
        if (getConfig().contains(done, true)) return;
        if (getConfig().getInt("weapon-limit.tier-points.1") == 3 && getConfig().getInt("weapon-limit.tier-points.3") == 1) {
            getConfig().set("weapon-limit.tier-points.1", 1);
            getConfig().set("weapon-limit.tier-points.3", 3);
        }
        getConfig().set(done, 2);
    }

    /** The pieces every weapon is built on: kill tokens, cooldown bars, death messages, glow, the manager itself. */
    private void setupWeaponFramework() {
        this.weaponReturns = new WeaponReturns(this); // a thrown disc that comes home to a full inventory waits for room
        TrueDamage.register(this); // registers its listener; ability damage ignores armor, enchants and resistance
        this.killToken = new KillToken(this);
        this.peppermintCandy = new PeppermintCandy(this);
        this.deathMessages = new DeathMessages();
        this.frostEffects = new FrostEffects(this, deathMessages, "frost_spear"); // shared by the Frost Spear and the stun listener
        this.cooldownBars = new CooldownBars(this);

        listen(new KillTokenListener(killToken, () -> events == null ? 1 : events.tokensPerKill(),
                // enchants are set up later, but exist before anyone can die
                killer -> slaughter.bonusTokens(enchantStorage, killer.getInventory().getItemInMainHand())));
        listen(deathMessages);
        this.customs = new Customs();
        this.weaponRegistry = new WeaponRegistry();
        this.disabledWeapons = new DisabledWeapons(this); // /customweapon disable: out of the shop, fishing and rewards

        this.glowTeams = new GlowTeams(this);
        this.weaponManager = new WeaponManager(this, customs, weaponRegistry, cooldownBars, deathMessages, glowTeams);
        // Other plugins can reach the weapon API through Bukkit's services manager.
        getServer().getServicesManager().register(WeaponManager.class, weaponManager, this, ServicePriority.Normal);
        getServer().getServicesManager().register(WeaponRegistry.class, weaponRegistry, this, ServicePriority.Normal);
    }

    /**
     * Registers every weapon (see {@link WeaponCatalog} for the list, tiers and prices). This has to come before the
     * weapon limit, dropped-item beacon and shop, which look weapons up when they start.
     */
    private void registerWeapons() {
        this.catalog = WeaponCatalog.registerAll(this, weaponManager, customs, frostEffects);
        bind("mutecollar", new MuteCollarCommand(catalog.collar()));
        // weapons.yml starts as a copy of every weapon's own defaults; what the server owner changes there wins.
        weaponManager.installConfigDefaults();
        // A default tier, price or points that an update changed is carried into weapons.yml (unless the server set its own).
        WeaponDefaultsSync.run(this, weaponManager);
    }

    /** Forge enchants (register them here) and the forge, opened by the Blacksmith NPC. */
    private void setupForgeEnchants() {
        this.enchantRegistry = new EnchantRegistry(this);
        this.enchantStorage = new EnchantStorage(this, enchantRegistry);
        getServer().getServicesManager().register(EnchantRegistry.class, enchantRegistry, this, ServicePriority.Normal);
        getServer().getServicesManager().register(EnchantStorage.class, enchantStorage, this, ServicePriority.Normal);

        enchantRegistry.register(new Windburstful(this));
        enchantRegistry.register(new Backstab(customs));
        enchantRegistry.register(new Gravity());
        enchantRegistry.register(new MinersTouch());
        enchantRegistry.register(new Horizon(customs));
        this.slaughter = new Slaughter(customs);
        enchantRegistry.register(slaughter);

        EnchantRoller roller = new EnchantRoller(enchantRegistry, new Random());
        ForgeMenu forgeMenu = new ForgeMenu(customs, enchantRegistry, roller, enchantStorage);
        listen(forgeMenu);
        bind("forge", new ForgeCommand(forgeMenu));
        listen(new ShopCommandGuard(this, "forge", "Talk to the Blacksmith to use the forge."));
    }

    private void setupWeaponLimit() {
        listen(new CustomDeathListener(this, customs));
        this.weaponLimit = new WeaponLimit(this, customs, disabledWeapons);
        this.limitNotifier = new WeaponLimitNotifier(this, weaponLimit);
        this.turtleListener = new TurtleArmorListener(this, catalog.turtleArmor(), weaponLimit, cooldownBars);
        listen(turtleListener);
        this.santaListener = new SantaHatListener(this, catalog.santaHat(), weaponLimit, glowTeams);
        listen(santaListener);
        this.santaBootsListener = new SantaBootsListener(this, catalog.santaBoots(), weaponLimit);
        listen(santaBootsListener);
        this.santaLeggingsListener = new SantaLeggingsListener(this, catalog.santaLeggings(), weaponLimit, cooldownBars);
        listen(santaLeggingsListener);
        this.santaChestplateListener = new SantaChestplateListener(this, catalog.santaChestplate(), weaponLimit, cooldownBars, deathMessages);
        listen(santaChestplateListener);
        weaponManager.offhandRouter().blockOffhandWhen(
                player -> weaponLimit.disabledIn(player, EquipmentSlot.OFF_HAND) != null);
        weaponManager.offhandRouter().disableHandWhen(
                (player, hand) -> weaponLimit.disabledIn(player, hand) != null);
        listen(new WeaponLimitListener(weaponLimit, limitNotifier));
    }

    private void setupCombat() {
        this.combat = new CombatListener(this);
        listen(combat);
        listen(new CombatTeleportGuard(combat)); // no teleporting in combat
        listen(new ContainerCombatListener(combat, customs));
        listen(new SpearDamageCap());
    }

    private void setupTeamsAndSpawn() {
        this.teamManager = new TeamManager(this);
        TeamManager.init(teamManager); // teammates can't hurt each other with abilities and passives

        this.spawnZone = new SpawnZone(this);
        AbilityZone.init(this, spawnZone); // abilities and passives are off in the spawn zone
        this.spawnZoneListener = new SpawnZoneListener(this, spawnZone, combat);
        listen(spawnZoneListener);
        bindWithTab("spawnzone", new SpawnZoneCommand(spawnZone));
    }

    private void setupWeaponListeners() {
        EgapListener egap = new EgapListener();
        listen(egap);
        bindWithTab("cooldown", new CooldownCommand(cooldownBars, egap));
        listen(new BowBoostListener(cooldownBars));
        listen(new StunListener(frostEffects));
        listen(new MaceDamageCap());
        listen(new MaceHitCooldown());
        listen(new DroppedItemGlowListener(this, killToken, customs));
    }

    private void setupWeaponCommands() {
        // Weapons keep the lore, damage and so on they were created with, so existing ones are brought up to date when
        // their owner joins, they are picked up or their chest is opened, and all at once on /customplugin reload.
        WeaponLoreRefresher loreRefresher = new WeaponLoreRefresher(this, weaponRegistry, customs, weaponManager,
                enchantStorage);
        listen(loreRefresher);
        bindWithTab("customplugin", new ReloadCommand(this, weaponManager::installConfigDefaults, loreRefresher::refreshAll));
        bindWithTab("weapon", new WeaponCommand(weaponRegistry,
                Map.of("killtoken", killToken::create, "peppermintcandy", peppermintCandy::create)));
        bindWithTab("customweapon", new CustomWeaponCommand(weaponRegistry, disabledWeapons));
        listen(new WeaponEnchantCommand(customs));
        TestDummyCommand testDummy = new TestDummyCommand(this, weaponRegistry, enchantRegistry, enchantStorage);
        listen(testDummy);
        bindWithTab("testdummy", testDummy);
    }

    private void setupUtilityCommands() {
        bindWithTab("toggle", new ToggleCommand(catalog.moleMiner()));
        bindWithTab("combattag", new CombatTagCommand(combat));
    }

    private void setupWeaponPoints() {
        WeaponPointsMenu weaponPointsMenu = new WeaponPointsMenu(weaponLimit);
        listen(weaponPointsMenu);
        bind("weaponpoints", new WeaponPointsCommand(weaponPointsMenu));
    }

    /** /removeweapon <item> <player|all>: every weapon and armor piece, plus the candy. */
    private void setupRemoveWeapon() {
        listen(new PeppermintCandyListener(peppermintCandy));

        RemoveWeaponCommand removeWeapon = new RemoveWeaponCommand(this);
        this.removeWeaponCommand = removeWeapon;
        for (CustomWeapon weapon : weaponManager.all()) removeWeapon.addMatcher(weapon.id(), weapon::isWeapon);
        removeWeapon.addMatcher("peppermintcandy", peppermintCandy::isCandy);
        removeWeapon.addStorage(teamManager::removeFromVaults);
        listen(removeWeapon);
        bindWithTab("removeweapon", removeWeapon);
    }

    private void setupTeamCommands() {
        TeamListener teamListener = new TeamListener(this, teamManager, combat);
        listen(teamListener);
        TeamUpgrades teamUpgrades = new TeamUpgrades(teamManager, killToken);
        TeamPermissionsMenu teamPermissions = new TeamPermissionsMenu(teamManager);
        listen(teamPermissions);
        TeamCommand teamCommand = new TeamCommand(this, teamManager, teamListener, teamUpgrades, teamPermissions,
                warpManager, combat);
        bindWithTab("team", teamCommand);
        bindWithTab("teamchat", teamCommand);
    }

    private void listen(Listener listener) {
        registrar.listen(listener);
    }

    private void bind(String name, CommandExecutor executor) {
        registrar.bind(name, executor);
    }

    private <T extends CommandExecutor & TabCompleter> void bindWithTab(String name, T executor) {
        registrar.bindWithTab(name, executor);
    }

    @Override
    public void onDisable() {
        modules.disableAll(); // feature modules first, while the weapon framework is still running
        if (limitNotifier != null) limitNotifier.shutdown();
        if (combat != null) combat.shutdown();
        TeamManager.shutdown();
        if (spawnZoneListener != null) spawnZoneListener.shutdown();
        if (weaponLimit != null) weaponLimit.shutdown();
        if (turtleListener != null) turtleListener.shutdown();
        if (santaListener != null) santaListener.shutdown();
        if (santaBootsListener != null) santaBootsListener.shutdown();
        if (santaLeggingsListener != null) santaLeggingsListener.shutdown();
        if (santaChestplateListener != null) santaChestplateListener.shutdown();
        if (cooldownBars != null) cooldownBars.shutdown();
        if (frostEffects != null) frostEffects.shutdown();
        // Each weapon ends what it has running: flights, displays, tasks and its effects.
        if (weaponManager != null) weaponManager.shutdown();
        if (glowTeams != null) glowTeams.shutdown(); // after the weapons, which may still clear their glows
        // After the weapons: discs that just came home to a full inventory are saved on their owners.
        if (weaponReturns != null) weaponReturns.shutdown();
        AbilityZone.shutdown();
        Glide.stopAll(this); // dashes cut off mid-air get their gravity back
        AsyncFiles.shutdown(); // last: waits for the saves queued above
    }

    public KillToken getKillToken() {
        return killToken;
    }

    /** The weapon framework: registering weapons, /weapon id lookups, the offhand router. Also on the services manager. */
    public WeaponManager getWeaponManager() {
        return weaponManager;
    }
}