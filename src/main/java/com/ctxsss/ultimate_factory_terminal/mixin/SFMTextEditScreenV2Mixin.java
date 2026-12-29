package com.ctxsss.ultimate_factory_terminal.mixin;

import ca.teamdman.sfm.client.screen.SFMScreenChangeHelpers;
import ca.teamdman.sfm.client.screen.text_editor.SFMTextEditScreenV2;
import ca.teamdman.sfm.client.text_editor.Caret;
import ca.teamdman.sfm.client.text_editor.Cursor;
import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;
import ca.teamdman.sfm.client.text_editor.TextEditContext;
import com.ctxsss.ultimate_factory_terminal.client.NativeEditorBridge;
import com.ctxsss.ultimate_factory_terminal.client.ProgramEditSource;
import com.ctxsss.ultimate_factory_terminal.client.editor.BlockEditorScreen;
import com.ctxsss.ultimate_factory_terminal.client.editor.EditorSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedList;

@Mixin(value = SFMTextEditScreenV2.class, remap = false)
public abstract class SFMTextEditScreenV2Mixin extends Screen {
    @Shadow
    protected TextEditContext textEditContext;

    @Shadow
    protected ISFMTextEditScreenOpenContext openContext;

    @Shadow
    private Screen previousScreen;

    @Unique
    private Button uft$graphicalButton;

    @Unique
    private boolean uft$autoOpened = false;

    @Unique
    private String uft$preservedDraft;

    @Unique
    private String uft$preservedNormalized;

    protected SFMTextEditScreenV2Mixin(Component title) {
        super(title);
    }

    @Inject(method = "m_7856_()V", at = @At("TAIL"))
    private void uft$addGraphicalToggleButton(CallbackInfo ci) {
        ProgramEditSource source = ProgramEditSource.find(this.openContext);
        if (source == null) {
            return;
        }
        if (uft$preservedDraft == null) {
            // TextEditContext(String) uses split("\n") which drops trailing empty lines.
            uft$preservedDraft = this.openContext.initialValue();
            uft$preservedNormalized = this.textEditContext.getContent();
        }
        if (uft$graphicalButton != null) {
            this.removeWidget(uft$graphicalButton);
            uft$graphicalButton = null;
        }

        int btnW = Math.min(104, Math.max(72, this.font.width(Component.translatable("uft.button.open_graphical")) + 14));
        int btnH = 18;
        int btnX = Math.max(4, this.width - btnW - 6);
        int btnY = 4;

        uft$graphicalButton = this.addRenderableWidget(
                Button.builder(Component.translatable("uft.button.open_graphical"), btn -> {
                            btn.setFocused(false);
                            SFMScreenChangeHelpers.setOrPushScreen(new BlockEditorScreen(uft$bridge(source)));
                        })
                        .bounds(btnX, btnY, btnW, btnH)
                        .tooltip(Tooltip.create(Component.translatable("uft.button.open_graphical.tooltip")))
                        .build()
        );
        @SuppressWarnings("unchecked")
        java.util.List<net.minecraft.client.gui.components.events.GuiEventListener> mutableChildren =
                (java.util.List<net.minecraft.client.gui.components.events.GuiEventListener>) this.children();
        mutableChildren.remove(uft$graphicalButton);
        mutableChildren.add(0, uft$graphicalButton);

        if (!uft$autoOpened && EditorSettings.isDefaultToGraphicalEditor()) {
            uft$autoOpened = true;
            Minecraft mc = Minecraft.getInstance();
            SFMTextEditScreenV2 self = (SFMTextEditScreenV2) (Object) this;
            mc.tell(() -> {
                if (mc.screen == self) {
                    SFMScreenChangeHelpers.setOrPushScreen(new BlockEditorScreen(uft$bridge(source)));
                }
            });
        }
    }

    @Unique
    private NativeEditorBridge uft$bridge(ProgramEditSource source) {
        return new NativeEditorBridge() {
            @Override
            public String readDraft() {
                String live = textEditContext.getContent();
                if (uft$preservedDraft != null && live.equals(uft$preservedNormalized)) {
                    return uft$preservedDraft;
                }
                return live;
            }

            @Override
            public void writeDraft(String draft, int focusOffset) {
                String current = readDraft();
                if (!draft.equals(current)) {
                    LinkedList<StringBuilder> lines = textEditContext.lines();
                    lines.clear();
                    for (String line : draft.split("\n", -1)) {
                        lines.add(new StringBuilder(line));
                    }
                    if (lines.isEmpty()) {
                        lines.add(new StringBuilder());
                    }
                    uft$preservedDraft = draft;
                    uft$preservedNormalized = textEditContext.getContent();

                    Caret target = uft$offsetToCaret(lines, focusOffset);
                    textEditContext.multiCursor().cursors().clear();
                    textEditContext.multiCursor().cursors().add(new Cursor(target, target));
                } else if (focusOffset >= 0) {
                    Caret target = uft$offsetToCaret(textEditContext.lines(), focusOffset);
                    textEditContext.multiCursor().cursors().clear();
                    textEditContext.multiCursor().cursors().add(new Cursor(target, target));
                }
            }

            @Override
            public void saveOnly(String draft) {
                writeDraft(draft, -1);
                openContext.saveWriter().accept(draft);
            }

            @Override
            public void closeAllToCaller() {
                SFMScreenChangeHelpers.popScreen(); // pop BlockEditorScreen
                SFMScreenChangeHelpers.setScreen(previousScreen); // close V2 directly to caller
            }

            @Override
            public ProgramEditSource source() {
                return source;
            }

            @Override
            public ISFMTextEditScreenOpenContext openContext() {
                return openContext;
            }
        };
    }

    @Unique
    private static Caret uft$offsetToCaret(LinkedList<StringBuilder> lines, int offset) {
        if (offset < 0 || lines.isEmpty()) {
            return new Caret(0, 0);
        }
        int remaining = offset;
        for (int i = 0; i < lines.size(); i++) {
            int len = lines.get(i).length();
            if (remaining <= len) {
                return new Caret(i, remaining);
            }
            remaining -= (len + 1);
        }
        int last = lines.size() - 1;
        return new Caret(last, lines.get(last).length());
    }
}
