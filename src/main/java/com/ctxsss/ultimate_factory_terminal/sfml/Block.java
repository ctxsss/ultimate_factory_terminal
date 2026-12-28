package com.ctxsss.ultimate_factory_terminal.sfml;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Immutable syntax values. Source positions belong to the document, not to the values. */
public sealed interface Block permits Block.Name, Block.Trigger, Block.Transfer,
        Block.Conditional, Block.Forget, RawCodeBlock {
    record Name(String value) implements Block {
        public Name { Objects.requireNonNull(value); }
    }

    sealed interface Event permits Timer, Pulse {}
    enum Unit { TICKS, SECONDS }
    record Timer(int interval, Unit unit, int offset) implements Event {
        public Timer {
            if (interval < 0) throw new IllegalArgumentException("Negative interval");
            if (offset < 0) throw new IllegalArgumentException("Negative offset");
            Objects.requireNonNull(unit);
        }

        public Timer(int interval, Unit unit) {
            this(interval, unit, 0);
        }
    }
    enum Pulse implements Event { REDSTONE }

    record Trigger(Event event, List<Block> body) implements Block {
        public Trigger {
            Objects.requireNonNull(event);
            body = List.copyOf(body);
        }
    }

    enum Direction { INPUT, OUTPUT }
    enum Rotation { NONE, LABEL, BLOCK }
    enum Side { EACH, TOP, BOTTOM, NORTH, EAST, SOUTH, WEST, LEFT, RIGHT, FRONT, BACK, NULL }

    record Slots(long first, long last) {
        public Slots {
            if (first < 0 || last < 0) throw new IllegalArgumentException("Negative slot");
        }
    }

    /** Names are decoded. EACH SIDE is distinct from FROM EACH and quantity EACH. */
    record Access(List<String> labels, Rotation rotation, List<Side> sides, List<Slots> slots) {
        public Access {
            labels = List.copyOf(labels);
            Objects.requireNonNull(rotation);
            sides = List.copyOf(sides);
            slots = List.copyOf(slots);
            if (labels.isEmpty()) throw new IllegalArgumentException("Missing label");
            if (sides.contains(Side.EACH) && sides.size() != 1)
                throw new IllegalArgumentException("EACH SIDE cannot be combined with other sides");
        }

        public Access(String label) {
            this(List.of(label), Rotation.NONE, List.of(), List.of());
        }
    }

    record Quantity(long amount, boolean each) {
        public Quantity {
            if (amount < 0) throw new IllegalArgumentException("Negative amount");
        }
    }

    record Tag(String matcher, boolean without) {
        public Tag { Objects.requireNonNull(matcher); }
    }

    /** Resource patterns retain SFML spelling, including quotes, wildcards and type prefixes. */
    record Filter(List<String> resources, Optional<Tag> tag) {
        public static final Filter ANY = new Filter(List.of(), Optional.empty());

        public Filter {
            resources = List.copyOf(resources);
            Objects.requireNonNull(tag);
        }
    }

    record Limit(Optional<Quantity> quantity, Optional<Quantity> retain, Filter filter) {
        public Limit {
            Objects.requireNonNull(quantity);
            Objects.requireNonNull(retain);
            Objects.requireNonNull(filter);
            if (quantity.isEmpty() && retain.isEmpty() && filter.equals(Filter.ANY))
                throw new IllegalArgumentException("An empty limit must be omitted");
        }
    }

    record Transfer(Direction direction, List<Limit> limits, List<String> except,
                    boolean each, boolean emptySlotsOnly, Access access) implements Block {
        public Transfer {
            Objects.requireNonNull(direction);
            limits = List.copyOf(limits);
            except = List.copyOf(except);
            Objects.requireNonNull(access);
            if (emptySlotsOnly && direction == Direction.INPUT)
                throw new IllegalArgumentException("EMPTY SLOTS IN is only legal for OUTPUT");
        }

        public Transfer(Direction direction, Access access) {
            this(direction, List.of(), List.of(), false, false, access);
        }
    }

    enum Comparison {
        GT(">"), GE(">="), LT("<"), LE("<="), EQ("=");
        private final String symbol;
        Comparison(String symbol) { this.symbol = symbol; }
        public String symbol() { return symbol; }
    }

    record Has(Access access, Comparison comparison, long amount, Filter filter, List<String> except) {
        public Has {
            Objects.requireNonNull(access);
            Objects.requireNonNull(comparison);
            if (amount < 0) throw new IllegalArgumentException("Negative threshold");
            Objects.requireNonNull(filter);
            except = List.copyOf(except);
        }
    }

    /** An empty ELSE is different from no ELSE. */
    record Conditional(Has condition, List<Block> thenBranch,
                       Optional<List<Block>> elseBranch) implements Block {
        public Conditional {
            Objects.requireNonNull(condition);
            thenBranch = List.copyOf(thenBranch);
            elseBranch = elseBranch.map(List::copyOf);
        }
    }

    record Forget(List<String> labels) implements Block {
        public Forget { labels = List.copyOf(labels); }
    }
}
