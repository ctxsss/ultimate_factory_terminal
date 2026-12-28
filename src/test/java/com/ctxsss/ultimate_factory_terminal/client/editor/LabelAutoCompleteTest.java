package com.ctxsss.ultimate_factory_terminal.client.editor;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.ctxsss.ultimate_factory_terminal.client.editor.LabelAutoComplete.*;
import static org.junit.jupiter.api.Assertions.*;

class LabelAutoCompleteTest {
    @Test
    void sortsAndFiltersEmptyBoundLabels() {
        var result = sortAndFilter(List.of(
                new BoundLabel("empty", 0),
                new BoundLabel("box2", 3),
                new BoundLabel("Box1", 5),
                new BoundLabel("", 2)
        ));
        assertEquals(List.of(new BoundLabel("Box1", 5), new BoundLabel("box2", 3)), result);
    }

    @Test
    void prefixMatchesRankBeforeSubstringMatches() {
        var labels = List.of("mailbox", "box2", "box1", "furnace");
        assertEquals(List.of("box1", "box2", "mailbox"), suggest(labels, "b", false, true));
        assertEquals(List.of("box1", "box2", "mailbox"), suggest(labels, "BO", false, true));
        assertEquals(List.of("box1", "box2"), suggest(List.of("box2", "box1", "furnace"), "bo", false, true));
        assertEquals(List.of(), suggest(labels, "box1", false, true));
        assertEquals(List.of("box1"), suggest(labels, "box1", false, false));
        assertEquals(List.of(), suggest(labels, "", false, true));
        assertEquals(List.of("box1", "box2", "furnace", "mailbox"), suggest(labels, "", true, false));
    }

    @Test
    void completesActiveCsvTokenWithoutClobberingNeighbors() {
        var text = "chest, b, output";
        // Cursor right after 'b' (index 8)
        var token = extractTokenAtCursor(text, 8);
        assertEquals("b", token.query());
        var replaced = applyCompletion(text, 8, "box1");
        assertEquals("chest, box1, output", replaced.newText());
        assertEquals("chest, box1".length(), replaced.newCursor());
    }

    @Test
    void handlesQuotedAndChineseLabelsWithSpacesOrCommas() {
        var rep = applyCompletion("src, \"原", 7, "原料, 箱");
        assertEquals("src, \"原料, 箱\"", rep.newText());
        assertEquals(rep.newText().length(), rep.newCursor());

        var appendedEmpty = appendLabel("", "box1");
        assertEquals("box1", appendedEmpty.newText());
        var appendedNext = appendLabel("box1", "原料, 箱");
        assertEquals("box1, \"原料, 箱\"", appendedNext.newText());
        var appendedAfterComma = appendLabel("box1,", "box2");
        assertEquals("box1, box2", appendedAfterComma.newText());
    }
}
