package com.ctxsss.ultimate_factory_terminal.client;

import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;

/** Bridge connecting the graphical block screen to a live native SFM text editor (V1 or V2). */
public interface NativeEditorBridge {
    String readDraft();

    /** Write draft back to the native editor only if modified. focusOffset >= 0 hints a diagnostic position. */
    void writeDraft(String draft, int focusOffset);

    /** Close the graphical layer and trigger SFM's original save-and-close flow. */
    void saveAndClose(String draft);

    ProgramEditSource source();

    ISFMTextEditScreenOpenContext openContext();
}
