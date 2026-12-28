package com.ctxsss.ultimate_factory_terminal.client.editor;

import com.ctxsss.ultimate_factory_terminal.config.UftServerConfig;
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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Scrollable parameter editor side panel with limit selector and unified VSCode-style autocomplete. */
public final class ParameterInspector {
    private static final int HEADER_H = 24;
    private static final int FOOTER_H = 44;
    private static final int PAD = 8;
    private static final int FIELD_H = 18;
    private static final int ROW_GAP = 4;
    private static final int MAX_VISIBLE_SUGGESTIONS = 6;
    private static final int SUGGESTION_ROW_H = 14;
    private static final int SUGGESTION_HINT_H = 12;

    private enum SuggestionMode { LABEL, RESOURCE, TAG }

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

    private final class LimitEditor {
        final EditBox qtyBox;
        boolean qtyEach;
        final EditBox retainBox;
        boolean retainEach;
        final EditBox resourcesBox;
        int tagMode; // 0=none, 1=WITH TAG, 2=WITHOUT TAG
        final EditBox tagBox;

        LimitEditor(Font font) {
            this.qtyBox = makeBox(font, 40, "");
            this.qtyEach = false;
            this.retainBox = makeBox(font, 40, "");
            this.retainEach = false;
            this.resourcesBox = makeSuggestBox(font, 1024, "", SuggestionMode.RESOURCE);
            this.tagMode = 0;
            this.tagBox = makeSuggestBox(font, 256, "", SuggestionMode.TAG);
        }

