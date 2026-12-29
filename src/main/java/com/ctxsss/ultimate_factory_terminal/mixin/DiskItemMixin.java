package com.ctxsss.ultimate_factory_terminal.mixin;

import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;
import ca.teamdman.sfm.common.item.DiskItem;
import com.ctxsss.ultimate_factory_terminal.client.ProgramEditSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = DiskItem.class, remap = false)
public abstract class DiskItemMixin {
    @ModifyArg(
            method = "m_7203_(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResultHolder;",
            at = @At(
                    value = "INVOKE",
                    target = "Lca/teamdman/sfm/client/screen/SFMScreenChangeHelpers;showProgramEditScreen(Lca/teamdman/sfm/client/text_editor/ISFMTextEditScreenOpenContext;)V"
            ),
            index = 0
    )
    private ISFMTextEditScreenOpenContext uft$markDiskSource(ISFMTextEditScreenOpenContext context) {
        return ProgramEditSource.register(context, ProgramEditSource.DISK);
    }
}
