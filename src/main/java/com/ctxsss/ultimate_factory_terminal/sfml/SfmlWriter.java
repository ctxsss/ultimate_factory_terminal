package com.ctxsss.ultimate_factory_terminal.sfml;

import ca.teamdman.langs.SFMLLexer;
import org.antlr.v4.runtime.CharStreams;

import java.util.List;
import java.util.StringJoiner;
import java.util.stream.Collectors;

import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;

/** Canonical output is reserved for new blocks and explicitly edited headers. */
final class SfmlWriter {
    private SfmlWriter() {}

    static String format(List<Block> blocks) {
        StringBuilder result = new StringBuilder();
        write(result, blocks, 0);
        return result.toString();
    }

    private static void write(StringBuilder out, List<Block> blocks, int depth) {
        String indent = "    ".repeat(depth);
        for (Block block : blocks) {
            if (block instanceof RawCodeBlock raw && raw.reason() == RawCodeBlock.Reason.BOM) {
                out.append(raw.text());
                continue;
            }
            out.append(indent).append(header(block)).append('\n');
            if (block instanceof Trigger trigger) {
                write(out, trigger.body(), depth + 1);
                out.append(indent).append("END\n");
            } else if (block instanceof Conditional branch) {
                write(out, branch.thenBranch(), depth + 1);
                branch.elseBranch().ifPresent(body -> {
                    out.append(indent).append("ELSE\n");
                    write(out, body, depth + 1);
                });
                out.append(indent).append("END\n");
            }
        }
    }

    static String header(Block block) {
        if (block instanceof RawCodeBlock raw) {
            return raw.text();
        } else if (block instanceof Name name) {
            return "NAME " + quote(name.value());
        } else if (block instanceof Trigger trigger) {
            if (trigger.event() instanceof Timer timer) {
                return timer.offset() > 0
                    ? "EVERY " + timer.interval() + " + " + timer.offset() + " " + timer.unit() + " DO"
                    : "EVERY " + timer.interval() + " " + timer.unit() + " DO";
            } else if (trigger.event() instanceof Pulse ignored) {
                return "EVERY REDSTONE PULSE DO";
            }
            throw new IllegalStateException("Unknown SFML node: " + trigger.event());
        } else if (block instanceof Conditional branch) {
            Has has = branch.condition();
            var words = new StringJoiner(" ").add("IF").add(access(has.access())).add("HAS")
                    .add(has.comparison().symbol()).add(Long.toString(has.amount()));
            filter(words, has.filter());
            exclusions(words, has.except());
            return words.add("THEN").toString();
        } else if (block instanceof Forget forget) {
            return forget.labels().isEmpty() ? "FORGET" : "FORGET " + labels(forget.labels());
        } else if (block instanceof Transfer io) {
            var words = new StringJoiner(" ").add(io.direction().name());
            if (!io.limits().isEmpty())
                words.add(io.limits().stream().map(SfmlWriter::limit).collect(Collectors.joining(", ")));
            exclusions(words, io.except());
            words.add(io.direction() == Direction.INPUT ? "FROM" : "TO");
            if (io.emptySlotsOnly()) words.add("EMPTY SLOTS IN");
            if (io.each()) words.add("EACH");
            return words.add(access(io.access())).toString();
        }
        throw new IllegalStateException("Unknown SFML node: " + block);
    }

    private static String limit(Limit limit) {
        var words = new StringJoiner(" ");
        limit.quantity().ifPresent(q -> words.add(quantity(q)));
        limit.retain().ifPresent(q -> words.add("RETAIN").add(quantity(q)));
        filter(words, limit.filter());
        return words.toString();
    }

    private static String quantity(Quantity value) {
        return value.amount() + (value.each() ? " EACH" : "");
    }

    private static void filter(StringJoiner words, Filter filter) {
        if (!filter.resources().isEmpty()) words.add(String.join(" OR ", filter.resources()));
        filter.tag().ifPresent(tag -> words.add(tag.without() ? "WITHOUT" : "WITH").add("TAG").add(tag.matcher()));
    }

    private static void exclusions(StringJoiner words, List<String> excluded) {
        if (!excluded.isEmpty()) words.add("EXCEPT").add(String.join(", ", excluded));
    }

    private static String access(Access access) {
        var words = new StringJoiner(" ").add(labels(access.labels()));
        if (access.rotation() != Rotation.NONE) words.add("ROUND ROBIN BY").add(access.rotation().name());
        if (!access.sides().isEmpty())
            words.add(access.sides().stream().map(Enum::name).collect(Collectors.joining(", "))).add("SIDE");
        if (!access.slots().isEmpty()) {
            words.add("SLOTS").add(access.slots().stream()
                    .map(s -> s.first() == s.last() ? Long.toString(s.first()) : s.first() + "-" + s.last())
                    .collect(Collectors.joining(", ")));
        }
        return words.toString();
    }

    private static String labels(List<String> names) {
        return names.stream().map(SfmlWriter::label).collect(Collectors.joining(", "));
    }

    private static String label(String value) {
        // Let SFM decide whether a simple name is actually a reserved word.
        if (value.matches("[A-Za-z_*][A-Za-z_0-9*]*")
                && new SFMLLexer(CharStreams.fromString(value)).nextToken().getType() == SFMLLexer.IDENTIFIER)
            return value;
        return quote(value);
    }

    private static String quote(String value) {
        return "\"" + value.replace("\"", "\\\"") + "\"";
    }
}
