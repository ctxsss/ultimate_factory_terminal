package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;

import java.util.List;
import java.util.Optional;

/** Default block factories for the graphical palette. */
public enum BlockPaletteTemplate {
    NAME("uft.palette.name", 0xFF2B7A78),
    TIMER_TRIGGER("uft.palette.timer_trigger", 0xFFC47D18),
    REDSTONE_TRIGGER("uft.palette.redstone_trigger", 0xFFB85D19),
    INPUT("uft.palette.input", 0xFF2D6CB4),
    OUTPUT("uft.palette.output", 0xFF6B4CA5),
    CONDITIONAL("uft.palette.conditional", 0xFF8E7A20),
    FORGET("uft.palette.forget", 0xFF5B6472),
    COMMENT("uft.palette.comment", 0xFF3E6B56);

    private final String translationKey;
    private final int color;

    BlockPaletteTemplate(String translationKey, int color) {
        this.translationKey = translationKey;
        this.color = color;
    }

    public String translationKey() { return translationKey; }
    public int color() { return color; }

    public Block createDefault() {
        return switch (this) {
            case NAME -> new Block.Name("Program");
            case TIMER_TRIGGER -> new Block.Trigger(new Block.Timer(20, Block.Unit.TICKS), List.of());
            case REDSTONE_TRIGGER -> new Block.Trigger(Block.Pulse.REDSTONE, List.of());
            case INPUT -> new Block.Transfer(Block.Direction.INPUT, new Block.Access("source"));
            case OUTPUT -> new Block.Transfer(Block.Direction.OUTPUT, new Block.Access("target"));
            case CONDITIONAL -> new Block.Conditional(
                    new Block.Has(new Block.Access("source"), Block.Comparison.GE, 1, Block.Filter.ANY, List.of()),
                    List.of(),
                    Optional.empty()
            );
            case FORGET -> new Block.Forget(List.of());
            case COMMENT -> new com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock(
                    "-- 注释", com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock.Reason.COMMENT);
        };
    }

    public boolean isComment() {
        return this == COMMENT;
    }

    public boolean isRootLevel() {
        return this == NAME || this == TIMER_TRIGGER || this == REDSTONE_TRIGGER;
    }
}
