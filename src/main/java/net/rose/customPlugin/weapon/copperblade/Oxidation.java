package net.rose.customPlugin.weapon.copperblade;

/**
 * The blade's four stages and what the ability does at each. {@code customModelData} picks the texture (see
 * items/copper_blade.json); durations are in seconds, 0 meaning the effect is not applied.
 */
enum Oxidation {

    COPPER("Copper", "0", 0, 0, 0),
    EXPOSED("Exposed", "1", 5, 0, 0),
    WEATHERED("Weathered", "2", 10, 5, 0),
    OXIDIZED("Oxidized", "3", 10, 10, 10);

    static final int HITS_PER_STAGE = 15;
    static final int MAX_HITS = HITS_PER_STAGE * 3;

    final String label;
    final String customModelData;
    final int slownessSeconds;
    final int poisonSeconds;
    final int speedSeconds;

    Oxidation(String label, String customModelData, int slownessSeconds, int poisonSeconds, int speedSeconds) {
        this.label = label;
        this.customModelData = customModelData;
        this.slownessSeconds = slownessSeconds;
        this.poisonSeconds = poisonSeconds;
        this.speedSeconds = speedSeconds;
    }

    static Oxidation of(int hits) {
        return values()[Math.max(0, Math.min(hits, MAX_HITS)) / HITS_PER_STAGE];
    }
}
