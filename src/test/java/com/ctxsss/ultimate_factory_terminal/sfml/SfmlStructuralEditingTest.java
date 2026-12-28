package com.ctxsss.ultimate_factory_terminal.sfml;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock.Reason.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.SfmlDocument.*;
import static org.junit.jupiter.api.Assertions.*;

class SfmlStructuralEditingTest {
    @Test
    void insertAndRemoveStatementsPreserveCommentsCrlfAndBom() {
        String source = "\uFEFF-- 工厂头部\r\nname \"车间\"\r\nevery 20 ticks do\r\n  -- 保留注释\r\n  input from a\r\nend\r\n";
        var doc = Sfml.parse(source);
        var trigger = (Trigger) doc.blocks().get(3);
        var body = new Container(trigger, Branch.BODY);
        var output = new Transfer(Direction.OUTPUT, new Access("b"));

        var inserted = doc.insert(body, 2, output);
        assertEquals(
                "\uFEFF-- 工厂头部\r\nname \"车间\"\r\nevery 20 ticks do\r\n  -- 保留注释\r\n  input from a\r\n  OUTPUT TO b\r\nend\r\n",
                inserted.render()
        );

        var updatedTrigger = (Trigger) inserted.blocks().get(3);
        var removed = inserted.remove(updatedTrigger.body().get(1));
        assertEquals(
                "\uFEFF-- 工厂头部\r\nname \"车间\"\r\nevery 20 ticks do\r\n  -- 保留注释\r\n  OUTPUT TO b\r\nend\r\n",
                removed.render()
        );
        // Original snapshot remains immutable.
        assertEquals(source, doc.render());
    }

    @Test
    void insertNameAfterBomAndBeforeTrigger() {
        var doc = Sfml.parse("\uFEFFevery 20 ticks do\n    forget\nend");
        var withName = doc.insert(Container.ROOT, 0, new Name("中文名"));
        assertTrue(withName.render().startsWith("\uFEFFNAME \"中文名\"\n"));
        assertTrue(withName.render().endsWith("every 20 ticks do\n    forget\nend"));
        // Cannot insert a second NAME.
        assertFalse(withName.canInsert(Container.ROOT, 0, new Name("dup")));
        assertThrows(IllegalArgumentException.class,
                () -> withName.insert(Container.ROOT, 0, new Name("dup")));
    }

    @Test
    void insertAfterCommentWithoutTrailingNewlineAddsSeparator() {
        var doc = Sfml.parse("-- no newline");
        var updated = doc.insert(Container.ROOT, 1, new Name("A"));
        assertEquals("-- no newline\nNAME \"A\"", updated.render());
    }

    @Test
    void reorderStatementsAroundCommentAndUnsupportedBlocks() {
        String source = """
                EVERY 20 TICKS DO
                    -- first note
                    INPUT FROM a
                    IF (TRUE AND FALSE) THEN
                        FORGET
                    END
                    OUTPUT TO b
                END
                """;
        var doc = Sfml.parse(source);
        var trigger = (Trigger) doc.blocks().getFirst();
        var body = new Container(trigger, Branch.BODY);
        var output = trigger.body().getLast();

        // Drag OUTPUT TO b to index 0 (above comment and unsupported IF).
        var moved = doc.move(output, body, 0);
        assertEquals("""
                EVERY 20 TICKS DO
                    OUTPUT TO b
                    -- first note
                    INPUT FROM a
                    IF (TRUE AND FALSE) THEN
                        FORGET
                    END
                END
                """, moved.render());
        assertThrows(IllegalArgumentException.class, () -> doc.move(trigger.body().getFirst(), body, 3));
        assertThrows(IllegalArgumentException.class, () -> doc.move(trigger.body().get(2), body, 0));
    }

    @Test
    void movingConditionalBetweenTriggersPreservesNestedRawVerbatim() {
        String source = """
                EVERY 20 TICKS DO
                    if a has >= 1 then -- keep
                        input   1 -- inline
                        stone from x
                        output to y
                    else
                        forget
                    end
                END
                EVERY REDSTONE PULSE DO
                    -- target note
                END
                """;
        var doc = Sfml.parse(source);
        var t1 = (Trigger) doc.blocks().get(0);
        var t2 = (Trigger) doc.blocks().get(1);
        var cond = (Conditional) t1.body().getFirst();
        var rawBefore = cond.thenBranch().get(1);
        assertInstanceOf(RawCodeBlock.class, rawBefore);

        var moved = doc.move(cond, new Container(t2, Branch.BODY), 1);
        assertTrue(moved.isSyntaxValid());
        String result = moved.render();
        assertTrue(result.contains("input   1 -- inline\n        stone from x"));
        assertTrue(result.contains("-- keep"));
        assertTrue(result.contains("-- target note"));

        var newT1 = (Trigger) moved.blocks().get(0);
        var newT2 = (Trigger) moved.blocks().get(1);
        assertTrue(newT1.body().isEmpty());
        assertEquals(2, newT2.body().size());
        assertInstanceOf(Conditional.class, newT2.body().get(1));
        assertEquals(rawBefore, ((Conditional) newT2.body().get(1)).thenBranch().get(1));
    }

