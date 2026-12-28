package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.sfml.Block;
import com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock;
import com.ctxsss.ultimate_factory_terminal.sfml.SfmlDocument;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/** Scrollable parameter editor side panel covering every field of the Phase 2 SFML IR. */
public final class ParameterInspector {
    private static final int HEADER_H = 24;
    private static final int FOOTER_H = 44;
    private static final int PAD = 8;
    private static final int FIELD_H = 18;
    private static final int ROW_GAP = 4;

    private static final Block.Side[] CONCRETE_SIDES = {
            Block.Side.TOP, Block.Side.BOTTOM, Block.Side.NORTH,
            Block.Side.EAST, Block.Side.SOUTH, Block.Side.WEST,
            Block.Side.LEFT, Block.Side.RIGHT, Block.Side.FRONT,
            Block.Side.BACK, Block.Side.NULL
    };

    private static final class FieldRow {
        final String label;
        final AbstractWidget widget;
        final int relY;
        final int height;
        final boolean fullWidth;
        final int relXOffset;

        FieldRow(String label, AbstractWidget widget, int relY, int height, boolean fullWidth, int relXOffset) {
            this.label = label;
            this.widget = widget;
            this.relY = relY;
            this.height = height;
            this.fullWidth = fullWidth;
            this.relXOffset = relXOffset;
        }
    }

    private static final class LimitEditor {
        final EditBox qtyBox;
        boolean qtyEach;
        final EditBox retainBox;
        boolean retainEach;
        final EditBox resourcesBox;
        int tagMode; // 0=none, 1=WITH TAG, 2=WITHOUT TAG
        final EditBox tagBox;

        LimitEditor(Font font, Block.Limit initial) {
            this.qtyBox = makeBox(font, 40, initial.quantity().map(q -> Long.toString(q.amount())).orElse(""));
            this.qtyEach = initial.quantity().map(Block.Quantity::each).orElse(false);
            this.retainBox = makeBox(font, 40, initial.retain().map(q -> Long.toString(q.amount())).orElse(""));
            this.retainEach = initial.retain().map(Block.Quantity::each).orElse(false);
            this.resourcesBox = makeBox(font, 1024, BlockFormCodec.formatResources(initial.filter().resources(), " OR "));
            if (initial.filter().tag().isPresent()) {
                Block.Tag tag = initial.filter().tag().get();
                this.tagMode = tag.without() ? 2 : 1;
                this.tagBox = makeBox(font, 256, tag.matcher());
            } else {
                this.tagMode = 0;
                this.tagBox = makeBox(font, 256, "");
            }
        }

        Block.Limit toModel(int index) {
            Optional<Block.Quantity> qty = BlockFormCodec.parseOptionalQuantity(
                    qtyBox.getValue(), qtyEach, "limit #" + (index + 1) + " quantity");
            Optional<Block.Quantity> retain = BlockFormCodec.parseOptionalQuantity(
                    retainBox.getValue(), retainEach, "limit #" + (index + 1) + " retain");
            Block.Filter filter = tagMode == 0
                    ? new Block.Filter(BlockFormCodec.parseResources(resourcesBox.getValue()), Optional.empty())
                    : BlockFormCodec.parseFilter(resourcesBox.getValue(), tagBox.getValue(), tagMode == 2);
            return new Block.Limit(qty, retain, filter);
        }
    }

    private final Font font;
    private final Runnable onClose;
    private final Consumer<Block> onApply;
    private final Consumer<Block.Conditional> onToggleElse;
    private final Runnable onReturnToNative;

    private Block target;
    private SfmlDocument document;
    private int x, y, width, height;
    private int scrollY = 0;
    private int contentHeight = 0;
    private String errorMessage = null;

    private final List<FieldRow> rows = new ArrayList<>();
    private final List<AbstractWidget> footerButtons = new ArrayList<>();
    private Button applyOrReturnBtn;
    private Button closeBtn;

    // Shared form state
    private EditBox nameBox;
    private boolean triggerPulse;
    private EditBox intervalBox;
    private Block.Unit triggerUnit = Block.Unit.TICKS;

    private Block.Direction transferDirection = Block.Direction.INPUT;
    private boolean transferEach;
    private boolean emptySlotsOnly;
    private final List<LimitEditor> limitEditors = new ArrayList<>();
    private EditBox exceptBox;

    private Block.Comparison condComparison = Block.Comparison.GE;
    private EditBox condAmountBox;
    private EditBox condResourcesBox;
    private int condTagMode = 0;
    private EditBox condTagBox;

    private EditBox labelsBox;
    private Block.Rotation rotation = Block.Rotation.NONE;
    private boolean eachSide;
    private final Set<Block.Side> selectedSides = EnumSet.noneOf(Block.Side.class);
    private EditBox slotsBox;

    private AbstractWidget focusedWidget;

