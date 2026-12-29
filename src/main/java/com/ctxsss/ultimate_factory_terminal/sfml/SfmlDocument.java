package com.ctxsss.ultimate_factory_terminal.sfml;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static com.ctxsss.ultimate_factory_terminal.sfml.Block.*;

/** One immutable editor snapshot. All offsets are UTF-16 indices into this snapshot. */
public final class SfmlDocument {
    /** Half-open interval. A compound header includes DO or THEN, but none of the body. */
    public record Span(int start, int headerEnd, int end) {}

    /** One-based line, zero-based code point column, and absolute UTF-16 offset. */
    public record Diagnostic(int line, int column, int offset, String message) {}

    /** Identifies a sequence slot inside the document tree. */
    public enum Branch { ROOT, BODY, THEN, ELSE }

    /** Owner is null only for ROOT. Containers are matched by block identity. */
    public record Container(Block owner, Branch branch) {
        public static final Container ROOT = new Container(null, Branch.ROOT);

        public Container {
            Objects.requireNonNull(branch);
            if (branch == Branch.ROOT && owner != null)
                throw new IllegalArgumentException("ROOT container cannot have an owner");
            if (branch == Branch.BODY && !(owner instanceof Trigger))
                throw new IllegalArgumentException("BODY container requires a Trigger owner");
            if ((branch == Branch.THEN || branch == Branch.ELSE) && !(owner instanceof Conditional))
                throw new IllegalArgumentException("THEN/ELSE container requires a Conditional owner");
            if (branch == Branch.ELSE && ((Conditional) owner).elseBranch().isEmpty())
                throw new IllegalArgumentException("Conditional has no ELSE branch");
        }

        public boolean sameTarget(Container other) {
            return other != null && this.owner == other.owner && this.branch == other.branch;
        }
    }

    /** Exact token boundaries for container bodies and ELSE/END delimiters. */
    record ContainerBounds(int bodyStart, int bodyEnd, int elseTokenStart,
                           int elseStart, int elseEnd, int endTokenStart) {}

    private record ParentInfo(Container container, int index) {}
    private record TextEdit(int start, int end, String replacement) {}

    private final String source;
    private final List<Block> blocks;
    private final List<Diagnostic> diagnostics;
    // Structurally equal statements at different positions must remain independently editable.
    private final Map<Block, Span> spans;
    private final Map<Block, ContainerBounds> bounds;
    private final Map<Block, ParentInfo> parents;

    SfmlDocument(String source, List<Block> blocks, List<Diagnostic> diagnostics,
                 Map<Block, Span> spans, Map<Block, ContainerBounds> bounds) {
        this.source = source;
        this.blocks = List.copyOf(blocks);
        this.diagnostics = List.copyOf(diagnostics);
        this.spans = new IdentityHashMap<>(spans);
        this.bounds = new IdentityHashMap<>(bounds);
        this.parents = new IdentityHashMap<>();
        indexParents(Container.ROOT, this.blocks);
    }

    private void indexParents(Container container, List<Block> sequence) {
        for (int i = 0; i < sequence.size(); i++) {
            Block block = sequence.get(i);
            parents.put(block, new ParentInfo(container, i));
            if (block instanceof Trigger trigger) {
                indexParents(new Container(trigger, Branch.BODY), trigger.body());
            } else if (block instanceof Conditional conditional) {
                indexParents(new Container(conditional, Branch.THEN), conditional.thenBranch());
                conditional.elseBranch().ifPresent(elseBody ->
                        indexParents(new Container(conditional, Branch.ELSE), elseBody));
            }
        }
    }

    public String source() { return source; }
    public List<Block> blocks() { return blocks; }
    public List<Diagnostic> diagnostics() { return diagnostics; }
    public boolean isSyntaxValid() { return diagnostics.isEmpty(); }

    public Span span(Block block) {
        Span span = spans.get(block);
        if (span == null) throw new IllegalArgumentException("Block does not belong to this snapshot");
        return span;
    }

    public Optional<Container> parentOf(Block block) {
        ParentInfo info = parents.get(block);
        return info == null ? Optional.empty() : Optional.of(info.container());
    }

    public int indexInParent(Block block) {
        ParentInfo info = parents.get(block);
        if (info == null) throw new IllegalArgumentException("Block does not belong to this snapshot");
        return info.index();
    }

    public List<Block> children(Container container) {
        Objects.requireNonNull(container);
        return switch (container.branch()) {
            case ROOT -> blocks;
            case BODY -> {
                requireOwned(container.owner());
                yield ((Trigger) container.owner()).body();
            }
            case THEN -> {
                requireOwned(container.owner());
                yield ((Conditional) container.owner()).thenBranch();
            }
            case ELSE -> {
                requireOwned(container.owner());
                yield ((Conditional) container.owner()).elseBranch()
                        .orElseThrow(() -> new IllegalArgumentException("Conditional has no ELSE branch"));
            }
        };
    }