    @Test
    void addAndRemoveElseRespectRawCodeProtection() {
        String source = """
                EVERY 20 TICKS DO
                    if a has > 0 then
                        output to b
                    end
                END
                """;
        var doc = Sfml.parse(source);
        var cond = (Conditional) ((Trigger) doc.blocks().getFirst()).body().getFirst();
        var withElse = doc.addElse(cond);
        var condWithElse = (Conditional) ((Trigger) withElse.blocks().getFirst()).body().getFirst();
        assertTrue(condWithElse.elseBranch().isPresent());
        assertTrue(withElse.canRemoveElse(condWithElse));

        var inserted = withElse.insert(new Container(condWithElse, Branch.ELSE), 0, new Forget(List.of()));
        var condWithForget = (Conditional) ((Trigger) inserted.blocks().getFirst()).body().getFirst();
        var removedElse = inserted.removeElse(condWithForget);
        assertTrue(((Conditional) ((Trigger) removedElse.blocks().getFirst()).body().getFirst()).elseBranch().isEmpty());

        // Conditional with comment inside ELSE cannot have ELSE or itself removed.
        var lockedDoc = Sfml.parse("EVERY 20 TICKS DO\n    IF a HAS > 0 THEN\n        FORGET\n    ELSE\n        -- locked\n    END\nEND");
        var lockedCond = (Conditional) ((Trigger) lockedDoc.blocks().getFirst()).body().getFirst();
        assertFalse(lockedDoc.canRemoveElse(lockedCond));
        assertFalse(lockedDoc.canRemove(lockedCond));
        assertThrows(IllegalArgumentException.class, () -> lockedDoc.removeElse(lockedCond));
        assertThrows(IllegalArgumentException.class, () -> lockedDoc.remove(lockedCond));
    }

    @Test
    void rejectsCyclesInvalidPlacementsAndSyntaxErrorDrafts() {
        var doc = Sfml.parse("""
                NAME "p"
                EVERY 20 TICKS DO
                    IF a HAS >= 1 THEN
                        OUTPUT TO b
                    END
                END
                """);
        var name = doc.blocks().get(0);
        var trigger = (Trigger) doc.blocks().get(1);
        var cond = (Conditional) trigger.body().getFirst();
        var stmt = cond.thenBranch().getFirst();

        // Cycle: cannot move conditional into its own THEN branch.
        assertFalse(doc.canMove(cond, new Container(cond, Branch.THEN), 0));
        assertThrows(IllegalArgumentException.class,
                () -> doc.move(cond, new Container(cond, Branch.THEN), 0));

        // Cannot move Trigger before NAME or NAME into trigger body or statement to ROOT.
        assertFalse(doc.canMove(trigger, Container.ROOT, 0));
        assertFalse(doc.canMove(name, new Container(trigger, Branch.BODY), 0));
        assertFalse(doc.canMove(stmt, Container.ROOT, 0));
        assertFalse(doc.canInsert(Container.ROOT, 1, new Forget(List.of())));

        // Invalid document stays strictly read-only.
        var invalid = Sfml.parse("EVERY 20 TICKS DO IF THEN END");
        assertFalse(invalid.isSyntaxValid());
        assertThrows(IllegalArgumentException.class,
                () -> invalid.insert(Container.ROOT, 0, new Name("oops")));
        assertEquals("EVERY 20 TICKS DO IF THEN END", invalid.render());
    }

    @Test
    void reorderTopLevelTriggersPreservesVerbatimFormatting() {
        String source = "name \"t\"\nevery 10 ticks do\n  input from a\nend\nevery redstone pulse do\n  forget\nend";
        var doc = Sfml.parse(source);
        var pulse = doc.blocks().get(2);
        var moved = doc.move(pulse, Container.ROOT, 1);
        assertEquals(
                "name \"t\"\nevery redstone pulse do\n  forget\nend\nevery 10 ticks do\n  input from a\nend",
                moved.render()
        );
    }

    @Test
    void inlineRemovalNeverGluesTokensTogether() {
        var doc = Sfml.parse("EVERY 20 TICKS DO INPUT FROM a OUTPUT TO b END");
        var trigger = (Trigger) doc.blocks().getFirst();
        var removed = doc.remove(trigger.body().getFirst());
        assertTrue(removed.isSyntaxValid());
        assertEquals("OUTPUT TO b", ((Trigger) removed.blocks().getFirst()).body().getFirst().toString().contains("OUTPUT")
                ? "OUTPUT TO b" : "");
        assertEquals(1, ((Trigger) removed.blocks().getFirst()).body().size());
    }

