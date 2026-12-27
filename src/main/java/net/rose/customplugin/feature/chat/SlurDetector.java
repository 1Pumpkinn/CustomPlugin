package net.rose.customplugin.feature.chat;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Finds listed words in a chat message, even when they are disguised. Pure Java (no Bukkit), so it can be tested alone.
 *
 * <p>Every word of the message is checked in five ways:
 * <ol>
 *   <li><b>Cleaned:</b> lower case, accents and zero-width characters removed, common look-alikes turned back into
 *       letters (1 / ! -&gt; i, 3 -&gt; e, 4 / @ -&gt; a, 0 -&gt; o, $ / 5 -&gt; s, 7 / + -&gt; t), everything else that is not
 *       a letter dropped (so {@code n.i.g.g.e.r} works) and repeated letters squeezed to one (so {@code niiigger}
 *       works). Letters spread over single-character words ({@code n i g g e r}) are glued back together.</li>
 *   <li><b>Masked:</b> every symbol, digit or foreign letter left in the word stands for one unknown letter, so
 *       {@code f*ggot}, {@code f#ggot}, {@code f%ggot}, {@code f_ggot} and {@code f**got} still match
 *       {@code faggot}. A masked match needs at least 3 real letters and no more than a third of the term hidden.</li>
 *   <li><b>Scrambled:</b> one pair of neighbouring letters swapped around. Only for terms of 5 letters or more.</li>
 *   <li><b>Respelled:</b> a common alternate ending ({@code -ur}, {@code -uh}, {@code -ie}...), a dropped first vowel,
 *       {@code q} typed for {@code g} or {@code ph} for {@code f}. Only for words (not whole words) of 5 letters or
 *       more. These are worked out from the listed word, so they don't have to be listed.</li>
 *   <li><b>Split:</b> a listed word broken into up to 4 chunks ({@code abc def}), or sent over several short messages.
 *       The chunks have to spell the word exactly, so this never matches part of a longer word.</li>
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

    // Written with plain letters: disguises are handled, so never list variants such as look-alike spellings.
    /** Flagged when they appear anywhere inside a word. */
    private static final List<String> WORDS = List.of(
            "nigger", "nigga", "faggot", "tranny", "wetback");
    /** Flagged only when the whole word is exactly this (short words that sit inside normal words). */
    private static final List<String> WHOLE_WORDS = List.of(
            "fag", "fags", "kike", "spic", "retard", "retards", "retarded");
    /** Innocent words that contain a listed one, so they are never flagged. */
    private static final List<String> ALLOWED_WORDS = List.of(
            "snigger", "sniggers", "sniggered", "sniggering", "niger", "nigeria", "nigerian", "nigerians");
    /** Normal English when split in two, so chunks are not joined for them. */
    private static final List<String> SPLIT_EXEMPT_WORDS = List.of(
            "wetback");
    /** What staff alerts and reports call each listed word. Anything not listed is "a slur". */
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("nigger", "n-word"),
            Map.entry("nigga", "n-word"),
            Map.entry("faggot", "f-slur"),
            Map.entry("fag", "f-slur"),
            Map.entry("fags", "f-slur"),
            Map.entry("tranny", "t-slur"),
            Map.entry("retard", "r-slur"),
            Map.entry("retards", "r-slur"),
            Map.entry("retarded", "r-slur"),
            Map.entry("kike", "antisemitic slur"),
            Map.entry("spic", "anti-Hispanic slur"),
            Map.entry("wetback", "anti-Hispanic slur"));

    /**
     * Hate terms and codes that team names may not contain, on top of the anti-slur lists. Plain letters are enough:
     * look-alikes (h1tler), spaces, underscores and repeated letters are handled. Chat is not checked for these.
     */
    private static final List<String> BLOCKED_NAMES = List.of(
            "kkk", "kuklux", "hitler", "nazi", "siegheil", "whitepower", "whitepride", "chink", "gook");

    private static final char WILDCARD = '?';

    private record Term(String original, String raw, String squeezed) {
    }

    private final List<Term> words = new ArrayList<>();
    private final List<Term> wholeWords = new ArrayList<>();
    private final Set<String> allowed = new HashSet<>();
    private final List<Term> swappedWords = new ArrayList<>();
    private final List<Term> swappedWholeWords = new ArrayList<>();

    private final List<Respelling> respellings = new ArrayList<>();

    private record Respelling(String original, Pattern pattern) {
    }

    private final List<Respelling> splittable = new ArrayList<>();

    private static final int MAX_PIECES = 4;
    private static final int MAX_FRAGMENT_LENGTH = 4;

    private static final int MIN_SWAP_LENGTH = 5;
    private static final int MIN_RESPELL_LENGTH = 5;
    private static final int MIN_SPELLING_LENGTH = 4;

    private static final String LOOKALIKES =
            "\u0430\u0435\u043e\u0440\u0441\u0445\u0443\u0456\u0458\u0455\u043a\u0501\u0261"
                    + "\u03b1\u03b5\u03b9\u03bf\u03ba"
                    + "\u1d00\u0299\u1d04\u1d05\u1d07\ua730\u0262\u029c\u026a\u1d0a\u1d0b\u029f\u1d0d\u0274\u1d0f\u1d18\u0280\ua731\u1d1b\u1d1c\u1d20\u1d21\u028f\u1d22";
    private static final String LOOKALIKE_LETTERS =
            "aeopcxyijskdg"
                    + "aeiok"
                    + "abcdefghijklmnoprstuvwyz";

    /** A detector with the server's lists above. */
    public static SlurDetector standard() {
        return new SlurDetector(WORDS, WHOLE_WORDS, ALLOWED_WORDS, SPLIT_EXEMPT_WORDS);
    }

    /** The label for a listed word, or null. */
    public static String labelOf(String term) {
        return LABELS.get(term.toLowerCase(Locale.ROOT));
    }

    public SlurDetector(Collection<String> words, Collection<String> wholeWords, Collection<String> allowed,
                        Collection<String> splitExempt) {
        for (String word : words) addTerm(this.words, word);
        for (String word : wholeWords) addTerm(this.wholeWords, word);
        for (Term term : this.words) addSwaps(swappedWords, term);
        for (Term term : this.wholeWords) addSwaps(swappedWholeWords, term);
        for (Term term : this.words) addRespellings(term);
        Set<String> exempt = new HashSet<>();
        for (String word : splitExempt) exempt.add(clean(word));
        for (Term term : this.words) {
            if (term.raw().length() >= MIN_RESPELL_LENGTH && !exempt.contains(term.raw())) {
                splittable.add(new Respelling(term.original(), stretchable(term.raw())));
            }
        }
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

    private static void addSwaps(List<Term> into, Term term) {
        String raw = term.raw();
        if (raw.length() < MIN_SWAP_LENGTH) return;
        for (int i = 0; i + 1 < raw.length(); i++) {
            if (raw.charAt(i) == raw.charAt(i + 1)) continue;
            char[] letters = raw.toCharArray();
            letters[i] = raw.charAt(i + 1);
            letters[i + 1] = raw.charAt(i);
            String swapped = new String(letters);
            into.add(new Term(term.original(), swapped, squeeze(swapped)));
        }
    }

    private void addRespellings(Term term) {
        String raw = term.raw();
        if (raw.length() < MIN_RESPELL_LENGTH) return;

        Set<String> spellings = new LinkedHashSet<>();
        spellings.add(raw);
        String stem = raw.substring(0, raw.length() - 2);
        if (raw.endsWith("er")) {
            for (String ending : List.of("ar", "ir", "or", "ur", "uh", "r")) spellings.add(stem + ending);
        } else if (raw.endsWith("ot")) {
            for (String ending : List.of("it", "at", "ut")) spellings.add(stem + ending);
        } else if (raw.endsWith("ck")) {
            spellings.add(stem + "k");
        }
        if (raw.endsWith("y")) spellings.add(raw.substring(0, raw.length() - 1) + "ie");
        String noVowel = raw.replaceFirst("[aeiou]", "");
        if (noVowel.length() >= MIN_SPELLING_LENGTH) spellings.add(noVowel);

        for (String spelling : List.copyOf(spellings)) {
            spellings.add(spelling.replace('g', 'q'));
            if (spelling.startsWith("f")) spellings.add("ph" + spelling.substring(1));
        }
        spellings.remove(raw);
        for (String spelling : spellings) respellings.add(new Respelling(term.original(), stretchable(spelling)));
    }

    /** Matches the spelling with any letter held down longer, while a double letter still needs at least two. */
    private static Pattern stretchable(String spelling) {
        StringBuilder regex = new StringBuilder();
        int i = 0;
        while (i < spelling.length()) {
            int end = i;
            while (end < spelling.length() && spelling.charAt(end) == spelling.charAt(i)) end++;
            regex.append(spelling.charAt(i)).append('{').append(end - i).append(",}");
            i = end;
        }
        return Pattern.compile(regex.toString());
    }

    /** Whether a name that stays on screen (a team name) is offensive, also with its spaces and underscores taken out. */
    public boolean isBlockedName(String name) {
        String joined = name.replaceAll("[\\s_]+", "");
        if (find(name.replace('_', ' ')) != null || find(joined) != null) return true;

        String letters = clean(joined);
        for (String term : BLOCKED_NAMES) {
            // Number codes are compared as typed. Words aren't squeezed, which would turn "kkk" into every "k".
            boolean found = term.chars().anyMatch(Character::isDigit)
                    ? joined.contains(term)
                    : stretchable(term).matcher(letters).find();
            if (found) return true;
        }
        return false;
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
        Match fromRun = checkRun(run, runLetters);
        return fromRun != null ? fromRun : checkChunks(tokens);
    }

    /** The line with every listed word in it replaced by its label. {@code label} is given the listed word. */
    public String censor(String line, UnaryOperator<String> label) {
        String text = " " + String.join(" ", line.trim().split("\\s+")) + " ";
        for (int i = 0; i < 20; i++) {
            Match match = find(text);
            if (match == null) break;
            String next = text.replace(" " + match.used() + " ", " " + label.apply(match.term()) + " ");
            if (next.equals(text)) break;
            text = next;
        }
        return text.trim();
    }

    /** A short single word, which could be one piece of a word sent over several messages. */
    public static boolean isFragment(String message) {
        String trimmed = message.trim();
        if (trimmed.chars().anyMatch(Character::isWhitespace)) return false;
        int length = clean(trimEdges(trimmed)).length();
        return length > 0 && length <= MAX_FRAGMENT_LENGTH;
    }

    /** Do the latest messages, ending with the last one, spell a listed word together? Oldest first. */
    public Match findAcross(List<String> fragments) {
        for (int start = 0; start + 1 < fragments.size(); start++) {
            List<String> pieces = fragments.subList(start, fragments.size());
            StringBuilder joined = new StringBuilder();
            for (String piece : pieces) joined.append(clean(trimEdges(piece.trim())));
            String original = spelledBy(joined.toString());
            if (original != null) return new Match(original, String.join(" + ", pieces));
        }
        return null;
    }

    private Match checkChunks(String[] tokens) {
        for (int start = 0; start < tokens.length; start++) {
            StringBuilder joined = new StringBuilder();
            for (int end = start; end < tokens.length && end - start < MAX_PIECES; end++) {
                String piece = clean(trimEdges(tokens[end]));
                if (piece.isEmpty()) break;
                joined.append(piece);
                if (end == start) continue;
                String original = spelledBy(joined.toString());
                if (original != null) {
                    return new Match(original, String.join(" ", Arrays.copyOfRange(tokens, start, end + 1)));
                }
            }
        }
        return null;
    }

    private String spelledBy(String letters) {
        if (allowed.contains(letters)) return null;
        for (Respelling term : splittable) {
            if (term.pattern().matcher(letters).matches()) return term.original();
        }
        return null;
    }

    private Match checkRun(List<String> run, StringBuilder letters) {
        if (run.size() < 3) return null;
        String squeezed = squeeze(letters.toString());
        Term term = containing(squeezed);
        String original = term != null ? term.original() : nearMiss(letters.toString());
        return original == null ? null : new Match(original, String.join(" ", run));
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
            String original = nearMiss(clean(variant));
            if (original != null) return new Match(original, token);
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

    /** The listed word that a cleaned word is a swapped or respelled version of, or null. */
    private String nearMiss(String cleaned) {
        Term term = scrambled(cleaned);
        if (term != null) return term.original();
        for (Respelling respelling : respellings) {
            if (respelling.pattern().matcher(cleaned).find()) return respelling.original();
        }
        return null;
    }

    /**
     * The term a cleaned word spells with two neighbouring letters swapped. Compared without squeezing double letters
     * (only runs of three or more are cut to two), otherwise a swapped "ingger" would flag "finger" and "singer".
     */
    private Term scrambled(String cleaned) {
        String letters = cleaned.replaceAll("(.)\\1{2,}", "$1$1");
        for (Term term : swappedWords) if (letters.contains(term.raw())) return term;
        for (Term term : swappedWholeWords) if (letters.equals(term.raw())) return term;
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
        String s = fold(text);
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
                case '6', '9' -> out.append('g');
                default -> {
                    if (c >= 'a' && c <= 'z') out.append(c);
                    else if (c == WILDCARD && keepWildcards) out.append(WILDCARD);
                }
            }
        }
        return out.toString();
    }

    /**
     * Lower case with accents split off, and letters from other alphabets that look identical turned into a-z.
     * Normalising comes first so that bold or italic "math" letters become plain ones before lower-casing.
     */
    private static String fold(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int at = LOOKALIKES.indexOf(c);
            out.append(at < 0 ? c : LOOKALIKE_LETTERS.charAt(at));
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
        String s = fold(text);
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
