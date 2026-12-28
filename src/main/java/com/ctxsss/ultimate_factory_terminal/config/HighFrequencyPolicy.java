package com.ctxsss.ultimate_factory_terminal.config;

/** Pure Java calculation helper for server-controlled high-frequency timer intervals. */
public final class HighFrequencyPolicy {
    private HighFrequencyPolicy() {}

    public static int computeEffectiveMinInterval(int sfmMinInterval, boolean highFreqEnabled, int configuredMinTick) {
        if (!highFreqEnabled) {
            return sfmMinInterval;
        }
        int clamped = Math.max(1, Math.min(20, configuredMinTick));
        return Math.min(sfmMinInterval, clamped);
    }
}