    // Disk labels & VSCode-style autocomplete state
    private List<String> availableLabels = List.of();
    private boolean suppressAutoComplete = false;
    private boolean suggestionOpen = false;
    private List<String> suggestions = List.of();
    private int suggestionIndex = 0;
    private int suggestionScroll = 0;
    private int screenWidth = 800;
    private int screenHeight = 600;
    private int popupX, popupY, popupW, popupH;
    private static final int MAX_VISIBLE_SUGGESTIONS = 6;
    private static final int SUGGESTION_ROW_H = 14;
    private static final int SUGGESTION_HINT_H = 12;

    public ParameterInspector(Font font, Runnable onClose, Consumer<Block> onApply,
                              Consumer<Block.Conditional> onToggleElse, Runnable onReturnToNative) {
        this.font = font;
        this.onClose = onClose;
        this.onApply = onApply;
        this.onToggleElse = onToggleElse;
        this.onReturnToNative = onReturnToNative;
    }

    public boolean isOpen() { return target != null; }
    public Block target() { return target; }
    public void setAvailableLabels(List<String> labels) {
        this.availableLabels = labels == null ? List.of() : List.copyOf(labels);
        if (suggestionOpen) {
            updateSuggestions(false);
        }
    }

    public void setScreenBounds(int screenWidth, int screenHeight) {
        this.screenWidth = Math.max(100, screenWidth);
        this.screenHeight = Math.max(100, screenHeight);
        if (suggestionOpen) {
            computePopupBounds();
        }
    }

    /** Insert or complete a label clicked in the Disk Label Table. Returns true if applied. */
    public boolean insertLabelFromTable(String label) {
        if (!isOpen() || labelsBox == null || label == null || label.isEmpty()) return false;
        suppressAutoComplete = true;
        try {
            LabelAutoComplete.Replacement rep = focusedWidget == labelsBox
                    ? LabelAutoComplete.applyCompletion(labelsBox.getValue(), labelsBox.getCursorPosition(), label)
                    : LabelAutoComplete.appendLabel(labelsBox.getValue(), label);
            labelsBox.setValue(rep.newText());
            labelsBox.setCursorPosition(rep.newCursor());
            labelsBox.setHighlightPos(rep.newCursor());
        } finally {
            suppressAutoComplete = false;
        }
        closeSuggestions();
        setFocus(labelsBox);
        return true;
    }

    public boolean isSuggestionOpen() {
        return isOpen() && suggestionOpen && !suggestions.isEmpty();
    }

    public void closeSuggestions() {
        suggestionOpen = false;
        suggestions = List.of();
        suggestionIndex = 0;
        suggestionScroll = 0;
    }

    public boolean contains(double mx, double my) {
        if (!isOpen()) return false;
        if (mx >= x && mx < x + width && my >= y && my < y + height) return true;
        return isSuggestionOpen() && mx >= popupX && mx < popupX + popupW && my >= popupY && my < popupY + popupH;
    }
    public boolean hasFocusedInput() {
        return focusedWidget instanceof EditBox box && box.isFocused();
    }

    public void setError(String error) {
        this.errorMessage = error;
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        layoutFooter();
        if (isOpen()) {
            rebuildWidgets(false);
        }
    }

    public void open(SfmlDocument document, Block target) {
        this.document = document;
        this.target = target;
        this.errorMessage = null;
        this.scrollY = 0;
        this.focusedWidget = null;
        closeSuggestions();
        loadFromModel(target);
        rebuildWidgets(true);
    }

    public void refreshDocument(SfmlDocument document, Block updatedTarget) {
        this.document = document;
        this.target = updatedTarget;
        this.errorMessage = null;
        closeSuggestions();
        if (updatedTarget != null) {
            loadFromModel(updatedTarget);
            rebuildWidgets(false);
        }
    }

    public void close() {
        this.target = null;
        this.document = null;
        this.errorMessage = null;
        this.focusedWidget = null;
        this.labelsBox = null;
        closeSuggestions();
        this.rows.clear();
        this.footerButtons.clear();
    }

    private void loadFromModel(Block block) {
        suppressAutoComplete = true;
        try {
            loadFromModelInner(block);
        } finally {
            suppressAutoComplete = false;
        }
    }

