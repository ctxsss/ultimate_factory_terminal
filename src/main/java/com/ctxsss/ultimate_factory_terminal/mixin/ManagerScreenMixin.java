package com.ctxsss.ultimate_factory_terminal.mixin;

import ca.teamdman.sfm.client.screen.ManagerScreen;
import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;
import com.ctxsss.ultimate_factory_terminal.client.ProgramEditSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = ManagerScreen.class, remap = false)
public abstract class ManagerScreenMixin {
    @ModifyArg(
            method = "onEditButtonClicked()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lca/teamdman/sfm/client/screen/SFMScreenChangeHelpers;showProgramEditScreen(Lca/teamdman/sfm/client/text_editor/ISFMTextEditScreenOpenContext;)V"
            ),
            index = 0
    )
    private ISFMTextEditScreenOpenContext uft$markManagerSource(ISFMTextEditScreenOpenContext context) {
        return ProgramEditSource.register(context, ProgramEditSource.MANAGER);
    }
}
