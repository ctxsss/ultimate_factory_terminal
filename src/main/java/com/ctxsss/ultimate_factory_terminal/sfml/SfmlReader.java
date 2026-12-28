package com.ctxsss.ultimate_factory_terminal.sfml;

import ca.teamdman.langs.SFMLLexer;
import ca.teamdman.langs.SFMLParser;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.LexerNoViableAltException;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static ca.teamdman.langs.SFMLParser.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock.Reason.*;
import static com.ctxsss.ultimate_factory_terminal.sfml.SfmlDocument.*;

/** Per-parse state. Never persist the ANTLR tree or token stream in an editor snapshot. */
final class SfmlReader extends BaseErrorListener {
    private final String source;
    private final int[] offsets;
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final Map<Block, Span> spans = new IdentityHashMap<>();
    private final Map<Block, ContainerBounds> bounds = new IdentityHashMap<>();
    private final CommonTokenStream tokens;

    SfmlReader(String source) {
        this.source = source;
        int first = source.startsWith("\uFEFF") ? 1 : 0;
        // CharStreams uses Unicode code points. Java's substring uses UTF-16 code units.
        offsets = new int[source.codePointCount(first, source.length()) + 1];
        offsets[0] = first;
        for (int i = 1; i < offsets.length; i++)
            offsets[i] = offsets[i - 1] + Character.charCount(source.codePointAt(offsets[i - 1]));
        var lexer = new SFMLLexer(CharStreams.fromString(source.substring(first)));
        lexer.removeErrorListeners();
        lexer.addErrorListener(this);
        tokens = new CommonTokenStream(lexer);
    }

    @Override
    public void syntaxError(Recognizer<?, ?> recognizer, Object symbol, int line, int column,
                            String message, RecognitionException error) {
        int index = symbol instanceof Token token ? token.getStartIndex()
                : error instanceof LexerNoViableAltException lex ? lex.getStartIndex()
                : recognizer.getInputStream().index();
        diagnostics.add(new Diagnostic(line, column, offsets[index], message));
    }

    SfmlDocument read() {
        var parser = new SFMLParser(tokens);
        parser.removeErrorListeners();
        parser.addErrorListener(this);
        try {
            ProgramContext program = parser.program();
            // Never emit ANTLR's error-recovered tree, even for lexer-only failures.
            if (!diagnostics.isEmpty()) return invalid();
            List<Block> blocks = new ArrayList<>();
            if (offsets[0] != 0) blocks.add(raw(0, offsets[0], BOM));
            int next = 0;
            if (program.name() != null) {
                var name = program.name();
                comments(blocks, next, name.start);
                blocks.add(leaf(name.start, name.stop, () -> new Name(SfmlValues.unquote(name.string().getText()))));
                next = name.stop.getTokenIndex() + 1;
            }
            for (var trigger : program.trigger()) {
                comments(blocks, next, trigger.start);
                blocks.add(trigger(trigger));
                next = trigger.stop.getTokenIndex() + 1;
            }
            comments(blocks, next, program.EOF().getSymbol());
            return new SfmlDocument(source, blocks, diagnostics, spans, bounds);
        } catch (StackOverflowError tooDeep) {
            // Extremely deep parentheses/IFs can exhaust ANTLR's recursive descent stack.
            diagnostics.add(new Diagnostic(1, 0, offsets[0], "SFML nesting exceeds the parser stack"));
            return invalid();
        }
    }

    private SfmlDocument invalid() {
        spans.clear();
        bounds.clear();
        return new SfmlDocument(source, List.of(raw(0, source.length(), INVALID_SOURCE)), diagnostics, spans, bounds);
    }

    private Block trigger(TriggerContext context) {
        if (context instanceof PulseTriggerContext pulse)
            return container(context.start, pulse.DO(), context.stop,
                    () -> new Trigger(Pulse.REDSTONE, body(pulse.block(), pulse.DO(), pulse.END())),
                    () -> new ContainerBounds(offsets[pulse.DO().getSymbol().getStopIndex() + 1],
                            offsets[pulse.END().getSymbol().getStartIndex()], -1, -1, -1,
                            offsets[pulse.END().getSymbol().getStartIndex()]));
        var timer = (TimerTriggerContext) context;
        return container(context.start, timer.DO(), context.stop,
                () -> new Trigger(SfmlValues.timer(timer.interval()), body(timer.block(), timer.DO(), timer.END())),
                () -> new ContainerBounds(offsets[timer.DO().getSymbol().getStopIndex() + 1],
                        offsets[timer.END().getSymbol().getStartIndex()], -1, -1, -1,
                        offsets[timer.END().getSymbol().getStartIndex()]));
    }