    private void loadFromModelInner(Block block) {
        limitEditors.clear();
        selectedSides.clear();
        eachSide = false;
        rotation = Block.Rotation.NONE;
        labelsBox = null;
        switch (block) {
            case Block.Name name -> {
                nameBox = makeBox(font, 512, name.value());
            }
            case Block.Trigger trigger -> {
                if (trigger.event() instanceof Block.Timer timer) {
                    triggerPulse = false;
                    intervalBox = makeBox(font, 16, Integer.toString(timer.interval()));
                    triggerUnit = timer.unit();
                } else {
                    triggerPulse = true;
                    intervalBox = makeBox(font, 16, "20");
                    triggerUnit = Block.Unit.TICKS;
                }
            }
            case Block.Transfer io -> {
                transferDirection = io.direction();
                transferEach = io.each();
                emptySlotsOnly = io.emptySlotsOnly();
                for (Block.Limit limit : io.limits()) {
                    limitEditors.add(new LimitEditor(font, limit));
                }
                exceptBox = makeBox(font, 1024, BlockFormCodec.formatResources(io.except(), ", "));
                loadAccess(io.access());
            }
            case Block.Conditional cond -> {
                Block.Has has = cond.condition();
                condComparison = has.comparison();
                condAmountBox = makeBox(font, 32, Long.toString(has.amount()));
                condResourcesBox = makeBox(font, 1024, BlockFormCodec.formatResources(has.filter().resources(), " OR "));
                if (has.filter().tag().isPresent()) {
                    Block.Tag tag = has.filter().tag().get();
                    condTagMode = tag.without() ? 2 : 1;
                    condTagBox = makeBox(font, 256, tag.matcher());
                } else {
                    condTagMode = 0;
                    condTagBox = makeBox(font, 256, "");
                }
                exceptBox = makeBox(font, 1024, BlockFormCodec.formatResources(has.except(), ", "));
                loadAccess(has.access());
            }
            case Block.Forget forget -> {
                labelsBox = makeLabelBox(font, 1024, BlockFormCodec.formatLabels(forget.labels()));
            }
            case RawCodeBlock ignored -> {
                // Read-only view.
            }
        }
    }

    private void loadAccess(Block.Access access) {
        labelsBox = makeLabelBox(font, 1024, BlockFormCodec.formatLabels(access.labels()));
        rotation = access.rotation();
        if (access.sides().size() == 1 && access.sides().getFirst() == Block.Side.EACH) {
            eachSide = true;
        } else {
            selectedSides.addAll(access.sides());
        }
        slotsBox = makeBox(font, 256, BlockFormCodec.formatSlots(access.slots()));
    }

    private EditBox makeLabelBox(Font font, int maxLen, String value) {
        EditBox box = makeBox(font, maxLen, value);
        box.setResponder(text -> {
            if (suppressAutoComplete) return;
            if (focusedWidget == box) {
                updateSuggestions(false);
            }
        });
        return box;
    }

    private void updateSuggestions(boolean allowEmpty) {
        if (labelsBox == null || focusedWidget != labelsBox || availableLabels.isEmpty()) {
            closeSuggestions();
            return;
        }
        LabelAutoComplete.TokenSpan token = LabelAutoComplete.extractTokenAtCursor(
                labelsBox.getValue(), labelsBox.getCursorPosition());
        List<String> matches = LabelAutoComplete.suggest(availableLabels, token.query(), allowEmpty, !allowEmpty);
        if (matches.isEmpty()) {
            closeSuggestions();
            return;
        }
        this.suggestions = matches;
        this.suggestionIndex = Math.max(0, Math.min(suggestionIndex, matches.size() - 1));
        this.suggestionScroll = 0;
        this.suggestionOpen = true;
        computePopupBounds();
    }

    private void acceptSuggestion(String chosen) {
        if (labelsBox == null || chosen == null) return;
        suppressAutoComplete = true;
        try {
            LabelAutoComplete.Replacement rep = LabelAutoComplete.applyCompletion(
                    labelsBox.getValue(), labelsBox.getCursorPosition(), chosen);
            labelsBox.setValue(rep.newText());
            labelsBox.setCursorPosition(rep.newCursor());
            labelsBox.setHighlightPos(rep.newCursor());
        } finally {
            suppressAutoComplete = false;
        }
        closeSuggestions();
    }

    private void ensureSuggestionVisible() {
        int visible = Math.min(MAX_VISIBLE_SUGGESTIONS, suggestions.size());
        if (suggestionIndex < suggestionScroll) {
            suggestionScroll = suggestionIndex;
        } else if (suggestionIndex >= suggestionScroll + visible) {
            suggestionScroll = suggestionIndex - visible + 1;
        }
        int maxScroll = Math.max(0, suggestions.size() - visible);
        suggestionScroll = Math.max(0, Math.min(suggestionScroll, maxScroll));
    }

    private void computePopupBounds() {
        if (labelsBox == null || suggestions.isEmpty()) {
            popupW = 0;
            popupH = 0;
            return;
        }
        int maxTextW = 100;
        for (String item : suggestions) {
            maxTextW = Math.max(maxTextW, font.width(item) + 16);
        }
        int hintW = font.width(Component.translatable("uft.autocomplete.hint")) + 10;
        popupW = Math.min(Math.max(labelsBox.getWidth(), Math.max(maxTextW, hintW)), Math.max(120, screenWidth - 8));
        int visible = Math.min(MAX_VISIBLE_SUGGESTIONS, suggestions.size());
        popupH = visible * SUGGESTION_ROW_H + SUGGESTION_HINT_H + 4;

        popupX = Math.max(2, Math.min(labelsBox.getX(), screenWidth - popupW - 2));
        int belowY = labelsBox.getY() + labelsBox.getHeight() + 1;
        if (belowY + popupH <= screenHeight - 2) {
            popupY = belowY;
        } else {
            int aboveY = labelsBox.getY() - popupH - 1;
            popupY = aboveY >= 2 ? aboveY : Math.max(2, screenHeight - popupH - 2);
        }
    }

