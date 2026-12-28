package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;
import com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock;
import com.ctxsss.ultimate_factory_terminal.sfml.Sfml;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockLayoutTest {
    private static BlockLayout.Snapshot compute(String sfml) {
        var doc = Sfml.parse(sfml);
        return BlockLayout.compute(doc, s -> s.length() * 6, 9,
                block -> new String[]{block.getClass().getSimpleName(), block instanceof RawCodeBlock r ? r.text() : ""});
    }

    @Test
    void nestedBlocksHitDeepestChildAndCreateEmptyDropZones() {
        var doc = Sfml.parse("""
                EVERY 20 TICKS DO
                    IF a HAS >= 1 THEN
                    ELSE
                    END
                END
                """);
        var snap = BlockLayout.compute(doc, s -> s.length() * 6, 9,
                block -> new String[]{block.getClass().getSimpleName(), ""});

        assertEquals(2, snap.nodes().size());
        var triggerNode = snap.nodes().get(0);
        var condNode = snap.nodes().get(1);
        assertTrue(condNode.header().x() > triggerNode.header().x());
        assertTrue(condNode.header().y() > triggerNode.header().bottom());
        assertNotNull(condNode.elseBar());
        assertSame(condNode, snap.hitNode(condNode.header().x() + 5, condNode.header().y() + 5));
        assertSame(condNode, snap.hitNode(condNode.elseBar().x() + 5, condNode.elseBar().y() + 5));

        // Both empty THEN and empty ELSE must expose valid drop targets for a statement template.
        var input = new Block.Transfer(Block.Direction.INPUT, new Block.Access("src"));
        long validTargets = snap.dropTargets().stream()
                .filter(t -> doc.canInsert(t.container(), t.index(), input))
                .count();
        assertTrue(validTargets >= 3);
    }

    @Test
    void wideChildInFirstTriggerDoesNotStretchSecondTrigger() {
        var doc = Sfml.parse("""
                EVERY 20 TICKS DO
                    INPUT 1 minecraft:very_long_mod_id:very_long_item_name_for_width_check FROM source_label_one
                END
                EVERY 40 TICKS DO
                    FORGET
                END
                """);
        var snap = BlockLayout.compute(doc, s -> s.length() * 6, 9, block -> {
            if (block instanceof Block.Transfer io) {
                return new String[]{io.limits().getFirst().filter().resources().getFirst(), "FROM source_label_one"};
            }
            return new String[]{block.getClass().getSimpleName(), ""};
        });
        var trigger1 = snap.nodes().get(0);
        var trigger2 = snap.nodes().get(2);
        assertTrue(trigger1.outer().w() > trigger2.outer().w());
    }

    @Test
    void screenToWorldRoundTripsWithPanAndZoom() {
        double wx = BlockLayout.screenToWorldX(250, 100, 30, 1.5);
        double wy = BlockLayout.screenToWorldY(190, 26, 14, 1.5);
        assertEquals(80.0, wx, 1e-6);
        assertEquals(100.0, wy, 1e-6);
    }
}
