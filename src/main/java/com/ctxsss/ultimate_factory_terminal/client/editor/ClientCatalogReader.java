package com.ctxsss.ultimate_factory_terminal.client.editor;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Read-only client registry catalog supplying item, fluid, energy, and tag completions. */
public final class ClientCatalogReader {
    private ClientCatalogReader() {}

    public static List<String> readResources() {
        Set<String> resources = new LinkedHashSet<>();
        resources.add("fe::");
        resources.add("fluid::");
        resources.add("item::");
        try {
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                if (id != null && !id.toString().equals("minecraft:air")) {
                    resources.add(id.toString());
                }
            }
        } catch (Throwable ignored) {
            // Safe fallback if registry is unavailable.
        }
        try {
            for (ResourceLocation id : BuiltInRegistries.FLUID.keySet()) {
                if (id != null && !id.toString().equals("minecraft:empty")) {
                    resources.add("fluid::" + id.getPath());
                    resources.add("fluid::" + id);
                }
            }
        } catch (Throwable ignored) {
            // Safe fallback if registry is unavailable.
        }
        return List.copyOf(resources);
    }

    public static List<String> readTags() {
        Set<String> tags = new LinkedHashSet<>();
        try {
            BuiltInRegistries.ITEM.getTagNames()
                    .map(TagKey::location)
                    .map(ResourceLocation::toString)
                    .forEach(tags::add);
        } catch (Throwable ignored) {
            // Safe fallback if tags are not yet bound.
        }
        try {
            BuiltInRegistries.FLUID.getTagNames()
                    .map(TagKey::location)
                    .map(ResourceLocation::toString)
                    .forEach(tags::add);
        } catch (Throwable ignored) {
            // Safe fallback if tags are not yet bound.
        }
        List<String> sorted = new ArrayList<>(tags);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        return List.copyOf(sorted);
    }
}
