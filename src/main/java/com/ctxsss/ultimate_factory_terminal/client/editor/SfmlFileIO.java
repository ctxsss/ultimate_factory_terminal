package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Sfml;
import com.ctxsss.ultimate_factory_terminal.sfml.SfmlDocument;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Pure Java import/export utilities for .sfm/.sfml and .txt files. */
public final class SfmlFileIO {
    public record ImportResult(String content, boolean convertedFromTxt, String fileName) {}

    private SfmlFileIO() {}

    public static Path ensureDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        return dir;
    }

    public static List<Path> listImportableFiles(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) return List.of();
        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> isSupportedExtension(p.getFileName().toString()))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .toList();
        } catch (IOException ignored) {
            return List.of();
        }
    }

    public static boolean isSupportedExtension(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".sfm") || lower.endsWith(".sfml") || lower.endsWith(".txt");
    }

    /**
     * Read a .sfm, .sfml, or .txt file as UTF-8.
     * For .txt files, translates Windows/classic line endings to LF while preserving SFML text verbatim.
     */
    public static ImportResult readForImport(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("File does not exist: " + file);
        }
        String name = file.getFileName().toString();
        String lower = name.toLowerCase(Locale.ROOT);
        if (!isSupportedExtension(lower)) {
            throw new IllegalArgumentException("Only .sfm, .sfml and .txt files are supported");
        }
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        boolean isTxt = lower.endsWith(".txt");
        String content = isTxt ? translateTxtToSfml(raw) : raw;
        return new ImportResult(content, isTxt, name);
    }

    /**
     * Convert a .txt file's contents into SFML format:
     * - Strips UTF-8 BOM if present only? No, preserves BOM if valid; normalizes CRLF/CR to LF.
     * - If the text already parses as valid SFML, returns it normalized cleanly.
     * - Otherwise preserves non-empty text verbatim so the native editor can inspect/fix it without loss.
     */
    public static String translateTxtToSfml(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        SfmlDocument parsed = Sfml.parse(normalized);
        if (parsed.isSyntaxValid()) {
            return normalized;
        }
        // Keep exact original draft if not yet valid SFML so nothing is lost.
        return normalized;
    }

    /** Sanitize a base name into a safe .sfm filename (supports CJK characters). */
    public static String sanitizeSfmFileName(String input) {
        String base = input == null ? "" : input.trim();
        String lower = base.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".sfm")) base = base.substring(0, base.length() - 4);
        else if (lower.endsWith(".sfml")) base = base.substring(0, base.length() - 5);
        else if (lower.endsWith(".txt")) base = base.substring(0, base.length() - 4);

        base = base.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (base.isEmpty()) base = "program";
        return base + ".sfm";
    }

    /** Export SFML text as a UTF-8 .sfm file without truncation. */
    public static Path exportSfml(Path dir, String suggestedName, String sfmlText) throws IOException {
        ensureDirectory(dir);
        String fileName = sanitizeSfmFileName(suggestedName);
        Path target = dir.resolve(fileName);
        Files.writeString(target, sfmlText == null ? "" : sfmlText, StandardCharsets.UTF_8);
        return target;
    }
}
