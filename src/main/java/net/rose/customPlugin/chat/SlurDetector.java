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
 * <p>Every word of the message is checked in two ways:
 * <ol>
 *   <li><b>Cleaned:</b> lower case, accents and zero-width characters removed, common look-alikes turned back into
 *       letters (1 / ! -&gt; i, 3 -&gt; e, 4 / @ -&gt; a, 0 -&gt; o, $ / 5 -&gt; s, 7 / + -&gt; t), everything else that is not
 *       a letter dropped (so {@code n.i.g.g.e.r} works) and repeated letters squeezed to one (so {@code niiigger}
 *       works). Letters spread over single-character words ({@code n i g g e r}) are glued back together.</li>
 *   <li><b>Masked:</b> every symbol, digit or foreign letter left in the word stands for one unknown letter, so
 *       {@code f*ggot}, {@code f#ggot}, {@code f%ggot}, {@code f_ggot} and {@code f**got} still match
 *       {@code faggot}. A masked match needs at least 3 real letters and no more than a third of the term hidden.</li>
 * </ol>
 * Punctuation around a word ({@code retard!!}, {@code *retard*}) is ignored for both checks.
 *
 * <ul>
 *   <li><b>words</b>: flagged when they appear anywhere inside a word.</li>
 *   <li><b>whole words</b>: flagged only when the whole word is exactly that (for short terms that sit inside
 *       innocent words).</li>
 *   <li><b>allowed</b>: innocent words that contain a listed term (snigger, Nigeria...), checked on the word as typed.</li>
 * </ul>
 */
public final class SlurDetector {

    /** What was found: the listed word, and the word exactly as the player typed it (e.g. {@code f*ggot}). */
    public record Match(String term, String used) {
    }

    private static final char WILDCARD = '?';

    private record Term(String original, String raw, String squeezed) {
    }

    private final List<Term> words = new ArrayList<>();
    private final List<Term> wholeWords = new ArrayList<>();
    private final Set<String> allowed = new HashSet<>();

    public SlurDetector(Collection<String> words, Collection<String> wholeWords, Collection<String> allowed) {
        for (String word : words) addTerm(this.words, word);
        for (String word : wholeWords) addTerm(this.wholeWords, word);
        for (String word : allowed) {
            String letters = lettersOnly(word);
            if (!letters.isEmpty()) this.allowed.add(letters);
        }
    }

    private static void addTerm(List<Term> into, String original) {
        if (original == null) return;
        String raw = clean(original);
        if (!raw.isEmpty()) into.add(new Term(original.trim(), raw, squeeze(raw)));
    }

    /** The first listed word that {@code message} contains (and how it was typed), or null when it is clean. */
    public Match find(String message) {
        if (message == null || message.isBlank()) return null;
        String[] tokens = message.trim().split("\\s+");
        List<String> run = new ArrayList<>(); // single-character words: letters spread out with spaces
        StringBuilder runLetters = new StringBuilder();

        for (String token : tokens) {
            String cleaned = clean(token);
            if (cleaned.length() == 1) {
                run.add(token);
                runLetters.append(cleaned);
                continue;
            }
            Match fromRun = checkRun(run, runLetters);
            if (fromRun != null) return fromRun;
            run.clear();
            runLetters.setLength(0);

            if (allowed.contains(lettersOnly(token))) continue;
            Match match = checkToken(token);
            if (match != null) return match;
        }
        return checkRun(run, runLetters);
    }

    private Match checkRun(List<String> run, StringBuilder letters) {
        if (run.size() < 3) return null;
        String squeezed = squeeze(letters.toString());
        Term term = containing(squeezed);
        return term == null ? null : new Match(term.original(), String.join(" ", run));
    }

    private Match checkToken(String token) {
        List<String> variants = new ArrayList<>();
        variants.add(token);
        String trimmed = trimEdges(token);
        if (!trimmed.isEmpty() && !trimmed.equals(token)) variants.add(trimmed);

        for (String variant : variants) {
            Term term = containing(squeeze(clean(variant)));
            if (term != null) return new Match(term.original(), token);
        }
        for (String variant : variants) {
            String masked = masked(variant);
            if (masked.indexOf(WILDCARD) < 0) continue;
            for (Term term : words) if (matchesMasked(masked, term.raw(), false)) return new Match(term.original(), token);
            for (Term term : wholeWords) if (matchesMasked(masked, term.raw(), true)) return new Match(term.original(), token);
        }
        return null;
    }

    /** The listed term that a cleaned and squeezed word contains (or equals, for whole words). */
    private Term containing(String squeezed) {
        for (Term term : words) if (squeezed.contains(term.squeezed())) return term;
        for (Term term : wholeWords) if (squeezed.equals(term.squeezed())) return term;
        return null;
    }

    /**
     * Does a masked word ({@code f?ggot}) fit a term, with each '?' standing for any one letter? Needs at least one
     * hidden letter (plain matches are found by the cleaned check), at least 3 real letters and at most a third of the
     * term hidden.
     */
    private static boolean matchesMasked(String masked, String term, boolean whole) {
        int n = term.length();
        if (masked.length() < n || (whole && masked.length() != n)) return false;
        int maxHidden = Math.max(1, n / 3);
        windows:
        for (int start = 0; start + n <= masked.length(); start++) {
            int hidden = 0;
            for (int i = 0; i < n; i++) {
                char c = masked.charAt(start + i);
                if (c == WILDCARD) hidden++;
                else if (c != term.charAt(i)) continue windows;
            }
            if (hidden > 0 && hidden <= maxHidden && n - hidden >= 3) return true;
        }
        return false;
    }

    /** Lower case, accents / zero-width characters removed, look-alikes turned into letters, only a-z kept. */
    static String clean(String text) {
        return convert(text, false);
    }

    /** Like {@link #clean} but every other visible character becomes a '?' wildcard instead of being dropped. */
    static String masked(String text) {
        return convert(text, true);
    }

    private static String convert(String text, boolean keepWildcards) {
        String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // In the masked form a look-alike (the $ in f$ggot is no 's') is just another hidden letter.
            if (keepWildcards && c != WILDCARD && !(c >= 'a' && c <= 'z')) {
                if (isVisible(c)) out.append(WILDCARD);
                continue;
            }
            switch (c) {
                case '0' -> out.append('o');
                case '1', '!', '|' -> out.append('i');
                case '3' -> out.append('e');
                case '4', '@' -> out.append('a');
                case '5', '$' -> out.append('s');
                case '7', '+' -> out.append('t');
                default -> {
                    if (c >= 'a' && c <= 'z') out.append(c);
                    else if (c == WILDCARD && keepWildcards) out.append(WILDCARD);
                }
            }
        }
        return out.toString();
    }

    /** Accents (combining marks), zero-width / format characters and whitespace are not "a hidden letter". */
    private static boolean isVisible(char c) {
        int type = Character.getType(c);
        return type != Character.NON_SPACING_MARK && type != Character.ENCLOSING_MARK && type != Character.COMBINING_SPACING_MARK
                && type != Character.FORMAT && type != Character.CONTROL && !Character.isWhitespace(c)
                && type != Character.SPACE_SEPARATOR && type != Character.SURROGATE;
    }

    /** "*retard!!" -&gt; "retard": symbols at the very start and end of a word are punctuation, not a disguise. */
    private static String trimEdges(String token) {
        int start = 0;
        int end = token.length();
        while (start < end && !Character.isLetterOrDigit(token.charAt(start))) start++;
        while (end > start && !Character.isLetterOrDigit(token.charAt(end - 1))) end--;
        return token.substring(start, end);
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
