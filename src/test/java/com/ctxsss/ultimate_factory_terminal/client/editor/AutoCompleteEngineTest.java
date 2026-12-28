package com.ctxsss.ultimate_factory_terminal.client.editor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.ctxsss.ultimate_factory_terminal.client.editor.AutoCompleteEngine.*;
import static org.junit.jupiter.api.Assertions.*;

class AutoCompleteEngineTest {
    @Test
    void resourceCompletionMatchesFirstLetterPathPrefixAndPrioritizesMinecraft() {
        var catalog = List.of(
                "fe::", "fluid::water", "modx:iron_plate",
                "minecraft:diamond", "minecraft:iron_ingot", "minecraft:ice"
        );
        var matches = suggestResources(catalog, "i", false, true, 60);
        // Path prefix matches starting with minecraft: come before modx: and substring matches (diamond).
        assertEquals(List.of("minecraft:ice", "minecraft:iron_ingot", "modx:iron_plate",
                "minecraft:diamond", "fluid::water"), matches);
        assertEquals(List.of("fe::"), suggestResources(catalog, "fe", false, true, 60));
        assertEquals(List.of("fluid::water"), suggestResources(catalog, "fluid::w", false, true, 60));
    }

    @Test
    void resourceTokenExtractionSplitsOrAndCommaOutsideQuotes() {
        String text = "minecraft:stone OR i, \"mod:a or b\"";
        // Cursor right after 'i' (index 20)
        var token = extractResourceTokenAtCursor(text, 20);
        assertEquals("i", token.query());
        var replaced = applyResourceCompletion(text, 20, "minecraft:iron_ingot");
        assertEquals("minecraft:stone OR minecraft:iron_ingot, \"mod:a or b\"", replaced.newText());
        assertEquals("minecraft:stone OR minecraft:iron_ingot".length(), replaced.newCursor());
    }

    @Test
    void tagCompletionStripsLeadingHashAndHonorsMaxResults() {
        var tags = List.of("c:ingots/iron", "c:ingots/gold", "minecraft:iron_ores", "minecraft:logs");
        assertEquals(List.of("minecraft:iron_ores", "c:ingots/gold", "c:ingots/iron", "minecraft:logs"),
                suggestTags(tags, "#i", false, true, 60));
        assertEquals(List.of("c:ingots/gold", "c:ingots/iron"),
                suggestTags(tags, "c:in", false, true, 60));
        assertEquals(2, suggestTags(tags, "i", false, true, 2).size());
        assertEquals(List.of(), suggestTags(tags, "minecraft:logs", false, true, 60));
    }

    @Test
    void editorSettingsDefaultsOnAndPersistsToDisk(@TempDir Path tempDir) {
        Path file = tempDir.resolve("client.properties");
        EditorSettings.load(file);
        assertTrue(EditorSettings.isAutoCompleteEnabled());
        assertTrue(EditorSettings.isDefaultToGraphicalEditor());

        EditorSettings.setAutoCompleteEnabled(false);
        EditorSettings.setDefaultToGraphicalEditor(false);
        EditorSettings.save(file);
        EditorSettings.load(file);
        assertFalse(EditorSettings.isAutoCompleteEnabled());
        assertFalse(EditorSettings.isDefaultToGraphicalEditor());

        // Restore default ON states.
        EditorSettings.setAutoCompleteEnabled(true);
        EditorSettings.setDefaultToGraphicalEditor(true);
    }
}
