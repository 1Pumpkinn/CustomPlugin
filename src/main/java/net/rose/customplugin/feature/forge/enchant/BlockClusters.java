package net.rose.customplugin.feature.forge.enchant;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Finds ore veins and trees: blocks of one kind that touch, diagonals included. */
final class BlockClusters {

    private BlockClusters() {
    }

    static boolean isOre(Material type) {
        return type.name().endsWith("_ORE") || type == Material.ANCIENT_DEBRIS;
    }

    static boolean isLog(Material type) {
        return Tag.LOGS.isTagged(type);
    }

    /** Stone and deepslate versions of an ore count as the same ore. */
    static boolean sameOre(Material first, Material second) {
        return first.name().replace("DEEPSLATE_", "").equals(second.name().replace("DEEPSLATE_", ""));
    }

    /** The blocks joined to {@code start}, not counting it, nearest first and at most {@code limit}. */
    static List<Block> connected(Block start, Predicate<Block> matches, int limit) {
        List<Block> found = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        Deque<Block> open = new ArrayDeque<>();
        seen.add(start);
        open.add(start);
        while (!open.isEmpty() && found.size() < limit) {
            Block block = open.poll();
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        Block next = block.getRelative(x, y, z);
                        if (found.size() >= limit || !seen.add(next) || !matches.test(next)) continue;
                        found.add(next);
                        open.add(next);
                    }
                }
            }
        }
        return found;
    }

    /** A grown tree has natural leaves (or nether wart) on it, which log builds don't. */
    static boolean isNaturalTree(List<Block> logs) {
        for (Block log : logs) {
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        Block near = log.getRelative(x, y, z);
                        if (near.getBlockData() instanceof Leaves leaves && !leaves.isPersistent()) return true;
                        Material type = near.getType();
                        if (type == Material.NETHER_WART_BLOCK || type == Material.WARPED_WART_BLOCK) return true;
                    }
                }
            }
        }
        return false;
    }
}
