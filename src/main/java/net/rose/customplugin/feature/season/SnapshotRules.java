package net.rose.customplugin.feature.season;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The counting rules of {@code /season save}. No server code, so they can be run on their own. */
final class SnapshotRules {

    private SnapshotRules() {
    }

    /**
     * Gives each weapon in a team vault to one member, so it is never counted twice: first to members who had it on
     * their list and no longer carry it, the rest to the first member (the owner). {@code found} holds only the members
     * this snapshot updates. {@code reserved} is what members it doesn't update already have counted in the vault.
     */
    static Map<UUID, Map<String, Integer>> shares(Map<String, Integer> vault, List<UUID> members,
                                                  Map<UUID, Map<String, Integer>> found,
                                                  Map<UUID, Map<String, Integer>> previous,
                                                  Map<String, Integer> reserved) {
        Map<UUID, Map<String, Integer>> shares = new LinkedHashMap<>();
        vault.forEach((id, amount) -> {
            int left = amount - reserved.getOrDefault(id, 0);
            for (UUID member : members) {
                if (!found.containsKey(member)) continue;
                int missing = previous.getOrDefault(member, Map.of()).getOrDefault(id, 0)
                        - found.get(member).getOrDefault(id, 0);
                int take = Math.min(left, Math.max(0, missing));
                if (take <= 0) continue;
                shares.computeIfAbsent(member, m -> new LinkedHashMap<>()).merge(id, take, Integer::sum);
                left -= take;
            }
            if (left <= 0) return;
            for (UUID member : members) {
                if (!found.containsKey(member)) continue;
                shares.computeIfAbsent(member, m -> new LinkedHashMap<>()).merge(id, left, Integer::sum);
                return;
            }
        });
        return shares;
    }
}
