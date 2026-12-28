package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;
import com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.StringJoiner;

/** Formats localized titles, compact summaries, and Scratch-style colors for blocks. */
public final class BlockDisplayFormatter {
    private BlockDisplayFormatter() {}

    public static String[] labels(Block block) {
        return switch (block) {
            case Block.Name name -> new String[]{
                    Component.translatable("uft.block.name").getString() + " \"" + truncate(name.value(), 40) + "\"",
                    ""
            };
            case Block.Trigger trigger -> switch (trigger.event()) {
                case Block.Timer timer -> new String[]{
                        Component.translatable(timer.offset() > 0
                                ? "uft.block.trigger.timer_offset" : "uft.block.trigger.timer",
                                timer.offset() > 0
                                        ? new Object[]{timer.interval(), timer.offset(),
                                        Component.translatable(timer.unit() == Block.Unit.SECONDS
                                                ? "uft.unit.seconds" : "uft.unit.ticks")}
                                        : new Object[]{timer.interval(),
                                        Component.translatable(timer.unit() == Block.Unit.SECONDS
                                                ? "uft.unit.seconds" : "uft.unit.ticks")}).getString(),
                        ""
                };
                case Block.Pulse ignored -> new String[]{
                        Component.translatable("uft.block.trigger.redstone").getString(),
                        ""
                };
            };
            case Block.Transfer io -> {
                String dir = Component.translatable(io.direction() == Block.Direction.INPUT
                        ? "uft.block.input" : "uft.block.output").getString();
                StringJoiner top = new StringJoiner(" ");
                top.add(dir);
                if (!io.limits().isEmpty()) {
                    top.add(summarizeLimits(io.limits()));
                }
                if (!io.except().isEmpty()) {
                    top.add("EXCEPT " + truncate(String.join(", ", io.except()), 28));
                }
                StringJoiner bottom = new StringJoiner(" ");
                bottom.add(io.direction() == Block.Direction.INPUT ? "FROM" : "TO");
                if (io.emptySlotsOnly()) bottom.add("EMPTY SLOTS IN");
                if (io.each()) bottom.add("EACH");
                bottom.add(summarizeAccess(io.access()));
                yield new String[]{truncate(top.toString(), 64), truncate(bottom.toString(), 68)};
            }
            case Block.Conditional cond -> {
                Block.Has has = cond.condition();
                String top = Component.translatable("uft.block.if_has",
                        summarizeAccess(has.access()),
                        has.comparison().symbol(),
                        has.amount()).getString();
                StringJoiner bottom = new StringJoiner(" ");
                String filter = summarizeFilter(has.filter());
                if (!filter.isEmpty()) bottom.add(filter);
                if (!has.except().isEmpty()) {
                    bottom.add("EXCEPT " + truncate(String.join(", ", has.except()), 24));
                }
                yield new String[]{truncate(top, 64), truncate(bottom.toString(), 68)};
            }
            case Block.Forget forget -> {
                String detail = forget.labels().isEmpty()
                        ? Component.translatable("uft.block.forget.all").getString()
                        : truncate(String.join(", ", forget.labels()), 48);
                yield new String[]{Component.translatable("uft.block.forget").getString() + " " + detail, ""};
            }
            case RawCodeBlock raw -> switch (raw.reason()) {
                case COMMENT -> new String[]{
                        Component.translatable("uft.block.raw.comment").getString(),
                        singleLinePreview(raw.text(), 56)
                };
                case BOM -> new String[]{
                        Component.translatable("uft.block.raw.bom").getString(),
                        ""
                };
                case UNSUPPORTED -> new String[]{
                        Component.translatable("uft.block.raw.unsupported").getString(),
                        singleLinePreview(raw.text(), 56)
                };
                case INVALID_SOURCE -> new String[]{
                        Component.translatable("uft.block.raw.invalid").getString(),
                        singleLinePreview(raw.text(), 56)
                };
            };
        };
    }