    private void layoutFooter() {
        footerButtons.clear();
        if (!isOpen()) return;
        int btnW = (width - PAD * 3) / 2;
        int btnY = y + height - 24;
        if (target instanceof RawCodeBlock) {
            applyOrReturnBtn = Button.builder(Component.translatable("uft.button.back_to_native"),
                    btn -> onReturnToNative.run()).bounds(x + PAD, btnY, btnW, 18).build();
        } else {
            applyOrReturnBtn = Button.builder(Component.translatable("uft.button.apply"),
                    btn -> submit()).bounds(x + PAD, btnY, btnW, 18).build();
        }
        closeBtn = Button.builder(Component.translatable("uft.button.close"),
                btn -> onClose.run()).bounds(x + PAD * 2 + btnW, btnY, btnW, 18).build();
        footerButtons.add(applyOrReturnBtn);
        footerButtons.add(closeBtn);
    }

    private void rebuildWidgets(boolean resetScroll) {
        rows.clear();
        layoutFooter();
        if (!isOpen()) return;
        if (resetScroll) scrollY = 0;

        int innerW = Math.max(80, width - PAD * 2 - 6);
        int cursorY = PAD;

        switch (target) {
            case Block.Name ignored -> {
                cursorY = addLabeledField("uft.field.name", nameBox, cursorY, innerW);
            }
            case Block.Trigger ignored -> {
                Component modeLabel = Component.translatable(triggerPulse
                        ? "uft.field.trigger.mode_pulse" : "uft.field.trigger.mode_timer");
                Button modeBtn = Button.builder(modeLabel, btn -> {
                    triggerPulse = !triggerPulse;
                    rebuildWidgets(false);
                }).bounds(0, 0, innerW, FIELD_H).build();
                cursorY = addLabeledField("uft.field.trigger.mode", modeBtn, cursorY, innerW);

                if (!triggerPulse) {
                    cursorY = addLabeledField("uft.field.trigger.interval", intervalBox, cursorY, innerW);
                    Component unitLabel = Component.translatable(triggerUnit == Block.Unit.SECONDS
                            ? "uft.unit.seconds" : "uft.unit.ticks");
                    Button unitBtn = Button.builder(unitLabel, btn -> {
                        triggerUnit = triggerUnit == Block.Unit.TICKS ? Block.Unit.SECONDS : Block.Unit.TICKS;
                        rebuildWidgets(false);
                    }).bounds(0, 0, innerW, FIELD_H).build();
                    cursorY = addLabeledField("uft.field.trigger.unit", unitBtn, cursorY, innerW);
                }
            }
            case Block.Transfer ignored -> {
                Button dirBtn = Button.builder(Component.literal(transferDirection.name()), btn -> {
                    transferDirection = transferDirection == Block.Direction.INPUT
                            ? Block.Direction.OUTPUT : Block.Direction.INPUT;
                    if (transferDirection == Block.Direction.INPUT) emptySlotsOnly = false;
                    rebuildWidgets(false);
                }).bounds(0, 0, innerW, FIELD_H).build();
                cursorY = addLabeledField("uft.field.direction", dirBtn, cursorY, innerW);

                Button eachBtn = toggleButton("uft.field.each_label", transferEach, () -> {
                    transferEach = !transferEach;
                    rebuildWidgets(false);
                }, innerW);
                cursorY = addRow(null, eachBtn, cursorY, FIELD_H, true, 0);

                if (transferDirection == Block.Direction.OUTPUT) {
                    Button emptyBtn = toggleButton("uft.field.empty_slots_in", emptySlotsOnly, () -> {
                        emptySlotsOnly = !emptySlotsOnly;
                        rebuildWidgets(false);
                    }, innerW);
                    cursorY = addRow(null, emptyBtn, cursorY, FIELD_H, true, 0);
                }

                cursorY += 4;
                Button addLimitBtn = Button.builder(Component.translatable("uft.button.add_limit"), btn -> {
                    limitEditors.add(new LimitEditor(font,
                            new Block.Limit(Optional.of(new Block.Quantity(64, false)), Optional.empty(), Block.Filter.ANY)));
                    rebuildWidgets(false);
                }).bounds(0, 0, innerW, FIELD_H).build();
                cursorY = addLabeledField("uft.field.limits", addLimitBtn, cursorY, innerW);

                for (int i = 0; i < limitEditors.size(); i++) {
                    final int idx = i;
                    LimitEditor ed = limitEditors.get(i);
                    Button removeBtn = Button.builder(
                            Component.translatable("uft.button.remove_limit", idx + 1),
                            btn -> {
                                limitEditors.remove(idx);
                                rebuildWidgets(false);
                            }).bounds(0, 0, innerW, 16).build();
                    cursorY = addRow(null, removeBtn, cursorY, 16, true, 0);

                    int half = (innerW - 4) / 2;
                    ed.qtyBox.setWidth(half);
                    Button qtyEachBtn = toggleButton("uft.field.qty_each", ed.qtyEach, () -> {
                        ed.qtyEach = !ed.qtyEach;
                        rebuildWidgets(false);
                    }, half);
                    cursorY = addPair("uft.field.quantity", ed.qtyBox, qtyEachBtn, cursorY, half);

                    ed.retainBox.setWidth(half);
                    Button retainEachBtn = toggleButton("uft.field.qty_each", ed.retainEach, () -> {
                        ed.retainEach = !ed.retainEach;
                        rebuildWidgets(false);
                    }, half);
                    cursorY = addPair("uft.field.retain", ed.retainBox, retainEachBtn, cursorY, half);

                    cursorY = addLabeledField("uft.field.resources", ed.resourcesBox, cursorY, innerW);

                    Button tagModeBtn = Button.builder(tagModeLabel(ed.tagMode), btn -> {
                        ed.tagMode = (ed.tagMode + 1) % 3;
                        rebuildWidgets(false);
                    }).bounds(0, 0, innerW, 16).build();
                    cursorY = addLabeledField("uft.field.tag_mode", tagModeBtn, cursorY, innerW);
                    if (ed.tagMode != 0) {
                        cursorY = addLabeledField("uft.field.tag_matcher", ed.tagBox, cursorY, innerW);
                    }
                    cursorY += 4;
                }

                cursorY = addLabeledField("uft.field.except", exceptBox, cursorY, innerW);
                cursorY += 4;
                cursorY = addAccessFields(cursorY, innerW);
            }
            case Block.Conditional cond -> {
                cursorY = addAccessFields(cursorY, innerW);
                cursorY += 4;
                int half = (innerW - 4) / 2;
                Button cmpBtn = Button.builder(Component.literal("HAS " + condComparison.symbol()), btn -> {
                    Block.Comparison[] values = Block.Comparison.values();
                    condComparison = values[(condComparison.ordinal() + 1) % values.length];
                    rebuildWidgets(false);
                }).bounds(0, 0, half, FIELD_H).build();
                condAmountBox.setWidth(half);
                cursorY = addPair("uft.field.condition", cmpBtn, condAmountBox, cursorY, half);

                cursorY = addLabeledField("uft.field.resources", condResourcesBox, cursorY, innerW);
                Button tagModeBtn = Button.builder(tagModeLabel(condTagMode), btn -> {
                    condTagMode = (condTagMode + 1) % 3;
                    rebuildWidgets(false);
                }).bounds(0, 0, innerW, 16).build();
                cursorY = addLabeledField("uft.field.tag_mode", tagModeBtn, cursorY, innerW);
                if (condTagMode != 0) {
                    cursorY = addLabeledField("uft.field.tag_matcher", condTagBox, cursorY, innerW);
                }
                cursorY = addLabeledField("uft.field.except", exceptBox, cursorY, innerW);
                cursorY += 4;

                boolean hasElse = cond.elseBranch().isPresent();
                boolean canRemoveElse = document != null && document.canRemoveElse(cond);
                Button elseBtn = Button.builder(Component.translatable(hasElse
                                ? "uft.button.remove_else" : "uft.button.add_else"),
                        btn -> onToggleElse.accept(cond))
                        .bounds(0, 0, innerW, FIELD_H).build();
                elseBtn.active = !hasElse || canRemoveElse;
                cursorY = addRow(hasElse && !canRemoveElse
                        ? Component.translatable("uft.hint.else_locked").getString() : null,
                        elseBtn, cursorY, FIELD_H, true, 0);
            }
            case Block.Forget ignored -> {
                cursorY = addLabeledField("uft.field.forget_labels", labelsBox, cursorY, innerW);
            }
            case RawCodeBlock ignored -> {
                // Rendered directly in render() as wrapped read-only text.
                cursorY += 120;
            }
        }

        contentHeight = cursorY + PAD;
        clampScroll();
        positionRows();
    }

