package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;
import com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock;
import com.ctxsss.ultimate_factory_terminal.sfml.SfmlDocument;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Pure Java layout & hit-testing model for the Scratch-style vertical block canvas. */
public final class BlockLayout {
    public static final int ROOT_X = 24;
    public static final int ROOT_Y = 20;
    public static final int MIN_BLOCK_WIDTH = 170;
    public static final int MAX_BLOCK_WIDTH = 520;
    public static final int HEADER_PADDING_X = 10;
    public static final int HEADER_HEIGHT = 24;
    public static final int RAW_MIN_HEIGHT = 22;
    public static final int SPINE_WIDTH = 14;
    public static final int FOOTER_HEIGHT = 12;
    public static final int ELSE_BAR_HEIGHT = 18;
    public static final int EMPTY_SLOT_HEIGHT = 22;
    public static final int BLOCK_GAP_Y = 4;
    public static final int ROOT_GAP_Y = 10;
    public static final int ACTION_BTN_SIZE = 14;
    public static final int ACTION_BTN_GAP = 3;

    public record Rect(int x, int y, int w, int h) {
        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
        public int right() { return x + w; }
        public int bottom() { return y + h; }
    }

    public record NodeLayout(
            Block block,
            SfmlDocument.Container parent,
            int indexInParent,
            Rect outer,
            Rect header,
            Rect editButton,
            Rect deleteButton,
            Rect elseButton,
            Rect elseBar,
            int spineBottomY,
            String title,
            String subtitle,
            boolean rawReadOnly,
            boolean removable,
            boolean canAddElse,
            boolean canRemoveElse
    ) {}

    public record DropTarget(
            SfmlDocument.Container container,
            int index,
            int x,
            int y,
            int width
    ) {
        public double distanceTo(double wx, double wy) {
            double clampedX = Math.max(x, Math.min(wx, x + width));
            double dx = wx - clampedX;
            double dy = wy - y;
            return Math.hypot(dx * 0.35, dy);
        }
    }

    public record Snapshot(List<NodeLayout> nodes, List<DropTarget> dropTargets, int totalWidth, int totalHeight) {
        /** Find the topmost (deepest nested) node hit at world coordinates. */
        public NodeLayout hitNode(double wx, double wy) {
            for (int i = nodes.size() - 1; i >= 0; i--) {
                NodeLayout node = nodes.get(i);
                if (node.header().contains(wx, wy)) return node;
                if (node.elseBar() != null && node.elseBar().contains(wx, wy)) return node;
            }
            return null;
        }