        LimitEditor(Font font, Block.Limit initial) {
            this.qtyBox = makeBox(font, 40, initial.quantity().map(q -> Long.toString(q.amount())).orElse(""));
            this.qtyEach = initial.quantity().map(Block.Quantity::each).orElse(false);
            this.retainBox = makeBox(font, 40, initial.retain().map(q -> Long.toString(q.amount())).orElse(""));
            this.retainEach = initial.retain().map(Block.Quantity::each).orElse(false);
            this.resourcesBox = makeSuggestBox(font, 1024,
                    BlockFormCodec.formatResources(initial.filter().resources(), " OR "), SuggestionMode.RESOURCE);
            if (initial.filter().tag().isPresent()) {
                Block.Tag tag = initial.filter().tag().get();
                this.tagMode = tag.without() ? 2 : 1;
                this.tagBox = makeSuggestBox(font, 256, tag.matcher(), SuggestionMode.TAG);
            } else {
                this.tagMode = 0;
                this.tagBox = makeSuggestBox(font, 256, "", SuggestionMode.TAG);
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

        String summary() {
            StringJoiner j = new StringJoiner(" ");
            String q = qtyBox.getValue().trim();
            if (!q.isEmpty()) j.add(q + (qtyEach ? " EACH" : ""));
            String r = retainBox.getValue().trim();
            if (!r.isEmpty()) j.add("RETAIN " + r + (retainEach ? " EACH" : ""));
            String res = resourcesBox.getValue().trim();
            if (!res.isEmpty()) j.add(BlockDisplayFormatter.truncate(res, 22));
            if (tagMode != 0 && !tagBox.getValue().trim().isEmpty()) {
                j.add((tagMode == 2 ? "WITHOUT TAG " : "WITH TAG ") + BlockDisplayFormatter.truncate(tagBox.getValue().trim(), 16));
            }
            String out = j.toString();
            return out.isEmpty() ? Component.translatable("uft.limit.empty_summary").getString() : out;
        }
    }

    private final Font font;
    private final Runnable onClose;
    private final Consumer<Block> onApply;
    private final Consumer<String> onApplyComment;
    private final Consumer<RawCodeBlock> onDeleteComment;
    private final BiConsumer<Block, Integer> onDuplicate;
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
    private final Map<EditBox, SuggestionMode> suggestModes = new IdentityHashMap<>();
    private Button applyOrReturnBtn;
    private Button closeBtn;

    // Shared form state
    private EditBox nameBox;
    private EditBox commentBox;
    private boolean triggerPulse;
    private EditBox intervalBox;
    private EditBox offsetBox;
    private EditBox duplicateCountBox;
    private Block.Unit triggerUnit = Block.Unit.TICKS;

    private Block.Direction transferDirection = Block.Direction.INPUT;
    private boolean transferEach;
    private boolean emptySlotsOnly;
    private final List<LimitEditor> limitEditors = new ArrayList<>();
    private int selectedLimitIndex = 0;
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

    // Autocomplete catalogs & state
    private boolean autoCompleteEnabled = true;
    private List<String> availableLabels = List.of();
    private List<String> availableResources = List.of();
    private List<String> availableTags = List.of();
    private boolean suppressAutoComplete = false;
    private boolean suggestionOpen = false;
    private EditBox suggestionTarget = null;
    private List<String> suggestions = List.of();
    private int suggestionIndex = 0;
    private int suggestionScroll = 0;
    private int screenWidth = 800;
    private int screenHeight = 600;
    private int popupX, popupY, popupW, popupH;

    public ParameterInspector(Font font, Runnable onClose, Consumer<Block> onApply,
                              Consumer<String> onApplyComment, Consumer<RawCodeBlock> onDeleteComment,
                              BiConsumer<Block, Integer> onDuplicate,
                              Consumer<Block.Conditional> onToggleElse, Runnable onReturnToNative) {
        this.font = font;
        this.onClose = onClose;
        this.onApply = onApply;
        this.onApplyComment = onApplyComment;
        this.onDeleteComment = onDeleteComment;
        this.onDuplicate = onDuplicate;
        this.onToggleElse = onToggleElse;
        this.onReturnToNative = onReturnToNative;
    }

    public boolean isOpen() { return target != null; }
    public Block target() { return target; }
    public boolean hasFocusedInput() {
        return focusedWidget instanceof EditBox box && box.isFocused();
    }

    public void setError(String error) {
        this.errorMessage = error;
    }

    public void setAutoCompleteEnabled(boolean enabled) {
        this.autoCompleteEnabled = enabled;
        if (!enabled) {
            closeSuggestions();
        }
    }

    public void setAvailableLabels(List<String> labels) {
        this.availableLabels = labels == null ? List.of() : List.copyOf(labels);
        if (suggestionOpen && suggestionTarget != null && suggestModes.get(suggestionTarget) == SuggestionMode.LABEL) {
            updateSuggestions(suggestionTarget, false);
        }
    }

    public void setAvailableResources(List<String> resources) {
        this.availableResources = resources == null ? List.of() : List.copyOf(resources);
    }

    public void setAvailableTags(List<String> tags) {
        this.availableTags = tags == null ? List.of() : List.copyOf(tags);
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
        return isOpen() && autoCompleteEnabled && suggestionOpen && suggestionTarget != null && !suggestions.isEmpty();
    }

    public void closeSuggestions() {
        suggestionOpen = false;
        suggestionTarget = null;
        suggestions = List.of();
        suggestionIndex = 0;
        suggestionScroll = 0;
    }

    public boolean contains(double mx, double my) {
        if (!isOpen()) return false;
        if (mx >= x && mx < x + width && my >= y && my < y + height) return true;
        return isSuggestionOpen() && mx >= popupX && mx < popupX + popupW && my >= popupY && my < popupY + popupH;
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
        this.selectedLimitIndex = 0;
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
            clampSelectedLimit();
            rebuildWidgets(false);
        }
    }

    public void close() {
        this.target = null;
        this.document = null;
        this.errorMessage = null;
        this.focusedWidget = null;
        this.labelsBox = null;
        this.suggestModes.clear();
        closeSuggestions();
        this.rows.clear();
        this.footerButtons.clear();
    }

