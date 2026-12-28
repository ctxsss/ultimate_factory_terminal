package com.ctxsss.ultimate_factory_terminal.client.editor;

import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.util.BlockPosSet;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only extractor for labels bound on the currently edited SFM disk. */
public final class DiskLabelReader {
    private DiskLabelReader() {}

    public static List<LabelAutoComplete.BoundLabel> readBoundLabels(ISFMTextEditScreenOpenContext openContext) {
        if (openContext == null) return List.of();
        LabelPositionHolder holder = openContext.labelPositionHolder();
        if (holder == null || holder.labels() == null || holder.labels().isEmpty()) {
            return List.of();
        }
        List<LabelAutoComplete.BoundLabel> out = new ArrayList<>();
        for (Map.Entry<String, BlockPosSet> entry : holder.labels().entrySet()) {
            BlockPosSet positions = entry.getValue();
            if (positions != null && !positions.isEmpty()) {
                out.add(new LabelAutoComplete.BoundLabel(entry.getKey(), positions.size()));
            }
        }
        return LabelAutoComplete.sortAndFilter(out);
    }
}
