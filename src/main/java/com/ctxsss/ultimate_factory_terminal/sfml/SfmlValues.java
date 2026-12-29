package com.ctxsss.ultimate_factory_terminal.sfml;

import org.antlr.v4.runtime.tree.ParseTree;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static ca.teamdman.langs.SFMLParser.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;

/** Maps only grammar alternatives the graphical model can represent in full. */
final class SfmlValues {
    private SfmlValues() {}

    /** Abort only the current statement. The reader owns its original text interval. */
    static final class Unsupported extends RuntimeException {
        Unsupported() { super(null, null, false, false); }
    }

    static Timer timer(IntervalContext interval) {
        if (!(interval instanceof IntervalSpaceContext time) || time.GLOBAL() != null)
            throw new Unsupported();
        int count;
        int offset = 0;
        if (time.PLUS() != null) {
            boolean hasBase = time.NUMBER().size() >= 2
                    || (!time.NUMBER().isEmpty()
                    && time.NUMBER(0).getSymbol().getStartIndex() < time.PLUS().getSymbol().getStartIndex());
            count = hasBase ? Integer.parseInt(time.NUMBER(0).getText()) : 1;
            int offsetIdx = hasBase ? 1 : 0;
            if (time.NUMBER().size() > offsetIdx) {
                offset = Integer.parseInt(time.NUMBER(offsetIdx).getText());
            }
        } else {
            count = time.NUMBER().isEmpty() ? 1 : Integer.parseInt(time.NUMBER(0).getText());
        }
        return new Timer(count, time.SECOND() != null || time.SECONDS() != null ? Unit.SECONDS : Unit.TICKS, offset);
    }

    static Block statement(StatementContext statement) {
        if (statement.forgetStatement() != null)
            return new Forget(labels(statement.forgetStatement().label()));
        if (statement.inputStatement() != null) {
            var input = statement.inputStatement();
            var limits = input.inputResourceLimits();
            return new Transfer(Direction.INPUT, limits == null ? List.of() : limits(limits.resourceLimitList()),
                    exclusions(input.resourceExclusion()), input.EACH() != null, false, access(input.labelAccess()));
        }
        var output = statement.outputStatement();
        var limits = output.outputResourceLimits();
        return new Transfer(Direction.OUTPUT, limits == null ? List.of() : limits(limits.resourceLimitList()),
                exclusions(output.resourceExclusion()), output.EACH() != null,
                output.emptyslots() != null, access(output.labelAccess()));
    }

    private static List<String> exclusions(ResourceExclusionContext except) {
        return except == null ? List.of() : resources(except.resourceIdList().resourceId());
    }

    private static List<Limit> limits(ResourceLimitListContext limits) {
        return limits.resourceLimit().stream().map(value -> {
            var quantity = value.limit() == null ? null : value.limit().getRuleContext(QuantityContext.class, 0);
            var retain = value.limit() == null ? null : value.limit().getRuleContext(RetentionContext.class, 0);
            return new Limit(
                    Optional.ofNullable(quantity).map(q -> new Quantity(number(q.number()), q.EACH() != null)),
                    Optional.ofNullable(retain).map(q -> new Quantity(number(q.number()), q.EACH() != null)),
                    filter(value.resourceIdDisjunction(), value.with()));
        }).toList();
    }

    static Has condition(BooleanHasContext has) {
        if (has.setOp() != null) throw new Unsupported();
        Comparison comparison = switch (has.comparisonOp().start.getType()) {
            case GT, GT_SYMBOL -> Comparison.GT;
            case GE, GE_SYMBOL -> Comparison.GE;
            case LT, LT_SYMBOL -> Comparison.LT;
            case LE, LE_SYMBOL -> Comparison.LE;
            case EQ, EQ_SYMBOL -> Comparison.EQ;
            default -> throw new Unsupported();
        };
        return new Has(access(has.labelAccess()), comparison, number(has.number()),
                filter(has.resourceIdDisjunction(), has.with()),
                has.resourceIdList() == null ? List.of() : resources(has.resourceIdList().resourceId()));
    }

    private static Filter filter(ResourceIdDisjunctionContext ids, WithContext with) {
        var resources = ids == null ? List.<String>of() : resources(ids.resourceId());
        if (with == null) return new Filter(resources, Optional.empty());
        if (!(with.withClause() instanceof WithTagContext tag)) throw new Unsupported();
        return new Filter(resources, Optional.of(new Tag(tag.tagMatcher().getText(), with.WITHOUT() != null)));
    }

    private static List<String> resources(List<ResourceIdContext> ids) {
        return ids.stream().map(ParseTree::getText).toList();
    }

    private static Access access(LabelAccessContext access) {
        Rotation rotation = access.roundrobin() == null ? Rotation.NONE
                : access.roundrobin().BLOCK() != null ? Rotation.BLOCK : Rotation.LABEL;
        List<Side> sides;
        if (access.sidequalifier() == null) {
            sides = List.of();
        } else if (access.sidequalifier() instanceof EachSideContext) {
            sides = List.of(Side.EACH);
        } else if (access.sidequalifier() instanceof ListedSidesContext listed) {
            sides = listed.side().stream()
                    .map(side -> Side.valueOf(side.getText().toUpperCase(Locale.ROOT))).toList();
        } else {
            throw new Unsupported();
        }
        List<Slots> slots = access.slotqualifier() == null ? List.of()
                : access.slotqualifier().rangeset().range().stream().map(range -> {
                    long first = number(range.number(0));
                    return new Slots(first, range.DASH() == null ? first : number(range.number(1)));
                }).toList();
        return new Access(labels(access.label()), rotation, sides, slots);
    }

    private static long number(NumberContext number) {
        return Long.parseLong(number.getText());
    }

    private static List<String> labels(List<LabelContext> names) {
        return names.stream().map(name -> name instanceof StringLabelContext
                ? unquote(name.getText()) : name.getText()).toList();
    }

    static String unquote(String token) {
        return token.substring(1, token.length() - 1).replace("\\\"", "\"");
    }
}
