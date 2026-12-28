package com.ctxsss.ultimate_factory_terminal.client.editor;

import ca.teamdman.sfm.client.screen.SFMScreenChangeHelpers;
import ca.teamdman.sfml.ast.Program;
import com.ctxsss.ultimate_factory_terminal.client.NativeEditorBridge;
import com.ctxsss.ultimate_factory_terminal.sfml.Block;
import com.ctxsss.ultimate_factory_terminal.sfml.RawCodeBlock;
import com.ctxsss.ultimate_factory_terminal.sfml.Sfml;
import com.ctxsss.ultimate_factory_terminal.sfml.SfmlDocument;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Scratch-style vertical block editor Screen backed by SfmlDocument as single source of truth. */
public class BlockEditorScreen extends Screen {
    private static final int TOOLBAR_H = 26;
    private static final int PALETTE_W = 108;
    private static final int LABEL_TABLE_W = 132;
    private static final int LABEL_ROW_H = 18;
    private static final double MIN_ZOOM = 0.45;
    private static final double MAX_ZOOM = 2.0;

    private final NativeEditorBridge bridge;
    private final List<LabelAutoComplete.BoundLabel> boundLabels;
    private final List<String> boundLabelNames;
    private final List<String> catalogResources;
    private final List<String> catalogTags;
    private SfmlDocument document;
    private BlockLayout.Snapshot layout;
    private ParameterInspector inspector;

    private boolean paletteOpen;
    private boolean labelTableOpen = false; // Default OFF per user request.
    private boolean settingsOpen = false;
    private int settingsX, settingsY, settingsW, settingsH;
    private Button settingsToggleAutoCompleteBtn, settingsDoneBtn;
    private int labelTableScroll = 0;
    private int labelTableX, labelTableY, labelTableH;
    private double zoom = 1.0;
    private double panX = 12;
    private double panY = 8;

    private boolean panning = false;
    private double lastMouseX, lastMouseY;

    private Block draggingBlock = null;
    private BlockPaletteTemplate draggingTemplate = null;
    private BlockLayout.DropTarget activeDropTarget = null;
    private Block selectedBlock = null;

    private String statusText = "";
    private int statusColor = 0xFFE5E7EB;
    private int statusTicks = 0;

    private int canvasX, canvasY, canvasW, canvasH;
    private final List<Button> paletteButtons = new ArrayList<>();
    private final List<BlockPaletteTemplate> paletteTemplates = new ArrayList<>();
    private Button returnBtn, saveBtn, paletteToggleBtn, labelTableToggleBtn, zoomOutBtn, zoomInBtn, fitBtn, settingsBtn;
    private Button invalidBackBtn;

