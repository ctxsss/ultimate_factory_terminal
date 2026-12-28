package com.ctxsss.ultimate_factory_terminal;

import com.ctxsss.ultimate_factory_terminal.client.editor.EditorSettings;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

@Mod(value = UltimateFactoryTerminal.MODID, dist = Dist.CLIENT)
public final class UltimateFactoryTerminal {
    public static final String MODID = "ultimate_factory_terminal";

    public UltimateFactoryTerminal() {
        EditorSettings.bindConfigPath(FMLPaths.CONFIGDIR.get().resolve("ultimate_factory_terminal-client.properties"));
        LogUtils.getLogger().info("Ultimate Factory Terminal client initialized");
    }
}
