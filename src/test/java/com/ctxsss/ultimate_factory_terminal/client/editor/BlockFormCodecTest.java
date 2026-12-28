package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BlockFormCodecTest {
    @Test
    void labelsSupportChineseSpacesAndEscapedQuotes() {
        List<String> parsed = BlockFormCodec.parseLabels("原料 箱, \"a, b\", \"say \\\"hi\\\"\"", false);
        assertEquals(List.of("原料 箱", "a, b", "say \"hi\""), parsed);
        assertEquals("原料 箱, \"a, b\", \"say \\\"hi\\\"\"", BlockFormCodec.formatLabels(parsed));
        assertThrows(IllegalArgumentException.class, () -> BlockFormCodec.parseLabels("  ", false));
        assertEquals(List.of(), BlockFormCodec.parseLabels("  ", true));
        assertThrows(IllegalArgumentException.class, () -> BlockFormCodec.parseLabels("\"unterminated", false));
    }

    @Test
    void resourcesSupportItemsFluidsEnergyWildcardsAndQuotes() {
        List<String> parsed = BlockFormCodec.parseResources(
                "minecraft:iron_ingot OR fluid::water, fe::, \"mod:a or b\", *:ore*"
        );
        assertEquals(List.of("minecraft:iron_ingot", "fluid::water", "fe::", "\"mod:a or b\"", "*:ore*"), parsed);
        assertEquals(List.of(), BlockFormCodec.parseResources("   "));
        assertThrows(IllegalArgumentException.class, () -> BlockFormCodec.parseResources("\"bad"));
    }

    @Test
    void slotsParseSingleAndRangesAndRejectInvalidValues() {
        List<Block.Slots> slots = BlockFormCodec.parseSlots("0, 2-5, 10");
        assertEquals(List.of(new Block.Slots(0, 0), new Block.Slots(2, 5), new Block.Slots(10, 10)), slots);
        assertEquals("0, 2-5, 10", BlockFormCodec.formatSlots(slots));
        assertEquals(List.of(), BlockFormCodec.parseSlots(""));
        assertThrows(IllegalArgumentException.class, () -> BlockFormCodec.parseSlots("-1"));
        assertThrows(IllegalArgumentException.class, () -> BlockFormCodec.parseSlots("1-2-3"));
    }

    @Test
    void filterNormalizesLeadingHashAndWithWithoutFlag() {
        Block.Filter with = BlockFormCodec.parseFilter("minecraft:stone", "#c:ingots/metal", false);
        assertEquals(Optional.of(new Block.Tag("c:ingots/metal", false)), with.tag());
        Block.Filter without = BlockFormCodec.parseFilter("", "c:gems", true);
        assertEquals(Optional.of(new Block.Tag("c:gems", true)), without.tag());
        assertThrows(IllegalArgumentException.class, () -> BlockFormCodec.parseFilter("", "#", false));
    }

    @Test
    void saveGuardEnforcesMaxLengthWithoutTruncation() {
        String ok = "a".repeat(32367);
        String over = "a".repeat(32368);
        assertTrue(EditorSaveGuard.check(ok, 32367).allowed());
        var rejected = EditorSaveGuard.check(over, 32367);
        assertFalse(rejected.allowed());
        assertEquals(32368, rejected.length());
        assertEquals(1, rejected.overflow());
    }
}
