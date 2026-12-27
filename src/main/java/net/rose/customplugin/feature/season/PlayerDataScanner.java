package net.rose.customplugin.feature.season;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Looks through a saved player file ({@code playerdata/<uuid>.dat}) for limited weapons, so players who are offline
 * are covered too. It reads the inventory, the ender chest and the armor and offhand slots, and looks inside shulker
 * boxes and bundles. It only reads the file, and works on any thread.
 */
final class PlayerDataScanner {

    /** What a limited weapon looks like on a saved item: the vanilla item it is built on and its marker key. */
    record Probe(String id, String material, String key) {
    }

    private static final int MAX_DEPTH = 64;
    private static final int MAX_NESTED_ITEMS = 8;

    private PlayerDataScanner() {
    }

    static Map<String, Integer> scan(File file, List<Probe> probes) throws IOException {
        Object root;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(file))))) {
            int type = in.readUnsignedByte();
            if (type != 10) throw new IOException(file.getName() + " does not start with a compound");
            in.readUTF();
            root = readTag(in, type, 0);
        }

        Map<String, Integer> found = new LinkedHashMap<>();
        if (!(root instanceof Map<?, ?> player)) return found;
        scanItems(player.get("Inventory"), probes, found, 0, 1);
        scanItems(player.get("EnderItems"), probes, found, 0, 1);
        if (player.get("equipment") instanceof Map<?, ?> equipment) {
            for (Object item : equipment.values()) scanItem(item, probes, found, 0, 1);
        }
        return found;
    }

    private static void scanItems(Object list, List<Probe> probes, Map<String, Integer> found, int depth, int multiplier) {
        if (!(list instanceof List<?> items)) return;
        for (Object item : items) scanItem(item, probes, found, depth, multiplier);
    }

    private static void scanItem(Object node, List<Probe> probes, Map<String, Integer> found, int depth, int multiplier) {
        if (depth > MAX_NESTED_ITEMS || !(node instanceof Map<?, ?> item)) return;
        Map<?, ?> components = item.get("components") instanceof Map<?, ?> c ? c : null;
        Map<?, ?> tag = item.get("tag") instanceof Map<?, ?> t ? t : null;

        int amount = countOf(item);
        if (item.get("id") instanceof String material) {
            Map<?, ?> marked = markers(components, tag);
            if (marked != null) {
                for (Probe probe : probes) {
                    if (probe.material().equals(material) && marked.containsKey(probe.key())) {
                        found.merge(probe.id(), amount * multiplier, Integer::sum);
                    }
                }
            }
        }

        if (components != null) {
            scanContainer(components.get("minecraft:container"), probes, found, depth + 1, amount * multiplier);
            scanItems(components.get("minecraft:bundle_contents"), probes, found, depth + 1, amount * multiplier);
        }
        if (tag != null && tag.get("BlockEntityTag") instanceof Map<?, ?> blockEntity) {
            scanContainer(blockEntity.get("Items"), probes, found, depth + 1, amount * multiplier);
        }
    }

    private static void scanContainer(Object list, List<Probe> probes, Map<String, Integer> found, int depth, int multiplier) {
        if (!(list instanceof List<?> entries)) return;
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> slot)) continue;
            scanItem(slot.get("item"), probes, found, depth, multiplier);
            scanItem(slot, probes, found, depth, multiplier);
        }
    }

    private static int countOf(Map<?, ?> item) {
        Object count = item.get("count") != null ? item.get("count") : item.get("Count");
        return count instanceof Number number ? Math.max(1, number.intValue()) : 1;
    }

    private static Map<?, ?> markers(Map<?, ?> components, Map<?, ?> tag) {
        if (components != null && components.get("minecraft:custom_data") instanceof Map<?, ?> custom
                && custom.get("PublicBukkitValues") instanceof Map<?, ?> values) {
            return values;
        }
        if (tag != null && tag.get("PublicBukkitValues") instanceof Map<?, ?> values) return values;
        return null;
    }

    private static Object readTag(DataInputStream in, int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("NBT is nested too deep");
        switch (type) {
            case 1:
                return in.readByte();
            case 2:
                return in.readShort();
            case 3:
                return in.readInt();
            case 4:
                return in.readLong();
            case 5:
                return in.readFloat();
            case 6:
                return in.readDouble();
            case 7:
                in.skipNBytes(Math.max(0, in.readInt()));
                return null;
            case 8:
                return in.readUTF();
            case 9: {
                int elementType = in.readUnsignedByte();
                int size = in.readInt();
                List<Object> list = new ArrayList<>(Math.max(0, Math.min(size, 1024)));
                for (int i = 0; i < size; i++) list.add(readTag(in, elementType, depth + 1));
                return list;
            }
            case 10: {
                Map<String, Object> compound = new LinkedHashMap<>();
                int childType;
                while ((childType = in.readUnsignedByte()) != 0) {
                    String name = in.readUTF();
                    compound.put(name, readTag(in, childType, depth + 1));
                }
                return compound;
            }
            case 11:
                in.skipNBytes(4L * Math.max(0, in.readInt()));
                return null;
            case 12:
                in.skipNBytes(8L * Math.max(0, in.readInt()));
                return null;
            default:
                throw new IOException("Unknown NBT tag type " + type);
        }
    }
}