    @Test
    void insertAndEditCommentPreservesSurroundingCode() {
        var doc = Sfml.parse("EVERY 20 TICKS DO\n    INPUT FROM a\nEND\n");
        var trigger = (Trigger) doc.blocks().getFirst();
        var withComment = doc.insertComment(new Container(trigger, Branch.BODY), 0, "中文注释\n第二行");
        assertTrue(withComment.isSyntaxValid());
        assertTrue(withComment.render().contains("-- 中文注释\n    -- 第二行\n    INPUT FROM a"));

        var comment = (RawCodeBlock) ((Trigger) withComment.blocks().getFirst()).body().getFirst();
        assertEquals(COMMENT, comment.reason());
        var edited = withComment.replaceComment(comment, "已修改");
        assertTrue(edited.isSyntaxValid());
        assertTrue(edited.render().contains("-- 已修改"));
        assertTrue(edited.render().contains("INPUT FROM a"));

        var unsupported = Sfml.parse("EVERY 20 TICKS DO IF (TRUE AND FALSE) THEN FORGET END END");
        var raw = (RawCodeBlock) ((Trigger) unsupported.blocks().getFirst()).body().getFirst();
        assertThrows(IllegalArgumentException.class, () -> unsupported.replaceComment(raw, "nope"));
        assertThrows(IllegalArgumentException.class, () -> unsupported.removeComment(raw));

        var removed = edited.removeComment((RawCodeBlock) ((Trigger) edited.blocks().getFirst()).body().getFirst());
        assertTrue(removed.isSyntaxValid());
        assertFalse(removed.render().contains("-- 已修改"));
        assertTrue(removed.render().contains("INPUT FROM a"));
    }

    @Test
    void overclockTriggerExpandsToStaggeredVanillaSfmAndCollapsesBack() {
        String source = "NAME \"oc\"\nEVERY 20 TICKS DO\n    -- keep\n    INPUT FROM a\n    OUTPUT TO b\nEND\n";
        var doc = Sfml.parse(source);
        var trigger = (Trigger) doc.blocks().get(1);

        // 1-tick overclock -> 20 triggers with offsets 0..19
        var overclocked = doc.overclockTrigger(trigger, 1, 32367);
        assertTrue(overclocked.isSyntaxValid());
        assertEquals(21, overclocked.blocks().size()); // NAME + 20 triggers
        var lastTrigger = (Trigger) overclocked.blocks().getLast();
        assertEquals(new Timer(20, Unit.TICKS, 19), lastTrigger.event());
        assertEquals(20, overclocked.countStaggeredGroup(lastTrigger));
        assertTrue(overclocked.render().contains("EVERY 20 + 19 TICKS DO"));
        assertTrue(overclocked.render().contains("-- keep"));

        // Over-length guard refuses expansion
        assertThrows(IllegalArgumentException.class, () -> doc.overclockTrigger(trigger, 1, 100));

        // Invalid step rejected
        assertThrows(IllegalArgumentException.class, () -> doc.overclockTrigger(trigger, 3, 32367));

        // Collapse back into single 20-tick trigger
        var collapsed = overclocked.collapseOverclockGroup(lastTrigger);
        assertTrue(collapsed.isSyntaxValid());
        assertEquals(2, collapsed.blocks().size());
        assertEquals(new Timer(20, Unit.TICKS, 0), ((Trigger) collapsed.blocks().get(1)).event());
        assertEquals(source, collapsed.render());

        // GLOBAL offset remains UNSUPPORTED
        var global = Sfml.parse("EVERY 20 GLOBAL + 1 TICKS DO FORGET END");
        assertInstanceOf(RawCodeBlock.class, global.blocks().getFirst());
    }

    @Test
    void duplicateBlockPreservesNestedVerbatimAndGuardsLength() {
        String source = "NAME \"dup\"\nEVERY 1 TICKS DO\n    -- keep\n    INPUT FROM a\n    OUTPUT TO b\nEND\n";
        var doc = Sfml.parse(source);
        var name = doc.blocks().get(0);
        var trigger = (Trigger) doc.blocks().get(1);

        var duped = doc.duplicate(trigger, 3, 32367);
        assertTrue(duped.isSyntaxValid());
        assertEquals(5, duped.blocks().size()); // NAME + 4 identical triggers
        assertEquals(4, duped.blocks().stream().filter(Trigger.class::isInstance).count());
        assertEquals(4, duped.render().split("-- keep", -1).length - 1);

        assertThrows(IllegalArgumentException.class, () -> doc.duplicate(name, 1, 32367));
        assertThrows(IllegalArgumentException.class, () -> doc.duplicate(trigger, 0, 32367));
        assertThrows(IllegalArgumentException.class, () -> doc.duplicate(trigger, 10, 100));
    }
}