    public BlockEditorScreen(NativeEditorBridge bridge) {
        super(Component.translatable("uft.screen.title"));
        this.bridge = bridge;
        this.boundLabels = DiskLabelReader.readBoundLabels(bridge.openContext());
        this.boundLabelNames = this.boundLabels.stream().map(LabelAutoComplete.BoundLabel::name).toList();
        this.catalogResources = ClientCatalogReader.readResources();
        this.catalogTags = ClientCatalogReader.readTags();
        this.document = Sfml.parse(bridge.readDraft());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        if (inspector == null) {
            inspector = new ParameterInspector(
                    this.font,
                    () -> {
                        inspector.close();
                        updateLayoutGeometry();
                    },
                    this::applyParameterEdit,
                    this::toggleElseBranch,
                    () -> returnToNative(firstDiagnosticOffset())
            );
        }
        inspector.setAutoCompleteEnabled(EditorSettings.isAutoCompleteEnabled());
        inspector.setAvailableLabels(boundLabelNames);
        inspector.setAvailableResources(catalogResources);
        inspector.setAvailableTags(catalogTags);
        inspector.setScreenBounds(this.width, this.height);

        // Collapse palette automatically on narrow screens (e.g. GUI Scale 4x).
        if (paletteButtons.isEmpty()) {
            paletteOpen = this.width >= 480;
        }
        paletteButtons.clear();
        paletteTemplates.clear();

        int x = 4;
        int y = 4;
        int h = 18;
        int retW = Math.min(76, Math.max(54, font.width(Component.translatable("uft.button.back_to_native_short")) + 12));
        returnBtn = addRenderableWidget(Button.builder(Component.translatable("uft.button.back_to_native_short"),
                        btn -> returnToNative(-1))
                .bounds(x, y, retW, h)
                .tooltip(Tooltip.create(Component.translatable("uft.button.back_to_native.tooltip")))
                .build());
        x += retW + 3;

        int saveW = Math.min(62, Math.max(46, font.width(Component.translatable("uft.button.save")) + 12));
        saveBtn = addRenderableWidget(Button.builder(Component.translatable("uft.button.save"),
                        btn -> trySave())
                .bounds(x, y, saveW, h)
                .tooltip(Tooltip.create(Component.translatable("uft.button.save.tooltip")))
                .build());
        x += saveW + 3;

        int palW = Math.min(66, Math.max(48, font.width(Component.translatable("uft.button.palette")) + 12));
        paletteToggleBtn = addRenderableWidget(Button.builder(Component.translatable("uft.button.palette"),
                        btn -> {
                            paletteOpen = !paletteOpen;
                            updateLayoutGeometry();
                        })
                .bounds(x, y, palW, h)
                .build());
        x += palW + 3;

        Component labelBtnText = boundLabels.isEmpty()
                ? Component.translatable("uft.button.labels")
                : Component.translatable("uft.button.labels_count", boundLabels.size());
        int lblW = Math.min(84, Math.max(52, font.width(labelBtnText) + 12));
        labelTableToggleBtn = addRenderableWidget(Button.builder(labelBtnText,
                        btn -> {
                            labelTableOpen = !labelTableOpen;
                            updateLayoutGeometry();
                        })
                .bounds(x, y, lblW, h)
                .tooltip(Tooltip.create(Component.translatable("uft.button.labels.tooltip")))
                .build());
        x += lblW + 6;

        zoomOutBtn = addRenderableWidget(Button.builder(Component.literal("-"), btn -> adjustZoom(0.85, canvasX + canvasW / 2.0, canvasY + canvasH / 2.0))
                .bounds(x, y, 18, h).build());
        x += 20;
        zoomInBtn = addRenderableWidget(Button.builder(Component.literal("+"), btn -> adjustZoom(1.18, canvasX + canvasW / 2.0, canvasY + canvasH / 2.0))
                .bounds(x, y, 18, h).build());
        x += 20;
        int fitW = Math.min(48, Math.max(36, font.width(Component.translatable("uft.button.fit")) + 10));
        fitBtn = addRenderableWidget(Button.builder(Component.translatable("uft.button.fit"), btn -> fitView())
                .bounds(x, y, fitW, h).build());
        x += fitW + 4;

        int setW = Math.min(54, Math.max(38, font.width(Component.translatable("uft.button.settings")) + 10));
        settingsBtn = addRenderableWidget(Button.builder(Component.translatable("uft.button.settings"), btn -> {
                    settingsOpen = !settingsOpen;
                    if (settingsOpen) inspector.closeSuggestions();
                    updateSettingsBounds();
                })
                .bounds(x, y, setW, h)
                .tooltip(Tooltip.create(Component.translatable("uft.button.settings.tooltip")))
                .build());

        settingsToggleAutoCompleteBtn = Button.builder(autoCompleteButtonLabel(), btn -> {
                    boolean next = !EditorSettings.isAutoCompleteEnabled();
                    EditorSettings.setAutoCompleteEnabled(next);
                    inspector.setAutoCompleteEnabled(next);
                    btn.setMessage(autoCompleteButtonLabel());
                })
                .bounds(0, 0, 180, 20)
                .build();
        settingsDoneBtn = Button.builder(Component.translatable("uft.button.done"), btn -> settingsOpen = false)
                .bounds(0, 0, 88, 20)
                .build();
        updateSettingsBounds();

        // Palette buttons (rendered manually so we can support both click-to-add and drag-from-palette).
        int py = TOOLBAR_H + 22;
        for (BlockPaletteTemplate tpl : BlockPaletteTemplate.values()) {
            Button btn = Button.builder(Component.translatable(tpl.translationKey()), b -> insertFromPalette(tpl))
                    .bounds(4, py, PALETTE_W - 8, 19).build();
            btn.active = document.isSyntaxValid();
            paletteButtons.add(btn);
            paletteTemplates.add(tpl);
            py += 22;
        }

        invalidBackBtn = addRenderableWidget(Button.builder(Component.translatable("uft.button.fix_in_native"),
                        btn -> returnToNative(firstDiagnosticOffset()))
                .bounds(this.width / 2 - 70, TOOLBAR_H + 46, 140, 20).build());
        invalidBackBtn.visible = !document.isSyntaxValid();

        updateLayoutGeometry();
        rebuildBlockLayout();
    }

    private Component autoCompleteButtonLabel() {
        boolean on = EditorSettings.isAutoCompleteEnabled();
        return Component.literal(on ? "☑ " : "☐ ")
                .append(Component.translatable(on ? "uft.settings.autocomplete_on" : "uft.settings.autocomplete_off"));
    }

    private void updateSettingsBounds() {
        settingsW = Math.min(280, Math.max(200, this.width - 24));
        settingsH = 112;
        settingsX = (this.width - settingsW) / 2;
        settingsY = Math.max(TOOLBAR_H + 8, (this.height - settingsH) / 2);
        if (settingsToggleAutoCompleteBtn != null) {
            settingsToggleAutoCompleteBtn.setX(settingsX + 12);
            settingsToggleAutoCompleteBtn.setY(settingsY + 42);
            settingsToggleAutoCompleteBtn.setWidth(settingsW - 24);
            settingsToggleAutoCompleteBtn.setMessage(autoCompleteButtonLabel());
        }
        if (settingsDoneBtn != null) {
            settingsDoneBtn.setX(settingsX + (settingsW - settingsDoneBtn.getWidth()) / 2);
            settingsDoneBtn.setY(settingsY + settingsH - 28);
        }
    }

    private void updateLayoutGeometry() {
        int leftEdge = paletteOpen ? PALETTE_W : 0;
        labelTableX = leftEdge;
        labelTableY = TOOLBAR_H;
        labelTableH = Math.max(40, this.height - TOOLBAR_H);
        canvasX = leftEdge + (labelTableOpen ? LABEL_TABLE_W : 0);
        canvasY = TOOLBAR_H;
        int inspW = Math.min(280, Math.max(180, (int) (this.width * 0.34)));
        boolean overlayInspector = this.width < 560;
        canvasW = Math.max(80, this.width - canvasX - (inspector.isOpen() && !overlayInspector ? inspW : 0));
        canvasH = Math.max(60, this.height - TOOLBAR_H);
        inspector.setScreenBounds(this.width, this.height);
        inspector.setBounds(this.width - inspW, TOOLBAR_H, inspW, this.height - TOOLBAR_H);
        clampLabelTableScroll();
        updateSettingsBounds();
        if (invalidBackBtn != null) {
            invalidBackBtn.setX(canvasX + Math.max(8, (canvasW - invalidBackBtn.getWidth()) / 2));
            invalidBackBtn.setY(TOOLBAR_H + 46);
            invalidBackBtn.visible = !document.isSyntaxValid();
        }
    }

