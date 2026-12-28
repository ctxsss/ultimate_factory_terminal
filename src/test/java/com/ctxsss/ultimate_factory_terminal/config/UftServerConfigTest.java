package com.ctxsss.ultimate_factory_terminal.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UftServerConfigTest {
    @Test
    void effectiveMinIntervalHonorsAdminToggleAndFloor() {
        assertEquals(20, HighFrequencyPolicy.computeEffectiveMinInterval(20, false, 1));
        assertEquals(20, HighFrequencyPolicy.computeEffectiveMinInterval(20, false, 5));
        assertEquals(1, HighFrequencyPolicy.computeEffectiveMinInterval(20, true, 1));
        assertEquals(5, HighFrequencyPolicy.computeEffectiveMinInterval(20, true, 5));
        assertEquals(10, HighFrequencyPolicy.computeEffectiveMinInterval(20, true, 10));
        assertEquals(1, HighFrequencyPolicy.computeEffectiveMinInterval(20, true, 0));
        assertEquals(2, HighFrequencyPolicy.computeEffectiveMinInterval(2, true, 5));
    }
}