    public static boolean containsRawCode(Block block) {
        if (block instanceof RawCodeBlock) return true;
        if (block instanceof Trigger trigger)
            return trigger.body().stream().anyMatch(SfmlDocument::containsRawCode);
        if (block instanceof Conditional conditional) {
            if (conditional.thenBranch().stream().anyMatch(SfmlDocument::containsRawCode)) return true;
            return conditional.elseBranch().map(list -> list.stream().anyMatch(SfmlDocument::containsRawCode))
                    .orElse(false);
        }
        return false;
    }

    public boolean canRemove(Block target) {
        if (!isSyntaxValid() || !spans.containsKey(target)) return false;
        return !containsRawCode(target);
    }

    public boolean canRemoveElse(Conditional target) {
        if (!isSyntaxValid() || !spans.containsKey(target)) return false;
        if (target.elseBranch().isEmpty()) return false;
        return target.elseBranch().get().stream().noneMatch(SfmlDocument::containsRawCode);
    }

    public boolean canInsert(Container parent, int index, Block newBlock) {
        if (!isSyntaxValid() || newBlock == null || containsRawCode(newBlock)) return false;
        try {
            List<Block> siblings = children(parent);
            if (index < 0 || index > siblings.size()) return false;
            int effectiveIndex = adjustForBom(parent, index, siblings);
            return isPlacementAllowed(parent, effectiveIndex, newBlock, null);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public boolean canMove(Block target, Container newParent, int newIndex) {
        if (!isSyntaxValid() || target == null || !spans.containsKey(target)) return false;
        if (target instanceof RawCodeBlock) return false;
        try {
            ParentInfo oldInfo = requireParentInfo(target);
            List<Block> targetSiblings = children(newParent);
            if (newIndex < 0 || newIndex > targetSiblings.size()) return false;
            if (newParent.owner() != null && isDescendantOrSelf(newParent.owner(), target)) return false;
            int effectiveIndex = adjustForBom(newParent, newIndex, targetSiblings);
            if (oldInfo.container().sameTarget(newParent)) {
                int adjusted = effectiveIndex > oldInfo.index() ? effectiveIndex - 1 : effectiveIndex;
                if (adjusted == oldInfo.index()) return false;
            }
            return isPlacementAllowed(newParent, effectiveIndex, target, target);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** Replays verbatim nodes, delimiters and otherwise unowned whitespace in source order. */
    public String render() {
        return write(null, null);
    }

    /**
     * Replace a leaf or edit the header of a container. Descendants are never silently
     * regenerated. The new snapshot is returned only after a successful grammar round trip.
     */
    public SfmlDocument replace(Block target, Block replacement) {
        Objects.requireNonNull(replacement);
        Span original = span(target);
        if (target instanceof RawCodeBlock || replacement instanceof RawCodeBlock)
            throw new IllegalArgumentException("Use the native editor to modify raw code");
        if (target.equals(replacement)) return this;
        if (!sameChildren(target, replacement))
            throw new IllegalArgumentException("A parameter edit must preserve the original branches");

        String header = SfmlWriter.header(replacement);
        // A closing quote can separate tokens without a space, as in OUTPUT TO "x"END.
        // A new bare label at the same location would consume END as part of its name.
        boolean needsSpace = original.headerEnd() < source.length()
                && Character.isLetter(source.charAt(original.headerEnd()))
                && !header.endsWith("\"");
        String edited = write(target, needsSpace ? header + " " : header);
        SfmlDocument parsed = Sfml.parse(edited);
        boolean matched = parsed.isSyntaxValid() && parsed.spans.entrySet().stream().anyMatch(entry ->
                entry.getValue().start() == original.start()
                        && entry.getValue().headerEnd() == original.start() + header.length()
                        && entry.getKey().equals(replacement));
        if (!matched) throw new IllegalArgumentException("Edit changes the SFML structure or is invalid");
        assertRawBlocksPreserved(rawBlocks(this.blocks), rawBlocks(parsed.blocks), false);
        return parsed;
    }

    /**
     * Insert a new editable block at the given container and index while preserving all
     * unmodified source intervals, comments, and RawCodeBlocks verbatim.
     */
    public SfmlDocument insert(Container parent, int index, Block newBlock) {
        requireValidEditableDocument();
        Objects.requireNonNull(parent);
        Objects.requireNonNull(newBlock);
        if (containsRawCode(newBlock))
            throw new IllegalArgumentException("Cannot insert raw code blocks through structural editing");
        List<Block> siblings = children(parent);
        if (index < 0 || index > siblings.size())
            throw new IllegalArgumentException("Insert index out of bounds: " + index);
        int effectiveIndex = adjustForBom(parent, index, siblings);
        if (!isPlacementAllowed(parent, effectiveIndex, newBlock, null))
            throw new IllegalArgumentException("Block cannot be placed at this position");

        String eol = dominantLineEnding();
        String indent = childIndent(parent);
        String formatted = formatBlockForInsertion(newBlock, indent, eol);
        TextEdit edit = buildInsertionEdit(parent, effectiveIndex, siblings, formatted, indent, eol);
        String edited = applyEdits(List.of(edit));
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Inserted block produced invalid SFML: " + parsed.diagnostics());
        assertRawBlocksPreserved(rawBlocks(this.blocks), rawBlocks(parsed.blocks), false);
        return parsed;
    }

    /** Insert a line comment block (each line prefixed with "-- ") without altering unmodified source. */
    public SfmlDocument insertComment(Container parent, int index, String commentText) {
        requireValidEditableDocument();
        Objects.requireNonNull(parent);
        String formatted = formatCommentLines(commentText, dominantLineEnding(), childIndent(parent));
        List<Block> siblings = children(parent);
        if (index < 0 || index > siblings.size())
            throw new IllegalArgumentException("Insert index out of bounds: " + index);
        int effectiveIndex = adjustForBom(parent, index, siblings);
        String eol = dominantLineEnding();
        String indent = childIndent(parent);
        TextEdit edit = buildInsertionEdit(parent, effectiveIndex, siblings, formatted, indent, eol);
        String edited = applyEdits(List.of(edit));
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Inserted comment produced invalid SFML: " + parsed.diagnostics());
        return parsed;
    }

    /** Edit the text of an existing standalone COMMENT RawCodeBlock while preserving surrounding source. */
    public SfmlDocument replaceComment(RawCodeBlock target, String newCommentText) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        if (target.reason() != RawCodeBlock.Reason.COMMENT)
            throw new IllegalArgumentException("Only COMMENT raw blocks can be edited with replaceComment");
        Span original = span(target);
        String formatted = formatCommentLines(newCommentText, dominantLineEnding(), indentationOf(original.start()));
        // Single-line comment must never swallow a following token on the same line.
        if (original.end() < source.length() && !isNewline(source.charAt(original.end()))) {
            formatted = formatted + dominantLineEnding();
        }
        String edited = applyEdits(List.of(new TextEdit(original.start(), original.end(), formatted)));
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Edited comment produced invalid SFML: " + parsed.diagnostics());
        return parsed;
    }

    /** Remove a standalone COMMENT RawCodeBlock while preserving all other source intervals. */
    public SfmlDocument removeComment(RawCodeBlock target) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        if (!spans.containsKey(target))
            throw new IllegalArgumentException("Block does not belong to this snapshot");
        if (target.reason() != RawCodeBlock.Reason.COMMENT)
            throw new IllegalArgumentException("Only COMMENT raw blocks can be removed");
        TextEdit edit = buildRemovalEdit(target);
        String edited = applyEdits(List.of(edit));
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Removing comment produced invalid SFML: " + parsed.diagnostics());
        return parsed;
    }

    /**
     * Duplicate an editable block (or standalone COMMENT) copies times right after itself,
     * preserving its exact verbatim text including nested blocks and comments.
     */
    public SfmlDocument duplicate(Block target, int copies, int maxLength) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        if (!spans.containsKey(target))
            throw new IllegalArgumentException("Block does not belong to this snapshot");
        if (target instanceof Name)
            throw new IllegalArgumentException("NAME block cannot be duplicated");
        if (target instanceof RawCodeBlock raw && raw.reason() != RawCodeBlock.Reason.COMMENT)
            throw new IllegalArgumentException("Only editable blocks and comments can be duplicated");
        if (copies < 1 || copies > 100)
            throw new IllegalArgumentException("Copy count must be between 1 and 100");

        Span targetSpan = span(target);
        String verbatim = source.substring(targetSpan.start(), targetSpan.end());
        String eol = dominantLineEnding();
        String indent = indentationOf(targetSpan.start());

        StringBuilder insertPayload = new StringBuilder();
        for (int i = 0; i < copies; i++) {
            insertPayload.append(eol).append(indent).append(verbatim);
        }
        int insertPos = targetSpan.end();
        String edited = applyEdits(List.of(new TextEdit(insertPos, insertPos, insertPayload.toString())));
        if (edited.length() > maxLength) {
            throw new IllegalArgumentException("Duplicated program too long: " + edited.length() + "/" + maxLength);
        }
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid()) {
            throw new IllegalArgumentException("Duplication produced invalid SFML: " + parsed.diagnostics());
        }
        return parsed;
    }