        public DropTarget closestDropTarget(SfmlDocument doc, Block draggedOrNull,
                                            Block templateOrNull, double wx, double wy, double maxDistance) {
            DropTarget best = null;
            double bestDist = maxDistance;
            boolean isCommentTemplate = templateOrNull instanceof RawCodeBlock raw
                    && raw.reason() == RawCodeBlock.Reason.COMMENT;
            for (DropTarget target : dropTargets) {
                boolean allowed = draggedOrNull != null
                        ? doc.canMove(draggedOrNull, target.container(), target.index())
                        : (templateOrNull != null && (isCommentTemplate
                        ? doc.isSyntaxValid()
                        : doc.canInsert(target.container(), target.index(), templateOrNull)));
                if (!allowed) continue;
                double dist = target.distanceTo(wx, wy);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = target;
                }
            }
            return best;
        }
    }

    private BlockLayout() {}

    public static Snapshot compute(SfmlDocument doc, ToIntFunction<String> widthMeasure,
                                   int lineHeight, Function<Block, String[]> labelProvider) {
        List<NodeLayout> nodes = new ArrayList<>();
        List<DropTarget> targets = new ArrayList<>();
        int[] maxX = {ROOT_X + MIN_BLOCK_WIDTH};
        int y = layoutSequence(doc, SfmlDocument.Container.ROOT, doc.blocks(),
                ROOT_X, ROOT_Y, ROOT_GAP_Y, widthMeasure, lineHeight, labelProvider, nodes, targets, maxX);
        return new Snapshot(List.copyOf(nodes), List.copyOf(targets), maxX[0] + 40, y + 40);
    }

    private static int layoutSequence(SfmlDocument doc, SfmlDocument.Container container, List<Block> sequence,
                                      int x, int startY, int gapY,
                                      ToIntFunction<String> widthMeasure, int lineHeight,
                                      Function<Block, String[]> labelProvider,
                                      List<NodeLayout> nodes, List<DropTarget> targets, int[] maxX) {
        int y = startY;
        int dropWidth = MIN_BLOCK_WIDTH;
        // Leading drop target at index 0.
        targets.add(new DropTarget(container, 0, x, y - Math.max(2, gapY / 2), dropWidth));

        for (int i = 0; i < sequence.size(); i++) {
            Block block = sequence.get(i);
            NodeLayout layout = layoutBlock(doc, container, i, block, x, y,
                    widthMeasure, lineHeight, labelProvider, nodes, targets, maxX);
            y = layout.outer().bottom() + gapY;
            dropWidth = Math.max(dropWidth, layout.header().w());
            targets.add(new DropTarget(container, i + 1, x, layout.outer().bottom() + Math.max(2, gapY / 2),
                    Math.min(MAX_BLOCK_WIDTH, layout.header().w())));
        }

        if (sequence.isEmpty()) {
            y = startY + EMPTY_SLOT_HEIGHT;
        } else {
            y -= gapY;
        }
        return y;
    }

    private static NodeLayout layoutBlock(SfmlDocument doc, SfmlDocument.Container parent, int index,
                                          Block block, int x, int y,
                                          ToIntFunction<String> widthMeasure, int lineHeight,
                                          Function<Block, String[]> labelProvider,
                                          List<NodeLayout> nodes, List<DropTarget> targets, int[] maxX) {
        String[] labels = labelProvider.apply(block);
        String title = labels[0];
        String subtitle = labels.length > 1 ? labels[1] : "";
        boolean isRaw = block instanceof RawCodeBlock;
        boolean isEditableComment = block instanceof RawCodeBlock raw && raw.reason() == RawCodeBlock.Reason.COMMENT;
        boolean removable = isEditableComment ? doc.isSyntaxValid() : (!isRaw && doc.canRemove(block));
        boolean isConditional = block instanceof Block.Conditional;
        boolean canAddElse = isConditional && ((Block.Conditional) block).elseBranch().isEmpty() && doc.isSyntaxValid();
        boolean canRemoveElse = isConditional && doc.canRemoveElse((Block.Conditional) block);

        int buttonsCount = (isRaw && !isEditableComment) ? 1 : (isConditional ? 3 : 2);
        int buttonsArea = buttonsCount * (ACTION_BTN_SIZE + ACTION_BTN_GAP) + 6;
        int textWidth = Math.max(widthMeasure.applyAsInt(title), widthMeasure.applyAsInt(subtitle));
        int headerWidth = clamp(HEADER_PADDING_X * 2 + textWidth + buttonsArea, MIN_BLOCK_WIDTH, MAX_BLOCK_WIDTH);
        int headerHeight = subtitle.isEmpty()
                ? Math.max(HEADER_HEIGHT, lineHeight + 12)
                : Math.max(HEADER_HEIGHT + lineHeight + 2, lineHeight * 2 + 12);
        if (isRaw) {
            RawCodeBlock raw = (RawCodeBlock) block;
            if (raw.reason() == RawCodeBlock.Reason.BOM) {
                headerHeight = RAW_MIN_HEIGHT;
            } else {
                int extraLines = Math.min(3, countLines(raw.text()) - 1);
                headerHeight = Math.max(RAW_MIN_HEIGHT + 6, (extraLines + 1) * (lineHeight + 2) + 12);
            }
        }

        Rect headerRect = new Rect(x, y, headerWidth, headerHeight);
        int btnY = y + Math.min(5, (headerHeight - ACTION_BTN_SIZE) / 2);
        int btnX = headerRect.right() - ACTION_BTN_SIZE - 5;

        Rect deleteBtn = null;
        Rect editBtn = null;
        Rect elseBtn = null;
        if (isRaw && !isEditableComment) {
            editBtn = new Rect(btnX, btnY, ACTION_BTN_SIZE, ACTION_BTN_SIZE);
        } else {
            deleteBtn = new Rect(btnX, btnY, ACTION_BTN_SIZE, ACTION_BTN_SIZE);
            btnX -= (ACTION_BTN_SIZE + ACTION_BTN_GAP);
            editBtn = new Rect(btnX, btnY, ACTION_BTN_SIZE, ACTION_BTN_SIZE);
            if (isConditional) {
                btnX -= (ACTION_BTN_SIZE + ACTION_BTN_GAP);
                elseBtn = new Rect(btnX, btnY, ACTION_BTN_SIZE, ACTION_BTN_SIZE);
            }
        }

        // Insert node placeholder first so children appear AFTER it (topmost hit = deepest child).
        int nodeSlot = nodes.size();
        nodes.add(null);

        int outerBottom = headerRect.bottom();
        int outerRight = headerRect.right();
        Rect elseBar = null;
        int spineBottomY = outerBottom;

        if (block instanceof Block.Trigger trigger) {
            int bodyStartY = headerRect.bottom() + 4;
            int bodyEndY = layoutSequence(doc, new SfmlDocument.Container(trigger, SfmlDocument.Branch.BODY),
                    trigger.body(), x + SPINE_WIDTH, bodyStartY, BLOCK_GAP_Y,
                    widthMeasure, lineHeight, labelProvider, nodes, targets, maxX);
            spineBottomY = bodyEndY + 4;
            outerBottom = spineBottomY + FOOTER_HEIGHT;
            outerRight = Math.max(outerRight, subtreeRight(nodes, nodeSlot + 1));
        } else if (block instanceof Block.Conditional cond) {
            int thenStartY = headerRect.bottom() + 4;
            int thenEndY = layoutSequence(doc, new SfmlDocument.Container(cond, SfmlDocument.Branch.THEN),
                    cond.thenBranch(), x + SPINE_WIDTH, thenStartY, BLOCK_GAP_Y,
                    widthMeasure, lineHeight, labelProvider, nodes, targets, maxX);
            int nextY = thenEndY + 4;
            if (cond.elseBranch().isPresent()) {
                elseBar = new Rect(x, nextY, Math.max(MIN_BLOCK_WIDTH, headerWidth - 10), ELSE_BAR_HEIGHT);
                int elseStartY = elseBar.bottom() + 4;
                int elseEndY = layoutSequence(doc, new SfmlDocument.Container(cond, SfmlDocument.Branch.ELSE),
                        cond.elseBranch().get(), x + SPINE_WIDTH, elseStartY, BLOCK_GAP_Y,
                        widthMeasure, lineHeight, labelProvider, nodes, targets, maxX);
                nextY = elseEndY + 4;
            }
            spineBottomY = nextY;
            outerBottom = spineBottomY + FOOTER_HEIGHT;
            outerRight = Math.max(outerRight, subtreeRight(nodes, nodeSlot + 1));
        }

        maxX[0] = Math.max(maxX[0], headerRect.right());
        Rect outerRect = new Rect(x, y, Math.max(headerRect.w(), outerRight - x), outerBottom - y);
        NodeLayout node = new NodeLayout(block, parent, index, outerRect, headerRect, editBtn, deleteBtn,
                elseBtn, elseBar, spineBottomY, title, subtitle, isRaw, removable, canAddElse, canRemoveElse);
        nodes.set(nodeSlot, node);
        return node;
    }

    private static int subtreeRight(List<NodeLayout> nodes, int fromIndex) {
        int right = 0;
        for (int i = fromIndex; i < nodes.size(); i++) {
            NodeLayout child = nodes.get(i);
            if (child != null) right = Math.max(right, child.outer().right());
        }
        return right;
    }

    private static int countLines(String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') count++;
        }
        return count;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static double screenToWorldX(double screenX, int canvasX, double panX, double zoom) {
        return (screenX - canvasX - panX) / zoom;
    }

    public static double screenToWorldY(double screenY, int canvasY, double panY, double zoom) {
        return (screenY - canvasY - panY) / zoom;
    }
}
