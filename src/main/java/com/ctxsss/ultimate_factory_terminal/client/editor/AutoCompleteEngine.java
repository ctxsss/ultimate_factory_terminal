package com.ctxsss.ultimate_factory_terminal.client.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pure Java VSCode-style autocomplete matching for SFML resource patterns and tag matchers. */
public final class AutoCompleteEngine {
    public static final int DEFAULT_MAX_RESULTS = 60;

    public record TokenSpan(int start, int end, String query) {}

    public record Replacement(String newText, int newCursor) {}

    private AutoCompleteEngine() {}

    /**
     * Extract the active resource token surrounding the cursor, splitting on commas or
     * standalone OR keywords outside double quotes.
     */
    public static TokenSpan extractResourceTokenAtCursor(String text, int cursor) {
        String safe = text == null ? "" : text;
        int pos = Math.max(0, Math.min(cursor, safe.length()));

        int segStart = 0;
        int segEnd = safe.length();
        boolean inQuotes = false;
        int i = 0;
        while (i < safe.length()) {
            char c = safe.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < safe.length() && safe.charAt(i + 1) == '"') {
                    i += 2;
                    continue;
                }
                if (c == '"') inQuotes = false;
                i++;
                continue;
            }
            if (c == '"') {
                inQuotes = true;
                i++;
                continue;
            }
            if (c == ',') {
                if (i < pos) {
                    segStart = i + 1;
                } else {
                    segEnd = i;
                    break;
                }
                i++;
                continue;
            }
            if (isStandaloneOr(safe, i)) {
                if (i + 2 <= pos) {
                    segStart = i + 2;
                } else if (i >= pos) {
                    segEnd = i;
                    break;
                }
                i += 2;
                continue;
            }
            i++;
        }

        int start = segStart;
        while (start < segEnd && Character.isWhitespace(safe.charAt(start))) start++;
        int end = segEnd;
        while (end > start && Character.isWhitespace(safe.charAt(end - 1))) end--;

        String query = safe.substring(start, Math.max(start, Math.min(pos, end)));
        return new TokenSpan(start, end, query);
    }

    /** Replace only the active resource token around cursor without clobbering neighbors. */
    public static Replacement applyResourceCompletion(String text, int cursor, String chosen) {
        String safe = text == null ? "" : text;
        TokenSpan token = extractResourceTokenAtCursor(safe, cursor);
        String newText = safe.substring(0, token.start()) + chosen + safe.substring(token.end());
        return new Replacement(newText, token.start() + chosen.length());
    }

    /**
     * Rank resource IDs (items like minecraft:iron_ingot, fluids like fluid::water, energy fe::):
     * 1. Full ID prefix match (case-insensitive)
     * 2. Path segment prefix match (e.g. "i" matches "minecraft:iron_ingot" and "fluid::ice")
     * 3. Full ID substring match
     */
    public static List<String> suggestResources(List<String> candidates, String query,
                                                boolean allowEmpty, boolean hideExactSoleMatch,
                                                int maxResults) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        String q = query == null ? "" : query.trim();
        if (q.startsWith("\"")) q = q.substring(1);
        if (q.isEmpty() && !allowEmpty) return List.of();
        return rankMatches(candidates, q, hideExactSoleMatch, maxResults);
    }

    /** Rank tag matchers (e.g. c:ingots/iron, minecraft:logs), ignoring optional leading '#'. */
    public static List<String> suggestTags(List<String> candidates, String query,
                                           boolean allowEmpty, boolean hideExactSoleMatch,
                                           int maxResults) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        String q = query == null ? "" : query.trim();
        if (q.startsWith("#")) q = q.substring(1).trim();
        if (q.isEmpty() && !allowEmpty) return List.of();
        return rankMatches(candidates, q, hideExactSoleMatch, maxResults);
    }

    private static List<String> rankMatches(List<String> candidates, String query,
                                            boolean hideExactSoleMatch, int maxResults) {
        int limit = Math.max(1, maxResults);
        String lowerQ = query.toLowerCase(Locale.ROOT);
        boolean hasColon = lowerQ.contains(":");

        List<String> fullPrefix = new ArrayList<>();
        List<String> pathPrefix = new ArrayList<>();
        List<String> contains = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        for (String candidate : candidates) {
            if (candidate == null || candidate.isEmpty() || !seen.add(candidate)) continue;
            if (lowerQ.isEmpty()) {
                fullPrefix.add(candidate);
                continue;
            }
            String lower = candidate.toLowerCase(Locale.ROOT);
            if (lower.startsWith(lowerQ)) {
                fullPrefix.add(candidate);
                continue;
            }
            if (!hasColon) {
                String path = extractPath(lower);
                if (path.startsWith(lowerQ)) {
                    pathPrefix.add(candidate);
                    continue;
                }
            }
            if (lower.contains(lowerQ)) {
                contains.add(candidate);
            }
        }

        Comparator<String> preferred = Comparator
                .comparingInt(AutoCompleteEngine::namespacePriority)
                .thenComparing(s -> s.toLowerCase(Locale.ROOT))
                .thenComparing(s -> s);
        fullPrefix.sort(preferred);
        pathPrefix.sort(preferred);
        contains.sort(preferred);

        List<String> merged = new ArrayList<>(Math.min(limit, fullPrefix.size() + pathPrefix.size() + contains.size()));
        appendUpTo(merged, fullPrefix, limit);
        appendUpTo(merged, pathPrefix, limit);
        appendUpTo(merged, contains, limit);

        if (hideExactSoleMatch && merged.size() == 1 && merged.getFirst().equalsIgnoreCase(query)) {
            return List.of();
        }
        return List.copyOf(merged);
    }

    private static void appendUpTo(List<String> target, List<String> source, int limit) {
        for (String s : source) {
            if (target.size() >= limit) return;
            target.add(s);
        }
    }

    private static int namespacePriority(String id) {
        if (id.equals("fe::") || id.equals("fluid::") || id.equals("item::")) return 0;
        if (id.startsWith("minecraft:")) return 1;
        if (id.startsWith("fluid::minecraft:")) return 2;
        if (id.startsWith("c:")) return 2;
        return 3;
    }

    private static String extractPath(String lowerId) {
        int doubleColon = lowerId.lastIndexOf("::");
        int singleColon = lowerId.lastIndexOf(':');
        if (doubleColon >= 0 && doubleColon + 2 < lowerId.length()) {
            // For fluid::water or fluid::minecraft:water, strip type and namespace.
            String afterType = lowerId.substring(doubleColon + 2);
            int ns = afterType.indexOf(':');
            return ns >= 0 && ns + 1 < afterType.length() ? afterType.substring(ns + 1) : afterType;
        }
        if (singleColon >= 0 && singleColon + 1 < lowerId.length()) {
            return lowerId.substring(singleColon + 1);
        }
        return lowerId;
    }

    private static boolean isStandaloneOr(String s, int pos) {
        if (pos + 2 > s.length()) return false;
        char c0 = s.charAt(pos);
        char c1 = s.charAt(pos + 1);
        if ((c0 != 'O' && c0 != 'o') || (c1 != 'R' && c1 != 'r')) return false;
        boolean leftSpace = pos > 0 && Character.isWhitespace(s.charAt(pos - 1));
        boolean rightSpace = pos + 2 < s.length() && Character.isWhitespace(s.charAt(pos + 2));
        return leftSpace && rightSpace;
    }
}