    private List<Block> body(BlockContext body, TerminalNode opener, TerminalNode closer) {
        List<Block> blocks = new ArrayList<>();
        int next = opener.getSymbol().getTokenIndex() + 1;
        for (var statement : body.statement()) {
            comments(blocks, next, statement.start);
            if (statement.ifStatement() != null) {
                var branch = statement.ifStatement();
                blocks.add(container(branch.start, branch.THEN(0), branch.stop,
                        () -> conditional(branch),
                        () -> conditionalBounds(branch)));
            } else {
                blocks.add(leaf(statement.start, statement.stop, () -> SfmlValues.statement(statement)));
            }
            next = statement.stop.getTokenIndex() + 1;
        }
        // Empty ANTLR block contexts have no reliable text interval. Use delimiters instead.
        comments(blocks, next, closer.getSymbol());
        return blocks;
    }

    private Conditional conditional(IfStatementContext branch) {
        if (branch.boolexpr().size() != 1 || !(branch.boolexpr(0) instanceof BooleanHasContext has))
            throw new SfmlValues.Unsupported();
        Has condition = SfmlValues.condition(has);
        boolean hasElse = !branch.ELSE().isEmpty();
        var thenBody = body(branch.block(0), branch.THEN(0), hasElse ? branch.ELSE(0) : branch.END());
        return new Conditional(condition, thenBody, hasElse
                ? Optional.of(body(branch.block(1), branch.ELSE(0), branch.END())) : Optional.empty());
    }

    private ContainerBounds conditionalBounds(IfStatementContext branch) {
        boolean hasElse = !branch.ELSE().isEmpty();
        int bodyStart = offsets[branch.THEN(0).getSymbol().getStopIndex() + 1];
        int endStart = offsets[branch.END().getSymbol().getStartIndex()];
        if (!hasElse) {
            return new ContainerBounds(bodyStart, endStart, -1, -1, -1, endStart);
        }
        Token elseToken = branch.ELSE(0).getSymbol();
        int elseTokenStart = offsets[elseToken.getStartIndex()];
        int elseStart = offsets[elseToken.getStopIndex() + 1];
        return new ContainerBounds(bodyStart, elseTokenStart, elseTokenStart, elseStart, endStart, endStart);
    }

    private Block container(Token start, TerminalNode headerEnd, Token end, Supplier<Block> model,
                            Supplier<ContainerBounds> containerBounds) {
        Block block = map(start, headerEnd.getSymbol(), end, model);
        if (!(block instanceof RawCodeBlock)) {
            bounds.put(block, containerBounds.get());
        }
        return block;
    }

    private Block leaf(Token start, Token end, Supplier<Block> model) {
        return map(start, end, end, model);
    }

    private Block map(Token start, Token headerEnd, Token end, Supplier<Block> model) {
        int from = offsets[start.getStartIndex()];
        int to = offsets[end.getStopIndex() + 1];
        // An embedded comment cannot safely be detached from its operands. Keep the whole
        // statement (or compound with its matching END) as a single opaque island.
        for (int i = start.getTokenIndex(); i < headerEnd.getTokenIndex(); i++)
            if (tokens.get(i).getType() == LINE_COMMENT) return raw(from, to, UNSUPPORTED);
        try {
            Block block = model.get();
            spans.put(block, new Span(from, offsets[headerEnd.getStopIndex() + 1], to));
            return block;
        } catch (SfmlValues.Unsupported | NumberFormatException unsupported) {
            return raw(from, to, UNSUPPORTED);
        }
    }

    private void comments(List<Block> blocks, int fromToken, Token until) {
        for (int i = fromToken; i < until.getTokenIndex(); i++) {
            Token token = tokens.get(i);
            if (token.getType() == LINE_COMMENT)
                blocks.add(raw(offsets[token.getStartIndex()], offsets[token.getStopIndex() + 1], COMMENT));
        }
    }

    private RawCodeBlock raw(int start, int end, RawCodeBlock.Reason reason) {
        var raw = new RawCodeBlock(source.substring(start, end), reason);
        spans.put(raw, new Span(start, end, end));
        return raw;
    }
}