    /**
     * Expand a trigger into staggered SFM-legal "EVERY 20 + k TICKS DO" triggers so a vanilla
     * SFM 4.34.0 server (default min interval 20 ticks) executes the body every stepTicks.
     * Preserves the inner body text verbatim and rejects expansion if it would exceed maxLength.
     */
    public SfmlDocument overclockTrigger(Trigger target, int stepTicks, int maxLength) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        requireOwned(target);
        if (stepTicks <= 0 || stepTicks >= 20 || 20 % stepTicks != 0) {
            throw new IllegalArgumentException("Step ticks must divide 20 evenly (1, 2, 4, 5, 10)");
        }
        Span targetSpan = span(target);
        ContainerBounds b = requireBounds(target);
        String eol = dominantLineEnding();
        String indent = indentationOf(targetSpan.start());
        String bodyText = source.substring(b.bodyStart(), b.bodyEnd());
        String endText = source.substring(b.endTokenStart(), targetSpan.end());

        StringBuilder expanded = new StringBuilder();
        for (int offset = 0; offset < 20; offset += stepTicks) {
            if (offset > 0) expanded.append(eol).append(indent);
            expanded.append("EVERY 20");
            if (offset > 0) expanded.append(" + ").append(offset);
            expanded.append(" TICKS DO").append(bodyText).append(endText);
        }

