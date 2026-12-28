package com.ctxsss.ultimate_factory_terminal.client.editor;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Client-only editor preferences (never written into SFML text). */
public final class EditorSettings {
    private static final String KEY_AUTO_COMPLETE = "auto_complete_enabled";
    private static final String KEY_DEFAULT_GRAPHICAL = "default_to_graphical_editor";

    private static boolean autoCompleteEnabled = true; // Default ON.
    private static boolean defaultToGraphicalEditor = true; // Default ON per user request.
    private static boolean loaded = false;
    private static Path configPath = null;

    private EditorSettings() {}

    public static void bindConfigPath(Path path) {
        configPath = path;
        if (!loaded && path != null) {
            load(path);
        }
    }

    public static boolean isAutoCompleteEnabled() {
        return autoCompleteEnabled;
    }

    public static void setAutoCompleteEnabled(boolean enabled) {
        autoCompleteEnabled = enabled;
        if (configPath != null) {
            save(configPath);
        }
    }

    public static boolean isDefaultToGraphicalEditor() {
        return defaultToGraphicalEditor;
    }

    public static void setDefaultToGraphicalEditor(boolean enabled) {
        defaultToGraphicalEditor = enabled;
        if (configPath != null) {
            save(configPath);
        }
    }

    public static void load(Path path) {
        loaded = true;
        if (path == null || !Files.exists(path)) {
            autoCompleteEnabled = true;
            defaultToGraphicalEditor = true;
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            autoCompleteEnabled = Boolean.parseBoolean(props.getProperty(KEY_AUTO_COMPLETE, "true"));
            defaultToGraphicalEditor = Boolean.parseBoolean(props.getProperty(KEY_DEFAULT_GRAPHICAL, "true"));
        } catch (IOException ignored) {
            autoCompleteEnabled = true;
            defaultToGraphicalEditor = true;
        }
    }

    public static void save(Path path) {
        if (path == null) return;
        Properties props = new Properties();
        props.setProperty(KEY_AUTO_COMPLETE, Boolean.toString(autoCompleteEnabled));
        props.setProperty(KEY_DEFAULT_GRAPHICAL, Boolean.toString(defaultToGraphicalEditor));
        try {
            if (path.getParent() != null) Files.createDirectories(path.getParent());
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "Ultimate Factory Terminal client editor settings");
            }
        } catch (IOException ignored) {
            // Non-fatal: preference still applies for this session.
        }
    }
}