    private int addAccessFields(int cursorY, int innerW) {
        cursorY = addLabeledField("uft.field.labels", labelsBox, cursorY, innerW);

        Component rrLabel = Component.translatable(switch (rotation) {
            case NONE -> "uft.rotation.none";
            case LABEL -> "uft.rotation.label";
            case BLOCK -> "uft.rotation.block";
        });
        Button rrBtn = Button.builder(rrLabel, btn -> {
            Block.Rotation[] all = Block.Rotation.values();
            rotation = all[(rotation.ordinal() + 1) % all.length];
            rebuildWidgets(false);
        }).bounds(0, 0, innerW, 16).build();
        cursorY = addLabeledField("uft.field.rotation", rrBtn, cursorY, innerW);

        Button eachSideBtn = toggleButton("uft.field.each_side", eachSide, () -> {
            eachSide = !eachSide;
            if (eachSide) selectedSides.clear();
            rebuildWidgets(false);
        }, innerW);
        cursorY = addLabeledField("uft.field.sides", eachSideBtn, cursorY, innerW);

        if (!eachSide) {
            int cols = 3;
            int gap = 2;
            int chipW = Math.max(36, (innerW - gap * (cols - 1)) / cols);
            for (int i = 0; i < CONCRETE_SIDES.length; i++) {
                Block.Side side = CONCRETE_SIDES[i];
                int col = i % cols;
                int row = i / cols;
                boolean on = selectedSides.contains(side);
                Button chip = Button.builder(Component.literal((on ? "● " : "") + side.name()), btn -> {
                    if (selectedSides.contains(side)) selectedSides.remove(side);
                    else selectedSides.add(side);
                    rebuildWidgets(false);
                }).bounds(0, 0, chipW, 15).build();
                rows.add(new FieldRow(null, chip, cursorY + row * 17, 15, false, col * (chipW + gap)));
            }
            cursorY += ((CONCRETE_SIDES.length + cols - 1) / cols) * 17 + ROW_GAP;
        }

        cursorY = addLabeledField("uft.field.slots", slotsBox, cursorY, innerW);
        return cursorY;
    }

