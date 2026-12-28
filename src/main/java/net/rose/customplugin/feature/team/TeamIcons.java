package net.rose.customplugin.feature.team;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Symbols the default Minecraft font can draw, by the name typed in /team icon. */
final class TeamIcons {

    static final Map<String, String> ALL;

    static {
        String[] pairs = {
                "star", "★", "hollowstar", "☆", "sparkle", "✦", "burst", "✯", "starcircle", "✪",
                "heart", "❤", "diamond", "♦", "club", "♣", "spade", "♠", "swords", "⚔",
                "hammers", "⚒", "pickaxe", "⛏", "skull", "☠", "radioactive", "☢", "biohazard", "☣",
                "lightning", "⚡", "sun", "☀", "cloud", "☁", "umbrella", "☂", "snowman", "☃",
                "snowflake", "❄", "comet", "☄", "moon", "☽", "crown", "♛", "king", "♚",
                "rook", "♜", "knight", "♞", "anchor", "⚓", "flag", "⚑", "yinyang", "☯",
                "peace", "☮", "steam", "♨", "hourglass", "⌛", "gear", "⚙", "flower", "✿",
                "blossom", "❀", "music", "♪", "notes", "♫", "check", "✔", "cross", "✖",
                "arrow", "➤", "fleur", "⚜", "maltese", "✠", "triangle", "▲", "gem", "◆",
                "dot", "●", "square", "■", "omega", "Ω", "infinity", "∞"
        };
        Map<String, String> icons = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) icons.put(pairs[i], pairs[i + 1]);
        ALL = Collections.unmodifiableMap(icons);
    }

    private TeamIcons() {
    }
}