    private void clampSelectedLimit() {
        if (limitEditors.isEmpty()) {
            selectedLimitIndex = 0;
        } else {
            selectedLimitIndex = Math.max(0, Math.min(selectedLimitIndex, limitEditors.size() - 1));
        }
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
        suggestModes.clear();
        selectedSides.clear();
        eachSide = false;
        rotation = Block.Rotation.NONE;
        labelsBox = null;
        duplicateCountBox = makeBox(font, 4, "1");
        switch (block) {
            case Block.Name name -> nameBox = makeBox(font, 512, name.value());
            case Block.Trigger trigger -> {
                if (trigger.event() instanceof Block.Timer timer) {
                    triggerPulse = false;
                    intervalBox = makeBox(font, 16, Integer.toString(timer.interval()));
                    offsetBox = makeBox(font, 16, Integer.toString(timer.offset()));
                    triggerUnit = timer.unit();
                } else {
                    triggerPulse = true;
                    intervalBox = makeBox(font, 16, "20");
                    offsetBox = makeBox(font, 16, "0");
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
                clampSelectedLimit();
                exceptBox = makeSuggestBox(font, 1024,
                        BlockFormCodec.formatResources(io.except(), ", "), SuggestionMode.RESOURCE);
                loadAccess(io.access());
            }
            case Block.Conditional cond -> {
                Block.Has has = cond.condition();
                condComparison = has.comparison();
                condAmountBox = makeBox(font, 32, Long.toString(has.amount()));
                condResourcesBox = makeSuggestBox(font, 1024,
                        BlockFormCodec.formatResources(has.filter().resources(), " OR "), SuggestionMode.RESOURCE);
                if (has.filter().tag().isPresent()) {
                    Block.Tag tag = has.filter().tag().get();
                    condTagMode = tag.without() ? 2 : 1;
                    condTagBox = makeSuggestBox(font, 256, tag.matcher(), SuggestionMode.TAG);
                } else {
                    condTagMode = 0;
                    condTagBox = makeSuggestBox(font, 256, "", SuggestionMode.TAG);
                }
                exceptBox = makeSuggestBox(font, 1024,
                        BlockFormCodec.formatResources(has.except(), ", "), SuggestionMode.RESOURCE);
                loadAccess(has.access());
            }
            case Block.Forget forget -> labelsBox = makeSuggestBox(font, 1024,
                    BlockFormCodec.formatLabels(forget.labels()), SuggestionMode.LABEL);
            case RawCodeBlock raw -> {
                if (raw.reason() == RawCodeBlock.Reason.COMMENT) {
                    String stripped = raw.text().replaceFirst("^--\\s?", "");
                    commentBox = makeBox(font, 1024, stripped);
                } else {
                    commentBox = null;
                }
            }
        }
    }

    private void loadAccess(Block.Access access) {
        labelsBox = makeSuggestBox(font, 1024, BlockFormCodec.formatLabels(access.labels()), SuggestionMode.LABEL);
        rotation = access.rotation();
        if (access.sides().size() == 1 && access.sides().getFirst() == Block.Side.EACH) {
            eachSide = true;
        } else {
            selectedSides.addAll(access.sides());
        }
        slotsBox = makeBox(font, 256, BlockFormCodec.formatSlots(access.slots()));
    }

    private EditBox makeSuggestBox(Font font, int maxLen, String value, SuggestionMode mode) {
        EditBox box = makeBox(font, maxLen, value);
        suggestModes.put(box, mode);
        box.setResponder(text -> {
            if (suppressAutoComplete || !autoCompleteEnabled) return;
            if (focusedWidget == box) {
                updateSuggestions(box, false);
            }
        });
        return box;
    }

    private void updateSuggestions(EditBox box, boolean allowEmpty) {
        if (!autoCompleteEnabled || box == null || focusedWidget != box) {
            closeSuggestions();
            return;
        }
        SuggestionMode mode = suggestModes.get(box);
        if (mode == null) {
            closeSuggestions();
            return;
        }
        List<String> matches = switch (mode) {
            case LABEL -> {
                LabelAutoComplete.TokenSpan token = LabelAutoComplete.extractTokenAtCursor(
                        box.getValue(), box.getCursorPosition());
                yield LabelAutoComplete.suggest(availableLabels, token.query(), allowEmpty, !allowEmpty);
            }
            case RESOURCE -> {
                AutoCompleteEngine.TokenSpan token = AutoCompleteEngine.extractResourceTokenAtCursor(
                        box.getValue(), box.getCursorPosition());
                yield AutoCompleteEngine.suggestResources(availableResources, token.query(),
                        allowEmpty, !allowEmpty, AutoCompleteEngine.DEFAULT_MAX_RESULTS);
            }
            case TAG -> AutoCompleteEngine.suggestTags(availableTags, box.getValue(),
                    allowEmpty, !allowEmpty, AutoCompleteEngine.DEFAULT_MAX_RESULTS);
        };
        if (matches.isEmpty()) {
            closeSuggestions();
            return;
        }
        this.suggestionTarget = box;
        this.suggestions = matches;
        this.suggestionIndex = Math.max(0, Math.min(suggestionIndex, matches.size() - 1));
        this.suggestionScroll = 0;
        this.suggestionOpen = true;
        computePopupBounds();
    }

    private void acceptSuggestion(String chosen) {
        EditBox box = suggestionTarget;
        if (box == null || chosen == null) return;
        SuggestionMode mode = suggestModes.get(box);
        if (mode == null) return;

        suppressAutoComplete = true;
        try {
            switch (mode) {
                case LABEL -> {
                    LabelAutoComplete.Replacement rep = LabelAutoComplete.applyCompletion(
                            box.getValue(), box.getCursorPosition(), chosen);
                    box.setValue(rep.newText());
                    box.setCursorPosition(rep.newCursor());
                    box.setHighlightPos(rep.newCursor());
                }
                case RESOURCE -> {
                    AutoCompleteEngine.Replacement rep = AutoCompleteEngine.applyResourceCompletion(
                            box.getValue(), box.getCursorPosition(), chosen);
                    box.setValue(rep.newText());
                    box.setCursorPosition(rep.newCursor());
                    box.setHighlightPos(rep.newCursor());
                }
                case TAG -> {
                    box.setValue(chosen);
                    box.setCursorPosition(chosen.length());
                    box.setHighlightPos(chosen.length());
                }
            }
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
        EditBox box = suggestionTarget;
        if (box == null || suggestions.isEmpty()) {
            popupW = 0;
            popupH = 0;
            return;
        }
        int maxTextW = 110;
        int sample = Math.min(suggestions.size(), 16);
        for (int i = 0; i < sample; i++) {
            maxTextW = Math.max(maxTextW, font.width(suggestions.get(i)) + 16);
        }
        int hintW = font.width(Component.translatable("uft.autocomplete.hint")) + 10;
        popupW = Math.min(Math.max(box.getWidth(), Math.max(maxTextW, hintW)), Math.max(140, screenWidth - 8));
        int visible = Math.min(MAX_VISIBLE_SUGGESTIONS, suggestions.size());
        popupH = visible * SUGGESTION_ROW_H + SUGGESTION_HINT_H + 4;

        popupX = Math.max(2, Math.min(box.getX(), screenWidth - popupW - 2));
        int belowY = box.getY() + box.getHeight() + 1;
        if (belowY + popupH <= screenHeight - 2) {
            popupY = belowY;
        } else {
            int aboveY = box.getY() - popupH - 1;
            popupY = aboveY >= 2 ? aboveY : Math.max(2, screenHeight - popupH - 2);
        }
    }

    private void layoutFooter() {
        footerButtons.clear();
        if (!isOpen()) return;
        int btnW = (width - PAD * 3) / 2;
        int btnY = y + height - 24;
        if (target instanceof RawCodeBlock raw && raw.reason() != RawCodeBlock.Reason.COMMENT) {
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
        closeSuggestions();
        layoutFooter();
        if (!isOpen()) return;
        if (resetScroll) scrollY = 0;

        int innerW = Math.max(80, width - PAD * 2 - 6);
        int cursorY = PAD;

        switch (target) {
            case Block.Name ignored -> cursorY = addLabeledField("uft.field.name", nameBox, cursorY, innerW);
            case Block.Trigger trigger -> {
                Component modeLabel = Component.translatable(triggerPulse
                        ? "uft.field.trigger.mode_pulse" : "uft.field.trigger.mode_timer");
                Button modeBtn = Button.builder(modeLabel, btn -> {
                    triggerPulse = !triggerPulse;
                    rebuildWidgets(false);
                }).bounds(0, 0, innerW, FIELD_H).build();
                cursorY = addLabeledField("uft.field.trigger.mode", modeBtn, cursorY, innerW);

                if (!triggerPulse) {
                    int half = (innerW - 4) / 2;
                    intervalBox.setWidth(half);
                    offsetBox.setWidth(half);
                    cursorY = addPair("uft.field.trigger.interval_offset", intervalBox, offsetBox, cursorY, half);
                    Component unitLabel = Component.translatable(triggerUnit == Block.Unit.SECONDS
                            ? "uft.unit.seconds" : "uft.unit.ticks");
                    Button unitBtn = Button.builder(unitLabel, btn -> {
                        triggerUnit = triggerUnit == Block.Unit.TICKS ? Block.Unit.SECONDS : Block.Unit.TICKS;
                        rebuildWidgets(false);
                    }).bounds(0, 0, innerW, FIELD_H).build();
                    cursorY = addLabeledField("uft.field.trigger.unit", unitBtn, cursorY, innerW);

                    // Hint showing active server-controlled minimum tick interval.
                    int activeMin = UftServerConfig.effectiveMinInterval(20);
                    String hintKey = activeMin < 20 ? "uft.hint.high_freq_enabled" : "uft.hint.high_freq_disabled";
                    Button infoBtn = Button.builder(Component.translatable(hintKey, activeMin), b -> {})
                            .bounds(0, 0, innerW, 16).build();
                    infoBtn.active = false;
                    cursorY = addRow(null, infoBtn, cursorY, 16, true, 0);
                }

                cursorY += 4;
                cursorY = addDuplicateSection(trigger, cursorY, innerW);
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
                cursorY = addLimitSelectorSection(cursorY, innerW);

                cursorY = addLabeledField("uft.field.except", exceptBox, cursorY, innerW);
                cursorY += 4;
                cursorY = addAccessFields(cursorY, innerW);
                cursorY += 4;
                cursorY = addDuplicateSection(ignored, cursorY, innerW);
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
                cursorY += 4;
                cursorY = addDuplicateSection(cond, cursorY, innerW);
            }
            case Block.Forget ignored -> {
                cursorY = addLabeledField("uft.field.forget_labels", labelsBox, cursorY, innerW);
                cursorY += 4;
                cursorY = addDuplicateSection(ignored, cursorY, innerW);
            }
            case RawCodeBlock raw -> {
                if (raw.reason() == RawCodeBlock.Reason.COMMENT && commentBox != null) {
                    cursorY = addLabeledField("uft.field.comment", commentBox, cursorY, innerW);
                    Button delBtn = Button.builder(Component.translatable("uft.button.delete_comment"),
                            b -> onDeleteComment.accept(raw))
                            .bounds(0, 0, innerW, FIELD_H).build();
                    cursorY = addRow(null, delBtn, cursorY, FIELD_H, true, 0);
                } else {
                    cursorY += 120;
                }
            }
        }

        contentHeight = cursorY + PAD;
        clampScroll();
        positionRows();
    }

    /** Duplicate block controls (quick presets + custom count) to scale concurrency cleanly. */
    private int addDuplicateSection(Block block, int cursorY, int innerW) {
        int[] presets = {1, 2, 4, 5, 10};
        int gap = 2;
        int chipW = Math.max(28, (innerW - gap * (presets.length - 1)) / presets.length);
        cursorY += font.lineHeight + 2;
        for (int i = 0; i < presets.length; i++) {
            final int count = presets[i];
            Button btn = Button.builder(Component.literal("×" + count), b -> onDuplicate.accept(block, count))
                    .bounds(0, 0, chipW, 16).build();
            rows.add(new FieldRow(i == 0 ? Component.translatable("uft.field.duplicate").getString() : null,
                    btn, cursorY, 16, false, i * (chipW + gap)));
        }
        cursorY += 16 + ROW_GAP;

        int half = (innerW - 4) / 2;
        duplicateCountBox.setWidth(half);
        Button customBtn = Button.builder(Component.translatable("uft.button.duplicate_apply"), b -> {
            try {
                int count = BlockFormCodec.parseNonNegativeInt(duplicateCountBox.getValue(), "copies");
                onDuplicate.accept(block, count);
            } catch (IllegalArgumentException ex) {
                errorMessage = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            }
        }).bounds(0, 0, half, FIELD_H).build();
        rows.add(new FieldRow(null, duplicateCountBox, cursorY, FIELD_H, false, 0));
        rows.add(new FieldRow(null, customBtn, cursorY, FIELD_H, false, half + 4));
        return cursorY + FIELD_H + ROW_GAP;
    }

    /** Renders a compact single-condition selector instead of expanding all conditions vertically. */
    private int addLimitSelectorSection(int cursorY, int innerW) {
        clampSelectedLimit();
        if (limitEditors.isEmpty()) {
            Button addBtn = Button.builder(Component.translatable("uft.button.add_limit"), btn -> {
                limitEditors.add(new LimitEditor(font));
                selectedLimitIndex = 0;
                rebuildWidgets(false);
            }).bounds(0, 0, innerW, FIELD_H).build();
            return addLabeledField("uft.field.limits_empty", addBtn, cursorY, innerW);
        }

        // Selector toolbar: [<] [条件 #1/N] [>] [+] [×]
        int count = limitEditors.size();
        int navBtnW = 18;
        int addBtnW = 18;
        int delBtnW = 18;
        int gap = 2;
        int labelW = Math.max(48, innerW - (navBtnW * 2 + addBtnW + delBtnW + gap * 4));

        cursorY += font.lineHeight + 2;
        int rx = 0;
        Button prevBtn = Button.builder(Component.literal("<"), btn -> {
            selectedLimitIndex = (selectedLimitIndex - 1 + count) % count;
            rebuildWidgets(false);
        }).bounds(0, 0, navBtnW, 17).build();
        prevBtn.active = count > 1;
        rows.add(new FieldRow(Component.translatable("uft.field.limits").getString(), prevBtn, cursorY, 17, false, rx));
        rx += navBtnW + gap;

        Button statusBtn = Button.builder(
                Component.translatable("uft.limit.selector", selectedLimitIndex + 1, count),
                btn -> {
                    if (count > 1) {
                        selectedLimitIndex = (selectedLimitIndex + 1) % count;
                        rebuildWidgets(false);
                    }
                }).bounds(0, 0, labelW, 17).build();
        rows.add(new FieldRow(null, statusBtn, cursorY, 17, false, rx));
        rx += labelW + gap;

        Button nextBtn = Button.builder(Component.literal(">"), btn -> {
            selectedLimitIndex = (selectedLimitIndex + 1) % count;
            rebuildWidgets(false);
        }).bounds(0, 0, navBtnW, 17).build();
        nextBtn.active = count > 1;
        rows.add(new FieldRow(null, nextBtn, cursorY, 17, false, rx));
        rx += navBtnW + gap;

        Button addBtn = Button.builder(Component.literal("+"), btn -> {
            limitEditors.add(new LimitEditor(font));
            selectedLimitIndex = limitEditors.size() - 1;
            rebuildWidgets(false);
        }).bounds(0, 0, addBtnW, 17).build();
        rows.add(new FieldRow(null, addBtn, cursorY, 17, false, rx));
        rx += addBtnW + gap;

        Button delBtn = Button.builder(Component.literal("×"), btn -> {
            limitEditors.remove(selectedLimitIndex);
            clampSelectedLimit();
            rebuildWidgets(false);
        }).bounds(0, 0, delBtnW, 17).build();
        rows.add(new FieldRow(null, delBtn, cursorY, 17, false, rx));
        cursorY += 17 + ROW_GAP;

        // Numbered quick-jump tab pills when there are 2+ conditions
        if (count >= 2) {
            int pillW = 24;
            int pillGap = 2;
            int perRow = Math.max(1, (innerW + pillGap) / (pillW + pillGap));
            for (int i = 0; i < count; i++) {
                final int idx = i;
                int col = i % perRow;
                int row = i / perRow;
                boolean active = i == selectedLimitIndex;
                Button pill = Button.builder(Component.literal((active ? "●" : "") + (i + 1)), btn -> {
                    selectedLimitIndex = idx;
                    rebuildWidgets(false);
                }).bounds(0, 0, pillW, 15).build();
                rows.add(new FieldRow(null, pill, cursorY + row * 17, 15, false, col * (pillW + pillGap)));
            }
            cursorY += ((count + perRow - 1) / perRow) * 17 + ROW_GAP;
        }

        // Only render the currently selected condition's fields!
        LimitEditor ed = limitEditors.get(selectedLimitIndex);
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

        return cursorY + 4;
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

        return addLabeledField("uft.field.slots", slotsBox, cursorY, innerW);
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
            if (target instanceof RawCodeBlock raw && raw.reason() == RawCodeBlock.Reason.COMMENT && commentBox != null) {
                errorMessage = null;
                onApplyComment.accept(commentBox.getValue());
                return;
            }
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
                if (triggerPulse) {
                    yield new Block.Trigger(Block.Pulse.REDSTONE, trigger.body());
                }
                int interval = BlockFormCodec.parseNonNegativeInt(intervalBox.getValue(), "interval");
                if (interval < 1) {
                    throw new IllegalArgumentException("Timer interval must be >= 1");
                }
                int offset = BlockFormCodec.parseNonNegativeInt(offsetBox.getValue(), "offset");
                yield new Block.Trigger(new Block.Timer(interval, triggerUnit, offset), trigger.body());
            }
            case Block.Transfer ignored -> {
                List<Block.Limit> limits = new ArrayList<>();
                for (int i = 0; i < limitEditors.size(); i++) {
                    try {
                        limits.add(limitEditors.get(i).toModel(i));
                    } catch (IllegalArgumentException ex) {
                        // Switch straight to the failing condition so the user sees what to fix.
                        selectedLimitIndex = i;
                        rebuildWidgets(false);
                        throw ex;
                    }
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

        graphics.fill(x, y, x + width, y + height, 0xF51A1E25);
        graphics.renderOutline(x, y, width, height, 0xFF4B5563);

        graphics.fill(x + 1, y + 1, x + width - 1, y + HEADER_H, 0xFF252B36);
        boolean isEditableComment = target instanceof RawCodeBlock r && r.reason() == RawCodeBlock.Reason.COMMENT;
        String headerKey = (target instanceof RawCodeBlock && !isEditableComment)
                ? "uft.inspector.raw_title" : "uft.inspector.title";
        graphics.drawString(font, Component.translatable(headerKey), x + PAD, y + 8, 0xFFE5E7EB, false);

        int bodyTop = y + HEADER_H;
        int bodyBottom = y + height - FOOTER_H;
        graphics.enableScissor(x + 1, bodyTop, x + width - 1, bodyBottom);

        if (target instanceof RawCodeBlock raw && !isEditableComment) {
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

        int viewH = Math.max(1, bodyBottom - bodyTop);
        if (contentHeight > viewH) {
            int barH = Math.max(16, (int) ((double) viewH * viewH / contentHeight));
            int maxScroll = contentHeight - viewH;
            int barY = bodyTop + (int) ((double) scrollY / maxScroll * (viewH - barH));
            graphics.fill(x + width - 5, bodyTop, x + width - 2, bodyBottom, 0xFF11141A);
            graphics.fill(x + width - 5, barY, x + width - 2, barY + barH, 0xFF6B7280);
        }

        graphics.fill(x + 1, bodyBottom, x + width - 1, y + height - 1, 0xFF20252E);
        graphics.fill(x + 1, bodyBottom, x + width - 1, bodyBottom + 1, 0xFF374151);
        if (errorMessage != null && !errorMessage.isEmpty()) {
            String clipped = font.plainSubstrByWidth(errorMessage, Math.max(40, width - PAD * 2));
            graphics.drawString(font, clipped, x + PAD, bodyBottom + 5, 0xFFFF6B6B, false);
        }
        for (AbstractWidget btn : footerButtons) {
            btn.render(graphics, mx, my, partialTick);
        }
    }

    /** Render the VSCode-style autocomplete popup strictly on the topmost Z layer. */
    public void renderSuggestionPopupOverlay(GuiGraphics graphics, int mx, int my) {
        if (!isSuggestionOpen()) return;
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 600.0F);
        renderSuggestionPopup(graphics, mx, my);
        graphics.flush();
        graphics.pose().popPose();
    }

    private void renderSuggestionPopup(GuiGraphics graphics, int mx, int my) {
        computePopupBounds();
        // Fully opaque dark surface so numbers/widgets underneath never bleed through.
        graphics.fill(popupX, popupY, popupX + popupW, popupY + popupH, 0xFF141922);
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

        int hintY = popupY + popupH - SUGGESTION_HINT_H;
        graphics.fill(popupX + 1, hintY - 1, popupX + popupW - 1, popupY + popupH - 1, 0xFF141820);
        String hint = font.plainSubstrByWidth(Component.translatable("uft.autocomplete.hint").getString(),
                Math.max(40, popupW - 8));
        graphics.drawString(font, hint, popupX + 4, hintY + 1, 0xFF94A3B8, false);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!isOpen()) return false;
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
        if (focusedWidget instanceof EditBox box && suggestModes.containsKey(box)) {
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
            } else if (autoCompleteEnabled && keyCode == GLFW.GLFW_KEY_SPACE && Screen.hasControlDown()) {
                updateSuggestions(box, true);
                return true;
            }
        }
        boolean handled = focusedWidget.keyPressed(keyCode, scanCode, modifiers);
        if (focusedWidget instanceof EditBox box && suggestModes.containsKey(box) && autoCompleteEnabled
                && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT
                || keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END)) {
            updateSuggestions(box, false);
        }
        return handled;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!isOpen() || focusedWidget == null) return false;
        if (focusedWidget instanceof EditBox box && suggestModes.containsKey(box)
                && Screen.hasControlDown() && codePoint == ' ') {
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
            closeSuggestions();
        }
        focusedWidget = next;
        focusedWidget.setFocused(true);
    }
}
