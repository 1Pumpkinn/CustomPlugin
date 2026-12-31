package net.rose.customplugin.feature.leaderboard;

/** The four leaderboard tabs. Each player picks their own, so two players can read different tabs at once. */
public enum LeaderboardTab {
    KILLS("Kills", "red"),
    DEATHS("Deaths", "light_purple"),
    PLAYTIME("Playtime", "green"),
    FISHING("Fishing", "aqua");

    private final String label;
    private final String color; // a MiniMessage colour name

    LeaderboardTab(String label, String color) {
        this.label = label;
        this.color = color;
    }

    public String label() {
        return label;
    }

    /** The MiniMessage colour name of this tab, e.g. {@code red}. */
    public String color() {
        return color;
    }
}
