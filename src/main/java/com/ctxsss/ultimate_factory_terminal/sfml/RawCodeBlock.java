package com.ctxsss.ultimate_factory_terminal.sfml;

import java.util.Objects;

/** Opaque, verbatim source. Only native text edits may change its contents. */
public record RawCodeBlock(String text, Reason reason) implements Block {
    public enum Reason { COMMENT, UNSUPPORTED, INVALID_SOURCE, BOM }

    public RawCodeBlock {
        Objects.requireNonNull(text);
        Objects.requireNonNull(reason);
    }
}
