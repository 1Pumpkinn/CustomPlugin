package net.rose.customPlugin.weapon;

import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.api.registry.Customs;
import net.rose.customPlugin.weapon.axeblade.AxeBlade;
import net.rose.customPlugin.weapon.bloodthirstscythe.BloodthirstScythe;
import net.rose.customPlugin.weapon.bonegrinder.Bonegrinder;
import net.rose.customPlugin.weapon.collar.Collar;
import net.rose.customPlugin.weapon.copperblade.CopperBlade;
import net.rose.customPlugin.weapon.crimsondaggers.CrimsonDaggers;
import net.rose.customPlugin.weapon.darkmatterblade.DarkMatterBlade;
import net.rose.customPlugin.weapon.enderrod.EnderRod;
import net.rose.customPlugin.weapon.energyblade.EnergyBlade;
import net.rose.customPlugin.weapon.firewhip.FireWhip;
import net.rose.customPlugin.weapon.frostspear.FrostEffects;
import net.rose.customPlugin.weapon.frostspear.FrostSpear;
import net.rose.customPlugin.weapon.gingerbreadshield.GingerbreadShield;
import net.rose.customPlugin.weapon.gravestonemace.GravestoneMace;
import net.rose.customPlugin.weapon.harpoon.Harpoon;
import net.rose.customPlugin.weapon.gridbreaker.Gridbreaker;
import net.rose.customPlugin.weapon.hat.Hat;
import net.rose.customPlugin.weapon.huntersbow.HuntersBow;
import net.rose.customPlugin.weapon.krampusfork.KrampusFork;
import net.rose.customPlugin.weapon.magneticdisc.MagneticDisc;
import net.rose.customPlugin.weapon.metalicmace.MetalicMace;
import net.rose.customPlugin.weapon.mimic.MimicWand;
import net.rose.customPlugin.weapon.moleminer.MoleMiner;
import net.rose.customPlugin.weapon.peppermintcutlass.PeppermintCutlass;
import net.rose.customPlugin.weapon.petalblade.PetalBlade;
import net.rose.customPlugin.weapon.plaguescythe.PlagueScythe;
import net.rose.customPlugin.weapon.queenbeecrossbow.QueenBeeCrossbow;
import net.rose.customPlugin.weapon.rapier.Rapier;
import net.rose.customPlugin.weapon.roseglaive.RoseGlaive;
import net.rose.customPlugin.weapon.santaboots.SantaBoots;
import net.rose.customPlugin.weapon.santahat.SantaHat;
import net.rose.customPlugin.weapon.santaleggings.SantaLeggings;
import net.rose.customPlugin.weapon.shadowdagger.ShadowDagger;
import net.rose.customPlugin.weapon.siftspear.SiftSpear;
import net.rose.customPlugin.weapon.skullbash.SkullBash;
import net.rose.customPlugin.weapon.snowbow.SnowBow;
import net.rose.customPlugin.weapon.soultotem.SoulTotem;
import net.rose.customPlugin.weapon.tempesttrident.TempestTrident;
import net.rose.customPlugin.weapon.tideblade.TideBlade;
import net.rose.customPlugin.weapon.titanaxe.TitanAxe;
import net.rose.customPlugin.weapon.tricksterbow.TricksterBow;
import net.rose.customPlugin.weapon.turtlearmor.TurtleArmor;
import net.rose.customPlugin.weapon.unoreverseshield.UnoReverseShield;
import net.rose.customPlugin.weapon.volcanicaxe.VolcanicAxe;
import net.rose.customPlugin.weapon.zeusdisc.ZeusDisc;
import net.rose.customPlugin.weapon.christmastreemace.ChristmasTreeMace;
import net.rose.customPlugin.weapon.santachestplate.SantaChestplate;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Every weapon and armor piece in the plugin, with its tier and price (the shop price in kill tokens), registered in
 * one place. The order here is the order of /weapon, the shop and the weapon lists.
 *
 * <p>Tags: {@code limited()} = not a random reward, {@code notInShop()} = not sold, {@code noNamedRewards()} = left out
 * of named rewards, {@code fishable(weight)} = in the default fishing loot table, {@code armor()} = sold in the armor shop. A weapon without {@code tier}/{@code price} keeps the
 * defaults of {@code CustomWeapon} (tier 2, price 32). The values here are only defaults: weapons.yml wins once the server owner edits it.
 *
 * <p>Must run before the weapon limit, dropped-item beacon and shop, which look weapons up when they start. Hold on to
 * the returned catalog for the few weapons other systems need a handle on.
 */
public final class WeaponCatalog {

    private final MoleMiner moleMiner;
    private final Collar collar;
    private final TurtleArmor turtleArmor;
    private final SantaHat santaHat;
    private final SantaBoots santaBoots;
    private final SantaLeggings santaLeggings;

    private final SantaChestplate santaChestplate;

    private WeaponCatalog(MoleMiner moleMiner, Collar collar, TurtleArmor turtleArmor,
                          SantaHat santaHat, SantaBoots santaBoots, SantaLeggings santaLeggings,
                          SantaChestplate santaChestplate) {
        this.moleMiner = moleMiner;
        this.collar = collar;
        this.turtleArmor = turtleArmor;
        this.santaHat = santaHat;
        this.santaBoots = santaBoots;
        this.santaLeggings = santaLeggings;
        this.santaChestplate = santaChestplate;
    }