        String edited = applyEdits(List.of(new TextEdit(targetSpan.start(), targetSpan.end(), expanded.toString())));
        if (edited.length() > maxLength) {
            throw new IllegalArgumentException("Overclocked program too long: " + edited.length() + "/" + maxLength);
        }
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid()) {
            throw new IllegalArgumentException("Overclock expansion produced invalid SFML: " + parsed.diagnostics());
        }
        return parsed;
    }

    /**
     * Collapse contiguous staggered "EVERY 20 (+ k) TICKS DO" triggers sharing the exact same
     * body back into a single "EVERY 20 TICKS DO" trigger.
     */
    public SfmlDocument collapseOverclockGroup(Trigger target) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        requireOwned(target);
        if (!(target.event() instanceof Timer timer) || timer.interval() != 20 || timer.unit() != Unit.TICKS) {
            throw new IllegalArgumentException("Target is not a 20-tick trigger");
        }
        int idx = indexInParent(target);
        int startIdx = idx;
        int endIdx = idx;
        while (startIdx > 0 && isSameStaggeredGroupMember(blocks.get(startIdx - 1), target)) {
            startIdx--;
        }
        while (endIdx + 1 < blocks.size() && isSameStaggeredGroupMember(blocks.get(endIdx + 1), target)) {
            endIdx++;
        }
        if (startIdx == endIdx) {
            return this;
        }
        Span firstSpan = span(blocks.get(startIdx));
        Span lastSpan = span(blocks.get(endIdx));
        ContainerBounds b = requireBounds(target);
        String bodyText = source.substring(b.bodyStart(), b.bodyEnd());
        String endText = source.substring(b.endTokenStart(), span(target).end());
        String collapsed = "EVERY 20 TICKS DO" + bodyText + endText;
        String edited = applyEdits(List.of(new TextEdit(firstSpan.start(), lastSpan.end(), collapsed)));
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid()) {
            throw new IllegalArgumentException("Collapse overclock produced invalid SFML: " + parsed.diagnostics());
        }
        return parsed;
    }

    public int countStaggeredGroup(Trigger target) {
        if (!isSyntaxValid() || !spans.containsKey(target)) return 0;
        if (!(target.event() instanceof Timer timer) || timer.interval() != 20 || timer.unit() != Unit.TICKS) {
            return 0;
        }
        int idx = indexInParent(target);
        int startIdx = idx;
        int endIdx = idx;
        while (startIdx > 0 && isSameStaggeredGroupMember(blocks.get(startIdx - 1), target)) startIdx--;
        while (endIdx + 1 < blocks.size() && isSameStaggeredGroupMember(blocks.get(endIdx + 1), target)) endIdx++;
        return endIdx - startIdx + 1;
    }

    private static boolean isSameStaggeredGroupMember(Block candidate, Trigger target) {
        return candidate instanceof Trigger t
                && t.event() instanceof Timer ct
                && ct.interval() == 20
                && ct.unit() == Unit.TICKS
                && t.body().equals(target.body());
    }

    private static String formatCommentLines(String raw, String eol, String indent) {
        String safe = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = safe.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append(eol).append(indent);
            String line = lines[i];
            if (line.startsWith("--")) {
                out.append(line);
            } else if (line.isEmpty()) {
                out.append("--");
            } else {
                out.append("-- ").append(line);
            }
        }
        return out.toString();
    }

    /**
     * Remove an editable block (without embedded RawCodeBlocks) while preserving all other
     * source intervals, comments, and RawCodeBlocks verbatim.
     */
    public SfmlDocument remove(Block target) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        if (!spans.containsKey(target))
            throw new IllegalArgumentException("Block does not belong to this snapshot");
        if (target instanceof RawCodeBlock)
            throw new IllegalArgumentException("Raw code blocks are read-only");
        if (containsRawCode(target))
            throw new IllegalArgumentException("Cannot remove a block containing comments or raw code");

        TextEdit edit = buildRemovalEdit(target);
        String edited = applyEdits(List.of(edit));
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Removal produced invalid SFML: " + parsed.diagnostics());
        assertRawBlocksPreserved(rawBlocks(this.blocks), rawBlocks(parsed.blocks), false);
        return parsed;
    }

    /**
     * Move an editable block (including any nested comments/raw blocks inside it verbatim)
     * to a new container and insertion index in the original coordinate system.
     */
    public SfmlDocument move(Block target, Container newParent, int newIndex) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        Objects.requireNonNull(newParent);
        if (!spans.containsKey(target))
            throw new IllegalArgumentException("Block does not belong to this snapshot");
        if (target instanceof RawCodeBlock)
            throw new IllegalArgumentException("Raw code blocks are read-only");
        ParentInfo oldInfo = requireParentInfo(target);
        List<Block> targetSiblings = children(newParent);
        if (newIndex < 0 || newIndex > targetSiblings.size())
            throw new IllegalArgumentException("Move index out of bounds: " + newIndex);
        if (newParent.owner() != null && isDescendantOrSelf(newParent.owner(), target))
            throw new IllegalArgumentException("Cannot move a container into itself or its descendant");

        int effectiveIndex = adjustForBom(newParent, newIndex, targetSiblings);
        if (oldInfo.container().sameTarget(newParent)) {
            int adjusted = effectiveIndex > oldInfo.index() ? effectiveIndex - 1 : effectiveIndex;
            if (adjusted == oldInfo.index()) return this;
        }
        if (!isPlacementAllowed(newParent, effectiveIndex, target, target))
            throw new IllegalArgumentException("Block cannot be moved to this position");

        Span targetSpan = span(target);
        String verbatim = source.substring(targetSpan.start(), targetSpan.end());
        String eol = dominantLineEnding();
        String indent = childIndent(newParent);

        TextEdit removeEdit = buildRemovalEdit(target);
        // Never allow inserting strictly inside the removed interval (guarded above for descendants).
        TextEdit insertEdit = buildInsertionEdit(newParent, effectiveIndex, targetSiblings, verbatim, indent, eol);

        // If inserting immediately at the boundary of the removed block, merge cleanly into one splice.
        List<TextEdit> edits;
        if (insertEdit.start() >= removeEdit.start() && insertEdit.start() <= removeEdit.end()) {
            // Shouldn't normally happen unless inserting adjacent to itself; handle safely.
            String combined = insertEdit.replacement();
            edits = List.of(new TextEdit(removeEdit.start(), removeEdit.end(), combined));
        } else {
            edits = List.of(removeEdit, insertEdit);
        }

        String edited = applyEdits(edits);
        SfmlDocument parsed = Sfml.parse(edited);
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Move produced invalid SFML: " + parsed.diagnostics());

        boolean movedHasRaw = containsRawCode(target);
        assertRawBlocksPreserved(rawBlocks(this.blocks), rawBlocks(parsed.blocks), movedHasRaw);
        return parsed;
    }

    /** Add an empty ELSE branch to a Conditional without touching its THEN branch. */
    public SfmlDocument addElse(Conditional target) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        requireOwned(target);
        if (target.elseBranch().isPresent())
            throw new IllegalArgumentException("Conditional already has an ELSE branch");

        ContainerBounds b = requireBounds(target);
        String eol = dominantLineEnding();
        String parentIndent = indentationOf(span(target).start());
        int pos = b.endTokenStart();
        String leading = needsNewlineBefore(pos) ? eol + parentIndent : "";
        // If END follows directly after whitespace on the same line, keep parentIndent before END.
        String trailing = eol + parentIndent;
        TextEdit edit = new TextEdit(pos, pos, leading + "ELSE" + trailing);
        SfmlDocument parsed = Sfml.parse(applyEdits(List.of(edit)));
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Adding ELSE produced invalid SFML: " + parsed.diagnostics());
        assertRawBlocksPreserved(rawBlocks(this.blocks), rawBlocks(parsed.blocks), false);
        return parsed;
    }

    /** Remove an ELSE branch only when it contains no read-only RawCodeBlocks. */
    public SfmlDocument removeElse(Conditional target) {
        requireValidEditableDocument();
        Objects.requireNonNull(target);
        requireOwned(target);
        if (target.elseBranch().isEmpty())
            throw new IllegalArgumentException("Conditional has no ELSE branch");
        if (!canRemoveElse(target))
            throw new IllegalArgumentException("Cannot remove an ELSE branch containing comments or raw code");

        ContainerBounds b = requireBounds(target);
        int remStart = b.elseTokenStart();
        int remEnd = b.endTokenStart();
        // Trim only horizontal whitespace immediately preceding ELSE on its own line.
        int lineStart = remStart;
        while (lineStart > b.bodyStart() && isHorizontalSpace(source.charAt(lineStart - 1))) {
            lineStart--;
        }
        if (lineStart == b.bodyStart() || isNewline(source.charAt(lineStart - 1))) {
            remStart = lineStart;
        }
        // Keep a single newline/indent before END if needed so THEN body doesn't glue to END.
        String replacement = "";
        if (remStart > 0 && isTokenChar(source.charAt(remStart - 1))
                && remEnd < source.length() && isTokenChar(source.charAt(remEnd))) {
            replacement = " ";
        } else if (remStart > 0 && !isNewline(source.charAt(remStart - 1))
                && remStart < source.length()) {
            // Preserve separation if previous token was a comment or statement without trailing newline.
            boolean afterComment = endsWithComment(target.thenBranch());
            if (afterComment) replacement = dominantLineEnding() + indentationOf(span(target).start());
        }
        SfmlDocument parsed = Sfml.parse(applyEdits(List.of(new TextEdit(remStart, remEnd, replacement))));
        if (!parsed.isSyntaxValid())
            throw new IllegalArgumentException("Removing ELSE produced invalid SFML: " + parsed.diagnostics());
        assertRawBlocksPreserved(rawBlocks(this.blocks), rawBlocks(parsed.blocks), false);
        return parsed;
    }

    private boolean endsWithComment(List<Block> seq) {
        return !seq.isEmpty() && seq.get(seq.size() - 1) instanceof RawCodeBlock raw
                && raw.reason() == RawCodeBlock.Reason.COMMENT;
    }

    private void requireValidEditableDocument() {
        if (!isSyntaxValid())
            throw new IllegalArgumentException("Cannot structurally edit SFML with syntax errors");
    }

    private void requireOwned(Block block) {
        if (!spans.containsKey(block))
            throw new IllegalArgumentException("Block does not belong to this snapshot");
    }

    private ParentInfo requireParentInfo(Block block) {
        ParentInfo info = parents.get(block);
        if (info == null) throw new IllegalArgumentException("Block does not belong to this snapshot");
        return info;
    }

    private ContainerBounds requireBounds(Block block) {
        ContainerBounds b = bounds.get(block);
        if (b == null) throw new IllegalArgumentException("Block is not a container in this snapshot");
        return b;
    }

    private int adjustForBom(Container parent, int index, List<Block> siblings) {
        if (parent.branch() == Branch.ROOT && index == 0
                && !siblings.isEmpty() && siblings.get(0) instanceof RawCodeBlock raw
                && raw.reason() == RawCodeBlock.Reason.BOM) {
            return 1;
        }
        return index;
    }

    private boolean isPlacementAllowed(Container parent, int index, Block candidate, Block movingTarget) {
        if (parent.branch() == Branch.ROOT) {
            if (candidate instanceof Name) {
                for (int i = 0; i < blocks.size(); i++) {
                    Block existing = blocks.get(i);
                    if (existing == movingTarget) continue;
                    if (existing instanceof Name) return false;
                    if (existing instanceof Trigger && i < index) return false;
                }
                return true;
            }
            if (candidate instanceof Trigger) {
                for (int i = 0; i < blocks.size(); i++) {
                    Block existing = blocks.get(i);
                    if (existing == movingTarget) continue;
                    if (existing instanceof Name && i >= index) return false;
                }
                return true;
            }
            return false;
        }
        // Inside BODY / THEN / ELSE: only statements are legal.
        return candidate instanceof Transfer || candidate instanceof Conditional || candidate instanceof Forget;
    }

    private boolean isDescendantOrSelf(Block candidate, Block ancestor) {
        Block cursor = candidate;
        while (cursor != null) {
            if (cursor == ancestor) return true;
            ParentInfo info = parents.get(cursor);
            if (info == null) return false;
            cursor = info.container().owner();
        }
        return false;
    }

    private TextEdit buildInsertionEdit(Container parent, int index, List<Block> siblings,
                                        String payload, String indent, String eol) {
        int pos;
        boolean afterBom = false;
        boolean afterComment = false;
        if (index == 0) {
            if (parent.branch() == Branch.ROOT) {
                pos = 0;
            } else {
                ContainerBounds b = requireBounds(parent.owner());
                pos = parent.branch() == Branch.ELSE ? b.elseStart() : b.bodyStart();
            }
        } else {
            Block prev = siblings.get(index - 1);
            pos = span(prev).end();
            if (prev instanceof RawCodeBlock raw) {
                afterBom = raw.reason() == RawCodeBlock.Reason.BOM;
                afterComment = raw.reason() == RawCodeBlock.Reason.COMMENT;
            }
        }

        // If inserting at the end of a non-empty root that has no trailing newline, add newline.
        boolean atStart = (pos == 0) || afterBom;
        String leading;
        if (atStart) {
            leading = indent;
        } else if (afterComment || needsNewlineBefore(pos)) {
            leading = eol + indent;
        } else {
            leading = indent;
        }

        String trailing;
        if (pos >= source.length()) {
            trailing = "";
        } else if (isNewline(source.charAt(pos))) {
            trailing = "";
        } else {
            // Check if the next non-horizontal-space char is END/ELSE (closing keyword).
            int look = pos;
            while (look < source.length() && isHorizontalSpace(source.charAt(look))) look++;
            if (look < source.length() && isNewline(source.charAt(look))) {
                trailing = "";
            } else {
                String nextIndent = (parent.branch() == Branch.ROOT) ? ""
                        : (looksLikeKeyword(look, "END") || looksLikeKeyword(look, "ELSE"))
                        ? indentationOf(span(parent.owner()).start()) : indent;
                trailing = eol + nextIndent;
            }
        }
        return new TextEdit(pos, pos, leading + payload + trailing);
    }

    private TextEdit buildRemovalEdit(Block target) {
        ParentInfo info = requireParentInfo(target);
        List<Block> siblings = children(info.container());
        Span targetSpan = span(target);
        int start = targetSpan.start();
        int end = targetSpan.end();

        int prevBound = 0;
        int nextBound = source.length();
        if (info.container().owner() != null) {
            ContainerBounds b = requireBounds(info.container().owner());
            if (info.container().branch() == Branch.ELSE) {
                prevBound = b.elseStart();
                nextBound = b.elseEnd();
            } else {
                prevBound = b.bodyStart();
                nextBound = b.bodyEnd();
            }
        }
        if (info.index() > 0) prevBound = Math.max(prevBound, span(siblings.get(info.index() - 1)).end());
        if (info.index() + 1 < siblings.size()) nextBound = Math.min(nextBound, span(siblings.get(info.index() + 1)).start());

        int lineStart = start;
        while (lineStart > prevBound && isHorizontalSpace(source.charAt(lineStart - 1))) {
            lineStart--;
        }
        int lineEnd = end;
        while (lineEnd < nextBound && isHorizontalSpace(source.charAt(lineEnd))) {
            lineEnd++;
        }

        boolean atLineStart = (lineStart == 0) || isNewline(source.charAt(lineStart - 1));
        int eolLen = newlineLengthAt(lineEnd);
        boolean atLineEnd = eolLen > 0 && (lineEnd + eolLen <= nextBound);
        // Also allow consuming trailing indent on a standalone line at EOF.
        boolean atEof = (lineEnd == source.length() && lineEnd <= nextBound);

        if (atLineStart && atLineEnd) {
            start = lineStart;
            end = lineEnd + eolLen;
        } else if (atLineStart && atEof) {
            // If a standalone block sits at EOF with a preceding newline inside the same range, trim that newline too.
            int before = lineStart;
            if (before > prevBound && before > 0 && source.charAt(before - 1) == '\n') {
                before--;
                if (before > prevBound && before > 0 && source.charAt(before - 1) == '\r') {
                    before--;
                }
            }
            start = before >= prevBound ? before : lineStart;
            end = lineEnd;
        }

        String replacement = "";
        if (start > 0 && isTokenChar(source.charAt(start - 1))
                && end < source.length() && isTokenChar(source.charAt(end))) {
            replacement = " ";
        }
        return new TextEdit(start, end, replacement);
    }

    private String applyEdits(List<TextEdit> edits) {
        List<TextEdit> sorted = new ArrayList<>(edits);
        sorted.sort((a, b) -> {
            int cmp = Integer.compare(b.start(), a.start());
            return cmp != 0 ? cmp : Integer.compare(b.end(), a.end());
        });
        StringBuilder out = new StringBuilder(source);
        for (TextEdit edit : sorted) {
            out.replace(edit.start(), edit.end(), edit.replacement());
        }
        return out.toString();
    }

    private String formatBlockForInsertion(Block block, String baseIndent, String eol) {
        String raw = SfmlWriter.format(List.of(block));
        // Strip single trailing LF emitted by SfmlWriter.format.
        if (raw.endsWith("\n")) raw = raw.substring(0, raw.length() - 1);
        String[] lines = raw.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append(eol).append(baseIndent);
            out.append(lines[i]);
        }
        return out.toString();
    }

    private String dominantLineEnding() {
        return source.contains("\r\n") ? "\r\n" : "\n";
    }

    private String indentationOf(int offset) {
        int lineStart = offset;
        while (lineStart > 0 && !isNewline(source.charAt(lineStart - 1))) {
            lineStart--;
        }
        StringBuilder indent = new StringBuilder();
        for (int i = lineStart; i < offset; i++) {
            char c = source.charAt(i);
            if (isHorizontalSpace(c)) indent.append(c);
            else return "";
        }
        return indent.toString();
    }

    private String childIndent(Container parent) {
        if (parent.branch() == Branch.ROOT) return "";
        for (Block sibling : children(parent)) {
            if (sibling instanceof RawCodeBlock raw && raw.reason() == RawCodeBlock.Reason.BOM) continue;
            int s = span(sibling).start();
            String existing = indentationOf(s);
            if (!existing.isEmpty()) return existing;
        }
        return indentationOf(span(parent.owner()).start()) + "    ";
    }

    private boolean needsNewlineBefore(int pos) {
        return pos > 0 && !isNewline(source.charAt(pos - 1));
    }

    private int newlineLengthAt(int pos) {
        if (pos >= source.length()) return 0;
        char c = source.charAt(pos);
        if (c == '\r') return (pos + 1 < source.length() && source.charAt(pos + 1) == '\n') ? 2 : 1;
        return c == '\n' ? 1 : 0;
    }

    private boolean looksLikeKeyword(int pos, String keyword) {
        if (pos + keyword.length() > source.length()) return false;
        if (!source.regionMatches(true, pos, keyword, 0, keyword.length())) return false;
        int after = pos + keyword.length();
        return after >= source.length() || !isTokenChar(source.charAt(after));
    }

    private static boolean isHorizontalSpace(char c) { return c == ' ' || c == '\t'; }
    private static boolean isNewline(char c) { return c == '\n' || c == '\r'; }
    private static boolean isTokenChar(char c) { return Character.isLetterOrDigit(c) || c == '_' || c == '*'; }

    private static List<RawCodeBlock> rawBlocks(List<Block> sequence) {
        List<RawCodeBlock> result = new ArrayList<>();
        collectRawBlocks(sequence, result);
        return result;
    }

    private static void collectRawBlocks(List<Block> sequence, List<RawCodeBlock> out) {
        for (Block block : sequence) {
            if (block instanceof RawCodeBlock raw) {
                out.add(raw);
            } else if (block instanceof Trigger trigger) {
                collectRawBlocks(trigger.body(), out);
            } else if (block instanceof Conditional conditional) {
                collectRawBlocks(conditional.thenBranch(), out);
                conditional.elseBranch().ifPresent(elseBody -> collectRawBlocks(elseBody, out));
            }
        }
    }

    private static void assertRawBlocksPreserved(List<RawCodeBlock> before, List<RawCodeBlock> after,
                                                 boolean allowReorderOfMovedSubtree) {
        if (!allowReorderOfMovedSubtree) {
            if (!before.equals(after))
                throw new IllegalArgumentException("Edit would modify or reorder read-only raw code blocks");
            return;
        }
        // Multiset equality ensures every RawCodeBlock's verbatim text and reason survived.
        if (before.size() != after.size())
            throw new IllegalArgumentException("Edit would drop or duplicate read-only raw code blocks");
        List<RawCodeBlock> remaining = new ArrayList<>(after);
        for (RawCodeBlock raw : before) {
            if (!remaining.remove(raw))
                throw new IllegalArgumentException("Edit would alter a read-only raw code block");
        }
    }

    private static boolean sameChildren(Block before, Block after) {
        if (before instanceof Trigger a && after instanceof Trigger b) return a.body().equals(b.body());
        if (before instanceof Conditional a && after instanceof Conditional b)
            return a.thenBranch().equals(b.thenBranch()) && a.elseBranch().equals(b.elseBranch());
        return !(before instanceof Trigger || before instanceof Conditional
                || after instanceof Trigger || after instanceof Conditional);
    }

    private String write(Block target, String newHeader) {
        StringBuilder out = new StringBuilder(source.length());
        int cursor = writeSequence(out, blocks, 0, target, newHeader);
        return out.append(source, cursor, source.length()).toString();
    }

    private int writeSequence(StringBuilder out, List<Block> sequence, int cursor, Block target, String newHeader) {
        for (Block block : sequence) {
            Span span = span(block);
            out.append(source, cursor, span.start());
            if (block instanceof RawCodeBlock raw) {
                out.append(raw.text());
            } else {
                if (block == target) out.append(newHeader);
                else out.append(source, span.start(), span.headerEnd());
                int tail = span.headerEnd();
                if (block instanceof Trigger trigger) {
                    tail = writeSequence(out, trigger.body(), tail, target, newHeader);
                } else if (block instanceof Conditional branch) {
                    tail = writeSequence(out, branch.thenBranch(), tail, target, newHeader);
                    if (branch.elseBranch().isPresent())
                        tail = writeSequence(out, branch.elseBranch().get(), tail, target, newHeader);
                }
                out.append(source, tail, span.end());
            }
            cursor = span.end();
        }
        return cursor;
    }
}