    public static int fillColor(Block block) {
        return switch (block) {
            case Block.Name ignored -> 0xFF2B7A78;
            case Block.Trigger trigger -> trigger.event() instanceof Block.Pulse ? 0xFFB85D19 : 0xFFC47D18;
            case Block.Transfer io -> io.direction() == Block.Direction.INPUT ? 0xFF2D6CB4 : 0xFF6B4CA5;
            case Block.Conditional ignored -> 0xFF8E7A20;
            case Block.Forget ignored -> 0xFF5B6472;
            case RawCodeBlock raw -> switch (raw.reason()) {
                case COMMENT -> 0xFF34473E;
                case BOM -> 0xFF3D3D4A;
                case UNSUPPORTED -> 0xFF7A2E2E;
                case INVALID_SOURCE -> 0xFF8B1E1E;
            };
        };
    }

    public static int borderColor(Block block) {
        return switch (block) {
            case Block.Name ignored -> 0xFF4FB0AC;
            case Block.Trigger trigger -> trigger.event() instanceof Block.Pulse ? 0xFFEC8D43 : 0xFFF2AA43;
            case Block.Transfer io -> io.direction() == Block.Direction.INPUT ? 0xFF5CA0F2 : 0xFF9F7CE0;
            case Block.Conditional ignored -> 0xFFD4BC48;
            case Block.Forget ignored -> 0xFF8A94A3;
            case RawCodeBlock raw -> switch (raw.reason()) {
                case COMMENT -> 0xFF648C79;
                case BOM -> 0xFF73738A;
                case UNSUPPORTED -> 0xFFFF7043;
                case INVALID_SOURCE -> 0xFFFF5252;
            };
        };
    }

    private static String summarizeLimits(List<Block.Limit> limits) {
        if (limits.size() == 1) return summarizeLimit(limits.getFirst());
        return summarizeLimit(limits.getFirst()) + " (+" + (limits.size() - 1) + ")";
    }

    private static String summarizeLimit(Block.Limit limit) {
        StringJoiner j = new StringJoiner(" ");
        limit.quantity().ifPresent(q -> j.add(q.amount() + (q.each() ? " EACH" : "")));
        limit.retain().ifPresent(q -> j.add("RETAIN " + q.amount() + (q.each() ? " EACH" : "")));
        String f = summarizeFilter(limit.filter());
        if (!f.isEmpty()) j.add(f);
        return j.toString();
    }

    private static String summarizeFilter(Block.Filter filter) {
        StringJoiner j = new StringJoiner(" ");
        if (!filter.resources().isEmpty()) {
            j.add(truncate(String.join(" OR ", filter.resources()), 34));
        }
        filter.tag().ifPresent(tag ->
                j.add((tag.without() ? "WITHOUT TAG " : "WITH TAG ") + tag.matcher()));
        return j.toString();
    }

    private static String summarizeAccess(Block.Access access) {
        StringJoiner j = new StringJoiner(" ");
        j.add(String.join(", ", access.labels()));
        if (access.rotation() != Block.Rotation.NONE) {
            j.add("RR:" + access.rotation().name());
        }
        if (!access.sides().isEmpty()) {
            if (access.sides().size() == 1 && access.sides().getFirst() == Block.Side.EACH) {
                j.add("EACH SIDE");
            } else {
                j.add(String.join(",", access.sides().stream().map(Enum::name).toList()) + " SIDE");
            }
        }
        if (!access.slots().isEmpty()) {
            j.add("SLOTS " + BlockFormCodec.formatSlots(access.slots()));
        }
        return j.toString();
    }

    public static String singleLinePreview(String text, int maxLen) {
        String cleaned = text.replace("\r", "").replace("\n", " ↵ ").trim();
        return truncate(cleaned, maxLen);
    }

    public static String truncate(String text, int maxLen) {
        if (text.length() <= maxLen) return text;
        return text.substring(0, Math.max(0, maxLen - 1)) + "…";
    }
}
