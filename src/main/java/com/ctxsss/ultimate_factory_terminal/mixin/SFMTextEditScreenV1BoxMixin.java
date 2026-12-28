package com.ctxsss.ultimate_factory_terminal.mixin;

import com.ctxsss.ultimate_factory_terminal.client.V1CursorAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "ca.teamdman.sfm.client.screen.text_editor.SFMTextEditScreenV1$MyMultiLineEditBox", remap = false)
public abstract class SFMTextEditScreenV1BoxMixin implements V1CursorAccess {
    @Shadow
    public abstract void setCursorPosition(int cursor);

    @Shadow
    public abstract void setSelectionCursorPosition(int cursor);

    @Override
    public void uft$setCursorAndSelection(int position) {
        this.setCursorPosition(position);
        this.setSelectionCursorPosition(position);
    }
}
