package com.ctxsss.ultimate_factory_terminal.sfml;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock.Reason.*;
import static org.junit.jupiter.api.Assertions.*;

class SfmlRoundTripTest {
    private static String resource(String path) throws IOException {
        try (var stream = SfmlRoundTripTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static SfmlDocument valid(String source) {
        var doc = Sfml.parse(source);
        assertTrue(doc.isSyntaxValid(), () -> doc.diagnostics().toString());
        assertEquals(source, doc.render());
        assertArrayEquals(source.getBytes(StandardCharsets.UTF_8), doc.render().getBytes(StandardCharsets.UTF_8));
        // Rebuild from the detached IR as well. A source-only pass-through cannot satisfy this.
        assertEquals(doc.blocks(), Sfml.parse(Sfml.generate(doc.blocks())).blocks());
        return doc;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "a_simple_program", "ae2_inscribers", "changelog", "empty_slots", "filtering", "forget",
            "furnace_manager", "if_statements", "known_issues", "limits", "redstone_item_move",
            "redstone_signals", "round_robin", "slots_and_sides", "tag_matching",
            "thank_you", "timer_triggers"
    })
    void officialTemplatesFromThePinnedSfmJar(String name) throws IOException {
        var doc = valid(resource("/assets/sfm/template_programs/" + name + ".sfml"));
        assertTrue(doc.blocks().stream().anyMatch(Name.class::isInstance));
        if (!List.of("known_issues", "thank_you").contains(name))
            assertTrue(doc.blocks().stream().anyMatch(Trigger.class::isInstance));
    }

    @Test
    void theResourceTypesTemplateRequiresGameRegistryInterpolation() throws IOException {
        var template = resource("/assets/sfm/template_programs/resource_types.sfml");
        // SFMExampleProgram resolves this placeholder at runtime. An imported file is literal.
        String placeholder = "$REPLACE_RESOURCE_TYPES_HERE$";
        assertTrue(template.contains(placeholder));
        var unexpanded = Sfml.parse(template);
        assertFalse(unexpanded.isSyntaxValid());
        assertEquals(template.indexOf(placeholder), unexpanded.diagnostics().get(0).offset());
        assertEquals(List.of(new RawCodeBlock(template, INVALID_SOURCE)), unexpanded.blocks());
        assertEquals(template, unexpanded.render());
        var expanded = valid(template.replace(placeholder, "INPUT fluid:: FROM a\n    INPUT fe:: FROM a"));
        assertInstanceOf(Trigger.class, expanded.blocks().get(expanded.blocks().size() - 1));
    }

    @Test
    void commonFactoryStatementsProduceEditableValues() throws IOException {
        var program = valid(resource("/sfml/factory.sfm")).blocks();
        assertEquals(new Name("工厂 A"), program.get(0));
        var timer = assertInstanceOf(Trigger.class, program.get(1));
        assertEquals(new Timer(20, Unit.TICKS), timer.event());
        var input = assertInstanceOf(Transfer.class, timer.body().get(0));
        assertEquals(Direction.INPUT, input.direction());
        assertTrue(input.each());
        assertEquals(List.of("coal", "stone"), input.except());
        assertEquals(new Access(List.of("原料 箱", "backup"), Rotation.NONE, List.of(Side.TOP, Side.WEST),
                List.of(new Slots(0, 0), new Slots(2, 5))), input.access());
        var limit = input.limits().get(0);
        assertEquals(Optional.of(new Quantity(8, true)), limit.quantity());
        assertEquals(Optional.of(new Quantity(1, false)), limit.retain());
        assertEquals(List.of("minecraft:iron_ingot", "gold_ingot"), limit.filter().resources());
        assertEquals(Optional.of(new Tag("c:ingots/metal", false)), limit.filter().tag());

        var branch = assertInstanceOf(Conditional.class, timer.body().get(1));
        assertEquals(Comparison.GE, branch.condition().comparison());
        assertEquals(32, branch.condition().amount());
        assertEquals(List.of("minecraft:iron_ingot"), branch.condition().filter().resources());
        var output = assertInstanceOf(Transfer.class, branch.thenBranch().get(0));
        assertEquals(Rotation.BLOCK, output.access().rotation());
        assertEquals(Rotation.LABEL, ((Transfer) branch.elseBranch().orElseThrow().get(0)).access().rotation());
        assertEquals(new Forget(List.of("buffer", "原料 箱")), timer.body().get(timer.body().size() - 1));

        var pulse = assertInstanceOf(Trigger.class, program.get(2));
        assertEquals(Pulse.REDSTONE, pulse.event());
        for (int i : List.of(0, 1, 3, 4)) {
            var io = assertInstanceOf(Transfer.class, pulse.body().get(i));
            assertEquals(List.of(i < 2 ? "fluid::water" : "fe::"), io.limits().get(0).filter().resources());
        }
        assertEquals(List.of(Side.EACH), ((Transfer) pulse.body().get(1)).access().sides());
        assertEquals(new Forget(List.of()), pulse.body().get(2));
    }

    @Test
    void nestedOpaqueRegionsKeepExactTextAndPosition() throws IOException {
        String source = resource("/sfml/handwritten.sfml").replace("\r\n", "\n");
        var doc = valid(source);
        assertEquals(new RawCodeBlock("-- leading comment with END and \"quotes\"", COMMENT), doc.blocks().get(0));
        assertEquals(new Name("🛠️ 车间 -- A"), doc.blocks().get(1));
        var body = ((Trigger) doc.blocks().get(2)).body();
        assertEquals(new RawCodeBlock("-- header", COMMENT), body.get(0));
        assertEquals(new RawCodeBlock("-- inline", COMMENT), body.get(2));
        var branch = assertInstanceOf(Conditional.class, body.get(3));
        assertEquals(new RawCodeBlock("-- 留在这个分支", COMMENT), branch.thenBranch().get(0));
        String opaque = source.substring(source.indexOf("if ("), source.indexOf("\n        OUTPUT 1"));
        assertEquals(new RawCodeBlock(opaque, UNSUPPORTED), branch.thenBranch().get(1));
        assertInstanceOf(Transfer.class, branch.thenBranch().get(2));
        assertEquals(List.of(new RawCodeBlock("INPUT   1 -- 不能丢失这个注释\n            iron_ingot FROM storage",
                UNSUPPORTED)), branch.elseBranch().orElseThrow());
        assertEquals(new RawCodeBlock("OUTPUT  WITH (TAG c:ingots OR #c:gems) TO target", UNSUPPORTED), body.get(4));
        assertInstanceOf(Forget.class, body.get(body.size() - 1));
        assertEquals(new RawCodeBlock("-- trailing", COMMENT), doc.blocks().get(3));
        assertEquals(new RawCodeBlock("EVERY 20g + 1 TICKS DO FORGET END", UNSUPPORTED), doc.blocks().get(doc.blocks().size() - 1));

        var output = (Transfer) branch.thenBranch().get(branch.thenBranch().size() - 1);
        var nextLimit = new Limit(Optional.of(new Quantity(64, false)), Optional.empty(), Filter.ANY);
        var next = new Transfer(Direction.OUTPUT, List.of(nextLimit), List.of(), false, false, output.access());
        var edited = doc.replace(output, next);
        assertEquals(source.replace("OUTPUT 1 to bin", "OUTPUT 64 TO bin"), edited.render());
        assertEquals(source, doc.render());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "\t \n\r\n", "-- no newline", "\uFEFF", "\uFEFF-- 🎛\r\nNAME \"中文\"  \r\n\r\n",
            "NAME \"a\\\"b -- c\" -- note\nEVERY tick DO END",
            "every 3 seconds do if a has = 0 then else end end",
            "every 20 ticks do if a has ge 1 then -- yes\nelse -- no\nend end",
            "every 20 ticks do FROM EACH x INPUT 10 stone TO y OUTPUT FORGET END",
            "EVERY 20 TICKS DO INPUT 9999999999999999999999 stone FROM source FORGET END",
            "NAME -- inline\n \"A\" EVERY -- hidden\n20 TICKS DO OUTPUT TO c END",
            "EVERY 2 SECONDS DO IF a -- comment\n HAS >= 1 THEN FORGET END OUTPUT TO b END",
            "every 20 ticks do if a has lt 4 then if b has le 2 then forget end else forget end end",
            "every 20 ticks do output 1, 3 retain 2 each coal without #c:gems to empty slots in each a end"
    })
    void supportedOrOpaqueButAlwaysLossless(String source) {
        valid(source);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "EVERY 1 TICKS DO INPUT FROM a",
            "EVERY 20 TICKS DO IF THEN OUTPUT TO x END END",
            "NAME \"unterminated",
            "EVERY 20 TICKS DO FUTURE_COMMAND x -- unknown extension\nEND",
            "EVERY 20 TICKS DO INPUT @ FROM a END",
            "\uFEFF-- 注释\r\nNAME \"名字\"\r\n? bad -- unfinished"
    })
    void malformedInputNeverSerializesTheRecoveredTree(String source) {
        var doc = Sfml.parse(source);
        assertFalse(doc.isSyntaxValid());
        assertFalse(doc.diagnostics().isEmpty());
        assertEquals(List.of(new RawCodeBlock(source, INVALID_SOURCE)), doc.blocks());
        assertEquals(source, doc.render());
        assertThrows(IllegalArgumentException.class, () -> doc.replace(doc.blocks().get(0), new Name("oops")));
    }

    @Test
    void everyPartialDraftCanBeReopenedWithoutDataLoss() throws IOException {
        String script = resource("/sfml/handwritten.sfml");
        // Stop at each code point, including inside a comment, a string and nested IFs.
        for (int end = 0; end < script.length(); end += Character.charCount(script.codePointAt(end))) {
            String draft = script.substring(0, end);
            var doc = Sfml.parse(draft);
            assertEquals(draft, doc.render());
            if (!doc.isSyntaxValid())
                assertEquals(List.of(new RawCodeBlock(draft, INVALID_SOURCE)), doc.blocks());
        }
    }

    @Test
    void lexerDiagnosticTracksCodePointsAndUtf16Independently() {
        String source = "\uFEFF-- 🛠️\r\nNAME \"🔌\" @";
        var error = Sfml.parse(source).diagnostics().get(0);
        assertEquals(2, error.line());
        assertEquals(9, error.column());
        assertEquals(source.indexOf('@'), error.offset());
    }
}