    private int addLabeledField(String labelKey, AbstractWidget widget, int cursorY, int innerW) {
        widget.setWidth(innerW);
        return addRow(Component.translatable(labelKey).getString(), widget, cursorY, widget.getHeight(), true, 0);
    }

    private int addRow(String label, AbstractWidget widget, int cursorY, int widgetH, boolean fullWidth, int relX) {
        if (label != null) cursorY += font.lineHeight + 2;
        rows.add(new FieldRow(label, widget, cursorY, widgetH, fullWidth, relX));
        return cursorY + widgetH + ROW_GAP;
    }

    private int addPair(String labelKey, AbstractWidget left, AbstractWidget right, int cursorY, int halfWidth) {
        cursorY += font.lineHeight + 2;
        left.setWidth(halfWidth);
        right.setWidth(halfWidth);
        rows.add(new FieldRow(Component.translatable(labelKey).getString(), left, cursorY, FIELD_H, false, 0));
        rows.add(new FieldRow(null, right, cursorY, FIELD_H, false, halfWidth + 4));
        return cursorY + FIELD_H + ROW_GAP;
    }

    private Button toggleButton(String labelKey, boolean active, Runnable toggle, int width) {
        String mark = active ? "☑ " : "☐ ";
        return Button.builder(Component.literal(mark).append(Component.translatable(labelKey)),
                btn -> toggle.run()).bounds(0, 0, width, 16).build();
    }

    private static Component tagModeLabel(int mode) {
        return Component.translatable(switch (mode) {
            case 1 -> "uft.tag.with";
            case 2 -> "uft.tag.without";
            default -> "uft.tag.none";
        });
    }

    private static EditBox makeBox(Font font, int maxLen, String value) {
        EditBox box = new EditBox(font, 0, 0, 120, FIELD_H, Component.empty());
        box.setMaxLength(maxLen);
        box.setValue(value);
        return box;
    }

    private void positionRows() {
        int contentTop = y + HEADER_H - scrollY;
        int baseX = x + PAD;
        int innerW = Math.max(80, width - PAD * 2 - 6);
        for (FieldRow row : rows) {
            row.widget.setX(baseX + row.relXOffset);
            row.widget.setY(contentTop + row.relY);
            if (row.fullWidth) row.widget.setWidth(innerW);
        }
    }

    private void clampScroll() {
        int viewH = Math.max(1, height - HEADER_H - FOOTER_H);
        int maxScroll = Math.max(0, contentHeight - viewH);
        scrollY = Math.max(0, Math.min(scrollY, maxScroll));
    }

    private void submit() {
        try {
            Block replacement = buildReplacement();
            errorMessage = null;
            onApply.accept(replacement);
        } catch (IllegalArgumentException ex) {
            errorMessage = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        }
    }

    private Block buildReplacement() {
        return switch (target) {
            case Block.Name ignored -> {
                String value = nameBox.getValue();
                if (value.isEmpty()) throw new IllegalArgumentException(Component.translatable("uft.error.empty_name").getString());
                yield new Block.Name(value);
            }
            case Block.Trigger trigger -> {
                Block.Event event = triggerPulse
                        ? Block.Pulse.REDSTONE
                        : new Block.Timer(BlockFormCodec.parseNonNegativeInt(intervalBox.getValue(), "interval"), triggerUnit);
                yield new Block.Trigger(event, trigger.body());
            }
            case Block.Transfer ignored -> {
                List<Block.Limit> limits = new ArrayList<>();
                for (int i = 0; i < limitEditors.size(); i++) {
                    limits.add(limitEditors.get(i).toModel(i));
                }
                List<String> except = BlockFormCodec.parseResources(exceptBox.getValue());
                Block.Access access = buildAccess();
                yield new Block.Transfer(transferDirection, limits, except, transferEach, emptySlotsOnly, access);
            }
            case Block.Conditional cond -> {
                long amount = BlockFormCodec.parseNonNegativeLong(condAmountBox.getValue(), "threshold");
                Block.Filter filter = condTagMode == 0
                        ? new Block.Filter(BlockFormCodec.parseResources(condResourcesBox.getValue()), Optional.empty())
                        : BlockFormCodec.parseFilter(condResourcesBox.getValue(), condTagBox.getValue(), condTagMode == 2);
                List<String> except = BlockFormCodec.parseResources(exceptBox.getValue());
                Block.Has has = new Block.Has(buildAccess(), condComparison, amount, filter, except);
                yield new Block.Conditional(has, cond.thenBranch(), cond.elseBranch());
            }
            case Block.Forget ignored -> new Block.Forget(BlockFormCodec.parseLabels(labelsBox.getValue(), true));
            case RawCodeBlock ignored -> throw new IllegalArgumentException("Raw code blocks are read-only");
        };
    }

