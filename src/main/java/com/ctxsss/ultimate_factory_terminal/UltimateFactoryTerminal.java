package com.ctxsss.ultimate_factory_terminal;

import com.ctxsss.ultimate_factory_terminal.client.editor.EditorSettings;
import com.ctxsss.ultimate_factory_terminal.config.UftServerConfig;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;

@Mod(UltimateFactoryTerminal.MODID)
public final class UltimateFactoryTerminal {
    public static final String MODID = "ultimate_factory_terminal";

    public UltimateFactoryTerminal(ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, UftServerConfig.SPEC);
        if (FMLEnvironment.dist.isClient()) {
            ClientInit.init();
            LogUtils.getLogger().info("Ultimate Factory Terminal client initialized");
        } else {
            LogUtils.getLogger().info("Ultimate Factory Terminal server initialized");
        }
    }

    private static final class ClientInit {
        private static void init() {
            EditorSettings.bindConfigPath(
                    FMLPaths.CONFIGDIR.get().resolve("ultimate_factory_terminal-client.properties"));
        }
    }
}
