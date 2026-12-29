package net.rose.customplugin.feature.contracts;

import org.bukkit.Material;

/**
 * Every contract a player can be given. Each day a player gets a few of them at random (see {@link ContractManager}).
 *
 * <p>The target and the reward written here are only the defaults: {@code contracts.list.<id>} in contracts.yml can
 * change a contract's {@code target} and {@code reward}, or turn it off with {@code enabled: false}.
 * A reward is one of {@code tier:<n>} (a random weapon from tier n), {@code tokens:<n>} (kill tokens) or
 * {@code weapon:<id>} (one specific weapon). Several ids separated by commas ({@code weapon:<id>,<id>}) give one of
 * them at random.
 */
public enum ContractType {

    KILL_PLAYER("kill_player", "Bounty Hunter", Material.IRON_SWORD, "Kill a player", 1, "tier:3"),
    DEAL_DAMAGE("deal_damage", "Heavy Hitter", Material.DIAMOND_SWORD, "Deal {target} damage to players", 600, "tier:2"),
    TAKE_DAMAGE("take_damage", "Punching Bag", Material.IRON_CHESTPLATE, "Take {target} damage", 5000, "tier:1"),
    STEPS("steps", "Marathon", Material.LEATHER_BOOTS, "Walk {target} steps", 6000, "tier:2"),
    KILL_STREAK("kill_streak", "On a Roll", Material.BLAZE_POWDER, "Get a {target} kill streak", 3, "tier:2"),
    BUY_TIER_3("buy_tier_3", "Small Spender", Material.EMERALD, "Buy a tier 3 weapon", 1, "tokens:8"),
    BUY_TIER_2("buy_tier_2", "Big Spender", Material.GOLD_INGOT, "Buy a tier 2 weapon", 1, "tokens:16"),
    BUY_TIER_1("buy_tier_1", "High Roller", Material.DIAMOND, "Buy a tier 1 weapon", 1, "tokens:32"),
    POP_TOTEMS("pop_totems", "Totem Popper", Material.TOTEM_OF_UNDYING, "Pop {target} totems", 50, "weapon:soultotem,mimic,metalicmace,gravestonemace,bloodthirstscythe"),
    BREAK_BLOCKS("break_blocks", "Excavator", Material.DIAMOND_PICKAXE, "Break {target} blocks", 600, "weapon:molerminer,axeblade,titanaxe,volcanicaxe"),
    FISH("fish", "Angler", Material.FISHING_ROD, "Fish {target} times", 50, "weapon:enderrod,tideblade"),
    TURTLE_ARMOR("turtle_armor", "Shell Shocked", Material.TURTLE_HELMET, "Wear the full Turtle Shell armor", 1,
            "weapon:turtlehelmet,turtlechestplate,turtleleggings,turtleboots"),
    BOW_SHOTS("bow_shots", "Sharpshooter", Material.BOW, "Shoot {target} bow shots", 60, "weapon:huntersbow,tricksterbow,queenbeecrossbow"),
    BREAK_SHIELDS("break_shields", "Shield Breaker", Material.SHIELD, "Break {target} shields", 50, "weapon:skullbash,unoreverseshield,titanaxe");

    private final String id;
    private final String title;
    private final Material icon;
    private final String description;
    private final int defaultTarget;
    private final String defaultReward;

    ContractType(String id, String title, Material icon, String description, int defaultTarget, String defaultReward) {
        this.id = id;
        this.title = title;
        this.icon = icon;
        this.description = description;
        this.defaultTarget = defaultTarget;
        this.defaultReward = defaultReward;
    }

    /** The key under {@code contracts.list} in contracts.yml, and what is saved for a player. */
    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public Material icon() {
        return icon;
    }

    /** The description with {@code {target}} still in it. */
    public String descriptionTemplate() {
        return description;
    }

    public int defaultTarget() {
        return defaultTarget;
    }

    public String defaultReward() {
        return defaultReward;
    }

    public static ContractType byId(String id) {
        if (id == null) return null;
        for (ContractType type : values()) {
            if (type.id.equalsIgnoreCase(id)) return type;
        }
        return null;
    }
}
