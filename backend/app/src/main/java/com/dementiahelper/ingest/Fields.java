package com.dementiahelper.ingest;

import com.dementiahelper.directory.Ownership;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/** Small, pure clean-ups shared by the adapters: phone numbers, capitalization, ownership, ZIP codes. */
final class Fields {

    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z']*");
    /** Kept upper case when a name is re-cased. */
    private static final java.util.Set<String> ACRONYMS = java.util.Set.of("LLC", "INC", "II", "III", "IV", "MD", "DO",
            "PHD", "PSYD", "NP", "PA", "RN", "OSU", "VA", "LTD", "HHA", "SNF", "USA", "PC", "DBA", "OH", "PLLC", "LLP");
    private static final java.util.Set<String> SMALL = java.util.Set.of("of", "and", "the", "at", "for", "in", "on");

    private Fields() {
    }

    /** A field as trimmed text; null for missing, blank or the CMS placeholder "-". */
    static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        if (v == null || v.isNull() || v.isMissingNode()) {
            return null;
        }
        String s = v.asString().trim();
        return s.isEmpty() || s.equals("-") ? null : s;
    }

    /** US numbers as 614-555-0100; anything else (extensions aside) as given, or null when there are no digits. */
    static String phone(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() == 11 && digits.startsWith("1")) {
            digits = digits.substring(1);
        }
        if (digits.length() == 10) {
            return digits.substring(0, 3) + "-" + digits.substring(3, 6) + "-" + digits.substring(6);
        }
        if (digits.isEmpty()) {
            return null;
        }
        String s = raw.trim();
        return s.length() > 40 ? null : s;
    }

    /** Only the digits, for comparing two phone numbers. */
    static String digits(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    /** The five-digit ZIP of a ZIP or ZIP+4, or null. */
    static String zip5(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        return digits.length() >= 5 ? digits.substring(0, 5) : null;
    }

    /**
     * Re-cases ALL-CAPS text from a registry ("MOUNT CARMEL HEALTH" to "Mount Carmel Health"). Mixed-case text is
     * left as the source wrote it.
     */
    static String titleCase(String s) {
        if (s == null || !s.equals(s.toUpperCase(Locale.ROOT))) {
            return s;
        }
        Matcher m = WORD.matcher(s.toLowerCase(Locale.ROOT));
        StringBuilder out = new StringBuilder();
        boolean first = true;
        while (m.find()) {
            String w = m.group();
            String upper = w.toUpperCase(Locale.ROOT);
            String replacement;
            if (ACRONYMS.contains(upper.replace("'", ""))) {
                replacement = upper;
            } else if (!first && SMALL.contains(w)) {
                replacement = w;
            } else if (w.startsWith("mc") && w.length() > 2) {
                replacement = "Mc" + Character.toUpperCase(w.charAt(2)) + w.substring(3);
            } else {
                replacement = Character.toUpperCase(w.charAt(0)) + w.substring(1);
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
            first = false;
        }
        m.appendTail(out);
        return out.toString();
    }

    /**
     * CMS ownership wording ("For profit - Corporation", "NON-PROFIT", "Government - County", "VOLUNTARY NON PROFIT -
     * RELIGIOUS AFFILIATION", "PROPRIETARY") as an {@link Ownership}; null when it says something else.
     */
    static Ownership ownership(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (s.contains("nonprofit") || s.startsWith("voluntary") || s.contains("church")) {
            return Ownership.NONPROFIT;
        }
        if (s.contains("gov")) {
            return Ownership.GOVERNMENT;
        }
        if (s.contains("profit") || s.contains("proprietary")) {
            return Ownership.FOR_PROFIT;
        }
        return null;
    }

    /** Cuts text to {@code max} characters at a word boundary, with an ellipsis when it cut. */
    static String shorten(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        int cut = s.lastIndexOf(' ', max - 1);
        return s.substring(0, cut > max / 2 ? cut : max - 1).stripTrailing() + "…";
    }

    /** Collapses runs of whitespace (registries pad and wrap text). */
    static String squash(String s) {
        return s == null ? null : s.replaceAll("\\s+", " ").trim();
    }
}
