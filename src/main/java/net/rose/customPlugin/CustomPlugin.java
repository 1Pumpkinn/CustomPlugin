package net.rose.customPlugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.bounty.BountyBoardNpc;
import net.rose.customPlugin.bounty.BountyCommand;
import net.rose.customPlugin.bounty.BountyListener;
import net.rose.customPlugin.bounty.BountyManager;
import net.rose.customPlugin.bounty.BountyMenu;
import net.rose.customPlugin.chat.SlurFilter;
import net.rose.customPlugin.contracts.ContractAdminCommand;
import net.rose.customPlugin.crate.CrateClaimMenu;
import net.rose.customPlugin.crate.CrateCommand;
import net.rose.customPlugin.crate.CrateDisplay;
import net.rose.customPlugin.crate.CrateListener;
import net.rose.customPlugin.crate.CrateManager;
import net.rose.customPlugin.crate.CrateOpener;
import net.rose.customPlugin.crate.editor.AnvilPrompt;
import net.rose.customPlugin.crate.editor.ChatPrompt;
import net.rose.customPlugin.crate.editor.CrateEditor;
import net.rose.customPlugin.fishing.FishLootableCommand;
import net.rose.customPlugin.fishing.FishingArea;
import net.rose.customPlugin.fishing.FishingAreaCommand;
import net.rose.customPlugin.fishing.FishingAreaListener;
import net.rose.customPlugin.fishing.FishingAreaVisualizer;
import net.rose.customPlugin.fishing.FishingLoot;
import net.rose.customPlugin.contracts.ContractCommand;
import net.rose.customPlugin.contracts.ContractListener;
import net.rose.customPlugin.contracts.ContractManager;
import net.rose.customPlugin.contracts.ContractMenu;
import net.rose.customPlugin.events.EventCommand;
import net.rose.customPlugin.events.EventLocations;
import net.rose.customPlugin.events.EventManager;
import net.rose.customPlugin.events.ticket.EventTicket;
import net.rose.customPlugin.events.ticket.EventTicketCommand;
import net.rose.customPlugin.events.ticket.EventTicketListener;
import net.rose.customPlugin.leaderboard.LeaderboardCommand;
import net.rose.customPlugin.leaderboard.LeaderboardManager;
import net.rose.customPlugin.killeffect.KillEffectCommand;
import net.rose.customPlugin.killeffect.KillEffects;
import net.rose.customPlugin.killeffect.SnowmanEffect;
import net.rose.customPlugin.killeffect.SoulEffect;
import net.rose.customPlugin.events.capture.CapturePoint;
import net.rose.customPlugin.events.killtokenrain.KillTokenRain;
import net.rose.customPlugin.events.supplydrop.SupplyDrop;
import net.rose.customPlugin.util.WeaponRewards;
import net.rose.customPlugin.trust.TrustCommand;
import net.rose.customPlugin.trust.TrustManager;
import net.rose.customPlugin.warp.WarpCommand;
import net.rose.customPlugin.warp.WarpListener;
import net.rose.customPlugin.warp.WarpManager;
import net.rose.customPlugin.weapon.peppermintcutlass.PeppermintCutlass;
import net.rose.customPlugin.events.advent.AdventCalendar;
import net.rose.customPlugin.events.advent.AdventCommand;
import net.rose.customPlugin.events.advent.AdventMenu;
import net.rose.customPlugin.events.advent.AdventNpc;
import net.rose.customPlugin.events.advent.AdventNpcCommand;
import net.rose.customPlugin.events.advent.PeppermintCandy;
import net.rose.customPlugin.events.advent.PeppermintCandyListener;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.glow.GlowTeams;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.registry.DisabledWeapons;
import net.rose.customPlugin.api.registry.Customs;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import net.rose.customPlugin.combat.CombatListener;
import net.rose.customPlugin.combat.CombatTeleportGuard;
import net.rose.customPlugin.combat.CombatTagCommand;
import net.rose.customPlugin.combat.ContainerCombatListener;
import net.rose.customPlugin.command.CustomWeaponCommand;
import net.rose.customPlugin.command.ReloadCommand;
import net.rose.customPlugin.command.RemoveWeaponCommand;
import net.rose.customPlugin.limit.WeaponLimit;
import net.rose.customPlugin.limit.WeaponLimitListener;
import net.rose.customPlugin.limit.WeaponLimitNotifier;
import net.rose.customPlugin.limit.WeaponPointsCommand;
import net.rose.customPlugin.limit.WeaponPointsMenu;
import net.rose.customPlugin.pack.ResourcePackManager;
import net.rose.customPlugin.pack.WeaponPackCommand;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.ShopCategory;
import net.rose.customPlugin.shop.ShopCommand;
import net.rose.customPlugin.shop.ShopCommandGuard;
import net.rose.customPlugin.shop.ShopMenu;
import net.rose.customPlugin.shop.ShopkeeperShopListener;
import net.rose.customPlugin.spawn.AbilityZone;
import net.rose.customPlugin.spawn.SpawnZone;
import net.rose.customPlugin.spawn.SpawnZoneCommand;
import net.rose.customPlugin.spawn.SpawnZoneListener;
import net.rose.customPlugin.util.ConfigFiles;
import net.rose.customPlugin.util.ConfigMigrator;
import net.rose.customPlugin.util.WeaponDefaultsSync;
import net.rose.customPlugin.listener.DroppedItemGlowListener;
import net.rose.customPlugin.listener.CustomDeathListener;
import net.rose.customPlugin.command.WeaponCommand;
import net.rose.customPlugin.command.WeaponEnchantCommand;
import net.rose.customPlugin.listener.WeaponLoreRefresher;
import net.rose.customPlugin.weapon.axeblade.AxeBlade;
import net.rose.customPlugin.weapon.bloodthirstscythe.BloodthirstScythe;
import net.rose.customPlugin.weapon.copperblade.CopperBlade;
import net.rose.customPlugin.weapon.disc.WeaponReturns;
import net.rose.customPlugin.weapon.darkmatterblade.DarkMatterBlade;
import net.rose.customPlugin.weapon.energyblade.EnergyBlade;
import net.rose.customPlugin.weapon.frostspear.FrostEffects;
import net.rose.customPlugin.weapon.frostspear.FrostSpear;
import net.rose.customPlugin.weapon.gingerbreadshield.GingerbreadShield;
import net.rose.customPlugin.weapon.frostspear.StunListener;
import net.rose.customPlugin.weapon.siftspear.SiftSpear;
import net.rose.customPlugin.weapon.krampusfork.KrampusFork;
import net.rose.customPlugin.weapon.harpoon.Harpoon;
import net.rose.customPlugin.weapon.hat.Hat;
import net.rose.customPlugin.weapon.huntersbow.HuntersBow;
import net.rose.customPlugin.weapon.plaguescythe.PlagueScythe;
import net.rose.customPlugin.weapon.queenbeecrossbow.QueenBeeCrossbow;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import net.rose.customPlugin.weapon.killtoken.KillTokenListener;
import net.rose.customPlugin.weapon.magneticdisc.MagneticDisc;
import net.rose.customPlugin.weapon.gravestonemace.GravestoneMace;
import net.rose.customPlugin.weapon.metalicmace.MaceDamageCap;
import net.rose.customPlugin.weapon.metalicmace.MaceHitCooldown;
import net.rose.customPlugin.weapon.metalicmace.MetalicMace;
import net.rose.customPlugin.weapon.collar.Collar;
import net.rose.customPlugin.weapon.collar.MuteCollarCommand;
import net.rose.customPlugin.weapon.mimic.MimicWand;
import net.rose.customPlugin.listener.EgapListener;
import net.rose.customPlugin.listener.FishingWeaponListener;
import net.rose.customPlugin.weapon.moleminer.MoleMiner;
import net.rose.customPlugin.weapon.moleminer.ToggleCommand;
import net.rose.customPlugin.weapon.petalblade.PetalBlade;
import net.rose.customPlugin.weapon.shadowdagger.ShadowDagger;
import net.rose.customPlugin.weapon.skullbash.SkullBash;
import net.rose.customPlugin.weapon.snowbow.SnowBow;
import net.rose.customPlugin.weapon.soultotem.SoulTotem;
import net.rose.customPlugin.weapon.tempesttrident.TempestTrident;
import net.rose.customPlugin.weapon.unoreverseshield.UnoReverseShield;
import net.rose.customPlugin.weapon.enderrod.EnderRod;
import net.rose.customPlugin.weapon.firewhip.FireWhip;
import net.rose.customPlugin.weapon.tideblade.TideBlade;
import net.rose.customPlugin.weapon.tricksterbow.TricksterBow;
import net.rose.customPlugin.weapon.rapier.Rapier;
import net.rose.customPlugin.weapon.titanaxe.TitanAxe;
import net.rose.customPlugin.weapon.santahat.SantaHat;
import net.rose.customPlugin.weapon.santahat.SantaHatListener;
import net.rose.customPlugin.weapon.santaboots.SantaBoots;
import net.rose.customPlugin.weapon.santaboots.SantaBootsListener;
import net.rose.customPlugin.weapon.santaleggings.SantaLeggings;
import net.rose.customPlugin.weapon.santaleggings.SantaLeggingsListener;
import net.rose.customPlugin.weapon.turtlearmor.TurtleArmor;
import net.rose.customPlugin.weapon.bonegrinder.Bonegrinder;
import net.rose.customPlugin.weapon.crimsondaggers.CrimsonDaggers;
import net.rose.customPlugin.weapon.roseglaive.RoseGlaive;
import net.rose.customPlugin.weapon.turtlearmor.TurtleArmorListener;
import net.rose.customPlugin.weapon.volcanicaxe.VolcanicAxe;
import net.rose.customPlugin.weapon.zeusdisc.ZeusDisc;
import org.bukkit.command.PluginCommand;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class CustomPlugin extends JavaPlugin {

    private KillToken killToken;
    private WeaponManager weaponManager;
    private GlowTeams glowTeams;
    private ResourcePackManager packManager;
    private CooldownBars cooldownBars;
    private FrostEffects frostEffects;
    private WeaponLimit weaponLimit;
    private WeaponLimitNotifier limitNotifier;
    private CombatListener combat;
    private SpawnZoneListener spawnZoneListener;
    private WeaponReturns weaponReturns;
    private TurtleArmorListener turtleListener;
    private SantaHatListener santaListener;
    private SantaBootsListener santaBootsListener;
    private SantaLeggingsListener santaLeggingsListener;
    private AdventCalendar adventCalendar;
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

    @Override
    public void onEnable() {
        // Creates the config files, and upgrades an older layout to the current one (the old file is backed up).
        ConfigMigrator.run(this);
        // A config.yml that is missing a setting gets it added; values it already has are kept.
        getConfig().options().copyDefaults(true);
        saveConfig();
        this.weaponReturns = new WeaponReturns(this); // a thrown disc that comes home to a full inventory waits for room
        TrueDamage.register(this); // registers its listener; ability damage ignores armor, enchants and resistance
        this.killToken = new KillToken(this);
        DeathMessages deathMessages = new DeathMessages();
        this.frostEffects = new FrostEffects(this, deathMessages, "frost_spear"); // shared by the Frost Spear and the stun listener
        this.cooldownBars = new CooldownBars(this);

        getServer().getPluginManager().registerEvents(new KillTokenListener(killToken,
                () -> killTokenRain == null ? 1 : killTokenRain.tokensPerKill()), this);
        getServer().getPluginManager().registerEvents(deathMessages, this);
        Customs customs = new Customs();
        WeaponRegistry weaponRegistry = new WeaponRegistry();
        this.disabledWeapons = new DisabledWeapons(this); // /customweapon disable: out of the shop, fishing and rewards

        // Every weapon is built on the API (see docs/ADDING_A_WEAPON.md) and registered here, in one line each: the
        // /weapon command, shop, weapon limit, beacon, lore, config entry and listener are all wired by register().
        // This has to come before the weapon limit, dropped-item beacon and shop, which look weapons up when they start.
        // The order is the order of /weapon, the shop and the weapon lists.
        this.glowTeams = new GlowTeams(this);
        this.weaponManager = new WeaponManager(this, customs, weaponRegistry, cooldownBars, deathMessages, glowTeams);
        // Other plugins can reach the weapon API through Bukkit's services manager.
        getServer().getServicesManager().register(WeaponManager.class, weaponManager, this, ServicePriority.Normal);
        getServer().getServicesManager().register(WeaponRegistry.class, weaponRegistry, this, ServicePriority.Normal);
        weaponManager.register(new TideBlade(this).tier(3).price(8));
        weaponManager.register(new VolcanicAxe(this).tier(2).price(48));
        weaponManager.register(new TitanAxe(this).tier(2).price(32));
        weaponManager.register(new Rapier(this).tier(2).price(24));
        weaponManager.register(new FrostSpear(this, frostEffects).tier(2).price(48));
        weaponManager.register(new MetalicMace(this).tier(1).price(80));
        weaponManager.register(new GravestoneMace(this).tier(1).price(128));
        weaponManager.register(new TricksterBow(this).tier(3).price(16));
        weaponManager.register(new ZeusDisc(this).tier(2).price(48));
        weaponManager.register(new PetalBlade(this).tier(3).price(16));
        weaponManager.register(new ShadowDagger(this).tier(3).price(8));
        weaponManager.register(new CrimsonDaggers(this, customs).tier(2).price(32));
        weaponManager.register(new Bonegrinder(this, customs));
        weaponManager.register(new RoseGlaive(this).tier(2).price(40));
        weaponManager.register(new BloodthirstScythe(this).tier(1).price(72));
        weaponManager.register(new TempestTrident(this).tier(2).price(24));
        weaponManager.register(new Harpoon(this).tier(2).price(24));
        weaponManager.register(new Hat(this).tier(2).price(32));
        weaponManager.register(new HuntersBow(this).tier(3).price(16));
        weaponManager.register(new QueenBeeCrossbow(this).tier(3).price(16));
        weaponManager.register(new PlagueScythe(this).tier(3).price(16));
        weaponManager.register(new SkullBash(this).tier(2).price(40));
        weaponManager.register(new UnoReverseShield(this).tier(2).price(32));
        weaponManager.register(new GingerbreadShield(this).limited().notInShop().noNamedRewards().tier(2).price(32));
        weaponManager.register(new SoulTotem(this).tier(1).price(64));
        MoleMiner moleMiner = weaponManager.register(new MoleMiner(this).tier(2).price(32));
        weaponManager.register(new MagneticDisc(this).tier(2).price(48));
        weaponManager.register(new AxeBlade(this).tier(2).price(24));
        weaponManager.register(new FireWhip(this).tier(3).price(24));
        weaponManager.register(new EnderRod(this).tier(3).price(24));
        weaponManager.register(new PeppermintCutlass(this).limited().notInShop().tier(3).price(16));
        weaponManager.register(new SiftSpear(this).tier(3).price(16));
        weaponManager.register(new KrampusFork(this).limited().notInShop().tier(3).price(20));
        weaponManager.register(new SnowBow(this).limited().notInShop().noNamedRewards().tier(2).price(20));
        weaponManager.register(new EnergyBlade(this).tier(2).price(30));
        weaponManager.register(new DarkMatterBlade(this).tier(2).price(24));
        weaponManager.register(new CopperBlade(this).tier(2).price(32));
        // The wand turns into a copy of someone else's weapon; the weapon limit counts that copy as the wand itself.
        MimicWand mimicWand = weaponManager.register(new MimicWand(this).tier(1).price(64));
        customs.registerStandIn(mimicWand.formKey(), mimicWand.id());
        // Admin weapon: /weapon collar only (not sold, not fished, not an event, contract or random reward).
        Collar collar = weaponManager.register(new Collar(this).limited().notInShop().tier(3).points(0));
        PluginCommand muteCollarCommand = getCommand("mutecollar");
        if (muteCollarCommand != null) muteCollarCommand.setExecutor(new MuteCollarCommand(collar));
        TurtleArmor turtleArmor = new TurtleArmor(this);
        turtleArmor.register(weaponManager);
        SantaHat santaHat = weaponManager.register(new SantaHat(this).limited().notInShop().armor().tier(2).price(32).points(1));
        SantaBoots santaBoots = weaponManager.register(new SantaBoots(this).limited().notInShop().armor().tier(2).price(32).points(1));
        SantaLeggings santaLeggings = weaponManager.register(new SantaLeggings(this).limited().notInShop().armor().tier(2).price(32).points(1));
        // weapons.yml starts as a copy of every weapon's own defaults; what the server owner changes there wins.
        weaponManager.installConfigDefaults();
        // A default tier, price or points that an update changed is carried into weapons.yml (unless the server set its own).
        WeaponDefaultsSync.run(this, weaponManager);

        getServer().getPluginManager().registerEvents(new CustomDeathListener(this, customs), this);
        this.weaponLimit = new WeaponLimit(this, customs, disabledWeapons);
        this.limitNotifier = new WeaponLimitNotifier(this, weaponLimit);
        this.turtleListener = new TurtleArmorListener(this, turtleArmor, weaponLimit, cooldownBars);
        getServer().getPluginManager().registerEvents(turtleListener, this);
        this.santaListener = new SantaHatListener(this, santaHat, weaponLimit, glowTeams);
        getServer().getPluginManager().registerEvents(santaListener, this);
        this.santaBootsListener = new SantaBootsListener(this, santaBoots, weaponLimit);
        getServer().getPluginManager().registerEvents(santaBootsListener, this);
        this.santaLeggingsListener = new SantaLeggingsListener(this, santaLeggings, weaponLimit, cooldownBars);
        getServer().getPluginManager().registerEvents(santaLeggingsListener, this);
        weaponManager.offhandRouter().blockOffhandWhen(
                player -> weaponLimit.disabledIn(player, EquipmentSlot.OFF_HAND) != null);
        weaponManager.offhandRouter().disableHandWhen(
                (player, hand) -> weaponLimit.disabledIn(player, hand) != null);
        getServer().getPluginManager().registerEvents(new WeaponLimitListener(weaponLimit, limitNotifier), this);
        this.combat = new CombatListener(this);
        getServer().getPluginManager().registerEvents(combat, this);
        getServer().getPluginManager().registerEvents(new CombatTeleportGuard(combat), this); // no teleporting in combat
        getServer().getPluginManager().registerEvents(new ContainerCombatListener(combat, customs), this);
        TrustManager trustManager = new TrustManager(this);
        TrustManager.init(trustManager); // players who trust each other can't hurt each other with abilities and passives
        PluginCommand trustCommand = getCommand("trust");
        if (trustCommand != null) {
            TrustCommand trust = new TrustCommand(trustManager);
            trustCommand.setExecutor(trust);
            trustCommand.setTabCompleter(trust);
        }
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
        getServer().getPluginManager().registerEvents(new MaceHitCooldown(), this);
        getServer().getPluginManager().registerEvents(new DroppedItemGlowListener(this, killToken, customs), this);

        // The pack is bundled in this jar and served by a built-in HTTP server (see resource-pack in config.yml).
        this.packManager = new ResourcePackManager(this, getFile());
        packManager.start();
        PluginCommand packCommand = getCommand("weaponpack");
        if (packCommand != null) {
            WeaponPackCommand weaponPackCommand = new WeaponPackCommand(packManager);
            packCommand.setExecutor(weaponPackCommand);
            packCommand.setTabCompleter(weaponPackCommand);
        }

        // Weapons keep the lore, damage and so on they were created with, so existing ones are brought up to date when
        // their owner joins, they are picked up or their chest is opened, and all at once on /customplugin reload.
        WeaponLoreRefresher loreRefresher = new WeaponLoreRefresher(weaponRegistry, customs, weaponManager);
        getServer().getPluginManager().registerEvents(loreRefresher, this);

        PluginCommand reloadCommand = getCommand("customplugin");
        if (reloadCommand != null) {
            ReloadCommand reload = new ReloadCommand(this, weaponManager::installConfigDefaults, loreRefresher::refreshAll);
            reloadCommand.setExecutor(reload);
            reloadCommand.setTabCompleter(reload);
        }

        WeaponCommand weaponCommand = new WeaponCommand(weaponRegistry);
        PluginCommand command = getCommand("weapon");
        if (command != null) {
            command.setExecutor(weaponCommand);
            command.setTabCompleter(weaponCommand);
        }

        CustomWeaponCommand customWeaponCommand = new CustomWeaponCommand(weaponRegistry, disabledWeapons);
        PluginCommand customWeapon = getCommand("customweapon");
        if (customWeapon != null) {
            customWeapon.setExecutor(customWeaponCommand);
            customWeapon.setTabCompleter(customWeaponCommand);
        }

        getServer().getPluginManager().registerEvents(new WeaponEnchantCommand(customs), this);

        ShopMenu shopMenu = new ShopMenu(this, weaponRegistry, weaponLimit, killToken, "Weapon Shop", "weapon",
                id -> shopCategoryOf(id) == ShopCategory.WEAPON && soldInShop(id) && !disabledWeapons.isDisabled(id));
        getServer().getPluginManager().registerEvents(shopMenu, this);
        PluginCommand shopCommand = getCommand("shop");
        if (shopCommand != null) {
            shopCommand.setExecutor(new ShopCommand(shopMenu));
        }
        getServer().getPluginManager().registerEvents(
                new ShopkeeperShopListener(this, shopMenu, "shopkeepers.open-shop-names"), this);
        getServer().getPluginManager().registerEvents(
                new ShopCommandGuard(this, "shop", "Use the shop NPC to open the shop."), this);

        // The armor shop: the same menu, for armor only. Opened by its own NPC, never typed.
        ShopMenu armorShopMenu = new ShopMenu(this, weaponRegistry, weaponLimit, killToken, "Armor Shop", "armor piece",
                id -> shopCategoryOf(id) == ShopCategory.ARMOR && soldInShop(id) && !disabledWeapons.isDisabled(id));
        getServer().getPluginManager().registerEvents(armorShopMenu, this);
        PluginCommand armorShopCommand = getCommand("armorshop");
        if (armorShopCommand != null) {
            armorShopCommand.setExecutor(new ShopCommand(armorShopMenu));
        }
        getServer().getPluginManager().registerEvents(
                new ShopkeeperShopListener(this, armorShopMenu, "shopkeepers.open-armor-shop-names"), this);
        getServer().getPluginManager().registerEvents(
                new ShopCommandGuard(this, "armorshop", "Use the Armor Shop NPC to open the armor shop."), this);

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

        PeppermintCandy peppermintCandy = new PeppermintCandy(this);
        getServer().getPluginManager().registerEvents(new PeppermintCandyListener(peppermintCandy), this);

        // /removeweapon <item> <player|all>: every weapon and armor piece, plus the candy.
        RemoveWeaponCommand removeWeapon = new RemoveWeaponCommand(this);
        for (CustomWeapon weapon : weaponManager.all()) removeWeapon.addMatcher(weapon.id(), weapon::isWeapon);
        removeWeapon.addMatcher("peppermintcandy", peppermintCandy::isCandy);
        getServer().getPluginManager().registerEvents(removeWeapon, this);
        PluginCommand removeWeaponCommand = getCommand("removeweapon");
        if (removeWeaponCommand != null) {
            removeWeaponCommand.setExecutor(removeWeapon);
            removeWeaponCommand.setTabCompleter(removeWeapon);
        }

        // One line per day, from 1 to 24. A day with no line shows a closed door that says it is empty.
        AdventCalendar advent = new AdventCalendar(this);
        this.adventCalendar = advent;
        advent.addReward(1, "8 Kill Tokens", () -> killToken.create(8));
        advent.addReward(2, "Peppermint Candy", peppermintCandy::create);
        advent.addReward(3, "Axe Blade", () -> weaponRegistry.create("axeblade"));
        advent.addReward(4, "16 Kill Tokens", () -> killToken.create(16));
        advent.addReward(5, "Peppermint Cutlass", () -> weaponRegistry.create("peppermintcutlass"));
        advent.addReward(6, "Magnetic Disc", () -> weaponRegistry.create("magneticdisc"));
        advent.addReward(7, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(8, "Santa Hat", () -> weaponRegistry.create("santahat"));
        advent.addReward(9, "Tempest Trident", () -> weaponRegistry.create("tempesttrident"));
        advent.addReward(10, "Gingerbread Shield", () -> weaponRegistry.create("gingerbreadshield"));
        advent.addReward(11, "Coal", () -> {    org.bukkit.inventory.ItemStack coal = new org.bukkit.inventory.ItemStack(org.bukkit.Material.COAL, 1);org.bukkit.inventory.meta.ItemMeta coalMeta = coal.getItemMeta();coalMeta.displayName(net.kyori.adventure.text.Component.text("You were naughty this year").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));coal.setItemMeta(coalMeta);return coal;});
        advent.addReward(12, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(13, "Santa Boots", () -> weaponRegistry.create("santaboots"));
        advent.addReward(14, "Frost Spear", () -> weaponRegistry.create("frostspear"));
        advent.addReward(15, "Krampus Fork", () -> weaponRegistry.create("krampusfork"));
        advent.addReward(16, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(17, "Santa Leggings", () -> weaponRegistry.create("santaleggings"));
        advent.addReward(18, "Soul Totem", () -> weaponRegistry.create("soultotem"));
        advent.addReward(19, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(20, "Snow Bow", () -> weaponRegistry.create("snowbow"));
        advent.addReward(21, "Bloodthirst Scythe", () -> weaponRegistry.create("bloodthristscythe"));
        advent.addReward(22, "48 Kill Tokens", () -> killToken.create(48));

        AdventMenu adventMenu = new AdventMenu(this, advent);
        getServer().getPluginManager().registerEvents(adventMenu, this);
        // The calendar is only opened by the gingerbread house NPC: /advent can't be typed, same as /shop.
        PluginCommand adventCommand = getCommand("advent");
        if (adventCommand != null) {
            adventCommand.setExecutor(new AdventCommand(adventMenu));
        }
        getServer().getPluginManager().registerEvents(
                new ShopCommandGuard(this, "advent", "Visit the Gingerbread House to open the advent calendar."), this);

        AdventNpc adventNpc = new AdventNpc(this, adventMenu);
        getServer().getPluginManager().registerEvents(adventNpc, this);
        PluginCommand adventNpcCommand = getCommand("adventnpc");
        if (adventNpcCommand != null) {
            AdventNpcCommand adventNpcExecutor = new AdventNpcCommand(adventNpc, advent);
            adventNpcCommand.setExecutor(adventNpcExecutor);
            adventNpcCommand.setTabCompleter(adventNpcExecutor);
        }

        // Shared by the contracts and the events: "a random tier 2 weapon" and so on.
        WeaponRewards weaponRewards = new WeaponRewards(weaponManager, weaponRegistry, weaponLimit, disabledWeapons);

        // Daily contracts. Opened by the Contracts NPC: /contracts can't be typed, same as /shop and /advent.
        this.contractManager = new ContractManager(this, weaponRewards, killToken, turtleArmor);
        contractManager.start();
        getServer().getPluginManager().registerEvents(new ContractListener(this, contractManager, weaponManager), this);
        ContractMenu contractMenu = new ContractMenu(this, contractManager);
        getServer().getPluginManager().registerEvents(contractMenu, this);
        PluginCommand contractsCommand = getCommand("contracts");
        if (contractsCommand != null) {
            contractsCommand.setExecutor(new ContractCommand(contractMenu));
        }
        getServer().getPluginManager().registerEvents(
                new ShopCommandGuard(this, "contracts", "Talk to the Contracts NPC to open your daily contracts.", "customplugin.contracts.admin"), this);
        PluginCommand contractAdminCommand = getCommand("contractadmin");
        if (contractAdminCommand != null) {
            ContractAdminCommand contractAdmin = new ContractAdminCommand(contractManager);
            contractAdminCommand.setExecutor(contractAdmin);
            contractAdminCommand.setTabCompleter(contractAdmin);
        }

        // Server events: the supply drop and capture the point. They start on their own (events.* in config.yml) or with /event.
        EventLocations eventLocations = new EventLocations(this);
        this.eventManager = new EventManager(this);
        SupplyDrop supplyDrop = new SupplyDrop(this, eventLocations, weaponRewards, killToken, peppermintCandy);
        getServer().getPluginManager().registerEvents(supplyDrop, this);
        eventManager.register(supplyDrop);
        CapturePoint capturePoint = new CapturePoint(this, eventLocations, weaponRewards, killToken);
        getServer().getPluginManager().registerEvents(capturePoint, this);
        eventManager.register(capturePoint);
        this.killTokenRain = new KillTokenRain(this, killToken, spawnZone, eventLocations);
        getServer().getPluginManager().registerEvents(killTokenRain, this);
        eventManager.register(killTokenRain);
        eventManager.start();
        PluginCommand eventCommand = getCommand("event");
        if (eventCommand != null) {
            EventCommand eventExecutor = new EventCommand(eventManager, eventLocations);
            eventCommand.setExecutor(eventExecutor);
            eventCommand.setTabCompleter(eventExecutor);
        }

        // Event tickets: right-click one to start an event. /eventticket gives them out.
        EventTicket eventTicket = new EventTicket(this);
        getServer().getPluginManager().registerEvents(new EventTicketListener(this, eventTicket, eventManager), this);
        PluginCommand eventTicketCommand = getCommand("eventticket");
        if (eventTicketCommand != null) {
            EventTicketCommand ticketExecutor = new EventTicketCommand(eventTicket, eventManager);
            eventTicketCommand.setExecutor(ticketExecutor);
            eventTicketCommand.setTabCompleter(ticketExecutor);
        }

        // Bounties
        BountyManager bounties = new BountyManager(this, killToken);
        getServer().getPluginManager().registerEvents(new BountyListener(this, bounties), this);
        // expire old bounties and refund the tokens
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (BountyManager.Bounty gone : bounties.expireOld()) {
                Component notice = Component.text("The " + gone.total() + " Kill Token bounty on " + gone.name()
                        + " expired, tokens refunded.", NamedTextColor.YELLOW);
                if (getConfig().getBoolean("bounty.broadcast", true)) getServer().broadcast(notice);
            }
        }, 200L, 1200L);
        BountyMenu bountyMenu = new BountyMenu(this, bounties, combat);
        getServer().getPluginManager().registerEvents(bountyMenu, this);
        BountyBoardNpc bountyBoard = new BountyBoardNpc(this, bountyMenu);
        getServer().getPluginManager().registerEvents(bountyBoard, this);
        PluginCommand bountyCommand = getCommand("bountyboard");
        if (bountyCommand != null) {
            BountyCommand bountyExecutor = new BountyCommand(bountyBoard, bounties);
            bountyCommand.setExecutor(bountyExecutor);
            bountyCommand.setTabCompleter(bountyExecutor);
        }

        // Kill effects: played where a player dies to another player, for killers with the effect's permission.
        this.killEffects = new KillEffects(this);
        killEffects.register(new SnowmanEffect(this));
        killEffects.register(new SoulEffect(this));
        getServer().getPluginManager().registerEvents(killEffects, this);
        PluginCommand killEffectCommand = getCommand("killeffect");
        if (killEffectCommand != null) {
            KillEffectCommand killEffectExecutor = new KillEffectCommand(killEffects);
            killEffectCommand.setExecutor(killEffectExecutor);
            killEffectCommand.setTabCompleter(killEffectExecutor);
        }

        // Floating leaderboard menu (kills / playtime / deaths, paged, one view per player).
        this.leaderboard = new LeaderboardManager(this);
        getServer().getPluginManager().registerEvents(leaderboard, this);
        leaderboard.start();
        PluginCommand leaderboardCommand = getCommand("leaderboard");
        if (leaderboardCommand != null) {
            LeaderboardCommand leaderboardExecutor = new LeaderboardCommand(leaderboard);
            leaderboardCommand.setExecutor(leaderboardExecutor);
            leaderboardCommand.setTabCompleter(leaderboardExecutor);
        }

        // Crates: right-click a crate block with its key (opening animation), left-click to see the rewards.
        // Made in game with /crate, saved in crates.yml. Holograms and particles show on the crate blocks.
        this.crateManager = new CrateManager(this);
        this.crateOpener = new CrateOpener(this, crateManager);
        this.crateDisplay = new CrateDisplay(this, crateManager);
        crateDisplay.start();
        ChatPrompt chatPrompt = new ChatPrompt(this);
        this.anvilPrompt = new AnvilPrompt(this);
        // Fishing: what a catch turns into (fishing-loot.yml, editable with /fishLootable). It hands out crate keys and
        // kill tokens, so it is set up here, after the crates exist.
        FishingLoot fishingLoot = new FishingLoot(this, crateManager, killToken);
        getServer().getPluginManager().registerEvents(new FishingWeaponListener(this, weaponRegistry, fishingLoot, id -> {
            CustomWeapon weapon = weaponManager.byId(id);
            return !disabledWeapons.isDisabled(id) && (weapon == null || !weapon.isLimited());
        }), this);
        CrateEditor crateEditor = new CrateEditor(crateManager, crateOpener, chatPrompt, anvilPrompt, fishingLoot);
        getServer().getPluginManager().registerEvents(chatPrompt, this);
        getServer().getPluginManager().registerEvents(anvilPrompt, this);
        getServer().getPluginManager().registerEvents(crateEditor, this);
        getServer().getPluginManager().registerEvents(crateOpener, this);
        getServer().getPluginManager().registerEvents(new CrateListener(crateManager, crateOpener), this);
        // Claim menu: prizes and keys that did not fit in a full inventory wait here (/claim) instead of hitting the floor.
        CrateClaimMenu claimMenu = new CrateClaimMenu(this, crateManager.claims());
        getServer().getPluginManager().registerEvents(claimMenu, this);
        PluginCommand claimCommand = getCommand("claim");
        if (claimCommand != null) claimCommand.setExecutor(claimMenu);
        PluginCommand crateCommand = getCommand("crate");
        if (crateCommand != null) {
            CrateCommand crateExecutor = new CrateCommand(crateManager, crateOpener, crateEditor);
            crateCommand.setExecutor(crateExecutor);
            crateCommand.setTabCompleter(crateExecutor);
        }

        // Fishing area: fishing only works inside the area set with /fishingarea (fishing-area.yml).
        FishingArea fishingArea = new FishingArea(this);
        getServer().getPluginManager().registerEvents(new FishingAreaListener(this, fishingArea), this);
        PluginCommand fishingAreaCommand = getCommand("fishingarea");
        if (fishingAreaCommand != null) {
            FishingAreaCommand fishingAreaExecutor = new FishingAreaCommand(fishingArea, new FishingAreaVisualizer(this, fishingArea));
            fishingAreaCommand.setExecutor(fishingAreaExecutor);
            fishingAreaCommand.setTabCompleter(fishingAreaExecutor);
        }

        PluginCommand fishLootableCommand = getCommand("fishlootable");
        if (fishLootableCommand != null) {
            FishLootableCommand fishLootableExecutor = new FishLootableCommand(fishingLoot, crateEditor);
            fishLootableCommand.setExecutor(fishLootableExecutor);
            fishLootableCommand.setTabCompleter(fishLootableExecutor);
        }

        // Anti-slur: a slur in chat is a tempban (anti-slur in config.yml) and the proof is saved to slur-evidence/.
        getServer().getPluginManager().registerEvents(new SlurFilter(this), this);

        // Warps: /warp <name> teleports after a countdown (warp.delay-seconds in config.yml) during which you can't move.
        this.warpManager = new WarpManager(this, combat);
        getServer().getPluginManager().registerEvents(new WarpListener(warpManager), this);
        PluginCommand warpCommand = getCommand("warp");
        if (warpCommand != null) {
            WarpCommand warpExecutor = new WarpCommand(warpManager);
            warpCommand.setExecutor(warpExecutor);
            warpCommand.setTabCompleter(warpExecutor);
        }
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
        // Make sure the advent claims are on disk, so a restart never forgets which days were opened.
        if (adventCalendar != null) adventCalendar.save();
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
        TrustManager.shutdown();
        if (spawnZoneListener != null) spawnZoneListener.shutdown();
        if (weaponLimit != null) weaponLimit.shutdown();
        if (turtleListener != null) turtleListener.shutdown();
        if (santaListener != null) santaListener.shutdown();
        if (santaBootsListener != null) santaBootsListener.shutdown();
        if (santaLeggingsListener != null) santaLeggingsListener.shutdown();
        if (cooldownBars != null) cooldownBars.shutdown();
        if (frostEffects != null) frostEffects.shutdown();
        // Each weapon ends what it has running: flights, displays, tasks and its effects.
        if (weaponManager != null) weaponManager.shutdown();
        if (glowTeams != null) glowTeams.shutdown(); // after the weapons, which may still clear their glows
        // After the weapons: discs that just came home to a full inventory are saved on their owners.
        if (weaponReturns != null) weaponReturns.shutdown();
        AbilityZone.shutdown();
    }

    public KillToken getKillToken() {
        return killToken;
    }

    /** The weapon framework: registering weapons, /weapon id lookups, the offhand router. Also on the services manager. */
    public WeaponManager getWeaponManager() {
        return weaponManager;
    }
}