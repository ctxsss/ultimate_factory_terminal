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

    /** Raised when a user selects or types a file with an unsupported extension. */
    public static final class UnsupportedExtensionException extends IllegalArgumentException {
        private final String extension;

        public UnsupportedExtensionException(String extension) {
            super("Unsupported file extension: " + (extension.isEmpty() ? "(none)" : extension));
            this.extension = extension;
        }

        public String extension() {
            return extension;
        }
    }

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

    public static String extensionOf(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        int sep = Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'));
        if (dot <= sep || dot == fileName.length() - 1) return "";
        return fileName.substring(dot).toLowerCase(Locale.ROOT);
    }

    public static boolean isSupportedExtension(String fileName) {
        String ext = extensionOf(fileName);
        return ext.equals(".sfm") || ext.equals(".sfml") || ext.equals(".txt");
    }

    /**
     * Read a .sfm, .sfml, or .txt file as UTF-8.
     * Rejects unsupported extensions with UnsupportedExtensionException so UI shows a clear error.
     */
    public static ImportResult readForImport(Path file) throws IOException {
        if (file == null) {
            throw new IOException("No file path specified");
        }
        String name = file.getFileName() == null ? file.toString() : file.getFileName().toString();
        if (!isSupportedExtension(name)) {
            throw new UnsupportedExtensionException(extensionOf(name));
        }
        if (!Files.isRegularFile(file)) {
            throw new IOException("File does not exist: " + file);
        }
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        boolean isTxt = extensionOf(name).equals(".txt");
        String content = isTxt ? translateTxtToSfml(raw) : raw;
        return new ImportResult(content, isTxt, name);
    }

    /** Convert a .txt file's contents into SFML format while preserving text verbatim. */
    public static String translateTxtToSfml(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        SfmlDocument parsed = Sfml.parse(normalized);
        if (parsed.isSyntaxValid()) {
            return normalized;
        }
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

    /** Export SFML text as a UTF-8 .sfm file inside the given directory. */
    public static Path exportSfml(Path dir, String suggestedName, String sfmlText) throws IOException {
        ensureDirectory(dir);
        String fileName = sanitizeSfmFileName(suggestedName);
        Path target = dir.resolve(fileName);
        Files.writeString(target, sfmlText == null ? "" : sfmlText, StandardCharsets.UTF_8);
        return target;
    }

    /**
     * Export SFML text to a specific file path chosen by the user.
     * Appends .sfm when no extension is given; rejects non-.sfm/.sfml extensions.
     */
    public static Path exportSfmlToPath(Path rawTarget, String sfmlText) throws IOException {
        if (rawTarget == null) {
            throw new IOException("No export path specified");
        }
        String name = rawTarget.getFileName() == null ? "" : rawTarget.getFileName().toString().trim();
        if (name.isEmpty()) {
            throw new IOException("Export filename cannot be empty");
        }
        String ext = extensionOf(name);
        Path target = rawTarget;
        if (ext.isEmpty()) {
            target = rawTarget.resolveSibling(name + ".sfm");
        } else if (!ext.equals(".sfm") && !ext.equals(".sfml")) {
            throw new UnsupportedExtensionException(ext);
        }
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.writeString(target, sfmlText == null ? "" : sfmlText, StandardCharsets.UTF_8);
        return target;
    }
}
