package com.ctxsss.ultimate_factory_terminal.client.editor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SfmlFileIOTest {
    @Test
    void exportAndImportSfmPreservesChineseAndVerbatimText(@TempDir Path dir) throws IOException {
        String sfml = "NAME \"车间\"\nEVERY 20 TICKS DO\n    INPUT FROM a\n    OUTPUT TO b\nEND\n";
        Path exported = SfmlFileIO.exportSfml(dir, "车间/程序:A", sfml);
        assertEquals("车间_程序_A.sfm", exported.getFileName().toString());
        var imported = SfmlFileIO.readForImport(exported);
        assertFalse(imported.convertedFromTxt());
        assertEquals(sfml, imported.content());
    }

    @Test
    void importTxtTranslatesLineEndingsAndListsSupportedExtensions(@TempDir Path dir) throws IOException {
        Path txt = dir.resolve("notes.txt");
        Files.writeString(txt, "NAME \"t\"\r\nEVERY 20 TICKS DO\r\n  FORGET\r\nEND\r\n", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("ignore.md"), "nope", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("a.sfm"), "NAME \"a\"", StandardCharsets.UTF_8);

        var imported = SfmlFileIO.readForImport(txt);
        assertTrue(imported.convertedFromTxt());
        assertEquals("NAME \"t\"\nEVERY 20 TICKS DO\n  FORGET\nEND\n", imported.content());

        List<Path> files = SfmlFileIO.listImportableFiles(dir);
        assertEquals(List.of("a.sfm", "notes.txt"), files.stream().map(p -> p.getFileName().toString()).toList());
        assertThrows(IllegalArgumentException.class, () -> SfmlFileIO.readForImport(dir.resolve("ignore.md")));
    }

    @Test
    void sanitizesFilenamesToSfmExtension() {
        assertEquals("program.sfm", SfmlFileIO.sanitizeSfmFileName("  "));
        assertEquals("factory.sfm", SfmlFileIO.sanitizeSfmFileName("factory.txt"));
        assertEquals("factory.sfm", SfmlFileIO.sanitizeSfmFileName("factory.sfml"));
        assertEquals("a_b_c.sfm", SfmlFileIO.sanitizeSfmFileName("a\\b*c.sfm"));
    }
}
