package com.ctxsss.ultimate_factory_terminal.sfml;

import java.util.List;
import java.util.Objects;

/** Pure Java entry points. No game instance, registry or server configuration is needed. */
public final class Sfml {
    private Sfml() {}

    public static SfmlDocument parse(String text) {
        return new SfmlReader(Objects.requireNonNull(text)).read();
    }

    /** Format a new tree. Use SfmlDocument.render() for an existing hand-written document. */
    public static String generate(List<? extends Block> blocks) {
        List<Block> expected = List.copyOf(blocks);
        String text = SfmlWriter.format(expected);
        SfmlDocument parsed = parse(text);
        if (!parsed.isSyntaxValid() || !expected.equals(parsed.blocks()))
            throw new IllegalArgumentException("Generated SFML did not parse back into the supplied tree: "
                    + parsed.diagnostics());
        return text;
    }
}