    private void clampLabelTableScroll() {
        int viewH = Math.max(1, labelTableH - 24);
        int contentH = boundLabels.size() * LABEL_ROW_H + 6;
        int maxScroll = Math.max(0, contentH - viewH);
        labelTableScroll = Math.max(0, Math.min(labelTableScroll, maxScroll));
    }

    private void rebuildBlockLayout() {
        layout = BlockLayout.compute(document, this.font::width, this.font.lineHeight, BlockDisplayFormatter::labels);
        for (Button btn : paletteButtons) {
            btn.active = document.isSyntaxValid();
        }
        if (invalidBackBtn != null) {
            invalidBackBtn.visible = !document.isSyntaxValid();
        }
        updateLayoutGeometry();
    }

    private void fitView() {
        if (layout == null) return;
        double scaleX = (double) Math.max(100, canvasW - 24) / Math.max(1, layout.totalWidth());
        double scaleY = (double) Math.max(80, canvasH - 24) / Math.max(1, layout.totalHeight());
        zoom = Math.max(MIN_ZOOM, Math.min(1.15, Math.min(scaleX, scaleY)));
        panX = 12;
        panY = 8;
    }

    private void adjustZoom(double factor, double anchorScreenX, double anchorScreenY) {
        double worldX = BlockLayout.screenToWorldX(anchorScreenX, canvasX, panX, zoom);
        double worldY = BlockLayout.screenToWorldY(anchorScreenY, canvasY, panY, zoom);
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
        panX = anchorScreenX - canvasX - worldX * zoom;
        panY = anchorScreenY - canvasY - worldY * zoom;
    }

    private void setStatus(String message, int color) {
        this.statusText = message;
        this.statusColor = color;
        this.statusTicks = 120;
    }

    private void syncDraftToBridge(int focusOffset) {
        bridge.writeDraft(document.render(), focusOffset);
    }

    private void returnToNative(int focusOffset) {
        syncDraftToBridge(focusOffset);
        SFMScreenChangeHelpers.popScreen();
    }

    private void trySave() {
        String text = document.render();
        EditorSaveGuard.Result guard = EditorSaveGuard.check(text, Program.MAX_PROGRAM_LENGTH);
        if (!guard.allowed()) {
            setStatus(Component.translatable("uft.error.too_long",
                    guard.length(), guard.maxLength(), guard.overflow()).getString(), 0xFFFF5252);
            return;
        }
        bridge.saveAndClose(text);
    }

    private int firstDiagnosticOffset() {
        return document.diagnostics().isEmpty() ? -1 : document.diagnostics().getFirst().offset();
    }

