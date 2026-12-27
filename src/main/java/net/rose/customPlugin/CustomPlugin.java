package net.rose.customPlugin;

import net.rose.customPlugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.motion.Glide;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.ShopCategory;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.glow.GlowTeams;
import net.rose.customPlugin.api.registry.Customs;
import net.rose.customPlugin.api.registry.DisabledWeapons;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import net.rose.customPlugin.bounty.BountyBoardNpc;
import net.rose.customPlugin.bounty.BountyCommand;
import net.rose.customPlugin.bounty.BountyListener;
import net.rose.customPlugin.bounty.BountyManager;
import net.rose.customPlugin.bounty.BountyMenu;
import net.rose.customPlugin.chat.SlurFilter;
import net.rose.customPlugin.combat.CombatListener;
import net.rose.customPlugin.combat.CombatTagCommand;
import net.rose.customPlugin.combat.CombatTeleportGuard;
import net.rose.customPlugin.combat.ContainerCombatListener;
import net.rose.customPlugin.command.CustomWeaponCommand;
import net.rose.customPlugin.command.ReloadCommand;
import net.rose.customPlugin.command.TestDummyCommand;
import net.rose.customPlugin.command.RemoveWeaponCommand;
import net.rose.customPlugin.command.WeaponCommand;
import net.rose.customPlugin.command.WeaponEnchantCommand;
import net.rose.customPlugin.contracts.ContractAdminCommand;
import net.rose.customPlugin.contracts.ContractCommand;
import net.rose.customPlugin.contracts.ContractListener;
import net.rose.customPlugin.contracts.ContractManager;
import net.rose.customPlugin.contracts.ContractMenu;
import net.rose.customPlugin.crate.CrateClaimMenu;
import net.rose.customPlugin.crate.CrateCommand;
import net.rose.customPlugin.crate.CrateDisplay;
import net.rose.customPlugin.crate.CrateListener;
import net.rose.customPlugin.crate.CrateManager;
import net.rose.customPlugin.crate.CrateOpener;
import net.rose.customPlugin.crate.editor.AnvilPrompt;
import net.rose.customPlugin.crate.editor.ChatPrompt;
import net.rose.customPlugin.crate.editor.CrateEditor;
import net.rose.customPlugin.events.EventCommand;
import net.rose.customPlugin.events.EventLocations;
import net.rose.customPlugin.events.EventManager;
import net.rose.customPlugin.events.advent.AdventCalendar;
import net.rose.customPlugin.events.advent.AdventCommand;
import net.rose.customPlugin.events.advent.AdventMenu;
import net.rose.customPlugin.events.advent.AdventNpc;
import net.rose.customPlugin.events.advent.AdventNpcCommand;
import net.rose.customPlugin.events.advent.AdventRewards;
import net.rose.customPlugin.events.advent.PeppermintCandy;
import net.rose.customPlugin.events.advent.PeppermintCandyListener;
import net.rose.customPlugin.events.capture.CapturePoint;
import net.rose.customPlugin.events.killtokenrain.KillTokenRain;
import net.rose.customPlugin.events.supplydrop.SupplyDrop;
import net.rose.customPlugin.events.ticket.EventTicket;
import net.rose.customPlugin.events.ticket.EventTicketCommand;
import net.rose.customPlugin.events.ticket.EventTicketListener;
import net.rose.customPlugin.fishing.FishLootableCommand;
import net.rose.customPlugin.fishing.FishingArea;
import net.rose.customPlugin.fishing.FishingAreaCommand;
import net.rose.customPlugin.fishing.FishingAreaListener;
import net.rose.customPlugin.fishing.FishingAreaVisualizer;
import net.rose.customPlugin.fishing.FishingLoot;
import net.rose.customPlugin.killeffect.KillEffectCommand;
import net.rose.customPlugin.killeffect.KillEffects;
import net.rose.customPlugin.killeffect.SnowmanEffect;
import net.rose.customPlugin.killeffect.SoulEffect;
import net.rose.customPlugin.killeffect.SwordsEffect;
import net.rose.customPlugin.killeffect.ChickensEffect;
import net.rose.customPlugin.killeffect.SmiteEffect;
import net.rose.customPlugin.killeffect.GravestoneEffect;
import net.rose.customPlugin.killeffect.BlackHoleEffect;
import net.rose.customPlugin.killeffect.FireworksEffect;
import net.rose.customPlugin.killeffect.JackpotEffect;
import net.rose.customPlugin.leaderboard.LeaderboardCommand;
import net.rose.customPlugin.leaderboard.LeaderboardManager;
import net.rose.customPlugin.limit.WeaponLimit;
import net.rose.customPlugin.limit.WeaponLimitListener;
import net.rose.customPlugin.limit.WeaponLimitNotifier;
import net.rose.customPlugin.limit.WeaponPointsCommand;
import net.rose.customPlugin.limit.WeaponPointsMenu;
import net.rose.customPlugin.listener.CustomDeathListener;
import net.rose.customPlugin.listener.DroppedItemGlowListener;
import net.rose.customPlugin.listener.BowBoostListener;
import net.rose.customPlugin.listener.EgapListener;
import net.rose.customPlugin.listener.FishingWeaponListener;
import net.rose.customPlugin.listener.WeaponLoreRefresher;
import net.rose.customPlugin.pack.ResourcePackManager;
import net.rose.customPlugin.pack.WeaponPackCommand;
import net.rose.customPlugin.settings.AnonMode;
import net.rose.customPlugin.settings.PlayerSettings;
import net.rose.customPlugin.settings.SafeZoneVisibility;
import net.rose.customPlugin.settings.SettingsMenu;
import net.rose.customPlugin.shop.ShopCommand;
import net.rose.customPlugin.shop.ShopCommandGuard;
import net.rose.customPlugin.shop.ShopMenu;
import net.rose.customPlugin.shop.ShopkeeperShopListener;
import net.rose.customPlugin.spawn.AbilityZone;
import net.rose.customPlugin.spawn.SpawnZone;
import net.rose.customPlugin.spawn.SpawnZoneCommand;
import net.rose.customPlugin.spawn.SpawnZoneListener;
import net.rose.customPlugin.team.TeamCommand;
import net.rose.customPlugin.team.TeamListener;
import net.rose.customPlugin.team.TeamManager;
import net.rose.customPlugin.team.TeamUpgradeMenu;
import net.rose.customPlugin.util.ConfigFiles;
import net.rose.customPlugin.util.ConfigMigrator;
import net.rose.customPlugin.util.WeaponDefaultsSync;
import net.rose.customPlugin.util.WeaponRewards;
import net.rose.customPlugin.warp.WarpCommand;
import net.rose.customPlugin.warp.WarpListener;
import net.rose.customPlugin.warp.WarpManager;
import net.rose.customPlugin.weapon.WeaponCatalog;
import net.rose.customPlugin.weapon.collar.MuteCollarCommand;
import net.rose.customPlugin.weapon.disc.WeaponReturns;
import net.rose.customPlugin.weapon.frostspear.FrostEffects;
import net.rose.customPlugin.weapon.frostspear.StunListener;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import net.rose.customPlugin.weapon.killtoken.KillTokenListener;
import net.rose.customPlugin.weapon.metalicmace.MaceDamageCap;
import net.rose.customPlugin.weapon.metalicmace.MaceHitCooldown;
import net.rose.customPlugin.weapon.moleminer.ToggleCommand;
import net.rose.customPlugin.weapon.santaboots.SantaBootsListener;
import net.rose.customPlugin.weapon.santahat.SantaHatListener;
import net.rose.customPlugin.weapon.santaleggings.SantaLeggingsListener;
import net.rose.customPlugin.weapon.turtlearmor.TurtleArmorListener;
import net.rose.customPlugin.rank.Season1Rank;
import net.rose.customPlugin.season.SeasonCarryover;
import net.rose.customPlugin.season.SeasonCommand;
import net.rose.customPlugin.weapon.santachestplate.SantaChestplateListener;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class CustomPlugin extends JavaPlugin {

    private KillToken killToken;
    private TeamManager teamManager;
    private WeaponManager weaponManager;
    private WeaponRegistry weaponRegistry;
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
        setupWeaponLimit();
        setupCombat();
        setupTeamsAndSpawn();
        setupWeaponListeners();
        setupResourcePack();
        setupWeaponCommands();
        setupShops();
        setupUtilityCommands();
        setupWeaponPoints();
        setupRemoveWeapon();
        setupAdvent();
        setupSeasonCarryover();
        setupSeason1Rank();
        setupContracts();
        setupEvents();
        setupBounties();
        setupKillEffects();
        setupLeaderboard();
        setupCratesAndFishing();
        setupSlurFilter();
        setupWarps();
        setupTeamCommands(); // needs the warp countdown
        setupSettings(); // after the team chat tag, so Anon Mode's chat format replaces it
    }


    private void loadConfig() {
        // Creates the config files, and upgrades an older layout to the current one (the old file is backed up).
        ConfigMigrator.run(this);
        // A config.yml that is missing a setting gets it added; values it already has are kept.
        getConfig().options().copyDefaults(true);
        saveConfig();
    }

    /** The pieces every weapon is built on: kill tokens, cooldown bars, death messages, glow, the manager itself. */
    private void setupWeaponFramework() {
        this.weaponReturns = new WeaponReturns(this); // a thrown disc that comes home to a full inventory waits for room
        TrueDamage.register(this); // registers its listener; ability damage ignores armor, enchants and resistance
        this.killToken = new KillToken(this);
        this.deathMessages = new DeathMessages();
        this.frostEffects = new FrostEffects(this, deathMessages, "frost_spear"); // shared by the Frost Spear and the stun listener
        this.cooldownBars = new CooldownBars(this);

        listen(new KillTokenListener(killToken, () -> killTokenRain == null ? 1 : killTokenRain.tokensPerKill()));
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
        listen(new EgapListener());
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
        WeaponLoreRefresher loreRefresher = new WeaponLoreRefresher(this, weaponRegistry, customs, weaponManager);
        listen(loreRefresher);
        bindWithTab("customplugin", new ReloadCommand(this, weaponManager::installConfigDefaults, loreRefresher::refreshAll));
        bindWithTab("weapon", new WeaponCommand(weaponRegistry));
        bindWithTab("customweapon", new CustomWeaponCommand(weaponRegistry, disabledWeapons));
        listen(new WeaponEnchantCommand(customs));
        TestDummyCommand testDummy = new TestDummyCommand(this, weaponRegistry);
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

    private void setupUtilityCommands() {
        bindWithTab("toggle", new ToggleCommand(catalog.moleMiner()));
        bindWithTab("combattag", new CombatTagCommand(combat));
    }

    private void setupWeaponPoints() {
        WeaponPointsMenu weaponPointsMenu = new WeaponPointsMenu(this, weaponLimit, shopMenu);
        listen(weaponPointsMenu);
        bind("weaponpoints", new WeaponPointsCommand(weaponPointsMenu));
    }

    /** /removeweapon <item> <player|all>: every weapon and armor piece, plus the candy. */
    private void setupRemoveWeapon() {
        this.peppermintCandy = new PeppermintCandy(this);
        listen(new PeppermintCandyListener(peppermintCandy));

        RemoveWeaponCommand removeWeapon = new RemoveWeaponCommand(this);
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
        this.seasonCarryover = new SeasonCarryover(this, weaponManager, weaponRegistry);
        adventCalendar.onClaim(seasonCarryover::recordClaim);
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
        listen(new ShopCommandGuard(this, "contracts", "Talk to the Contracts NPC to open your daily contracts.",
                "customplugin.contracts.admin"));
        bindWithTab("contractadmin", new ContractAdminCommand(contractManager));
    }

    /** Server events (supply drop, capture the point, kill token rain) and the tickets that start them. */
    private void setupEvents() {
        // They start on their own (events.* in config.yml) or with /event.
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
        bindWithTab("killeffect", new KillEffectCommand(killEffects));
    }

    /** Floating leaderboard menu (kills / playtime / deaths, paged, one view per player). */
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

        // Fishing area: fishing only works inside the area set with /fishingarea (fishing-area.yml).
        FishingArea fishingArea = new FishingArea(this);
        listen(new FishingAreaListener(this, fishingArea));
        bindWithTab("fishingarea", new FishingAreaCommand(fishingArea, new FishingAreaVisualizer(this, fishingArea)));
        bindWithTab("fishlootable", new FishLootableCommand(fishingLoot, crateEditor));
    }

    /** Anti-slur: a slur in chat is a tempban (anti-slur in config.yml) and the proof is saved to slur-evidence/. */
    private void setupSlurFilter() {
        listen(new SlurFilter(this));
    }

    /** Warps: /warp <name> teleports after a countdown (warp.delay-seconds in config.yml) during which you can't move. */
    private void setupWarps() {
        this.warpManager = new WarpManager(this, combat);
        listen(new WarpListener(warpManager));
        bindWithTab("warp", new WarpCommand(warpManager));
    }

    private void setupTeamCommands() {
        TeamListener teamListener = new TeamListener(this, teamManager, combat);
        listen(teamListener);
        TeamUpgradeMenu teamUpgrades = new TeamUpgradeMenu(teamManager, killToken);
        listen(teamUpgrades);
        TeamCommand teamCommand = new TeamCommand(this, teamManager, teamListener, teamUpgrades, warpManager, combat);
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
        if (leaderboard != null) leaderboard.shutdown();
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