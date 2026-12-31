package net.rose.customplugin.feature.settings;

import java.util.List;

/** The per-player options in /settings. */
public enum Setting {
    SHOW_SAFE_ZONE_PLAYERS("show-safe-zone-players", "Show Players in Safe Zones", true,
            List.of("See other players while you", "are in a safe zone.")),
    SHOW_WEAPON_COOLDOWN("show-weapon-cooldown", "Show Weapon Cooldown", true,
            List.of("See your weapon cooldowns", "on the boss bar.")),
    ANON_MODE("anon-mode", "Anon Mode", false,
            List.of("Hide your skin, name and rank", "from everyone except staff.")),
    /** Staff only. Off: Anon players look like they do to everyone else. On: real name and skin, with an icon. */
    ANON_REVEAL("anon-reveal", "See Anon Players (Staff)", false,
            List.of("See the real name and skin", "of Anon players, with an icon."));

    private final String key;
    private final String title;
    private final boolean defaultValue;
    private final List<String> description;

    Setting(String key, String title, boolean defaultValue, List<String> description) {
        this.key = key;
        this.title = title;
        this.defaultValue = defaultValue;
        this.description = description;
    }

    public String key() {
        return key;
    }

    public String title() {
        return title;
    }

    public boolean defaultValue() {
        return defaultValue;
    }

    public List<String> description() {
        return description;
    }
}
