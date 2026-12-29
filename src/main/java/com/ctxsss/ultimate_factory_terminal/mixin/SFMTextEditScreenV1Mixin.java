package com.ctxsss.ultimate_factory_terminal.mixin;

import ca.teamdman.sfm.client.screen.SFMScreenChangeHelpers;
import ca.teamdman.sfm.client.screen.TomlEditScreen;
import ca.teamdman.sfm.client.screen.text_editor.SFMTextEditScreenV1;
import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;
import com.ctxsss.ultimate_factory_terminal.client.NativeEditorBridge;
import com.ctxsss.ultimate_factory_terminal.client.ProgramEditSource;
import com.ctxsss.ultimate_factory_terminal.client.V1CursorAccess;
import com.ctxsss.ultimate_factory_terminal.client.editor.BlockEditorScreen;
import com.ctxsss.ultimate_factory_terminal.client.editor.EditorSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SFMTextEditScreenV1.class, remap = false)
public abstract class SFMTextEditScreenV1Mixin extends Screen {
    @Unique
    private Button uft$graphicalButton;

    @Unique
    private boolean uft$autoOpened = false;

    protected SFMTextEditScreenV1Mixin(Component title) {
        super(title);
    }

    @Inject(method = "m_7856_()V", at = @At("TAIL"))
    private void uft$addGraphicalToggleButton(CallbackInfo ci) {
        SFMTextEditScreenV1 self = (SFMTextEditScreenV1) (Object) this;
        if ((Object) this instanceof TomlEditScreen) {
            return;
        }
        ProgramEditSource source = ProgramEditSource.find(self.openContext());
        if (source == null) {
            return;
        }
        if (uft$graphicalButton != null) {
            this.removeWidget(uft$graphicalButton);
            uft$graphicalButton = null;
        }

        int btnW = Math.min(104, Math.max(72, this.font.width(Component.translatable("uft.button.open_graphical")) + 14));
        int btnH = 18;
        int textareaTop = this.height / 2 - 110;
        int btnX = Math.min(this.width - btnW - 4, this.width / 2 + 200 - btnW);
        int btnY = textareaTop - btnH - 2;
        if (btnY < 2) {
            btnY = 2;
            btnX = this.width - btnW - 4;
        }

        // Prevent overlap between the top toggle button and line 1 of textarea on short screens (e.g. 854x480 Auto/2x).
        MultiLineEditBox box = uft$findTextarea();
        if (box != null && box.getY() < btnY + btnH + 2) {
            int newY = btnY + btnH + 2;
            int shift = newY - box.getY();
            box.setY(newY);
            box.setHeight(Math.max(40, box.getHeight() - shift));
        }

        uft$graphicalButton = this.addRenderableWidget(
                Button.builder(Component.translatable("uft.button.open_graphical"), btn -> {
                            btn.setFocused(false);
                            SFMScreenChangeHelpers.setOrPushScreen(new BlockEditorScreen(uft$bridge(self, source)));
                        })
                        .bounds(btnX, btnY, btnW, btnH)
                        .tooltip(Tooltip.create(Component.translatable("uft.button.open_graphical.tooltip")))
                        .build()
        );
        // Place the button first in children() so textarea and PickList can never swallow its clicks,
        // while keeping it last in renderables() so it always renders on top.
        @SuppressWarnings("unchecked")
        java.util.List<GuiEventListener> mutableChildren = (java.util.List<GuiEventListener>) this.children();
        mutableChildren.remove(uft$graphicalButton);
        mutableChildren.add(0, uft$graphicalButton);

        if (!uft$autoOpened && EditorSettings.isDefaultToGraphicalEditor()) {
            uft$autoOpened = true;
            Minecraft mc = Minecraft.getInstance();
            mc.tell(() -> {
                if (mc.screen == self) {
                    SFMScreenChangeHelpers.setOrPushScreen(new BlockEditorScreen(uft$bridge(self, source)));
                }
            });
        }
    }

    @Unique
    private MultiLineEditBox uft$findTextarea() {
        for (GuiEventListener child : this.children()) {
            if (child instanceof MultiLineEditBox box) {
                return box;
            }
        }
        return null;
    }

    @Unique
    private NativeEditorBridge uft$bridge(SFMTextEditScreenV1 self, ProgramEditSource source) {
        return new NativeEditorBridge() {
            @Override
            public String readDraft() {
                MultiLineEditBox box = uft$findTextarea();
                return box == null ? self.openContext().initialValue() : box.getValue();
            }

            @Override
            public void writeDraft(String draft, int focusOffset) {
                MultiLineEditBox box = uft$findTextarea();
                if (box == null) return;
                if (!draft.equals(box.getValue())) {
                    box.setValue(draft);
                }
                if (focusOffset >= 0 && box instanceof V1CursorAccess cursorAccess) {
                    int clamped = Math.max(0, Math.min(focusOffset, box.getValue().length()));
                    cursorAccess.uft$setCursorAndSelection(clamped);
                }
                if (uft$graphicalButton != null) {
                    uft$graphicalButton.setFocused(false);
                }
                self.setFocused(box);
            }

            @Override
            public void saveOnly(String draft) {
                writeDraft(draft, -1);
                self.openContext().saveWriter().accept(draft);
            }

            @Override
            public void closeAllToCaller() {
                SFMScreenChangeHelpers.popScreen(); // pop BlockEditorScreen
                SFMScreenChangeHelpers.popScreen(); // pop V1 directly to ManagerScreen / world
            }

            @Override
            public ProgramEditSource source() {
                return source;
            }

            @Override
            public ISFMTextEditScreenOpenContext openContext() {
                return self.openContext();
            }
        };
    }
}
