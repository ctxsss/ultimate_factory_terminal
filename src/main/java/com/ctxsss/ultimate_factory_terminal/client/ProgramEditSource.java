package com.ctxsss.ultimate_factory_terminal.client;

import ca.teamdman.sfm.client.text_editor.ISFMTextEditScreenOpenContext;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** Tracks genuine Manager/Disk editor open contexts by object identity, excluding TOML and previews. */
public enum ProgramEditSource {
    MANAGER("uft.source.manager"),
    DISK("uft.source.disk");

    private final String translationKey;

    ProgramEditSource(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    private record Entry(WeakReference<ISFMTextEditScreenOpenContext> ref, ProgramEditSource source) {}

    private static final List<Entry> ENTRIES = new ArrayList<>();

    public static ISFMTextEditScreenOpenContext register(ISFMTextEditScreenOpenContext context,
                                                         ProgramEditSource source) {
        if (context == null || source == null) return context;
        synchronized (ENTRIES) {
            pruneLocked();
            for (int i = 0; i < ENTRIES.size(); i++) {
                if (ENTRIES.get(i).ref().get() == context) {
                    ENTRIES.set(i, new Entry(new WeakReference<>(context), source));
                    return context;
                }
            }
            ENTRIES.add(new Entry(new WeakReference<>(context), source));
        }
        return context;
    }

    public static ProgramEditSource find(ISFMTextEditScreenOpenContext context) {
        if (context == null) return null;
        synchronized (ENTRIES) {
            pruneLocked();
            for (Entry entry : ENTRIES) {
                if (entry.ref().get() == context) {
                    return entry.source();
                }
            }
        }
        return null;
    }

    private static void pruneLocked() {
        ENTRIES.removeIf(entry -> entry.ref().get() == null);
    }
}
