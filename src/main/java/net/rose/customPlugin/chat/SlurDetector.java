package net.rose.customPlugin.chat;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Finds listed words in a chat message, even when they are disguised. Pure Java (no Bukkit), so it can be tested alone.
 *
 * <p>Every word of the message is cleaned the same way as the configured terms: lower case, accents and zero-width
 * characters removed, common look-alikes turned back into letters (1 / ! -&gt; i, 3 -&gt; e, 4 / @ -&gt; a, 0 -&gt; o,
 * $ / 5 -&gt; s, 7 -&gt; t), everything that is not a letter dropped (so {@code n.i.g.g.e.r} works) and repeated letters
 * squeezed to one (so {@code niiigger} works). Letters spread over single-character words ({@code n i g g e r}) are
 * glued back together.
 *
 * <ul>
 *   <li><b>words</b>: flagged when they appear anywhere inside a word.</li>
 *   <li><b>whole words</b>: flagged only when the whole word is exactly that (for short terms that sit inside
 *       innocent words).</li>
 *   <li><b>allowed</b>: innocent words that contain a listed term (snigger, Nigeria...), checked on the word as typed.</li>
 * </ul>
 */
public final class SlurDetector {

    private final List<String> words = new ArrayList<>();
    private final List<String> wholeWords = new ArrayList<>();
    private final Set<String> allowed = new HashSet<>();

    public SlurDetector(Collection<String> words, Collection<String> wholeWords, Collection<String> allowed) {
        for (String word : words) addTerm(this.words, word);
        for (String word : wholeWords) addTerm(this.wholeWords, word);
        for (String word : allowed) {
            String letters = lettersOnly(word);
            if (!letters.isEmpty()) this.allowed.add(letters);
        }
    }

    private static void addTerm(List<String> into, String raw) {
        if (raw == null) return;
        String term = squeeze(clean(raw));
        if (!term.isEmpty()) into.add(term);
    }

    /** The listed term that {@code message} contains, or null when it is clean. */
    public String find(String message) {
        if (message == null || message.isBlank()) return null;
        String[] tokens = message.split("\\s+");
        List<String> candidates = new ArrayList<>();
        StringBuilder run = new StringBuilder(); // letters spread over single-character words
        int runLength = 0;

        for (String token : tokens) {
            String cleaned = clean(token);
            if (cleaned.length() == 1) {
                run.append(cleaned);
                runLength++;
                continue;
            }
            if (runLength >= 3) candidates.add(squeeze(run.toString()));
            run.setLength(0);
            runLength = 0;
            if (cleaned.isEmpty() || allowed.contains(lettersOnly(token))) continue;
            candidates.add(squeeze(cleaned));
        }
        if (runLength >= 3) candidates.add(squeeze(run.toString()));

        for (String candidate : candidates) {
            for (String term : words) if (candidate.contains(term)) return term;
            for (String term : wholeWords) if (candidate.equals(term)) return term;
        }
        return null;
    }

    /** Lower case, accents / zero-width characters removed, look-alikes turned into letters, only a-z kept. */
    static String clean(String text) {
        String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '0' -> out.append('o');
                case '1', '!', '|' -> out.append('i');
                case '3' -> out.append('e');
                case '4', '@' -> out.append('a');
                case '5', '$' -> out.append('s');
                case '7', '+' -> out.append('t');
                default -> {
                    if (c >= 'a' && c <= 'z') out.append(c);
                }
            }
        }
        return out.toString();
    }

    /** Only the letters a-z of the lower-cased text (no look-alike mapping), for the allowed-word check. */
    static String lettersOnly(String text) {
        String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') out.append(c);
        }
        return out.toString();
    }

    /** "niiigger" -&gt; "niger": repeated letters squeezed to one. */
    static String squeeze(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (out.length() == 0 || out.charAt(out.length() - 1) != c) out.append(c);
        }
        return out.toString();
    }
}
