package com.ctxsss.ultimate_factory_terminal.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Administrator-controlled server config (synced to clients by NeoForge).
 * Not exposed in the graphical editor's client settings menu.
 */
public final class UftServerConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLE_HIGH_FREQUENCY_MODE;
    public static final ModConfigSpec.IntValue MIN_TICK_INTERVAL;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("high_frequency");

        ENABLE_HIGH_FREQUENCY_MODE = builder
                .comment(
                        "Enable high-frequency timer triggers below SFM's default 20-tick minimum.",
                        "When disabled, SFM's own minimum trigger interval applies."
                )
                .define("enableHighFrequencyMode", true);

        MIN_TICK_INTERVAL = builder
                .comment(
                        "Minimum allowed timer trigger interval (in ticks) when high-frequency mode is enabled.",
                        "Values lower than this cannot compile or execute. Range: 1 to 20."
                )
                .defineInRange("minTickInterval", 1, 1, 20);

        builder.pop();
        SPEC = builder.build();
    }

    private UftServerConfig() {}

    /** Effective minimum trigger interval in ticks, respecting the server config. */
    public static int effectiveMinInterval(int sfmMinInterval) {
        try {
            if (!SPEC.isLoaded()) {
                return sfmMinInterval;
            }
            return HighFrequencyPolicy.computeEffectiveMinInterval(
                    sfmMinInterval,
                    ENABLE_HIGH_FREQUENCY_MODE.get(),
                    MIN_TICK_INTERVAL.get()
            );
        } catch (Throwable ignored) {
            return sfmMinInterval;
        }
    }
}