    /** Registers everything with the manager. {@code frostEffects} is shared by the Frost Spear and the stun listener. */
    public static WeaponCatalog registerAll(JavaPlugin plugin, WeaponManager weapons, Customs customs,
                                            FrostEffects frostEffects) {
        // Swords, axes and blades
        weapons.register(new TideBlade(plugin).tier(3).price(8));
        weapons.register(new VolcanicAxe(plugin).tier(2).price(48));
        weapons.register(new TitanAxe(plugin).tier(2).price(32));
        weapons.register(new Gridbreaker(plugin).tier(2).price(48));
        weapons.register(new Rapier(plugin).tier(2).price(24));
        weapons.register(new FrostSpear(plugin, frostEffects).tier(2).price(48));
        weapons.register(new MetalicMace(plugin).tier(1).price(80));
        weapons.register(new GravestoneMace(plugin).tier(1).price(128));
        weapons.register(new TricksterBow(plugin).tier(3).price(16));
        weapons.register(new ZeusDisc(plugin).tier(2).price(48));
        weapons.register(new PetalBlade(plugin).tier(3).price(16));
        weapons.register(new ShadowDagger(plugin).tier(3).price(8));
        weapons.register(new CrimsonDaggers(plugin).tier(2).price(32));
        weapons.register(new Bonegrinder(plugin)); // no tier or price set: the defaults (tier 2, price 32)
        weapons.register(new RoseGlaive(plugin).tier(2).price(40));
        weapons.register(new BloodthirstScythe(plugin).tier(1).price(72));
        weapons.register(new TempestTrident(plugin).tier(2).price(24));
        // Fishing only: fishable() puts it in the loot table, the other tags keep it out of everything else.
        weapons.register(new Harpoon(plugin).limited().notInShop().noNamedRewards().notCarriedOver().fishable(1.0).tier(2).price(24));
        weapons.register(new Hat(plugin).tier(2).price(32));
        weapons.register(new HuntersBow(plugin).tier(3).price(16));
        weapons.register(new QueenBeeCrossbow(plugin).tier(3).price(16));
        weapons.register(new PlagueScythe(plugin).tier(3).price(16));
        weapons.register(new SkullBash(plugin).tier(2).price(40));
        weapons.register(new UnoReverseShield(plugin).tier(2).price(32));
        weapons.register(new GingerbreadShield(plugin).limited().notInShop().noNamedRewards().tier(2).price(32));
        weapons.register(new ChristmasTreeMace(plugin).limited().notInShop().noNamedRewards().tier(1));
        weapons.register(new SoulTotem(plugin).tier(1).price(64));
        MoleMiner moleMiner = weapons.register(new MoleMiner(plugin).tier(2).price(32));
        weapons.register(new MagneticDisc(plugin).tier(2).price(48));
        weapons.register(new AxeBlade(plugin).tier(2).price(24));
        weapons.register(new FireWhip(plugin).tier(3).price(24));
        weapons.register(new EnderRod(plugin).tier(3).price(24));
        weapons.register(new PeppermintCutlass(plugin).limited().notInShop().tier(3).price(16));
        weapons.register(new SiftSpear(plugin).tier(3).price(16));
        weapons.register(new KrampusFork(plugin).limited().notInShop().tier(3).price(20));
        weapons.register(new SnowBow(plugin).limited().notInShop().noNamedRewards().tier(2).price(20));
        weapons.register(new EnergyBlade(plugin).tier(2).price(30));
        weapons.register(new DarkMatterBlade(plugin).tier(2).price(24));
        weapons.register(new CopperBlade(plugin).tier(2).price(32));

        // The wand turns into a copy of someone else's weapon; the weapon limit counts that copy as the wand itself.
        MimicWand mimicWand = weapons.register(new MimicWand(plugin).tier(1).price(64));
        customs.registerStandIn(mimicWand.formKey(), mimicWand.id());

        // Admin weapon: /weapon collar only (not sold, not fished, not an event, contract or random reward).
        Collar collar = weapons.register(new Collar(plugin).limited().notInShop().tier(3).points(0));

        // Armor (its own shop). The turtle armor registers its four pieces itself.
        TurtleArmor turtleArmor = new TurtleArmor(plugin);
        turtleArmor.register(weapons);
        SantaHat santaHat = weapons.register(new SantaHat(plugin).limited().notInShop().armor().tier(2).price(32).points(1));
        SantaBoots santaBoots = weapons.register(new SantaBoots(plugin).limited().notInShop().armor().tier(2).price(32).points(1));
        SantaLeggings santaLeggings = weapons.register(new SantaLeggings(plugin).limited().notInShop().armor().tier(2).price(32).points(1));

        SantaChestplate santaChestplate = weapons.register(new SantaChestplate(plugin).limited().notInShop().armor().tier(2).price(32).points(1));

        return new WeaponCatalog(moleMiner, collar, turtleArmor, santaHat, santaBoots, santaLeggings, santaChestplate);
    }

    public MoleMiner moleMiner() {
        return moleMiner;
    }

    public Collar collar() {
        return collar;
    }

    public TurtleArmor turtleArmor() {
        return turtleArmor;
    }

    public SantaHat santaHat() {
        return santaHat;
    }

    public SantaBoots santaBoots() {
        return santaBoots;
    }

    public SantaLeggings santaLeggings() {
        return santaLeggings;
    }

    public SantaChestplate santaChestplate() {
        return santaChestplate;
    }
}
