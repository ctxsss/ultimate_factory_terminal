package com.ctxsss.ultimate_factory_terminal.client;

import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;

/** Bridge connecting the graphical block screen to a live native SFM text editor (V1 or V2). */
public interface NativeEditorBridge {
    String readDraft();

    /** Write draft back to the native editor only if modified. focusOffset >= 0 hints a diagnostic position. */
    void writeDraft(String draft, int focusOffset);

    /** Save draft through SFM's original saveWriter WITHOUT closing the graphical editor. */
    void saveOnly(String draft);

    /** Close both the graphical editor and the underlying native text editor, returning straight to caller. */
    void closeAllToCaller();

    ProgramEditSource source();

    ISFMTextEditScreenOpenContext openContext();
}
