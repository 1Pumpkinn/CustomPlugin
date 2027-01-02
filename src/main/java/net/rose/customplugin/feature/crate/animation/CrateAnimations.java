package net.rose.customplugin.feature.crate.animation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Every opening animation a crate can use. To add one, write a {@link CrateAnimation} and register it here. */
public final class CrateAnimations {

    public static final String DEFAULT = "ring";

    private static final Map<String, CrateAnimation> ALL = new LinkedHashMap<>();

    static {
        register(new RingDisplayAnimation());
        register(new RowDisplayAnimation());
        register(new SingleDisplayAnimation());
        register(new RouletteAnimation());
        register(new CompactAnimation());
        register(new WheelAnimation());
    }

    private CrateAnimations() {
    }

    private static void register(CrateAnimation animation) {
        ALL.put(animation.id(), animation);
    }

    public static boolean exists(String id) {
        return id != null && ALL.containsKey(id.toLowerCase(Locale.ROOT));
    }

    /** The animation with this id, or the default one if there is none (so an old save never breaks a crate). */
    public static CrateAnimation get(String id) {
        CrateAnimation found = id == null ? null : ALL.get(id.toLowerCase(Locale.ROOT));
        return found != null ? found : ALL.get(DEFAULT);
    }

    public static Collection<CrateAnimation> all() {
        return Collections.unmodifiableCollection(ALL.values());
    }
}