    private void applyParameterEdit(Block replacement) {
        Block target = inspector.target();
        if (target == null) return;
        try {
            SfmlDocument next = document.replace(target, replacement);
            Block updatedNode = findMatchingNode(next, replacement, document.span(target).start());
            document = next;
            selectedBlock = updatedNode;
            rebuildBlockLayout();
            if (updatedNode != null) inspector.refreshDocument(document, updatedNode);
            else inspector.close();
            setStatus(Component.translatable("uft.status.updated").getString(), 0xFF6EE7B7);
        } catch (IllegalArgumentException ex) {
            inspector.setError(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    private void toggleElseBranch(Block.Conditional cond) {
        try {
            SfmlDocument next = cond.elseBranch().isPresent()
                    ? document.removeElse(cond)
                    : document.addElse(cond);
            int startOffset = document.span(cond).start();
            document = next;
            Block updated = findNodeByStart(next, startOffset, Block.Conditional.class);
            selectedBlock = updated;
            rebuildBlockLayout();
            if (updated != null) inspector.refreshDocument(document, updated);
            setStatus(Component.translatable("uft.status.updated").getString(), 0xFF6EE7B7);
        } catch (IllegalArgumentException ex) {
            inspector.setError(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    private void insertFromPalette(BlockPaletteTemplate tpl) {
        if (!document.isSyntaxValid()) {
            setStatus(Component.translatable("uft.error.invalid_readonly").getString(), 0xFFFF6B6B);
            return;
        }
        Block newBlock = tpl.createDefault();
        try {
            SfmlDocument.Container targetContainer;
            int targetIndex;
            if (tpl == BlockPaletteTemplate.NAME) {
                targetContainer = SfmlDocument.Container.ROOT;
                targetIndex = 0;
            } else if (tpl.isRootLevel()) {
                targetContainer = SfmlDocument.Container.ROOT;
                targetIndex = document.blocks().size();
            } else {
                targetContainer = pickStatementContainer();
                if (targetContainer == null) {
                    setStatus(Component.translatable("uft.error.need_trigger").getString(), 0xFFFBBF24);
                    return;
                }
                targetIndex = document.children(targetContainer).size();
            }
            if (!document.canInsert(targetContainer, targetIndex, newBlock)) {
                setStatus(Component.translatable("uft.error.cannot_insert").getString(), 0xFFFF6B6B);
                return;
            }
            document = document.insert(targetContainer, targetIndex, newBlock);
            rebuildBlockLayout();
            setStatus(Component.translatable("uft.status.inserted").getString(), 0xFF6EE7B7);
        } catch (IllegalArgumentException ex) {
            setStatus(ex.getMessage() == null ? Component.translatable("uft.error.cannot_insert").getString() : ex.getMessage(),
                    0xFFFF6B6B);
        }
    }

    private SfmlDocument.Container pickStatementContainer() {
        if (selectedBlock instanceof Block.Trigger trigger && document.parentOf(trigger).isPresent()) {
            return new SfmlDocument.Container(trigger, SfmlDocument.Branch.BODY);
        }
        if (selectedBlock instanceof Block.Conditional cond && document.parentOf(cond).isPresent()) {
            return new SfmlDocument.Container(cond, SfmlDocument.Branch.THEN);
        }
        if (selectedBlock != null) {
            var parent = document.parentOf(selectedBlock);
            if (parent.isPresent() && parent.get().branch() != SfmlDocument.Branch.ROOT) {
                return parent.get();
            }
        }
        for (int i = document.blocks().size() - 1; i >= 0; i--) {
            if (document.blocks().get(i) instanceof Block.Trigger trigger) {
                return new SfmlDocument.Container(trigger, SfmlDocument.Branch.BODY);
            }
        }
        return null;
    }

    private static Block findMatchingNode(SfmlDocument doc, Block expected, int startOffset) {
        return searchByStart(doc, doc.blocks(), startOffset, expected.getClass());
    }

    private static Block findNodeByStart(SfmlDocument doc, int startOffset, Class<?> type) {
        return searchByStart(doc, doc.blocks(), startOffset, type);
    }

    private static Block searchByStart(SfmlDocument doc, List<Block> list, int startOffset, Class<?> type) {
        for (Block block : list) {
            if (doc.span(block).start() == startOffset && type.isInstance(block)) {
                return block;
            }
            if (block instanceof Block.Trigger trigger) {
                Block found = searchByStart(doc, trigger.body(), startOffset, type);
                if (found != null) return found;
            } else if (block instanceof Block.Conditional cond) {
                Block found = searchByStart(doc, cond.thenBranch(), startOffset, type);
                if (found != null) return found;
                if (cond.elseBranch().isPresent()) {
                    found = searchByStart(doc, cond.elseBranch().get(), startOffset, type);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        if (statusTicks > 0) statusTicks--;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mx, int my, float partialTick) {
        // BlockEditorScreen renders its own crisp opaque backdrop; prevent vanilla 1.21.1
        // renderBlurredBackground + renderMenuBackground from drawing a gray veil over the canvas.
    }

    @Override
    public void render(GuiGraphics graphics, int mx, int my, float partialTick) {
        // Opaque backdrop prevents underlying native editor text from bleeding through.
        graphics.fill(0, 0, this.width, this.height, 0xFF181C23);

        renderCanvas(graphics, mx, my);
        if (paletteOpen) {
            renderPalette(graphics, mx, my, partialTick);
        }
        if (labelTableOpen) {
            renderLabelTable(graphics, mx, my);
        }
        renderToolbar(graphics);
        super.render(graphics, mx, my, partialTick);

        if (inspector.isOpen()) {
            inspector.render(graphics, mx, my, partialTick);
        }

        if (settingsOpen) {
            renderSettingsModal(graphics, mx, my, partialTick);
        }

        // Drag ghost preview
        if (draggingBlock != null || draggingTemplate != null) {
            String ghostLabel = draggingTemplate != null
                    ? Component.translatable(draggingTemplate.translationKey()).getString()
                    : BlockDisplayFormatter.labels(draggingBlock)[0];
            int color = draggingTemplate != null ? draggingTemplate.color() : BlockDisplayFormatter.fillColor(draggingBlock);
            int gw = Math.min(200, font.width(ghostLabel) + 16);
            graphics.fill(mx + 10, my - 10, mx + 10 + gw, my + 12, (color & 0x00FFFFFF) | 0xCC000000);
            graphics.renderOutline(mx + 10, my - 10, gw, 22, 0xFFFFFFFF);
            graphics.drawString(font, BlockDisplayFormatter.truncate(ghostLabel, 30), mx + 16, my - 3, 0xFFFFFFFF, false);
        }

        // Status toast
        if (statusTicks > 0 && !statusText.isEmpty()) {
            int maxW = Math.max(80, canvasW - 16);
            String msg = font.plainSubstrByWidth(statusText, maxW);
            int tw = font.width(msg) + 12;
            int tx = canvasX + 8;
            int ty = this.height - 24;
            graphics.fill(tx, ty, tx + tw, ty + 18, 0xE611141A);
            graphics.renderOutline(tx, ty, tw, 18, statusColor);
            graphics.drawString(font, msg, tx + 6, ty + 5, statusColor, false);
        }
    }

    private void renderSettingsModal(GuiGraphics graphics, int mx, int my, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0x88000000);
        graphics.fill(settingsX, settingsY, settingsX + settingsW, settingsY + settingsH, 0xFA1F252F);
        graphics.renderOutline(settingsX, settingsY, settingsW, settingsH, 0xFF60A5FA);

        graphics.fill(settingsX + 1, settingsY + 1, settingsX + settingsW - 1, settingsY + 24, 0xFF28303E);
        graphics.drawString(font, Component.translatable("uft.settings.title"), settingsX + 10, settingsY + 8, 0xFFFFFFFF, false);
        graphics.drawString(font, Component.translatable("uft.settings.autocomplete_label"), settingsX + 12, settingsY + 30, 0xFFCBD5E1, false);
        settingsToggleAutoCompleteBtn.render(graphics, mx, my, partialTick);
        graphics.drawString(font, font.plainSubstrByWidth(
                Component.translatable("uft.settings.local_only_hint").getString(), settingsW - 24),
                settingsX + 12, settingsY + 67, 0xFF94A3B8, false);
        settingsDoneBtn.render(graphics, mx, my, partialTick);
    }

    private void renderToolbar(GuiGraphics graphics) {
        graphics.fill(0, 0, this.width, TOOLBAR_H, 0xFF232933);
        graphics.fill(0, TOOLBAR_H - 1, this.width, TOOLBAR_H, 0xFF3B4252);

        String sourceLabel = Component.translatable(bridge.source().translationKey()).getString();
        String zoomLabel = Math.round(zoom * 100) + "%";
        String rendered = document.render();
        EditorSaveGuard.Result guard = EditorSaveGuard.check(rendered, Program.MAX_PROGRAM_LENGTH);
        String counter = guard.length() + "/" + guard.maxLength();
        int counterColor = guard.allowed() ? 0xFF9CA3AF : 0xFFFF5252;

        String rightText = sourceLabel + " | " + zoomLabel + " | ";
        int totalRightW = font.width(rightText) + font.width(counter) + 8;
        int minLeft = settingsBtn.getX() + settingsBtn.getWidth() + 6;
        if (this.width - totalRightW >= minLeft) {
            int rx = this.width - totalRightW;
            graphics.drawString(font, rightText, rx, 9, 0xFFD1D5DB, false);
            graphics.drawString(font, counter, rx + font.width(rightText), 9, counterColor, false);
        } else if (this.width - font.width(counter) - 6 >= minLeft) {
            graphics.drawString(font, counter, this.width - font.width(counter) - 6, 9, counterColor, false);
        }
    }

    private void renderPalette(GuiGraphics graphics, int mx, int my, float partialTick) {
        graphics.fill(0, TOOLBAR_H, PALETTE_W, this.height, 0xFF1F242E);
        graphics.fill(PALETTE_W - 1, TOOLBAR_H, PALETTE_W, this.height, 0xFF3B4252);
        graphics.drawString(font, Component.translatable("uft.palette.title"), 8, TOOLBAR_H + 7, 0xFFCBD5E1, false);
        for (int i = 0; i < paletteButtons.size(); i++) {
            Button btn = paletteButtons.get(i);
            BlockPaletteTemplate tpl = paletteTemplates.get(i);
            btn.render(graphics, mx, my, partialTick);
            // Color swatch bar on left edge of palette button
            graphics.fill(btn.getX() + 1, btn.getY() + 1, btn.getX() + 5, btn.getY() + btn.getHeight() - 1, tpl.color());
        }
    }

    private void renderLabelTable(GuiGraphics graphics, int mx, int my) {
        int x = labelTableX;
        int y = labelTableY;
        int w = LABEL_TABLE_W;
        int h = labelTableH;

        graphics.fill(x, y, x + w, y + h, 0xFF1D222B);
        graphics.fill(x + w - 1, y, x + w, y + h, 0xFF3B4252);

        // Header with close button
        graphics.fill(x, y, x + w - 1, y + 22, 0xFF252B36);
        Component title = Component.translatable("uft.label_table.title", boundLabels.size());
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), w - 26), x + 6, y + 7, 0xFFE5E7EB, false);
        int closeX = x + w - 18;
        int closeY = y + 4;
        boolean closeHover = mx >= closeX && mx < closeX + 14 && my >= closeY && my < closeY + 14;
        graphics.fill(closeX, closeY, closeX + 14, closeY + 14, closeHover ? 0xFF7F1D1D : 0xFF374151);
        graphics.drawString(font, "×", closeX + 4, closeY + 3, 0xFFFFFFFF, false);

        int bodyTop = y + 22;
        int bodyBottom = y + h;
        graphics.enableScissor(x, bodyTop, x + w - 1, bodyBottom);

        if (boundLabels.isEmpty()) {
            String empty = Component.translatable("uft.label_table.empty").getString();
            graphics.drawWordWrap(font, Component.literal(empty), x + 6, bodyTop + 8, w - 12, 0xFF9CA3AF);
        } else {
            int ry = bodyTop + 4 - labelTableScroll;
            for (LabelAutoComplete.BoundLabel label : boundLabels) {
                if (ry + LABEL_ROW_H >= bodyTop && ry <= bodyBottom) {
                    boolean hovered = mx >= x + 2 && mx < x + w - 5
                            && my >= Math.max(bodyTop, ry) && my < Math.min(bodyBottom, ry + LABEL_ROW_H);
                    if (hovered) {
                        graphics.fill(x + 2, ry, x + w - 5, ry + LABEL_ROW_H - 1, 0xFF2D3748);
                    }
                    String countText = Integer.toString(label.blockCount());
                    int countW = font.width(countText);
                    int nameMaxW = Math.max(30, w - countW - 18);
                    String name = font.plainSubstrByWidth(label.name(), nameMaxW);
                    graphics.drawString(font, name, x + 6, ry + 5, hovered ? 0xFFFFFFFF : 0xFFE2E8F0, false);
                    graphics.drawString(font, countText, x + w - countW - 8, ry + 5, 0xFF93C5FD, false);
                }
                ry += LABEL_ROW_H;
            }
        }
        graphics.disableScissor();

        // Scrollbar if overflowing
        int viewH = Math.max(1, bodyBottom - bodyTop);
        int contentH = boundLabels.size() * LABEL_ROW_H + 6;
        if (contentH > viewH) {
            int barH = Math.max(14, (int) ((double) viewH * viewH / contentH));
            int maxScroll = contentH - viewH;
            int barY = bodyTop + (int) ((double) labelTableScroll / maxScroll * (viewH - barH));
            graphics.fill(x + w - 4, bodyTop, x + w - 1, bodyBottom, 0xFF11141A);
            graphics.fill(x + w - 4, barY, x + w - 1, barY + barH, 0xFF6B7280);
        }
    }

    private void renderCanvas(GuiGraphics graphics, int mx, int my) {
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH, 0xFF191E26);
        graphics.enableScissor(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);

        // Subtle blueprint grid dots
        int gridStep = Math.max(12, (int) Math.round(24 * zoom));
        int ox = Math.floorMod((int) Math.round(panX), gridStep);
        int oy = Math.floorMod((int) Math.round(panY), gridStep);
        for (int gx = canvasX + ox; gx < canvasX + canvasW; gx += gridStep) {
            for (int gy = canvasY + oy; gy < canvasY + canvasH; gy += gridStep) {
                graphics.fill(gx, gy, gx + 1, gy + 1, 0xFF28303D);
            }
        }

        if (!document.isSyntaxValid()) {
            renderInvalidBanner(graphics);
        }

        var pose = graphics.pose();
        pose.pushPose();
        pose.translate((float) (canvasX + panX), (float) (canvasY + panY + (document.isSyntaxValid() ? 0 : 72)), 0);
        pose.scale((float) zoom, (float) zoom, 1.0f);

        if (layout != null) {
            if (layout.nodes().isEmpty() && document.isSyntaxValid()) {
                graphics.drawString(font, Component.translatable("uft.canvas.empty"),
                        BlockLayout.ROOT_X, BlockLayout.ROOT_Y, 0xFF6B7280, false);
            }
            for (BlockLayout.NodeLayout node : layout.nodes()) {
                renderNode(graphics, node);
            }
            if (activeDropTarget != null) {
                int dy = activeDropTarget.y();
                graphics.fill(activeDropTarget.x(), dy - 2, activeDropTarget.x() + activeDropTarget.width(), dy + 2, 0xFF38BDF8);
                graphics.fill(activeDropTarget.x() - 3, dy - 4, activeDropTarget.x() + 3, dy + 4, 0xFFE0F2FE);
            }
        }

        pose.popPose();
        graphics.disableScissor();
    }

    private void renderInvalidBanner(GuiGraphics graphics) {
        int bx = canvasX + 10;
        int by = canvasY + 8;
        int bw = Math.max(120, canvasW - 20);
        graphics.fill(bx, by, bx + bw, by + 62, 0xEE5C1A1A);
        graphics.renderOutline(bx, by, bw, 62, 0xFFFF5252);
        graphics.drawString(font, Component.translatable("uft.invalid.banner"), bx + 8, by + 6, 0xFFFFCDD2, false);
        if (!document.diagnostics().isEmpty()) {
            SfmlDocument.Diagnostic d = document.diagnostics().getFirst();
            String detail = Component.translatable("uft.invalid.location", d.line(), d.column() + 1, d.message()).getString();
            graphics.drawString(font, font.plainSubstrByWidth(detail, bw - 16), bx + 8, by + 20, 0xFFFFFFFF, false);
        }
    }

    private void renderNode(GuiGraphics graphics, BlockLayout.NodeLayout node) {
        Block block = node.block();
        int fill = BlockDisplayFormatter.fillColor(block);
        int border = BlockDisplayFormatter.borderColor(block);
        boolean selected = block == selectedBlock;
        boolean dragged = block == draggingBlock;
        if (dragged) fill = (fill & 0x00FFFFFF) | 0x77000000;

        BlockLayout.Rect h = node.header();
        // C-shaped spine + footer for containers
        if (block instanceof Block.Trigger || block instanceof Block.Conditional) {
            int spineRight = h.x() + BlockLayout.SPINE_WIDTH;
            graphics.fill(h.x(), h.bottom(), spineRight, node.spineBottomY(), fill);
            graphics.fill(h.x(), h.bottom(), h.x() + 1, node.spineBottomY(), border);
            graphics.fill(spineRight - 1, h.bottom(), spineRight, node.spineBottomY(), border);

            int footerW = Math.max(BlockLayout.MIN_BLOCK_WIDTH - 20, h.w() - 10);
            graphics.fill(h.x(), node.spineBottomY(), h.x() + footerW, node.spineBottomY() + BlockLayout.FOOTER_HEIGHT, fill);
            graphics.renderOutline(h.x(), node.spineBottomY(), footerW, BlockLayout.FOOTER_HEIGHT, border);
            graphics.drawString(font, "END", h.x() + 6, node.spineBottomY() + 2, 0xDDFFFFFF, false);

            if (node.elseBar() != null) {
                BlockLayout.Rect eb = node.elseBar();
                graphics.fill(eb.x(), eb.y(), eb.right(), eb.bottom(), fill);
                graphics.renderOutline(eb.x(), eb.y(), eb.w(), eb.h(), border);
                graphics.drawString(font, "ELSE", eb.x() + 6, eb.y() + 5, 0xFFFFFFFF, false);
            }
        }

        // Main block header
        graphics.fill(h.x(), h.y(), h.right(), h.bottom(), fill);
        graphics.renderOutline(h.x(), h.y(), h.w(), h.h(), selected ? 0xFFFFFFFF : border);

        // Scratch-style left accent stripe for fallback raw blocks
        if (block instanceof RawCodeBlock raw) {
            int stripe = raw.reason() == RawCodeBlock.Reason.COMMENT ? 0xFF81C784
                    : raw.reason() == RawCodeBlock.Reason.BOM ? 0xFF9E9E9E : 0xFFFF7043;
            graphics.fill(h.x() + 1, h.y() + 1, h.x() + 5, h.bottom() - 1, stripe);
        }

        // Small notch connector tab at top of statement blocks
        if (block instanceof Block.Transfer || block instanceof Block.Conditional || block instanceof Block.Forget) {
            graphics.fill(h.x() + 10, h.y() - 2, h.x() + 28, h.y() + 1, border);
        }

        int textX = h.x() + BlockLayout.HEADER_PADDING_X + (node.rawReadOnly() ? 2 : 0);
        int textMaxW = Math.max(40, (node.elseButton() != null ? node.elseButton().x()
                : node.editButton() != null ? node.editButton().x() : h.right()) - textX - 4);
        int titleY = node.subtitle().isEmpty() ? h.y() + (h.h() - font.lineHeight) / 2 : h.y() + 4;
        graphics.drawString(font, font.plainSubstrByWidth(node.title(), textMaxW), textX, titleY, 0xFFFFFFFF, false);
        if (!node.subtitle().isEmpty()) {
            graphics.drawString(font, font.plainSubstrByWidth(node.subtitle(), textMaxW),
                    textX, titleY + font.lineHeight + 2, 0xFFDCE4EF, false);
        }

        // Mini action buttons
        if (node.elseButton() != null) {
            BlockLayout.Rect b = node.elseButton();
            boolean hasElse = ((Block.Conditional) block).elseBranch().isPresent();
            boolean enabled = hasElse ? node.canRemoveElse() : node.canAddElse();
            drawMiniButton(graphics, b, hasElse ? "-" : "+", enabled ? 0xFF374151 : 0xFF1F2937, enabled ? 0xFFE5E7EB : 0xFF6B7280);
        }
        if (node.editButton() != null) {
            BlockLayout.Rect b = node.editButton();
            drawMiniButton(graphics, b, node.rawReadOnly() ? "?" : "✎",
                    node.rawReadOnly() ? 0xFF5D2A2A : 0xFF283548, 0xFFFFFFFF);
        }
        if (node.deleteButton() != null) {
            BlockLayout.Rect b = node.deleteButton();
            drawMiniButton(graphics, b, "×", node.removable() ? 0xFF7F1D1D : 0xFF27272A,
                    node.removable() ? 0xFFFFCDD2 : 0xFF6B7280);
        }
    }

    private void drawMiniButton(GuiGraphics graphics, BlockLayout.Rect r, String glyph, int bg, int fg) {
        graphics.fill(r.x(), r.y(), r.right(), r.bottom(), bg);
        graphics.renderOutline(r.x(), r.y(), r.w(), r.h(), 0x88FFFFFF);
        int gx = r.x() + (r.w() - font.width(glyph)) / 2;
        int gy = r.y() + (r.h() - font.lineHeight) / 2 + 1;
        graphics.drawString(font, glyph, gx, gy, fg, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (settingsOpen) {
            if (settingsToggleAutoCompleteBtn.mouseClicked(mx, my, button)
                    || settingsDoneBtn.mouseClicked(mx, my, button)) {
                return true;
            }
            if (mx < settingsX || mx >= settingsX + settingsW || my < settingsY || my >= settingsY + settingsH) {
                settingsOpen = false;
            }
            return true;
        }
        // Autocomplete popup may float over any panel; let it consume clicks first.
        if (inspector.isSuggestionOpen() && inspector.mouseClicked(mx, my, button)) {
            return true;
        }
        if (super.mouseClicked(mx, my, button)) {
            inspector.clearFocus();
            return true;
        }
        if (inspector.isOpen() && inspector.mouseClicked(mx, my, button)) {
            return true;
        }
        if (labelTableOpen && mx >= labelTableX && mx < labelTableX + LABEL_TABLE_W
                && my >= labelTableY && my < labelTableY + labelTableH) {
            int closeX = labelTableX + LABEL_TABLE_W - 18;
            int closeY = labelTableY + 4;
            if (button == 0 && mx >= closeX && mx < closeX + 14 && my >= closeY && my < closeY + 14) {
                labelTableOpen = false;
                updateLayoutGeometry();
                return true;
            }
            int bodyTop = labelTableY + 22;
            if (button == 0 && my >= bodyTop && !boundLabels.isEmpty()) {
                int idx = (int) ((my - bodyTop - 4 + labelTableScroll) / LABEL_ROW_H);
                if (idx >= 0 && idx < boundLabels.size()) {
                    String name = boundLabels.get(idx).name();
                    if (inspector.insertLabelFromTable(name)) {
                        setStatus(Component.translatable("uft.status.label_inserted", name).getString(), 0xFF6EE7B7);
                    } else if (this.minecraft != null) {
                        this.minecraft.keyboardHandler.setClipboard(name);
                        setStatus(Component.translatable("uft.status.label_copied", name).getString(), 0xFF93C5FD);
                    }
                    return true;
                }
            }
            return true;
        }
        // Palette buttons: support click-to-add OR drag-to-canvas
        if (paletteOpen && button == 0 && mx >= 0 && mx < PALETTE_W && my >= TOOLBAR_H) {
            for (int i = 0; i < paletteButtons.size(); i++) {
                Button btn = paletteButtons.get(i);
                if (btn.active && btn.isMouseOver(mx, my)) {
                    draggingTemplate = paletteTemplates.get(i);
                    lastMouseX = mx;
                    lastMouseY = my;
                    return true;
                }
            }
            return true;
        }
        if (mx < canvasX || mx >= canvasX + canvasW || my < canvasY || my >= canvasY + canvasH) {
            return false;
        }
        inspector.clearFocus();

        if (button == 1 || button == 2) {
            panning = true;
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }

        double yShift = document.isSyntaxValid() ? 0 : 72;
        double wx = BlockLayout.screenToWorldX(mx, canvasX, panX, zoom);
        double wy = BlockLayout.screenToWorldY(my, canvasY, panY + yShift, zoom);
        BlockLayout.NodeLayout hit = layout == null ? null : layout.hitNode(wx, wy);
        if (hit == null) {
            panning = true;
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }

        selectedBlock = hit.block();
        if (hit.editButton() != null && hit.editButton().contains(wx, wy)) {
            inspector.open(document, hit.block());
            updateLayoutGeometry();
            return true;
        }
        if (hit.deleteButton() != null && hit.deleteButton().contains(wx, wy)) {
            if (!hit.removable()) {
                setStatus(Component.translatable("uft.error.cannot_delete_raw").getString(), 0xFFFBBF24);
                return true;
            }
            deleteBlock(hit.block());
            return true;
        }
        if (hit.elseButton() != null && hit.elseButton().contains(wx, wy) && hit.block() instanceof Block.Conditional cond) {
            toggleElseFromCanvas(cond);
            return true;
        }

        if (hit.rawReadOnly()) {
            inspector.open(document, hit.block());
            updateLayoutGeometry();
            setStatus(Component.translatable("uft.status.raw_readonly").getString(), 0xFFFFAB91);
            return true;
        }

        if (document.isSyntaxValid() && button == 0) {
            draggingBlock = hit.block();
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (panning) {
            panX += mx - lastMouseX;
            panY += my - lastMouseY;
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }
        if ((draggingBlock != null || draggingTemplate != null) && layout != null) {
            double wx = BlockLayout.screenToWorldX(mx, canvasX, panX, zoom);
            double wy = BlockLayout.screenToWorldY(my, canvasY, panY, zoom);
            Block templateModel = draggingTemplate != null ? draggingTemplate.createDefault() : null;
            activeDropTarget = layout.closestDropTarget(document, draggingBlock, templateModel, wx, wy, 48);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (panning) {
            panning = false;
            return true;
        }
        if (draggingTemplate != null) {
            BlockPaletteTemplate tpl = draggingTemplate;
            BlockLayout.DropTarget drop = activeDropTarget;
            draggingTemplate = null;
            activeDropTarget = null;
            if (drop != null) {
                try {
                    document = document.insert(drop.container(), drop.index(), tpl.createDefault());
                    rebuildBlockLayout();
                    setStatus(Component.translatable("uft.status.inserted").getString(), 0xFF6EE7B7);
                } catch (IllegalArgumentException ex) {
                    setStatus(ex.getMessage() == null ? Component.translatable("uft.error.cannot_insert").getString() : ex.getMessage(),
                            0xFFFF6B6B);
                }
            } else if (Math.hypot(mx - lastMouseX, my - lastMouseY) < 4 || (mx >= 0 && mx < PALETTE_W && my >= TOOLBAR_H)) {
                insertFromPalette(tpl);
            }
            return true;
        }
        if (draggingBlock != null) {
            Block block = draggingBlock;
            BlockLayout.DropTarget drop = activeDropTarget;
            draggingBlock = null;
            activeDropTarget = null;
            double dragDist = Math.hypot(mx - lastMouseX, my - lastMouseY);
            if (dragDist < 4) {
                // Short click opens parameter inspector
                inspector.open(document, block);
                updateLayoutGeometry();
                return true;
            }
            if (drop != null) {
                try {
                    document = document.move(block, drop.container(), drop.index());
                    if (inspector.isOpen()) inspector.close();
                    selectedBlock = null;
                    rebuildBlockLayout();
                    setStatus(Component.translatable("uft.status.moved").getString(), 0xFF6EE7B7);
                } catch (IllegalArgumentException ex) {
                    setStatus(ex.getMessage() == null ? Component.translatable("uft.error.cannot_move").getString() : ex.getMessage(),
                            0xFFFF6B6B);
                }
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (settingsOpen) {
            return true;
        }
        if (inspector.isOpen() && inspector.mouseScrolled(mx, my, scrollY)) {
            return true;
        }
        if (labelTableOpen && mx >= labelTableX && mx < labelTableX + LABEL_TABLE_W
                && my >= labelTableY && my < labelTableY + labelTableH) {
            labelTableScroll -= (int) Math.round(scrollY * 18);
            clampLabelTableScroll();
            return true;
        }
        if (mx >= canvasX && mx < canvasX + canvasW && my >= canvasY && my < canvasY + canvasH) {
            adjustZoom(scrollY > 0 ? 1.12 : 0.89, mx, my);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    private void deleteBlock(Block block) {
        try {
            if (inspector.target() == block) inspector.close();
            if (selectedBlock == block) selectedBlock = null;
            document = document.remove(block);
            rebuildBlockLayout();
            setStatus(Component.translatable("uft.status.deleted").getString(), 0xFF93C5FD);
        } catch (IllegalArgumentException ex) {
            setStatus(ex.getMessage() == null ? Component.translatable("uft.error.cannot_delete_raw").getString() : ex.getMessage(),
                    0xFFFF6B6B);
        }
    }

    private void toggleElseFromCanvas(Block.Conditional cond) {
        try {
            document = cond.elseBranch().isPresent() ? document.removeElse(cond) : document.addElse(cond);
            if (inspector.isOpen()) inspector.close();
            selectedBlock = null;
            rebuildBlockLayout();
            setStatus(Component.translatable("uft.status.updated").getString(), 0xFF6EE7B7);
        } catch (IllegalArgumentException ex) {
            setStatus(ex.getMessage() == null ? Component.translatable("uft.error.else_locked").getString() : ex.getMessage(),
                    0xFFFBBF24);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (settingsOpen) {
                settingsOpen = false;
                return true;
            }
            if (inspector.isSuggestionOpen()) {
                inspector.closeSuggestions();
                return true;
            }
            if (inspector.isOpen()) {
                inspector.close();
                updateLayoutGeometry();
                return true;
            }
            returnToNative(-1);
            return true;
        }
        if (settingsOpen) {
            return true;
        }
        if (inspector.isOpen() && inspector.hasFocusedInput()) {
            return inspector.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (settingsOpen) {
            return true;
        }
        if (inspector.isOpen() && inspector.hasFocusedInput()) {
            return inspector.charTyped(codePoint, modifiers);
        }
        return super.charTyped(codePoint, modifiers);
    }
}
