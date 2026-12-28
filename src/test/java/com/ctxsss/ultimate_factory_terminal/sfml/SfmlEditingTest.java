package com.ctxsss.ultimate_factory_terminal.sfml;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;

import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock.Reason.*;
import static org.junit.jupiter.api.Assertions.*;

class SfmlEditingTest {
    @Test
    void buildsAProgramFromNewValuesAndReparsesIt() {
        var log = new Filter(List.of("minecraft:oak_log"), Optional.empty());
        var io = new Transfer(Direction.INPUT,
                List.of(new Limit(Optional.of(new Quantity(5, false)), Optional.empty(), log)),
                List.of(), true, false, new Access("库房"));
        var condition = new Has(new Access("bin"), Comparison.LT, 64, log, List.of());
        var branch = new Conditional(condition, List.of(io, new Transfer(Direction.OUTPUT, new Access("bin"))),
                Optional.of(List.of(new Forget(List.of()))));
        List<Block> blocks = List.of(new Name("A \"B\""), new Trigger(new Timer(2, Unit.SECONDS),
                List.of(new RawCodeBlock("-- new program", COMMENT), branch)));
        assertEquals("""
                NAME "A \\"B\\""
                EVERY 2 SECONDS DO
                    -- new program
                    IF bin HAS < 64 minecraft:oak_log THEN
                        INPUT 5 minecraft:oak_log FROM EACH "库房"
                        OUTPUT TO bin
                    ELSE
                        FORGET
                    END
                END
                """, Sfml.generate(blocks));
    }

    @Test
    void changingAHeaderPreservesNestedRawAndEverySeparator() {
        String source = "\uFEFF-- 🎛\r\nevery   2 seconds do -- 运行\n"
                + "\tIF chest has ge 3 stone then\r\n"
                + "\t\tIF not false THEN -- untouched\n\t\t\tFORGET end\t\r\n"
                + "\tELSE -- empty\r\n\tend \r\nEnD -- last";
        var doc = Sfml.parse(source);
        var timer = (Trigger) doc.blocks().get(2);
        var pulse = doc.replace(timer, new Trigger(Pulse.REDSTONE, timer.body()));
        String after = source.replace("every   2 seconds do", "EVERY REDSTONE PULSE DO");
        assertEquals(after, pulse.render());

        var branch = (Conditional) ((Trigger) pulse.blocks().get(2)).body().get(1);
        var previous = branch.condition();
        var next = new Has(previous.access(), previous.comparison(), 11, previous.filter(), previous.except());
        var edited = pulse.replace(branch, new Conditional(next, branch.thenBranch(), branch.elseBranch()));
        assertEquals(after.replace("IF chest has ge 3 stone then", "IF chest HAS >= 11 stone THEN"), edited.render());
        assertEquals(source, doc.render());
        assertEquals(after, pulse.render());
        assertThrows(IllegalArgumentException.class, () -> pulse.replace(timer, timer));
        assertThrows(IllegalArgumentException.class, () -> pulse.replace(branch,
                new Conditional(next, List.of(), Optional.empty())));
    }

    @Test
    void editOnlyOneOfTwoEqualStatementsAfterSupplementaryCharacters() {
        String prefix = "NAME \"🔧\" -- 🏭\r\nevery 20 ticks do\n\toutput to x  -- ①\n  ";
        String suffix = "\t-- ②\r\nend\r\n\r\n";
        String source = prefix + "output to x" + suffix;
        var doc = Sfml.parse(source);
        var body = ((Trigger) doc.blocks().getLast()).body();
        assertEquals(body.getFirst(), body.get(2));
        assertEquals(prefix.length(), doc.span(body.get(2)).start());
        assertEquals(prefix.length() + "output to x".length(), doc.span(body.get(2)).end());
        var output = new Transfer(Direction.OUTPUT, new Access("箱子 \"B\""));
        assertEquals(prefix + "OUTPUT TO \"箱子 \\\"B\\\"\"" + suffix, doc.replace(body.get(2), output).render());
        assertSame(doc, doc.replace(body.get(2), body.getFirst()));
    }

    @Test
    void editedLabelDoesNotMergeWithTheNextKeyword() {
        var doc = Sfml.parse("EVERY 20 TICKS DO OUTPUT TO \"x\"END");
        var output = ((Trigger) doc.blocks().getFirst()).body().getFirst();
        var renamed = doc.replace(output, new Transfer(Direction.OUTPUT, new Access("outbox")));
        assertEquals("EVERY 20 TICKS DO OUTPUT TO outbox END", renamed.render());
    }

    @Test
    void aResourceFieldCannotInjectStatementsOrOverwriteTheDraft() {
        var doc = Sfml.parse("EVERY 20 TICKS DO INPUT FROM source OUTPUT TO target END");
        var block = ((Trigger) doc.blocks().getFirst()).body().getFirst();
        var bad = new Limit(Optional.empty(), Optional.empty(),
                new Filter(List.of("stone FROM a FORGET INPUT iron_ingot"), Optional.empty()));
        var injected = new Transfer(Direction.INPUT, List.of(bad), List.of(), false, false, new Access("source"));
        assertThrows(IllegalArgumentException.class, () -> doc.replace(block, injected));
        assertThrows(IllegalArgumentException.class, () ->
                Sfml.generate(List.of(new Trigger(Pulse.REDSTONE, List.of(injected)))));
        assertEquals("EVERY 20 TICKS DO INPUT FROM source OUTPUT TO target END", doc.render());
    }

    @Test
    void unknownAndEmbeddedCommentsAreReadOnlyFromTheGraphicalSide() {
        var doc = Sfml.parse("every 20 ticks do input -- raw\n1 from a forget end");
        var body = ((Trigger) doc.blocks().getFirst()).body();
        assertEquals(new RawCodeBlock("input -- raw\n1 from a", UNSUPPORTED), body.getFirst());
        assertThrows(IllegalArgumentException.class, () -> doc.replace(body.getFirst(), new Forget(List.of())));
        assertEquals("every 20 ticks do input -- raw\n1 from a FORGET x end",
                doc.replace(body.getLast(), new Forget(List.of("x"))).render());
    }

    @Test
    void deterministicSpacingAndCommentStressTest() {
        Random random = new Random(21434);
        List<String> gaps = List.of(" ", "\t", "   ", "\r\n", " -- 🏗 END\n", "\n-- IF\r\n  ");
        for (int i = 0; i < 200; i++) {
            var source = new StringBuilder();
            for (String token : List.of("every", "20", "ticks", "do", "input", "from", "a",
                    "if", "a", "has", ">=", "1", "then", "output", "to", "b", "else", "forget", "end", "end"))
                source.append(token).append(gaps.get(random.nextInt(gaps.size())));
            var doc = Sfml.parse(source.toString());
            assertTrue(doc.isSyntaxValid(), () -> doc.diagnostics().toString());
            assertEquals(source.toString(), doc.render());
            assertEquals(doc.blocks(), Sfml.parse(Sfml.generate(doc.blocks())).blocks());
        }
    }
}
