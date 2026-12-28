package com.ctxsss.ultimate_factory_terminal.client.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pure Java VSCode-style autocomplete helper for comma-separated SFML label inputs. */
public final class LabelAutoComplete {
    public record BoundLabel(String name, int blockCount) {}

    public record TokenSpan(int start, int end, String query, boolean quoted) {}

    public record Replacement(String newText, int newCursor) {}

    private LabelAutoComplete() {}

    public static List<BoundLabel> sortAndFilter(Iterable<BoundLabel> labels) {
        List<BoundLabel> result = new ArrayList<>();
        for (BoundLabel label : labels) {
            if (label != null && label.name() != null && !label.name().isEmpty() && label.blockCount() > 0) {
                result.add(label);
            }
        }
        result.sort(Comparator.comparing((BoundLabel l) -> l.name().toLowerCase(Locale.ROOT))
                .thenComparing(BoundLabel::name));
        return List.copyOf(result);
    }

    /**
     * Locate the active comma-separated label token surrounding the cursor position.
     * Respects double-quoted labels and escaped quotes (\\").
     */
    public static TokenSpan extractTokenAtCursor(String text, int cursor) {
        String safeText = text == null ? "" : text;
        int pos = Math.max(0, Math.min(cursor, safeText.length()));

        // Walk the string tracking quote state to find exact CSV segment boundaries containing pos.
        int segStart = 0;
        int segEnd = safeText.length();
        boolean inQuotes = false;
        for (int i = 0; i < safeText.length(); i++) {
            char c = safeText.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < safeText.length() && safeText.charAt(i + 1) == '"') {
                    i++;
                    continue;
                }
                if (c == '"') inQuotes = false;
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    if (i < pos) {
                        segStart = i + 1;
                    } else {
                        segEnd = i;
                        break;
                    }
                }
            }
        }

        // Trim leading/trailing horizontal spaces around the active token.
        int start = segStart;
        while (start < segEnd && Character.isWhitespace(safeText.charAt(start))) start++;
        int end = segEnd;
        while (end > start && Character.isWhitespace(safeText.charAt(end - 1))) end--;

        boolean quoted = start < end && safeText.charAt(start) == '"';
        String raw = safeText.substring(start, Math.max(start, Math.min(pos, end)));
        String query;
        if (quoted) {
            String inside = raw.substring(1);
            if (inside.endsWith("\"") && !inside.endsWith("\\\"")) {
                inside = inside.substring(0, inside.length() - 1);
            }
            query = inside.replace("\\\"", "\"");
        } else {
            query = raw;
        }
        return new TokenSpan(start, end, query, quoted);
    }

    /**
     * Rank matching labels: case-insensitive prefix matches first, then substring matches.
     */
    public static List<String> suggest(List<String> availableLabels, String query,
                                       boolean allowEmptyQuery, boolean hideExactSoleMatch) {
        if (availableLabels == null || availableLabels.isEmpty()) return List.of();
        String q = query == null ? "" : query;
        if (q.isEmpty() && !allowEmptyQuery) return List.of();

        String lowerQuery = q.toLowerCase(Locale.ROOT);
        Set<String> prefix = new LinkedHashSet<>();
        Set<String> contains = new LinkedHashSet<>();

        List<String> sorted = new ArrayList<>(availableLabels);
        sorted.sort(Comparator.comparing((String s) -> s.toLowerCase(Locale.ROOT)).thenComparing(s -> s));

        for (String candidate : sorted) {
            if (candidate == null || candidate.isEmpty()) continue;
            if (q.isEmpty()) {
                prefix.add(candidate);
                continue;
            }
            String lowerCandidate = candidate.toLowerCase(Locale.ROOT);
            if (lowerCandidate.startsWith(lowerQuery)) {
                prefix.add(candidate);
            } else if (lowerCandidate.contains(lowerQuery)) {
                contains.add(candidate);
            }
        }

        List<String> result = new ArrayList<>(prefix.size() + contains.size());
        result.addAll(prefix);
        result.addAll(contains);
        if (hideExactSoleMatch && result.size() == 1 && result.getFirst().equals(q)) {
            return List.of();
        }
        return List.copyOf(result);
    }

    /** Replace the active CSV token at cursor with the chosen label (quoting only when needed). */
    public static Replacement applyCompletion(String text, int cursor, String chosenLabel) {
        String safeText = text == null ? "" : text;
        TokenSpan token = extractTokenAtCursor(safeText, cursor);
        String formatted = formatSingleLabel(chosenLabel);
        String newText = safeText.substring(0, token.start()) + formatted + safeText.substring(token.end());
        int newCursor = token.start() + formatted.length();
        return new Replacement(newText, newCursor);
    }

    /** Append a label to a CSV input (avoiding duplicate separator whitespace). */
    public static Replacement appendLabel(String text, String chosenLabel) {
        String safeText = text == null ? "" : text;
        String trimmed = safeText.trim();
        String formatted = formatSingleLabel(chosenLabel);
        if (trimmed.isEmpty()) {
            return new Replacement(formatted, formatted.length());
        }
        if (trimmed.endsWith(",")) {
            String next = trimmed + " " + formatted;
            return new Replacement(next, next.length());
        }
        String next = trimmed + ", " + formatted;
        return new Replacement(next, next.length());
    }

    private static String formatSingleLabel(String label) {
        return BlockFormCodec.formatLabels(List.of(label));
    }
}