    private Block.Access buildAccess() {
        List<String> labels = BlockFormCodec.parseLabels(labelsBox.getValue(), false);
        List<Block.Side> sides = eachSide
                ? List.of(Block.Side.EACH)
                : List.copyOf(selectedSides);
        List<Block.Slots> slots = BlockFormCodec.parseSlots(slotsBox.getValue());
        return new Block.Access(labels, rotation, sides, slots);
    }

    public void render(GuiGraphics graphics, int mx, int my, float partialTick) {
        if (!isOpen()) return;
        positionRows();

        // Solid dark inspector backdrop so underlying canvas never bleeds through.
        graphics.fill(x, y, x + width, y + height, 0xF51A1E25);
        graphics.renderOutline(x, y, width, height, 0xFF4B5563);

        // Header
        graphics.fill(x + 1, y + 1, x + width - 1, y + HEADER_H, 0xFF252B36);
        String headerKey = target instanceof RawCodeBlock ? "uft.inspector.raw_title" : "uft.inspector.title";
        graphics.drawString(font, Component.translatable(headerKey), x + PAD, y + 8, 0xFFE5E7EB, false);

        // Scrollable content clipped inside scissor
        int bodyTop = y + HEADER_H;
        int bodyBottom = y + height - FOOTER_H;
        graphics.enableScissor(x + 1, bodyTop, x + width - 1, bodyBottom);

        if (target instanceof RawCodeBlock raw) {
            int tx = x + PAD;
            int ty = bodyTop + 6 - scrollY;
            graphics.drawString(font, Component.translatable("uft.inspector.raw_hint"), tx, ty, 0xFFFFAB91, false);
            ty += font.lineHeight + 6;
            for (String line : raw.text().replace("\r", "").split("\n", -1)) {
                graphics.drawString(font, BlockDisplayFormatter.truncate(line, Math.max(16, (width - PAD * 2) / 6)),
                        tx, ty, 0xFFD1D5DB, false);
                ty += font.lineHeight + 2;
            }
            contentHeight = (ty + scrollY - bodyTop) + 12;
        } else {
            int contentTop = bodyTop - scrollY;
            for (FieldRow row : rows) {
                if (row.label != null) {
                    graphics.drawString(font, row.label, x + PAD, contentTop + row.relY - font.lineHeight - 1,
                            0xFFCBD5E1, false);
                }
                row.widget.render(graphics, mx, my, partialTick);
            }
        }
        graphics.disableScissor();

        // Scrollbar indicator if overflowing
        int viewH = Math.max(1, bodyBottom - bodyTop);
        if (contentHeight > viewH) {
            int barH = Math.max(16, (int) ((double) viewH * viewH / contentHeight));
            int maxScroll = contentHeight - viewH;
            int barY = bodyTop + (int) ((double) scrollY / maxScroll * (viewH - barH));
            graphics.fill(x + width - 5, bodyTop, x + width - 2, bodyBottom, 0xFF11141A);
            graphics.fill(x + width - 5, barY, x + width - 2, barY + barH, 0xFF6B7280);
        }

        // Footer divider, error banner & pinned buttons
        graphics.fill(x + 1, bodyBottom, x + width - 1, y + height - 1, 0xFF20252E);
        graphics.fill(x + 1, bodyBottom, x + width - 1, bodyBottom + 1, 0xFF374151);
        if (errorMessage != null && !errorMessage.isEmpty()) {
            String clipped = font.plainSubstrByWidth(errorMessage, Math.max(40, width - PAD * 2));
            graphics.drawString(font, clipped, x + PAD, bodyBottom + 5, 0xFFFF6B6B, false);
        }
        for (AbstractWidget btn : footerButtons) {
            btn.render(graphics, mx, my, partialTick);
        }

        // Render VSCode-style autocomplete popup on top (outside scissor clip)
        if (isSuggestionOpen()) {
            renderSuggestionPopup(graphics, mx, my);
        }
    }

