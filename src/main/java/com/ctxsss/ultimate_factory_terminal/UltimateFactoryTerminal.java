package com.ctxsss.ultimate_factory_terminal;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = UltimateFactoryTerminal.MODID, dist = Dist.CLIENT)
public final class UltimateFactoryTerminal {
    public static final String MODID = "ultimate_factory_terminal";

    public UltimateFactoryTerminal() {
        LogUtils.getLogger().info("Ultimate Factory Terminal client initialized");
    }
}
