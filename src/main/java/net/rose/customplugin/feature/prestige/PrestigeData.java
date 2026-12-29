package net.rose.customplugin.feature.prestige;

import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Everything saved about one player's prestige. */
final class PrestigeData {
    final UUID id;
    int level;
    int tokens;
    int abilityKills;
    int raffleWins;
    /** Kill tokens won in a raffle that have not been handed over yet. */
    int owedKillTokens;
    final Set<String> effects = new LinkedHashSet<>();
    final Set<String> usedWeapons = new LinkedHashSet<>();
    final List<String> challenge = new ArrayList<>();
    final Set<String> challengeDone = new LinkedHashSet<>();
    final Map<Integer, Inventory> vaults = new TreeMap<>();

    PrestigeData(UUID id) {
        this.id = id;
    }
}
