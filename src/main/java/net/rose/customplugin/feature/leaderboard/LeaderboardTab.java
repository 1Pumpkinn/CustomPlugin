package net.rose.customplugin.feature.leaderboard;

/** The three leaderboard tabs. Each player picks their own, so two players can read different tabs at once. */
public enum LeaderboardTab {
    KILLS("Kills", "red"),
    PLAYTIME("Playtime", "green"),
    DEATHS("Deaths", "light_purple");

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
