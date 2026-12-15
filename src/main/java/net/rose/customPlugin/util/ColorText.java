package net.rose.customPlugin.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns text with color codes into a {@link Component}. Supported, with {@code &} or {@code §}:
 * <ul>
 *   <li>{@code &#RRGGBB} hex colors, e.g. {@code &#CD7F32&lB&#C6792E&lr&#BF7329&lo} (a hex color followed by bold, per letter)</li>
 *   <li>{@code &x&R&R&G&G&B&B} (the long hex form some plugins write)</li>
 *   <li>{@code &0-&9, &a-&f} the 16 vanilla colors</li>
 *   <li>{@code &l} bold, {@code &o} italic, {@code &n} underline, {@code &m} strikethrough, {@code &k} obfuscated, {@code &r} reset</li>
 * </ul>
 * Like in the game, a color code switches off the formatting set before it, so {@code &l} has to come after the color.
 * Italic is off unless {@code &o} is used, so item names and lore are not italic by default.
 */
public final class ColorText {

    private ColorText() {
    }

    /** The formatting that is active while the text is read. */
    private static final class State {
        TextColor color;
        boolean bold, italic, underlined, strikethrough, obfuscated;

        void reset() {
            color = null;
            clearDecorations();
        }

        void clearDecorations() {
            bold = italic = underlined = strikethrough = obfuscated = false;
        }

        Style style() {
            return Style.style()
                    .color(color)
                    .decoration(TextDecoration.BOLD, bold ? TextDecoration.State.TRUE : TextDecoration.State.NOT_SET)
                    .decoration(TextDecoration.ITALIC, italic ? TextDecoration.State.TRUE : TextDecoration.State.FALSE)
                    .decoration(TextDecoration.UNDERLINED, underlined ? TextDecoration.State.TRUE : TextDecoration.State.NOT_SET)
                    .decoration(TextDecoration.STRIKETHROUGH, strikethrough ? TextDecoration.State.TRUE : TextDecoration.State.NOT_SET)
                    .decoration(TextDecoration.OBFUSCATED, obfuscated ? TextDecoration.State.TRUE : TextDecoration.State.NOT_SET)
                    .build();
        }
    }

    /** The colored text as a component. Null or empty text gives an empty component. */
    public static Component parse(String input) {
        if (input == null || input.isEmpty()) return Component.empty();

        List<Component> parts = new ArrayList<>();
        State state = new State();
        StringBuilder text = new StringBuilder();
        int length = input.length();

        for (int i = 0; i < length; i++) {
            char c = input.charAt(i);
            if ((c != '&' && c != '§') || i + 1 >= length) {
                text.append(c);
                continue;
            }

            char next = input.charAt(i + 1);

            // &#RRGGBB
            if (next == '#' && isHex(input, i + 2, 6)) {
                flush(parts, text, state);
                state.clearDecorations();
                state.color = TextColor.color(Integer.parseInt(input.substring(i + 2, i + 8), 16));
                i += 7;
                continue;
            }

            // &x&R&R&G&G&B&B
            if ((next == 'x' || next == 'X') && i + 13 < length) {
                String hex = longHex(input, i);
                if (hex != null) {
                    flush(parts, text, state);
                    state.clearDecorations();
                    state.color = TextColor.color(Integer.parseInt(hex, 16));
                    i += 13;
                    continue;
                }
            }

            // &0-&f, &l, &r...
            if (applyCode(Character.toLowerCase(next), parts, text, state)) {
                i++;
                continue;
            }
            text.append(c); // not a code: the & stays as typed
        }
        flush(parts, text, state);

        if (parts.size() == 1) return parts.get(0);
        TextComponent.Builder root = Component.text();
        for (Component part : parts) root.append(part);
        return root.build();
    }

    /** The text without any color code, as plain characters. */
    public static String strip(String input) {
        if (input == null) return "";
        StringBuilder out = new StringBuilder();
        int length = input.length();
        for (int i = 0; i < length; i++) {
            char c = input.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < length) {
                char next = input.charAt(i + 1);
                if (next == '#' && isHex(input, i + 2, 6)) {
                    i += 7;
                    continue;
                }
                if ((next == 'x' || next == 'X') && longHex(input, i) != null) {
                    i += 13;
                    continue;
                }
                if (isCode(Character.toLowerCase(next))) {
                    i++;
                    continue;
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    private static boolean applyCode(char code, List<Component> parts, StringBuilder text, State state) {
        NamedTextColor named = named(code);
        if (named != null) {
            flush(parts, text, state);
            state.clearDecorations();
            state.color = named;
            return true;
        }
        switch (code) {
            case 'l' -> { flush(parts, text, state); state.bold = true; }
            case 'o' -> { flush(parts, text, state); state.italic = true; }
            case 'n' -> { flush(parts, text, state); state.underlined = true; }
            case 'm' -> { flush(parts, text, state); state.strikethrough = true; }
            case 'k' -> { flush(parts, text, state); state.obfuscated = true; }
            case 'r' -> { flush(parts, text, state); state.reset(); }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static boolean isCode(char code) {
        return named(code) != null || "lonmkr".indexOf(code) >= 0;
    }

    private static NamedTextColor named(char code) {
        return switch (code) {
            case '0' -> NamedTextColor.BLACK;
            case '1' -> NamedTextColor.DARK_BLUE;
            case '2' -> NamedTextColor.DARK_GREEN;
            case '3' -> NamedTextColor.DARK_AQUA;
            case '4' -> NamedTextColor.DARK_RED;
            case '5' -> NamedTextColor.DARK_PURPLE;
            case '6' -> NamedTextColor.GOLD;
            case '7' -> NamedTextColor.GRAY;
            case '8' -> NamedTextColor.DARK_GRAY;
            case '9' -> NamedTextColor.BLUE;
            case 'a' -> NamedTextColor.GREEN;
            case 'b' -> NamedTextColor.AQUA;
            case 'c' -> NamedTextColor.RED;
            case 'd' -> NamedTextColor.LIGHT_PURPLE;
            case 'e' -> NamedTextColor.YELLOW;
            case 'f' -> NamedTextColor.WHITE;
            default -> null;
        };
    }

    private static void flush(List<Component> parts, StringBuilder text, State state) {
        if (text.isEmpty()) return;
        parts.add(Component.text(text.toString(), state.style()));
        text.setLength(0);
    }

    /** Whether {@code count} characters from {@code from} are all hex digits. */
    private static boolean isHex(String input, int from, int count) {
        if (from + count > input.length()) return false;
        for (int i = from; i < from + count; i++) {
            if (Character.digit(input.charAt(i), 16) < 0) return false;
        }
        return true;
    }

    /** The six digits of {@code &x&R&R&G&G&B&B} starting at {@code start}, or null if it is not that form. */
    private static String longHex(String input, int start) {
        if (start + 14 > input.length()) return null;
        StringBuilder hex = new StringBuilder(6);
        for (int k = 0; k < 6; k++) {
            int at = start + 2 + k * 2;
            char marker = input.charAt(at);
            char digit = input.charAt(at + 1);
            if ((marker != '&' && marker != '§') || Character.digit(digit, 16) < 0) return null;
            hex.append(digit);
        }
        return hex.toString();
    }
}
