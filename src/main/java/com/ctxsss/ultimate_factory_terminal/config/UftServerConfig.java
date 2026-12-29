package com.ctxsss.ultimate_factory_terminal.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Administrator-controlled server config (synced to clients by NeoForge).
 * Not exposed in the graphical editor's client settings menu.
 */
public final class UftServerConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLE_HIGH_FREQUENCY_MODE;
    public static final ForgeConfigSpec.IntValue MIN_TICK_INTERVAL;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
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
