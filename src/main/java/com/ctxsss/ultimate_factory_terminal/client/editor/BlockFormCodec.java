package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Pure Java parser/formatter for graphical parameter form fields. */
public final class BlockFormCodec {
    private BlockFormCodec() {}

    /** Format decoded labels cleanly for editing; quotes only names containing commas, quotes or edge spaces. */
    public static String formatLabels(List<String> labels) {
        if (labels.isEmpty()) return "";
        List<String> parts = new ArrayList<>(labels.size());
        for (String label : labels) {
            boolean needsQuote = label.isEmpty()
                    || label.contains(",")
                    || label.contains("\"")
                    || label.trim().length() != label.length();
            if (needsQuote) {
                parts.add("\"" + label.replace("\"", "\\\"") + "\"");
            } else {
                parts.add(label);
            }
        }
        return String.join(", ", parts);
    }

    /** Parse comma-separated decoded label names, supporting double quotes and escaped quotes. */
    public static List<String> parseLabels(String input, boolean allowEmpty) {
        if (input == null) throw new IllegalArgumentException("labels");
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean quoted = false;
        int i = 0;
        while (i < input.length()) {
            char c = input.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < input.length() && input.charAt(i + 1) == '"') {
                    current.append('"');
                    i += 2;
                    continue;
                }
                if (c == '"') {
                    inQuotes = false;
                    i++;
                    continue;
                }
                current.append(c);
                i++;
            } else if (c == '"') {
                if (current.toString().trim().length() > 0) {
                    throw new IllegalArgumentException("Unexpected quote inside label name");
                }
                current.setLength(0);
                inQuotes = true;
                quoted = true;
                i++;
            } else if (c == ',') {
                String value = quoted ? current.toString() : current.toString().trim();
                if (!value.isEmpty() || quoted) {
                    result.add(value);
                }
                current.setLength(0);
                quoted = false;
                i++;
            } else {
                if (quoted && !Character.isWhitespace(c)) {
                    throw new IllegalArgumentException("Unexpected characters after closing quote");
                }
                if (!quoted) current.append(c);
                i++;
            }
        }
        if (inQuotes) throw new IllegalArgumentException("Unterminated quote in label list");
        String tail = quoted ? current.toString() : current.toString().trim();
        if (!tail.isEmpty() || quoted) {
            result.add(tail);
        }
        if (!allowEmpty && result.isEmpty()) {
            throw new IllegalArgumentException("At least one label is required");
        }
        for (String name : result) {
            if (name.isEmpty()) throw new IllegalArgumentException("Label name cannot be empty");
        }
        return List.copyOf(result);
    }

    /** Format resource patterns (already in SFML spelling) joined by OR. */
    public static String formatResources(List<String> resources, String separator) {
        return String.join(separator, resources);
    }

    /**
     * Parse resource patterns separated by commas or standalone OR keywords outside quotes.
     * Retains SFML spelling (e.g. fluid::water, fe::, minecraft:iron_ingot, "quoted").
     */
    public static List<String> parseResources(String input) {
        if (input == null || input.trim().isEmpty()) return List.of();
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        int i = 0;
        while (i < input.length()) {
            char c = input.charAt(i);
            if (inQuotes) {
                current.append(c);
                if (c == '\\' && i + 1 < input.length() && input.charAt(i + 1) == '"') {
                    current.append(input.charAt(i + 1));
                    i += 2;
                    continue;
                }
                if (c == '"') inQuotes = false;
                i++;
                continue;
            }
            if (c == '"') {
                inQuotes = true;
                current.append(c);
                i++;
                continue;
            }
            if (c == ',') {
                pushResource(result, current);
                i++;
                continue;
            }
            if (isStandaloneOr(input, i)) {
                pushResource(result, current);
                i += 2;
                continue;
            }
            current.append(c);
            i++;
        }
        if (inQuotes) throw new IllegalArgumentException("Unterminated quote in resource list");
        pushResource(result, current);
        return List.copyOf(result);
    }

    private static void pushResource(List<String> out, StringBuilder current) {
        String value = current.toString().trim();
        current.setLength(0);
        if (!value.isEmpty()) out.add(value);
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

    public static String formatSlots(List<Block.Slots> slots) {
        if (slots.isEmpty()) return "";
        List<String> parts = new ArrayList<>(slots.size());
        for (Block.Slots slot : slots) {
            parts.add(slot.first() == slot.last()
                    ? Long.toString(slot.first())
                    : slot.first() + "-" + slot.last());
        }
        return String.join(", ", parts);
    }

    public static List<Block.Slots> parseSlots(String input) {
        if (input == null || input.trim().isEmpty()) return List.of();
        List<Block.Slots> result = new ArrayList<>();
        for (String rawPart : input.split(",")) {
            String part = rawPart.trim();
            if (part.isEmpty()) continue;
            int dash = part.indexOf('-');
            if (dash < 0) {
                long value = parseNonNegativeLong(part, "slot");
                result.add(new Block.Slots(value, value));
            } else {
                if (part.indexOf('-', dash + 1) >= 0) {
                    throw new IllegalArgumentException("Invalid slot range: " + part);
                }
                long first = parseNonNegativeLong(part.substring(0, dash).trim(), "slot start");
                long last = parseNonNegativeLong(part.substring(dash + 1).trim(), "slot end");
                result.add(new Block.Slots(first, last));
            }
        }
        return List.copyOf(result);
    }

    public static int parseNonNegativeInt(String input, String fieldName) {
        if (input == null || input.trim().isEmpty())
            throw new IllegalArgumentException("Missing " + fieldName);
        int value = Integer.parseInt(input.trim());
        if (value < 0) throw new IllegalArgumentException(fieldName + " must be >= 0");
        return value;
    }

    public static long parseNonNegativeLong(String input, String fieldName) {
        if (input == null || input.trim().isEmpty())
            throw new IllegalArgumentException("Missing " + fieldName);
        long value = Long.parseLong(input.trim());
        if (value < 0) throw new IllegalArgumentException(fieldName + " must be >= 0");
        return value;
    }

    public static Optional<Block.Quantity> parseOptionalQuantity(String input, boolean each, String fieldName) {
        if (input == null || input.trim().isEmpty()) return Optional.empty();
        return Optional.of(new Block.Quantity(parseNonNegativeLong(input, fieldName), each));
    }

    public static Block.Filter parseFilter(String resourcesInput, String tagInput, boolean withoutTag) {
        List<String> resources = parseResources(resourcesInput);
        String trimmedTag = tagInput == null ? "" : tagInput.trim();
        Optional<Block.Tag> tag;
        if (trimmedTag.isEmpty()) {
            tag = Optional.empty();
        } else {
            // Strip optional leading '#' only if user typed it; SfmlWriter emits TAG matcher directly.
            String normalized = trimmedTag.startsWith("#") ? trimmedTag.substring(1).trim() : trimmedTag;
            if (normalized.isEmpty()) throw new IllegalArgumentException("Tag matcher cannot be empty");
            tag = Optional.of(new Block.Tag(normalized, withoutTag));
        }
        return new Block.Filter(resources, tag);
    }
}
