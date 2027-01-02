package net.rose.customplugin;

import net.rose.customplugin.util.TierOrderMigration;
import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.feature.bank.Bank;
import net.rose.customplugin.feature.bank.BankCommand;
import net.rose.customplugin.feature.bank.BankMenu;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.ShopCategory;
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
import net.rose.customplugin.feature.bounty.BountyBoardNpc;
import net.rose.customplugin.feature.bounty.BountyCommand;
import net.rose.customplugin.feature.bounty.BountyListener;
import net.rose.customplugin.feature.bounty.BountyManager;
import net.rose.customplugin.feature.bounty.BountyMenu;
import net.rose.customplugin.feature.chat.SlurFilter;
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
import net.rose.customplugin.feature.contracts.ContractAdminCommand;
import net.rose.customplugin.feature.contracts.ContractCommand;
import net.rose.customplugin.feature.contracts.ContractListener;
import net.rose.customplugin.feature.contracts.ContractManager;
import net.rose.customplugin.feature.contracts.ContractMenu;
import net.rose.customplugin.feature.crate.CrateClaimMenu;
import net.rose.customplugin.feature.crate.CrateCommand;
import net.rose.customplugin.feature.crate.CrateDisplay;
import net.rose.customplugin.feature.crate.CrateListener;
import net.rose.customplugin.feature.crate.CrateManager;
import net.rose.customplugin.feature.crate.CrateOpener;
import net.rose.customplugin.feature.crate.RankKeyCommand;
import net.rose.customplugin.feature.crate.editor.AnvilPrompt;
import net.rose.customplugin.feature.crate.editor.ChatPrompt;
import net.rose.customplugin.feature.crate.editor.CrateEditor;
import net.rose.customplugin.feature.events.EventCommand;
import net.rose.customplugin.feature.events.EventLocations;
import net.rose.customplugin.feature.events.EventManager;
import net.rose.customplugin.feature.events.advent.AdventCalendar;
import net.rose.customplugin.feature.events.advent.AdventCommand;
import net.rose.customplugin.feature.events.advent.AdventMenu;
import net.rose.customplugin.feature.events.advent.AdventNpc;
import net.rose.customplugin.feature.events.advent.AdventNpcCommand;
import net.rose.customplugin.feature.events.advent.AdventRewards;
import net.rose.customplugin.feature.events.advent.PeppermintCandy;
import net.rose.customplugin.feature.events.advent.PeppermintCandyListener;
import net.rose.customplugin.feature.events.capture.CapturePoint;
import net.rose.customplugin.feature.events.killtokenrain.KillTokenRain;
import net.rose.customplugin.feature.events.supplydrop.SupplyDrop;
import net.rose.customplugin.feature.events.ticket.EventTicket;
import net.rose.customplugin.feature.events.ticket.EventTicketCommand;
import net.rose.customplugin.feature.events.ticket.EventTicketListener;
import net.rose.customplugin.feature.fishing.FishLootableCommand;
import net.rose.customplugin.feature.fishing.FishingArea;
import net.rose.customplugin.feature.fishing.FishingAreaCommand;
import net.rose.customplugin.feature.fishing.FishingAreaListener;
import net.rose.customplugin.feature.fishing.FishingAreaVisualizer;
import net.rose.customplugin.feature.fishing.FishingLoot;
import net.rose.customplugin.feature.forge.ForgeCommand;
import net.rose.customplugin.feature.forge.ForgeMenu;
import net.rose.customplugin.feature.forge.enchant.Backstab;
import net.rose.customplugin.feature.forge.enchant.Gravity;
import net.rose.customplugin.feature.forge.enchant.MinersTouch;
import net.rose.customplugin.feature.forge.enchant.Horizon;
import net.rose.customplugin.feature.forge.enchant.Slaughter;
import net.rose.customplugin.feature.forge.enchant.Windburstful;
import net.rose.customplugin.feature.killeffect.KillEffectCommand;
import net.rose.customplugin.feature.killeffect.KillEffects;
import net.rose.customplugin.feature.killeffect.KillEffectMenu;
import net.rose.customplugin.feature.killeffect.SnowmanEffect;
import net.rose.customplugin.feature.killeffect.SoulEffect;
import net.rose.customplugin.feature.killeffect.SwordsEffect;
import net.rose.customplugin.feature.killeffect.ChickensEffect;
import net.rose.customplugin.feature.killeffect.SmiteEffect;
import net.rose.customplugin.feature.killeffect.GravestoneEffect;
import net.rose.customplugin.feature.killeffect.BlackHoleEffect;
import net.rose.customplugin.feature.killeffect.FireworksEffect;
import net.rose.customplugin.feature.killeffect.JackpotEffect;
import net.rose.customplugin.feature.leaderboard.LeaderboardCommand;
import net.rose.customplugin.feature.leaderboard.LeaderboardManager;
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
import net.rose.customplugin.listener.FishingWeaponListener;
import net.rose.customplugin.listener.WeaponLoreRefresher;
import net.rose.customplugin.pack.ResourcePackManager;
import net.rose.customplugin.pack.WeaponPackCommand;
import net.rose.customplugin.feature.settings.AnonMode;
import net.rose.customplugin.feature.settings.PlayerSettings;
import net.rose.customplugin.feature.settings.SafeZoneVisibility;
import net.rose.customplugin.feature.settings.SettingsMenu;
import net.rose.customplugin.feature.rules.RulesCommand;
import net.rose.customplugin.feature.rules.RulesDialogs;
import net.rose.customplugin.feature.rules.RulesListener;
import net.rose.customplugin.feature.rules.RulesStore;
import net.rose.customplugin.feature.shop.ShopCommand;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.feature.shop.ShopMenu;
import net.rose.customplugin.feature.shop.ShopkeeperShopListener;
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
import net.rose.customplugin.feature.warp.WarpCommand;
import net.rose.customplugin.feature.warp.WarpListener;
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
import net.rose.customplugin.feature.rank.GradientNametags;
import net.rose.customplugin.feature.rank.NameColors;
import net.rose.customplugin.feature.nocollision.NoCollision;
import net.rose.customplugin.feature.nocollision.NoCollisionCommand;
import net.rose.customplugin.feature.rank.Season1Rank;
import net.rose.customplugin.feature.prestige.Prestige;
import net.rose.customplugin.feature.prestige.PrestigeMenu;
import net.rose.customplugin.feature.prestige.PrestigeStore;
import net.rose.customplugin.feature.prestige.PrestigeTracker;
import net.rose.customplugin.feature.prestige.PrivateVaults;
import net.rose.customplugin.feature.prestige.Raffle;
import net.rose.customplugin.feature.season.SeasonCarryover;
import net.rose.customplugin.feature.season.SeasonCommand;
import net.rose.customplugin.weapon.santachestplate.SantaChestplateListener;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class CustomPlugin extends JavaPlugin {

    private KillToken killToken;
    private PrestigeStore prestigeStore;
    private TeamManager teamManager;
    private WeaponManager weaponManager;
    private WeaponRegistry weaponRegistry;
    private EnchantRegistry enchantRegistry;
    private EnchantStorage enchantStorage;
    private Slaughter slaughter;
    private Customs customs;
    private WeaponCatalog catalog;
    private GlowTeams glowTeams;
    private ResourcePackManager packManager;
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
    private AdventCalendar adventCalendar;
    private SeasonCarryover seasonCarryover;
    private PeppermintCandy peppermintCandy;
    private ShopMenu shopMenu;
    private RemoveWeaponCommand removeWeaponCommand;
    private WeaponRewards weaponRewards;
    private ContractManager contractManager;
    private EventManager eventManager;
    private KillTokenRain killTokenRain;
    private KillEffects killEffects;
    private WarpManager warpManager;
    private LeaderboardManager leaderboard;
    private DisabledWeapons disabledWeapons;
    private CrateOpener crateOpener;
    private AnvilPrompt anvilPrompt;
    private CrateManager crateManager;
    private CrateDisplay crateDisplay;
    private SafeZoneVisibility safeZoneVisibility;
    private AnonMode anonMode;
    private GradientNametags gradientNametags;
    private NoCollision noCollision;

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
        setupResourcePack();
        setupWeaponCommands();
        setupShops();
        setupBank();
        setupUtilityCommands();
        setupWeaponPoints();
        setupRemoveWeapon();
        setupAdvent();
        setupSeasonCarryover();
        setupSeason1Rank();
        new NameColors(this, glowTeams).start();
        setupContracts();
        setupEvents();
        setupBounties();
        setupKillEffects();
        setupLeaderboard();
        setupPrestige(); // after the shops and kill effects, which it adds to
        setupCratesAndFishing();
        setupSlurFilter();
        setupWarps();
        setupTeamCommands(); // needs the warp countdown
        setupSettings(); // after the team chat tag, so Anon Mode's chat format replaces it
        setupRules();
        setupGradientNametags(); // after the settings, which create Anon Mode
        setupNoCollision();
    }

    /** No player collision inside chosen WorldGuard regions (/nocollision). */
    private void setupNoCollision() {
        this.noCollision = new NoCollision(this);
        listen(noCollision);
        noCollision.start();
        bindWithTab("nocollision", new NoCollisionCommand(noCollision));
    }

    private void setupGradientNametags() {
        this.gradientNametags = new GradientNametags(this, anonMode);
        listen(gradientNametags);
        gradientNametags.start();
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

        listen(new KillTokenListener(killToken, () -> killTokenRain == null ? 1 : killTokenRain.tokensPerKill(),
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

    private void setupResourcePack() {
        // The pack is bundled in this jar and served by a built-in HTTP server (see resource-pack in config.yml).
        this.packManager = new ResourcePackManager(this, getFile());
        packManager.start();
        bindWithTab("weaponpack", new WeaponPackCommand(packManager));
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


    private void setupShops() {
        this.shopMenu = new ShopMenu(this, weaponRegistry, weaponLimit, killToken, "Weapon Shop", "weapon",
                id -> sells(ShopCategory.WEAPON, id));
        listen(shopMenu);
        bind("shop", new ShopCommand(shopMenu));
        listen(new ShopkeeperShopListener(this, shopMenu, "shopkeepers.open-shop-names"));
        listen(new ShopCommandGuard(this, "shop", "Use the shop NPC to open the shop."));

        // The armor shop: the same menu, for armor only. Opened by its own NPC, never typed.
        ShopMenu armorShopMenu = new ShopMenu(this, weaponRegistry, weaponLimit, killToken, "Armor Shop", "armor piece",
                id -> sells(ShopCategory.ARMOR, id));
        listen(armorShopMenu);
        bind("armorshop", new ShopCommand(armorShopMenu));
        listen(new ShopkeeperShopListener(this, armorShopMenu, "shopkeepers.open-armor-shop-names"));
        listen(new ShopCommandGuard(this, "armorshop", "Use the Armor Shop NPC to open the armor shop."));
    }

    /** Stored kill tokens. Opened by an NPC: /bank can't be typed. */
    private void setupBank() {
        BankMenu bankMenu = new BankMenu(this, new Bank(this, killToken), combat);
        listen(bankMenu);
        bind("bank", new BankCommand(bankMenu));
        listen(new ShopCommandGuard(this, "bank", "Talk to the Banker NPC to open your bank."));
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


    private void setupAdvent() {
        AdventCalendar advent = new AdventCalendar(this);
        this.adventCalendar = advent;
        AdventRewards.register(advent, killToken, peppermintCandy, weaponRegistry);

        AdventMenu adventMenu = new AdventMenu(this, advent);
        listen(adventMenu);
        // The calendar is only opened by the gingerbread house NPC: /advent can't be typed, same as /shop.
        bind("advent", new AdventCommand(adventMenu));
        listen(new ShopCommandGuard(this, "advent", "Visit the Gingerbread House to open the advent calendar."));

        AdventNpc adventNpc = new AdventNpc(this, adventMenu);
        listen(adventNpc);
        bindWithTab("adventnpc", new AdventNpcCommand(adventNpc, advent));
    }

    /** Keeps the limited weapons players claimed across a season reset, see docs/SEASONS.md. Needs the calendar. */
    private void setupSeasonCarryover() {
        this.seasonCarryover = new SeasonCarryover(this, weaponManager, weaponRegistry, teamManager);
        listen(seasonCarryover);
        bindWithTab("season", new SeasonCommand(seasonCarryover));
    }

    /** The Season 1 rank, the second reward of advent day 25. Needs the calendar and the season carryover. */
    private void setupSeason1Rank() {
        Season1Rank season1Rank = new Season1Rank(this, seasonCarryover);
        season1Rank.setupGroup();
        listen(season1Rank);
        seasonCarryover.onSeasonStart(season1Rank::restore);
        adventCalendar.addBonus(25, "Season 1 rank", season1Rank::award);
    }

    /** Daily contracts. Opened by the Contracts NPC: /contracts can't be typed, same as /shop and /advent. */
    private void setupContracts() {
        // Shared by the contracts and the events: "a random tier 2 weapon" and so on.
        this.weaponRewards = new WeaponRewards(weaponManager, weaponRegistry, weaponLimit, disabledWeapons);

        this.contractManager = new ContractManager(this, weaponRewards, killToken, catalog.turtleArmor());
        contractManager.start();
        listen(new ContractListener(this, contractManager, weaponManager));
        ContractMenu contractMenu = new ContractMenu(this, contractManager);
        listen(contractMenu);
        bind("contracts", new ContractCommand(contractMenu));
        listen(new ShopCommandGuard(this, "contracts", "Talk to the Contracts NPC to open your daily contracts."));
        bindWithTab("contractadmin", new ContractAdminCommand(contractManager));
    }

    /** Server events (supply drop, capture the point, kill token rain) and the tickets that start them. */
    private void setupEvents() {
        // They start on their own (events.* in events.yml) or with /event.
        EventLocations eventLocations = new EventLocations(this);
        this.eventManager = new EventManager(this);
        SupplyDrop supplyDrop = new SupplyDrop(this, eventLocations, weaponRewards, killToken, peppermintCandy);
        listen(supplyDrop);
        eventManager.register(supplyDrop);
        CapturePoint capturePoint = new CapturePoint(this, eventLocations, weaponRewards, killToken);
        listen(capturePoint);
        eventManager.register(capturePoint);
        this.killTokenRain = new KillTokenRain(this, killToken, spawnZone, eventLocations);
        listen(killTokenRain);
        eventManager.register(killTokenRain);
        eventManager.start();
        bindWithTab("event", new EventCommand(eventManager, eventLocations));

        // Event tickets: right-click one to start an event. /eventticket gives them out.
        EventTicket eventTicket = new EventTicket(this);
        listen(new EventTicketListener(this, eventTicket, eventManager));
        bindWithTab("eventticket", new EventTicketCommand(eventTicket, eventManager));
    }

    private void setupBounties() {
        BountyManager bounties = new BountyManager(this, killToken);
        listen(new BountyListener(this, bounties));
        // expire old bounties and refund the tokens
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (BountyManager.Bounty gone : bounties.expireOld()) {
                Component notice = Component.text("The " + gone.total() + " Kill Token bounty on " + gone.name()
                        + " expired, tokens refunded.", NamedTextColor.YELLOW);
                if (getConfig().getBoolean("bounty.broadcast", true)) getServer().broadcast(notice);
            }
        }, 200L, 1200L);
        BountyMenu bountyMenu = new BountyMenu(this, bounties, combat);
        listen(bountyMenu);
        BountyBoardNpc bountyBoard = new BountyBoardNpc(this, bountyMenu);
        listen(bountyBoard);
        bindWithTab("bountyboard", new BountyCommand(bountyBoard, bounties));
    }

    /** Kill effects: played where a player dies to another player, for killers with the effect's permission. */
    private void setupKillEffects() {
        this.killEffects = new KillEffects(this);
        killEffects.register(new SnowmanEffect(this));
        killEffects.register(new SoulEffect(this));
        killEffects.register(new SmiteEffect(this));
        killEffects.register(new GravestoneEffect(this));
        killEffects.register(new BlackHoleEffect(this));
        killEffects.register(new FireworksEffect(this));
        killEffects.register(new JackpotEffect(this));
        killEffects.register(new SwordsEffect(this));
        killEffects.register(new ChickensEffect(this));
        listen(killEffects);
        KillEffectMenu killEffectMenu = new KillEffectMenu(this, killEffects);
        listen(killEffectMenu);
        bindWithTab("killeffect", new KillEffectCommand(killEffects, killEffectMenu));
    }

    /** Prestige levels, their private vaults and token shop, and the 50/50 raffle. */
    private void setupPrestige() {
        this.prestigeStore = new PrestigeStore(this);
        Prestige prestige = new Prestige(this, prestigeStore, weaponManager, id -> sells(ShopCategory.WEAPON, id));
        PrestigeTracker tracker = new PrestigeTracker(prestige, weaponRegistry, deathMessages);
        listen(tracker);
        weaponManager.lastUsed().onUse(tracker::used);
        killEffects.purchases(prestige);
        shopMenu.discounts(prestige::discount);

        PrestigeMenu menu = new PrestigeMenu(prestige, killEffects, weaponRegistry);
        listen(menu);
        bindWithTab("prestige", menu);
        PrivateVaults vaults = new PrivateVaults(prestige, combat);
        listen(vaults);
        bind("pv", vaults);
        Raffle raffle = new Raffle(prestige, killToken);
        listen(raffle);
        bindWithTab("raffle", raffle);
        removeWeaponCommand.addStorage(prestigeStore::removeFromVaults);
    }

    /** Floating leaderboard menu (kills / playtime / deaths / fishing, paged, one view per player). */
    private void setupLeaderboard() {
        this.leaderboard = new LeaderboardManager(this);
        listen(leaderboard);
        leaderboard.start();
        bindWithTab("leaderboard", new LeaderboardCommand(leaderboard));
    }


    /**
     * Crates: right-click a crate block with its key (opening animation), left-click to see the rewards. Made in game
     * with /crate, saved in crates.yml. Holograms and particles show on the crate blocks. Fishing is set up here too:
     * a catch can hand out crate keys, so it needs the crates to exist first.
     */
    private void setupCratesAndFishing() {
        this.crateManager = new CrateManager(this);
        this.crateOpener = new CrateOpener(this, crateManager);
        this.crateDisplay = new CrateDisplay(this, crateManager);
        crateDisplay.start();
        ChatPrompt chatPrompt = new ChatPrompt(this);
        this.anvilPrompt = new AnvilPrompt(this);
        // What a catch turns into (fishing-loot.yml, editable with /fishLootable). It hands out crate keys and kill tokens.
        FishingLoot fishingLoot = new FishingLoot(this, crateManager, killToken, weaponRegistry, disabledWeapons);
        listen(new FishingWeaponListener(this, weaponRegistry, fishingLoot, id -> {
            CustomWeapon weapon = weaponManager.byId(id);
            return !disabledWeapons.isDisabled(id) && (weapon == null || !weapon.isLimited());
        }));
        CrateEditor crateEditor = new CrateEditor(crateManager, crateOpener, chatPrompt, anvilPrompt, fishingLoot);
        listen(chatPrompt);
        listen(anvilPrompt);
        listen(crateEditor);
        listen(crateOpener);
        listen(new CrateListener(crateManager, crateOpener));
        // Claim menu: prizes and keys that did not fit in a full inventory wait here (/claim) instead of hitting the floor.
        CrateClaimMenu claimMenu = new CrateClaimMenu(this, crateManager.claims());
        listen(claimMenu);
        bind("claim", claimMenu);
        bindWithTab("crate", new CrateCommand(crateManager, crateOpener, crateEditor));

        RankKeyCommand rankKeys = new RankKeyCommand(this, crateManager);
        for (String rank : new String[]{"vip", "legend", "mythic"}) bindWithTab(rank, rankKeys);

        // Fishing area: fishing only works inside the area set with /fishingarea (fishing-area.yml).
        FishingArea fishingArea = new FishingArea(this);
        listen(new FishingAreaListener(this, fishingArea));
        bindWithTab("fishingarea", new FishingAreaCommand(fishingArea, new FishingAreaVisualizer(this, fishingArea)));
        bindWithTab("fishlootable", new FishLootableCommand(fishingLoot, crateEditor));
    }

    /** Anti-slur: a slur in chat is a tempban (anti-slur in chat.yml) and the proof is saved to slur-evidence/. */
    private void setupSlurFilter() {
        listen(new SlurFilter(this));
    }

    /** Warps: /warp <name>, run by an NPC, teleports after a countdown (warp.delay-seconds in teams.yml) during which you can't move. */
    private void setupWarps() {
        this.warpManager = new WarpManager(this, combat);
        listen(new WarpListener(warpManager));
        bindWithTab("warp", new WarpCommand(warpManager));
        listen(new ShopCommandGuard(this, "warp", "Talk to a Warp NPC to warp.",
                "customplugin.warp.admin", Set.of("set", "delete", "remove", "del", "list")));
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

    /** /settings: per-player options, including Anon Mode. */
    private void setupSettings() {
        PlayerSettings settings = new PlayerSettings(this);
        this.safeZoneVisibility = new SafeZoneVisibility(this, spawnZone, settings);
        listen(safeZoneVisibility);
        this.anonMode = new AnonMode(this, settings);
        listen(anonMode);
        SettingsMenu menu = new SettingsMenu(settings, cooldownBars, safeZoneVisibility, anonMode, combat);
        listen(menu);
        bind("settings", menu);
    }

    /** The rules dialog on first join, /rules and its in-game editor (rules.yml). */
    private void setupRules() {
        RulesStore store = new RulesStore(this);
        RulesDialogs dialogs = new RulesDialogs(store);
        RulesListener listener = new RulesListener(this, store, dialogs);
        listen(listener);
        bindWithTab("rules", new RulesCommand(this, store, dialogs, listener));
    }

    private void listen(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }

    /** Sets the executor of a command from plugin.yml (a command that is not declared there is skipped). */
    private void bind(String name, CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command != null) command.setExecutor(executor);
    }

    /** Like {@link #bind}, for an executor that also tab completes. */
    private <T extends CommandExecutor & TabCompleter> void bindWithTab(String name, T executor) {
        PluginCommand command = getCommand(name);
        if (command == null) return;
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    /** Whether the shop of this category lists the id: sold in the shop, and not disabled with /customweapon disable. */
    private boolean sells(ShopCategory category, String id) {
        return shopCategoryOf(id) == category && soldInShop(id) && !disabledWeapons.isDisabled(id);
    }

    /** Whether the shop may list this id (seasonal weapons such as the Peppermint Cutlass are not sold). */
    private boolean soldInShop(String id) {
        CustomWeapon weapon = weaponManager.byId(id);
        return weapon == null || weapon.isSoldInShop();
    }

    /** Which shop sells this registered id; anything unknown counts as a weapon. */
    private ShopCategory shopCategoryOf(String id) {
        CustomWeapon weapon = weaponManager.byId(id);
        return weapon == null ? ShopCategory.WEAPON : weapon.shopCategory();
    }

    @Override
    public void onDisable() {
        if (packManager != null) packManager.stop();
        if (safeZoneVisibility != null) safeZoneVisibility.shutdown();
        if (gradientNametags != null) gradientNametags.shutdown();
        if (anonMode != null) anonMode.shutdown();
        // Make sure the advent claims are on disk, so a restart never forgets which days were opened.
        if (adventCalendar != null) adventCalendar.save();
        if (seasonCarryover != null) seasonCarryover.save();
        if (contractManager != null) contractManager.shutdown();
        if (eventManager != null) eventManager.shutdown();
        if (killEffects != null) killEffects.shutdown();
        if (anvilPrompt != null) anvilPrompt.shutdown();
        if (crateOpener != null) crateOpener.shutdown(); // anyone mid-spin gets their prize now
        if (crateDisplay != null) crateDisplay.shutdown();
        if (crateManager != null) crateManager.shutdown();
        if (warpManager != null) warpManager.shutdown();
        if (noCollision != null) noCollision.shutdown();
        if (leaderboard != null) leaderboard.shutdown();
        if (prestigeStore != null) prestigeStore.shutdown();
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