    private void renderSuggestionPopup(GuiGraphics graphics, int mx, int my) {
        computePopupBounds();
        graphics.fill(popupX, popupY, popupX + popupW, popupY + popupH, 0xFA1B2029);
        graphics.renderOutline(popupX, popupY, popupW, popupH, 0xFF3B82F6);

        int visible = Math.min(MAX_VISIBLE_SUGGESTIONS, suggestions.size());
        int rowY = popupY + 2;
        for (int i = 0; i < visible; i++) {
            int idx = suggestionScroll + i;
            if (idx >= suggestions.size()) break;
            String item = suggestions.get(idx);
            boolean hovered = mx >= popupX + 1 && mx < popupX + popupW - 1
                    && my >= rowY && my < rowY + SUGGESTION_ROW_H;
            boolean selected = idx == suggestionIndex;
            if (selected) {
                graphics.fill(popupX + 1, rowY, popupX + popupW - 1, rowY + SUGGESTION_ROW_H, 0xFF2563EB);
            } else if (hovered) {
                graphics.fill(popupX + 1, rowY, popupX + popupW - 1, rowY + SUGGESTION_ROW_H, 0xFF2B3445);
            }
            String clipped = font.plainSubstrByWidth(item, Math.max(40, popupW - 10));
            graphics.drawString(font, clipped, popupX + 5, rowY + 3, selected ? 0xFFFFFFFF : 0xFFE5E7EB, false);
            rowY += SUGGESTION_ROW_H;
        }

        // Subtle footer hint
        int hintY = popupY + popupH - SUGGESTION_HINT_H;
        graphics.fill(popupX + 1, hintY - 1, popupX + popupW - 1, popupY + popupH - 1, 0xFF141820);
        String hint = font.plainSubstrByWidth(Component.translatable("uft.autocomplete.hint").getString(),
                Math.max(40, popupW - 8));
        graphics.drawString(font, hint, popupX + 4, hintY + 1, 0xFF94A3B8, false);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!isOpen()) return false;
        // Autocomplete popup takes priority even if it extends outside inspector bounds.
        if (isSuggestionOpen() && button == 0
                && mx >= popupX && mx < popupX + popupW && my >= popupY && my < popupY + popupH) {
            int visible = Math.min(MAX_VISIBLE_SUGGESTIONS, suggestions.size());
            int relY = (int) my - (popupY + 2);
            int row = relY / SUGGESTION_ROW_H;
            if (relY >= 0 && row >= 0 && row < visible) {
                int idx = suggestionScroll + row;
                if (idx >= 0 && idx < suggestions.size()) {
                    acceptSuggestion(suggestions.get(idx));
                    return true;
                }
            }
            return true;
        }
        if (!contains(mx, my)) {
            clearFocus();
            return false;
        }
        for (AbstractWidget btn : footerButtons) {
            if (btn.mouseClicked(mx, my, button)) {
                clearFocus();
                return true;
            }
        }
        int bodyTop = y + HEADER_H;
        int bodyBottom = y + height - FOOTER_H;
        if (my >= bodyTop && my < bodyBottom) {
            for (FieldRow row : rows) {
                if (row.widget.mouseClicked(mx, my, button)) {
                    setFocus(row.widget);
                    return true;
                }
            }
        }
        clearFocus();
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (isSuggestionOpen() && mx >= popupX && mx < popupX + popupW && my >= popupY && my < popupY + popupH) {
            int visible = Math.min(MAX_VISIBLE_SUGGESTIONS, suggestions.size());
            int maxScroll = Math.max(0, suggestions.size() - visible);
            suggestionScroll = Math.max(0, Math.min(maxScroll, suggestionScroll - (deltaY > 0 ? 1 : -1)));
            return true;
        }
        if (!contains(mx, my)) return false;
        closeSuggestions();
        scrollY -= (int) Math.round(deltaY * 18);
        clampScroll();
        positionRows();
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isOpen() || focusedWidget == null) return false;
        if (focusedWidget == labelsBox) {
            if (isSuggestionOpen()) {
                if (keyCode == GLFW.GLFW_KEY_UP) {
                    suggestionIndex = (suggestionIndex - 1 + suggestions.size()) % suggestions.size();
                    ensureSuggestionVisible();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_DOWN) {
                    suggestionIndex = (suggestionIndex + 1) % suggestions.size();
                    ensureSuggestionVisible();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    acceptSuggestion(suggestions.get(suggestionIndex));
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    closeSuggestions();
                    return true;
                }
            } else if (keyCode == GLFW.GLFW_KEY_SPACE && Screen.hasControlDown()) {
                updateSuggestions(true);
                return true;
            }
        }
        boolean handled = focusedWidget.keyPressed(keyCode, scanCode, modifiers);
        if (focusedWidget == labelsBox && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT
                || keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END)) {
            updateSuggestions(false);
        }
        return handled;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!isOpen() || focusedWidget == null) return false;
        if (focusedWidget == labelsBox && Screen.hasControlDown() && codePoint == ' ') {
            return true;
        }
        return focusedWidget.charTyped(codePoint, modifiers);
    }

    public void clearFocus() {
        closeSuggestions();
        if (focusedWidget != null) {
            focusedWidget.setFocused(false);
            focusedWidget = null;
        }
    }

    private void setFocus(AbstractWidget next) {
        if (focusedWidget != null && focusedWidget != next) {
            focusedWidget.setFocused(false);
            if (focusedWidget == labelsBox) {
                closeSuggestions();
            }
        }
        focusedWidget = next;
        focusedWidget.setFocused(true);
    }
}
