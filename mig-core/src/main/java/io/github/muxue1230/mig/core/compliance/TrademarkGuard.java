package io.github.muxue1230.mig.core.compliance;

import io.github.muxue1230.mig.api.MigConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Enforces {@link MigConstants#MANUFACTURER} ({@code MI-ARSENAL}) brand compliance and rejects
 * prohibited private corporate firearms/optics trademarks across loaded specs and text.
 */
public final class TrademarkGuard {
    private static final List<String> BANNED_TOKENS = List.of(
            join("gl", "ock"),
            join("h", "&k"),
            join("heck", "ler"),
            join("mp", "5"),
            join("s", "&w"),
            join("smith & wes", "son"),
            join("reming", "ton"),
            join("ber", "etta"),
            join("bar", "rett"),
            join("k", "ac"),
            join("knight's arma", "ment"),
            join("co", "lt"),
            join("fn", " "),
            join("fabrique nation", "ale"),
            join("fn her", "stal"),
            join("mag", "pul"),
            join("m-", "lok"),
            join("eo", "tech"),
            join("trij", "icon"),
            join("ac", "og"),
            join("aim", "point"),
            join("kalashnikov con", "cern"),
            join("vu", "du"),
            join("r", "mr"),
            join("u", "sp"),
            join("kr", "iss"),
            join("smg_vec", "tor"),
            join("vector_f", "lat"),
            join("kr", "ink"),
            join("sig sau", "er"),
            join("moss", "berg"),
            join("ben", "elli"),
            join("st", "eyr"),
            join("izhm", "ash"),
            join("cz-u", "sa"),
            join("mau", "ser"),
            join("wal", "ther"),
            join("brown", "ing"),
            join("sau", "er"),
            join("desert te", "ch"),
            join("accuracy internat", "ional")
    );
    private static final List<String> WHOLE_WORD_TOKENS = List.of(
            join("k", "ac"),
            join("co", "lt"),
            join("ac", "og"),
            join("mp", "5"),
            join("r", "mr"),
            join("u", "sp")
    );

    private TrademarkGuard() {}

    private static String join(String a, String b) {
        return a + b;
    }

    /**
     * Returns all banned trademark tokens matched in {@code input}, or an empty list if compliant.
     */
    public static List<String> findViolations(String input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        String lower = input.toLowerCase(Locale.ROOT);
        List<String> hits = new ArrayList<>();
        for (String token : BANNED_TOKENS) {
            if (token.equals("fn ")) {
                if (containsWholeToken(lower, "fn")) {
                    hits.add("fn");
                }
            } else if (WHOLE_WORD_TOKENS.contains(token)) {
                if (containsWholeToken(lower, token)) {
                    hits.add(token);
                }
            } else if (lower.contains(token)) {
                hits.add(token);
            }
        }
        return hits;
    }

    public static void assertCompliant(String context, String input) {
        List<String> hits = findViolations(input);
        if (!hits.isEmpty()) {
            throw new IllegalArgumentException("Trademark violation in " + context + ": " + hits);
        }
    }

    private static boolean containsWholeToken(String lower, String word) {
        int idx = lower.indexOf(word);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(lower.charAt(idx - 1));
            int end = idx + word.length();
            boolean rightOk = end == lower.length() || !Character.isLetterOrDigit(lower.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            idx = lower.indexOf(word, idx + 1);
        }
        return false;
    }
}
