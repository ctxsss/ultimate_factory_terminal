package com.ctxsss.ultimate_factory_terminal.mixin;

import ca.teamdman.sfml.ast.ASTBuilder;
import com.ctxsss.ultimate_factory_terminal.config.UftServerConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ASTBuilder.class, remap = false)
public abstract class ASTBuilderMixin {
    @ModifyVariable(
            method = "visitTimerTrigger(Lca/teamdman/langs/SFMLParser$TimerTriggerContext;)Lca/teamdman/sfml/ast/ASTNode;",
            at = @At("STORE"),
            ordinal = 0,
            remap = false
    )
    private int uft$applyHighFrequencyMinInterval(int sfmMinInterval) {
        return UftServerConfig.effectiveMinInterval(sfmMinInterval);
    }
}
